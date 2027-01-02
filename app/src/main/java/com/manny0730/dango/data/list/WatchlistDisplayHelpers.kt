package com.manny0730.dango.data.list

import androidx.compose.runtime.Immutable
import com.manny0730.dango.core.database.MediaTypeKind
import com.manny0730.dango.core.database.UnifiedWatchStatus

/**
 * Active-use status order shared by the collapsible bottom-bar category menu (below `All`),
 * Quick Edit status chips, and quick-move actions.
 */
val WATCHLIST_TAB_ORDER: List<UnifiedWatchStatus> = listOf(
    UnifiedWatchStatus.WATCHING,
    UnifiedWatchStatus.PLAN_TO_WATCH,
    UnifiedWatchStatus.ON_HOLD,
    UnifiedWatchStatus.COMPLETED,
    UnifiedWatchStatus.DROPPED,
)

@Immutable
data class QuickMoveOption(
    val status: UnifiedWatchStatus,
    val label: String,
)

@Immutable
data class AiringDisplayInfo(
    val countdownText: String,
    val episodesBehind: Int,
)

object WatchlistDisplayHelpers {

    fun statusDisplayLabel(
        status: UnifiedWatchStatus,
        mode: WatchlistMode?,
        mediaTypeKind: MediaTypeKind,
    ): String {
        val isManga = mediaTypeKind == MediaTypeKind.MANGA
        val isAniListOnly = mode == WatchlistMode.ANILIST_ONLY
        return when (status) {
            UnifiedWatchStatus.WATCHING -> if (isManga) "Reading" else "Watching"
            UnifiedWatchStatus.PLAN_TO_WATCH -> when {
                isAniListOnly -> "Planning"
                isManga -> "Plan to Read"
                else -> "Plan to Watch"
            }

            UnifiedWatchStatus.ON_HOLD -> if (isAniListOnly) "Paused" else "On Hold"
            UnifiedWatchStatus.COMPLETED -> "Completed"
            UnifiedWatchStatus.DROPPED -> "Dropped"
        }
    }

    fun shortStatusLabel(
        status: UnifiedWatchStatus,
        mode: WatchlistMode? = null,
        mediaTypeKind: MediaTypeKind = MediaTypeKind.ANIME,
    ): String = statusDisplayLabel(status, mode, mediaTypeKind)

    /**
     * Returns provider- and media-kind-aware quick-move destinations, always excluding the item's
     * current status.
     */
    fun quickMoveOptions(
        currentStatus: UnifiedWatchStatus,
        mode: WatchlistMode?,
        mediaTypeKind: MediaTypeKind,
    ): List<QuickMoveOption> = WATCHLIST_TAB_ORDER
        .asSequence()
        .filter { it != currentStatus }
        .map { target ->
            QuickMoveOption(
                status = target,
                label = statusDisplayLabel(
                    status = target,
                    mode = mode,
                    mediaTypeKind = mediaTypeKind,
                ),
            )
        }
        .toList()

    fun formatMediaTypeLabel(
        rawMediaType: String?,
        mediaTypeKind: MediaTypeKind,
    ): String? {
        val normalized = rawMediaType?.trim()?.lowercase()?.takeIf { it.isNotEmpty() }
            ?: return if (mediaTypeKind == MediaTypeKind.MANGA) "Manga" else null
        return when (normalized) {
            "tv" -> "TV"
            "tv_short" -> "TV Short"
            "ona" -> "ONA"
            "ova" -> "OVA"
            "movie" -> "Movie"
            "special" -> "Special"
            "music" -> "Music"
            "cm" -> "CM"
            "pv" -> "PV"
            "manga" -> "Manga"
            "light_novel", "novel" -> "Light Novel"
            "one_shot" -> "One-shot"
            "manhwa" -> "Manhwa"
            "manhua" -> "Manhua"
            "doujinshi" -> "Doujinshi"
            "oel" -> "OEL"
            "unknown" -> null
            else -> normalized.replace('_', ' ').replaceFirstChar { it.uppercaseChar() }
        }
    }

