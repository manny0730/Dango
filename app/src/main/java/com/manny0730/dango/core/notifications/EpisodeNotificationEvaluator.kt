package com.manny0730.dango.core.notifications

import com.manny0730.dango.core.database.MediaTypeKind
import com.manny0730.dango.core.database.ProviderAnimeEntryEntity
import com.manny0730.dango.core.database.UnifiedWatchStatus
import com.manny0730.dango.core.preferences.NotificationScope
import com.manny0730.dango.core.preferences.TitleLanguagePreference
import com.manny0730.dango.core.preferences.UserPreferences
import com.manny0730.dango.core.security.AuthProvider
import com.manny0730.dango.data.list.WatchlistMode
import com.manny0730.dango.data.schedule.RawAiringScheduleEntry

data class ScheduledEpisodeAlert(
    val mediaKey: String,
    val episode: Int,
    val airingAtEpochSec: Long,
    val fireAtEpochSec: Long = airingAtEpochSec,
    val title: String,
    val targetProvider: AuthProvider,
    val targetProviderMediaId: Long,
    val anilistMediaId: Long?,
    val idMal: Long?,
    val notificationId: Int,
) {
    val dedupKey: String
        get() = EpisodeNotificationEvaluator.dedupKey(mediaKey, episode)

    val uniqueWorkName: String
        get() = "dango_ep_alert_${mediaKey}_ep_$episode"
}

enum class AlertSkipReason {
    DISABLED,
    SIGNED_OUT,
    INVALID_EPISODE,
    NOT_TRACKED,
    INELIGIBLE_STATUS,
    ALREADY_WATCHED,
    ALREADY_NOTIFIED,
}

sealed interface EpisodeAlertDecision {
    data class Post(
        val mediaKey: String,
        val episode: Int,
        val title: String,
        val targetProvider: AuthProvider,
        val targetProviderMediaId: Long,
        val idMal: Long?,
        val notificationId: Int,
    ) : EpisodeAlertDecision

    data class Skip(val reason: AlertSkipReason) : EpisodeAlertDecision
}

object EpisodeNotificationEvaluator {

    const val DEDUP_RETENTION_SECONDS = 7L * 24L * 3600L
    const val SCHEDULE_WINDOW_SECONDS = 48L * 3600L

    private fun eligibleStatusesFor(scope: NotificationScope): Set<UnifiedWatchStatus> =
        when (scope) {
            NotificationScope.WATCHING_AND_PLAN_TO_WATCH -> setOf(
                UnifiedWatchStatus.WATCHING,
                UnifiedWatchStatus.PLAN_TO_WATCH,
            )

            NotificationScope.WATCHING_ONLY -> setOf(
                UnifiedWatchStatus.WATCHING,
            )
        }

    /**
     * Produces a canonical key across providers so Merged Mode entries linked on both MAL and
     * AniList share a single notification and deduplication identity.
     */
    fun canonicalMediaKey(idMal: Long?, anilistMediaId: Long?): String? = when {
        idMal != null && idMal > 0L -> "mal:$idMal"
        anilistMediaId != null && anilistMediaId > 0L -> "al:$anilistMediaId"
        else -> null
    }

    fun dedupKey(mediaKey: String, episode: Int): String = "$mediaKey:$episode"

    /**
     * Deterministic positive integer ID per `(mediaKey, episode)` used for both the Android
     * notification ID and the `PendingIntent` request code so simultaneous episode airings
     * never clobber one another.
     */
    fun uniqueAlertId(mediaKey: String, episode: Int): Int {
        val raw = ((mediaKey.hashCode() * 31) + episode) and 0x7FFFFFFF
        return if (raw == 0) 1 else raw
    }

    fun pruneExpiredNotified(
        notified: Map<String, Long>,
        nowEpochSec: Long,
        retentionSeconds: Long = DEDUP_RETENTION_SECONDS,
    ): Map<String, Long> {
        if (notified.isEmpty()) return emptyMap()
        val cutoff = nowEpochSec - retentionSeconds
        return notified.filterValues { postedAt -> postedAt >= cutoff }
    }

