package com.manny0730.dango.ui.watchlist

import androidx.compose.runtime.Immutable
import com.manny0730.dango.core.database.MediaTypeKind
import com.manny0730.dango.core.database.ProviderAnimeEntryEntity
import com.manny0730.dango.core.database.UnifiedWatchStatus
import com.manny0730.dango.core.preferences.TitleLanguagePreference
import com.manny0730.dango.core.security.AuthProvider
import com.manny0730.dango.data.catalog.CatalogMediaItem
import com.manny0730.dango.data.catalog.MediaOverviewDetail
import com.manny0730.dango.data.list.AniListScoreFormat
import com.manny0730.dango.data.list.MutationUndoSnapshot
import com.manny0730.dango.data.list.ReconciledWatchlistItem
import com.manny0730.dango.data.list.WatchlistDisplayHelpers
import com.manny0730.dango.data.list.WatchlistMode
import com.manny0730.dango.data.list.WatchlistSortOption

@Immutable
sealed interface WatchlistSyncErrorUi {
    @Immutable
    data class RateLimited(
        val provider: AuthProvider,
        val retryAfterSeconds: Int,
    ) : WatchlistSyncErrorUi

    @Immutable
    data class AuthExpired(
        val provider: AuthProvider,
    ) : WatchlistSyncErrorUi

    @Immutable
    data class PartialFailure(
        val failedProviders: Set<AuthProvider>,
        val retryAfterSeconds: Int?,
    ) : WatchlistSyncErrorUi

    @Immutable
    data object Offline : WatchlistSyncErrorUi
}

@Immutable
sealed interface CatalogErrorUi {
    @Immutable
    data object QueryTooShort : CatalogErrorUi

    @Immutable
    data class RateLimited(
        val provider: AuthProvider,
        val retryAfterSeconds: Int,
    ) : CatalogErrorUi

    @Immutable
    data class AuthExpired(
        val provider: AuthProvider,
    ) : CatalogErrorUi

    @Immutable
    data class Network(
        val provider: AuthProvider,
    ) : CatalogErrorUi
}

@Immutable
data class LinkCatalogSearchUiState(
    val provider: AuthProvider? = null,
    val query: String = "",
    val isLoading: Boolean = false,
    val remoteResults: List<CatalogMediaItem> = emptyList(),
    val error: CatalogErrorUi? = null,
    val isPreviewDetailLoading: Boolean = false,
    val previewDetail: MediaOverviewDetail? = null,
)

@Immutable
data class MediaOverviewUiState(
    val mediaTypeKind: MediaTypeKind? = null,
    val groupId: String? = null,
    val fallbackMalId: Long? = null,
    val fallbackAniListId: Long? = null,
    val seedCatalogItem: CatalogMediaItem? = null,
    val isLoadingDetail: Boolean = false,
    val detail: MediaOverviewDetail? = null,
    val error: CatalogErrorUi? = null,
)

@Immutable
data class InlineUndoState(
    val groupId: String,
    val snapshot: MutationUndoSnapshot,
    val currentProgress: Int,
    val burstCount: Int = 1,
    val generation: Long = 0L,
)

@Immutable
data class ListTombstoneUi(
    val id: String,
    val groupId: String,
    val insertIndex: Int,
    val categoryKey: String,
    val message: String,
    val isRemoval: Boolean,
    val snapshot: MutationUndoSnapshot,
)

@Immutable
data class QuickEditDraft(
    val groupId: String,
    val initialStatus: UnifiedWatchStatus? = null,
    val initialProgress: Int? = null,
    val initialIsRewatching: Boolean? = null,
    val initialStartedAtIso: String? = null,
    val initialCompletedAtIso: String? = null,
    val fallbackItem: ReconciledWatchlistItem? = null,
)

@Immutable
data class TransientStatusNotice(
    val id: Long,
    val message: String,
    val isError: Boolean = false,
)