    fun formatAiringStatusLabel(
        rawStatus: String?,
        mediaTypeKind: MediaTypeKind,
    ): String? {
        val normalized = rawStatus?.trim()?.lowercase()?.takeIf { it.isNotEmpty() } ?: return null
        return when (normalized) {
            "currently_airing", "releasing" -> if (mediaTypeKind == MediaTypeKind.MANGA) "Publishing" else "Airing"
            "currently_publishing" -> "Publishing"
            "finished_airing", "finished" -> "Finished"
            "not_yet_aired", "not_yet_released" -> "Upcoming"
            "hiatus", "on_hiatus" -> "Hiatus"
            "cancelled", "discontinued" -> "Cancelled"
            else -> normalized.replace('_', ' ').replaceFirstChar { it.uppercaseChar() }
        }
    }

    fun formatSeasonLabel(
        season: String?,
        year: Int?,
    ): String? {
        val cleanSeason = season?.trim()?.lowercase()?.takeIf { it.isNotEmpty() }?.let { raw ->
            when (raw) {
                "winter" -> "Winter"
                "spring" -> "Spring"
                "summer" -> "Summer"
                "fall", "autumn" -> "Fall"
                else -> raw.replaceFirstChar { it.uppercaseChar() }
            }
        }
        return when {
            cleanSeason != null && year != null -> "$cleanSeason $year"
            year != null -> year.toString()
            else -> cleanSeason
        }
    }

    fun isNextToAirSortSupported(
        mode: WatchlistMode?,
        mediaTypeKind: MediaTypeKind,
    ): Boolean = mediaTypeKind == MediaTypeKind.ANIME &&
        (mode == WatchlistMode.ANILIST_ONLY || mode == WatchlistMode.MERGED)

    fun availableSortOptions(
        mode: WatchlistMode?,
        mediaTypeKind: MediaTypeKind,
    ): List<WatchlistSortOption> = if (isNextToAirSortSupported(mode, mediaTypeKind)) {
        listOf(
            WatchlistSortOption.LAST_UPDATED,
            WatchlistSortOption.NEXT_TO_AIR,
            WatchlistSortOption.TITLE,
            WatchlistSortOption.SCORE,
            WatchlistSortOption.PROGRESS,
        )
    } else {
        listOf(
            WatchlistSortOption.LAST_UPDATED,
            WatchlistSortOption.TITLE,
            WatchlistSortOption.SCORE,
            WatchlistSortOption.PROGRESS,
        )
    }

    fun effectiveSortOption(
        selected: WatchlistSortOption,
        mode: WatchlistMode?,
        mediaTypeKind: MediaTypeKind,
    ): WatchlistSortOption = if (
        selected == WatchlistSortOption.NEXT_TO_AIR &&
        !isNextToAirSortSupported(mode, mediaTypeKind)
    ) {
        WatchlistSortOption.LAST_UPDATED
    } else {
        selected
    }

