package com.manny0730.dango.data.catalog

import androidx.compose.runtime.Immutable
import java.time.Clock
import java.time.LocalDate

enum class AnimeSeason(
    val aniListName: String,
    val malName: String,
    val displayName: String,
) {
    WINTER(aniListName = "WINTER", malName = "winter", displayName = "Winter"),
    SPRING(aniListName = "SPRING", malName = "spring", displayName = "Spring"),
    SUMMER(aniListName = "SUMMER", malName = "summer", displayName = "Summer"),
    FALL(aniListName = "FALL", malName = "fall", displayName = "Fall"),
}

@Immutable
data class MediaSeasonWindow(
    val season: AnimeSeason,
    val year: Int,
) {
    val displayLabel: String
        get() = "${season.displayName} $year"
}

/**
 * Computes the current anime broadcast season and year from the local clock:
 * Jan–Mar = WINTER, Apr–Jun = SPRING, Jul–Sep = SUMMER, Oct–Dec = FALL.
 */
object SeasonCalculator {

    fun currentSeason(clock: Clock = Clock.systemDefaultZone()): MediaSeasonWindow =
        forDate(LocalDate.now(clock))

    fun forDate(date: LocalDate): MediaSeasonWindow =
        forMonth(month = date.monthValue, year = date.year)

    fun forMonth(month: Int, year: Int): MediaSeasonWindow {
        require(month in 1..12) { "Month must be in 1..12, got $month" }
        val season = when (month) {
            in 1..3 -> AnimeSeason.WINTER
            in 4..6 -> AnimeSeason.SPRING
            in 7..9 -> AnimeSeason.SUMMER
            else -> AnimeSeason.FALL
        }
        return MediaSeasonWindow(season = season, year = year)
    }
}
