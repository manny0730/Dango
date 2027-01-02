package com.manny0730.dango.data.profile

import androidx.compose.runtime.Immutable
import com.manny0730.dango.core.database.MediaTypeKind
import com.manny0730.dango.core.security.AuthProvider
import com.manny0730.dango.data.catalog.MediaSeasonWindow
import com.manny0730.dango.data.catalog.SeasonCalculator
import com.manny0730.dango.data.list.ReconciledWatchlistItem
import com.manny0730.dango.data.list.WatchDateRules
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.util.Locale

enum class YearActivityStatusFilter {
    ALL,
    COMPLETED,
    STARTED,
}

enum class YearActivityMediaFilter {
    ALL,
    ANIME,
    MANGA,
}

@Immutable
data class YearActivityEntry(
    val item: ReconciledWatchlistItem,
    val startedAtIso: String?,
    val completedAtIso: String?,
    val startedInYear: Boolean,
    val completedInYear: Boolean,
    val activityDate: LocalDate,
    val watchedSeason: MediaSeasonWindow?,
    val coalescedScoreNormalized10: Double,
) {
    val mediaTypeKind: MediaTypeKind
        get() = item.mediaTypeKind
}

/**
 * Pure-Kotlin extractor shared between [ProfileStatsAggregator] and `YearActivityViewModel`
 * so calendar-year counts, Merged Mode date/score coalescing, sorting, and watched-season
 * derivation stay strictly consistent without throwing on malformed or partial date strings.
 */
object YearActivityExtractor {

    private val PARTIAL_YEAR_MONTH_REGEX = Regex("^(\\d{4})-(\\d{2})$")
    private val PARTIAL_YEAR_ONLY_REGEX = Regex("^(\\d{4})$")
    private val YEAR_MONTH_FORMATTER = DateTimeFormatter.ofPattern("MMM yyyy")

    fun extract(
        animeItems: List<ReconciledWatchlistItem>,
        mangaItems: List<ReconciledWatchlistItem>,
        year: Int,
    ): List<YearActivityEntry> =
        (animeItems.asSequence() + mangaItems.asSequence())
            .mapNotNull { item -> buildEntryForYear(item, year) }
            .sortedWith(ACTIVITY_COMPARATOR)
            .toList()

    fun summarize(
        entries: List<YearActivityEntry>,
        year: Int,
    ): YearToDateSummary {
        var animeStarted = 0
        var animeCompleted = 0
        var mangaStarted = 0
        var mangaCompleted = 0
        for (entry in entries) {
            when (entry.mediaTypeKind) {
                MediaTypeKind.ANIME -> {
                    if (entry.startedInYear) animeStarted++
                    if (entry.completedInYear) animeCompleted++
                }

                MediaTypeKind.MANGA -> {
                    if (entry.startedInYear) mangaStarted++
                    if (entry.completedInYear) mangaCompleted++
                }
            }
        }
        return YearToDateSummary(
            year = year,
            animeStarted = animeStarted,
            animeCompleted = animeCompleted,
            mangaStarted = mangaStarted,
            mangaCompleted = mangaCompleted,
        )
    }

    fun filter(
        entries: List<YearActivityEntry>,
        statusFilter: YearActivityStatusFilter,
        mediaFilter: YearActivityMediaFilter,
    ): List<YearActivityEntry> = entries.filter { entry ->
        val matchesStatus = when (statusFilter) {
            YearActivityStatusFilter.ALL -> entry.startedInYear || entry.completedInYear
            YearActivityStatusFilter.COMPLETED -> entry.completedInYear
            YearActivityStatusFilter.STARTED -> entry.startedInYear
        }
        val matchesMedia = when (mediaFilter) {
            YearActivityMediaFilter.ALL -> true
            YearActivityMediaFilter.ANIME -> entry.mediaTypeKind == MediaTypeKind.ANIME
            YearActivityMediaFilter.MANGA -> entry.mediaTypeKind == MediaTypeKind.MANGA
        }
        matchesStatus && matchesMedia
    }

    /**
     * Derives the watched/read calendar season (`Winter`, `Spring`, `Summer`, `Fall` + year)
     * from [completedAtIso] (falling back to [startedAtIso]). Safely accepts both full
     * `YYYY-MM-DD` and partial `YYYY-MM` date strings, returning `null` without throwing on
     * year-only (`YYYY`), zeroed (`0000-00-00`), or invalid strings.
     */
    fun deriveWatchedSeason(
        completedAtIso: String?,
        startedAtIso: String?,
    ): MediaSeasonWindow? =
        parseSeasonWindowSafe(completedAtIso) ?: parseSeasonWindowSafe(startedAtIso)

