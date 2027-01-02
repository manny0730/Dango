package com.manny0730.dango.ui.watchlist

import android.content.res.Configuration
import androidx.compose.foundation.interaction.DragInteraction
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.CloudQueue
import androidx.compose.material.icons.rounded.PlayCircleOutline
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.SwapVert
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.manny0730.dango.R
import com.manny0730.dango.core.database.MediaTypeKind
import com.manny0730.dango.core.database.ProviderAnimeEntryEntity
import com.manny0730.dango.core.database.UnifiedWatchStatus
import com.manny0730.dango.core.security.AuthProvider
import com.manny0730.dango.data.list.LinkedProviderPart
import com.manny0730.dango.data.list.ReconciledWatchlistItem
import com.manny0730.dango.data.list.WatchlistDisplayHelpers
import com.manny0730.dango.data.list.WatchlistMode
import com.manny0730.dango.data.list.WatchlistSortOption
import com.manny0730.dango.ui.components.TransientStatusBar
import com.manny0730.dango.ui.components.providerDisplayName
import com.manny0730.dango.ui.theme.DangoTheme
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged

private sealed interface WatchlistFeedEntry {
    val stableKey: String
    val contentType: String

    data class MediaRow(
        val item: ReconciledWatchlistItem,
    ) : WatchlistFeedEntry {
        override val stableKey: String = item.groupId
        override val contentType: String =
            if (item.mismatch != null) "mismatched_row" else "standard_row"
    }

