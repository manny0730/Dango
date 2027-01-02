package com.manny0730.dango.data.list

import com.manny0730.dango.core.database.MediaLinkMapEntity
import com.manny0730.dango.core.database.MediaTypeKind
import com.manny0730.dango.core.database.ProviderAnimeEntryEntity
import com.manny0730.dango.core.database.UnifiedWatchStatus
import com.manny0730.dango.core.security.AuthProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WatchlistReconcilerTest {

    @Test
    fun mergedMode_autoMatchesByIdMalAndKeepsSingleSourceSeamless() {
        val malShared = entry(
            provider = AuthProvider.MAL,
            mediaId = 52991L,
            idMal = 52991L,
            title = "Frieren",
            episodes = 28,
            progress = 14,
            updatedAt = 200L,
        )
        val alShared = entry(
            provider = AuthProvider.ANILIST,
            mediaId = 154587L,
            idMal = 52991L,
            title = "Frieren",
            episodes = 28,
            progress = 14,
            updatedAt = 100L,
            nextAiringEpisode = 15,
            nextAiringAtEpochSec = 1_900_000_000L,
        )
        val malOnly = entry(
            provider = AuthProvider.MAL,
            mediaId = 999L,
            idMal = 999L,
            title = "MAL Only Show",
            episodes = 12,
            progress = 3,
        )
        val alOnly = entry(
            provider = AuthProvider.ANILIST,
            mediaId = 888L,
            idMal = null,
            title = "AniList Only Show",
            episodes = 12,
            progress = 5,
        )

        val result = WatchlistReconciler.reconcile(
            mode = WatchlistMode.MERGED,
            entries = listOf(malShared, alShared, malOnly, alOnly),
            linkMaps = emptyList(),
            pendingMutations = emptyList(),
            mediaTypeKind = MediaTypeKind.ANIME,
        )

        assertEquals(3, result.size)

        val merged = result.first { it.displayTitle == "Frieren" }
        assertTrue(merged.isLinkedAcrossProviders)
        assertNull(merged.singleSourceProvider)
        assertNull(merged.mismatch)
        assertEquals(14, merged.effectiveProgress)
        assertEquals(28, merged.effectiveTotalEpisodes)
        // AniList airing info is preserved even when MAL has newer updatedAtEpochSec.
        assertEquals(AuthProvider.MAL, merged.primaryDisplayProvider)
        assertEquals(15, merged.nextAiringEpisode)
        assertEquals(1_900_000_000L, merged.nextAiringAtEpochSec)

        val singleMal = result.first { it.displayTitle == "MAL Only Show" }
        assertEquals(AuthProvider.MAL, singleMal.singleSourceProvider)
        assertNull(singleMal.mismatch)

        val singleAl = result.first { it.displayTitle == "AniList Only Show" }
        assertEquals(AuthProvider.ANILIST, singleAl.singleSourceProvider)
        assertNull(singleAl.mismatch)
    }

    @Test
    fun mergedMode_mediaTypeKindIsolationPreventsSameIdCollisionBetweenAnimeAndManga() {
        val malAnimeId1 = entry(
            provider = AuthProvider.MAL,
            mediaTypeKind = MediaTypeKind.ANIME,
            mediaId = 1L,
            idMal = 1L,
            title = "Cowboy Bebop",
            episodes = 26,
            progress = 10,
        )
        val alAnimeId1 = entry(
            provider = AuthProvider.ANILIST,
            mediaTypeKind = MediaTypeKind.ANIME,
            mediaId = 1L,
            idMal = 1L,
            title = "Cowboy Bebop",
            episodes = 26,
            progress = 10,
        )
        val malMangaId1 = entry(
            provider = AuthProvider.MAL,
            mediaTypeKind = MediaTypeKind.MANGA,
            mediaId = 1L,
            idMal = 1L,
            title = "Monster",
            episodes = 162,
            totalVolumes = 18,
            progress = 40,
            progressVolumes = 5,
        )
        val alMangaId1 = entry(
            provider = AuthProvider.ANILIST,
            mediaTypeKind = MediaTypeKind.MANGA,
            mediaId = 30001L,
            idMal = 1L,
            title = "Monster",
            episodes = 162,
            totalVolumes = 18,
            progress = 45,
            progressVolumes = 5,
        )

        val combined = listOf(malAnimeId1, alAnimeId1, malMangaId1, alMangaId1)

        val animeList = WatchlistReconciler.reconcile(
            mode = WatchlistMode.MERGED,
            entries = combined,
            linkMaps = emptyList(),
            pendingMutations = emptyList(),
            mediaTypeKind = MediaTypeKind.ANIME,
        )
        val mangaList = WatchlistReconciler.reconcile(
            mode = WatchlistMode.MERGED,
            entries = combined,
            linkMaps = emptyList(),
            pendingMutations = emptyList(),
            mediaTypeKind = MediaTypeKind.MANGA,
        )

        assertEquals(1, animeList.size)
        assertEquals("Cowboy Bebop", animeList.single().displayTitle)
        assertEquals(MediaTypeKind.ANIME, animeList.single().mediaTypeKind)
        assertNull(animeList.single().mismatch)

        assertEquals(1, mangaList.size)
        val manga = mangaList.single()
        assertEquals("Monster", manga.displayTitle)
        assertEquals(MediaTypeKind.MANGA, manga.mediaTypeKind)
        assertEquals(5, manga.effectiveProgressVolumes)
        assertEquals(18, manga.effectiveTotalVolumes)
        assertNotNull(manga.mismatch)
        assertTrue(manga.mismatch!!.hasProgressDivergence)
        assertEquals(40, manga.mismatch!!.malProgress)
        assertEquals(45, manga.mismatch!!.anilistProgress)
        assertTrue(animeList.single().groupId != manga.groupId)
    }

    @Test
    fun mergedMode_detectsProgressAndStatusDivergence() {
        val mal = entry(
            provider = AuthProvider.MAL,
            mediaId = 100L,
            idMal = 100L,
            title = "Apothecary Diaries",
            episodes = 24,
            progress = 10,
            status = UnifiedWatchStatus.WATCHING,
        )
        val al = entry(
            provider = AuthProvider.ANILIST,
            mediaId = 200L,
            idMal = 100L,
            title = "Apothecary Diaries",
            episodes = 24,
            progress = 14,
            status = UnifiedWatchStatus.ON_HOLD,
        )

        val items = WatchlistReconciler.reconcile(
            mode = WatchlistMode.MERGED,
            entries = listOf(mal, al),
            linkMaps = emptyList(),
            pendingMutations = emptyList(),
        )

        assertEquals(1, items.size)
        val mismatch = items.first().mismatch
        assertNotNull(mismatch)
        assertFalse(mismatch!!.hasEpisodeCountMismatch)
        assertTrue(mismatch.hasProgressDivergence)
        assertTrue(mismatch.hasStatusDivergence)
        assertEquals(10, mismatch.malProgress)
        assertEquals(14, mismatch.anilistProgress)
        assertEquals(UnifiedWatchStatus.WATCHING, mismatch.malStatus)
        assertEquals(UnifiedWatchStatus.ON_HOLD, mismatch.anilistStatus)
    }

    @Test
    fun mergedMode_detectsEpisodeCountMismatchAndClearsOnceSplitCourChained() {
        val malPart1 = entry(
            provider = AuthProvider.MAL,
            mediaId = 51179L,
            idMal = 51179L,
            title = "Mushoku Tensei II",
            episodes = 12,
            progress = 12,
            status = UnifiedWatchStatus.COMPLETED,
        )
        val malPart2 = entry(
            provider = AuthProvider.MAL,
            mediaId = 55888L,
            idMal = 55888L,
            title = "Mushoku Tensei II Part 2",
            episodes = 12,
            progress = 2,
            status = UnifiedWatchStatus.WATCHING,
        )
        val alUnified = entry(
            provider = AuthProvider.ANILIST,
            mediaId = 146065L,
            idMal = 51179L,
            title = "Mushoku Tensei II",
            episodes = 24,
            progress = 14,
            status = UnifiedWatchStatus.WATCHING,
        )

        val beforeChain = WatchlistReconciler.reconcile(
            mode = WatchlistMode.MERGED,
            entries = listOf(malPart1, malPart2, alUnified),
            linkMaps = emptyList(),
            pendingMutations = emptyList(),
        )
        val autoLinked = beforeChain.first { it.groupId == "auto:ANIME:mal:51179" }
        assertNotNull(autoLinked.mismatch)
        assertTrue(autoLinked.mismatch!!.hasEpisodeCountMismatch)
        assertEquals(12, autoLinked.mismatch!!.malTotalEpisodes)
        assertEquals(24, autoLinked.mismatch!!.anilistTotalEpisodes)

        val manualLinks = listOf(
            MediaLinkMapEntity(
                mergeGroupId = "manual:mt2",
                provider = AuthProvider.MAL,
                mediaTypeKind = MediaTypeKind.ANIME,
                providerMediaId = 51179L,
                sequenceOrder = 0,
                episodeOffset = 0,
                episodeSpan = 12,
                isManualOverride = true,
                primaryDisplayProvider = AuthProvider.ANILIST,
            ),
            MediaLinkMapEntity(
                mergeGroupId = "manual:mt2",
                provider = AuthProvider.MAL,
                mediaTypeKind = MediaTypeKind.ANIME,
                providerMediaId = 55888L,
                sequenceOrder = 1,
                episodeOffset = 12,
                episodeSpan = 12,
                isManualOverride = true,
                primaryDisplayProvider = AuthProvider.ANILIST,
            ),
            MediaLinkMapEntity(
                mergeGroupId = "manual:mt2",
                provider = AuthProvider.ANILIST,
                mediaTypeKind = MediaTypeKind.ANIME,
                providerMediaId = 146065L,
                sequenceOrder = 0,
                episodeOffset = 0,
                episodeSpan = 24,
                isManualOverride = true,
                primaryDisplayProvider = AuthProvider.ANILIST,
            ),
        )

        val afterChain = WatchlistReconciler.reconcile(
            mode = WatchlistMode.MERGED,
            entries = listOf(malPart1, malPart2, alUnified),
            linkMaps = manualLinks,
            pendingMutations = emptyList(),
        )

        assertEquals(1, afterChain.size)
        val chained = afterChain.first()
        assertTrue(chained.isChained)
        assertEquals(14, chained.effectiveProgress)
        assertEquals(24, chained.effectiveTotalEpisodes)
        assertEquals(UnifiedWatchStatus.WATCHING, chained.effectiveStatus)
        assertNull(chained.mismatch)
    }

    @Test
    fun mergedMode_honorsExplicitUnlinkOverrideAcrossRefreshes() {
        val mal = entry(AuthProvider.MAL, 777L, 777L, "Shared Show", 12, 4)
        val al = entry(AuthProvider.ANILIST, 888L, 777L, "Shared Show", 12, 8)
        val unlinked = listOf(
            MediaLinkMapEntity(
                mergeGroupId = "${WatchlistReconciler.UNLINKED_GROUP_PREFIX}ANIME:MAL:777",
                provider = AuthProvider.MAL,
                mediaTypeKind = MediaTypeKind.ANIME,
                providerMediaId = 777L,
                isManualOverride = true,
                primaryDisplayProvider = AuthProvider.MAL,
            ),
            MediaLinkMapEntity(
                mergeGroupId = "${WatchlistReconciler.UNLINKED_GROUP_PREFIX}ANIME:ANILIST:888",
                provider = AuthProvider.ANILIST,
                mediaTypeKind = MediaTypeKind.ANIME,
                providerMediaId = 888L,
                isManualOverride = true,
                primaryDisplayProvider = AuthProvider.ANILIST,
            ),
        )

        val result = WatchlistReconciler.reconcile(
            mode = WatchlistMode.MERGED,
            entries = listOf(mal, al),
            linkMaps = unlinked,
            pendingMutations = emptyList(),
        )

        assertEquals(2, result.size)
        assertTrue(result.all { it.mismatch == null && it.isExplicitlyUnlinked })
    }

    private fun entry(
        provider: AuthProvider,
        mediaId: Long,
        idMal: Long?,
        title: String,
        episodes: Int?,
        progress: Int,
        status: UnifiedWatchStatus = UnifiedWatchStatus.WATCHING,
        mediaTypeKind: MediaTypeKind = MediaTypeKind.ANIME,
        totalVolumes: Int? = null,
        progressVolumes: Int = 0,
        updatedAt: Long = 100L,
        nextAiringEpisode: Int? = null,
        nextAiringAtEpochSec: Long? = null,
    ) = ProviderAnimeEntryEntity(
        provider = provider,
        mediaTypeKind = mediaTypeKind,
        providerMediaId = mediaId,
        idMal = idMal,
        titleRomaji = title,
        totalEpisodes = episodes,
        totalVolumes = totalVolumes,
        userStatus = status,
        progress = progress,
        progressVolumes = progressVolumes,
        scoreRaw = 0.0,
        scoreNormalized10 = 0.0,
        updatedAtEpochSec = updatedAt,
        nextAiringEpisode = nextAiringEpisode,
        nextAiringAtEpochSec = nextAiringAtEpochSec,
    )
}
