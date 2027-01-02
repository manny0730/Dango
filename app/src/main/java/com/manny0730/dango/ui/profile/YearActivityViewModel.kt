package com.manny0730.dango.ui.profile

import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.manny0730.dango.core.database.MediaTypeKind
import com.manny0730.dango.data.catalog.CatalogSearchRepository
import com.manny0730.dango.data.catalog.MediaDetailResult
import com.manny0730.dango.data.catalog.MediaOverviewDetail
import com.manny0730.dango.data.list.WatchlistDisplayHelpers
import com.manny0730.dango.data.list.WatchlistMode
import com.manny0730.dango.data.list.WatchlistRepository
import com.manny0730.dango.data.profile.ProfileLens
import com.manny0730.dango.data.profile.YearActivityEntry
import com.manny0730.dango.data.profile.YearActivityExtractor
import com.manny0730.dango.data.profile.YearActivityMediaFilter
import com.manny0730.dango.data.profile.YearActivityStatusFilter
import com.manny0730.dango.data.profile.YearToDateSummary
import java.time.Clock
import java.time.LocalDate
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

@Immutable
data class WatchMemoryPopupState(
    val entry: YearActivityEntry,
    val broadcastSeasonLabel: String? = null,
) {
    val isBroadcastSeason: Boolean
        get() = !broadcastSeasonLabel.isNullOrBlank()

    val seasonDisplayValue: String?
        get() = broadcastSeasonLabel ?: entry.watchedSeason?.displayLabel
}

@Immutable
data class YearActivityUiState(
    val year: Int = LocalDate.now().year,
    val lens: ProfileLens = ProfileLens.MERGED,
    val allEntries: List<YearActivityEntry> = emptyList(),
    val summary: YearToDateSummary = YearToDateSummary(year = LocalDate.now().year),
    val statusFilter: YearActivityStatusFilter = YearActivityStatusFilter.ALL,
    val mediaFilter: YearActivityMediaFilter = YearActivityMediaFilter.ALL,
    val selectedMemory: WatchMemoryPopupState? = null,
) {
    val hasAnime: Boolean
        get() = allEntries.any { it.mediaTypeKind == MediaTypeKind.ANIME }

    val hasManga: Boolean
        get() = allEntries.any { it.mediaTypeKind == MediaTypeKind.MANGA }

    val hasBothMediaKinds: Boolean
        get() = hasAnime && hasManga

    val effectiveMediaFilter: YearActivityMediaFilter
        get() = if (hasBothMediaKinds) mediaFilter else YearActivityMediaFilter.ALL

    val visibleEntries: List<YearActivityEntry>
        get() = YearActivityExtractor.filter(
            entries = allEntries,
            statusFilter = statusFilter,
            mediaFilter = effectiveMediaFilter,
        )
}

