package com.manny0730.dango.data.list

import com.manny0730.dango.core.database.MediaTypeKind
import com.manny0730.dango.core.database.ProviderAnimeEntryEntity
import com.manny0730.dango.core.database.UnifiedWatchStatus
import com.manny0730.dango.core.security.AuthProvider

data class PartMutationPlan(
    val provider: AuthProvider,
    val mediaTypeKind: MediaTypeKind = MediaTypeKind.ANIME,
    val providerMediaId: Long,
    val targetStatus: UnifiedWatchStatus,
    val targetProgress: Int,
    val targetProgressVolumes: Int = 0,
    val targetScoreNormalized10: Double,
    val targetIsRewatching: Boolean,
)

object SplitCourRouter {

    /**
     * Plans minimal per-entry mutations across both providers (including multi-part split-cour
     * chains) for a unified progress/status/score/volume update. Parts whose state does not
     * change are omitted to avoid redundant network writes.
     */
    fun planGroupUpdate(
        item: ReconciledWatchlistItem,
        targetProgress: Int,
        targetStatus: UnifiedWatchStatus,
        targetScoreNormalized10: Double,
        targetIsRewatching: Boolean,
        targetProgressVolumes: Int = item.effectiveProgressVolumes,
    ): List<PartMutationPlan> {
        val plans = ArrayList<PartMutationPlan>()
        if (item.malParts.isNotEmpty()) {
            plans += planProviderChainUpdate(
                parts = item.malParts,
                targetProgress = targetProgress,
                targetStatus = targetStatus,
                targetScoreNormalized10 = targetScoreNormalized10,
                targetIsRewatching = targetIsRewatching,
                targetProgressVolumes = targetProgressVolumes,
            )
        }
        if (item.anilistParts.isNotEmpty()) {
            plans += planProviderChainUpdate(
                parts = item.anilistParts,
                targetProgress = targetProgress,
                targetStatus = targetStatus,
                targetScoreNormalized10 = targetScoreNormalized10,
                targetIsRewatching = targetIsRewatching,
                targetProgressVolumes = targetProgressVolumes,
            )
        }
        return plans
    }

    fun planProviderChainUpdate(
        parts: List<LinkedProviderPart>,
        targetProgress: Int,
        targetStatus: UnifiedWatchStatus,
        targetScoreNormalized10: Double,
        targetIsRewatching: Boolean,
        targetProgressVolumes: Int = 0,
    ): List<PartMutationPlan> {
        if (parts.isEmpty()) return emptyList()
        val ordered = parts.sortedBy { it.sequenceOrder }

        if (ordered.size == 1) {
            val part = ordered.first()
            val entry = part.entry
            val maxEp = entry.totalEpisodes
            val clampedProgress = if (maxEp != null) {
                targetProgress.coerceIn(0, maxEp)
            } else {
                targetProgress.coerceAtLeast(0)
            }
            val clampedVolumes = if (entry.mediaTypeKind == MediaTypeKind.MANGA) {
                entry.totalVolumes?.let { targetProgressVolumes.coerceIn(0, it) }
                    ?: targetProgressVolumes.coerceAtLeast(0)
            } else {
                0
            }
            val plan = PartMutationPlan(
                provider = entry.provider,
                mediaTypeKind = entry.mediaTypeKind,
                providerMediaId = entry.providerMediaId,
                targetStatus = targetStatus,
                targetProgress = clampedProgress,
                targetProgressVolumes = clampedVolumes,
                targetScoreNormalized10 = targetScoreNormalized10,
                targetIsRewatching = targetIsRewatching,
            )
            return if (hasChanged(entry, plan)) listOf(plan) else emptyList()
        }

        val normalizedProgress = targetProgress.coerceAtLeast(0)
        val plans = ArrayList<PartMutationPlan>(ordered.size)
        var runningOffset = 0

        for ((index, part) in ordered.withIndex()) {
            val entry = part.entry
            val isLastPart = index == ordered.lastIndex
            val offset = if (part.episodeOffset > 0 || index == 0) part.episodeOffset else runningOffset
            val knownSpan = part.episodeSpan.takeIf { it > 0 } ?: entry.totalEpisodes
            val spanLimit = knownSpan ?: Int.MAX_VALUE

            val (partProgress, partStatus, partRewatching) = when {
                targetStatus == UnifiedWatchStatus.COMPLETED &&
                    knownSpan != null &&
                    normalizedProgress >= offset + knownSpan -> {
                    Triple(knownSpan, UnifiedWatchStatus.COMPLETED, false)
                }

                normalizedProgress > offset + spanLimit && !isLastPart -> {
                    // Strictly earlier part in the split-cour chain: ensure fully completed.
                    Triple(spanLimit, UnifiedWatchStatus.COMPLETED, false)
                }

                normalizedProgress > offset -> {
                    val localProgress = (normalizedProgress - offset).coerceAtMost(spanLimit)
                    val activeStatus = when (targetStatus) {
                        UnifiedWatchStatus.PLAN_TO_WATCH -> UnifiedWatchStatus.WATCHING
                        else -> targetStatus
                    }
                    Triple(localProgress, activeStatus, targetIsRewatching)
                }

                normalizedProgress == 0 && index == 0 -> {
                    Triple(0, targetStatus, targetIsRewatching)
                }

                else -> {
                    // Later part not yet reached (or rolled back via decrement/Undo).
                    Triple(0, UnifiedWatchStatus.PLAN_TO_WATCH, false)
                }
            }

            // Apply updated score to active/completed parts; leave unreached future parts unscored
            // unless they already carried a score.
            val partScore = if (partProgress > 0 || partStatus == UnifiedWatchStatus.COMPLETED) {
                targetScoreNormalized10
            } else {
                entry.scoreNormalized10
            }

            val partVolumes = if (entry.mediaTypeKind == MediaTypeKind.MANGA) {
                entry.progressVolumes
            } else {
                0
            }

            val plan = PartMutationPlan(
                provider = entry.provider,
                mediaTypeKind = entry.mediaTypeKind,
                providerMediaId = entry.providerMediaId,
                targetStatus = partStatus,
                targetProgress = partProgress,
                targetProgressVolumes = partVolumes,
                targetScoreNormalized10 = partScore,
                targetIsRewatching = partRewatching,
            )
            if (hasChanged(entry, plan)) {
                plans += plan
            }

            if (knownSpan != null) {
                runningOffset = offset + knownSpan
            }
        }

        return plans
    }

    private fun hasChanged(
        entry: ProviderAnimeEntryEntity,
        plan: PartMutationPlan,
    ): Boolean = entry.userStatus != plan.targetStatus ||
        entry.progress != plan.targetProgress ||
        entry.progressVolumes != plan.targetProgressVolumes ||
        entry.isRewatching != plan.targetIsRewatching ||
        kotlin.math.abs(entry.scoreNormalized10 - plan.targetScoreNormalized10) > 0.01
}
