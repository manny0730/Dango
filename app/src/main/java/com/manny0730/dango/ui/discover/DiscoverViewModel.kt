package com.manny0730.dango.ui.discover

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.manny0730.dango.core.database.MediaTypeKind
import com.manny0730.dango.core.database.ProviderAnimeEntryEntity
import com.manny0730.dango.core.database.UnifiedWatchStatus
import com.manny0730.dango.core.preferences.InMemoryUserPreferencesStore
import com.manny0730.dango.core.preferences.UserPreferencesStore
import com.manny0730.dango.core.security.AuthProvider
import com.manny0730.dango.core.security.StoredSessions
import com.manny0730.dango.data.auth.AuthRepository
import com.manny0730.dango.data.catalog.CatalogDtoMapper
import com.manny0730.dango.data.catalog.CatalogMatchLookupResult
import com.manny0730.dango.data.catalog.CatalogMediaItem
import com.manny0730.dango.data.catalog.CatalogSearchRepository
import com.manny0730.dango.data.catalog.CatalogSearchResult
import com.manny0730.dango.data.catalog.DiscoverBrowseResult
import com.manny0730.dango.data.catalog.DiscoverListMatcher
import com.manny0730.dango.data.catalog.MediaDetailResult
import com.manny0730.dango.data.list.MutationDispatchResult
import com.manny0730.dango.data.list.WatchlistMode
import com.manny0730.dango.data.list.WatchlistRepository
import com.manny0730.dango.ui.watchlist.CatalogErrorUi
import com.manny0730.dango.ui.watchlist.LinkCatalogSearchUiState
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

