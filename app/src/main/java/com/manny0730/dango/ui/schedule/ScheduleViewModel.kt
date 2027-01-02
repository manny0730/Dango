package com.manny0730.dango.ui.schedule

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.manny0730.dango.core.database.MediaTypeKind
import com.manny0730.dango.core.database.ProviderAnimeEntryEntity
import com.manny0730.dango.core.notifications.EpisodeNotificationScheduler
import com.manny0730.dango.core.notifications.NotificationPreferencesStore
import com.manny0730.dango.core.preferences.InMemoryUserPreferencesStore
import com.manny0730.dango.core.preferences.UserPreferencesStore
import com.manny0730.dango.core.security.AuthProvider
import com.manny0730.dango.core.security.StoredSessions
import com.manny0730.dango.data.auth.AuthRepository
import com.manny0730.dango.data.list.WatchlistMode
import com.manny0730.dango.data.list.WatchlistRepository
import com.manny0730.dango.data.schedule.AiringScheduleFetchResult
import com.manny0730.dango.data.schedule.AiringScheduleGrouper
import com.manny0730.dango.data.schedule.AiringScheduleRepository
import com.manny0730.dango.data.schedule.RawAiringScheduleEntry
import com.manny0730.dango.data.schedule.ScheduleFilterMode
import java.time.Clock
import java.time.LocalDate
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

