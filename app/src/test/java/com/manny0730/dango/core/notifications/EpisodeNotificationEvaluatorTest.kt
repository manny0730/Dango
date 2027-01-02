package com.manny0730.dango.core.notifications

import com.manny0730.dango.core.database.MediaTypeKind
import com.manny0730.dango.core.database.ProviderAnimeEntryEntity
import com.manny0730.dango.core.database.UnifiedWatchStatus
import com.manny0730.dango.core.preferences.NotificationScope
import com.manny0730.dango.core.preferences.TitleLanguagePreference
import com.manny0730.dango.core.security.AuthProvider
import com.manny0730.dango.data.list.WatchlistMode
import com.manny0730.dango.data.schedule.RawAiringScheduleEntry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class EpisodeNotificationEvaluatorTest {

    private val now = 1_800_000_000L

    @Test
    fun evaluatePreFire_firesForWatchingAndPlanToWatchAndSkipsIneligibleStatusesMangaAndWatched() {
        val watchingAnime = animeEntry(AuthProvider.ANILIST, 154587L, 52991L, UnifiedWatchStatus.WATCHING, progress = 11)
        val ptwAnime = animeEntry(AuthProvider.MAL, 57334L, 57334L, UnifiedWatchStatus.PLAN_TO_WATCH, progress = 0)
        val completedAnime = animeEntry(AuthProvider.ANILIST, 100L, 10L, UnifiedWatchStatus.COMPLETED, progress = 12)
        val onHoldAnime = animeEntry(AuthProvider.ANILIST, 101L, 11L, UnifiedWatchStatus.ON_HOLD, progress = 3)
        val droppedAnime = animeEntry(AuthProvider.ANILIST, 102L, 12L, UnifiedWatchStatus.DROPPED, progress = 1)
        val mangaSameId = ProviderAnimeEntryEntity(
            provider = AuthProvider.MAL,
            mediaTypeKind = MediaTypeKind.MANGA,
            providerMediaId = 999L,
            idMal = 999L,
            titleRomaji = "Manga Entry",
            userStatus = UnifiedWatchStatus.WATCHING,
            progress = 1,
            scoreRaw = 0.0,
            scoreNormalized10 = 0.0,
        )
        val allEntries = listOf(watchingAnime, ptwAnime, completedAnime, onHoldAnime, droppedAnime, mangaSameId)

        // WATCHING with progress (11) < episode (12) -> Post!
        val watchDecision = EpisodeNotificationEvaluator.evaluatePreFire(
            enabled = true,
            mode = WatchlistMode.MERGED,
            localEntries = allEntries,
            mediaKey = "mal:52991",
            episode = 12,
            anilistMediaId = 154587L,
            idMal = 52991L,
            fallbackTitle = "Frieren",
            notifiedEpisodes = emptyMap(),
            nowEpochSec = now,
        )
        assertTrue(watchDecision is EpisodeAlertDecision.Post)
        assertEquals(12, (watchDecision as EpisodeAlertDecision.Post).episode)

        // PLAN_TO_WATCH in MAL_ONLY with progress (0) < episode (1) -> Post!
        val ptwDecision = EpisodeNotificationEvaluator.evaluatePreFire(
            enabled = true,
            mode = WatchlistMode.MAL_ONLY,
            localEntries = allEntries,
            mediaKey = "mal:57334",
            episode = 1,
            anilistMediaId = 171018L,
            idMal = 57334L,
            fallbackTitle = "Dandadan",
            notifiedEpisodes = emptyMap(),
            nowEpochSec = now,
        )
        assertTrue(ptwDecision is EpisodeAlertDecision.Post)

        // Already watched (progress == episode) -> Skip(ALREADY_WATCHED)
        assertEquals(
            EpisodeAlertDecision.Skip(AlertSkipReason.ALREADY_WATCHED),
            EpisodeNotificationEvaluator.evaluatePreFire(
                enabled = true,
                mode = WatchlistMode.MERGED,
                localEntries = allEntries,
                mediaKey = "mal:52991",
                episode = 11,
                anilistMediaId = 154587L,
                idMal = 52991L,
                fallbackTitle = "Frieren",
                notifiedEpisodes = emptyMap(),
                nowEpochSec = now,
            ),
        )

        // COMPLETED, ON_HOLD, DROPPED -> Skip(INELIGIBLE_STATUS)
        assertEquals(
            EpisodeAlertDecision.Skip(AlertSkipReason.INELIGIBLE_STATUS),
            EpisodeNotificationEvaluator.evaluatePreFire(
                enabled = true,
                mode = WatchlistMode.ANILIST_ONLY,
                localEntries = allEntries,
                mediaKey = "mal:10",
                episode = 13,
                anilistMediaId = 100L,
                idMal = 10L,
                fallbackTitle = "Completed",
                notifiedEpisodes = emptyMap(),
                nowEpochSec = now,
            ),
        )
        assertEquals(
            EpisodeAlertDecision.Skip(AlertSkipReason.INELIGIBLE_STATUS),
            EpisodeNotificationEvaluator.evaluatePreFire(
                enabled = true,
                mode = WatchlistMode.ANILIST_ONLY,
                localEntries = allEntries,
                mediaKey = "mal:11",
                episode = 4,
                anilistMediaId = 101L,
                idMal = 11L,
                fallbackTitle = "On Hold",
                notifiedEpisodes = emptyMap(),
                nowEpochSec = now,
            ),
        )
        assertEquals(
            EpisodeAlertDecision.Skip(AlertSkipReason.INELIGIBLE_STATUS),
            EpisodeNotificationEvaluator.evaluatePreFire(
                enabled = true,
                mode = WatchlistMode.ANILIST_ONLY,
                localEntries = allEntries,
                mediaKey = "mal:12",
                episode = 2,
                anilistMediaId = 102L,
                idMal = 12L,
                fallbackTitle = "Dropped",
                notifiedEpisodes = emptyMap(),
                nowEpochSec = now,
            ),
        )

        // MANGA is never eligible -> Skip(NOT_TRACKED)
        assertEquals(
            EpisodeAlertDecision.Skip(AlertSkipReason.NOT_TRACKED),
            EpisodeNotificationEvaluator.evaluatePreFire(
                enabled = true,
                mode = WatchlistMode.MAL_ONLY,
                localEntries = allEntries,
                mediaKey = "mal:999",
                episode = 2,
                anilistMediaId = null,
                idMal = 999L,
                fallbackTitle = "Manga Entry",
                notifiedEpisodes = emptyMap(),
                nowEpochSec = now,
            ),
        )

        // Already notified within 7 days -> Skip(ALREADY_NOTIFIED)
        val dedup = mapOf("mal:52991:12" to (now - 3600L))
        assertEquals(
            EpisodeAlertDecision.Skip(AlertSkipReason.ALREADY_NOTIFIED),
            EpisodeNotificationEvaluator.evaluatePreFire(
                enabled = true,
                mode = WatchlistMode.MERGED,
                localEntries = allEntries,
                mediaKey = "mal:52991",
                episode = 12,
                anilistMediaId = 154587L,
                idMal = 52991L,
                fallbackTitle = "Frieren",
                notifiedEpisodes = dedup,
                nowEpochSec = now,
            ),
        )

        // Notifications disabled or signed out -> Skip
        assertEquals(
            EpisodeAlertDecision.Skip(AlertSkipReason.DISABLED),
            EpisodeNotificationEvaluator.evaluatePreFire(
                enabled = false,
                mode = WatchlistMode.MERGED,
                localEntries = allEntries,
                mediaKey = "mal:52991",
                episode = 12,
                anilistMediaId = 154587L,
                idMal = 52991L,
                fallbackTitle = "Frieren",
                notifiedEpisodes = emptyMap(),
                nowEpochSec = now,
            ),
        )
        assertEquals(
            EpisodeAlertDecision.Skip(AlertSkipReason.SIGNED_OUT),
            EpisodeNotificationEvaluator.evaluatePreFire(
                enabled = true,
                mode = null,
                localEntries = allEntries,
                mediaKey = "mal:52991",
                episode = 12,
                anilistMediaId = 154587L,
                idMal = 52991L,
                fallbackTitle = "Frieren",
                notifiedEpisodes = emptyMap(),
                nowEpochSec = now,
            ),
        )
    }

    @Test
    fun planUpcomingAlerts_requiresStrictlyFuture48hWindowDeduplicatesMergedAndAssignsUniqueIds() {
        val malFrieren = animeEntry(AuthProvider.MAL, 52991L, 52991L, UnifiedWatchStatus.WATCHING, progress = 11)
        val alFrieren = animeEntry(
            AuthProvider.ANILIST,
            154587L,
            52991L,
            UnifiedWatchStatus.WATCHING,
            progress = 11,
            nextEp = 12,
            nextAt = now + 7_200L,
        )
        val malDandadan = animeEntry(AuthProvider.MAL, 57334L, 57334L, UnifiedWatchStatus.PLAN_TO_WATCH, progress = 0)

        val schedule = listOf(
            // Already aired earlier today (airingAt <= now) -> MUST NOT schedule!
            RawAiringScheduleEntry(
                scheduleId = 1L,
                airingAtEpochSec = now - 600L,
                episode = 11,
                anilistMediaId = 154587L,
                idMal = 52991L,
                titleRomaji = "Frieren",
            ),
            // Future within 48h, matches both MAL + AniList -> deduplicated to ONE alert!
            RawAiringScheduleEntry(
                scheduleId = 2L,
                airingAtEpochSec = now + 7_200L,
                episode = 12,
                anilistMediaId = 154587L,
                idMal = 52991L,
                titleRomaji = "Frieren",
            ),
            // Simultaneous airing at exact same timestamp for Dandadan (MAL-only row matched by idMal).
            RawAiringScheduleEntry(
                scheduleId = 3L,
                airingAtEpochSec = now + 7_200L,
                episode = 1,
                anilistMediaId = 171018L,
                idMal = 57334L,
                titleRomaji = "Dandadan",
            ),
            // Beyond 48h window -> skipped until later sync.
            RawAiringScheduleEntry(
                scheduleId = 4L,
                airingAtEpochSec = now + (49L * 3600L),
                episode = 13,
                anilistMediaId = 154587L,
                idMal = 52991L,
                titleRomaji = "Frieren",
            ),
        )

        val planned = EpisodeNotificationEvaluator.planUpcomingAlerts(
            enabled = true,
            mode = WatchlistMode.MERGED,
            localEntries = listOf(malFrieren, alFrieren, malDandadan),
            scheduleEntries = schedule,
            notifiedEpisodes = emptyMap(),
            nowEpochSec = now,
        )

        assertEquals(2, planned.size)
        assertEquals(setOf("mal:52991", "mal:57334"), planned.map { it.mediaKey }.toSet())
        // Simultaneous releases receive distinct notificationId / PendingIntent request codes.
        assertNotEquals(planned[0].notificationId, planned[1].notificationId)

        // 7-day deduplication pruning removes stale entries and retains recent ones.
        val pruned = EpisodeNotificationEvaluator.pruneExpiredNotified(
            notified = mapOf(
                "mal:1:1" to (now - (8L * 24 * 3600)),
                "mal:2:1" to (now - (2L * 24 * 3600)),
            ),
            nowEpochSec = now,
        )
        assertEquals(setOf("mal:2:1"), pruned.keys)
    }

    @Test
    fun notificationScopeAndDelayOffset_enforceWatchingOnlyDelayShiftAndPastEpisodeGuard() {
        val watchingAnime = animeEntry(AuthProvider.ANILIST, 154587L, 52991L, UnifiedWatchStatus.WATCHING, progress = 11)
        val ptwAnime = animeEntry(AuthProvider.MAL, 57334L, 57334L, UnifiedWatchStatus.PLAN_TO_WATCH, progress = 0)
        val allEntries = listOf(watchingAnime, ptwAnime)

        val schedule = listOf(
            // Aired 15 minutes ago: even with +30 min or +60 min delay, past-episode guard MUST skip!
            RawAiringScheduleEntry(
                scheduleId = 10L,
                airingAtEpochSec = now - 900L,
                episode = 12,
                anilistMediaId = 154587L,
                idMal = 52991L,
                titleRomaji = "Sousou no Frieren",
            ),
            // Future Watching episode (+1h)
            RawAiringScheduleEntry(
                scheduleId = 11L,
                airingAtEpochSec = now + 3_600L,
                episode = 13,
                anilistMediaId = 154587L,
                idMal = 52991L,
                titleRomaji = "Sousou no Frieren",
            ),
            // Future Plan to Watch episode (+2h)
            RawAiringScheduleEntry(
                scheduleId = 12L,
                airingAtEpochSec = now + 7_200L,
                episode = 1,
                anilistMediaId = 171018L,
                idMal = 57334L,
                titleRomaji = "Dandadan",
            ),
        )

        // WATCHING_ONLY skips PLAN_TO_WATCH and shifts fireAtEpochSec by +30 min (1800s).
        val watchingOnly30m = EpisodeNotificationEvaluator.planUpcomingAlerts(
            enabled = true,
            mode = WatchlistMode.MERGED,
            localEntries = allEntries,
            scheduleEntries = schedule,
            notifiedEpisodes = emptyMap(),
            nowEpochSec = now,
            scope = NotificationScope.WATCHING_ONLY,
            delayMinutes = 30,
        )
        assertEquals(1, watchingOnly30m.size)
        assertEquals("mal:52991", watchingOnly30m.single().mediaKey)
        assertEquals(13, watchingOnly30m.single().episode)
        assertEquals(now + 3_600L, watchingOnly30m.single().airingAtEpochSec)
        assertEquals(now + 3_600L + 1_800L, watchingOnly30m.single().fireAtEpochSec)

        // WATCHING_AND_PLAN_TO_WATCH with +60 min (3600s) includes both future shows, still skipping past ep 12.
        val both60m = EpisodeNotificationEvaluator.planUpcomingAlerts(
            enabled = true,
            mode = WatchlistMode.MERGED,
            localEntries = allEntries,
            scheduleEntries = schedule,
            notifiedEpisodes = emptyMap(),
            nowEpochSec = now,
            scope = NotificationScope.WATCHING_AND_PLAN_TO_WATCH,
            delayMinutes = 60,
        )
        assertEquals(2, both60m.size)
        assertEquals(now + 3_600L + 3_600L, both60m[0].fireAtEpochSec)
        assertEquals(now + 7_200L + 3_600L, both60m[1].fireAtEpochSec)

        // evaluatePreFire honors WATCHING_ONLY directly at fire time.
        assertEquals(
            EpisodeAlertDecision.Skip(AlertSkipReason.INELIGIBLE_STATUS),
            EpisodeNotificationEvaluator.evaluatePreFire(
                enabled = true,
                mode = WatchlistMode.MERGED,
                localEntries = allEntries,
                mediaKey = "mal:57334",
                episode = 1,
                anilistMediaId = 171018L,
                idMal = 57334L,
                fallbackTitle = "Dandadan",
                notifiedEpisodes = emptyMap(),
                nowEpochSec = now,
                scope = NotificationScope.WATCHING_ONLY,
                titleLanguage = TitleLanguagePreference.ROMAJI,
            ),
        )
    }

    @Test
    fun shouldPreserveExistingDelayedAlert_keepsValidWaitingAlertAndCancelsIneligibleOrExpired() {
        val watching = animeEntry(AuthProvider.ANILIST, 154587L, 52991L, UnifiedWatchStatus.WATCHING, progress = 11)
        val ptw = animeEntry(AuthProvider.MAL, 57334L, 57334L, UnifiedWatchStatus.PLAN_TO_WATCH, progress = 0)
        val entries = listOf(watching, ptw)
        val airedTenMinAgo = now - 600L

        // Legitimately waiting out +30 min delay (20 min remaining) while eligible -> preserve!
        assertTrue(
            EpisodeNotificationEvaluator.shouldPreserveExistingDelayedAlert(
                enabled = true,
                mode = WatchlistMode.MERGED,
                scope = NotificationScope.WATCHING_AND_PLAN_TO_WATCH,
                currentDelayMinutes = 30,
                enqueuedDelayMinutes = 30,
                airingAtEpochSec = airedTenMinAgo,
                mediaKey = "mal:52991",
                episode = 12,
                anilistMediaId = 154587L,
                idMal = 52991L,
                localEntries = entries,
                notifiedEpisodes = emptyMap(),
                nowEpochSec = now,
            ),
        )

        // Switching scope to WATCHING_ONLY cancels an already-waiting PLAN_TO_WATCH delayed alert.
        assertFalse(
            EpisodeNotificationEvaluator.shouldPreserveExistingDelayedAlert(
                enabled = true,
                mode = WatchlistMode.MERGED,
                scope = NotificationScope.WATCHING_ONLY,
                currentDelayMinutes = 30,
                enqueuedDelayMinutes = 30,
                airingAtEpochSec = airedTenMinAgo,
                mediaKey = "mal:57334",
                episode = 1,
                anilistMediaId = 171018L,
                idMal = 57334L,
                localEntries = entries,
                notifiedEpisodes = emptyMap(),
                nowEpochSec = now,
            ),
        )

        // Delay already expired (aired 40 min ago with +30 min delay) -> do NOT preserve.
        assertFalse(
            EpisodeNotificationEvaluator.shouldPreserveExistingDelayedAlert(
                enabled = true,
                mode = WatchlistMode.MERGED,
                scope = NotificationScope.WATCHING_AND_PLAN_TO_WATCH,
                currentDelayMinutes = 30,
                enqueuedDelayMinutes = 30,
                airingAtEpochSec = now - 2_400L,
                mediaKey = "mal:52991",
                episode = 12,
                anilistMediaId = 154587L,
                idMal = 52991L,
                localEntries = entries,
                notifiedEpisodes = emptyMap(),
                nowEpochSec = now,
            ),
        )

        // Changing delay preference (enqueued 60m != current 30m) -> do NOT preserve stale job.
        assertFalse(
            EpisodeNotificationEvaluator.shouldPreserveExistingDelayedAlert(
                enabled = true,
                mode = WatchlistMode.MERGED,
                scope = NotificationScope.WATCHING_AND_PLAN_TO_WATCH,
                currentDelayMinutes = 30,
                enqueuedDelayMinutes = 60,
                airingAtEpochSec = airedTenMinAgo,
                mediaKey = "mal:52991",
                episode = 12,
                anilistMediaId = 154587L,
                idMal = 52991L,
                localEntries = entries,
                notifiedEpisodes = emptyMap(),
                nowEpochSec = now,
            ),
        )
    }

    private fun animeEntry(
        provider: AuthProvider,
        mediaId: Long,
        idMal: Long?,
        status: UnifiedWatchStatus,
        progress: Int,
        nextEp: Int? = null,
        nextAt: Long? = null,
    ) = ProviderAnimeEntryEntity(
        provider = provider,
        mediaTypeKind = MediaTypeKind.ANIME,
        providerMediaId = mediaId,
        idMal = idMal,
        titleRomaji = "Show #$mediaId",
        userStatus = status,
        progress = progress,
        scoreRaw = 0.0,
        scoreNormalized10 = 0.0,
        nextAiringEpisode = nextEp,
        nextAiringAtEpochSec = nextAt,
    )
}
