package com.manny0730.dango.ui.profile

import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.manny0730.dango.core.database.MediaTypeKind
import com.manny0730.dango.core.security.AuthProvider
import com.manny0730.dango.data.list.MutationDispatchResult
import com.manny0730.dango.data.list.ReconciledWatchlistItem
import com.manny0730.dango.data.list.SyncMismatchDetector
import com.manny0730.dango.data.list.SyncMismatchEntry
import com.manny0730.dango.data.list.WatchlistMode
import com.manny0730.dango.data.list.WatchlistRepository
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class SyncHealthMediaFilter {
    ALL,
    ANIME,
    MANGA,
}

@Immutable
data class SyncHealthUiState(
    val allMismatches: List<SyncMismatchEntry> = emptyList(),
    val selectedMediaFilter: SyncHealthMediaFilter = SyncHealthMediaFilter.ALL,
    val pendingMutationCount: Int = 0,
    val isRetryingPending: Boolean = false,
    val resolvingGroupIds: Set<String> = emptySet(),
) {
    val animeMismatchCount: Int
        get() = allMismatches.count { it.mediaTypeKind == MediaTypeKind.ANIME }

    val mangaMismatchCount: Int
        get() = allMismatches.count { it.mediaTypeKind == MediaTypeKind.MANGA }

    val showMediaFilter: Boolean
        get() = animeMismatchCount > 0 && mangaMismatchCount > 0

    val effectiveMediaFilter: SyncHealthMediaFilter
        get() = when (selectedMediaFilter) {
            SyncHealthMediaFilter.ANIME -> if (animeMismatchCount > 0) {
                SyncHealthMediaFilter.ANIME
            } else {
                SyncHealthMediaFilter.ALL
            }

            SyncHealthMediaFilter.MANGA -> if (mangaMismatchCount > 0) {
                SyncHealthMediaFilter.MANGA
            } else {
                SyncHealthMediaFilter.ALL
            }

            SyncHealthMediaFilter.ALL -> SyncHealthMediaFilter.ALL
        }

    val visibleMismatches: List<SyncMismatchEntry>
        get() = when (effectiveMediaFilter) {
            SyncHealthMediaFilter.ALL -> allMismatches
            SyncHealthMediaFilter.ANIME -> allMismatches.filter { it.mediaTypeKind == MediaTypeKind.ANIME }
            SyncHealthMediaFilter.MANGA -> allMismatches.filter { it.mediaTypeKind == MediaTypeKind.MANGA }
        }

    val isEverythingInSync: Boolean
        get() = allMismatches.isEmpty() && pendingMutationCount == 0
}

sealed interface SyncHealthEffect {
    data class StatusNotice(
        val message: String,
        val isError: Boolean = false,
    ) : SyncHealthEffect
}