@OptIn(ExperimentalCoroutinesApi::class)
class YearActivityViewModel(
    private val watchlistRepository: WatchlistRepository,
    private val catalogSearchRepository: CatalogSearchRepository,
    private val clock: Clock = Clock.systemDefaultZone(),
) : ViewModel() {

    private data class RouteTarget(
        val year: Int,
        val lens: ProfileLens,
    )

    private val initialYear = LocalDate.now(clock).year
    private val routeTarget = MutableStateFlow(
        RouteTarget(year = initialYear, lens = ProfileLens.MERGED),
    )

    private val _uiState = MutableStateFlow(
        YearActivityUiState(
            year = initialYear,
            lens = ProfileLens.MERGED,
            summary = YearToDateSummary(year = initialYear),
        ),
    )
    val uiState: StateFlow<YearActivityUiState> = _uiState.asStateFlow()

    private var broadcastSeasonJob: Job? = null

    init {
        viewModelScope.launch {
            routeTarget
                .flatMapLatest { target ->
                    val mode = lensToWatchlistMode(target.lens)
                    combine(
                        watchlistRepository.observeWatchlist(mode, MediaTypeKind.ANIME),
                        watchlistRepository.observeWatchlist(mode, MediaTypeKind.MANGA),
                    ) { anime, manga ->
                        val entries = YearActivityExtractor.extract(
                            animeItems = anime,
                            mangaItems = manga,
                            year = target.year,
                        )
                        Triple(
                            target,
                            entries,
                            YearActivityExtractor.summarize(entries, target.year),
                        )
                    }
                }
                .collect { (target, entries, summary) ->
                    _uiState.update { current ->
                        val hasBoth = entries.any { it.mediaTypeKind == MediaTypeKind.ANIME } &&
                            entries.any { it.mediaTypeKind == MediaTypeKind.MANGA }
                        val refreshedMemory = current.selectedMemory?.let { memory ->
                            val updatedEntry = entries.firstOrNull {
                                it.item.groupId == memory.entry.item.groupId
                            }
                            updatedEntry?.let { memory.copy(entry = it) }
                        }
                        current.copy(
                            year = target.year,
                            lens = target.lens,
                            allEntries = entries,
                            summary = summary,
                            mediaFilter = if (hasBoth) current.mediaFilter else YearActivityMediaFilter.ALL,
                            selectedMemory = refreshedMemory,
                        )
                    }
                }
        }
    }

    fun onRouteOpened(
        year: Int,
        lens: ProfileLens,
    ) {
        val next = RouteTarget(year = year, lens = lens)
        if (routeTarget.value != next) {
            broadcastSeasonJob?.cancel()
            broadcastSeasonJob = null
            _uiState.update { current ->
                current.copy(
                    year = year,
                    lens = lens,
                    statusFilter = YearActivityStatusFilter.ALL,
                    mediaFilter = YearActivityMediaFilter.ALL,
                    selectedMemory = null,
                )
            }
            routeTarget.value = next
        }
    }

    fun onSelectStatusFilter(filter: YearActivityStatusFilter) {
        _uiState.update { it.copy(statusFilter = filter) }
    }

    fun onSelectMediaFilter(filter: YearActivityMediaFilter) {
        _uiState.update { it.copy(mediaFilter = filter) }
    }

    fun onOpenMemory(entry: YearActivityEntry) {
        broadcastSeasonJob?.cancel()
        broadcastSeasonJob = null

        val mode = lensToWatchlistMode(routeTarget.value.lens)
        val cachedBroadcast = if (entry.mediaTypeKind == MediaTypeKind.ANIME) {
            formatBroadcastSeason(
                catalogSearchRepository.getCachedOverviewDetail(
                    item = entry.item,
                    mode = mode,
                ),
            )
        } else {
            null
        }

        _uiState.update { current ->
            current.copy(
                selectedMemory = WatchMemoryPopupState(
                    entry = entry,
                    broadcastSeasonLabel = cachedBroadcast,
                ),
            )
        }

        if (entry.mediaTypeKind == MediaTypeKind.ANIME && cachedBroadcast == null) {
            val targetGroupId = entry.item.groupId
            broadcastSeasonJob = viewModelScope.launch {
                val result = catalogSearchRepository.fetchOverviewDetail(
                    item = entry.item,
                    mode = mode,
                    forceRefresh = false,
                )
                val resolvedBroadcast = (result as? MediaDetailResult.Success)
                    ?.detail
                    ?.let(::formatBroadcastSeason)
                    ?: return@launch

                _uiState.update { current ->
                    val active = current.selectedMemory ?: return@update current
                    if (active.entry.item.groupId != targetGroupId) return@update current
                    current.copy(
                        selectedMemory = active.copy(broadcastSeasonLabel = resolvedBroadcast),
                    )
                }
            }
        }
    }

    fun onDismissMemory() {
        broadcastSeasonJob?.cancel()
        broadcastSeasonJob = null
        _uiState.update { it.copy(selectedMemory = null) }
    }

    private fun formatBroadcastSeason(detail: MediaOverviewDetail?): String? {
        if (detail == null) return null
        val season = detail.season?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        val year = detail.seasonYear?.takeIf { it in 1900..2100 } ?: return null
        return WatchlistDisplayHelpers.formatSeasonLabel(season = season, year = year)
    }

    private fun lensToWatchlistMode(lens: ProfileLens): WatchlistMode = when (lens) {
        ProfileLens.MERGED -> WatchlistMode.MERGED
        ProfileLens.MAL -> WatchlistMode.MAL_ONLY
        ProfileLens.ANILIST -> WatchlistMode.ANILIST_ONLY
    }

    companion object {
        fun factory(
            watchlistRepository: WatchlistRepository,
            catalogSearchRepository: CatalogSearchRepository,
        ): ViewModelProvider.Factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T {
                return YearActivityViewModel(
                    watchlistRepository = watchlistRepository,
                    catalogSearchRepository = catalogSearchRepository,
                ) as T
            }
        }
    }
}
