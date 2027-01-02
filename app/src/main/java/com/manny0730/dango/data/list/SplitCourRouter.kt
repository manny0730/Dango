package com.manny0730.dango.data.list

import com.manny0730.dango.core.database.DatePatchMode
import com.manny0730.dango.core.database.MediaTypeKind
import com.manny0730.dango.core.database.ProviderAnimeEntryEntity
import com.manny0730.dango.core.database.UnifiedWatchStatus
import com.manny0730.dango.core.security.AuthProvider
import java.time.LocalDate

data class PartMutationPlan(
    val provider: AuthProvider,
    val mediaTypeKind: MediaTypeKind = MediaTypeKind.ANIME,
    val providerMediaId: Long,
    val targetStatus: UnifiedWatchStatus,
    val targetProgress: Int,
    val targetProgressVolumes: Int = 0,
    val targetScoreNormalized10: Double,
    val targetIsRewatching: Boolean,
    val targetStartedAtIso: String? = null,
    val startedAtMode: DatePatchMode = DatePatchMode.UNCHANGED,
    val targetCompletedAtIso: String? = null,
    val completedAtMode: DatePatchMode = DatePatchMode.UNCHANGED,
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
        todayIso: String? = null,
        startedAtOverride: DateOverride = DateOverride.Auto,
        completedAtOverride: DateOverride = DateOverride.Auto,
        autoStampDates: Boolean = true,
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
                todayIso = todayIso,
                startedAtOverride = startedAtOverride,
                completedAtOverride = completedAtOverride,
                autoStampDates = autoStampDates,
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
                todayIso = todayIso,
                startedAtOverride = startedAtOverride,
                completedAtOverride = completedAtOverride,
                autoStampDates = autoStampDates,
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
        todayIso: String? = null,
        startedAtOverride: DateOverride = DateOverride.Auto,
        completedAtOverride: DateOverride = DateOverride.Auto,
        autoStampDates: Boolean = true,
    ): List<PartMutationPlan> {
        if (parts.isEmpty()) return emptyList()
        val ordered = parts.sortedBy { it.sequenceOrder }
        val shouldResolveDates = todayIso != null ||
            startedAtOverride !is DateOverride.Auto ||
            completedAtOverride !is DateOverride.Auto
        val effectiveTodayIso = todayIso ?: LocalDate.now().toString()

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
            val resolvedDates = if (shouldResolveDates) {
                WatchDateRules.resolveForExistingEntry(
                    existingStartedAt = entry.startedAtIso,
                    existingCompletedAt = entry.completedAtIso,
                    previousStatus = entry.userStatus,
                    previousProgress = entry.progress,
                    targetStatus = targetStatus,
                    targetProgress = clampedProgress,
                    targetIsRewatching = targetIsRewatching,
                    todayIso = effectiveTodayIso,
                    startedAtOverride = startedAtOverride,
                    completedAtOverride = completedAtOverride,
                    autoStampDates = autoStampDates,
                )
            } else {
                ResolvedWatchDates(
                    startedAtIso = entry.startedAtIso,
                    startedAtMode = DatePatchMode.UNCHANGED,
                    completedAtIso = entry.completedAtIso,
                    completedAtMode = DatePatchMode.UNCHANGED,
                )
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
                targetStartedAtIso = resolvedDates.startedAtIso,
                startedAtMode = resolvedDates.startedAtMode,
                targetCompletedAtIso = resolvedDates.completedAtIso,
                completedAtMode = resolvedDates.completedAtMode,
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

            val resolvedDates = if (shouldResolveDates) {
                WatchDateRules.resolveForExistingEntry(
                    existingStartedAt = entry.startedAtIso,
                    existingCompletedAt = entry.completedAtIso,
                    previousStatus = entry.userStatus,
                    previousProgress = entry.progress,
                    targetStatus = partStatus,
                    targetProgress = partProgress,
                    targetIsRewatching = partRewatching,
                    todayIso = effectiveTodayIso,
                    startedAtOverride = if (index == 0) startedAtOverride else DateOverride.Auto,
                    completedAtOverride = if (isLastPart) completedAtOverride else DateOverride.Auto,
                    autoStampDates = autoStampDates,
                )
            } else {
                ResolvedWatchDates(
                    startedAtIso = entry.startedAtIso,
                    startedAtMode = DatePatchMode.UNCHANGED,
                    completedAtIso = entry.completedAtIso,
                    completedAtMode = DatePatchMode.UNCHANGED,
                )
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
                targetStartedAtIso = resolvedDates.startedAtIso,
                startedAtMode = resolvedDates.startedAtMode,
                targetCompletedAtIso = resolvedDates.completedAtIso,
                completedAtMode = resolvedDates.completedAtMode,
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
        kotlin.math.abs(entry.scoreNormalized10 - plan.targetScoreNormalized10) > 0.01 ||
        plan.startedAtMode != DatePatchMode.UNCHANGED ||
        plan.completedAtMode != DatePatchMode.UNCHANGED
}
