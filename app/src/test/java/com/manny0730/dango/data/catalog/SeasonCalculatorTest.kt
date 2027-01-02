package com.manny0730.dango.data.catalog

import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import org.junit.Assert.assertEquals
import org.junit.Test

class SeasonCalculatorTest {

    @Test
    fun forDate_mapsAllFourQuartersAndBoundaryDatesAccurately() {
        val cases = listOf(
            LocalDate.of(2026, 1, 1) to MediaSeasonWindow(AnimeSeason.WINTER, 2026),
            LocalDate.of(2026, 2, 14) to MediaSeasonWindow(AnimeSeason.WINTER, 2026),
            LocalDate.of(2026, 3, 31) to MediaSeasonWindow(AnimeSeason.WINTER, 2026),
            LocalDate.of(2026, 4, 1) to MediaSeasonWindow(AnimeSeason.SPRING, 2026),
            LocalDate.of(2026, 5, 15) to MediaSeasonWindow(AnimeSeason.SPRING, 2026),
            LocalDate.of(2026, 6, 30) to MediaSeasonWindow(AnimeSeason.SPRING, 2026),
            LocalDate.of(2026, 7, 1) to MediaSeasonWindow(AnimeSeason.SUMMER, 2026),
            LocalDate.of(2026, 8, 20) to MediaSeasonWindow(AnimeSeason.SUMMER, 2026),
            LocalDate.of(2026, 9, 30) to MediaSeasonWindow(AnimeSeason.SUMMER, 2026),
            LocalDate.of(2026, 10, 1) to MediaSeasonWindow(AnimeSeason.FALL, 2026),
            LocalDate.of(2026, 11, 10) to MediaSeasonWindow(AnimeSeason.FALL, 2026),
            LocalDate.of(2026, 12, 31) to MediaSeasonWindow(AnimeSeason.FALL, 2026),
        )

        for ((date, expected) in cases) {
            assertEquals("Failed for $date", expected, SeasonCalculator.forDate(date))
        }
    }

    @Test
    fun animeSeason_mapsAniListUppercaseAndMalLowercase() {
        assertEquals("WINTER", AnimeSeason.WINTER.aniListName)
        assertEquals("winter", AnimeSeason.WINTER.malName)
        assertEquals("SPRING", AnimeSeason.SPRING.aniListName)
        assertEquals("spring", AnimeSeason.SPRING.malName)
        assertEquals("SUMMER", AnimeSeason.SUMMER.aniListName)
        assertEquals("summer", AnimeSeason.SUMMER.malName)
        assertEquals("FALL", AnimeSeason.FALL.aniListName)
        assertEquals("fall", AnimeSeason.FALL.malName)
    }

    @Test
    fun currentSeason_readsInjectedClockAndFormatsDisplayLabel() {
        val fixedClock = Clock.fixed(
            Instant.parse("2027-07-15T12:00:00Z"),
            ZoneOffset.UTC,
        )
        val window = SeasonCalculator.currentSeason(fixedClock)
        assertEquals(AnimeSeason.SUMMER, window.season)
        assertEquals(2027, window.year)
        assertEquals("Summer 2027", window.displayLabel)
    }
}
