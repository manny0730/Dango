package com.manny0730.dango.ui.watchlist

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.manny0730.dango.core.database.MediaTypeKind
import com.manny0730.dango.core.database.UnifiedWatchStatus
import com.manny0730.dango.core.preferences.InMemoryUserPreferencesStore
import com.manny0730.dango.core.preferences.SavedWatchlistCategory
import com.manny0730.dango.core.preferences.UserPreferencesStore
import com.manny0730.dango.core.security.AuthProvider
import com.manny0730.dango.core.security.StoredSessions
import com.manny0730.dango.data.auth.AuthRepository
import com.manny0730.dango.data.catalog.CatalogDtoMapper
import com.manny0730.dango.data.catalog.CatalogMediaItem
import com.manny0730.dango.data.catalog.CatalogSearchRepository
import com.manny0730.dango.data.catalog.CatalogSearchResult
import com.manny0730.dango.data.catalog.MediaDetailResult
import com.manny0730.dango.data.list.AniListScoreFormat
import com.manny0730.dango.data.list.DateOverride
import com.manny0730.dango.data.list.MutationDispatchResult
import com.manny0730.dango.data.list.MutationUndoSnapshot
import com.manny0730.dango.data.list.ReconciledWatchlistItem
import com.manny0730.dango.data.list.SyncOutcome
import com.manny0730.dango.data.list.WatchDateRules
import com.manny0730.dango.data.list.WatchlistDisplayHelpers
import com.manny0730.dango.data.list.WatchlistMode
import com.manny0730.dango.data.list.WatchlistRepository
import com.manny0730.dango.data.list.WatchlistSortOption
import java.time.Clock
import java.time.LocalDate
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