@Immutable
data class MediaListUiState(
    val mediaTypeKind: MediaTypeKind = MediaTypeKind.ANIME,
    val mode: WatchlistMode? = null,
    val selectedStatus: UnifiedWatchStatus = UnifiedWatchStatus.WATCHING,
    val isShowingAll: Boolean = false,
    val searchQuery: String = "",
    val sortOption: WatchlistSortOption = WatchlistSortOption.LAST_UPDATED,
    val isInitialLoading: Boolean = true,
    val isRefreshing: Boolean = false,
    val isSyncing: Boolean = false,
    val allItems: List<ReconciledWatchlistItem> = emptyList(),
    val pendingMutationCount: Int = 0,
    val syncError: WatchlistSyncErrorUi? = null,
    val inlineUndos: Map<String, InlineUndoState> = emptyMap(),
    val tombstones: List<ListTombstoneUi> = emptyList(),
    val quickEditDraft: QuickEditDraft? = null,
    val splitCourGroupId: String? = null,
    val splitCourFallbackItem: ReconciledWatchlistItem? = null,
    val malCandidateEntries: List<ProviderAnimeEntryEntity> = emptyList(),
    val anilistCandidateEntries: List<ProviderAnimeEntryEntity> = emptyList(),
    val linkCatalogSearch: LinkCatalogSearchUiState = LinkCatalogSearchUiState(),
    val aniListScoreFormat: AniListScoreFormat = AniListScoreFormat.POINT_10,
) {
    val totalCount: Int
        get() = allItems.size

    val activeCategoryKey: String
        get() = if (isShowingAll) CATEGORY_KEY_ALL else selectedStatus.name

    val effectiveSortOption: WatchlistSortOption
        get() = WatchlistDisplayHelpers.effectiveSortOption(
            selected = sortOption,
            mode = mode,
            mediaTypeKind = mediaTypeKind,
        )

    val activeCategoryCount: Int
        get() = if (isShowingAll) totalCount else countForStatus(selectedStatus)

    val quickEditGroupId: String?
        get() = quickEditDraft?.groupId

    val quickEditItem: ReconciledWatchlistItem?
        get() = quickEditDraft?.let { draft ->
            allItems.firstOrNull { it.groupId == draft.groupId } ?: draft.fallbackItem
        }

    val splitCourItem: ReconciledWatchlistItem?
        get() = splitCourGroupId?.let { id ->
            allItems.firstOrNull { it.groupId == id } ?: splitCourFallbackItem
        }

    fun countForStatus(status: UnifiedWatchStatus): Int =
        allItems.count { it.effectiveStatus == status }

    fun itemsForStatus(
        status: UnifiedWatchStatus,
        nowEpochSec: Long = System.currentTimeMillis() / 1000L,
    ): List<ReconciledWatchlistItem> = WatchlistDisplayHelpers.filterAndSortItems(
        items = allItems,
        statusFilter = status,
        query = searchQuery,
        sortOption = effectiveSortOption,
        nowEpochSec = nowEpochSec,
    )

    fun allFilteredItems(
        nowEpochSec: Long = System.currentTimeMillis() / 1000L,
    ): List<ReconciledWatchlistItem> = WatchlistDisplayHelpers.filterAndSortItems(
        items = allItems,
        statusFilter = null,
        query = searchQuery,
        sortOption = effectiveSortOption,
        nowEpochSec = nowEpochSec,
    )

    fun activeFilteredItems(
        nowEpochSec: Long = System.currentTimeMillis() / 1000L,
    ): List<ReconciledWatchlistItem> = if (isShowingAll) {
        allFilteredItems(nowEpochSec)
    } else {
        itemsForStatus(selectedStatus, nowEpochSec)
    }

    companion object {
        const val CATEGORY_KEY_ALL = "ALL"
    }
}

