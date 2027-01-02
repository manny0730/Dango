package com.manny0730.dango.ui.profile

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import coil3.SingletonImageLoader
import com.manny0730.dango.core.database.MediaTypeKind
import com.manny0730.dango.core.database.ProviderAnimeEntryEntity
import com.manny0730.dango.core.database.WatchlistDao
import com.manny0730.dango.core.notifications.EpisodeNotificationScheduler
import com.manny0730.dango.core.preferences.AnimeCategoryPreference
import com.manny0730.dango.core.preferences.AnimeSortPreference
import com.manny0730.dango.core.preferences.ColorPalettePreference
import com.manny0730.dango.core.preferences.MangaCategoryPreference
import com.manny0730.dango.core.preferences.MangaSortPreference
import com.manny0730.dango.core.preferences.NotificationScope
import com.manny0730.dango.core.preferences.StartTabPreference
import com.manny0730.dango.core.preferences.ThemeModePreference
import com.manny0730.dango.core.preferences.TitleLanguagePreference
import com.manny0730.dango.core.preferences.UserPreferencesStore
import com.manny0730.dango.core.security.AuthProvider
import com.manny0730.dango.core.security.StoredSessions
import com.manny0730.dango.data.auth.AuthRepository
import com.manny0730.dango.data.catalog.CatalogSearchRepository
import com.manny0730.dango.data.list.ReconciledWatchlistItem
import com.manny0730.dango.data.list.SyncOutcome
import com.manny0730.dango.data.list.WatchlistMode
import com.manny0730.dango.data.list.WatchlistRepository
import com.manny0730.dango.data.profile.ProfileFetchResult
import com.manny0730.dango.data.profile.ProfileLens
import com.manny0730.dango.data.profile.ProfileRepository
import com.manny0730.dango.data.profile.ProfileStatsAggregator
import com.manny0730.dango.data.profile.ProviderProfileSnapshot
import com.manny0730.dango.data.schedule.AiringScheduleRepository
import com.manny0730.dango.data.schedule.ScheduleFilterMode
import com.manny0730.dango.ui.shell.ShellTab
import java.time.Clock
import java.time.LocalDate
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class ProfileSettingsViewModel(
    private val appContext: Context,
    private val authRepository: AuthRepository,
    private val userPreferencesStore: UserPreferencesStore,
    private val profileRepository: ProfileRepository,
    private val watchlistRepository: WatchlistRepository,
    private val watchlistDao: WatchlistDao,
    private val catalogSearchRepository: CatalogSearchRepository,
    private val airingScheduleRepository: AiringScheduleRepository,
    private val episodeNotificationScheduler: EpisodeNotificationScheduler,
    private val clock: Clock = Clock.systemDefaultZone(),
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) : ViewModel() {

    private val _uiState = MutableStateFlow(
        ProfileSettingsUiState(
            preferences = userPreferencesStore.preferences.value,
        ),
    )
    val uiState: StateFlow<ProfileSettingsUiState> = _uiState.asStateFlow()

    private val _effects = MutableSharedFlow<ProfileSettingsEffect>(extraBufferCapacity = 8)
    val effects: SharedFlow<ProfileSettingsEffect> = _effects.asSharedFlow()

    private var latestSessions: StoredSessions = StoredSessions()
    private var latestAllEntries: List<ProviderAnimeEntryEntity> = emptyList()
    private var latestMergedAnime: List<ReconciledWatchlistItem> = emptyList()
    private var latestMergedManga: List<ReconciledWatchlistItem> = emptyList()
    private var latestPendingCount: Int = 0
    private var userManuallyPickedLens: Boolean = false
    private var profileFetchJob: Job? = null
    private var fullSyncJob: Job? = null
    private var cacheClearJob: Job? = null

    init {
        viewModelScope.launch {
            episodeNotificationScheduler.ensureLegacyToggleMigrated()
        }

        viewModelScope.launch {
            userPreferencesStore.preferences.collect { prefs ->
                _uiState.update { it.copy(preferences = prefs) }
            }
        }

        viewModelScope.launch {
            authRepository.sessions.collect { sessions ->
                val prevMalId = latestSessions.malSession?.profile?.id
                val prevAlId = latestSessions.anilistSession?.profile?.id
                val nextMalId = sessions.malSession?.profile?.id
                val nextAlId = sessions.anilistSession?.profile?.id
                val accountsChanged = prevMalId != nextMalId || prevAlId != nextAlId
                val modeChanged = latestSessions.effectiveMergedMode != sessions.effectiveMergedMode ||
                    latestSessions.resolvedActiveProvider != sessions.resolvedActiveProvider

                latestSessions = sessions

                if (accountsChanged || modeChanged) {
                    userManuallyPickedLens = false
                }

                val defaultLens = defaultLensFor(sessions)
                val resolvedLens = resolveLens(
                    requested = if (userManuallyPickedLens) _uiState.value.activeLens else defaultLens,
                    sessions = sessions,
                )

                _uiState.update { current ->
                    current.copy(
                        activeLens = resolvedLens,
                        canSwitchLens = sessions.hasBothSessions,
                        malRemoteProfile = if (sessions.malSession != null) {
                            current.malRemoteProfile ?: profileRepository.getCachedProfile(AuthProvider.MAL)
                        } else {
                            null
                        },
                        anilistRemoteProfile = if (sessions.anilistSession != null) {
                            current.anilistRemoteProfile ?: profileRepository.getCachedProfile(AuthProvider.ANILIST)
                        } else {
                            null
                        },
                        profileError = if (!sessions.hasAnySession) null else current.profileError,
                    )
                }
                recomputeAggregatedStats()
            }
        }

        viewModelScope.launch {
            combine(
                watchlistDao.observeAllEntries(),
                watchlistRepository.observeWatchlist(WatchlistMode.MERGED, MediaTypeKind.ANIME),
                watchlistRepository.observeWatchlist(WatchlistMode.MERGED, MediaTypeKind.MANGA),
                watchlistDao.observePendingMutations(),
            ) { allEntries, mergedAnime, mergedManga, pending ->
                LocalRoomSnapshot(
                    allEntries = allEntries,
                    mergedAnime = mergedAnime,
                    mergedManga = mergedManga,
                    pendingCount = pending.size,
                )
            }.collect { snap ->
                latestAllEntries = snap.allEntries
                latestMergedAnime = snap.mergedAnime
                latestMergedManga = snap.mergedManga
                latestPendingCount = snap.pendingCount
                recomputeAggregatedStats()
            }
        }
    }

    fun onScreenOpened() {
        refreshCoilCacheSize()
        fetchConnectedProfiles(forceRefresh = false, userInitiated = false)
    }

    fun onPullToRefresh() {
        refreshCoilCacheSize()
        fetchConnectedProfiles(forceRefresh = true, userInitiated = true)
    }

    fun onRetryProfile() {
        fetchConnectedProfiles(forceRefresh = true, userInitiated = false)
    }

    fun onSelectLens(lens: ProfileLens) {
        val resolved = resolveLens(lens, latestSessions)
        userManuallyPickedLens = true
        _uiState.update { it.copy(activeLens = resolved) }
    }

    fun onRecordLastVisitedTab(tab: ShellTab) {
        viewModelScope.launch {
            userPreferencesStore.setLastVisitedTab(tab)
        }
    }

    fun onSetStartTab(tab: StartTabPreference) {
        viewModelScope.launch { userPreferencesStore.setStartTab(tab) }
    }

    fun onSetDefaultAnimeCategory(category: AnimeCategoryPreference) {
        viewModelScope.launch { userPreferencesStore.setDefaultAnimeCategory(category) }
    }

    fun onSetDefaultAnimeSort(sort: AnimeSortPreference) {
        viewModelScope.launch { userPreferencesStore.setDefaultAnimeSort(sort) }
    }

    fun onSetDefaultMangaCategory(category: MangaCategoryPreference) {
        viewModelScope.launch { userPreferencesStore.setDefaultMangaCategory(category) }
    }

    fun onSetDefaultMangaSort(sort: MangaSortPreference) {
        viewModelScope.launch { userPreferencesStore.setDefaultMangaSort(sort) }
    }

    fun onSetDefaultScheduleFilter(filter: ScheduleFilterMode) {
        viewModelScope.launch { userPreferencesStore.setDefaultScheduleFilter(filter) }
    }

    fun onSetDefaultDiscoverKind(kind: MediaTypeKind) {
        viewModelScope.launch { userPreferencesStore.setDefaultDiscoverKind(kind) }
    }

    fun onSetTitleLanguage(language: TitleLanguagePreference) {
        viewModelScope.launch { userPreferencesStore.setTitleLanguage(language) }
    }

    fun onSetIncludeAdultContent(include: Boolean) {
        viewModelScope.launch {
            userPreferencesStore.setIncludeAdultContent(include)
            catalogSearchRepository.clearDiscoverBrowseCache()
            airingScheduleRepository.clearCache()
        }
    }

    fun onSetAutoCompleteOnMax(enabled: Boolean) {
        viewModelScope.launch { userPreferencesStore.setAutoCompleteOnMax(enabled) }
    }

    fun onSetAutoStampDates(enabled: Boolean) {
        viewModelScope.launch { userPreferencesStore.setAutoStampDates(enabled) }
    }

    fun onSetHapticsEnabled(enabled: Boolean) {
        viewModelScope.launch { userPreferencesStore.setHapticsEnabled(enabled) }
    }

    fun onSetNotificationsEnabled(enabled: Boolean) {
        viewModelScope.launch {
            episodeNotificationScheduler.setNotificationsEnabled(enabled)
        }
    }

    fun onSetNotificationScope(scope: NotificationScope) {
        viewModelScope.launch {
            episodeNotificationScheduler.setNotificationScope(scope)
        }
    }

    fun onSetNotificationDelayMinutes(minutes: Int) {
        viewModelScope.launch {
            episodeNotificationScheduler.setNotificationDelayMinutes(minutes)
        }
    }

    fun onSetThemeMode(mode: ThemeModePreference) {
        viewModelScope.launch { userPreferencesStore.setThemeMode(mode) }
    }

    fun onSetColorPalette(palette: ColorPalettePreference) {
        viewModelScope.launch { userPreferencesStore.setColorPalette(palette) }
    }

    fun onForceFullSync(successMessage: String, partialMessage: String) {
        if (fullSyncJob?.isActive == true) return
        val mode = resolveWatchlistMode(latestSessions) ?: return

        fullSyncJob = viewModelScope.launch {
            _uiState.update { it.copy(isForcingSync = true) }
            val animeOutcome = watchlistRepository.sync(mode = mode, mediaTypeKind = MediaTypeKind.ANIME)
            val mangaOutcome = watchlistRepository.sync(mode = mode, mediaTypeKind = MediaTypeKind.MANGA)
            fetchConnectedProfilesSuspend(forceRefresh = true)
            _uiState.update { it.copy(isForcingSync = false) }

            val allOk = animeOutcome is SyncOutcome.Success && mangaOutcome is SyncOutcome.Success
            _effects.emit(
                ProfileSettingsEffect.StatusNotice(
                    message = if (allOk) successMessage else partialMessage,
                    isError = !allOk,
                ),
            )
        }
    }

    fun onClearImageAndBrowseCache(clearedMessage: String) {
        if (cacheClearJob?.isActive == true) return
        cacheClearJob = viewModelScope.launch {
            _uiState.update { it.copy(isClearingCache = true) }
            val updatedSizeBytes = withContext(ioDispatcher) {
                runCatching {
                    val loader = SingletonImageLoader.get(appContext)
                    loader.memoryCache?.clear()
                    loader.diskCache?.clear()
                }
                catalogSearchRepository.clearCache()
                airingScheduleRepository.clearCache()
                readCoilDiskCacheSizeBytes()
            }
            _uiState.update {
                it.copy(
                    isClearingCache = false,
                    coilDiskCacheBytes = updatedSizeBytes,
                    isCacheSizeLoaded = true,
                )
            }
            _effects.emit(ProfileSettingsEffect.StatusNotice(message = clearedMessage))
        }
    }

    private fun refreshCoilCacheSize() {
        viewModelScope.launch {
            val sizeBytes = withContext(ioDispatcher) {
                readCoilDiskCacheSizeBytes()
            }
            _uiState.update {
                it.copy(
                    coilDiskCacheBytes = sizeBytes,
                    isCacheSizeLoaded = true,
                )
            }
        }
    }

    private fun readCoilDiskCacheSizeBytes(): Long = runCatching {
        SingletonImageLoader.get(appContext).diskCache?.size ?: 0L
    }.getOrDefault(0L)

    private fun fetchConnectedProfiles(
        forceRefresh: Boolean,
        userInitiated: Boolean,
    ) {
        val sessions = latestSessions
        if (!sessions.hasAnySession) return

        profileFetchJob?.cancel()
        profileFetchJob = viewModelScope.launch {
            _uiState.update { current ->
                current.copy(
                    isLoadingProfile = !userInitiated &&
                        current.malRemoteProfile == null &&
                        current.anilistRemoteProfile == null,
                    isRefreshing = userInitiated,
                    profileError = if (userInitiated) null else current.profileError,
                )
            }
            fetchConnectedProfilesSuspend(forceRefresh = forceRefresh)
        }
    }

    private suspend fun fetchConnectedProfilesSuspend(forceRefresh: Boolean) {
        val sessions = latestSessions
        val hasMal = sessions.malSession != null
        val hasAl = sessions.anilistSession != null

        var malResult: ProfileFetchResult? = null
        var alResult: ProfileFetchResult? = null

        coroutineScope {
            val malDeferred = if (hasMal) {
                async { profileRepository.getProfile(AuthProvider.MAL, forceRefresh = forceRefresh) }
            } else {
                null
            }
            val alDeferred = if (hasAl) {
                async { profileRepository.getProfile(AuthProvider.ANILIST, forceRefresh = forceRefresh) }
            } else {
                null
            }
            malResult = malDeferred?.await()
            alResult = alDeferred?.await()
        }

        var nextMal: ProviderProfileSnapshot? = _uiState.value.malRemoteProfile
        var nextAl: ProviderProfileSnapshot? = _uiState.value.anilistRemoteProfile
        var errorUi: ProfileErrorUi? = null

        when (val res = malResult) {
            is ProfileFetchResult.Success -> nextMal = res.profile
            is ProfileFetchResult.RateLimited -> errorUi = ProfileErrorUi.RateLimited(res.provider, res.retryAfterSeconds)
            is ProfileFetchResult.AuthExpired -> errorUi = ProfileErrorUi.AuthExpired(res.provider)
            is ProfileFetchResult.NetworkError -> errorUi = ProfileErrorUi.Generic
            null -> if (!hasMal) nextMal = null
        }

        when (val res = alResult) {
            is ProfileFetchResult.Success -> nextAl = res.profile
            is ProfileFetchResult.RateLimited -> {
                if (errorUi == null) errorUi = ProfileErrorUi.RateLimited(res.provider, res.retryAfterSeconds)
            }

            is ProfileFetchResult.AuthExpired -> {
                if (errorUi == null) errorUi = ProfileErrorUi.AuthExpired(res.provider)
            }

            is ProfileFetchResult.NetworkError -> {
                if (errorUi == null) errorUi = ProfileErrorUi.Generic
            }

            null -> if (!hasAl) nextAl = null
        }

        _uiState.update { current ->
            current.copy(
                isLoadingProfile = false,
                isRefreshing = false,
                malRemoteProfile = nextMal,
                anilistRemoteProfile = nextAl,
                profileError = errorUi,
            )
        }
        recomputeAggregatedStats()
    }

    private fun recomputeAggregatedStats() {
        val currentYear = LocalDate.now(clock).year
        val state = _uiState.value

        val malLocalAnime = ProfileStatsAggregator.computeLocalMediaStats(
            entries = latestAllEntries,
            provider = AuthProvider.MAL,
            mediaTypeKind = MediaTypeKind.ANIME,
        )
        val malLocalManga = ProfileStatsAggregator.computeLocalMediaStats(
            entries = latestAllEntries,
            provider = AuthProvider.MAL,
            mediaTypeKind = MediaTypeKind.MANGA,
        )
        val alLocalAnime = ProfileStatsAggregator.computeLocalMediaStats(
            entries = latestAllEntries,
            provider = AuthProvider.ANILIST,
            mediaTypeKind = MediaTypeKind.ANIME,
        )
        val alLocalManga = ProfileStatsAggregator.computeLocalMediaStats(
            entries = latestAllEntries,
            provider = AuthProvider.ANILIST,
            mediaTypeKind = MediaTypeKind.MANGA,
        )

        val mergedStats = ProfileStatsAggregator.aggregateMergedProfileStats(
            mergedAnime = latestMergedAnime,
            mergedManga = latestMergedManga,
            malRemote = state.malRemoteProfile,
            anilistRemote = state.anilistRemoteProfile,
        )
        val syncHealth = ProfileStatsAggregator.computeSyncHealth(
            mergedAnime = latestMergedAnime,
            mergedManga = latestMergedManga,
            pendingMutationCount = latestPendingCount,
        )
        val mergedYtd = ProfileStatsAggregator.computeYearToDate(
            animeItems = latestMergedAnime,
            mangaItems = latestMergedManga,
            year = currentYear,
        )
        val malYtd = ProfileStatsAggregator.computeYearToDateFromEntities(
            entries = latestAllEntries,
            provider = AuthProvider.MAL,
            year = currentYear,
        )
        val alYtd = ProfileStatsAggregator.computeYearToDateFromEntities(
            entries = latestAllEntries,
            provider = AuthProvider.ANILIST,
            year = currentYear,
        )

        _uiState.update { current ->
            current.copy(
                mergedStats = mergedStats,
                malLocalAnimeStats = malLocalAnime,
                malLocalMangaStats = malLocalManga,
                anilistLocalAnimeStats = alLocalAnime,
                anilistLocalMangaStats = alLocalManga,
                syncHealth = syncHealth,
                mergedYearToDate = mergedYtd,
                malYearToDate = malYtd,
                anilistYearToDate = alYtd,
            )
        }
    }

    private fun defaultLensFor(sessions: StoredSessions): ProfileLens = when {
        sessions.effectiveMergedMode -> ProfileLens.MERGED
        sessions.resolvedActiveProvider == AuthProvider.MAL -> ProfileLens.MAL
        sessions.resolvedActiveProvider == AuthProvider.ANILIST -> ProfileLens.ANILIST
        else -> ProfileLens.MERGED
    }

    private fun resolveLens(
        requested: ProfileLens,
        sessions: StoredSessions,
    ): ProfileLens = when {
        sessions.hasBothSessions -> requested
        sessions.malSession != null -> ProfileLens.MAL
        sessions.anilistSession != null -> ProfileLens.ANILIST
        else -> ProfileLens.MERGED
    }

    private fun resolveWatchlistMode(sessions: StoredSessions): WatchlistMode? = when {
        sessions.effectiveMergedMode -> WatchlistMode.MERGED
        sessions.resolvedActiveProvider == AuthProvider.MAL -> WatchlistMode.MAL_ONLY
        sessions.resolvedActiveProvider == AuthProvider.ANILIST -> WatchlistMode.ANILIST_ONLY
        else -> null
    }

    private data class LocalRoomSnapshot(
        val allEntries: List<ProviderAnimeEntryEntity>,
        val mergedAnime: List<ReconciledWatchlistItem>,
        val mergedManga: List<ReconciledWatchlistItem>,
        val pendingCount: Int,
    )

    companion object {
        fun factory(
            appContext: Context,
            authRepository: AuthRepository,
            userPreferencesStore: UserPreferencesStore,
            profileRepository: ProfileRepository,
            watchlistRepository: WatchlistRepository,
            watchlistDao: WatchlistDao,
            catalogSearchRepository: CatalogSearchRepository,
            airingScheduleRepository: AiringScheduleRepository,
            episodeNotificationScheduler: EpisodeNotificationScheduler,
        ): ViewModelProvider.Factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T {
                return ProfileSettingsViewModel(
                    appContext = appContext.applicationContext,
                    authRepository = authRepository,
                    userPreferencesStore = userPreferencesStore,
                    profileRepository = profileRepository,
                    watchlistRepository = watchlistRepository,
                    watchlistDao = watchlistDao,
                    catalogSearchRepository = catalogSearchRepository,
                    airingScheduleRepository = airingScheduleRepository,
                    episodeNotificationScheduler = episodeNotificationScheduler,
                ) as T
            }
        }
    }
}