    /**
     * Computes a compact countdown (`Ep 11 in 6d 14h`) and behind count (`> 0`) for airing anime.
     * Enforces a strict staleness guard: returns `null` if [nextAiringAtEpochSec] is missing or
     * no longer strictly in the future relative to [nowEpochSec].
     */
    fun computeAiringDisplayInfo(
        nextAiringEpisode: Int?,
        nextAiringAtEpochSec: Long?,
        currentProgress: Int,
        status: UnifiedWatchStatus,
        nowEpochSec: Long,
    ): AiringDisplayInfo? {
        if (nextAiringEpisode == null || nextAiringEpisode <= 0) return null
        if (nextAiringAtEpochSec == null || nextAiringAtEpochSec <= nowEpochSec) return null

        val remainingSec = nextAiringAtEpochSec - nowEpochSec
        val totalMinutes = remainingSec / 60L
        val days = totalMinutes / (60L * 24L)
        val hours = (totalMinutes % (60L * 24L)) / 60L
        val minutes = totalMinutes % 60L

        val durationPart = when {
            days > 0L -> "${days}d ${hours}h"
            hours > 0L -> "${hours}h ${minutes}m"
            else -> "${minutes.coerceAtLeast(1L)}m"
        }
        val countdownText = "Ep $nextAiringEpisode in $durationPart"

        val airedEpisodes = (nextAiringEpisode - 1).coerceAtLeast(0)
        val behind = if (status != UnifiedWatchStatus.COMPLETED) {
            (airedEpisodes - currentProgress).coerceAtLeast(0)
        } else {
            0
        }

        return AiringDisplayInfo(
            countdownText = countdownText,
            episodesBehind = behind,
        )
    }

    fun filterAndSortItems(
        items: List<ReconciledWatchlistItem>,
        statusFilter: UnifiedWatchStatus?,
        query: String,
        sortOption: WatchlistSortOption,
        nowEpochSec: Long = System.currentTimeMillis() / 1000L,
    ): List<ReconciledWatchlistItem> {
        val trimmedQuery = query.trim().lowercase()
        val filtered = items.asSequence()
            .filter { item -> statusFilter == null || item.effectiveStatus == statusFilter }
            .filter { item ->
                if (trimmedQuery.isEmpty()) {
                    true
                } else {
                    item.displayTitle.lowercase().contains(trimmedQuery) ||
                        item.searchTitles.any { it.lowercase().contains(trimmedQuery) }
                }
            }

        val comparator: Comparator<ReconciledWatchlistItem> = when (sortOption) {
            WatchlistSortOption.LAST_UPDATED ->
                compareByDescending<ReconciledWatchlistItem> { it.updatedAtEpochSec }
                    .thenBy { it.displayTitle.lowercase() }
                    .thenBy { it.groupId }

            WatchlistSortOption.TITLE ->
                compareBy<ReconciledWatchlistItem> { it.displayTitle.lowercase() }
                    .thenBy { it.groupId }

            WatchlistSortOption.SCORE ->
                compareByDescending<ReconciledWatchlistItem> { it.effectiveScoreNormalized10 }
                    .thenByDescending { it.updatedAtEpochSec }
                    .thenBy { it.displayTitle.lowercase() }

            WatchlistSortOption.PROGRESS ->
                compareByDescending<ReconciledWatchlistItem> { it.effectiveProgress }
                    .thenByDescending { it.updatedAtEpochSec }
                    .thenBy { it.displayTitle.lowercase() }

            WatchlistSortOption.NEXT_TO_AIR -> Comparator { a, b ->
                val aAiring = a.nextAiringAtEpochSec?.takeIf { it > nowEpochSec }
                val bAiring = b.nextAiringAtEpochSec?.takeIf { it > nowEpochSec }
                when {
                    aAiring != null && bAiring != null -> {
                        val cmp = aAiring.compareTo(bAiring)
                        if (cmp != 0) cmp else compareTitleThenGroup(a, b)
                    }

                    aAiring != null -> -1
                    bAiring != null -> 1
                    else -> {
                        val updatedCmp = b.updatedAtEpochSec.compareTo(a.updatedAtEpochSec)
                        if (updatedCmp != 0) updatedCmp else compareTitleThenGroup(a, b)
                    }
                }
            }
        }

        return filtered.sortedWith(comparator).toList()
    }

    private fun compareTitleThenGroup(
        a: ReconciledWatchlistItem,
        b: ReconciledWatchlistItem,
    ): Int {
        val titleCmp = a.displayTitle.lowercase().compareTo(b.displayTitle.lowercase())
        return if (titleCmp != 0) titleCmp else a.groupId.compareTo(b.groupId)
    }
}
