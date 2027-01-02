package com.manny0730.dango.ui.discover

import androidx.compose.runtime.Immutable
import com.manny0730.dango.core.database.MediaTypeKind
import com.manny0730.dango.core.database.ProviderAnimeEntryEntity
import com.manny0730.dango.core.database.UnifiedWatchStatus
import com.manny0730.dango.core.preferences.TitleLanguagePreference
import com.manny0730.dango.core.security.AuthProvider
import com.manny0730.dango.data.catalog.CatalogMediaItem
import com.manny0730.dango.data.catalog.DiscoverShelf
import com.manny0730.dango.data.list.WatchlistMode
import com.manny0730.dango.ui.watchlist.CatalogErrorUi
import com.manny0730.dango.ui.watchlist.LinkCatalogSearchUiState

/**
 * Status chip order for adding new titles from Discover / Unlisted Overview, placing
 * `Plan to Watch` / `Plan to Read` first as the default selection.
 */
val DISCOVER_ADD_STATUS_ORDER: List<UnifiedWatchStatus> = listOf(
    UnifiedWatchStatus.PLAN_TO_WATCH,
    UnifiedWatchStatus.WATCHING,
    UnifiedWatchStatus.ON_HOLD,
    UnifiedWatchStatus.COMPLETED,
    UnifiedWatchStatus.DROPPED,
)

@Immutable
sealed interface DiscoverBrowseErrorUi {
    @Immutable
    data class RateLimited(
        val provider: AuthProvider,
        val retryAfterSeconds: Int,
    ) : DiscoverBrowseErrorUi

    @Immutable
    data class AuthExpired(
        val provider: AuthProvider,
    ) : DiscoverBrowseErrorUi

    @Immutable
    data class Offline(
        val provider: AuthProvider,
    ) : DiscoverBrowseErrorUi
}

@Immutable
data class DiscoverMediaTabState(
    val mediaTypeKind: MediaTypeKind,
    val rawBrowseShelves: List<DiscoverShelf> = emptyList(),
    val browseShelves: List<DiscoverShelf> = emptyList(),
    val isInitialBrowseLoading: Boolean = false,
    val isRefreshingBrowse: Boolean = false,
    val browseError: DiscoverBrowseErrorUi? = null,
    val loadedForProvider: AuthProvider? = null,
    val searchQuery: String = "",
    val isSearching: Boolean = false,
    val rawSearchResults: List<CatalogMediaItem> = emptyList(),
    val searchResults: List<CatalogMediaItem> = emptyList(),
    val searchError: CatalogErrorUi? = null,
    val hasSubmittedSearch: Boolean = false,
    val localEntries: List<ProviderAnimeEntryEntity> = emptyList(),
) {
    val isSearchMode: Boolean
        get() = searchQuery.trim().isNotEmpty()
}

@Immutable
sealed interface ProviderAutoMatchState {
    @Immutable
    data object Idle : ProviderAutoMatchState

    @Immutable
    data object Loading : ProviderAutoMatchState

    @Immutable
    data object Matched : ProviderAutoMatchState

    @Immutable
    data object NotFound : ProviderAutoMatchState

    @Immutable
    data class Error(val error: CatalogErrorUi) : ProviderAutoMatchState
}

@Immutable
sealed interface DiscoverAddSheetState {
    val mediaTypeKind: MediaTypeKind
    val selectedStatus: UnifiedWatchStatus
    val isSubmitting: Boolean

    @Immutable
    data class SingleAccount(
        val item: CatalogMediaItem,
        val mode: WatchlistMode,
        override val selectedStatus: UnifiedWatchStatus = UnifiedWatchStatus.PLAN_TO_WATCH,
        override val isSubmitting: Boolean = false,
    ) : DiscoverAddSheetState {
        override val mediaTypeKind: MediaTypeKind = item.mediaTypeKind
    }

    @Immutable
    data class MergedVerify(
        override val mediaTypeKind: MediaTypeKind,
        val sourceProvider: AuthProvider,
        val anilistItem: CatalogMediaItem?,
        val malItem: CatalogMediaItem?,
        val isAnilistSkipped: Boolean = false,
        val isMalSkipped: Boolean = false,
        val anilistAutoMatchState: ProviderAutoMatchState = ProviderAutoMatchState.Matched,
        val malAutoMatchState: ProviderAutoMatchState = ProviderAutoMatchState.Idle,
        val isManualOverride: Boolean = false,
        val autoLookupMalId: Long? = null,
        override val selectedStatus: UnifiedWatchStatus = UnifiedWatchStatus.PLAN_TO_WATCH,
        override val isSubmitting: Boolean = false,
        val activeSearchProvider: AuthProvider? = null,
        val catalogSearch: LinkCatalogSearchUiState = LinkCatalogSearchUiState(),
        val previewCandidate: CatalogMediaItem? = null,
    ) : DiscoverAddSheetState {
        val effectiveAnilistItem: CatalogMediaItem?
            get() = if (isAnilistSkipped) null else anilistItem

        val effectiveMalItem: CatalogMediaItem?
            get() = if (isMalSkipped) null else malItem

        val canSkipAnilist: Boolean
            get() = !isAnilistSkipped && effectiveMalItem != null

        val canSkipMal: Boolean
            get() = !isMalSkipped && effectiveAnilistItem != null

        val isAwaitingAutoMatch: Boolean
            get() = (!isMalSkipped && malAutoMatchState == ProviderAutoMatchState.Loading) ||
                (!isAnilistSkipped && anilistAutoMatchState == ProviderAutoMatchState.Loading)

        val canSubmit: Boolean
            get() = !isSubmitting &&
                !isAwaitingAutoMatch &&
                (effectiveMalItem != null || effectiveAnilistItem != null)
    }
}

@Immutable
data class DiscoverUiState(
    val mode: WatchlistMode? = null,
    val selectedMediaKind: MediaTypeKind = MediaTypeKind.ANIME,
    val anime: DiscoverMediaTabState = DiscoverMediaTabState(mediaTypeKind = MediaTypeKind.ANIME),
    val manga: DiscoverMediaTabState = DiscoverMediaTabState(mediaTypeKind = MediaTypeKind.MANGA),
    val addSheet: DiscoverAddSheetState? = null,
    val titleLanguage: TitleLanguagePreference = TitleLanguagePreference.ENGLISH,
) {
    val activeTabState: DiscoverMediaTabState
        get() = stateFor(selectedMediaKind)

    fun stateFor(kind: MediaTypeKind): DiscoverMediaTabState = when (kind) {
        MediaTypeKind.ANIME -> anime
        MediaTypeKind.MANGA -> manga
    }
}

sealed interface DiscoverEffect {
    data class StatusNotice(
        val message: String,
        val isError: Boolean = false,
    ) : DiscoverEffect
}