class SyncHealthViewModel(
    private val watchlistRepository: WatchlistRepository,
) : ViewModel() {

    private val _uiState = MutableStateFlow(SyncHealthUiState())
    val uiState: StateFlow<SyncHealthUiState> = _uiState.asStateFlow()

    private val _effects = MutableSharedFlow<SyncHealthEffect>(extraBufferCapacity = 8)
    val effects: SharedFlow<SyncHealthEffect> = _effects.asSharedFlow()

    private var retryPendingJob: Job? = null

    init {
        viewModelScope.launch {
            combine(
                watchlistRepository.observeWatchlist(WatchlistMode.MERGED, MediaTypeKind.ANIME),
                watchlistRepository.observeWatchlist(WatchlistMode.MERGED, MediaTypeKind.MANGA),
                watchlistRepository.observePendingMutations(),
            ) { mergedAnime, mergedManga, pending ->
                val mismatches = SyncMismatchDetector.detectMismatches(
                    mergedAnime = mergedAnime,
                    mergedManga = mergedManga,
                )
                mismatches to pending.size
            }.collect { (mismatches, pendingCount) ->
                _uiState.update { current ->
                    val hasAnime = mismatches.any { it.mediaTypeKind == MediaTypeKind.ANIME }
                    val hasManga = mismatches.any { it.mediaTypeKind == MediaTypeKind.MANGA }
                    val sanitizedFilter = when (current.selectedMediaFilter) {
                        SyncHealthMediaFilter.ANIME -> if (hasAnime && hasManga) {
                            SyncHealthMediaFilter.ANIME
                        } else {
                            SyncHealthMediaFilter.ALL
                        }

                        SyncHealthMediaFilter.MANGA -> if (hasAnime && hasManga) {
                            SyncHealthMediaFilter.MANGA
                        } else {
                            SyncHealthMediaFilter.ALL
                        }

                        SyncHealthMediaFilter.ALL -> SyncHealthMediaFilter.ALL
                    }
                    current.copy(
                        allMismatches = mismatches,
                        selectedMediaFilter = sanitizedFilter,
                        pendingMutationCount = pendingCount,
                    )
                }
            }
        }
    }

    fun onSelectMediaFilter(filter: SyncHealthMediaFilter) {
        _uiState.update { it.copy(selectedMediaFilter = filter) }
    }

    fun onUseProvider(
        item: ReconciledWatchlistItem,
        sourceProvider: AuthProvider,
    ) {
        val groupId = item.groupId
        if (groupId in _uiState.value.resolvingGroupIds) return

        val latestItem = _uiState.value.allMismatches
            .firstOrNull { it.item.groupId == groupId }
            ?.item
            ?: item

        _uiState.update { it.copy(resolvingGroupIds = it.resolvingGroupIds + groupId) }

        viewModelScope.launch {
            val dispatchResult = try {
                watchlistRepository.resolveDivergence(
                    item = latestItem,
                    sourceProvider = sourceProvider,
                ).second
            } finally {
                _uiState.update { it.copy(resolvingGroupIds = it.resolvingGroupIds - groupId) }
            }

            val providerLabel = if (sourceProvider == AuthProvider.MAL) "MAL" else "AniList"
            val (message, isError) = when (dispatchResult) {
                MutationDispatchResult.Synced -> "Synced to $providerLabel" to false
                is MutationDispatchResult.PartiallyQueued -> {
                    val queuedNames = dispatchResult.queuedProviders.joinToString("/") {
                        if (it == AuthProvider.MAL) "MAL" else "AL"
                    }
                    val suffix = dispatchResult.retryAfterSeconds?.let { " (${it}s)" }.orEmpty()
                    "Synced to $providerLabel · $queuedNames queued$suffix" to true
                }

                is MutationDispatchResult.QueuedOffline -> {
                    val suffix = dispatchResult.retryAfterSeconds?.let { " (${it}s)" }.orEmpty()
                    "Saved locally · sync queued$suffix" to true
                }
            }
            _effects.emit(SyncHealthEffect.StatusNotice(message = message, isError = isError))
        }
    }

    fun onRetryPendingSync() {
        if (retryPendingJob?.isActive == true) return
        retryPendingJob = viewModelScope.launch {
            _uiState.update { it.copy(isRetryingPending = true) }
            val outcome = try {
                watchlistRepository.flushPendingMutations()
            } finally {
                _uiState.update { it.copy(isRetryingPending = false) }
            }

            val (message, isError) = when {
                outcome.remainingCount == 0 -> "Pending updates synced" to false
                outcome.retryAfterSeconds != null -> {
                    "${outcome.remainingCount} pending · retry in ${outcome.retryAfterSeconds}s" to true
                }

                else -> "${outcome.remainingCount} update(s) still queued" to true
            }
            _effects.emit(SyncHealthEffect.StatusNotice(message = message, isError = isError))
        }
    }

    companion object {
        fun factory(
            watchlistRepository: WatchlistRepository,
        ): ViewModelProvider.Factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T {
                return SyncHealthViewModel(watchlistRepository = watchlistRepository) as T
            }
        }
    }
}