    fun isAlreadyNotified(
        notified: Map<String, Long>,
        mediaKey: String,
        episode: Int,
        nowEpochSec: Long,
        retentionSeconds: Long = DEDUP_RETENTION_SECONDS,
    ): Boolean {
        val postedAt = notified[dedupKey(mediaKey, episode)] ?: return false
        return postedAt >= (nowEpochSec - retentionSeconds)
    }

    /**
     * Pre-fire verification run immediately before posting a notification: confirms alerts are
     * still enabled, the user is signed in, the anime is tracked in `WATCHING` or `PLAN_TO_WATCH`,
     * the episode has not yet been logged (`progress < episode`), and `(mediaKey, episode)` has
     * not already been notified within the 7-day deduplication window.
     */
    fun evaluatePreFire(
        enabled: Boolean,
        mode: WatchlistMode?,
        localEntries: List<ProviderAnimeEntryEntity>,
        mediaKey: String,
        episode: Int,
        anilistMediaId: Long?,
        idMal: Long?,
        fallbackTitle: String,
        notifiedEpisodes: Map<String, Long>,
        nowEpochSec: Long,
        scope: NotificationScope = NotificationScope.WATCHING_AND_PLAN_TO_WATCH,
        titleLanguage: TitleLanguagePreference = TitleLanguagePreference.ENGLISH,
    ): EpisodeAlertDecision {
        if (!enabled) return EpisodeAlertDecision.Skip(AlertSkipReason.DISABLED)
        if (mode == null) return EpisodeAlertDecision.Skip(AlertSkipReason.SIGNED_OUT)
        if (episode <= 0) return EpisodeAlertDecision.Skip(AlertSkipReason.INVALID_EPISODE)
        if (isAlreadyNotified(notifiedEpisodes, mediaKey, episode, nowEpochSec)) {
            return EpisodeAlertDecision.Skip(AlertSkipReason.ALREADY_NOTIFIED)
        }

        val allowedProviders = allowedProvidersForMode(mode)
        val matchingEntries = localEntries.filter { entry ->
            if (entry.mediaTypeKind != MediaTypeKind.ANIME) return@filter false
            if (entry.provider !in allowedProviders) return@filter false
            matchesCandidate(entry = entry, anilistMediaId = anilistMediaId, idMal = idMal)
        }
        if (matchingEntries.isEmpty()) {
            return EpisodeAlertDecision.Skip(AlertSkipReason.NOT_TRACKED)
        }

        if (matchingEntries.any { it.progress >= episode }) {
            return EpisodeAlertDecision.Skip(AlertSkipReason.ALREADY_WATCHED)
        }

        if (matchingEntries.any { it.userStatus == UnifiedWatchStatus.COMPLETED }) {
            return EpisodeAlertDecision.Skip(AlertSkipReason.INELIGIBLE_STATUS)
        }

        val eligibleStatuses = eligibleStatusesFor(scope)
        val primary = selectPrimaryEntry(matchingEntries)
        if (primary.userStatus !in eligibleStatuses) {
            return EpisodeAlertDecision.Skip(AlertSkipReason.INELIGIBLE_STATUS)
        }

        val resolvedTitle = primary.resolveTitle(titleLanguage).ifBlank { fallbackTitle }
        return EpisodeAlertDecision.Post(
            mediaKey = mediaKey,
            episode = episode,
            title = resolvedTitle,
            targetProvider = primary.provider,
            targetProviderMediaId = primary.providerMediaId,
            idMal = primary.idMal ?: idMal,
            notificationId = uniqueAlertId(mediaKey, episode),
        )
    }