    data class TombstoneRow(
        val tombstone: ListTombstoneUi,
    ) : WatchlistFeedEntry {
        override val stableKey: String = tombstone.id
        override val contentType: String = "tombstone_row"
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WatchlistScreen(
    uiState: MediaListUiState,
    statusNotice: TransientStatusNotice?,
    onDismissStatusNotice: () -> Unit,
    onSearchQueryChange: (String) -> Unit,
    onSelectSort: (WatchlistSortOption) -> Unit,
    onPullToRefresh: () -> Unit,
    onRetrySync: () -> Unit,
    onIncrementEpisode: (ReconciledWatchlistItem) -> Unit,
    onUndoInline: (String) -> Unit,
    onUndoTombstone: (String) -> Unit,
    onDismissTombstone: (String) -> Unit,
    onDismissAllTombstones: () -> Unit,
    onQuickMoveStatus: (ReconciledWatchlistItem, UnifiedWatchStatus) -> Unit,
    onOpenQuickEdit: (String) -> Unit,
    onOpenOverview: (ReconciledWatchlistItem) -> Unit,
    onDeleteEntry: (ReconciledWatchlistItem) -> Unit,
    onOpenSplitCourSheet: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    var revealedGroupId by remember(uiState.mediaTypeKind) { mutableStateOf<String?>(null) }
    var quickActionItem by remember(uiState.mediaTypeKind) { mutableStateOf<ReconciledWatchlistItem?>(null) }
    var confirmRemoveItem by remember(uiState.mediaTypeKind) { mutableStateOf<ReconciledWatchlistItem?>(null) }

    // Keep clock ticking once per minute while mounted so airing countdowns and `Next to air`
    // sorting stay fresh and stale airings drop automatically once passed.
    val nowEpochSec by produceState(initialValue = System.currentTimeMillis() / 1000L) {
        while (true) {
            delay(60_000L)
            value = System.currentTimeMillis() / 1000L
        }
    }

    // Close any open card swipe tray immediately on category switches.
    LaunchedEffect(uiState.selectedStatus, uiState.isShowingAll) {
        revealedGroupId = null
    }

    val effectiveSort = uiState.effectiveSortOption
    val availableSortOptions = remember(uiState.mode, uiState.mediaTypeKind) {
        WatchlistDisplayHelpers.availableSortOptions(uiState.mode, uiState.mediaTypeKind)
    }

    val activeItems = remember(
        uiState.allItems,
        uiState.selectedStatus,
        uiState.isShowingAll,
        uiState.searchQuery,
        effectiveSort,
        nowEpochSec,
    ) {
        uiState.activeFilteredItems(nowEpochSec)
    }

    val categoryKey = uiState.activeCategoryKey
    val visibleTombstones = remember(uiState.tombstones, categoryKey) {
        uiState.tombstones.filter { it.categoryKey == categoryKey }
    }

    val emptyCategoryLabel = if (uiState.isShowingAll) {
        stringResource(R.string.status_all)
    } else {
        WatchlistDisplayHelpers.statusDisplayLabel(
            status = uiState.selectedStatus,
            mode = uiState.mode,
            mediaTypeKind = uiState.mediaTypeKind,
        )
    }

    Column(modifier = modifier.fillMaxSize()) {
        // Compact utility bar: cached search filter + Sort menu.
        WatchlistUtilityBar(
            mediaTypeKind = uiState.mediaTypeKind,
            searchQuery = uiState.searchQuery,
            sortOption = effectiveSort,
            availableSortOptions = availableSortOptions,
            onSearchQueryChange = onSearchQueryChange,
            onSelectSort = onSelectSort,
        )

        if (uiState.isSyncing && !uiState.isRefreshing) {
            LinearProgressIndicator(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(2.dp),
            )
        }

        TransientStatusBar(
            notice = statusNotice,
            onDismiss = onDismissStatusNotice,
        )

        val showInlineStrip = (uiState.syncError != null || uiState.pendingMutationCount > 0) &&
            (uiState.allItems.isNotEmpty() || uiState.syncError == null)
        if (showInlineStrip) {
            SyncStatusStrip(
                syncError = uiState.syncError,
                pendingCount = uiState.pendingMutationCount,
                onRetry = onRetrySync,
            )
        }

        PullToRefreshBox(
            isRefreshing = uiState.isRefreshing,
            onRefresh = onPullToRefresh,
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
        ) {
            when {
                uiState.isInitialLoading && uiState.allItems.isEmpty() -> {
                    WatchlistSkeletonList()
                }

                uiState.allItems.isEmpty() && visibleTombstones.isEmpty() && uiState.syncError != null -> {
                    WatchlistErrorEmptyState(
                        error = uiState.syncError,
                        onRetry = onRetrySync,
                    )
                }

                else -> {
                    WatchlistPageContent(
                        categoryKey = categoryKey,
                        items = activeItems,
                        inlineUndos = uiState.inlineUndos,
                        tombstones = visibleTombstones,
                        emptyLabel = emptyCategoryLabel,
                        searchQuery = uiState.searchQuery,
                        mode = uiState.mode,
                        nowEpochSec = nowEpochSec,
                        revealedGroupId = revealedGroupId,
                        onRevealChange = { groupId, open ->
                            revealedGroupId = if (open) groupId else null
                        },
                        onSwipeStart = { groupId ->
                            if (revealedGroupId != null && revealedGroupId != groupId) {
                                revealedGroupId = null
                            }
                        },
                        onRowClick = onOpenQuickEdit,
                        onLongClick = { item -> quickActionItem = item },
                        onOpenOverview = onOpenOverview,
                        onIncrementEpisode = onIncrementEpisode,
                        onUndoInline = onUndoInline,
                        onUndoTombstone = onUndoTombstone,
                        onDismissTombstone = onDismissTombstone,
                        onDismissAllTombstones = onDismissAllTombstones,
                        onMismatchClick = onOpenSplitCourSheet,
                        onMoveActionClick = { item -> quickActionItem = item },
                        onRemoveActionClick = { item -> confirmRemoveItem = item },
                        onRefresh = onPullToRefresh,
                    )
                }
            }
        }
    }

    val activeQuickActionItem = quickActionItem
    if (activeQuickActionItem != null) {
        RowQuickActionSheet(
            item = activeQuickActionItem,
            mode = uiState.mode,
            onDismiss = { quickActionItem = null },
            onMoveStatus = { targetStatus ->
                quickActionItem = null
                onQuickMoveStatus(activeQuickActionItem, targetStatus)
            },
            onRequestRemove = {
                quickActionItem = null
                confirmRemoveItem = activeQuickActionItem
            },
        )
    }

    val pendingRemoveItem = confirmRemoveItem
    if (pendingRemoveItem != null) {
        RemoveEntryConfirmDialog(
            item = pendingRemoveItem,
            onDismiss = { confirmRemoveItem = null },
            onConfirmRemove = {
                confirmRemoveItem = null
                onDeleteEntry(pendingRemoveItem)
            },
        )
    }
}

@Composable
private fun WatchlistUtilityBar(
    mediaTypeKind: MediaTypeKind,
    searchQuery: String,
    sortOption: WatchlistSortOption,
    availableSortOptions: List<WatchlistSortOption>,
    onSearchQueryChange: (String) -> Unit,
    onSelectSort: (WatchlistSortOption) -> Unit,
) {
    var sortMenuExpanded by remember { mutableStateOf(false) }
    val placeholderRes = if (mediaTypeKind == MediaTypeKind.MANGA) {
        R.string.watchlist_filter_manga_placeholder
    } else {
        R.string.watchlist_filter_anime_placeholder
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 16.dp, end = 6.dp, top = 2.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Box(
            modifier = Modifier
                .weight(1f)
                .heightIn(min = 48.dp),
            contentAlignment = Alignment.CenterStart,
        ) {
            Surface(
                shape = CircleShape,
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(38.dp),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(
                            start = 12.dp,
                            end = if (searchQuery.isNotEmpty()) 44.dp else 12.dp,
                        ),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Search,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp),
                    )
                    Box(
                        modifier = Modifier.weight(1f),
                        contentAlignment = Alignment.CenterStart,
                    ) {
                        if (searchQuery.isEmpty()) {
                            Text(
                                text = stringResource(placeholderRes),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                            )
                        }
                        BasicTextField(
                            value = searchQuery,
                            onValueChange = onSearchQueryChange,
                            singleLine = true,
                            textStyle = MaterialTheme.typography.bodyMedium.copy(
                                color = MaterialTheme.colorScheme.onSurface,
                            ),
                            cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
            }
            if (searchQuery.isNotEmpty()) {
                IconButton(
                    onClick = { onSearchQueryChange("") },
                    modifier = Modifier
                        .align(Alignment.CenterEnd)
                        .size(48.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = stringResource(R.string.watchlist_clear_search_cd),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(16.dp),
                    )
                }
            }
        }

        Box {
            IconButton(
                onClick = { sortMenuExpanded = true },
                modifier = Modifier.size(48.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.SwapVert,
                    contentDescription = stringResource(R.string.watchlist_sort_cd),
                    tint = if (sortOption != WatchlistSortOption.LAST_UPDATED) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                    modifier = Modifier.size(22.dp),
                )
            }
            DropdownMenu(
                expanded = sortMenuExpanded,
                onDismissRequest = { sortMenuExpanded = false },
            ) {
                availableSortOptions.forEach { option ->
                    DropdownMenuItem(
                        text = { Text(text = sortOptionLabel(option)) },
                        trailingIcon = if (option == sortOption) {
                            {
                                Icon(
                                    imageVector = Icons.Rounded.Check,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                        } else {
                            null
                        },
                        onClick = {
                            sortMenuExpanded = false
                            onSelectSort(option)
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun WatchlistPageContent(
    categoryKey: String,
    items: List<ReconciledWatchlistItem>,
    inlineUndos: Map<String, InlineUndoState>,
    tombstones: List<ListTombstoneUi>,
    emptyLabel: String,
    searchQuery: String,
    mode: WatchlistMode?,
    nowEpochSec: Long,
    revealedGroupId: String?,
    onRevealChange: (groupId: String, open: Boolean) -> Unit,
    onSwipeStart: (groupId: String) -> Unit,
    onRowClick: (String) -> Unit,
    onLongClick: (ReconciledWatchlistItem) -> Unit,
    onOpenOverview: (ReconciledWatchlistItem) -> Unit,
    onIncrementEpisode: (ReconciledWatchlistItem) -> Unit,
    onUndoInline: (String) -> Unit,
    onUndoTombstone: (String) -> Unit,
    onDismissTombstone: (String) -> Unit,
    onDismissAllTombstones: () -> Unit,
    onMismatchClick: (String) -> Unit,
    onMoveActionClick: (ReconciledWatchlistItem) -> Unit,
    onRemoveActionClick: (ReconciledWatchlistItem) -> Unit,
    onRefresh: () -> Unit,
) {
    val feedEntries = remember(items, tombstones) {
        val merged = ArrayList<WatchlistFeedEntry>(items.size + tombstones.size)
        items.forEach { merged.add(WatchlistFeedEntry.MediaRow(it)) }
        val activeGroupIds = items.mapTo(HashSet(items.size)) { it.groupId }
        tombstones
            .filter { it.groupId !in activeGroupIds }
            .sortedBy { it.insertIndex }
            .forEach { tombstone ->
                val targetIndex = tombstone.insertIndex.coerceIn(0, merged.size)
                merged.add(targetIndex, WatchlistFeedEntry.TombstoneRow(tombstone))
            }
        merged
    }

    if (feedEntries.isEmpty()) {
        WatchlistEmptyState(
            emptyLabel = emptyLabel,
            searchQuery = searchQuery,
            onRefresh = onRefresh,
        )
        return
    }

    val listState = rememberLazyListState()
    val latestRevealedGroupId by rememberUpdatedState(revealedGroupId)
    val latestHasTombstones by rememberUpdatedState(tombstones.isNotEmpty())
    val latestOnRevealChange by rememberUpdatedState(onRevealChange)
    val latestOnDismissAllTombstones by rememberUpdatedState(onDismissAllTombstones)

    LaunchedEffect(categoryKey) {
        if (listState.firstVisibleItemIndex != 0 || listState.firstVisibleItemScrollOffset != 0) {
            listState.scrollToItem(0)
        }
    }

    // Close open swipe trays and dismiss tombstones immediately on actual user drag scrolling.
    LaunchedEffect(listState) {
        listState.interactionSource.interactions.collect { interaction ->
            if (interaction is DragInteraction.Start) {
                latestRevealedGroupId?.let { openId ->
                    latestOnRevealChange(openId, false)
                }
                if (latestHasTombstones) {
                    latestOnDismissAllTombstones()
                }
            }
        }
    }

    LaunchedEffect(listState.isScrollInProgress) {
        if (listState.isScrollInProgress && revealedGroupId != null) {
            onRevealChange(revealedGroupId, false)
        }
    }

    // Dismiss tombstones on real false -> true scroll transitions (e.g. fling/wheel) only after
    // the card-to-tombstone height shrink has finished settling across two layout frames.
    val tombstoneSignature = remember(tombstones) {
        tombstones.joinToString("|") { it.id }
    }
    LaunchedEffect(listState, tombstoneSignature) {
        if (tombstoneSignature.isEmpty()) return@LaunchedEffect
        withFrameNanos { }
        withFrameNanos { }
        var wasScrolling = listState.isScrollInProgress
        snapshotFlow { listState.isScrollInProgress }
            .distinctUntilChanged()
            .collect { isScrolling ->
                if (!wasScrolling && isScrolling) {
                    latestOnDismissAllTombstones()
                }
                wasScrolling = isScrolling
            }
    }

    LazyColumn(
        state = listState,
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(
            start = 16.dp,
            top = 6.dp,
            end = 16.dp,
            bottom = 24.dp,
        ),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        items(
            items = feedEntries,
            key = { it.stableKey },
            contentType = { it.contentType },
        ) { entry ->
            when (entry) {
                is WatchlistFeedEntry.MediaRow -> {
                    val item = entry.item
                    SwipeableWatchlistRow(
                        item = item,
                        mode = mode,
                        nowEpochSec = nowEpochSec,
                        isRevealed = revealedGroupId == item.groupId,
                        hasInlineUndo = item.groupId in inlineUndos,
                        onRevealChange = { open -> onRevealChange(item.groupId, open) },
                        onSwipeStart = { onSwipeStart(item.groupId) },
                        onRowClick = { onRowClick(item.groupId) },
                        onLongClick = { onLongClick(item) },
                        onOpenOverview = { onOpenOverview(item) },
                        onIncrementClick = { onIncrementEpisode(item) },
                        onUndoClick = { onUndoInline(item.groupId) },
                        onMismatchClick = { onMismatchClick(item.groupId) },
                        onMoveActionClick = { onMoveActionClick(item) },
                        onRemoveActionClick = { onRemoveActionClick(item) },
                        modifier = Modifier.animateItem(),
                    )
                }

                is WatchlistFeedEntry.TombstoneRow -> {
                    WatchlistTombstoneRow(
                        tombstone = entry.tombstone,
                        onUndo = { onUndoTombstone(entry.tombstone.id) },
                        onDismiss = { onDismissTombstone(entry.tombstone.id) },
                        modifier = Modifier.animateItem(),
                    )
                }
            }
        }
    }
}

@Composable
private fun sortOptionLabel(option: WatchlistSortOption): String = when (option) {
    WatchlistSortOption.LAST_UPDATED -> stringResource(R.string.watchlist_sort_last_updated)
    WatchlistSortOption.NEXT_TO_AIR -> stringResource(R.string.watchlist_sort_next_to_air)
    WatchlistSortOption.TITLE -> stringResource(R.string.watchlist_sort_title)
    WatchlistSortOption.SCORE -> stringResource(R.string.watchlist_sort_score)
    WatchlistSortOption.PROGRESS -> stringResource(R.string.watchlist_sort_progress)
}

@Composable
private fun SyncStatusStrip(
    syncError: WatchlistSyncErrorUi?,
    pendingCount: Int,
    onRetry: () -> Unit,
) {
    val message = when {
        syncError != null -> syncErrorText(syncError)
        pendingCount > 0 -> stringResource(R.string.watchlist_pending_queue_strip, pendingCount)
        else -> return
    }

    Surface(
        color = MaterialTheme.colorScheme.surfaceContainer,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 16.dp, end = 8.dp, top = 2.dp, bottom = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Icon(
                imageVector = if (syncError is WatchlistSyncErrorUi.Offline) {
                    Icons.Rounded.CloudOff
                } else {
                    Icons.Rounded.CloudQueue
                },
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(16.dp),
            )
            Text(
                text = message,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f),
            )
            TextButton(onClick = onRetry) {
                Text(text = stringResource(R.string.action_retry))
            }
        }
    }
}

@Composable
private fun WatchlistSkeletonList() {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        repeat(6) {
            WatchlistRowSkeleton()
        }
    }
}

@Composable
private fun WatchlistEmptyState(
    emptyLabel: String,
    searchQuery: String,
    onRefresh: () -> Unit,
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 24.dp, vertical = 32.dp),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Icon(
                imageVector = Icons.Rounded.PlayCircleOutline,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(34.dp),
            )
            val trimmed = searchQuery.trim()
            Text(
                text = if (trimmed.isNotEmpty()) {
                    stringResource(R.string.watchlist_no_search_matches, trimmed)
                } else {
                    stringResource(R.string.watchlist_empty_status, emptyLabel)
                },
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
                textAlign = TextAlign.Center,
            )
            if (trimmed.isEmpty()) {
                FilledTonalButton(
                    onClick = onRefresh,
                    contentPadding = PaddingValues(horizontal = 18.dp, vertical = 8.dp),
                ) {
                    Text(text = stringResource(R.string.action_refresh))
                }
            }
        }
    }
}

@Composable
private fun WatchlistErrorEmptyState(
    error: WatchlistSyncErrorUi,
    onRetry: () -> Unit,
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 24.dp, vertical = 32.dp),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Icon(
                imageVector = Icons.Rounded.CloudOff,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(34.dp),
            )
            Text(
                text = syncErrorText(error),
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurface,
                textAlign = TextAlign.Center,
            )
            Spacer(modifier = Modifier.height(4.dp))
            FilledTonalButton(
                onClick = onRetry,
                contentPadding = PaddingValues(horizontal = 18.dp, vertical = 8.dp),
            ) {
                Text(text = stringResource(R.string.action_retry))
            }
        }
    }
}

@Composable
private fun syncErrorText(error: WatchlistSyncErrorUi): String = when (error) {
    is WatchlistSyncErrorUi.RateLimited -> stringResource(
        R.string.watchlist_error_rate_limited,
        providerDisplayName(error.provider),
        error.retryAfterSeconds,
    )

    is WatchlistSyncErrorUi.AuthExpired -> stringResource(
        R.string.watchlist_error_auth_expired,
        providerDisplayName(error.provider),
    )

    is WatchlistSyncErrorUi.PartialFailure -> {
        val names = error.failedProviders.joinToString(" & ") {
            if (it == AuthProvider.MAL) "MAL" else "AniList"
        }
        if (error.retryAfterSeconds != null) {
            stringResource(R.string.watchlist_error_partial_rate_limit, names, error.retryAfterSeconds)
        } else {
            stringResource(R.string.watchlist_error_partial, names)
        }
    }

    WatchlistSyncErrorUi.Offline -> stringResource(R.string.watchlist_error_offline)
}

@Preview(name = "Watchlist Light", showBackground = true, showSystemUi = true)
@Preview(
    name = "Watchlist Dark",
    showBackground = true,
    showSystemUi = true,
    uiMode = Configuration.UI_MODE_NIGHT_YES,
)
@Composable
private fun WatchlistScreenPreview() {
    val sampleEntry = ProviderAnimeEntryEntity(
        provider = AuthProvider.MAL,
        mediaTypeKind = MediaTypeKind.ANIME,
        providerMediaId = 52991L,
        idMal = 52991L,
        titleRomaji = "Sousou no Frieren",
        titleEnglish = "Frieren: Beyond Journey's End",
        totalEpisodes = 28,
        mediaType = "TV",
        userStatus = UnifiedWatchStatus.WATCHING,
        progress = 14,
        scoreRaw = 9.0,
        scoreNormalized10 = 9.0,
    )
    val items = listOf(
        ReconciledWatchlistItem(
            groupId = "auto:ANIME:mal:52991",
            mediaTypeKind = MediaTypeKind.ANIME,
            displayTitle = "Frieren: Beyond Journey's End",
            coverUrl = null,
            mediaFormat = "TV",
            effectiveStatus = UnifiedWatchStatus.WATCHING,
            effectiveProgress = 14,
            effectiveTotalEpisodes = 28,
            effectiveScoreNormalized10 = 9.0,
            effectiveIsRewatching = false,
            updatedAtEpochSec = 100L,
            primaryDisplayProvider = AuthProvider.ANILIST,
            malParts = listOf(LinkedProviderPart(sampleEntry)),
            anilistParts = listOf(LinkedProviderPart(sampleEntry.copy(provider = AuthProvider.ANILIST))),
            mismatch = null,
            isManualOverride = false,
            isExplicitlyUnlinked = false,
            hasPendingSync = false,
            singleSourceProvider = null,
        ),
    )
    DangoTheme(dynamicColor = false) {
        Surface(color = MaterialTheme.colorScheme.surface) {
            WatchlistScreen(
                uiState = MediaListUiState(
                    mediaTypeKind = MediaTypeKind.ANIME,
                    mode = WatchlistMode.MERGED,
                    isInitialLoading = false,
                    allItems = items,
                ),
                statusNotice = null,
                onDismissStatusNotice = {},
                onSearchQueryChange = {},
                onSelectSort = {},
                onPullToRefresh = {},
                onRetrySync = {},
                onIncrementEpisode = {},
                onUndoInline = {},
                onUndoTombstone = {},
                onDismissTombstone = {},
                onDismissAllTombstones = {},
                onQuickMoveStatus = { _, _ -> },
                onOpenQuickEdit = {},
                onOpenOverview = {},
                onDeleteEntry = {},
                onOpenSplitCourSheet = {},
            )
        }
    }
}
