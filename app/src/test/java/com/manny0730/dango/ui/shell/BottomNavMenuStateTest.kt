package com.manny0730.dango.ui.shell

import com.manny0730.dango.core.database.MediaTypeKind
import com.manny0730.dango.core.database.UnifiedWatchStatus
import com.manny0730.dango.core.security.AuthProvider
import com.manny0730.dango.data.list.ReconciledWatchlistItem
import com.manny0730.dango.data.list.WatchlistMode
import com.manny0730.dango.ui.watchlist.MediaListUiState
import com.manny0730.dango.ui.watchlist.WatchlistUiState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BottomNavMenuStateTest {

    @Test
    fun shellTabs_containStandardTopLevelDestinations() {
        assertEquals(
            listOf(ShellTab.ANIME, ShellTab.MANGA, ShellTab.SCHEDULE, ShellTab.DISCOVER),
            ShellTab.entries,
        )
    }

    @Test
    fun topHeaderCategoryState_remainsIndependentBetweenAnimeAndManga() {
        val animeItems = listOf(
            sampleItem("a1", MediaTypeKind.ANIME, UnifiedWatchStatus.WATCHING),
            sampleItem("a2", MediaTypeKind.ANIME, UnifiedWatchStatus.PLAN_TO_WATCH),
            sampleItem("a3", MediaTypeKind.ANIME, UnifiedWatchStatus.PLAN_TO_WATCH),
        )
        val mangaItems = listOf(
            sampleItem("m1", MediaTypeKind.MANGA, UnifiedWatchStatus.WATCHING),
            sampleItem("m2", MediaTypeKind.MANGA, UnifiedWatchStatus.COMPLETED),
        )

        val state = WatchlistUiState(
            anime = MediaListUiState(
                mediaTypeKind = MediaTypeKind.ANIME,
                mode = WatchlistMode.MERGED,
                selectedStatus = UnifiedWatchStatus.PLAN_TO_WATCH,
                isShowingAll = false,
                allItems = animeItems,
            ),
            manga = MediaListUiState(
                mediaTypeKind = MediaTypeKind.MANGA,
                mode = WatchlistMode.MERGED,
                selectedStatus = UnifiedWatchStatus.WATCHING,
                isShowingAll = true,
                allItems = mangaItems,
            ),
        )

        assertEquals(2, state.anime.activeCategoryCount)
        assertEquals(UnifiedWatchStatus.PLAN_TO_WATCH.name, state.anime.activeCategoryKey)
        assertFalse(state.anime.isShowingAll)

        assertEquals(2, state.manga.activeCategoryCount)
        assertEquals(MediaListUiState.CATEGORY_KEY_ALL, state.manga.activeCategoryKey)
        assertTrue(state.manga.isShowingAll)
    }

    private fun sampleItem(
        id: String,
        kind: MediaTypeKind,
        status: UnifiedWatchStatus,
    ) = ReconciledWatchlistItem(
        groupId = id,
        mediaTypeKind = kind,
        displayTitle = id,
        coverUrl = null,
        effectiveStatus = status,
        effectiveProgress = 1,
        effectiveTotalEpisodes = 12,
        effectiveScoreNormalized10 = 0.0,
        effectiveIsRewatching = false,
        updatedAtEpochSec = 100L,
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
