package com.manny0730.dango.core.preferences

import com.manny0730.dango.core.database.MediaTypeKind
import com.manny0730.dango.data.list.WatchlistSortOption
import com.manny0730.dango.data.schedule.ScheduleFilterMode
import com.manny0730.dango.ui.shell.ShellTab
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class UserPreferencesStoreTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun defaults_matchMilestone5Specification() {
        val defaults = UserPreferences()

        assertEquals(StartTabPreference.ANIME, defaults.startTab)
        assertEquals(ShellTab.ANIME, defaults.lastVisitedTab)
        assertEquals(AnimeCategoryPreference.WATCHING, defaults.defaultAnimeCategory)
        assertEquals(AnimeSortPreference.NEXT_TO_AIR, defaults.defaultAnimeSort)
        assertEquals(MangaCategoryPreference.READING, defaults.defaultMangaCategory)
        assertEquals(MangaSortPreference.UPDATED_AT, defaults.defaultMangaSort)
        assertEquals(ScheduleFilterMode.ALL, defaults.defaultScheduleFilter)
        assertEquals(MediaTypeKind.ANIME, defaults.defaultDiscoverKind)

        assertEquals(TitleLanguagePreference.ENGLISH, defaults.titleLanguage)
        assertFalse(defaults.includeAdultContent)

        assertTrue(defaults.autoCompleteOnMax)
        assertTrue(defaults.autoStampDates)
        assertTrue(defaults.hapticsEnabled)

        assertFalse(defaults.episodeNotificationsEnabled)
        assertEquals(NotificationScope.WATCHING_AND_PLAN_TO_WATCH, defaults.notificationScope)
        assertEquals(0, defaults.notificationDelayMinutes)

        assertEquals(ThemeModePreference.SYSTEM, defaults.themeMode)
        assertEquals(ColorPalettePreference.DANGO_CUSTOM, defaults.colorPalette)
    }

    @Test
    fun dataStoreRoundTrip_persistsAcrossRecreatedInstancesAndColdAwaitLoaded() = runTest {
        val file = File(tempFolder.newFolder("prefs_rt"), "dango_preferences.json")
        val dispatcher = StandardTestDispatcher(testScheduler)
        val firstScope = CoroutineScope(SupervisorJob() + dispatcher)

        val store1 = DataStoreUserPreferencesStore(
            produceFile = { file },
            ioScope = firstScope,
        )
        store1.setStartTab(StartTabPreference.LAST_VISITED)
        store1.setLastVisitedTab(ShellTab.SCHEDULE)
        store1.setDefaultAnimeCategory(AnimeCategoryPreference.REMEMBER_LAST)
        store1.setLastAnimeCategory(SavedWatchlistCategory.PLAN_TO_WATCH)
        store1.setDefaultAnimeSort(AnimeSortPreference.REMEMBER_LAST)
        store1.setLastAnimeSort(WatchlistSortOption.SCORE)
        store1.setDefaultMangaCategory(MangaCategoryPreference.REMEMBER_LAST)
        store1.setLastMangaCategory(SavedWatchlistCategory.COMPLETED)
        store1.setDefaultMangaSort(MangaSortPreference.REMEMBER_LAST)
        store1.setLastMangaSort(WatchlistSortOption.NEXT_TO_AIR) // Invalid for manga -> coerced
        store1.setDefaultScheduleFilter(ScheduleFilterMode.MY_LIST)
        store1.setDefaultDiscoverKind(MediaTypeKind.MANGA)
        store1.setTitleLanguage(TitleLanguagePreference.ROMAJI)
        store1.setIncludeAdultContent(true)
        store1.setAutoCompleteOnMax(false)
        store1.setAutoStampDates(false)
        store1.setHapticsEnabled(false)
        store1.setEpisodeNotificationsEnabled(true)
        store1.setNotificationScope(NotificationScope.WATCHING_ONLY)
        store1.setNotificationDelayMinutes(30)
        store1.setThemeMode(ThemeModePreference.DARK)
        store1.setColorPalette(ColorPalettePreference.DYNAMIC_MATERIAL_YOU)
        firstScope.cancel()

        // Recreate store against same file to simulate cold process / worker restart.
        val secondScope = CoroutineScope(SupervisorJob() + dispatcher)
        val store2 = DataStoreUserPreferencesStore(
            produceFile = { file },
            ioScope = secondScope,
        )
        val loaded = store2.awaitLoaded()

        assertTrue(store2.isLoaded.value)
        assertEquals(ShellTab.SCHEDULE, loaded.resolveStartupTab())
        assertEquals(SavedWatchlistCategory.PLAN_TO_WATCH, loaded.resolveStartupAnimeCategory())
        assertEquals(WatchlistSortOption.SCORE, loaded.resolveStartupAnimeSort())
        assertEquals(SavedWatchlistCategory.COMPLETED, loaded.resolveStartupMangaCategory())
        assertEquals(WatchlistSortOption.LAST_UPDATED, loaded.resolveStartupMangaSort())
        assertEquals(ScheduleFilterMode.MY_LIST, loaded.defaultScheduleFilter)
        assertEquals(MediaTypeKind.MANGA, loaded.defaultDiscoverKind)
        assertEquals(TitleLanguagePreference.ROMAJI, loaded.titleLanguage)
        assertTrue(loaded.includeAdultContent)
        assertFalse(loaded.autoCompleteOnMax)
        assertFalse(loaded.autoStampDates)
        assertFalse(loaded.hapticsEnabled)
        assertTrue(loaded.episodeNotificationsEnabled)
        assertTrue(loaded.hasMigratedLegacyNotificationToggle)
        assertEquals(NotificationScope.WATCHING_ONLY, loaded.notificationScope)
        assertEquals(30, loaded.notificationDelayMinutes)
        assertEquals(ThemeModePreference.DARK, loaded.themeMode)
        assertEquals(ColorPalettePreference.DYNAMIC_MATERIAL_YOU, loaded.colorPalette)
        secondScope.cancel()
    }

    @Test
    fun invalidDelayAndCorruptedJson_sanitizeAndRecoverGracefully() = runTest {
        val dir = tempFolder.newFolder("prefs_corrupt")
        val file = File(dir, "dango_preferences.json")
        file.writeText("{not valid json")

        val dispatcher = StandardTestDispatcher(testScheduler)
        val scope = CoroutineScope(SupervisorJob() + dispatcher)
        val store = DataStoreUserPreferencesStore(
            produceFile = { file },
            ioScope = scope,
        )

        // Corruption handler replaces corrupt file cleanly with defaults.
        val recovered = store.awaitLoaded()
        assertEquals(UserPreferences(), recovered)

        // Unsupported delay minutes coerce to 0, while 60 is accepted.
        store.setNotificationDelayMinutes(45)
        assertEquals(0, store.preferences.value.notificationDelayMinutes)
        store.setNotificationDelayMinutes(60)
        assertEquals(60, store.preferences.value.notificationDelayMinutes)
        scope.cancel()
    }
}
