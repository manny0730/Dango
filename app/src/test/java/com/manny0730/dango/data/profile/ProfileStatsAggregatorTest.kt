package com.manny0730.dango.data.profile

import com.manny0730.dango.core.database.MediaTypeKind
import com.manny0730.dango.core.database.ProviderAnimeEntryEntity
import com.manny0730.dango.core.database.UnifiedWatchStatus
import com.manny0730.dango.core.security.AuthProvider
import com.manny0730.dango.data.list.LinkedProviderPart
import com.manny0730.dango.data.list.MismatchInfo
import com.manny0730.dango.data.list.ReconciledWatchlistItem
import com.manny0730.dango.data.list.WatchlistMode
import com.manny0730.dango.data.list.WatchlistReconciler
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ProfileStatsAggregatorTest {

    @Test
    fun aggregateMergedProfileStats_deduplicatesLinkedEntriesAndComputesNonDoubleCountedWatchTime() {
        // One linked show present on BOTH MAL and AniList (idMal = 52991), plus one MAL-only show (idMal = 99999).
        val malFrieren = entity(
            provider = AuthProvider.MAL,
            kind = MediaTypeKind.ANIME,
            id = 52991L,
            idMal = 52991L,
            status = UnifiedWatchStatus.COMPLETED,
            progress = 28,
            score10 = 9.0,
        )
        val alFrieren = entity(
            provider = AuthProvider.ANILIST,
            kind = MediaTypeKind.ANIME,
            id = 154587L,
            idMal = 52991L,
            status = UnifiedWatchStatus.COMPLETED,
            progress = 28,
            score10 = 9.5,
            updatedAt = 200L,
        )
        val malOnlyShow = entity(
            provider = AuthProvider.MAL,
            kind = MediaTypeKind.ANIME,
            id = 99999L,
            idMal = 99999L,
            status = UnifiedWatchStatus.WATCHING,
            progress = 6,
            score10 = 7.5,
        )

        val mergedAnime = WatchlistReconciler.reconcile(
            mode = WatchlistMode.MERGED,
            entries = listOf(malFrieren, alFrieren, malOnlyShow),
            linkMaps = emptyList(),
            pendingMutations = emptyList(),
            mediaTypeKind = MediaTypeKind.ANIME,
        )
        assertEquals(2, mergedAnime.size) // Linked Frieren counted ONCE + MAL-only show

        val malRemote = ProviderProfileSnapshot(
            provider = AuthProvider.MAL,
            userId = 1L,
            username = "MalUser",
            animeStats = MediaStatsSnapshot(
                totalCount = 2,
                unitsCompleted = 34,
                daysWatched = 0.68, // 0.02 days/ep
                meanScore10 = 8.25,
            ),
        )
        val alRemote = ProviderProfileSnapshot(
            provider = AuthProvider.ANILIST,
            userId = 2L,
            username = "AlUser",
            animeStats = MediaStatsSnapshot(
                totalCount = 1,
                unitsCompleted = 28,
                daysWatched = 0.50, // exact minutesWatched / 1440 for AniList entries
                meanScore10 = 9.5,
                topGenres = listOf(GenreStat("Fantasy", 1)),
            ),
        )

        val bundle = ProfileStatsAggregator.aggregateMergedProfileStats(
            mergedAnime = mergedAnime,
            mergedManga = emptyList(),
            malRemote = malRemote,
            anilistRemote = alRemote,
        )

        // Unique anime = 2 (NOT 3), episodes = 28 + 6 = 34 (NOT 62)
        assertEquals(2, bundle.animeStats.totalCount)
        assertEquals(34, bundle.animeStats.unitsCompleted)
        assertEquals(1, bundle.animeStats.statusDistribution.completed)
        assertEquals(1, bundle.animeStats.statusDistribution.watching)
        // Deduplicated mean score: (9.5 + 7.5) / 2 = 8.5
        assertEquals(8.5, bundle.animeStats.meanScore10, 0.001)
        // Watch-time = AniList exact 0.50 + MAL-only 6 eps * (0.68/34 = 0.02 days/ep) = 0.62 (NOT 0.50 + 0.68 = 1.18)
        assertEquals(0.62, bundle.animeStats.daysWatched!!, 0.001)
    }

    @Test
    fun computeLocalMediaStats_computesMalMangaStatsStrictlyFromMalMangaRows() {
        val entries = listOf(
            entity(AuthProvider.MAL, MediaTypeKind.MANGA, 1L, 1L, UnifiedWatchStatus.WATCHING, progress = 40, volumes = 5, score10 = 8.0),
            entity(AuthProvider.MAL, MediaTypeKind.MANGA, 2L, 2L, UnifiedWatchStatus.COMPLETED, progress = 120, volumes = 14, score10 = 9.0),
            entity(AuthProvider.MAL, MediaTypeKind.MANGA, 3L, 3L, UnifiedWatchStatus.PLAN_TO_WATCH, progress = 0, volumes = 0, score10 = 0.0),
            // Must be ignored (different media kind or provider)
            entity(AuthProvider.MAL, MediaTypeKind.ANIME, 10L, 10L, UnifiedWatchStatus.COMPLETED, progress = 24, score10 = 10.0),
            entity(AuthProvider.ANILIST, MediaTypeKind.MANGA, 20L, 1L, UnifiedWatchStatus.COMPLETED, progress = 999, volumes = 99, score10 = 5.0),
        )

        val malManga = ProfileStatsAggregator.computeLocalMediaStats(
            entries = entries,
            provider = AuthProvider.MAL,
            mediaTypeKind = MediaTypeKind.MANGA,
        )

        assertTrue(malManga.isLocalComputed)
        assertEquals(3, malManga.totalCount)
        assertEquals(160, malManga.unitsCompleted)
        assertEquals(19, malManga.volumesRead)
        assertEquals(1, malManga.statusDistribution.watching)
        assertEquals(1, malManga.statusDistribution.completed)
        assertEquals(1, malManga.statusDistribution.planToWatch)
        assertEquals(8.5, malManga.meanScore10, 0.001) // Unrated entry excluded
    }

    @Test
    fun computeSyncHealth_countsActiveMismatchesAcrossAnimeAndMangaAndPendingMutations() {
        val divergedAnime = ReconciledWatchlistItem(
            groupId = "auto:ANIME:mal:1",
            mediaTypeKind = MediaTypeKind.ANIME,
            displayTitle = "Diverged Anime",
            coverUrl = null,
            effectiveStatus = UnifiedWatchStatus.WATCHING,
            effectiveProgress = 10,
            effectiveTotalEpisodes = 24,
            effectiveScoreNormalized10 = 8.0,
            effectiveIsRewatching = false,
            updatedAtEpochSec = 100L,
            primaryDisplayProvider = AuthProvider.ANILIST,
            malParts = emptyList(),
            anilistParts = emptyList(),
            mismatch = MismatchInfo(
                hasEpisodeCountMismatch = false,
                malTotalEpisodes = 24,
                anilistTotalEpisodes = 24,
                hasProgressDivergence = true,
                hasStatusDivergence = false,
                malProgress = 8,
                anilistProgress = 10,
                malStatus = UnifiedWatchStatus.WATCHING,
                anilistStatus = UnifiedWatchStatus.WATCHING,
                malIsRewatching = false,
                anilistIsRewatching = false,
            ),
            isManualOverride = false,
            isExplicitlyUnlinked = false,
            hasPendingSync = false,
            singleSourceProvider = null,
        )
        val syncedManga = divergedAnime.copy(
            groupId = "auto:MANGA:mal:2",
            mediaTypeKind = MediaTypeKind.MANGA,
            mismatch = null,
        )

        val unhealthy = ProfileStatsAggregator.computeSyncHealth(
            mergedAnime = listOf(divergedAnime),
            mergedManga = listOf(syncedManga),
            pendingMutationCount = 2,
        )
        assertFalse(unhealthy.isHealthy)
        assertEquals(1, unhealthy.mismatchCount)
        assertEquals(2, unhealthy.pendingMutationCount)

        val healthy = ProfileStatsAggregator.computeSyncHealth(
            mergedAnime = emptyList(),
            mergedManga = listOf(syncedManga),
            pendingMutationCount = 0,
        )
        assertTrue(healthy.isHealthy)
    }

    @Test
    fun computeYearToDate_coalescesDatesAcrossLinkedSidesAndCountsUniqueTitlesInCurrentYear() {
        // Linked anime where ONLY AniList holds startedAt (2027) and ONLY MAL holds completedAt (2027).
        val malLinked = entity(
            provider = AuthProvider.MAL,
            kind = MediaTypeKind.ANIME,
            id = 52991L,
            idMal = 52991L,
            status = UnifiedWatchStatus.COMPLETED,
            progress = 28,
            startedAtIso = null,
            completedAtIso = "2027-02-14",
        )
        val alLinked = entity(
            provider = AuthProvider.ANILIST,
            kind = MediaTypeKind.ANIME,
            id = 154587L,
            idMal = 52991L,
            status = UnifiedWatchStatus.COMPLETED,
            progress = 28,
            startedAtIso = "2027-01-03",
            completedAtIso = null,
        )
        // Prior year anime (2026) -> must NOT count toward 2027.
        val lastYearAnime = entity(
            provider = AuthProvider.MAL,
            kind = MediaTypeKind.ANIME,
            id = 100L,
            idMal = 100L,
            status = UnifiedWatchStatus.COMPLETED,
            progress = 12,
            startedAtIso = "2026-10-01",
            completedAtIso = "2026-12-31",
        )
        // Invalid partial date -> ignored cleanly.
        val badDateAnime = entity(
            provider = AuthProvider.MAL,
            kind = MediaTypeKind.ANIME,
            id = 101L,
            idMal = 101L,
            status = UnifiedWatchStatus.WATCHING,
            progress = 2,
            startedAtIso = "2027",
            completedAtIso = "0000-00-00",
        )
        // Manga started in 2027, not yet finished.
        val manga2027 = entity(
            provider = AuthProvider.ANILIST,
            kind = MediaTypeKind.MANGA,
            id = 30002L,
            idMal = 2L,
            status = UnifiedWatchStatus.WATCHING,
            progress = 15,
            startedAtIso = "2027-01-01",
            completedAtIso = null,
        )

        val linkedItem = ReconciledWatchlistItem(
            groupId = "auto:ANIME:mal:52991",
            mediaTypeKind = MediaTypeKind.ANIME,
            displayTitle = "Frieren",
            coverUrl = null,
            effectiveStatus = UnifiedWatchStatus.COMPLETED,
            effectiveProgress = 28,
            effectiveTotalEpisodes = 28,
            effectiveScoreNormalized10 = 9.0,
            effectiveIsRewatching = false,
            // Deliberately null on effective fields to verify part-level coalescing!
            effectiveStartedAtIso = null,
            effectiveCompletedAtIso = null,
            updatedAtEpochSec = 100L,
            primaryDisplayProvider = AuthProvider.MAL,
            malParts = listOf(LinkedProviderPart(malLinked)),
            anilistParts = listOf(LinkedProviderPart(alLinked)),
            mismatch = null,
            isManualOverride = false,
            isExplicitlyUnlinked = false,
            hasPendingSync = false,
            singleSourceProvider = null,
        )
        val mergedRest = WatchlistReconciler.reconcile(
            mode = WatchlistMode.MERGED,
            entries = listOf(lastYearAnime, badDateAnime),
            linkMaps = emptyList(),
            pendingMutations = emptyList(),
            mediaTypeKind = MediaTypeKind.ANIME,
        )
        val mergedManga = WatchlistReconciler.reconcile(
            mode = WatchlistMode.MERGED,
            entries = listOf(manga2027),
            linkMaps = emptyList(),
            pendingMutations = emptyList(),
            mediaTypeKind = MediaTypeKind.MANGA,
        )

        val ytd = ProfileStatsAggregator.computeYearToDate(
            animeItems = listOf(linkedItem) + mergedRest,
            mangaItems = mergedManga,
            year = 2027,
        )

        assertEquals(2027, ytd.year)
        assertEquals(1, ytd.animeStarted)
        assertEquals(1, ytd.animeCompleted)
        assertEquals(1, ytd.mangaStarted)
        assertEquals(0, ytd.mangaCompleted)
        assertEquals(2, ytd.totalStarted)
        assertEquals(1, ytd.totalCompleted)
    }

    private fun entity(
        provider: AuthProvider,
        kind: MediaTypeKind,
        id: Long,
        idMal: Long?,
        status: UnifiedWatchStatus,
        progress: Int,
        volumes: Int = 0,
        score10: Double = 0.0,
        updatedAt: Long = 100L,
        startedAtIso: String? = null,
        completedAtIso: String? = null,
    ) = ProviderAnimeEntryEntity(
        provider = provider,
        mediaTypeKind = kind,
        providerMediaId = id,
        idMal = idMal,
        titleRomaji = "Title #$id",
        userStatus = status,
        progress = progress,
        progressVolumes = volumes,
        scoreRaw = score10,
        scoreNormalized10 = score10,
        updatedAtEpochSec = updatedAt,
        startedAtIso = startedAtIso,
        completedAtIso = completedAtIso,
    )
}