class DiscoverViewModel(
    private val authRepository: AuthRepository,
    private val watchlistRepository: WatchlistRepository,
    private val catalogSearchRepository: CatalogSearchRepository,
    private val userPreferencesStore: UserPreferencesStore = InMemoryUserPreferencesStore(),
    private val searchDebounceMillis: Long = DEFAULT_SEARCH_DEBOUNCE_MILLIS,
) : ViewModel() {

    private val _uiState = MutableStateFlow(DiscoverUiState())
    val uiState: StateFlow<DiscoverUiState> = _uiState.asStateFlow()

    private val _effects = MutableSharedFlow<DiscoverEffect>(extraBufferCapacity = 8)
    val effects: SharedFlow<DiscoverEffect> = _effects.asSharedFlow()

    private val browseJobs = mutableMapOf<MediaTypeKind, Job>()
    private val searchJobs = mutableMapOf<MediaTypeKind, Job>()
    private var autoMatchJob: Job? = null
    private var overrideSearchJob: Job? = null
    private var overridePreviewJob: Job? = null
    private var discoverActivated: Boolean = false
    private var userChangedMediaKind: Boolean = false
    private var lastObservedIncludeAdult: Boolean? = null

    init {
        viewModelScope.launch {
            val loaded = userPreferencesStore.awaitLoaded()
            lastObservedIncludeAdult = loaded.includeAdultContent
            _uiState.update { current ->
                current.copy(
                    selectedMediaKind = if (userChangedMediaKind) {
                        current.selectedMediaKind
                    } else {
                        loaded.defaultDiscoverKind
                    },
                    titleLanguage = loaded.titleLanguage,
                )
            }
        }

        viewModelScope.launch {
            userPreferencesStore.preferences
                .map { it.titleLanguage }
                .distinctUntilChanged()
                .collect { titleLanguage ->
                    _uiState.update { it.copy(titleLanguage = titleLanguage) }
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
                        catalogSearchRepository.clearDiscoverBrowseCache()
                        _uiState.update { current ->
                            current.copy(
                                anime = current.anime.copy(loadedForProvider = null),
                                manga = current.manga.copy(loadedForProvider = null),
                            )
                        }
                        val mode = _uiState.value.mode
                        if (discoverActivated && mode != null) {
                            val activeKind = _uiState.value.selectedMediaKind
                            fetchBrowse(
                                mode = mode,
                                kind = activeKind,
                                forceRefresh = true,
                                userInitiated = false,
                            )
                            val activeQuery = _uiState.value.stateFor(activeKind).searchQuery
                            if (activeQuery.trim().isNotEmpty()) {
                                scheduleSearch(
                                    kind = activeKind,
                                    query = activeQuery,
                                    debounceMillis = 0L,
                                )
                            }
                        }
                    }
                }
        }

        viewModelScope.launch {
            authRepository.sessions
                .map(::resolveMode)
                .distinctUntilChanged()
                .collect(::handleModeChange)
        }

        for (kind in MediaTypeKind.entries) {
            viewModelScope.launch {
                watchlistRepository.observeEntriesByMediaType(kind).collect { entries ->
                    handleLocalEntriesUpdate(kind, entries)
                }
            }
        }
    }

    fun onDiscoverTabActivated() {
        discoverActivated = true
        val state = _uiState.value
        val mode = state.mode ?: return
        ensureBrowseLoaded(mode = mode, kind = state.selectedMediaKind)
    }

    fun onSelectMediaKind(kind: MediaTypeKind) {
        userChangedMediaKind = true
        _uiState.update { it.copy(selectedMediaKind = kind) }
        val mode = _uiState.value.mode ?: return
        if (discoverActivated) {
            ensureBrowseLoaded(mode = mode, kind = kind)
        }
    }

    fun onPullToRefresh(kind: MediaTypeKind) {
        val mode = _uiState.value.mode ?: return
        fetchBrowse(mode = mode, kind = kind, forceRefresh = true, userInitiated = true)
    }

    fun onRetryBrowse(kind: MediaTypeKind) {
        val mode = _uiState.value.mode ?: return
        fetchBrowse(mode = mode, kind = kind, forceRefresh = true, userInitiated = false)
    }

    fun onSearchQueryChange(kind: MediaTypeKind, query: String) {
        searchJobs[kind]?.cancel()
        val trimmed = query.trim()
        if (trimmed.isEmpty()) {
            updateTabState(kind) { current ->
                current.copy(
                    searchQuery = query,
                    isSearching = false,
                    rawSearchResults = emptyList(),
                    searchResults = emptyList(),
                    searchError = null,
                    hasSubmittedSearch = false,
                )
            }
            return
        }

        updateTabState(kind) { current ->
            current.copy(
                searchQuery = query,
                isSearching = true,
                searchError = null,
            )
        }
        scheduleSearch(kind = kind, query = query, debounceMillis = searchDebounceMillis)
    }

    fun onRetrySearch(kind: MediaTypeKind) {
        val query = _uiState.value.stateFor(kind).searchQuery
        if (query.trim().isEmpty()) return
        scheduleSearch(kind = kind, query = query, debounceMillis = 0L)
    }

    fun onOpenAddSheet(item: CatalogMediaItem) {
        val mode = _uiState.value.mode ?: return
        cancelAddSheetJobs()

        val localEntries = _uiState.value.stateFor(item.mediaTypeKind).localEntries
        if (mode != WatchlistMode.MERGED) {
            val annotated = annotateSingleForProvider(item, localEntries)
            _uiState.update {
                it.copy(
                    addSheet = DiscoverAddSheetState.SingleAccount(
                        item = annotated,
                        mode = mode,
                    ),
                )
            }
            return
        }

        val kind = item.mediaTypeKind
        if (item.provider == AuthProvider.ANILIST) {
            val annotatedAl = annotateSingleForProvider(item, localEntries)
            val idMal = item.idMal
            val existingLocalMal = idMal?.let { malId ->
                localEntries.firstOrNull {
                    it.provider == AuthProvider.MAL &&
                        it.mediaTypeKind == kind &&
                        it.providerMediaId == malId
                }
            }

            val initialMalItem = existingLocalMal?.let(CatalogDtoMapper::fromCachedEntry)
            val initialMalState = when {
                initialMalItem != null -> ProviderAutoMatchState.Matched
                idMal != null -> ProviderAutoMatchState.Loading
                else -> ProviderAutoMatchState.NotFound
            }

            _uiState.update {
                it.copy(
                    addSheet = DiscoverAddSheetState.MergedVerify(
                        mediaTypeKind = kind,
                        sourceProvider = AuthProvider.ANILIST,
                        anilistItem = annotatedAl,
                        malItem = initialMalItem,
                        anilistAutoMatchState = ProviderAutoMatchState.Matched,
                        malAutoMatchState = initialMalState,
                        autoLookupMalId = idMal,
                    ),
                )
            }

            if (initialMalItem == null && idMal != null) {
                launchMalAutoMatchLookup(kind = kind, malId = idMal, forceRefresh = false)
            }
        } else {
            val annotatedMal = annotateSingleForProvider(item, localEntries)
            val existingLocalAl = localEntries.firstOrNull {
                it.provider == AuthProvider.ANILIST &&
                    it.mediaTypeKind == kind &&
                    it.idMal == item.providerMediaId
            }
            val initialAlItem = existingLocalAl?.let(CatalogDtoMapper::fromCachedEntry)
            _uiState.update {
                it.copy(
                    addSheet = DiscoverAddSheetState.MergedVerify(
                        mediaTypeKind = kind,
                        sourceProvider = AuthProvider.MAL,
                        anilistItem = initialAlItem,
                        malItem = annotatedMal,
                        anilistAutoMatchState = if (initialAlItem != null) {
                            ProviderAutoMatchState.Matched
                        } else {
                            ProviderAutoMatchState.NotFound
                        },
                        malAutoMatchState = ProviderAutoMatchState.Matched,
                    ),
                )
            }
        }
    }

    fun onDismissAddSheet() {
        cancelAddSheetJobs()
        _uiState.update { it.copy(addSheet = null) }
    }

    fun onSelectAddStatus(status: UnifiedWatchStatus) {
        _uiState.update { current ->
            val updatedSheet = when (val sheet = current.addSheet) {
                is DiscoverAddSheetState.SingleAccount -> sheet.copy(selectedStatus = status)
                is DiscoverAddSheetState.MergedVerify -> sheet.copy(selectedStatus = status)
                null -> null
            }
            current.copy(addSheet = updatedSheet)
        }
    }

    fun onRetryAutoMatch() {
        val sheet = _uiState.value.addSheet as? DiscoverAddSheetState.MergedVerify ?: return
        val malId = sheet.autoLookupMalId ?: return
        _uiState.update { current ->
            val active = current.addSheet as? DiscoverAddSheetState.MergedVerify ?: return@update current
            current.copy(
                addSheet = active.copy(
                    isMalSkipped = false,
                    malAutoMatchState = ProviderAutoMatchState.Loading,
                ),
            )
        }
        launchMalAutoMatchLookup(kind = sheet.mediaTypeKind, malId = malId, forceRefresh = true)
    }

    fun onToggleSkipProvider(provider: AuthProvider, skipped: Boolean) {
        _uiState.update { current ->
            val sheet = current.addSheet as? DiscoverAddSheetState.MergedVerify ?: return@update current
            val updated = when (provider) {
                AuthProvider.ANILIST -> {
                    if (skipped && !sheet.canSkipAnilist) return@update current
                    sheet.copy(isAnilistSkipped = skipped)
                }

                AuthProvider.MAL -> {
                    if (skipped && !sheet.canSkipMal) return@update current
                    sheet.copy(isMalSkipped = skipped)
                }
            }
            current.copy(addSheet = updated)
        }
    }

    fun onStartOverrideSearch(provider: AuthProvider) {
        val sheet = _uiState.value.addSheet as? DiscoverAddSheetState.MergedVerify ?: return
        val lang = _uiState.value.titleLanguage
        val seedTitle = when (provider) {
            AuthProvider.MAL -> sheet.anilistItem?.resolveTitle(lang) ?: sheet.malItem?.resolveTitle(lang).orEmpty()
            AuthProvider.ANILIST -> sheet.malItem?.resolveTitle(lang) ?: sheet.anilistItem?.resolveTitle(lang).orEmpty()
        }
        _uiState.update { current ->
            val active = current.addSheet as? DiscoverAddSheetState.MergedVerify ?: return@update current
            current.copy(
                addSheet = active.copy(
                    activeSearchProvider = provider,
                    previewCandidate = null,
                    catalogSearch = LinkCatalogSearchUiState(
                        provider = provider,
                        query = seedTitle,
                        isLoading = seedTitle.trim().isNotEmpty(),
                    ),
                ),
            )
        }
        scheduleOverrideSearch(
            kind = sheet.mediaTypeKind,
            provider = provider,
            query = seedTitle,
            debounceMillis = 0L,
        )
    }

    fun onOverrideSearchQueryChange(query: String) {
        val sheet = _uiState.value.addSheet as? DiscoverAddSheetState.MergedVerify ?: return
        val provider = sheet.activeSearchProvider ?: return
        scheduleOverrideSearch(
            kind = sheet.mediaTypeKind,
            provider = provider,
            query = query,
            debounceMillis = searchDebounceMillis,
        )
    }

    fun onRetryOverrideSearch() {
        val sheet = _uiState.value.addSheet as? DiscoverAddSheetState.MergedVerify ?: return
        val provider = sheet.activeSearchProvider ?: return
        scheduleOverrideSearch(
            kind = sheet.mediaTypeKind,
            provider = provider,
            query = sheet.catalogSearch.query,
            debounceMillis = 0L,
        )
    }

    fun onCloseOverrideSearch() {
        overrideSearchJob?.cancel()
        overridePreviewJob?.cancel()
        _uiState.update { current ->
            val active = current.addSheet as? DiscoverAddSheetState.MergedVerify ?: return@update current
            current.copy(
                addSheet = active.copy(
                    activeSearchProvider = null,
                    previewCandidate = null,
                    catalogSearch = LinkCatalogSearchUiState(),
                ),
            )
        }
    }

    fun onInspectOverrideCandidate(candidate: CatalogMediaItem) {
        overridePreviewJob?.cancel()
        val sheet = _uiState.value.addSheet as? DiscoverAddSheetState.MergedVerify ?: return
        val needsEnrichment = candidate.synopsis.isNullOrBlank() || candidate.seasonYear == null

        _uiState.update { current ->
            val active = current.addSheet as? DiscoverAddSheetState.MergedVerify ?: return@update current
            current.copy(
                addSheet = active.copy(
                    previewCandidate = candidate,
                    catalogSearch = active.catalogSearch.copy(
                        isPreviewDetailLoading = needsEnrichment,
                        previewDetail = null,
                    ),
                ),
            )
        }

        if (!needsEnrichment) return

        overridePreviewJob = viewModelScope.launch {
            val detailResult = catalogSearchRepository.getMediaDetail(
                provider = candidate.provider,
                mediaTypeKind = sheet.mediaTypeKind,
                providerMediaId = candidate.providerMediaId,
            )
            _uiState.update { current ->
                val active = current.addSheet as? DiscoverAddSheetState.MergedVerify ?: return@update current
                if (active.previewCandidate?.provider != candidate.provider ||
                    active.previewCandidate.providerMediaId != candidate.providerMediaId
                ) {
                    return@update current
                }
                current.copy(
                    addSheet = active.copy(
                        catalogSearch = active.catalogSearch.copy(
                            isPreviewDetailLoading = false,
                            previewDetail = (detailResult as? MediaDetailResult.Success)?.detail,
                        ),
                    ),
                )
            }
        }
    }

    fun onCloseOverridePreview() {
        overridePreviewJob?.cancel()
        _uiState.update { current ->
            val active = current.addSheet as? DiscoverAddSheetState.MergedVerify ?: return@update current
            current.copy(
                addSheet = active.copy(
                    previewCandidate = null,
                    catalogSearch = active.catalogSearch.copy(
                        isPreviewDetailLoading = false,
                        previewDetail = null,
                    ),
                ),
            )
        }
    }

    fun onConfirmOverrideCandidate() {
        overrideSearchJob?.cancel()
        overridePreviewJob?.cancel()
        autoMatchJob?.cancel()

        _uiState.update { current ->
            val sheet = current.addSheet as? DiscoverAddSheetState.MergedVerify ?: return@update current
            val chosen = sheet.previewCandidate ?: return@update current
            val localEntries = current.stateFor(sheet.mediaTypeKind).localEntries
            val annotated = annotateSingleForProvider(chosen, localEntries)

            val updated = when (chosen.provider) {
                AuthProvider.MAL -> sheet.copy(
                    malItem = annotated,
                    isMalSkipped = false,
                    malAutoMatchState = ProviderAutoMatchState.Matched,
                    isManualOverride = true,
                    activeSearchProvider = null,
                    previewCandidate = null,
                    catalogSearch = LinkCatalogSearchUiState(),
                )

                AuthProvider.ANILIST -> sheet.copy(
                    anilistItem = annotated,
                    isAnilistSkipped = false,
                    anilistAutoMatchState = ProviderAutoMatchState.Matched,
                    isManualOverride = true,
                    activeSearchProvider = null,
                    previewCandidate = null,
                    catalogSearch = LinkCatalogSearchUiState(),
                )
            }
            current.copy(addSheet = updated)
        }
    }

    fun onConfirmAdd() {
        val activeSheet = _uiState.value.addSheet ?: return
        if (activeSheet.isSubmitting) return

        when (activeSheet) {
            is DiscoverAddSheetState.SingleAccount -> {
                _uiState.update { current ->
                    val sheet = current.addSheet as? DiscoverAddSheetState.SingleAccount
                        ?: return@update current
                    current.copy(addSheet = sheet.copy(isSubmitting = true))
                }
                viewModelScope.launch {
                    val result = watchlistRepository.addCatalogMedia(
                        mediaTypeKind = activeSheet.mediaTypeKind,
                        malItem = activeSheet.item.takeIf { it.provider == AuthProvider.MAL },
                        aniListItem = activeSheet.item.takeIf { it.provider == AuthProvider.ANILIST },
                        initialStatus = activeSheet.selectedStatus,
                        isManualOverride = false,
                    )
                    _uiState.update { it.copy(addSheet = null) }
                    val providerName = if (activeSheet.item.provider == AuthProvider.MAL) {
                        "MyAnimeList"
                    } else {
                        "AniList"
                    }
                    emitDispatchNotice(base = "Added to $providerName", result = result)
                }
            }

            is DiscoverAddSheetState.MergedVerify -> {
                if (!activeSheet.canSubmit) return
                val malItem = activeSheet.effectiveMalItem
                val alItem = activeSheet.effectiveAnilistItem
                if (malItem == null && alItem == null) return

                _uiState.update { current ->
                    val sheet = current.addSheet as? DiscoverAddSheetState.MergedVerify
                        ?: return@update current
                    current.copy(addSheet = sheet.copy(isSubmitting = true))
                }
                viewModelScope.launch {
                    val result = watchlistRepository.addCatalogMedia(
                        mediaTypeKind = activeSheet.mediaTypeKind,
                        malItem = malItem,
                        aniListItem = alItem,
                        initialStatus = activeSheet.selectedStatus,
                        isManualOverride = activeSheet.isManualOverride,
                    )
                    _uiState.update { it.copy(addSheet = null) }
                    val base = when {
                        malItem != null && alItem != null -> {
                            if (malItem.isInUserList && alItem.isInUserList) {
                                "Linked on MAL × AniList"
                            } else {
                                "Added & linked on MAL × AniList"
                            }
                        }

                        alItem != null -> "Added to AniList"
                        else -> "Added to MyAnimeList"
                    }
                    emitDispatchNotice(base = base, result = result)
                }
            }
        }
    }

    private fun handleModeChange(newMode: WatchlistMode?) {
        val prevMode = _uiState.value.mode
        val prevProvider = prevMode?.let(catalogSearchRepository::discoverProviderForMode)
        val newProvider = newMode?.let(catalogSearchRepository::discoverProviderForMode)

        cancelAddSheetJobs()

        if (newMode == null) {
            browseJobs.values.forEach { it.cancel() }
            browseJobs.clear()
            searchJobs.values.forEach { it.cancel() }
            searchJobs.clear()
            discoverActivated = false
            catalogSearchRepository.clearCache()
            _uiState.value = DiscoverUiState()
            return
        }

        val providerChanged = prevProvider != newProvider
        _uiState.update { current ->
            val updatedAnime = applyModeToTab(
                tab = current.anime,
                newMode = newMode,
                newProvider = newProvider!!,
                providerChanged = providerChanged,
            )
            val updatedManga = applyModeToTab(
                tab = current.manga,
                newMode = newMode,
                newProvider = newProvider,
                providerChanged = providerChanged,
            )
            current.copy(
                mode = newMode,
                anime = updatedAnime,
                manga = updatedManga,
                addSheet = null,
            )
        }

        if (discoverActivated) {
            val activeKind = _uiState.value.selectedMediaKind
            ensureBrowseLoaded(mode = newMode, kind = activeKind)
            if (providerChanged) {
                val activeQuery = _uiState.value.stateFor(activeKind).searchQuery
                if (activeQuery.trim().isNotEmpty()) {
                    scheduleSearch(kind = activeKind, query = activeQuery, debounceMillis = 0L)
                }
            }
        }
    }

    private fun applyModeToTab(
        tab: DiscoverMediaTabState,
        newMode: WatchlistMode,
        newProvider: AuthProvider,
        providerChanged: Boolean,
    ): DiscoverMediaTabState {
        if (!providerChanged) {
            return tab.copy(
                browseShelves = DiscoverListMatcher.annotateShelves(
                    shelves = tab.rawBrowseShelves,
                    localEntries = tab.localEntries,
                    mode = newMode,
                ),
                searchResults = DiscoverListMatcher.annotateItems(
                    items = tab.rawSearchResults,
                    localEntries = tab.localEntries,
                    mode = newMode,
                ),
            )
        }

        val cached = catalogSearchRepository.getCachedDiscoverBrowseFeed(
            mode = newMode,
            mediaTypeKind = tab.mediaTypeKind,
            includeAdultContent = userPreferencesStore.preferences.value.includeAdultContent,
        )
        val rawShelves = cached?.shelves.orEmpty()
        return tab.copy(
            rawBrowseShelves = rawShelves,
            browseShelves = DiscoverListMatcher.annotateShelves(
                shelves = rawShelves,
                localEntries = tab.localEntries,
                mode = newMode,
            ),
            isInitialBrowseLoading = false,
            isRefreshingBrowse = false,
            browseError = null,
            loadedForProvider = if (cached != null) newProvider else null,
            isSearching = false,
            rawSearchResults = emptyList(),
            searchResults = emptyList(),
            searchError = null,
            hasSubmittedSearch = false,
        )
    }

    private fun handleLocalEntriesUpdate(
        kind: MediaTypeKind,
        entries: List<ProviderAnimeEntryEntity>,
    ) {
        _uiState.update { current ->
            val mode = current.mode
            val updatedTab = current.stateFor(kind).let { tab ->
                if (mode == null) {
                    tab.copy(localEntries = entries)
                } else {
                    tab.copy(
                        localEntries = entries,
                        browseShelves = DiscoverListMatcher.annotateShelves(
                            shelves = tab.rawBrowseShelves,
                            localEntries = entries,
                            mode = mode,
                        ),
                        searchResults = DiscoverListMatcher.annotateItems(
                            items = tab.rawSearchResults,
                            localEntries = entries,
                            mode = mode,
                        ),
                    )
                }
            }

            val updatedSheet = when (val sheet = current.addSheet) {
                is DiscoverAddSheetState.SingleAccount -> {
                    if (sheet.mediaTypeKind == kind) {
                        sheet.copy(item = annotateSingleForProvider(sheet.item, entries))
                    } else {
                        sheet
                    }
                }

                is DiscoverAddSheetState.MergedVerify -> {
                    if (sheet.mediaTypeKind == kind) {
                        sheet.copy(
                            anilistItem = sheet.anilistItem?.let { annotateSingleForProvider(it, entries) },
                            malItem = sheet.malItem?.let { annotateSingleForProvider(it, entries) },
                        )
                    } else {
                        sheet
                    }
                }

                null -> null
            }

            when (kind) {
                MediaTypeKind.ANIME -> current.copy(anime = updatedTab, addSheet = updatedSheet)
                MediaTypeKind.MANGA -> current.copy(manga = updatedTab, addSheet = updatedSheet)
            }
        }
    }

    private fun ensureBrowseLoaded(mode: WatchlistMode, kind: MediaTypeKind) {
        val provider = catalogSearchRepository.discoverProviderForMode(mode)
        val tab = _uiState.value.stateFor(kind)
        if (tab.loadedForProvider == provider && tab.rawBrowseShelves.isNotEmpty()) {
            return
        }
        val cached = catalogSearchRepository.getCachedDiscoverBrowseFeed(
            mode = mode,
            mediaTypeKind = kind,
            includeAdultContent = userPreferencesStore.preferences.value.includeAdultContent,
        )
        if (cached != null) {
            updateTabState(kind) { current ->
                current.copy(
                    rawBrowseShelves = cached.shelves,
                    browseShelves = DiscoverListMatcher.annotateShelves(
                        shelves = cached.shelves,
                        localEntries = current.localEntries,
                        mode = mode,
                    ),
                    isInitialBrowseLoading = false,
                    isRefreshingBrowse = false,
                    browseError = null,
                    loadedForProvider = provider,
                )
            }
            return
        }
        fetchBrowse(mode = mode, kind = kind, forceRefresh = false, userInitiated = false)
    }

    private fun fetchBrowse(
        mode: WatchlistMode,
        kind: MediaTypeKind,
        forceRefresh: Boolean,
        userInitiated: Boolean,
    ) {
        browseJobs[kind]?.cancel()
        val expectedProvider = catalogSearchRepository.discoverProviderForMode(mode)
        updateTabState(kind) { current ->
            current.copy(
                isInitialBrowseLoading = current.rawBrowseShelves.isEmpty() && !userInitiated,
                isRefreshingBrowse = userInitiated,
                browseError = if (userInitiated) null else current.browseError,
            )
        }

        browseJobs[kind] = viewModelScope.launch {
            val result = catalogSearchRepository.getDiscoverBrowseFeed(
                mode = mode,
                mediaTypeKind = kind,
                forceRefresh = forceRefresh,
            )
            val latestMode = _uiState.value.mode ?: return@launch
            if (catalogSearchRepository.discoverProviderForMode(latestMode) != expectedProvider) {
                return@launch
            }
            updateTabState(kind) { current ->
                when (result) {
                    is DiscoverBrowseResult.Success -> current.copy(
                        rawBrowseShelves = result.feed.shelves,
                        browseShelves = DiscoverListMatcher.annotateShelves(
                            shelves = result.feed.shelves,
                            localEntries = current.localEntries,
                            mode = latestMode,
                        ),
                        isInitialBrowseLoading = false,
                        isRefreshingBrowse = false,
                        browseError = null,
                        loadedForProvider = result.feed.provider,
                    )

                    is DiscoverBrowseResult.RateLimited -> current.copy(
                        isInitialBrowseLoading = false,
                        isRefreshingBrowse = false,
                        browseError = DiscoverBrowseErrorUi.RateLimited(
                            provider = result.provider,
                            retryAfterSeconds = result.retryAfterSeconds,
                        ),
                    )

                    is DiscoverBrowseResult.AuthExpired -> current.copy(
                        isInitialBrowseLoading = false,
                        isRefreshingBrowse = false,
                        browseError = DiscoverBrowseErrorUi.AuthExpired(result.provider),
                    )

                    is DiscoverBrowseResult.NetworkError -> current.copy(
                        isInitialBrowseLoading = false,
                        isRefreshingBrowse = false,
                        browseError = DiscoverBrowseErrorUi.Offline(result.provider),
                    )
                }
            }
        }
    }

    private fun scheduleSearch(
        kind: MediaTypeKind,
        query: String,
        debounceMillis: Long,
    ) {
        searchJobs[kind]?.cancel()
        val mode = _uiState.value.mode ?: return
        val provider = catalogSearchRepository.discoverProviderForMode(mode)

        searchJobs[kind] = viewModelScope.launch {
            if (debounceMillis > 0L) {
                delay(debounceMillis)
            }
            val result = catalogSearchRepository.searchCatalog(
                provider = provider,
                mediaTypeKind = kind,
                query = query,
            )
            val latestMode = _uiState.value.mode ?: return@launch
            updateTabState(kind) { current ->
                if (current.searchQuery != query) return@updateTabState current
                when (result) {
                    is CatalogSearchResult.Success -> current.copy(
                        isSearching = false,
                        rawSearchResults = result.items,
                        searchResults = DiscoverListMatcher.annotateItems(
                            items = result.items,
                            localEntries = current.localEntries,
                            mode = latestMode,
                        ),
                        searchError = null,
                        hasSubmittedSearch = true,
                    )

                    CatalogSearchResult.QueryTooShort -> current.copy(
                        isSearching = false,
                        rawSearchResults = emptyList(),
                        searchResults = emptyList(),
                        searchError = CatalogErrorUi.QueryTooShort,
                        hasSubmittedSearch = false,
                    )

                    is CatalogSearchResult.RateLimited -> current.copy(
                        isSearching = false,
                        searchError = CatalogErrorUi.RateLimited(result.provider, result.retryAfterSeconds),
                        hasSubmittedSearch = true,
                    )

                    is CatalogSearchResult.AuthExpired -> current.copy(
                        isSearching = false,
                        searchError = CatalogErrorUi.AuthExpired(result.provider),
                        hasSubmittedSearch = true,
                    )

                    is CatalogSearchResult.NetworkError -> current.copy(
                        isSearching = false,
                        searchError = CatalogErrorUi.Network(result.provider),
                        hasSubmittedSearch = true,
                    )
                }
            }
        }
    }

    private fun launchMalAutoMatchLookup(
        kind: MediaTypeKind,
        malId: Long,
        forceRefresh: Boolean,
    ) {
        autoMatchJob?.cancel()
        autoMatchJob = viewModelScope.launch {
            val lookup = catalogSearchRepository.lookupCatalogMatchById(
                provider = AuthProvider.MAL,
                mediaTypeKind = kind,
                providerMediaId = malId,
                forceRefresh = forceRefresh,
            )
            _uiState.update { current ->
                val sheet = current.addSheet as? DiscoverAddSheetState.MergedVerify
                    ?: return@update current
                if (sheet.mediaTypeKind != kind || sheet.autoLookupMalId != malId || sheet.isManualOverride) {
                    return@update current
                }
                val localEntries = current.stateFor(kind).localEntries
                val updated = when (lookup) {
                    is CatalogMatchLookupResult.Found -> sheet.copy(
                        malItem = annotateSingleForProvider(lookup.item, localEntries),
                        malAutoMatchState = ProviderAutoMatchState.Matched,
                    )

                    is CatalogMatchLookupResult.NotFound -> sheet.copy(
                        malItem = null,
                        malAutoMatchState = ProviderAutoMatchState.NotFound,
                    )

                    is CatalogMatchLookupResult.RateLimited -> sheet.copy(
                        malItem = null,
                        malAutoMatchState = ProviderAutoMatchState.Error(
                            CatalogErrorUi.RateLimited(lookup.provider, lookup.retryAfterSeconds),
                        ),
                    )

                    is CatalogMatchLookupResult.AuthExpired -> sheet.copy(
                        malItem = null,
                        malAutoMatchState = ProviderAutoMatchState.Error(
                            CatalogErrorUi.AuthExpired(lookup.provider),
                        ),
                    )

                    is CatalogMatchLookupResult.NetworkError -> sheet.copy(
                        malItem = null,
                        malAutoMatchState = ProviderAutoMatchState.Error(
                            CatalogErrorUi.Network(lookup.provider),
                        ),
                    )
                }
                current.copy(addSheet = updated)
            }
        }
    }

    private fun scheduleOverrideSearch(
        kind: MediaTypeKind,
        provider: AuthProvider,
        query: String,
        debounceMillis: Long,
    ) {
        overrideSearchJob?.cancel()
        overridePreviewJob?.cancel()

        val trimmed = query.trim()
        if (trimmed.isEmpty()) {
            _uiState.update { current ->
                val sheet = current.addSheet as? DiscoverAddSheetState.MergedVerify
                    ?: return@update current
                current.copy(
                    addSheet = sheet.copy(
                        catalogSearch = LinkCatalogSearchUiState(
                            provider = provider,
                            query = query,
                            isLoading = false,
                        ),
                    ),
                )
            }
            return
        }

        _uiState.update { current ->
            val sheet = current.addSheet as? DiscoverAddSheetState.MergedVerify
                ?: return@update current
            current.copy(
                addSheet = sheet.copy(
                    catalogSearch = sheet.catalogSearch.copy(
                        provider = provider,
                        query = query,
                        isLoading = true,
                        error = null,
                        isPreviewDetailLoading = false,
                        previewDetail = null,
                    ),
                ),
            )
        }

        overrideSearchJob = viewModelScope.launch {
            if (debounceMillis > 0L) {
                delay(debounceMillis)
            }
            val result = catalogSearchRepository.searchCatalog(
                provider = provider,
                mediaTypeKind = kind,
                query = query,
            )
            _uiState.update { current ->
                val sheet = current.addSheet as? DiscoverAddSheetState.MergedVerify
                    ?: return@update current
                val activeSearch = sheet.catalogSearch
                if (sheet.activeSearchProvider != provider || activeSearch.query != query) {
                    return@update current
                }
                val updatedSearch = when (result) {
                    is CatalogSearchResult.Success -> activeSearch.copy(
                        isLoading = false,
                        remoteResults = result.items,
                        error = null,
                    )

                    CatalogSearchResult.QueryTooShort -> activeSearch.copy(
                        isLoading = false,
                        remoteResults = emptyList(),
                        error = CatalogErrorUi.QueryTooShort,
                    )

                    is CatalogSearchResult.RateLimited -> activeSearch.copy(
                        isLoading = false,
                        error = CatalogErrorUi.RateLimited(result.provider, result.retryAfterSeconds),
                    )

                    is CatalogSearchResult.AuthExpired -> activeSearch.copy(
                        isLoading = false,
                        error = CatalogErrorUi.AuthExpired(result.provider),
                    )

                    is CatalogSearchResult.NetworkError -> activeSearch.copy(
                        isLoading = false,
                        error = CatalogErrorUi.Network(result.provider),
                    )
                }
                current.copy(addSheet = sheet.copy(catalogSearch = updatedSearch))
            }
        }
    }

    private fun annotateSingleForProvider(
        item: CatalogMediaItem,
        localEntries: List<ProviderAnimeEntryEntity>,
    ): CatalogMediaItem {
        val local = localEntries.firstOrNull {
            it.provider == item.provider &&
                it.mediaTypeKind == item.mediaTypeKind &&
                it.providerMediaId == item.providerMediaId
        }
        return if (local != null) {
            item.copy(
                isInUserList = true,
                userListStatus = local.userStatus,
                userProgress = local.progress,
            )
        } else {
            item.copy(
                isInUserList = false,
                userListStatus = null,
                userProgress = null,
            )
        }
    }

    private fun cancelAddSheetJobs() {
        autoMatchJob?.cancel()
        autoMatchJob = null
        overrideSearchJob?.cancel()
        overrideSearchJob = null
        overridePreviewJob?.cancel()
        overridePreviewJob = null
    }

    private fun emitDispatchNotice(base: String, result: MutationDispatchResult) {
        val message = when (result) {
            MutationDispatchResult.Synced -> base
            is MutationDispatchResult.PartiallyQueued -> {
                val queuedNames = result.queuedProviders.joinToString("/") { shortProviderLabel(it) }
                if (result.retryAfterSeconds != null) {
                    "$base · $queuedNames queued (${result.retryAfterSeconds}s)"
                } else {
                    "$base · $queuedNames queued"
                }
            }

            is MutationDispatchResult.QueuedOffline -> {
                if (result.retryAfterSeconds != null) {
                    "$base · queued (${result.retryAfterSeconds}s)"
                } else {
                    "$base · saved offline"
                }
            }
        }
        _effects.tryEmit(
            DiscoverEffect.StatusNotice(
                message = message,
                isError = result !is MutationDispatchResult.Synced,
            ),
        )
    }

    private fun shortProviderLabel(provider: AuthProvider): String = when (provider) {
        AuthProvider.MAL -> "MAL"
        AuthProvider.ANILIST -> "AL"
    }

    private inline fun updateTabState(
        kind: MediaTypeKind,
        transform: (DiscoverMediaTabState) -> DiscoverMediaTabState,
    ) {
        _uiState.update { current ->
            when (kind) {
                MediaTypeKind.ANIME -> current.copy(anime = transform(current.anime))
                MediaTypeKind.MANGA -> current.copy(manga = transform(current.manga))
            }
        }
    }

    private fun resolveMode(sessions: StoredSessions): WatchlistMode? = when {
        sessions.effectiveMergedMode -> WatchlistMode.MERGED
        sessions.resolvedActiveProvider == AuthProvider.MAL -> WatchlistMode.MAL_ONLY
        sessions.resolvedActiveProvider == AuthProvider.ANILIST -> WatchlistMode.ANILIST_ONLY
        else -> null
    }

    companion object {
        internal const val DEFAULT_SEARCH_DEBOUNCE_MILLIS = 350L

        fun factory(
            authRepository: AuthRepository,
            watchlistRepository: WatchlistRepository,
            catalogSearchRepository: CatalogSearchRepository,
            userPreferencesStore: UserPreferencesStore = InMemoryUserPreferencesStore(),
        ): ViewModelProvider.Factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T {
                return DiscoverViewModel(
                    authRepository = authRepository,
                    watchlistRepository = watchlistRepository,
                    catalogSearchRepository = catalogSearchRepository,
                    userPreferencesStore = userPreferencesStore,
                ) as T
            }
        }
    }
}