@OptIn(ExperimentalCoroutinesApi::class)
class WatchlistViewModel(
    private val authRepository: AuthRepository,
    private val watchlistRepository: WatchlistRepository,
    private val catalogSearchRepository: CatalogSearchRepository,
    private val userPreferencesStore: UserPreferencesStore = InMemoryUserPreferencesStore(),
    private val clock: Clock = Clock.systemDefaultZone(),
    private val inlineUndoTimeoutMillis: Long = INLINE_UNDO_TIMEOUT_MILLIS,
    private val tombstoneTimeoutMillis: Long = TOMBSTONE_TIMEOUT_MILLIS,
    private val statusNoticeTimeoutMillis: Long = STATUS_NOTICE_TIMEOUT_MILLIS,
) : ViewModel() {

    private val _uiState = MutableStateFlow(WatchlistUiState())
    val uiState: StateFlow<WatchlistUiState> = _uiState.asStateFlow()

    private val syncJobs = mutableMapOf<MediaTypeKind, Job>()
    private val syncedSignatures = mutableMapOf<MediaTypeKind, SessionSyncSignature>()
    private val linkSearchJobs = mutableMapOf<MediaTypeKind, Job>()
    private val linkPreviewDetailJobs = mutableMapOf<MediaTypeKind, Job>()
    private val inlineUndoJobs = mutableMapOf<Pair<MediaTypeKind, String>, Job>()
    private val tombstoneJobs = mutableMapOf<Pair<MediaTypeKind, String>, Job>()
    private val itemMutationQueues = mutableMapOf<Pair<MediaTypeKind, String>, ItemMutationQueue>()
    private val userModifiedCategory = mutableSetOf<MediaTypeKind>()
    private val userModifiedSort = mutableSetOf<MediaTypeKind>()
    private var statusNoticeJob: Job? = null
    private var overviewDetailJob: Job? = null
    private var currentSignature: SessionSyncSignature? = null
    private var uiEventSequence: Long = 0L

    init {
        viewModelScope.launch {
            val startupPrefs = userPreferencesStore.awaitLoaded()
            applyStartupDefaults(startupPrefs)
        }

        viewModelScope.launch {
            userPreferencesStore.preferences
                .map { it.titleLanguage to it.autoStampDates }
                .distinctUntilChanged()
                .collect { (titleLanguage, autoStampDates) ->
                    _uiState.update { current ->
                        current.copy(
                            titleLanguage = titleLanguage,
                            autoStampDates = autoStampDates,
                        )
                    }
                }
        }

        viewModelScope.launch {
            authRepository.sessions
                .map { sessions ->
                    SessionSyncSignature(
                        mode = resolveMode(sessions),
                        malUserId = sessions.malSession?.profile?.id,
                        aniListUserId = sessions.anilistSession?.profile?.id,
                        aniListScoreFormat = AniListScoreFormat.fromRaw(
                            sessions.anilistSession?.profile?.scoreFormat,
                        ),
                    )
                }
                .distinctUntilChanged()
                .collect { sig ->
                    val modeChanged = currentSignature?.mode != sig.mode
                    currentSignature = sig
                    if (modeChanged) {
                        clearAllTransientListOverlays()
                    }
                    _uiState.update { current ->
                        current.copy(
                            anime = applySessionSignature(current.anime, sig, modeChanged),
                            manga = applySessionSignature(current.manga, sig, modeChanged),
                            statusNotice = if (sig.mode == null) null else current.statusNotice,
                        )
                    }
                    if (sig.mode == null) {
                        syncedSignatures.clear()
                        syncJobs.values.forEach { it.cancel() }
                        syncJobs.clear()
                        linkSearchJobs.values.forEach { it.cancel() }
                        linkSearchJobs.clear()
                        linkPreviewDetailJobs.values.forEach { it.cancel() }
                        linkPreviewDetailJobs.clear()
                        statusNoticeJob?.cancel()
                        statusNoticeJob = null
                        overviewDetailJob?.cancel()
                        overviewDetailJob = null
                        catalogSearchRepository.clearCache()
                    } else {
                        val activeKind = _uiState.value.activeMediaKind
                        if (syncedSignatures[activeKind] != sig) {
                            syncedSignatures[activeKind] = sig
                            triggerSync(
                                mode = sig.mode,
                                mediaTypeKind = activeKind,
                                userInitiated = false,
                            )
                        }
                    }
                }
        }

        for (kind in MediaTypeKind.entries) {
            observeMediaKind(kind)
        }
    }

    private fun observeMediaKind(kind: MediaTypeKind) {
        viewModelScope.launch {
            authRepository.sessions
                .map(::resolveMode)
                .distinctUntilChanged()
                .flatMapLatest { mode ->
                    if (mode == null) emptyFlow() else watchlistRepository.observeWatchlist(mode, kind)
                }
                .collect { items ->
                    updateMediaState(kind) { current ->
                        current.copy(
                            allItems = items,
                            isInitialLoading = if (items.isNotEmpty()) false else current.isInitialLoading,
                        )
                    }
                }
        }

        viewModelScope.launch {
            watchlistRepository.observePendingMutations(kind).collect { pending ->
                updateMediaState(kind) { it.copy(pendingMutationCount = pending.size) }
            }
        }

        viewModelScope.launch {
            watchlistRepository.observeEntriesForProvider(AuthProvider.MAL, kind).collect { entries ->
                updateMediaState(kind) { it.copy(malCandidateEntries = entries) }
            }
        }

        viewModelScope.launch {
            watchlistRepository.observeEntriesForProvider(AuthProvider.ANILIST, kind).collect { entries ->
                updateMediaState(kind) { it.copy(anilistCandidateEntries = entries) }
            }
        }
    }

    fun onSelectMediaKind(kind: MediaTypeKind) {
        _uiState.update { it.copy(activeMediaKind = kind) }
        val sig = currentSignature ?: return
        val mode = sig.mode ?: return
        if (syncedSignatures[kind] != sig) {
            syncedSignatures[kind] = sig
            triggerSync(mode = mode, mediaTypeKind = kind, userInitiated = false)
        }
    }

    fun onSelectStatus(kind: MediaTypeKind, status: UnifiedWatchStatus) {
        userModifiedCategory.add(kind)
        clearTombstones(kind)
        updateMediaState(kind) {
            it.copy(
                selectedStatus = status,
                isShowingAll = false,
            )
        }
        val saved = SavedWatchlistCategory.fromSelection(isShowingAll = false, status = status)
        viewModelScope.launch {
            when (kind) {
                MediaTypeKind.ANIME -> userPreferencesStore.setLastAnimeCategory(saved)
                MediaTypeKind.MANGA -> userPreferencesStore.setLastMangaCategory(saved)
            }
        }
    }

    fun onSelectAll(kind: MediaTypeKind) {
        userModifiedCategory.add(kind)
        clearTombstones(kind)
        updateMediaState(kind) {
            it.copy(isShowingAll = true)
        }
        viewModelScope.launch {
            when (kind) {
                MediaTypeKind.ANIME -> userPreferencesStore.setLastAnimeCategory(SavedWatchlistCategory.ALL)
                MediaTypeKind.MANGA -> userPreferencesStore.setLastMangaCategory(SavedWatchlistCategory.ALL)
            }
        }
    }

    fun onSearchQueryChange(kind: MediaTypeKind, query: String) {
        clearTombstones(kind)
        updateMediaState(kind) { it.copy(searchQuery = query) }
    }

    fun onSelectSort(kind: MediaTypeKind, sortOption: WatchlistSortOption) {
        userModifiedSort.add(kind)
        val sanitizedSort = WatchlistDisplayHelpers.effectiveSortOption(
            selected = sortOption,
            mode = _uiState.value.stateFor(kind).mode,
            mediaTypeKind = kind,
        )
        updateMediaState(kind) { current ->
            current.copy(sortOption = sanitizedSort)
        }
        viewModelScope.launch {
            when (kind) {
                MediaTypeKind.ANIME -> userPreferencesStore.setLastAnimeSort(sanitizedSort)
                MediaTypeKind.MANGA -> userPreferencesStore.setLastMangaSort(sanitizedSort)
            }
        }
    }

    fun onPullToRefresh(kind: MediaTypeKind) {
        val mode = _uiState.value.stateFor(kind).mode ?: return
        triggerSync(mode = mode, mediaTypeKind = kind, userInitiated = true)
    }

    fun onRetrySync(kind: MediaTypeKind) {
        val mode = _uiState.value.stateFor(kind).mode ?: return
        triggerSync(mode = mode, mediaTypeKind = kind, userInitiated = false)
    }

    fun onIncrementEpisode(item: ReconciledWatchlistItem) {
        val kind = item.mediaTypeKind
        val listState = _uiState.value.stateFor(kind)
        val latestItem = listState.allItems.firstOrNull { it.groupId == item.groupId } ?: item
        val existingUndo = listState.inlineUndos[latestItem.groupId]
        val currentProgress = maxOf(
            latestItem.effectiveProgress,
            existingUndo?.currentProgress ?: latestItem.effectiveProgress,
        )
        val total = latestItem.effectiveTotalEpisodes
        if (total != null && total > 0 && currentProgress >= total) return

        val nextProgress = currentProgress + 1
        val hitsFinalUnit = total != null &&
            total > 0 &&
            latestItem.effectiveStatus != UnifiedWatchStatus.COMPLETED &&
            nextProgress >= total
        val prefs = userPreferencesStore.preferences.value

        // Intercept the final episode/chapter before writing when autoCompleteOnMax is enabled
        // so the user can review rating and confirm Completed in a single atomic sync call.
        if (hitsFinalUnit && prefs.autoCompleteOnMax) {
            val (prefillStart, prefillFinish) = WatchDateRules.prefillDatesForMaxCompletion(
                existingStartedAt = latestItem.effectiveStartedAtIso,
                existingCompletedAt = latestItem.effectiveCompletedAtIso,
                isRewatching = latestItem.effectiveIsRewatching,
                todayIso = LocalDate.now(clock).toString(),
                autoStampDates = prefs.autoStampDates,
            )
            updateMediaState(kind) { current ->
                current.copy(
                    quickEditDraft = QuickEditDraft(
                        groupId = latestItem.groupId,
                        initialStatus = UnifiedWatchStatus.COMPLETED,
                        initialProgress = total,
                        initialIsRewatching = false,
                        initialStartedAtIso = prefillStart,
                        initialCompletedAtIso = prefillFinish,
                    ),
                )
            }
            return
        }

        val nextStatus = if (latestItem.effectiveStatus == UnifiedWatchStatus.PLAN_TO_WATCH) {
            UnifiedWatchStatus.WATCHING
        } else {
            latestItem.effectiveStatus
        }
        val preBurstSnapshot = existingUndo?.snapshot ?: buildSnapshotFromItem(latestItem)
        val leavesCurrentList = !listState.isShowingAll &&
            latestItem.effectiveStatus == listState.selectedStatus &&
            nextStatus != listState.selectedStatus

        if (leavesCurrentList) {
            clearInlineUndo(kind, latestItem.groupId)
            val destinationLabel = WatchlistDisplayHelpers.statusDisplayLabel(
                status = nextStatus,
                mode = listState.mode,
                mediaTypeKind = kind,
            )
            showTombstone(
                kind = kind,
                listState = listState,
                groupId = latestItem.groupId,
                message = "Moved to $destinationLabel",
                isRemoval = false,
                snapshot = preBurstSnapshot,
            )
        } else {
            showOrExtendInlineUndo(
                kind = kind,
                groupId = latestItem.groupId,
                snapshot = preBurstSnapshot,
                currentProgress = nextProgress,
                burstCount = (existingUndo?.burstCount ?: 0) + 1,
            )
        }

        val unit = if (kind == MediaTypeKind.MANGA) "Ch" else "Ep"
        enqueueSerializedEntryUpdate(
            item = latestItem,
            status = nextStatus,
            progress = nextProgress,
            progressVolumes = latestItem.effectiveProgressVolumes,
            scoreNormalized10 = latestItem.effectiveScoreNormalized10,
            isRewatching = latestItem.effectiveIsRewatching,
            undoDescription = "${latestItem.displayTitle} $unit $nextProgress",
        )
    }

    fun onQuickMoveStatus(
        item: ReconciledWatchlistItem,
        targetStatus: UnifiedWatchStatus,
    ) {
        val kind = item.mediaTypeKind
        val listState = _uiState.value.stateFor(kind)
        val latestItem = listState.allItems.firstOrNull { it.groupId == item.groupId } ?: item
        if (latestItem.effectiveStatus == targetStatus) return

        clearInlineUndo(kind, latestItem.groupId)
        val targetProgress = if (
            targetStatus == UnifiedWatchStatus.COMPLETED &&
            latestItem.effectiveTotalEpisodes != null
        ) {
            latestItem.effectiveTotalEpisodes
        } else {
            latestItem.effectiveProgress
        }
        val targetRewatching = if (targetStatus == UnifiedWatchStatus.WATCHING) {
            latestItem.effectiveIsRewatching
        } else {
            false
        }
        val preMoveSnapshot = buildSnapshotFromItem(latestItem)
        val leavesCurrentList = !listState.isShowingAll &&
            latestItem.effectiveStatus == listState.selectedStatus &&
            targetStatus != listState.selectedStatus

        if (leavesCurrentList) {
            val label = WatchlistDisplayHelpers.statusDisplayLabel(
                status = targetStatus,
                mode = listState.mode,
                mediaTypeKind = kind,
            )
            showTombstone(
                kind = kind,
                listState = listState,
                groupId = latestItem.groupId,
                message = "Moved to $label",
                isRemoval = false,
                snapshot = preMoveSnapshot,
            )
        } else {
            showOrExtendInlineUndo(
                kind = kind,
                groupId = latestItem.groupId,
                snapshot = preMoveSnapshot,
                currentProgress = targetProgress,
                burstCount = 1,
            )
        }

        enqueueSerializedEntryUpdate(
            item = latestItem,
            status = targetStatus,
            progress = targetProgress,
            progressVolumes = latestItem.effectiveProgressVolumes,
            scoreNormalized10 = latestItem.effectiveScoreNormalized10,
            isRewatching = targetRewatching,
            undoDescription = latestItem.displayTitle,
        )
    }

    fun onOpenQuickEdit(kind: MediaTypeKind, groupId: String) {
        updateMediaState(kind) { it.copy(quickEditDraft = QuickEditDraft(groupId = groupId)) }
    }

    fun onOpenQuickEditItem(item: ReconciledWatchlistItem) {
        updateMediaState(item.mediaTypeKind) {
            it.copy(
                quickEditDraft = QuickEditDraft(
                    groupId = item.groupId,
                    fallbackItem = item,
                ),
            )
        }
    }

    fun onDismissQuickEdit(kind: MediaTypeKind) {
        updateMediaState(kind) { it.copy(quickEditDraft = null) }
    }

    fun onSaveQuickEdit(
        item: ReconciledWatchlistItem,
        status: UnifiedWatchStatus,
        progress: Int,
        progressVolumes: Int,
        scoreNormalized10: Double,
        isRewatching: Boolean,
        startedAtOverride: DateOverride = DateOverride.Auto,
        completedAtOverride: DateOverride = DateOverride.Auto,
    ) {
        val kind = item.mediaTypeKind
        val listState = _uiState.value.stateFor(kind)
        val inWatchlist = listState.allItems.firstOrNull { it.groupId == item.groupId }
        val latestItem = inWatchlist
            ?: listState.quickEditDraft?.fallbackItem?.takeIf { it.groupId == item.groupId }
            ?: item

        clearInlineUndo(kind, latestItem.groupId)
        updateMediaState(kind) { it.copy(quickEditDraft = null) }

        val preEditSnapshot = buildSnapshotFromItem(latestItem)
        val leavesCurrentList = inWatchlist != null &&
            !listState.isShowingAll &&
            latestItem.effectiveStatus == listState.selectedStatus &&
            status != listState.selectedStatus

        if (leavesCurrentList) {
            val label = WatchlistDisplayHelpers.statusDisplayLabel(
                status = status,
                mode = listState.mode,
                mediaTypeKind = kind,
            )
            showTombstone(
                kind = kind,
                listState = listState,
                groupId = latestItem.groupId,
                message = "Moved to $label",
                isRemoval = false,
                snapshot = preEditSnapshot,
            )
        } else if (inWatchlist != null) {
            showOrExtendInlineUndo(
                kind = kind,
                groupId = latestItem.groupId,
                snapshot = preEditSnapshot,
                currentProgress = progress,
                burstCount = 1,
            )
        } else {
            postStatusNotice("Saved ${latestItem.displayTitle}")
        }

        enqueueSerializedEntryUpdate(
            item = latestItem,
            status = status,
            progress = progress,
            progressVolumes = progressVolumes,
            scoreNormalized10 = scoreNormalized10,
            isRewatching = isRewatching,
            undoDescription = latestItem.displayTitle,
            startedAtOverride = startedAtOverride,
            completedAtOverride = completedAtOverride,
        )
    }

    fun onDeleteEntry(item: ReconciledWatchlistItem) {
        val kind = item.mediaTypeKind
        val listState = _uiState.value.stateFor(kind)
        val inWatchlist = listState.allItems.firstOrNull { it.groupId == item.groupId }
        val latestItem = inWatchlist
            ?: listState.quickEditDraft?.fallbackItem?.takeIf { it.groupId == item.groupId }
            ?: listState.splitCourFallbackItem?.takeIf { it.groupId == item.groupId }
            ?: item

        cancelLinkSearch(kind)
        clearInlineUndo(kind, latestItem.groupId)
        updateMediaState(kind) {
            it.copy(
                quickEditDraft = null,
                splitCourGroupId = null,
                splitCourFallbackItem = null,
                linkCatalogSearch = LinkCatalogSearchUiState(),
            )
        }

        val preDeleteSnapshot = buildSnapshotFromItem(latestItem, wasDelete = true)
        if (inWatchlist != null) {
            showTombstone(
                kind = kind,
                listState = listState,
                groupId = latestItem.groupId,
                message = "Removed",
                isRemoval = true,
                snapshot = preDeleteSnapshot,
            )
        } else {
            postStatusNotice("Removed ${latestItem.displayTitle}")
        }

        val queue = mutationQueueFor(kind, latestItem.groupId)
        val epoch = queue.nextEpoch()
        queue.cancelUnstartedQueuedJobs()

        lateinit var deleteJob: Job
        deleteJob = viewModelScope.launch(start = CoroutineStart.LAZY) {
            val entriesToDelete = queue.localMutex.withLock {
                if (epoch < queue.latestEpoch) return@withLock emptyList()
                withContext(NonCancellable) {
                    watchlistRepository.applyOptimisticDelete(latestItem).previousEntries
                }
            }
            if (entriesToDelete.isEmpty() || epoch < queue.latestEpoch) {
                queue.pendingUnstartedJobs.remove(deleteJob)
                return@launch
            }
            queue.remoteMutex.withLock {
                queue.pendingUnstartedJobs.remove(deleteJob)
                if (epoch < queue.latestEpoch) return@withLock
                val dispatchResult = withContext(NonCancellable) {
                    watchlistRepository.dispatchEntryDeletes(entriesToDelete)
                }
                reportQueuedDispatchIfNeeded(dispatchResult)
            }
        }
        queue.pendingUnstartedJobs.add(deleteJob)
        deleteJob.start()
    }

    fun onUndoInline(kind: MediaTypeKind, groupId: String) {
        val inlineUndo = _uiState.value.stateFor(kind).inlineUndos[groupId] ?: return
        clearInlineUndo(kind, groupId)
        executeSerializedUndo(kind = kind, groupId = groupId, snapshot = inlineUndo.snapshot)
    }

    fun onUndoTombstone(kind: MediaTypeKind, tombstoneId: String) {
        val tombstone = _uiState.value.stateFor(kind).tombstones.firstOrNull { it.id == tombstoneId }
            ?: return
        dismissTombstone(kind, tombstoneId)
        executeSerializedUndo(kind = kind, groupId = tombstone.groupId, snapshot = tombstone.snapshot)
    }

    fun onDismissTombstone(kind: MediaTypeKind, tombstoneId: String) {
        dismissTombstone(kind, tombstoneId)
    }

    fun onDismissAllTombstones(kind: MediaTypeKind) {
        clearTombstones(kind)
    }

    fun onPostStatusNotice(message: String, isError: Boolean = false) {
        postStatusNotice(message = message, isError = isError)
    }

    fun onDismissStatusNotice() {
        statusNoticeJob?.cancel()
        statusNoticeJob = null
        _uiState.update { it.copy(statusNotice = null) }
    }

    fun onOpenSplitCourSheet(kind: MediaTypeKind, groupId: String) {
        cancelLinkSearch(kind)
        updateMediaState(kind) {
            it.copy(
                quickEditDraft = null,
                splitCourGroupId = groupId,
                splitCourFallbackItem = null,
                linkCatalogSearch = LinkCatalogSearchUiState(),
            )
        }
    }

    fun onOpenSplitCourSheetItem(item: ReconciledWatchlistItem) {
        cancelLinkSearch(item.mediaTypeKind)
        updateMediaState(item.mediaTypeKind) {
            it.copy(
                quickEditDraft = null,
                splitCourGroupId = item.groupId,
                splitCourFallbackItem = item,
                linkCatalogSearch = LinkCatalogSearchUiState(),
            )
        }
    }

    fun onDismissSplitCourSheet(kind: MediaTypeKind) {
        cancelLinkSearch(kind)
        updateMediaState(kind) {
            it.copy(
                splitCourGroupId = null,
                splitCourFallbackItem = null,
                linkCatalogSearch = LinkCatalogSearchUiState(),
            )
        }
    }

    fun onStartLinkCatalogSearch(
        kind: MediaTypeKind,
        provider: AuthProvider,
        initialQuery: String,
    ) {
        scheduleLinkCatalogSearch(
            kind = kind,
            provider = provider,
            query = initialQuery,
            debounceMillis = 0L,
        )
    }

    fun onLinkCatalogQueryChange(
        kind: MediaTypeKind,
        query: String,
    ) {
        val provider = _uiState.value.stateFor(kind).linkCatalogSearch.provider ?: return
        scheduleLinkCatalogSearch(
            kind = kind,
            provider = provider,
            query = query,
            debounceMillis = CATALOG_SEARCH_DEBOUNCE_MILLIS,
        )
    }

    fun onRetryLinkCatalogSearch(kind: MediaTypeKind) {
        val current = _uiState.value.stateFor(kind).linkCatalogSearch
        val provider = current.provider ?: return
        scheduleLinkCatalogSearch(
            kind = kind,
            provider = provider,
            query = current.query,
            debounceMillis = 0L,
        )
    }

    fun onClearLinkCatalogSearch(kind: MediaTypeKind) {
        cancelLinkSearch(kind)
        updateMediaState(kind) { it.copy(linkCatalogSearch = LinkCatalogSearchUiState()) }
    }

    fun onInspectLinkCandidate(
        kind: MediaTypeKind,
        candidate: CatalogMediaItem,
    ) {
        linkPreviewDetailJobs[kind]?.cancel()
        if (!candidate.synopsis.isNullOrBlank() && candidate.seasonYear != null) {
            updateMediaState(kind) {
                it.copy(
                    linkCatalogSearch = it.linkCatalogSearch.copy(
                        isPreviewDetailLoading = false,
                        previewDetail = null,
                    ),
                )
            }
            return
        }

        updateMediaState(kind) {
            it.copy(
                linkCatalogSearch = it.linkCatalogSearch.copy(
                    isPreviewDetailLoading = true,
                    previewDetail = null,
                ),
            )
        }

        linkPreviewDetailJobs[kind] = viewModelScope.launch {
            val detailResult = catalogSearchRepository.getMediaDetail(
                provider = candidate.provider,
                mediaTypeKind = kind,
                providerMediaId = candidate.providerMediaId,
            )
            updateMediaState(kind) { current ->
                current.copy(
                    linkCatalogSearch = current.linkCatalogSearch.copy(
                        isPreviewDetailLoading = false,
                        previewDetail = (detailResult as? MediaDetailResult.Success)?.detail,
                    ),
                )
            }
        }
    }

    fun onCloseLinkCandidatePreview(kind: MediaTypeKind) {
        linkPreviewDetailJobs[kind]?.cancel()
        linkPreviewDetailJobs.remove(kind)
        updateMediaState(kind) { current ->
            current.copy(
                linkCatalogSearch = current.linkCatalogSearch.copy(
                    isPreviewDetailLoading = false,
                    previewDetail = null,
                ),
            )
        }
    }

    fun onResolveDivergence(
        item: ReconciledWatchlistItem,
        sourceProvider: AuthProvider,
    ) {
        val kind = item.mediaTypeKind
        val listState = _uiState.value.stateFor(kind)
        val inWatchlist = listState.allItems.firstOrNull { it.groupId == item.groupId }
        val latestItem = inWatchlist
            ?: listState.splitCourFallbackItem?.takeIf { it.groupId == item.groupId }
            ?: item

        cancelLinkSearch(kind)
        clearInlineUndo(kind, latestItem.groupId)
        updateMediaState(kind) {
            it.copy(
                splitCourGroupId = null,
                splitCourFallbackItem = null,
                linkCatalogSearch = LinkCatalogSearchUiState(),
            )
        }

        val mismatch = latestItem.mismatch
        val targetProgress = when {
            mismatch == null -> latestItem.effectiveProgress
            sourceProvider == AuthProvider.MAL -> mismatch.malProgress
            else -> mismatch.anilistProgress
        }
        val targetStatus = when {
            mismatch == null -> latestItem.effectiveStatus
            sourceProvider == AuthProvider.MAL -> mismatch.malStatus
            else -> mismatch.anilistStatus
        }
        val targetRewatching = when {
            mismatch == null -> latestItem.effectiveIsRewatching
            sourceProvider == AuthProvider.MAL -> mismatch.malIsRewatching
            else -> mismatch.anilistIsRewatching
        }
        val sourceScore = when (sourceProvider) {
            AuthProvider.MAL -> latestItem.malParts.lastOrNull { it.entry.scoreNormalized10 > 0.0 }?.entry?.scoreNormalized10
            AuthProvider.ANILIST -> latestItem.anilistParts.lastOrNull { it.entry.scoreNormalized10 > 0.0 }?.entry?.scoreNormalized10
        } ?: latestItem.effectiveScoreNormalized10
        val sourceVolumes = when (sourceProvider) {
            AuthProvider.MAL -> latestItem.malParts.sumOf { it.entry.progressVolumes }
            AuthProvider.ANILIST -> latestItem.anilistParts.sumOf { it.entry.progressVolumes }
        }

        val preSnapshot = buildSnapshotFromItem(latestItem)
        val sourceLabel = if (sourceProvider == AuthProvider.MAL) "MAL" else "AniList"
        val leavesCurrentList = inWatchlist != null &&
            !listState.isShowingAll &&
            latestItem.effectiveStatus == listState.selectedStatus &&
            targetStatus != listState.selectedStatus

        if (leavesCurrentList) {
            showTombstone(
                kind = kind,
                listState = listState,
                groupId = latestItem.groupId,
                message = "Synced to $sourceLabel",
                isRemoval = false,
                snapshot = preSnapshot,
            )
        } else {
            if (inWatchlist != null) {
                showOrExtendInlineUndo(
                    kind = kind,
                    groupId = latestItem.groupId,
                    snapshot = preSnapshot,
                    currentProgress = targetProgress,
                    burstCount = 1,
                )
            }
            postStatusNotice("Synced to $sourceLabel")
        }

        enqueueSerializedEntryUpdate(
            item = latestItem,
            status = targetStatus,
            progress = targetProgress,
            progressVolumes = sourceVolumes,
            scoreNormalized10 = sourceScore,
            isRewatching = targetRewatching,
            undoDescription = latestItem.displayTitle,
        )
    }

    fun onUnlinkGroup(item: ReconciledWatchlistItem) {
        val kind = item.mediaTypeKind
        val listState = _uiState.value.stateFor(kind)
        val latestItem = listState.allItems.firstOrNull { it.groupId == item.groupId }
            ?: listState.splitCourFallbackItem?.takeIf { it.groupId == item.groupId }
            ?: item

        cancelLinkSearch(kind)
        updateMediaState(kind) {
            it.copy(
                splitCourGroupId = null,
                splitCourFallbackItem = null,
                linkCatalogSearch = LinkCatalogSearchUiState(),
            )
        }
        viewModelScope.launch {
            watchlistRepository.unlinkGroup(latestItem)
            postStatusNotice("Kept unlinked")
        }
    }

    fun onSaveSplitCourChain(
        item: ReconciledWatchlistItem,
        malPartIds: List<Long>,
        anilistPartIds: List<Long>,
        primaryDisplayProvider: AuthProvider,
        catalogAdditions: List<CatalogMediaItem> = emptyList(),
    ) {
        val kind = item.mediaTypeKind
        val listState = _uiState.value.stateFor(kind)
        val latestItem = listState.allItems.firstOrNull { it.groupId == item.groupId }
            ?: listState.splitCourFallbackItem?.takeIf { it.groupId == item.groupId }
            ?: item

        cancelLinkSearch(kind)
        updateMediaState(kind) {
            it.copy(
                splitCourGroupId = null,
                splitCourFallbackItem = null,
                linkCatalogSearch = LinkCatalogSearchUiState(),
            )
        }
        viewModelScope.launch {
            val dispatchResult = watchlistRepository.saveSplitCourChain(
                existingGroupIds = listOf(latestItem.groupId),
                malPartIds = malPartIds,
                anilistPartIds = anilistPartIds,
                primaryDisplayProvider = primaryDisplayProvider,
                mediaTypeKind = latestItem.mediaTypeKind,
                catalogAdditions = catalogAdditions,
            )
            val baseMessage = if (catalogAdditions.isNotEmpty()) {
                "Added & linked"
            } else {
                "Link mapping saved"
            }
            postStatusNotice(
                message = formatDispatchMessage(base = baseMessage, result = dispatchResult),
                isError = dispatchResult !is MutationDispatchResult.Synced,
            )
        }
    }

    fun onResetManualLink(kind: MediaTypeKind, groupId: String) {
        cancelLinkSearch(kind)
        updateMediaState(kind) {
            it.copy(
                splitCourGroupId = null,
                splitCourFallbackItem = null,
                linkCatalogSearch = LinkCatalogSearchUiState(),
            )
        }
        viewModelScope.launch {
            watchlistRepository.resetManualLink(groupId = groupId, mediaTypeKind = kind)
            postStatusNotice("Restored automatic link")
        }
    }

    fun onOpenMediaOverview(
        item: ReconciledWatchlistItem,
        forceRefresh: Boolean = false,
    ) {
        val currentOverview = _uiState.value.overview
        val malId = item.malParts.firstOrNull()?.entry?.providerMediaId
        val alId = item.anilistParts.firstOrNull()?.entry?.providerMediaId

        val isSameItem = !forceRefresh &&
            currentOverview.mediaTypeKind == item.mediaTypeKind &&
            currentOverview.groupId == item.groupId &&
            (currentOverview.detail != null || currentOverview.isLoadingDetail)
        if (isSameItem) return

        // When transitioning seamlessly from an unlisted Discover overview to a newly added
        // tracked item, reuse the already-fetched detail without firing a duplicate API request.
        val existingDetail = currentOverview.detail
        val alreadyHasDetailForSameMedia = !forceRefresh &&
            currentOverview.mediaTypeKind == item.mediaTypeKind &&
            existingDetail != null &&
            existingDetail.mediaTypeKind == item.mediaTypeKind &&
            (
                (alId != null && existingDetail.provider == AuthProvider.ANILIST && existingDetail.providerMediaId == alId) ||
                    (malId != null && existingDetail.provider == AuthProvider.MAL && existingDetail.providerMediaId == malId)
                )
        if (alreadyHasDetailForSameMedia) {
            _uiState.update { current ->
                current.copy(
                    overview = current.overview.copy(
                        groupId = item.groupId,
                        fallbackMalId = malId,
                        fallbackAniListId = alId,
                        isLoadingDetail = false,
                        error = null,
                    ),
                )
            }
            return
        }

        overviewDetailJob?.cancel()
        val mode = _uiState.value.stateFor(item.mediaTypeKind).mode
        val preservedSeed = currentOverview.seedCatalogItem?.takeIf {
            it.mediaTypeKind == item.mediaTypeKind && (
                (alId != null && it.provider == AuthProvider.ANILIST && it.providerMediaId == alId) ||
                    (malId != null && it.provider == AuthProvider.MAL && it.providerMediaId == malId) ||
                    (malId != null && it.idMal == malId)
                )
        }

        _uiState.update { current ->
            current.copy(
                overview = MediaOverviewUiState(
                    mediaTypeKind = item.mediaTypeKind,
                    groupId = item.groupId,
                    fallbackMalId = malId,
                    fallbackAniListId = alId,
                    seedCatalogItem = preservedSeed,
                    isLoadingDetail = true,
                    detail = if (currentOverview.groupId == item.groupId) currentOverview.detail else null,
                    error = null,
                ),
            )
        }

        overviewDetailJob = viewModelScope.launch {
            val result = catalogSearchRepository.fetchOverviewDetail(
                item = item,
                mode = mode,
                forceRefresh = forceRefresh,
            )
            _uiState.update { current ->
                if (current.overview.groupId != item.groupId || current.overview.mediaTypeKind != item.mediaTypeKind) {
                    return@update current
                }
                when (result) {
                    is MediaDetailResult.Success -> current.copy(
                        overview = current.overview.copy(
                            isLoadingDetail = false,
                            detail = result.detail,
                            error = null,
                        ),
                    )

                    is MediaDetailResult.RateLimited -> current.copy(
                        overview = current.overview.copy(
                            isLoadingDetail = false,
                            error = CatalogErrorUi.RateLimited(result.provider, result.retryAfterSeconds),
                        ),
                    )

                    is MediaDetailResult.AuthExpired -> current.copy(
                        overview = current.overview.copy(
                            isLoadingDetail = false,
                            error = CatalogErrorUi.AuthExpired(result.provider),
                        ),
                    )

                    is MediaDetailResult.NotFound,
                    is MediaDetailResult.NetworkError,
                    -> current.copy(
                        overview = current.overview.copy(
                            isLoadingDetail = false,
                            error = CatalogErrorUi.Network(
                                when (result) {
                                    is MediaDetailResult.NotFound -> result.provider
                                    is MediaDetailResult.NetworkError -> result.provider
                                    else -> item.primaryDisplayProvider
                                },
                            ),
                        ),
                    )
                }
            }
        }
    }

    fun onOpenUnlistedMediaOverview(
        item: CatalogMediaItem,
        forceRefresh: Boolean = false,
    ) {
        val currentOverview = _uiState.value.overview
        val isSameUnlisted = !forceRefresh &&
            currentOverview.mediaTypeKind == item.mediaTypeKind &&
            currentOverview.seedCatalogItem?.provider == item.provider &&
            currentOverview.seedCatalogItem.providerMediaId == item.providerMediaId &&
            (currentOverview.detail != null || currentOverview.isLoadingDetail)
        if (isSameUnlisted) return

        overviewDetailJob?.cancel()
        val malId = item.idMal ?: if (item.provider == AuthProvider.MAL) item.providerMediaId else null
        val alId = if (item.provider == AuthProvider.ANILIST) item.providerMediaId else null
        val preservedDetail = currentOverview.detail?.takeIf {
            it.mediaTypeKind == item.mediaTypeKind &&
                it.provider == item.provider &&
                it.providerMediaId == item.providerMediaId
        }

        _uiState.update { current ->
            current.copy(
                overview = MediaOverviewUiState(
                    mediaTypeKind = item.mediaTypeKind,
                    groupId = null,
                    fallbackMalId = malId,
                    fallbackAniListId = alId,
                    seedCatalogItem = item,
                    isLoadingDetail = true,
                    detail = preservedDetail,
                    error = null,
                ),
            )
        }

        overviewDetailJob = viewModelScope.launch {
            val result = catalogSearchRepository.getMediaDetail(
                provider = item.provider,
                mediaTypeKind = item.mediaTypeKind,
                providerMediaId = item.providerMediaId,
                forceRefresh = forceRefresh,
            )
            _uiState.update { current ->
                val seed = current.overview.seedCatalogItem
                if (current.overview.mediaTypeKind != item.mediaTypeKind ||
                    seed?.provider != item.provider ||
                    seed.providerMediaId != item.providerMediaId
                ) {
                    return@update current
                }
                when (result) {
                    is MediaDetailResult.Success -> current.copy(
                        overview = current.overview.copy(
                            isLoadingDetail = false,
                            detail = result.detail,
                            error = null,
                        ),
                    )

                    is MediaDetailResult.RateLimited -> current.copy(
                        overview = current.overview.copy(
                            isLoadingDetail = false,
                            error = CatalogErrorUi.RateLimited(result.provider, result.retryAfterSeconds),
                        ),
                    )

                    is MediaDetailResult.AuthExpired -> current.copy(
                        overview = current.overview.copy(
                            isLoadingDetail = false,
                            error = CatalogErrorUi.AuthExpired(result.provider),
                        ),
                    )

                    is MediaDetailResult.NotFound,
                    is MediaDetailResult.NetworkError,
                    -> current.copy(
                        overview = current.overview.copy(
                            isLoadingDetail = false,
                            error = CatalogErrorUi.Network(item.provider),
                        ),
                    )
                }
            }
        }
    }

    fun onOpenCatalogOverviewById(
        provider: AuthProvider,
        mediaTypeKind: MediaTypeKind,
        providerMediaId: Long,
        forceRefresh: Boolean = false,
    ) {
        val currentOverview = _uiState.value.overview
        val alreadyLoadingOrLoaded = !forceRefresh &&
            currentOverview.mediaTypeKind == mediaTypeKind &&
            currentOverview.detail?.provider == provider &&
            currentOverview.detail.providerMediaId == providerMediaId
        if (alreadyLoadingOrLoaded) return

        overviewDetailJob?.cancel()
        _uiState.update { current ->
            current.copy(
                overview = MediaOverviewUiState(
                    mediaTypeKind = mediaTypeKind,
                    groupId = null,
                    fallbackMalId = if (provider == AuthProvider.MAL) providerMediaId else null,
                    fallbackAniListId = if (provider == AuthProvider.ANILIST) providerMediaId else null,
                    seedCatalogItem = currentOverview.seedCatalogItem?.takeIf {
                        it.mediaTypeKind == mediaTypeKind &&
                            it.provider == provider &&
                            it.providerMediaId == providerMediaId
                    },
                    isLoadingDetail = true,
                    detail = null,
                    error = null,
                ),
            )
        }

        overviewDetailJob = viewModelScope.launch {
            val result = catalogSearchRepository.getMediaDetail(
                provider = provider,
                mediaTypeKind = mediaTypeKind,
                providerMediaId = providerMediaId,
                forceRefresh = forceRefresh,
            )
            _uiState.update { current ->
                if (current.overview.mediaTypeKind != mediaTypeKind) return@update current
                when (result) {
                    is MediaDetailResult.Success -> current.copy(
                        overview = current.overview.copy(
                            fallbackMalId = result.detail.idMal ?: current.overview.fallbackMalId,
                            seedCatalogItem = current.overview.seedCatalogItem
                                ?: CatalogDtoMapper.toCatalogMediaItem(result.detail),
                            isLoadingDetail = false,
                            detail = result.detail,
                            error = null,
                        ),
                    )

                    is MediaDetailResult.RateLimited -> current.copy(
                        overview = current.overview.copy(
                            isLoadingDetail = false,
                            error = CatalogErrorUi.RateLimited(result.provider, result.retryAfterSeconds),
                        ),
                    )

                    is MediaDetailResult.AuthExpired -> current.copy(
                        overview = current.overview.copy(
                            isLoadingDetail = false,
                            error = CatalogErrorUi.AuthExpired(result.provider),
                        ),
                    )

                    is MediaDetailResult.NotFound,
                    is MediaDetailResult.NetworkError,
                    -> current.copy(
                        overview = current.overview.copy(
                            isLoadingDetail = false,
                            error = CatalogErrorUi.Network(provider),
                        ),
                    )
                }
            }
        }
    }

    fun onClearMediaOverview() {
        overviewDetailJob?.cancel()
        overviewDetailJob = null
        _uiState.update { it.copy(overview = MediaOverviewUiState()) }
    }

    private fun enqueueSerializedEntryUpdate(
        item: ReconciledWatchlistItem,
        status: UnifiedWatchStatus,
        progress: Int,
        progressVolumes: Int,
        scoreNormalized10: Double,
        isRewatching: Boolean,
        undoDescription: String,
        startedAtOverride: DateOverride = DateOverride.Auto,
        completedAtOverride: DateOverride = DateOverride.Auto,
    ) {
        val queue = mutationQueueFor(item.mediaTypeKind, item.groupId)
        val epoch = queue.nextEpoch()
        queue.cancelUnstartedQueuedJobs()

        lateinit var mutationJob: Job
        mutationJob = viewModelScope.launch(start = CoroutineStart.LAZY) {
            val plans = queue.localMutex.withLock {
                if (epoch < queue.latestEpoch) return@withLock emptyList()
                withContext(NonCancellable) {
                    watchlistRepository.applyOptimisticEntryUpdate(
                        item = item,
                        status = status,
                        progress = progress,
                        scoreNormalized10 = scoreNormalized10,
                        isRewatching = isRewatching,
                        progressVolumes = progressVolumes,
                        undoDescription = undoDescription,
                        startedAtOverride = startedAtOverride,
                        completedAtOverride = completedAtOverride,
                    ).second
                }
            }
            if (plans.isEmpty() || epoch < queue.latestEpoch) {
                queue.pendingUnstartedJobs.remove(mutationJob)
                return@launch
            }
            queue.remoteMutex.withLock {
                queue.pendingUnstartedJobs.remove(mutationJob)
                if (epoch < queue.latestEpoch) return@withLock
                val dispatchResult = withContext(NonCancellable) {
                    watchlistRepository.dispatchEntryUpdatePlans(plans)
                }
                reportQueuedDispatchIfNeeded(dispatchResult)
            }
        }
        queue.pendingUnstartedJobs.add(mutationJob)
        mutationJob.start()
    }

    private fun executeSerializedUndo(
        kind: MediaTypeKind,
        groupId: String,
        snapshot: MutationUndoSnapshot,
    ) {
        if (snapshot.previousEntries.isEmpty()) return
        val queue = mutationQueueFor(kind, groupId)
        val epoch = queue.nextEpoch()
        // Cancel any queued unstarted burst increments immediately while letting any active
        // in-flight HTTP call finish under remoteMutex before we dispatch the rollback.
        queue.cancelUnstartedQueuedJobs()

        lateinit var undoJob: Job
        undoJob = viewModelScope.launch(start = CoroutineStart.LAZY) {
            val undoPlans = queue.localMutex.withLock {
                if (epoch < queue.latestEpoch) return@withLock emptyList()
                withContext(NonCancellable) {
                    watchlistRepository.applyOptimisticUndo(snapshot)
                }
            }
            if (undoPlans.isEmpty() || epoch < queue.latestEpoch) {
                queue.pendingUnstartedJobs.remove(undoJob)
                return@launch
            }
            queue.remoteMutex.withLock {
                queue.pendingUnstartedJobs.remove(undoJob)
                if (epoch < queue.latestEpoch) return@withLock
                val result = withContext(NonCancellable) {
                    watchlistRepository.dispatchEntryUpdatePlans(undoPlans)
                }
                if (result !is MutationDispatchResult.Synced) {
                    postStatusNotice("Undo saved locally · sync queued", isError = true)
                }
            }
        }
        queue.pendingUnstartedJobs.add(undoJob)
        undoJob.start()
    }

    private fun showOrExtendInlineUndo(
        kind: MediaTypeKind,
        groupId: String,
        snapshot: MutationUndoSnapshot,
        currentProgress: Int,
        burstCount: Int,
    ) {
        val key = kind to groupId
        val generation = ++uiEventSequence
        inlineUndoJobs[key]?.cancel()

        val state = InlineUndoState(
            groupId = groupId,
            snapshot = snapshot,
            currentProgress = currentProgress,
            burstCount = burstCount,
            generation = generation,
        )
        updateMediaState(kind) { current ->
            current.copy(inlineUndos = current.inlineUndos + (groupId to state))
        }

        inlineUndoJobs[key] = viewModelScope.launch {
            delay(inlineUndoTimeoutMillis)
            updateMediaState(kind) { current ->
                if (current.inlineUndos[groupId]?.generation == generation) {
                    current.copy(inlineUndos = current.inlineUndos - groupId)
                } else {
                    current
                }
            }
            inlineUndoJobs.remove(key)
        }
    }

    private fun clearInlineUndo(kind: MediaTypeKind, groupId: String) {
        val key = kind to groupId
        inlineUndoJobs.remove(key)?.cancel()
        updateMediaState(kind) { current ->
            if (groupId in current.inlineUndos) {
                current.copy(inlineUndos = current.inlineUndos - groupId)
            } else {
                current
            }
        }
    }

    private fun showTombstone(
        kind: MediaTypeKind,
        listState: MediaListUiState,
        groupId: String,
        message: String,
        isRemoval: Boolean,
        snapshot: MutationUndoSnapshot,
    ) {
        val generation = ++uiEventSequence
        val tombstoneId = "tombstone:$groupId:$generation"
        val insertIndex = listState.activeFilteredItems()
            .indexOfFirst { it.groupId == groupId }
            .coerceAtLeast(0)
        val tombstone = ListTombstoneUi(
            id = tombstoneId,
            groupId = groupId,
            insertIndex = insertIndex,
            categoryKey = listState.activeCategoryKey,
            message = message,
            isRemoval = isRemoval,
            snapshot = snapshot,
        )

        // Replace any older tombstone for the same groupId before inserting the latest one.
        val replacedIds = listState.tombstones
            .filter { it.groupId == groupId }
            .map { it.id }
        replacedIds.forEach { oldId ->
            tombstoneJobs.remove(kind to oldId)?.cancel()
        }

        updateMediaState(kind) { current ->
            val retained = current.tombstones.filterNot { it.groupId == groupId }
            current.copy(tombstones = retained + tombstone)
        }

        val timerKey = kind to tombstoneId
        tombstoneJobs[timerKey] = viewModelScope.launch {
            delay(tombstoneTimeoutMillis)
            dismissTombstone(kind, tombstoneId)
        }
    }

    private fun dismissTombstone(kind: MediaTypeKind, tombstoneId: String) {
        tombstoneJobs.remove(kind to tombstoneId)?.cancel()
        updateMediaState(kind) { current ->
            if (current.tombstones.any { it.id == tombstoneId }) {
                current.copy(tombstones = current.tombstones.filterNot { it.id == tombstoneId })
            } else {
                current
            }
        }
    }

    private fun clearTombstones(kind: MediaTypeKind) {
        val keys = tombstoneJobs.keys.filter { it.first == kind }
        keys.forEach { key -> tombstoneJobs.remove(key)?.cancel() }
        updateMediaState(kind) { current ->
            if (current.tombstones.isEmpty()) current else current.copy(tombstones = emptyList())
        }
    }

    private fun clearAllTransientListOverlays() {
        inlineUndoJobs.values.forEach { it.cancel() }
        inlineUndoJobs.clear()
        tombstoneJobs.values.forEach { it.cancel() }
        tombstoneJobs.clear()
    }

    private fun postStatusNotice(message: String, isError: Boolean = false) {
        val noticeId = ++uiEventSequence
        statusNoticeJob?.cancel()
        _uiState.update {
            it.copy(
                statusNotice = TransientStatusNotice(
                    id = noticeId,
                    message = message,
                    isError = isError,
                ),
            )
        }
        statusNoticeJob = viewModelScope.launch {
            delay(statusNoticeTimeoutMillis)
            _uiState.update { current ->
                if (current.statusNotice?.id == noticeId) {
                    current.copy(statusNotice = null)
                } else {
                    current
                }
            }
        }
    }

    private fun reportQueuedDispatchIfNeeded(result: MutationDispatchResult) {
        if (result is MutationDispatchResult.Synced) return
        val message = when (result) {
            MutationDispatchResult.Synced -> return
            is MutationDispatchResult.PartiallyQueued -> {
                val queuedNames = result.queuedProviders.joinToString("/") { shortProviderLabel(it) }
                if (result.retryAfterSeconds != null) {
                    "$queuedNames update queued (${result.retryAfterSeconds}s)"
                } else {
                    "$queuedNames update queued for sync"
                }
            }

            is MutationDispatchResult.QueuedOffline -> {
                if (result.retryAfterSeconds != null) {
                    "Update queued (${result.retryAfterSeconds}s)"
                } else {
                    "Saved offline · sync queued"
                }
            }
        }
        postStatusNotice(message = message, isError = true)
    }

    private fun buildSnapshotFromItem(
        item: ReconciledWatchlistItem,
        wasDelete: Boolean = false,
    ): MutationUndoSnapshot = MutationUndoSnapshot(
        description = item.displayTitle,
        previousEntries = (item.malParts + item.anilistParts).map { it.entry },
        wasDelete = wasDelete,
    )

    private fun mutationQueueFor(
        kind: MediaTypeKind,
        groupId: String,
    ): ItemMutationQueue = itemMutationQueues.getOrPut(kind to groupId) { ItemMutationQueue() }

    private fun scheduleLinkCatalogSearch(
        kind: MediaTypeKind,
        provider: AuthProvider,
        query: String,
        debounceMillis: Long,
    ) {
        linkSearchJobs[kind]?.cancel()
        linkPreviewDetailJobs[kind]?.cancel()

        val trimmed = query.trim()
        if (trimmed.isEmpty()) {
            updateMediaState(kind) { current ->
                current.copy(
                    linkCatalogSearch = LinkCatalogSearchUiState(
                        provider = provider,
                        query = query,
                        isLoading = false,
                        remoteResults = emptyList(),
                        error = null,
                    ),
                )
            }
            return
        }

        updateMediaState(kind) { current ->
            current.copy(
                linkCatalogSearch = current.linkCatalogSearch.copy(
                    provider = provider,
                    query = query,
                    isLoading = true,
                    error = null,
                    isPreviewDetailLoading = false,
                    previewDetail = null,
                ),
            )
        }

        linkSearchJobs[kind] = viewModelScope.launch {
            if (debounceMillis > 0L) {
                delay(debounceMillis)
            }
            val result = catalogSearchRepository.searchCatalog(
                provider = provider,
                mediaTypeKind = kind,
                query = query,
            )
            updateMediaState(kind) { current ->
                val activeSearch = current.linkCatalogSearch
                if (activeSearch.provider != provider || activeSearch.query != query) {
                    return@updateMediaState current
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
                current.copy(linkCatalogSearch = updatedSearch)
            }
        }
    }

    private fun cancelLinkSearch(kind: MediaTypeKind) {
        linkSearchJobs[kind]?.cancel()
        linkSearchJobs.remove(kind)
        linkPreviewDetailJobs[kind]?.cancel()
        linkPreviewDetailJobs.remove(kind)
    }

    private fun triggerSync(
        mode: WatchlistMode,
        mediaTypeKind: MediaTypeKind,
        userInitiated: Boolean,
    ) {
        syncJobs[mediaTypeKind]?.cancel()
        syncJobs[mediaTypeKind] = viewModelScope.launch {
            updateMediaState(mediaTypeKind) { current ->
                current.copy(
                    isRefreshing = userInitiated,
                    isSyncing = true,
                    syncError = if (userInitiated) null else current.syncError,
                )
            }

            val outcome = watchlistRepository.sync(
                mode = mode,
                mediaTypeKind = mediaTypeKind,
            )
            val mappedError = when (outcome) {
                SyncOutcome.Success -> null
                is SyncOutcome.RateLimited -> WatchlistSyncErrorUi.RateLimited(
                    provider = outcome.provider,
                    retryAfterSeconds = outcome.retryAfterSeconds,
                )

                is SyncOutcome.AuthExpired -> WatchlistSyncErrorUi.AuthExpired(outcome.provider)
                is SyncOutcome.PartialFailure -> WatchlistSyncErrorUi.PartialFailure(
                    failedProviders = outcome.failedProviders,
                    retryAfterSeconds = outcome.retryAfterSeconds,
                )

                is SyncOutcome.NetworkError -> WatchlistSyncErrorUi.Offline
            }

            updateMediaState(mediaTypeKind) { current ->
                current.copy(
                    isInitialLoading = false,
                    isRefreshing = false,
                    isSyncing = false,
                    syncError = mappedError,
                )
            }
        }
    }

    private fun applyStartupDefaults(prefs: com.manny0730.dango.core.preferences.UserPreferences) {
        val animeCategory = prefs.resolveStartupAnimeCategory()
        val animeSort = prefs.resolveStartupAnimeSort()
        val mangaCategory = prefs.resolveStartupMangaCategory()
        val mangaSort = prefs.resolveStartupMangaSort()

        _uiState.update { current ->
            val updatedAnime = current.anime.let { state ->
                val withCategory = if (MediaTypeKind.ANIME !in userModifiedCategory) {
                    val statusOrNull = animeCategory.toStatusOrNull()
                    state.copy(
                        selectedStatus = statusOrNull ?: state.selectedStatus,
                        isShowingAll = statusOrNull == null,
                    )
                } else {
                    state
                }
                if (MediaTypeKind.ANIME !in userModifiedSort) {
                    withCategory.copy(sortOption = animeSort)
                } else {
                    withCategory
                }
            }
            val updatedManga = current.manga.let { state ->
                val withCategory = if (MediaTypeKind.MANGA !in userModifiedCategory) {
                    val statusOrNull = mangaCategory.toStatusOrNull()
                    state.copy(
                        selectedStatus = statusOrNull ?: state.selectedStatus,
                        isShowingAll = statusOrNull == null,
                    )
                } else {
                    state
                }
                if (MediaTypeKind.MANGA !in userModifiedSort) {
                    withCategory.copy(sortOption = mangaSort)
                } else {
                    withCategory
                }
            }
            current.copy(
                anime = updatedAnime,
                manga = updatedManga,
                titleLanguage = prefs.titleLanguage,
                autoStampDates = prefs.autoStampDates,
            )
        }
    }

    private fun applySessionSignature(
        current: MediaListUiState,
        sig: SessionSyncSignature,
        modeChanged: Boolean,
    ): MediaListUiState = if (sig.mode == null) {
        current.copy(
            mode = null,
            sortOption = WatchlistSortOption.LAST_UPDATED,
            aniListScoreFormat = sig.aniListScoreFormat,
            allItems = emptyList(),
            isInitialLoading = false,
            isSyncing = false,
            isRefreshing = false,
            syncError = null,
            inlineUndos = emptyMap(),
            tombstones = emptyList(),
            quickEditDraft = null,
            splitCourGroupId = null,
            splitCourFallbackItem = null,
            linkCatalogSearch = LinkCatalogSearchUiState(),
        )
    } else {
        current.copy(
            mode = sig.mode,
            aniListScoreFormat = sig.aniListScoreFormat,
            inlineUndos = if (modeChanged) emptyMap() else current.inlineUndos,
            tombstones = if (modeChanged) emptyList() else current.tombstones,
            quickEditDraft = if (modeChanged) null else current.quickEditDraft,
            splitCourFallbackItem = if (modeChanged) null else current.splitCourFallbackItem,
        )
    }

    private inline fun updateMediaState(
        kind: MediaTypeKind,
        transform: (MediaListUiState) -> MediaListUiState,
    ) {
        _uiState.update { current ->
            when (kind) {
                MediaTypeKind.ANIME -> current.copy(anime = transform(current.anime))
                MediaTypeKind.MANGA -> current.copy(manga = transform(current.manga))
            }
        }
    }

    private fun formatDispatchMessage(
        base: String,
        result: MutationDispatchResult,
    ): String = when (result) {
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

    private fun shortProviderLabel(provider: AuthProvider): String = when (provider) {
        AuthProvider.MAL -> "MAL"
        AuthProvider.ANILIST -> "AL"
    }

    private fun resolveMode(sessions: StoredSessions): WatchlistMode? = when {
        sessions.effectiveMergedMode -> WatchlistMode.MERGED
        sessions.resolvedActiveProvider == AuthProvider.MAL -> WatchlistMode.MAL_ONLY
        sessions.resolvedActiveProvider == AuthProvider.ANILIST -> WatchlistMode.ANILIST_ONLY
        else -> null
    }

    private class ItemMutationQueue {
        val localMutex = Mutex()
        val remoteMutex = Mutex()
        var latestEpoch: Long = 0L
        val pendingUnstartedJobs = mutableListOf<Job>()

        fun nextEpoch(): Long {
            latestEpoch += 1L
            return latestEpoch
        }

        fun cancelUnstartedQueuedJobs() {
            val iterator = pendingUnstartedJobs.iterator()
            while (iterator.hasNext()) {
                iterator.next().cancel()
                iterator.remove()
            }
        }
    }

    private data class SessionSyncSignature(
        val mode: WatchlistMode?,
        val malUserId: Long?,
        val aniListUserId: Long?,
        val aniListScoreFormat: AniListScoreFormat,
    )

    companion object {
        internal const val INLINE_UNDO_TIMEOUT_MILLIS = 4_000L
        internal const val TOMBSTONE_TIMEOUT_MILLIS = 4_000L
        internal const val STATUS_NOTICE_TIMEOUT_MILLIS = 3_500L
        private const val CATALOG_SEARCH_DEBOUNCE_MILLIS = 350L

        fun factory(
            authRepository: AuthRepository,
            watchlistRepository: WatchlistRepository,
            catalogSearchRepository: CatalogSearchRepository,
            userPreferencesStore: UserPreferencesStore = InMemoryUserPreferencesStore(),
        ): ViewModelProvider.Factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T {
                return WatchlistViewModel(
                    authRepository = authRepository,
                    watchlistRepository = watchlistRepository,
                    catalogSearchRepository = catalogSearchRepository,
                    userPreferencesStore = userPreferencesStore,
                ) as T
            }
        }
    }
}