@Immutable
data class WatchlistUiState(
    val activeMediaKind: MediaTypeKind = MediaTypeKind.ANIME,
    val anime: MediaListUiState = MediaListUiState(mediaTypeKind = MediaTypeKind.ANIME),
    val manga: MediaListUiState = MediaListUiState(mediaTypeKind = MediaTypeKind.MANGA),
    val overview: MediaOverviewUiState = MediaOverviewUiState(),
    val statusNotice: TransientStatusNotice? = null,
    val titleLanguage: TitleLanguagePreference = TitleLanguagePreference.ENGLISH,
    val autoStampDates: Boolean = true,
) {
    fun stateFor(kind: MediaTypeKind): MediaListUiState = when (kind) {
        MediaTypeKind.ANIME -> anime
        MediaTypeKind.MANGA -> manga
    }

    /**
     * Resolves the current tracked item for an open Media Overview route strictly within [kind],
     * falling back to provider media IDs or `idMal` when transitioning from unlisted Discover
     * overview to a tracked item or after a Sync & link groupId update.
     */
    fun findOverviewItem(
        kind: MediaTypeKind,
        groupId: String?,
        catalogProvider: AuthProvider? = null,
        catalogMediaId: Long? = null,
        catalogIdMal: Long? = null,
    ): ReconciledWatchlistItem? {
        val list = stateFor(kind).allItems
        if (groupId != null) {
            list.firstOrNull { it.mediaTypeKind == kind && it.groupId == groupId }?.let { return it }
        }

        if (catalogProvider != null && catalogMediaId != null && catalogMediaId > 0L) {
            findItemMatchingCatalog(
                items = list,
                kind = kind,
                provider = catalogProvider,
                providerMediaId = catalogMediaId,
                idMal = catalogIdMal,
            )?.let { return it }
        }

        if (overview.mediaTypeKind == kind) {
            val malId = overview.fallbackMalId
            val alId = overview.fallbackAniListId
            if (alId != null) {
                list.firstOrNull { item ->
                    item.mediaTypeKind == kind &&
                        item.anilistParts.any {
                            it.entry.mediaTypeKind == kind && it.entry.providerMediaId == alId
                        }
                }?.let { return it }
            }
            if (malId != null) {
                list.firstOrNull { item ->
                    item.mediaTypeKind == kind &&
                        item.malParts.any {
                            it.entry.mediaTypeKind == kind && it.entry.providerMediaId == malId
                        }
                }?.let { return it }
            }
        }
        return null
    }

    fun findItemForCatalogMedia(catalogItem: CatalogMediaItem): ReconciledWatchlistItem? =
        findItemMatchingCatalog(
            items = stateFor(catalogItem.mediaTypeKind).allItems,
            kind = catalogItem.mediaTypeKind,
            provider = catalogItem.provider,
            providerMediaId = catalogItem.providerMediaId,
            idMal = catalogItem.idMal,
        )

    private fun findItemMatchingCatalog(
        items: List<ReconciledWatchlistItem>,
        kind: MediaTypeKind,
        provider: AuthProvider,
        providerMediaId: Long,
        idMal: Long?,
    ): ReconciledWatchlistItem? {
        items.firstOrNull { item ->
            if (item.mediaTypeKind != kind) return@firstOrNull false
            when (provider) {
                AuthProvider.MAL -> item.malParts.any {
                    it.entry.mediaTypeKind == kind && it.entry.providerMediaId == providerMediaId
                }

                AuthProvider.ANILIST -> item.anilistParts.any {
                    it.entry.mediaTypeKind == kind && it.entry.providerMediaId == providerMediaId
                }
            }
        }?.let { return it }

        if (idMal != null) {
            items.firstOrNull { item ->
                if (item.mediaTypeKind != kind) return@firstOrNull false
                item.malParts.any { it.entry.mediaTypeKind == kind && it.entry.providerMediaId == idMal } ||
                    item.anilistParts.any { it.entry.mediaTypeKind == kind && it.entry.idMal == idMal }
            }?.let { return it }
        }
        return null
    }
}