    /**
     * Formats full (`YYYY-MM-DD`) and partial (`YYYY-MM`, `YYYY`) historical date strings for
     * display in the Watch Memory sheet without throwing on invalid input.
     */
    fun formatMemoryDate(
        rawDate: String?,
        locale: Locale = Locale.getDefault(),
    ): String? {
        val trimmed = rawDate?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        WatchDateRules.formatDisplayDate(trimmed, locale)?.let { return it }

        PARTIAL_YEAR_MONTH_REGEX.matchEntire(trimmed)?.let { match ->
            val year = match.groupValues[1].toIntOrNull() ?: return null
            val month = match.groupValues[2].toIntOrNull() ?: return null
            if (year !in 1900..2100 || month !in 1..12) return null
            return runCatching {
                YearMonth.of(year, month).format(YEAR_MONTH_FORMATTER.withLocale(locale))
            }.getOrNull()
        }

        PARTIAL_YEAR_ONLY_REGEX.matchEntire(trimmed)?.let { match ->
            val year = match.groupValues[1].toIntOrNull() ?: return null
            if (year !in 1900..2100) return null
            return year.toString()
        }

        return null
    }

    fun coalesceStartDate(item: ReconciledWatchlistItem): LocalDate? {
        WatchDateRules.parseIsoDate(item.effectiveStartedAtIso)?.let { return it }
        val allParts = orderedParts(item)
        return allParts.firstNotNullOfOrNull { part ->
            WatchDateRules.parseIsoDate(part.entry.startedAtIso)
        }
    }

    fun coalesceCompleteDate(item: ReconciledWatchlistItem): LocalDate? {
        WatchDateRules.parseIsoDate(item.effectiveCompletedAtIso)?.let { return it }
        val allParts = orderedParts(item)
        return allParts.lastOrNull { part ->
            WatchDateRules.parseIsoDate(part.entry.completedAtIso) != null
        }?.let { part ->
            WatchDateRules.parseIsoDate(part.entry.completedAtIso)
        }
    }

    /**
     * Coalesces user score across linked MAL and AniList parts so an entry rated on either
     * platform is preserved rather than showing `Unrated`.
     */
    fun coalesceScoreNormalized10(item: ReconciledWatchlistItem): Double {
        if (item.effectiveScoreNormalized10 > 0.0) {
            return item.effectiveScoreNormalized10
        }
        val primaryParts = when (item.primaryDisplayProvider) {
            AuthProvider.MAL -> item.malParts
            AuthProvider.ANILIST -> item.anilistParts
        }
        val secondaryParts = when (item.primaryDisplayProvider) {
            AuthProvider.MAL -> item.anilistParts
            AuthProvider.ANILIST -> item.malParts
        }
        return primaryParts.lastOrNull { it.entry.scoreNormalized10 > 0.0 }?.entry?.scoreNormalized10
            ?: secondaryParts.lastOrNull { it.entry.scoreNormalized10 > 0.0 }?.entry?.scoreNormalized10
            ?: 0.0
    }

    private fun buildEntryForYear(
        item: ReconciledWatchlistItem,
        year: Int,
    ): YearActivityEntry? {
        val startDate = coalesceStartDate(item)
        val completeDate = coalesceCompleteDate(item)
        val startedInYear = startDate?.year == year
        val completedInYear = completeDate?.year == year
        if (!startedInYear && !completedInYear) return null

        val activityDate = when {
            completedInYear && startedInYear -> maxOf(completeDate!!, startDate!!)
            completedInYear -> completeDate!!
            else -> startDate!!
        }

        val startedIso = startDate?.toString()
            ?: item.effectiveStartedAtIso?.trim()?.takeIf { it.isNotEmpty() }
            ?: orderedParts(item).firstNotNullOfOrNull { it.entry.startedAtIso?.trim()?.takeIf(String::isNotEmpty) }
        val completedIso = completeDate?.toString()
            ?: item.effectiveCompletedAtIso?.trim()?.takeIf { it.isNotEmpty() }
            ?: orderedParts(item).lastOrNull { !it.entry.completedAtIso.isNullOrBlank() }?.entry?.completedAtIso?.trim()

        return YearActivityEntry(
            item = item,
            startedAtIso = startedIso,
            completedAtIso = completedIso,
            startedInYear = startedInYear,
            completedInYear = completedInYear,
            activityDate = activityDate,
            watchedSeason = deriveWatchedSeason(completedIso, startedIso),
            coalescedScoreNormalized10 = coalesceScoreNormalized10(item),
        )
    }

    private fun parseSeasonWindowSafe(rawDate: String?): MediaSeasonWindow? {
        val trimmed = rawDate?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        WatchDateRules.parseIsoDate(trimmed)?.let { fullDate ->
            return SeasonCalculator.forDate(fullDate)
        }
        PARTIAL_YEAR_MONTH_REGEX.matchEntire(trimmed)?.let { match ->
            val year = match.groupValues[1].toIntOrNull() ?: return null
            val month = match.groupValues[2].toIntOrNull() ?: return null
            if (year !in 1900..2100 || month !in 1..12) return null
            return runCatching { SeasonCalculator.forMonth(month = month, year = year) }.getOrNull()
        }
        return null
    }

    private fun orderedParts(item: ReconciledWatchlistItem) = when (item.primaryDisplayProvider) {
        AuthProvider.MAL -> item.malParts + item.anilistParts
        AuthProvider.ANILIST -> item.anilistParts + item.malParts
    }

    private val ACTIVITY_COMPARATOR = compareByDescending<YearActivityEntry> { it.activityDate }
        .thenByDescending { it.item.updatedAtEpochSec }
        .thenBy { it.item.displayTitle.lowercase() }
        .thenBy { it.item.groupId }
}