    /**
     * Plans one-shot episode alerts strictly in the future (`airingAt > nowEpochSec`) within the
     * next [windowSeconds] (default 48h), applying [delayMinutes] (`0`, `30`, or `60`) to each
     * alert's [ScheduledEpisodeAlert.fireAtEpochSec] while strictly guarding against scheduling
     * episodes that already aired before [nowEpochSec].
     */
    fun planUpcomingAlerts(
        enabled: Boolean,
        mode: WatchlistMode?,
        localEntries: List<ProviderAnimeEntryEntity>,
        scheduleEntries: List<RawAiringScheduleEntry>,
        notifiedEpisodes: Map<String, Long>,
        nowEpochSec: Long,
        windowSeconds: Long = SCHEDULE_WINDOW_SECONDS,
        scope: NotificationScope = NotificationScope.WATCHING_AND_PLAN_TO_WATCH,
        delayMinutes: Int = 0,
        titleLanguage: TitleLanguagePreference = TitleLanguagePreference.ENGLISH,
    ): List<ScheduledEpisodeAlert> {
        if (!enabled || mode == null) return emptyList()

        val sanitizedDelayMinutes = UserPreferences.sanitizeNotificationDelayMinutes(delayMinutes)
        val delaySeconds = sanitizedDelayMinutes * 60L
        val maxAiringEpoch = nowEpochSec + windowSeconds
        val allowedProviders = allowedProvidersForMode(mode)
        val eligibleStatuses = eligibleStatusesFor(scope)
        val eligibleAnimeEntries = localEntries.filter { entry ->
            entry.mediaTypeKind == MediaTypeKind.ANIME &&
                entry.provider in allowedProviders &&
                entry.userStatus in eligibleStatuses
        }
        if (eligibleAnimeEntries.isEmpty()) return emptyList()

        val plannedByKey = LinkedHashMap<String, ScheduledEpisodeAlert>()

        fun considerCandidate(
            anilistMediaId: Long?,
            idMal: Long?,
            episode: Int,
            airingAtEpochSec: Long,
            fallbackTitle: String,
        ) {
            // Strictly future-only: never schedule alerts for episodes already aired before now,
            // even when a +30m or +60m delay offset is active.
            if (airingAtEpochSec <= nowEpochSec || airingAtEpochSec > maxAiringEpoch) return
            val mediaKey = canonicalMediaKey(idMal = idMal, anilistMediaId = anilistMediaId) ?: return
            val key = dedupKey(mediaKey, episode)
            if (key in plannedByKey) return

            val decision = evaluatePreFire(
                enabled = true,
                mode = mode,
                localEntries = localEntries,
                mediaKey = mediaKey,
                episode = episode,
                anilistMediaId = anilistMediaId,
                idMal = idMal,
                fallbackTitle = fallbackTitle,
                notifiedEpisodes = notifiedEpisodes,
                nowEpochSec = nowEpochSec,
                scope = scope,
                titleLanguage = titleLanguage,
            )
            if (decision is EpisodeAlertDecision.Post) {
                plannedByKey[key] = ScheduledEpisodeAlert(
                    mediaKey = mediaKey,
                    episode = episode,
                    airingAtEpochSec = airingAtEpochSec,
                    fireAtEpochSec = airingAtEpochSec + delaySeconds,
                    title = decision.title,
                    targetProvider = decision.targetProvider,
                    targetProviderMediaId = decision.targetProviderMediaId,
                    anilistMediaId = anilistMediaId,
                    idMal = decision.idMal,
                    notificationId = decision.notificationId,
                )
            }
        }

        // Source A: Public AniList airing schedules (covers AniList, Merged, and MAL-Only via idMal).
        for (row in scheduleEntries) {
            considerCandidate(
                anilistMediaId = row.anilistMediaId,
                idMal = row.idMal,
                episode = row.episode,
                airingAtEpochSec = row.airingAtEpochSec,
                fallbackTitle = row.resolveTitle(titleLanguage),
            )
        }

        // Source B: Local Room cached nextAiring timestamps (offline fallback / AniList-synced rows).
        for (entry in eligibleAnimeEntries) {
            val ep = entry.nextAiringEpisode ?: continue
            val airingAt = entry.nextAiringAtEpochSec ?: continue
            val alId = if (entry.provider == AuthProvider.ANILIST) entry.providerMediaId else null
            val malId = entry.idMal ?: if (entry.provider == AuthProvider.MAL) entry.providerMediaId else null
            considerCandidate(
                anilistMediaId = alId,
                idMal = malId,
                episode = ep,
                airingAtEpochSec = airingAt,
                fallbackTitle = entry.resolveTitle(titleLanguage),
            )
        }

        return plannedByKey.values.sortedWith(
            compareBy<ScheduledEpisodeAlert> { it.fireAtEpochSec }
                .thenBy { it.mediaKey }
                .thenBy { it.episode },
        )
    }

