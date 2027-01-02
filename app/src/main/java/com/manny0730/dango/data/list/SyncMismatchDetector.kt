package com.manny0730.dango.data.list

import androidx.compose.runtime.Immutable
import com.manny0730.dango.core.database.MediaTypeKind
import com.manny0730.dango.core.database.UnifiedWatchStatus

@Immutable
data class SyncMismatchEntry(
    val item: ReconciledWatchlistItem,
    val mismatch: MismatchInfo,
) {
    val mediaTypeKind: MediaTypeKind
        get() = item.mediaTypeKind

    val hasProgressOrStatusDivergence: Boolean
        get() = mismatch.hasProgressDivergence || mismatch.hasStatusDivergence

    val hasTotalCountMismatch: Boolean
        get() = mismatch.hasEpisodeCountMismatch

    val hasCombinedMismatch: Boolean
        get() = hasProgressOrStatusDivergence && hasTotalCountMismatch
}

/**
 * Single pure-Kotlin source of truth for cross-provider mismatch detection shared across
 * [WatchlistReconciler], [com.manny0730.dango.data.profile.ProfileStatsAggregator], and
 * `SyncHealthViewModel` so Profile mismatch counts always match Sync Health 1:1.
 */
object SyncMismatchDetector {

    fun computeMismatchInfo(
        malTotalEpisodes: Int?,
        anilistTotalEpisodes: Int?,
        malProgress: Int,
        anilistProgress: Int,
        malStatus: UnifiedWatchStatus,
        anilistStatus: UnifiedWatchStatus,
        malIsRewatching: Boolean,
        anilistIsRewatching: Boolean,
    ): MismatchInfo? {
        val episodeMismatch = malTotalEpisodes != null &&
            anilistTotalEpisodes != null &&
            malTotalEpisodes != anilistTotalEpisodes
        val progressDivergence = malProgress != anilistProgress
        val statusDivergence = malStatus != anilistStatus || malIsRewatching != anilistIsRewatching

        if (!episodeMismatch && !progressDivergence && !statusDivergence) {
            return null
        }

        return MismatchInfo(
            hasEpisodeCountMismatch = episodeMismatch,
            malTotalEpisodes = malTotalEpisodes,
            anilistTotalEpisodes = anilistTotalEpisodes,
            hasProgressDivergence = progressDivergence,
            hasStatusDivergence = statusDivergence,
            malProgress = malProgress,
            anilistProgress = anilistProgress,
            malStatus = malStatus,
            anilistStatus = anilistStatus,
            malIsRewatching = malIsRewatching,
            anilistIsRewatching = anilistIsRewatching,
        )
    }

    fun hasMismatch(item: ReconciledWatchlistItem): Boolean =
        item.mismatch?.hasAnyMismatch == true

    fun detectMismatches(
        mergedAnime: List<ReconciledWatchlistItem>,
        mergedManga: List<ReconciledWatchlistItem>,
    ): List<SyncMismatchEntry> =
        (mergedAnime.asSequence() + mergedManga.asSequence())
            .mapNotNull { item ->
                val mismatch = item.mismatch?.takeIf { it.hasAnyMismatch } ?: return@mapNotNull null
                SyncMismatchEntry(item = item, mismatch = mismatch)
            }
            .sortedWith(MISMATCH_COMPARATOR)
            .toList()

    private val MISMATCH_COMPARATOR = compareByDescending<SyncMismatchEntry> {
        it.hasProgressOrStatusDivergence
    }
        .thenByDescending { it.item.updatedAtEpochSec }
        .thenBy { it.item.displayTitle.lowercase() }
        .thenBy { it.item.groupId }
}
