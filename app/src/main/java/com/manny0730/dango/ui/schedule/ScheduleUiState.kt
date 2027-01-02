package com.manny0730.dango.ui.schedule

import androidx.compose.runtime.Immutable
import com.manny0730.dango.core.preferences.TitleLanguagePreference
import com.manny0730.dango.data.list.WatchlistMode
import com.manny0730.dango.data.schedule.AiringScheduleGrouper
import com.manny0730.dango.data.schedule.ScheduleDayBucket
import com.manny0730.dango.data.schedule.ScheduleEntryUi
import com.manny0730.dango.data.schedule.ScheduleFilterMode

@Immutable
sealed interface ScheduleErrorUi {
    @Immutable
    data class RateLimited(val retryAfterSeconds: Int) : ScheduleErrorUi

    @Immutable
    data object Offline : ScheduleErrorUi
}

@Immutable
data class ScheduleUiState(
    val mode: WatchlistMode? = null,
    val days: List<ScheduleDayBucket> = emptyList(),
    val selectedDayIndex: Int = AiringScheduleGrouper.DEFAULT_TODAY_INDEX,
    val filterMode: ScheduleFilterMode = ScheduleFilterMode.ALL,
    val isInitialLoading: Boolean = false,
    val isRefreshing: Boolean = false,
    val error: ScheduleErrorUi? = null,
    val hasLoadedOnce: Boolean = false,
    val notificationsEnabled: Boolean = false,
    val titleLanguage: TitleLanguagePreference = TitleLanguagePreference.ENGLISH,
) {
    val selectedDay: ScheduleDayBucket?
        get() = days.getOrNull(selectedDayIndex)
            ?: days.getOrNull(AiringScheduleGrouper.DEFAULT_TODAY_INDEX)
            ?: days.firstOrNull()

    val visibleEntries: List<ScheduleEntryUi>
        get() = selectedDay?.let { day ->
            AiringScheduleGrouper.filterEntries(day.entries, filterMode)
        }.orEmpty()

    val selectedDayAllCount: Int
        get() = selectedDay?.entries?.size ?: 0

    val selectedDayMyListCount: Int
        get() = selectedDay?.entries?.count { it.isTracked } ?: 0
}