class ScheduleViewModel(
    private val authRepository: AuthRepository,
    private val watchlistRepository: WatchlistRepository,
    private val airingScheduleRepository: AiringScheduleRepository,
    private val notificationPreferencesStore: NotificationPreferencesStore,
    private val onToggleNotifications: suspend (Boolean) -> Unit,
    private val onScheduleSynced: suspend () -> Unit = {},
    private val userPreferencesStore: UserPreferencesStore = InMemoryUserPreferencesStore(),
    private val onEnsureNotificationsMigrated: suspend () -> Unit = {},
    private val clock: Clock = Clock.systemDefaultZone(),
) : ViewModel() {

    private val _uiState = MutableStateFlow(
        ScheduleUiState(
            days = AiringScheduleGrouper.buildScheduleBuckets(
                entries = emptyList(),
                localAnimeEntries = emptyList(),
                mode = null,
                today = LocalDate.now(clock),
                zoneId = clock.zone,
            ),
            selectedDayIndex = AiringScheduleGrouper.DEFAULT_TODAY_INDEX,
        ),
    )
    val uiState: StateFlow<ScheduleUiState> = _uiState.asStateFlow()

    private var rawEntries: List<RawAiringScheduleEntry> = emptyList()
    private var localAnimeEntries: List<ProviderAnimeEntryEntity> = emptyList()
    private var loadedForDate: LocalDate? = null
    private var fetchJob: Job? = null
    private var scheduleActivated: Boolean = false
    private var userChangedFilter: Boolean = false
    private var lastObservedIncludeAdult: Boolean? = null

    init {
        viewModelScope.launch {
            runCatching { onEnsureNotificationsMigrated() }
            val loaded = userPreferencesStore.awaitLoaded()
            lastObservedIncludeAdult = loaded.includeAdultContent
            _uiState.update { current ->
                current.copy(
                    filterMode = if (userChangedFilter) current.filterMode else loaded.defaultScheduleFilter,
                    titleLanguage = loaded.titleLanguage,
                    notificationsEnabled = loaded.episodeNotificationsEnabled,
                )
            }
            rebuildDays()
        }

        viewModelScope.launch {
            authRepository.sessions
                .map(::resolveMode)
                .distinctUntilChanged()
                .collect(::handleModeChange)
        }

        viewModelScope.launch {
            watchlistRepository.observeEntriesByMediaType(MediaTypeKind.ANIME)
                .collect { entries ->
                    localAnimeEntries = entries
                    rebuildDays()
                }
        }

        viewModelScope.launch {
            userPreferencesStore.preferences
                .map { it.episodeNotificationsEnabled }
                .distinctUntilChanged()
                .collect { enabled ->
                    _uiState.update { it.copy(notificationsEnabled = enabled) }
                }
        }

        viewModelScope.launch {
            userPreferencesStore.preferences
                .map { it.titleLanguage }
                .distinctUntilChanged()
                .collect { titleLanguage ->
                    _uiState.update { it.copy(titleLanguage = titleLanguage) }
                    rebuildDays()
                }
        }

        viewModelScope.launch {
            userPreferencesStore.preferences
                .map { it.includeAdultContent }
                .distinctUntilChanged()
                .collect { includeAdult ->
                    val previous = lastObservedIncludeAdult
                    if (previous != null && previous != includeAdult) {
                        lastObservedIncludeAdult = includeAdult
                        airingScheduleRepository.clearCache()
                        loadedForDate = null
                        val mode = _uiState.value.mode
                        if (scheduleActivated && mode != null) {
                            fetchSchedule(mode = mode, forceRefresh = true, userInitiated = false)
                        }
                    }
                }
        }
    }

    fun onScheduleTabActivated() {
        scheduleActivated = true
        val mode = _uiState.value.mode ?: return
        val today = LocalDate.now(clock)
        if (loadedForDate == today && _uiState.value.hasLoadedOnce) {
            return
        }
        fetchSchedule(mode = mode, forceRefresh = false, userInitiated = false)
    }

    fun onSelectDay(index: Int) {
        val maxIndex = (_uiState.value.days.lastIndex).coerceAtLeast(0)
        val clamped = index.coerceIn(0, maxIndex)
        _uiState.update { it.copy(selectedDayIndex = clamped) }
    }

    fun onSelectFilter(filterMode: ScheduleFilterMode) {
        userChangedFilter = true
        _uiState.update { it.copy(filterMode = filterMode) }
    }

    fun onPullToRefresh() {
        val mode = _uiState.value.mode ?: return
        fetchSchedule(mode = mode, forceRefresh = true, userInitiated = true)
    }

    fun onRetry() {
        val mode = _uiState.value.mode ?: return
        fetchSchedule(mode = mode, forceRefresh = true, userInitiated = false)
    }

    fun onSetNotificationsEnabled(enabled: Boolean) {
        viewModelScope.launch {
            onToggleNotifications(enabled)
        }
    }

    private fun handleModeChange(newMode: WatchlistMode?) {
        if (newMode == null) {
            fetchJob?.cancel()
            fetchJob = null
            rawEntries = emptyList()
            localAnimeEntries = emptyList()
            loadedForDate = null
            scheduleActivated = false
            airingScheduleRepository.clearCache()
            _uiState.update { current ->
                ScheduleUiState(
                    days = AiringScheduleGrouper.buildScheduleBuckets(
                        entries = emptyList(),
                        localAnimeEntries = emptyList(),
                        mode = null,
                        today = LocalDate.now(clock),
                        zoneId = clock.zone,
                    ),
                    selectedDayIndex = AiringScheduleGrouper.DEFAULT_TODAY_INDEX,
                    filterMode = current.filterMode,
                    notificationsEnabled = current.notificationsEnabled,
                    titleLanguage = current.titleLanguage,
                )
            }
            return
        }

        _uiState.update { it.copy(mode = newMode) }
        rebuildDays()

        if (scheduleActivated) {
            val today = LocalDate.now(clock)
            if (loadedForDate != today || !_uiState.value.hasLoadedOnce) {
                fetchSchedule(mode = newMode, forceRefresh = false, userInitiated = false)
            }
        }
    }

    private fun fetchSchedule(
        mode: WatchlistMode,
        forceRefresh: Boolean,
        userInitiated: Boolean,
    ) {
        fetchJob?.cancel()
        _uiState.update { current ->
            current.copy(
                isInitialLoading = !current.hasLoadedOnce && !userInitiated,
                isRefreshing = userInitiated,
                error = if (userInitiated) null else current.error,
            )
        }

        fetchJob = viewModelScope.launch {
            val result = airingScheduleRepository.getSevenDaySchedule(forceRefresh = forceRefresh)
            if (_uiState.value.mode != mode) return@launch

            when (result) {
                is AiringScheduleFetchResult.Success -> {
                    rawEntries = result.entries
                    loadedForDate = LocalDate.now(clock)
                    val buckets = AiringScheduleGrouper.buildScheduleBuckets(
                        entries = rawEntries,
                        localAnimeEntries = localAnimeEntries,
                        mode = _uiState.value.mode,
                        today = loadedForDate!!,
                        zoneId = clock.zone,
                        titleLanguage = _uiState.value.titleLanguage,
                    )
                    _uiState.update { current ->
                        current.copy(
                            days = buckets,
                            selectedDayIndex = current.selectedDayIndex.coerceIn(
                                0,
                                buckets.lastIndex.coerceAtLeast(0),
                            ),
                            isInitialLoading = false,
                            isRefreshing = false,
                            error = null,
                            hasLoadedOnce = true,
                        )
                    }
                    runCatching { onScheduleSynced() }
                }

                is AiringScheduleFetchResult.RateLimited -> {
                    _uiState.update { current ->
                        current.copy(
                            isInitialLoading = false,
                            isRefreshing = false,
                            error = ScheduleErrorUi.RateLimited(result.retryAfterSeconds),
                        )
                    }
                }

                is AiringScheduleFetchResult.NetworkError -> {
                    _uiState.update { current ->
                        current.copy(
                            isInitialLoading = false,
                            isRefreshing = false,
                            error = ScheduleErrorUi.Offline,
                        )
                    }
                }
            }
        }
    }

    private fun rebuildDays() {
        val today = LocalDate.now(clock)
        val buckets = AiringScheduleGrouper.buildScheduleBuckets(
            entries = rawEntries,
            localAnimeEntries = localAnimeEntries,
            mode = _uiState.value.mode,
            today = today,
            zoneId = clock.zone,
            titleLanguage = _uiState.value.titleLanguage,
        )
        _uiState.update { current ->
            current.copy(
                days = buckets,
                selectedDayIndex = current.selectedDayIndex.coerceIn(
                    0,
                    buckets.lastIndex.coerceAtLeast(0),
                ),
            )
        }
    }

    private fun resolveMode(sessions: StoredSessions): WatchlistMode? = when {
        sessions.effectiveMergedMode -> WatchlistMode.MERGED
        sessions.resolvedActiveProvider == AuthProvider.MAL -> WatchlistMode.MAL_ONLY
        sessions.resolvedActiveProvider == AuthProvider.ANILIST -> WatchlistMode.ANILIST_ONLY
        else -> null
    }

    companion object {
        fun factory(
            authRepository: AuthRepository,
            watchlistRepository: WatchlistRepository,
            airingScheduleRepository: AiringScheduleRepository,
            notificationPreferencesStore: NotificationPreferencesStore,
            episodeNotificationScheduler: EpisodeNotificationScheduler,
            userPreferencesStore: UserPreferencesStore = InMemoryUserPreferencesStore(),
        ): ViewModelProvider.Factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T {
                return ScheduleViewModel(
                    authRepository = authRepository,
                    watchlistRepository = watchlistRepository,
                    airingScheduleRepository = airingScheduleRepository,
                    notificationPreferencesStore = notificationPreferencesStore,
                    onToggleNotifications = episodeNotificationScheduler::setNotificationsEnabled,
                    onScheduleSynced = episodeNotificationScheduler::rescheduleFromLocalCache,
                    userPreferencesStore = userPreferencesStore,
                    onEnsureNotificationsMigrated = {
                        episodeNotificationScheduler.ensureLegacyToggleMigrated()
                    },
                ) as T
            }
        }
    }
}
