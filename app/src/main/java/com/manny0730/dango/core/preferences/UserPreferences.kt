package com.manny0730.dango.core.preferences

import com.manny0730.dango.core.database.MediaTypeKind
import com.manny0730.dango.core.database.UnifiedWatchStatus
import com.manny0730.dango.data.list.WatchlistSortOption
import com.manny0730.dango.data.schedule.ScheduleFilterMode
import com.manny0730.dango.ui.shell.ShellTab
import kotlinx.serialization.Serializable

@Serializable
enum class StartTabPreference {
    ANIME,
    MANGA,
    SCHEDULE,
    DISCOVER,
    LAST_VISITED,
}

@Serializable
enum class SavedWatchlistCategory {
    ALL,
    WATCHING,
    PLAN_TO_WATCH,
    ON_HOLD,
    COMPLETED,
    DROPPED,
    ;

    fun toStatusOrNull(): UnifiedWatchStatus? = when (this) {
        ALL -> null
        WATCHING -> UnifiedWatchStatus.WATCHING
        PLAN_TO_WATCH -> UnifiedWatchStatus.PLAN_TO_WATCH
        ON_HOLD -> UnifiedWatchStatus.ON_HOLD
        COMPLETED -> UnifiedWatchStatus.COMPLETED
        DROPPED -> UnifiedWatchStatus.DROPPED
    }

    companion object {
        fun fromSelection(
            isShowingAll: Boolean,
            status: UnifiedWatchStatus,
        ): SavedWatchlistCategory = if (isShowingAll) {
            ALL
        } else {
            when (status) {
                UnifiedWatchStatus.WATCHING -> WATCHING
                UnifiedWatchStatus.PLAN_TO_WATCH -> PLAN_TO_WATCH
                UnifiedWatchStatus.ON_HOLD -> ON_HOLD
                UnifiedWatchStatus.COMPLETED -> COMPLETED
                UnifiedWatchStatus.DROPPED -> DROPPED
            }
        }
    }
}

@Serializable
enum class AnimeCategoryPreference {
    WATCHING,
    ALL,
    PLAN_TO_WATCH,
    ON_HOLD,
    COMPLETED,
    DROPPED,
    REMEMBER_LAST,
}

@Serializable
enum class AnimeSortPreference {
    NEXT_TO_AIR,
    TITLE,
    PROGRESS,
    SCORE,
    UPDATED_AT,
    REMEMBER_LAST,
}

@Serializable
enum class MangaCategoryPreference {
    READING,
    ALL,
    PLAN_TO_READ,
    ON_HOLD,
    COMPLETED,
    DROPPED,
    REMEMBER_LAST,
}

@Serializable
enum class MangaSortPreference {
    UPDATED_AT,
    TITLE,
    PROGRESS,
    SCORE,
    REMEMBER_LAST,
}

@Serializable
enum class TitleLanguagePreference {
    ENGLISH,
    ROMAJI,
    NATIVE,
}

@Serializable
enum class NotificationScope {
    WATCHING_AND_PLAN_TO_WATCH,
    WATCHING_ONLY,
}

@Serializable
enum class ThemeModePreference {
    SYSTEM,
    DARK,
    LIGHT,
}

@Serializable
enum class ColorPalettePreference {
    DANGO_CUSTOM,
    DYNAMIC_MATERIAL_YOU,
}

