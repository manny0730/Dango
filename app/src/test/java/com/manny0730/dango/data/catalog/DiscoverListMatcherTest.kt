package com.manny0730.dango.data.catalog

import com.manny0730.dango.core.database.MediaTypeKind
import com.manny0730.dango.core.database.ProviderAnimeEntryEntity
import com.manny0730.dango.core.database.UnifiedWatchStatus
import com.manny0730.dango.core.security.AuthProvider
import com.manny0730.dango.data.list.WatchlistMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DiscoverListMatcherTest {

    @Test
    fun matchItem_matchesByProviderMediaIdAndIdMalStrictlyWithinSameMediaTypeKind() {
        val localEntries = listOf(
            ProviderAnimeEntryEntity(
                provider = AuthProvider.MAL,
                mediaTypeKind = MediaTypeKind.ANIME,
                providerMediaId = 1L,
                idMal = 1L,
                titleRomaji = "Cowboy Bebop",
                userStatus = UnifiedWatchStatus.COMPLETED,
                progress = 26,
                scoreRaw = 10.0,
                scoreNormalized10 = 10.0,
                updatedAtEpochSec = 100L,
            ),
            ProviderAnimeEntryEntity(
                provider = AuthProvider.ANILIST,
                mediaTypeKind = MediaTypeKind.MANGA,
                providerMediaId = 30002L,
                idMal = 2L,
                titleRomaji = "Berserk",
                userStatus = UnifiedWatchStatus.WATCHING,
                progress = 120,
                scoreRaw = 90.0,
                scoreNormalized10 = 9.0,
                updatedAtEpochSec = 200L,
            ),
        )

        // AniList anime with idMal=1 matches MAL anime with providerMediaId=1 in MERGED mode.
        val alAnimeWithMalId = CatalogMediaItem(
            provider = AuthProvider.ANILIST,
            mediaTypeKind = MediaTypeKind.ANIME,
            providerMediaId = 9999L,
            idMal = 1L,
            titleRomaji = "Cowboy Bebop",
        )
        val matchedAnime = DiscoverListMatcher.matchItem(alAnimeWithMalId, localEntries, WatchlistMode.MERGED)
        assertNotNull(matchedAnime)
        assertEquals(UnifiedWatchStatus.COMPLETED, matchedAnime!!.status)
        assertEquals(26, matchedAnime.progress)
        assertEquals(setOf(AuthProvider.MAL), matchedAnime.trackedProviders)

        // Manga with the EXACT same numeric ID (1L) must NOT collide with Anime ID 1L.
        val mangaWithSameNumericId = CatalogMediaItem(
            provider = AuthProvider.MAL,
            mediaTypeKind = MediaTypeKind.MANGA,
            providerMediaId = 1L,
            idMal = 1L,
            titleRomaji = "Monster",
        )
        assertNull(DiscoverListMatcher.matchItem(mangaWithSameNumericId, localEntries, WatchlistMode.MERGED))

        // Direct AniList Manga match by providerMediaId=30002 works in ANILIST_ONLY and MERGED.
        val directAlManga = CatalogMediaItem(
            provider = AuthProvider.ANILIST,
            mediaTypeKind = MediaTypeKind.MANGA,
            providerMediaId = 30002L,
            idMal = 2L,
            titleRomaji = "Berserk",
        )
        val matchedManga = DiscoverListMatcher.matchItem(directAlManga, localEntries, WatchlistMode.ANILIST_ONLY)
        assertNotNull(matchedManga)
        assertEquals(UnifiedWatchStatus.WATCHING, matchedManga!!.status)
        assertEquals(120, matchedManga.progress)
    }

    @Test
    fun annotateShelves_respectsActiveWatchlistModeIsolation() {
        val localEntries = listOf(
            ProviderAnimeEntryEntity(
                provider = AuthProvider.MAL,
                mediaTypeKind = MediaTypeKind.ANIME,
                providerMediaId = 52991L,
                idMal = 52991L,
                titleRomaji = "Sousou no Frieren",
                userStatus = UnifiedWatchStatus.WATCHING,
                progress = 12,
                scoreRaw = 9.0,
                scoreNormalized10 = 9.0,
            ),
            ProviderAnimeEntryEntity(
                provider = AuthProvider.ANILIST,
                mediaTypeKind = MediaTypeKind.ANIME,
                providerMediaId = 171018L,
                idMal = 57334L,
                titleRomaji = "Dandadan",
                userStatus = UnifiedWatchStatus.PLAN_TO_WATCH,
                progress = 0,
                scoreRaw = 0.0,
                scoreNormalized10 = 0.0,
            ),
        )

        val shelf = DiscoverShelf(
            kind = DiscoverShelfKind.TRENDING_NOW,
            items = listOf(
                CatalogMediaItem(
                    provider = AuthProvider.ANILIST,
                    mediaTypeKind = MediaTypeKind.ANIME,
                    providerMediaId = 154587L,
                    idMal = 52991L,
                    titleRomaji = "Sousou no Frieren",
                ),
                CatalogMediaItem(
                    provider = AuthProvider.ANILIST,
                    mediaTypeKind = MediaTypeKind.ANIME,
                    providerMediaId = 171018L,
                    idMal = 57334L,
                    titleRomaji = "Dandadan",
                ),
            ),
        )

        // In ANILIST_ONLY mode, MAL-only Frieren must NOT show as tracked; Dandadan must.
        val alAnnotated = DiscoverListMatcher.annotateShelves(
            shelves = listOf(shelf),
            localEntries = localEntries,
            mode = WatchlistMode.ANILIST_ONLY,
        ).single().items
        assertFalse(alAnnotated[0].isInUserList)
        assertNull(alAnnotated[0].userListStatus)
        assertTrue(alAnnotated[1].isInUserList)
        assertEquals(UnifiedWatchStatus.PLAN_TO_WATCH, alAnnotated[1].userListStatus)

        // In MERGED mode, BOTH Frieren (via idMal) and Dandadan (via providerMediaId) show as tracked.
        val mergedAnnotated = DiscoverListMatcher.annotateShelves(
            shelves = listOf(shelf),
            localEntries = localEntries,
            mode = WatchlistMode.MERGED,
        ).single().items
        assertTrue(mergedAnnotated[0].isInUserList)
        assertEquals(UnifiedWatchStatus.WATCHING, mergedAnnotated[0].userListStatus)
        assertEquals(12, mergedAnnotated[0].userProgress)
        assertTrue(mergedAnnotated[1].isInUserList)
        assertEquals(UnifiedWatchStatus.PLAN_TO_WATCH, mergedAnnotated[1].userListStatus)

        // In MAL_ONLY mode, AniList-only Dandadan must NOT show as tracked.
        val malShelf = DiscoverShelf(
            kind = DiscoverShelfKind.TOP_AIRING,
            items = listOf(
                CatalogMediaItem(
                    provider = AuthProvider.MAL,
                    mediaTypeKind = MediaTypeKind.ANIME,
                    providerMediaId = 57334L,
                    idMal = 57334L,
                    titleRomaji = "Dandadan",
                ),
            ),
        )
        val malAnnotated = DiscoverListMatcher.annotateShelves(
            shelves = listOf(malShelf),
            localEntries = localEntries,
            mode = WatchlistMode.MAL_ONLY,
        ).single().items
        assertFalse(malAnnotated.single().isInUserList)
    }
}
