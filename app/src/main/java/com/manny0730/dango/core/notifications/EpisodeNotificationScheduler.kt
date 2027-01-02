package com.manny0730.dango.core.notifications

import android.content.Context
import androidx.work.Constraints
import androidx.work.Data
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkInfo
import androidx.work.WorkManager
import com.manny0730.dango.core.database.MediaTypeKind
import com.manny0730.dango.core.database.WatchlistDao
import com.manny0730.dango.core.preferences.NotificationScope
import com.manny0730.dango.core.preferences.UserPreferences
import com.manny0730.dango.core.preferences.UserPreferencesStore
import com.manny0730.dango.core.security.AuthProvider
import com.manny0730.dango.core.security.SessionStore
import com.manny0730.dango.core.security.StoredSessions
import com.manny0730.dango.data.list.WatchlistMode
import com.manny0730.dango.data.schedule.AiringScheduleFetchResult
import com.manny0730.dango.data.schedule.AiringScheduleRepository
import java.time.Clock
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * Coordinates WorkManager scheduling and cancellation for local episode airing notifications.
 */
class EpisodeNotificationScheduler(
    context: Context,
    private val notificationPreferencesStore: NotificationPreferencesStore,
    private val userPreferencesStore: UserPreferencesStore,
    private val sessionStore: SessionStore,
    private val watchlistDao: WatchlistDao,
    private val airingScheduleRepository: AiringScheduleRepository,
    private val clock: Clock = Clock.systemDefaultZone(),
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) {
    private val appContext = context.applicationContext
    private val schedulingMutex = Mutex()

    private fun workManager(): WorkManager = WorkManager.getInstance(appContext)

    suspend fun setNotificationsEnabled(enabled: Boolean) = withContext(ioDispatcher) {
        userPreferencesStore.setEpisodeNotificationsEnabled(enabled)
        notificationPreferencesStore.setEpisodeNotificationsEnabled(enabled)
        if (enabled) {
            EpisodeNotificationPoster.ensureChannel(appContext)
            enqueuePeriodicRefresh()
            // Schedule immediately from local Room + cached schedule, then trigger a network sync
            // so MAL-Only accounts receive upcoming 48h air times without waiting 6 hours.
            syncAndScheduleUpcoming(allowNetwork = false)
            enqueueImmediateRefresh()
        } else {
            cancelAllNotificationWork()
        }
    }

    suspend fun setNotificationScope(scope: NotificationScope) = withContext(ioDispatcher) {
        userPreferencesStore.setNotificationScope(scope)
        syncAndScheduleUpcoming(allowNetwork = false)
    }

    suspend fun setNotificationDelayMinutes(minutes: Int) = withContext(ioDispatcher) {
        userPreferencesStore.setNotificationDelayMinutes(minutes)
        syncAndScheduleUpcoming(allowNetwork = false)
    }

    /**
     * One-time migration for upgrades from builds that stored `episodeNotificationsEnabled` solely
     * in `dango_notifications.json`.
     */
    suspend fun ensureLegacyToggleMigrated(): UserPreferences = withContext(ioDispatcher) {
        val loaded = userPreferencesStore.awaitLoaded()
        if (loaded.hasMigratedLegacyNotificationToggle) {
            return@withContext loaded
        }
        val legacyEnabled = notificationPreferencesStore.current().episodeNotificationsEnabled
        userPreferencesStore.setEpisodeNotificationsEnabled(legacyEnabled)
        userPreferencesStore.awaitLoaded()
    }

    /**
     * Lightweight local-only rescheduling triggered after watchlist sync, add/move/remove, or
     * mode switch (zero extra network calls).
     */
    suspend fun rescheduleFromLocalCache() {
        syncAndScheduleUpcoming(allowNetwork = false)
    }

    /**
     * Cancels all pending episode work if no provider remains signed in; otherwise immediately
     * reconciles pending alerts so the signed-out provider's entries are dropped.
     */
    suspend fun onProviderSignedOut() = withContext(ioDispatcher) {
        val sessions = sessionStore.currentSessions()
        if (!sessions.hasAnySession) {
            cancelAllNotificationWork()
        } else {
            syncAndScheduleUpcoming(allowNetwork = false)
        }
    }

    /**
     * Reconciles scheduled one-shot episode alert work for the next 48 hours. Returns `false`
     * only when a network refresh was requested and failed with no local alerts available.
     */
    suspend fun syncAndScheduleUpcoming(allowNetwork: Boolean): Boolean = withContext(ioDispatcher) {
        schedulingMutex.withLock {
            // Suspend on DataStore load so cold background workers never read default StateFlow values.
            val userPrefs = ensureLegacyToggleMigrated()
            val notifPrefs = notificationPreferencesStore.current()
            val sessions = sessionStore.currentSessions()
            val mode = resolveWatchlistMode(sessions)

            if (!userPrefs.episodeNotificationsEnabled || mode == null) {
                cancelAllNotificationWork()
                return@withLock true
            }

            val nowEpochSec = clock.instant().epochSecond
            notificationPreferencesStore.pruneExpired(nowEpochSec)

            val localAnimeEntries = watchlistDao.getEntriesByMediaType(MediaTypeKind.ANIME)
            var networkFailed = false
            val scheduleEntries = if (allowNetwork) {
                when (val fetched = airingScheduleRepository.fetchUpcomingWindow()) {
                    is AiringScheduleFetchResult.Success -> fetched.entries
                    is AiringScheduleFetchResult.RateLimited,
                    is AiringScheduleFetchResult.NetworkError,
                    -> {
                        networkFailed = true
                        airingScheduleRepository.getCachedEntries()
                    }
                }
            } else {
                airingScheduleRepository.getCachedEntries()
            }

            val delayMinutes = UserPreferences.sanitizeNotificationDelayMinutes(
                userPrefs.notificationDelayMinutes,
            )
            val planned = EpisodeNotificationEvaluator.planUpcomingAlerts(
                enabled = true,
                mode = mode,
                localEntries = localAnimeEntries,
                scheduleEntries = scheduleEntries,
                notifiedEpisodes = notifPrefs.notifiedEpisodes,
                nowEpochSec = nowEpochSec,
                scope = userPrefs.notificationScope,
                delayMinutes = delayMinutes,
                titleLanguage = userPrefs.titleLanguage,
            )

            val plannedTags = planned.mapTo(HashSet(planned.size)) { workKeyTag(it.dedupKey) }
            val wm = workManager()

            // Cancel obsolete queued one-shot alerts by UUID without racing with newly enqueued work,
            // while preserving already-enqueued delayed alerts legitimately waiting out their offset.
            val existingInfos = runCatching {
                wm.getWorkInfosByTag(TAG_EPISODE_ALERT).get()
            }.getOrDefault(emptyList())

            for (info in existingInfos) {
                if (info.state == WorkInfo.State.ENQUEUED || info.state == WorkInfo.State.BLOCKED) {
                    val infoKeyTag = info.tags.firstOrNull { it.startsWith(TAG_WORK_KEY_PREFIX) }
                    if (infoKeyTag != null && infoKeyTag in plannedTags) {
                        continue
                    }
                    val preserved = infoKeyTag != null && shouldPreserveWorkInfo(
                        tags = info.tags,
                        keyTag = infoKeyTag,
                        mode = mode,
                        scope = userPrefs.notificationScope,
                        currentDelayMinutes = delayMinutes,
                        localAnimeEntries = localAnimeEntries,
                        notifiedEpisodes = notifPrefs.notifiedEpisodes,
                        nowEpochSec = nowEpochSec,
                    )
                    if (!preserved) {
                        wm.cancelWorkById(info.id)
                    }
                }
            }

            val nowMillis = clock.millis()
            for (alert in planned) {
                val delayMillis = ((alert.fireAtEpochSec * 1000L) - nowMillis).coerceAtLeast(1_000L)
                val inputData = Data.Builder()
                    .putString(EpisodeAiringAlertWorker.KEY_MEDIA_KEY, alert.mediaKey)
                    .putInt(EpisodeAiringAlertWorker.KEY_EPISODE, alert.episode)
                    .putLong(EpisodeAiringAlertWorker.KEY_ANILIST_MEDIA_ID, alert.anilistMediaId ?: -1L)
                    .putLong(EpisodeAiringAlertWorker.KEY_ID_MAL, alert.idMal ?: -1L)
                    .putString(EpisodeAiringAlertWorker.KEY_FALLBACK_TITLE, alert.title)
                    .putLong(EpisodeAiringAlertWorker.KEY_AIRING_AT_EPOCH_SEC, alert.airingAtEpochSec)
                    .build()

                val requestBuilder = OneTimeWorkRequestBuilder<EpisodeAiringAlertWorker>()
                    .setInitialDelay(delayMillis, TimeUnit.MILLISECONDS)
                    .setInputData(inputData)
                    .addTag(TAG_EPISODE_ALERT)
                    .addTag(workKeyTag(alert.dedupKey))
                    .addTag(airingAtTag(alert.airingAtEpochSec))
                    .addTag(delayTag(delayMinutes))
                alert.anilistMediaId?.let { requestBuilder.addTag(anilistIdTag(it)) }
                alert.idMal?.let { requestBuilder.addTag(malIdTag(it)) }

                wm.enqueueUniqueWork(
                    alert.uniqueWorkName,
                    ExistingWorkPolicy.REPLACE,
                    requestBuilder.build(),
                )
            }

            !networkFailed || planned.isNotEmpty()
        }
    }

    private fun enqueuePeriodicRefresh() {
        val constraints = Constraints.Builder()
            .setRequiredNetworkType(NetworkType.CONNECTED)
            .build()
        val request = PeriodicWorkRequestBuilder<EpisodeScheduleSyncWorker>(
            PERIODIC_SYNC_INTERVAL_HOURS,
            TimeUnit.HOURS,
        )
            .setConstraints(constraints)
            .build()

        workManager().enqueueUniquePeriodicWork(
            UNIQUE_PERIODIC_SYNC_WORK,
            ExistingPeriodicWorkPolicy.UPDATE,
            request,
        )
    }

    private fun enqueueImmediateRefresh() {
        val constraints = Constraints.Builder()
            .setRequiredNetworkType(NetworkType.CONNECTED)
            .build()
        val request = OneTimeWorkRequestBuilder<EpisodeScheduleSyncWorker>()
            .setConstraints(constraints)
            .build()

        workManager().enqueueUniqueWork(
            UNIQUE_IMMEDIATE_SYNC_WORK,
            ExistingWorkPolicy.REPLACE,
            request,
        )
    }

    private fun cancelAllNotificationWork() {
        val wm = workManager()
        wm.cancelUniqueWork(UNIQUE_PERIODIC_SYNC_WORK)
        wm.cancelUniqueWork(UNIQUE_IMMEDIATE_SYNC_WORK)
        wm.cancelAllWorkByTag(TAG_EPISODE_ALERT)
    }

    private fun shouldPreserveWorkInfo(
        tags: Set<String>,
        keyTag: String,
        mode: WatchlistMode,
        scope: NotificationScope,
        currentDelayMinutes: Int,
        localAnimeEntries: List<com.manny0730.dango.core.database.ProviderAnimeEntryEntity>,
        notifiedEpisodes: Map<String, Long>,
        nowEpochSec: Long,
    ): Boolean {
        val rawDedup = keyTag.removePrefix(TAG_WORK_KEY_PREFIX)
        val lastColon = rawDedup.lastIndexOf(':')
        if (lastColon <= 0) return false
        val mediaKey = rawDedup.substring(0, lastColon)
        val episode = rawDedup.substring(lastColon + 1).toIntOrNull() ?: return false

        val airingAt = tags.firstOrNull { it.startsWith(TAG_AIRING_AT_PREFIX) }
            ?.removePrefix(TAG_AIRING_AT_PREFIX)
            ?.toLongOrNull()
        val enqueuedDelay = tags.firstOrNull { it.startsWith(TAG_DELAY_PREFIX) }
            ?.removePrefix(TAG_DELAY_PREFIX)
            ?.toIntOrNull()
        val taggedAlId = tags.firstOrNull { it.startsWith(TAG_ANILIST_ID_PREFIX) }
            ?.removePrefix(TAG_ANILIST_ID_PREFIX)
            ?.toLongOrNull()
            ?: if (mediaKey.startsWith("al:")) mediaKey.removePrefix("al:").toLongOrNull() else null
        val taggedMalId = tags.firstOrNull { it.startsWith(TAG_MAL_ID_PREFIX) }
            ?.removePrefix(TAG_MAL_ID_PREFIX)
            ?.toLongOrNull()
            ?: if (mediaKey.startsWith("mal:")) mediaKey.removePrefix("mal:").toLongOrNull() else null

        return EpisodeNotificationEvaluator.shouldPreserveExistingDelayedAlert(
            enabled = true,
            mode = mode,
            scope = scope,
            currentDelayMinutes = currentDelayMinutes,
            enqueuedDelayMinutes = enqueuedDelay,
            airingAtEpochSec = airingAt,
            mediaKey = mediaKey,
            episode = episode,
            anilistMediaId = taggedAlId,
            idMal = taggedMalId,
            localEntries = localAnimeEntries,
            notifiedEpisodes = notifiedEpisodes,
            nowEpochSec = nowEpochSec,
        )
    }

    private fun workKeyTag(dedupKey: String): String = "$TAG_WORK_KEY_PREFIX$dedupKey"
    private fun airingAtTag(airingAtEpochSec: Long): String = "$TAG_AIRING_AT_PREFIX$airingAtEpochSec"
    private fun delayTag(delayMinutes: Int): String = "$TAG_DELAY_PREFIX$delayMinutes"
    private fun anilistIdTag(anilistId: Long): String = "$TAG_ANILIST_ID_PREFIX$anilistId"
    private fun malIdTag(malId: Long): String = "$TAG_MAL_ID_PREFIX$malId"

    private fun resolveWatchlistMode(sessions: StoredSessions): WatchlistMode? = when {
        sessions.effectiveMergedMode -> WatchlistMode.MERGED
        sessions.resolvedActiveProvider == AuthProvider.MAL -> WatchlistMode.MAL_ONLY
        sessions.resolvedActiveProvider == AuthProvider.ANILIST -> WatchlistMode.ANILIST_ONLY
        else -> null
    }

    private companion object {
        const val PERIODIC_SYNC_INTERVAL_HOURS = 6L
        const val UNIQUE_PERIODIC_SYNC_WORK = "dango_episode_schedule_sync"
        const val UNIQUE_IMMEDIATE_SYNC_WORK = "dango_episode_schedule_sync_now"
        const val TAG_EPISODE_ALERT = "dango_episode_alert"
        const val TAG_WORK_KEY_PREFIX = "dango_ep_key:"
        const val TAG_AIRING_AT_PREFIX = "dango_ep_airing_at:"
        const val TAG_DELAY_PREFIX = "dango_ep_delay:"
        const val TAG_ANILIST_ID_PREFIX = "dango_ep_al:"
        const val TAG_MAL_ID_PREFIX = "dango_ep_mal:"
    }
}