@Serializable
data class UserPreferences(
    // Launch & Screen Defaults (applied on cold start)
    val startTab: StartTabPreference = StartTabPreference.ANIME,
    val lastVisitedTab: ShellTab = ShellTab.ANIME,
    val defaultAnimeCategory: AnimeCategoryPreference = AnimeCategoryPreference.WATCHING,
    val lastAnimeCategory: SavedWatchlistCategory = SavedWatchlistCategory.WATCHING,
    val defaultAnimeSort: AnimeSortPreference = AnimeSortPreference.NEXT_TO_AIR,
    val lastAnimeSort: WatchlistSortOption = WatchlistSortOption.NEXT_TO_AIR,
    val defaultMangaCategory: MangaCategoryPreference = MangaCategoryPreference.READING,
    val lastMangaCategory: SavedWatchlistCategory = SavedWatchlistCategory.WATCHING,
    val defaultMangaSort: MangaSortPreference = MangaSortPreference.UPDATED_AT,
    val lastMangaSort: WatchlistSortOption = WatchlistSortOption.LAST_UPDATED,
    val defaultScheduleFilter: ScheduleFilterMode = ScheduleFilterMode.ALL,
    val defaultDiscoverKind: MediaTypeKind = MediaTypeKind.ANIME,

    // Display & Titles
    val titleLanguage: TitleLanguagePreference = TitleLanguagePreference.ENGLISH,
    val includeAdultContent: Boolean = false,

    // Tracking & Controls
    val autoCompleteOnMax: Boolean = true,
    val autoStampDates: Boolean = true,
    val hapticsEnabled: Boolean = true,

    // Notifications
    val episodeNotificationsEnabled: Boolean = false,
    val notificationScope: NotificationScope = NotificationScope.WATCHING_AND_PLAN_TO_WATCH,
    val notificationDelayMinutes: Int = 0,
    val hasMigratedLegacyNotificationToggle: Boolean = false,

    // Appearance
    val themeMode: ThemeModePreference = ThemeModePreference.SYSTEM,
    val colorPalette: ColorPalettePreference = ColorPalettePreference.DANGO_CUSTOM,
) {
    fun resolveStartupTab(): ShellTab = when (startTab) {
        StartTabPreference.ANIME -> ShellTab.ANIME
        StartTabPreference.MANGA -> ShellTab.MANGA
        StartTabPreference.SCHEDULE -> ShellTab.SCHEDULE
        StartTabPreference.DISCOVER -> ShellTab.DISCOVER
        StartTabPreference.LAST_VISITED -> lastVisitedTab
    }

    fun resolveStartupAnimeCategory(): SavedWatchlistCategory = when (defaultAnimeCategory) {
        AnimeCategoryPreference.WATCHING -> SavedWatchlistCategory.WATCHING
        AnimeCategoryPreference.ALL -> SavedWatchlistCategory.ALL
        AnimeCategoryPreference.PLAN_TO_WATCH -> SavedWatchlistCategory.PLAN_TO_WATCH
        AnimeCategoryPreference.ON_HOLD -> SavedWatchlistCategory.ON_HOLD
        AnimeCategoryPreference.COMPLETED -> SavedWatchlistCategory.COMPLETED
        AnimeCategoryPreference.DROPPED -> SavedWatchlistCategory.DROPPED
        AnimeCategoryPreference.REMEMBER_LAST -> lastAnimeCategory
    }

    fun resolveStartupAnimeSort(): WatchlistSortOption = when (defaultAnimeSort) {
        AnimeSortPreference.NEXT_TO_AIR -> WatchlistSortOption.NEXT_TO_AIR
        AnimeSortPreference.TITLE -> WatchlistSortOption.TITLE
        AnimeSortPreference.PROGRESS -> WatchlistSortOption.PROGRESS
        AnimeSortPreference.SCORE -> WatchlistSortOption.SCORE
        AnimeSortPreference.UPDATED_AT -> WatchlistSortOption.LAST_UPDATED
        AnimeSortPreference.REMEMBER_LAST -> lastAnimeSort
    }

    fun resolveStartupMangaCategory(): SavedWatchlistCategory = when (defaultMangaCategory) {
        MangaCategoryPreference.READING -> SavedWatchlistCategory.WATCHING
        MangaCategoryPreference.ALL -> SavedWatchlistCategory.ALL
        MangaCategoryPreference.PLAN_TO_READ -> SavedWatchlistCategory.PLAN_TO_WATCH
        MangaCategoryPreference.ON_HOLD -> SavedWatchlistCategory.ON_HOLD
        MangaCategoryPreference.COMPLETED -> SavedWatchlistCategory.COMPLETED
        MangaCategoryPreference.DROPPED -> SavedWatchlistCategory.DROPPED
        MangaCategoryPreference.REMEMBER_LAST -> lastMangaCategory
    }

    fun resolveStartupMangaSort(): WatchlistSortOption = when (defaultMangaSort) {
        MangaSortPreference.UPDATED_AT -> WatchlistSortOption.LAST_UPDATED
        MangaSortPreference.TITLE -> WatchlistSortOption.TITLE
        MangaSortPreference.PROGRESS -> WatchlistSortOption.PROGRESS
        MangaSortPreference.SCORE -> WatchlistSortOption.SCORE
        MangaSortPreference.REMEMBER_LAST -> {
            if (lastMangaSort == WatchlistSortOption.NEXT_TO_AIR) {
                WatchlistSortOption.LAST_UPDATED
            } else {
                lastMangaSort
            }
        }
    }

    companion object {
        val ALLOWED_NOTIFICATION_DELAYS = listOf(0, 30, 60)

        fun sanitizeNotificationDelayMinutes(minutes: Int): Int =
            if (minutes in ALLOWED_NOTIFICATION_DELAYS) minutes else 0
    }
}