    /**
     * Determines whether an already-enqueued delayed alert (whose air time passed before
     * [nowEpochSec] but whose `+30`/`+60 min` delay offset has not yet elapsed) should be
     * preserved across routine reschedules rather than cancelled.
     */
    fun shouldPreserveExistingDelayedAlert(
        enabled: Boolean,
        mode: WatchlistMode?,
        scope: NotificationScope,
        currentDelayMinutes: Int,
        enqueuedDelayMinutes: Int?,
        airingAtEpochSec: Long?,
        mediaKey: String,
        episode: Int,
        anilistMediaId: Long?,
        idMal: Long?,
        localEntries: List<ProviderAnimeEntryEntity>,
        notifiedEpisodes: Map<String, Long>,
        nowEpochSec: Long,
    ): Boolean {
        if (!enabled || mode == null) return false
        val sanitizedDelay = UserPreferences.sanitizeNotificationDelayMinutes(currentDelayMinutes)
        if (sanitizedDelay <= 0 || enqueuedDelayMinutes != sanitizedDelay) return false
        if (airingAtEpochSec == null || airingAtEpochSec > nowEpochSec) return false

        val fireAtEpochSec = airingAtEpochSec + (sanitizedDelay * 60L)
        if (fireAtEpochSec <= nowEpochSec) return false

        val decision = evaluatePreFire(
            enabled = true,
            mode = mode,
            localEntries = localEntries,
            mediaKey = mediaKey,
            episode = episode,
            anilistMediaId = anilistMediaId,
            idMal = idMal,
            fallbackTitle = "",
            notifiedEpisodes = notifiedEpisodes,
            nowEpochSec = nowEpochSec,
            scope = scope,
        )
        return decision is EpisodeAlertDecision.Post
    }

    private fun allowedProvidersForMode(mode: WatchlistMode): Set<AuthProvider> = when (mode) {
        WatchlistMode.MAL_ONLY -> setOf(AuthProvider.MAL)
        WatchlistMode.ANILIST_ONLY -> setOf(AuthProvider.ANILIST)
        WatchlistMode.MERGED -> setOf(AuthProvider.MAL, AuthProvider.ANILIST)
    }

    private fun matchesCandidate(
        entry: ProviderAnimeEntryEntity,
        anilistMediaId: Long?,
        idMal: Long?,
    ): Boolean = when (entry.provider) {
        AuthProvider.ANILIST -> {
            (anilistMediaId != null && entry.providerMediaId == anilistMediaId) ||
                (idMal != null && entry.idMal == idMal)
        }

        AuthProvider.MAL -> {
            idMal != null && entry.providerMediaId == idMal
        }
    }

    private fun selectPrimaryEntry(
        entries: List<ProviderAnimeEntryEntity>,
    ): ProviderAnimeEntryEntity = entries.sortedWith(
        compareByDescending<ProviderAnimeEntryEntity> { it.updatedAtEpochSec }
            .thenBy { if (it.provider == AuthProvider.ANILIST) 0 else 1 },
    ).first()
}
