package com.manny0730.dango.data.list

import com.manny0730.dango.core.database.MediaTypeKind
import com.manny0730.dango.core.database.UnifiedWatchStatus
import com.manny0730.dango.core.security.AuthProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class WatchlistDisplayHelpersTest {

    @Test
    fun quickMoveOptions_adaptsLabelsForMalAniListMergedAndAnimeVsManga() {
        // MAL Anime (currently Watching -> excludes Watching)
        val malAnime = WatchlistDisplayHelpers.quickMoveOptions(
            currentStatus = UnifiedWatchStatus.WATCHING,
            mode = WatchlistMode.MAL_ONLY,
            mediaTypeKind = MediaTypeKind.ANIME,
        )
        assertEquals(
            listOf("Plan to Watch", "On Hold", "Completed", "Dropped"),
            malAnime.map { it.label },
        )
        assertFalse(malAnime.any { it.status == UnifiedWatchStatus.WATCHING })

        // MAL Manga (currently Completed -> excludes Completed)
        val malManga = WatchlistDisplayHelpers.quickMoveOptions(
            currentStatus = UnifiedWatchStatus.COMPLETED,
            mode = WatchlistMode.MAL_ONLY,
            mediaTypeKind = MediaTypeKind.MANGA,
        )
        assertEquals(
            listOf("Reading", "Plan to Read", "On Hold", "Dropped"),
            malManga.map { it.label },
        )
        assertFalse(malManga.any { it.status == UnifiedWatchStatus.COMPLETED })

        // AniList Anime (uses Paused + Planning)
        val alAnime = WatchlistDisplayHelpers.quickMoveOptions(
            currentStatus = UnifiedWatchStatus.DROPPED,
            mode = WatchlistMode.ANILIST_ONLY,
            mediaTypeKind = MediaTypeKind.ANIME,
        )
        assertEquals(
            listOf("Watching", "Planning", "Paused", "Completed"),
            alAnime.map { it.label },
        )

        // AniList Manga (uses Reading + Planning + Paused)
        val alManga = WatchlistDisplayHelpers.quickMoveOptions(
            currentStatus = UnifiedWatchStatus.ON_HOLD,
            mode = WatchlistMode.ANILIST_ONLY,
            mediaTypeKind = MediaTypeKind.MANGA,
        )
        assertEquals(
            listOf("Reading", "Planning", "Completed", "Dropped"),
            alManga.map { it.label },
        )

        // Merged Anime & Manga
        val mergedAnime = WatchlistDisplayHelpers.quickMoveOptions(
            currentStatus = UnifiedWatchStatus.PLAN_TO_WATCH,
            mode = WatchlistMode.MERGED,
            mediaTypeKind = MediaTypeKind.ANIME,
        )
        assertEquals(
            listOf("Watching", "On Hold", "Completed", "Dropped"),
            mergedAnime.map { it.label },
        )

        val mergedManga = WatchlistDisplayHelpers.quickMoveOptions(
            currentStatus = UnifiedWatchStatus.WATCHING,
            mode = WatchlistMode.MERGED,
            mediaTypeKind = MediaTypeKind.MANGA,
        )
        assertEquals(
            listOf("Plan to Read", "On Hold", "Completed", "Dropped"),
            mergedManga.map { it.label },
        )
    }

    @Test
    fun airingDisplayInfo_enforcesStalenessGuardAndComputesBehindCount() {
        val now = 1_800_000_000L

        // Stale or exact-now airing timestamps are hidden completely.
        assertNull(
            WatchlistDisplayHelpers.computeAiringDisplayInfo(
                nextAiringEpisode = 11,
                nextAiringAtEpochSec = now,
                currentProgress = 8,
                status = UnifiedWatchStatus.WATCHING,
                nowEpochSec = now,
            ),
        )
        assertNull(
            WatchlistDisplayHelpers.computeAiringDisplayInfo(
                nextAiringEpisode = 11,
                nextAiringAtEpochSec = now - 300L,
                currentProgress = 8,
                status = UnifiedWatchStatus.WATCHING,
                nowEpochSec = now,
            ),
        )

        // Future airing with 1 episode behind (next Ep 11 -> 10 aired, watched 9 -> 1 behind)
        val futureDays = WatchlistDisplayHelpers.computeAiringDisplayInfo(
            nextAiringEpisode = 11,
            nextAiringAtEpochSec = now + (6 * 86_400L) + (14 * 3_600L) + 120L,
            currentProgress = 9,
            status = UnifiedWatchStatus.WATCHING,
            nowEpochSec = now,
        )
        assertNotNull(futureDays)
        assertEquals("Ep 11 in 6d 14h", futureDays!!.countdownText)
        assertEquals(1, futureDays.episodesBehind)

        // Caught up (watched 10 of 10 aired -> 0 behind)
        val caughtUp = WatchlistDisplayHelpers.computeAiringDisplayInfo(
            nextAiringEpisode = 11,
            nextAiringAtEpochSec = now + (4 * 3_600L) + (15 * 60L),
            currentProgress = 10,
            status = UnifiedWatchStatus.WATCHING,
            nowEpochSec = now,
        )
        assertNotNull(caughtUp)
        assertEquals("Ep 11 in 4h 15m", caughtUp!!.countdownText)
        assertEquals(0, caughtUp.episodesBehind)

        // Completed entry never shows behind count
        val completed = WatchlistDisplayHelpers.computeAiringDisplayInfo(
            nextAiringEpisode = 11,
            nextAiringAtEpochSec = now + 900L,
            currentProgress = 5,
            status = UnifiedWatchStatus.COMPLETED,
            nowEpochSec = now,
        )
        assertNotNull(completed)
        assertEquals("Ep 11 in 15m", completed!!.countdownText)
        assertEquals(0, completed.episodesBehind)
    }

    @Test
    fun filterAndSortItems_matchesRomajiAndEnglishTitlesAndRespectsSortOrder() {
        val items = listOf(
            sampleItem("1", "Frieren: Beyond Journey's End", listOf("Sousou no Frieren", "Frieren: Beyond Journey's End"), 9.5, 20, 300L, UnifiedWatchStatus.WATCHING),
            sampleItem("2", "Apothecary Diaries", listOf("Kusuriya no Hitorigoto", "Apothecary Diaries"), 9.0, 24, 500L, UnifiedWatchStatus.COMPLETED),
            sampleItem("3", "Bocchi the Rock!", listOf("Bocchi the Rock!"), 8.5, 12, 100L, UnifiedWatchStatus.WATCHING),
        )

        // Romaji query finds English-displayed Frieren
        val romajiMatch = WatchlistDisplayHelpers.filterAndSortItems(
            items = items,
            statusFilter = null,
            query = "sousou",
            sortOption = WatchlistSortOption.LAST_UPDATED,
        )
        assertEquals(listOf("1"), romajiMatch.map { it.groupId })

        // Sort by Title across All
        val byTitle = WatchlistDisplayHelpers.filterAndSortItems(
            items = items,
            statusFilter = null,
            query = "",
            sortOption = WatchlistSortOption.TITLE,
        )
        assertEquals(listOf("2", "3", "1"), byTitle.map { it.groupId })

        // Sort by Score
        val byScore = WatchlistDisplayHelpers.filterAndSortItems(
            items = items,
            statusFilter = null,
            query = "",
            sortOption = WatchlistSortOption.SCORE,
        )
        assertEquals(listOf("1", "2", "3"), byScore.map { it.groupId })

        // Sort by Progress
        val byProgress = WatchlistDisplayHelpers.filterAndSortItems(
            items = items,
            statusFilter = null,
            query = "",
            sortOption = WatchlistSortOption.PROGRESS,
        )
        assertEquals(listOf("2", "1", "3"), byProgress.map { it.groupId })
    }

    @Test
    fun nextToAirSort_ordersUpcomingSoonestFirstAheadOfStaleAndNullAndEnforcesModeFallback() {
        val now = 1_800_000_000L
        val items = listOf(
            sampleItem("finished_recent", "Finished Recent", listOf("Finished Recent"), 9.0, 24, 900L, UnifiedWatchStatus.WATCHING),
            sampleItem("airing_later", "Airing in 3d", listOf("Airing in 3d"), 8.0, 5, 100L, UnifiedWatchStatus.WATCHING)
                .copy(nextAiringEpisode = 6, nextAiringAtEpochSec = now + (3 * 86_400L)),
            sampleItem("stale_airing", "Stale Timer", listOf("Stale Timer"), 8.0, 10, 700L, UnifiedWatchStatus.WATCHING)
                .copy(nextAiringEpisode = 11, nextAiringAtEpochSec = now - 120L),
            sampleItem("airing_soonest", "Airing in 2h", listOf("Airing in 2h"), 8.5, 9, 50L, UnifiedWatchStatus.WATCHING)
                .copy(nextAiringEpisode = 10, nextAiringAtEpochSec = now + 7_200L),
            sampleItem("mal_only_older", "MAL Only Show", listOf("MAL Only Show"), 7.5, 3, 200L, UnifiedWatchStatus.WATCHING),
        )

        val sorted = WatchlistDisplayHelpers.filterAndSortItems(
            items = items,
            statusFilter = null,
            query = "",
            sortOption = WatchlistSortOption.NEXT_TO_AIR,
            nowEpochSec = now,
        )

        // Upcoming ascending first, then stale/finished/MAL-only by updatedAt descending.
        assertEquals(
            listOf("airing_soonest", "airing_later", "finished_recent", "stale_airing", "mal_only_older"),
            sorted.map { it.groupId },
        )

        // Visibility & automatic fallback rules across modes and media kinds.
        assertEquals(
            true,
            WatchlistSortOption.NEXT_TO_AIR in WatchlistDisplayHelpers.availableSortOptions(
                WatchlistMode.ANILIST_ONLY,
                MediaTypeKind.ANIME,
            ),
        )
        assertEquals(
            true,
            WatchlistSortOption.NEXT_TO_AIR in WatchlistDisplayHelpers.availableSortOptions(
                WatchlistMode.MERGED,
                MediaTypeKind.ANIME,
            ),
        )
        assertFalse(
            WatchlistSortOption.NEXT_TO_AIR in WatchlistDisplayHelpers.availableSortOptions(
                WatchlistMode.MAL_ONLY,
                MediaTypeKind.ANIME,
            ),
        )
        assertFalse(
            WatchlistSortOption.NEXT_TO_AIR in WatchlistDisplayHelpers.availableSortOptions(
                WatchlistMode.MERGED,
                MediaTypeKind.MANGA,
            ),
        )
        assertEquals(
            WatchlistSortOption.LAST_UPDATED,
            WatchlistDisplayHelpers.effectiveSortOption(
                WatchlistSortOption.NEXT_TO_AIR,
                WatchlistMode.MAL_ONLY,
                MediaTypeKind.ANIME,
            ),
        )
        assertEquals(
            WatchlistSortOption.LAST_UPDATED,
            WatchlistDisplayHelpers.effectiveSortOption(
                WatchlistSortOption.NEXT_TO_AIR,
                WatchlistMode.ANILIST_ONLY,
                MediaTypeKind.MANGA,
            ),
        )
        assertEquals(
            WatchlistSortOption.NEXT_TO_AIR,
            WatchlistDisplayHelpers.effectiveSortOption(
                WatchlistSortOption.NEXT_TO_AIR,
                WatchlistMode.MERGED,
                MediaTypeKind.ANIME,
            ),
        )
    }

    private fun sampleItem(
        id: String,
        title: String,
        searchTitles: List<String>,
        score: Double,
        progress: Int,
        updatedAt: Long,
        status: UnifiedWatchStatus,
    ) = ReconciledWatchlistItem(
        groupId = id,
        mediaTypeKind = MediaTypeKind.ANIME,
        displayTitle = title,
        searchTitles = searchTitles,
        coverUrl = null,
        effectiveStatus = status,
        effectiveProgress = progress,
        effectiveTotalEpisodes = 24,
        effectiveScoreNormalized10 = score,
        effectiveIsRewatching = false,
        updatedAtEpochSec = updatedAt,
        primaryDisplayProvider = AuthProvider.MAL,
        malParts = emptyList(),
        anilistParts = emptyList(),
        mismatch = null,
        isManualOverride = false,
        isExplicitlyUnlinked = false,
        hasPendingSync = false,
        singleSourceProvider = null,
    )
}
