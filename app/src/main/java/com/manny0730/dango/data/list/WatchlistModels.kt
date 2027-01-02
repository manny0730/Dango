package com.manny0730.dango.data.list

import androidx.compose.runtime.Immutable
import com.manny0730.dango.core.database.MediaTypeKind
import com.manny0730.dango.core.database.ProviderAnimeEntryEntity
import com.manny0730.dango.core.database.UnifiedWatchStatus
import com.manny0730.dango.core.security.AuthProvider
import kotlinx.serialization.Serializable

enum class WatchlistMode {
    MAL_ONLY,
    ANILIST_ONLY,
    MERGED,
}

@Serializable
enum class WatchlistSortOption {
    LAST_UPDATED,
    TITLE,
    SCORE,
    PROGRESS,
    NEXT_TO_AIR,
}

@Immutable
data class LinkedProviderPart(
    val entry: ProviderAnimeEntryEntity,
    val sequenceOrder: Int = 0,
    val episodeOffset: Int = 0,
    val episodeSpan: Int = entry.totalEpisodes ?: 0,
)

@Immutable
data class MismatchInfo(
    val hasEpisodeCountMismatch: Boolean,
    val malTotalEpisodes: Int?,
    val anilistTotalEpisodes: Int?,
    val hasProgressDivergence: Boolean,
    val hasStatusDivergence: Boolean,
    val malProgress: Int,
    val anilistProgress: Int,
    val malStatus: UnifiedWatchStatus,
    val anilistStatus: UnifiedWatchStatus,
    val malIsRewatching: Boolean,
    val anilistIsRewatching: Boolean,
) {
    val hasAnyMismatch: Boolean
        get() = hasEpisodeCountMismatch || hasProgressDivergence || hasStatusDivergence
}

@Immutable
data class ReconciledWatchlistItem(
    val groupId: String,
    val mediaTypeKind: MediaTypeKind = MediaTypeKind.ANIME,
    val displayTitle: String,
    val searchTitles: List<String> = listOf(displayTitle),
    val coverUrl: String?,
    val mediaFormat: String? = null,
    val effectiveStatus: UnifiedWatchStatus,
    val effectiveProgress: Int,
    val effectiveTotalEpisodes: Int?,
    val effectiveProgressVolumes: Int = 0,
    val effectiveTotalVolumes: Int? = null,
    val effectiveScoreNormalized10: Double,
    val effectiveIsRewatching: Boolean,
    val effectiveStartedAtIso: String? = null,
    val effectiveCompletedAtIso: String? = null,
    val updatedAtEpochSec: Long,
    val nextAiringEpisode: Int? = null,
    val nextAiringAtEpochSec: Long? = null,
    val primaryDisplayProvider: AuthProvider,
    val malParts: List<LinkedProviderPart>,
    val anilistParts: List<LinkedProviderPart>,
    val mismatch: MismatchInfo?,
    val isManualOverride: Boolean,
    val isExplicitlyUnlinked: Boolean,
    val hasPendingSync: Boolean,
    val singleSourceProvider: AuthProvider?,
) {
    val isLinkedAcrossProviders: Boolean
        get() = malParts.isNotEmpty() && anilistParts.isNotEmpty()

    val isChained: Boolean
        get() = malParts.size > 1 || anilistParts.size > 1

    /** Episodes for [MediaTypeKind.ANIME], chapters for [MediaTypeKind.MANGA]. */
    val effectiveTotalUnits: Int?
        get() = effectiveTotalEpisodes
}

data class MutationUndoSnapshot(
    val description: String,
    val previousEntries: List<ProviderAnimeEntryEntity>,
    val wasDelete: Boolean = false,
)

sealed interface MutationDispatchResult {
    data object Synced : MutationDispatchResult

    data class PartiallyQueued(
        val succeededProviders: Set<AuthProvider>,
        val queuedProviders: Set<AuthProvider>,
        val retryAfterSeconds: Int? = null,
    ) : MutationDispatchResult

    data class QueuedOffline(
        val queuedProviders: Set<AuthProvider>,
        val retryAfterSeconds: Int? = null,
    ) : MutationDispatchResult
}

sealed interface SyncOutcome {
    data object Success : SyncOutcome

    data class RateLimited(
        val provider: AuthProvider,
        val retryAfterSeconds: Int,
    ) : SyncOutcome

    data class AuthExpired(
        val provider: AuthProvider,
    ) : SyncOutcome

    data class PartialFailure(
        val succeededProviders: Set<AuthProvider>,
        val failedProviders: Set<AuthProvider>,
        val retryAfterSeconds: Int? = null,
    ) : SyncOutcome

    data class NetworkError(
        val failedProviders: Set<AuthProvider>,
    ) : SyncOutcome
}

data class FlushOutcome(
    val flushedCount: Int,
    val remainingCount: Int,
    val retryAfterSeconds: Int? = null,
)
