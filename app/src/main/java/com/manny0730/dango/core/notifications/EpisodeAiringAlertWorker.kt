package com.manny0730.dango.core.notifications

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.manny0730.dango.DangoApplication
import com.manny0730.dango.core.database.MediaTypeKind
import com.manny0730.dango.core.security.AuthProvider
import com.manny0730.dango.core.security.StoredSessions
import com.manny0730.dango.data.list.WatchlistMode

/**
 * One-shot worker scheduled at an anime episode's exact local airing timestamp. Re-queries Room
 * and notification preferences right before posting to guarantee zero stale or duplicate alerts.
 */
class EpisodeAiringAlertWorker(
    appContext: Context,
    params: WorkerParameters,
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val mediaKey = inputData.getString(KEY_MEDIA_KEY)?.takeIf { it.isNotBlank() }
            ?: return Result.success()
        val episode = inputData.getInt(KEY_EPISODE, -1)
        if (episode <= 0) return Result.success()

        val anilistMediaId = inputData.getLong(KEY_ANILIST_MEDIA_ID, -1L).takeIf { it > 0L }
        val idMal = inputData.getLong(KEY_ID_MAL, -1L).takeIf { it > 0L }
        val fallbackTitle = inputData.getString(KEY_FALLBACK_TITLE).orEmpty()

        val container = (applicationContext as? DangoApplication)?.appContainer
            ?: return Result.success()

        // Suspend on DataStore load so cold background wakeups never inspect default preferences.
        val userPrefs = container.episodeNotificationScheduler.ensureLegacyToggleMigrated()
        val notifPrefs = container.notificationPreferencesStore.current()
        val sessions = container.sessionStore.currentSessions()
        val mode = resolveWatchlistMode(sessions)
        val animeEntries = container.watchlistDao.getEntriesByMediaType(MediaTypeKind.ANIME)
        val nowEpochSec = System.currentTimeMillis() / 1000L

        val decision = EpisodeNotificationEvaluator.evaluatePreFire(
            enabled = userPrefs.episodeNotificationsEnabled,
            mode = mode,
            localEntries = animeEntries,
            mediaKey = mediaKey,
            episode = episode,
            anilistMediaId = anilistMediaId,
            idMal = idMal,
            fallbackTitle = fallbackTitle,
            notifiedEpisodes = notifPrefs.notifiedEpisodes,
            nowEpochSec = nowEpochSec,
            scope = userPrefs.notificationScope,
            titleLanguage = userPrefs.titleLanguage,
        )

        if (decision is EpisodeAlertDecision.Post) {
            val posted = EpisodeNotificationPoster.postEpisodeAlert(applicationContext, decision)
            if (posted) {
                container.notificationPreferencesStore.markNotifiedAndPrune(
                    mediaKey = decision.mediaKey,
                    episode = decision.episode,
                    nowEpochSec = nowEpochSec,
                )
            }
        }
        return Result.success()
    }

    private fun resolveWatchlistMode(sessions: StoredSessions): WatchlistMode? = when {
        sessions.effectiveMergedMode -> WatchlistMode.MERGED
        sessions.resolvedActiveProvider == AuthProvider.MAL -> WatchlistMode.MAL_ONLY
        sessions.resolvedActiveProvider == AuthProvider.ANILIST -> WatchlistMode.ANILIST_ONLY
        else -> null
    }

    companion object {
        const val KEY_MEDIA_KEY = "media_key"
        const val KEY_EPISODE = "episode"
        const val KEY_ANILIST_MEDIA_ID = "anilist_media_id"
        const val KEY_ID_MAL = "id_mal"
        const val KEY_FALLBACK_TITLE = "fallback_title"
        const val KEY_AIRING_AT_EPOCH_SEC = "airing_at_epoch_sec"
    }
}
