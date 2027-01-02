package com.manny0730.dango.ui.discover

import android.content.res.Configuration
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.Explore
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import coil3.request.crossfade
import coil3.size.Size
import com.manny0730.dango.R
import com.manny0730.dango.core.database.MediaTypeKind
import com.manny0730.dango.core.database.UnifiedWatchStatus
import com.manny0730.dango.core.preferences.TitleLanguagePreference
import com.manny0730.dango.core.security.AuthProvider
import com.manny0730.dango.data.catalog.AnimeSeason
import com.manny0730.dango.data.catalog.CatalogMediaItem
import com.manny0730.dango.data.catalog.DiscoverShelf
import com.manny0730.dango.data.catalog.DiscoverShelfKind
import com.manny0730.dango.data.catalog.MediaSeasonWindow
import com.manny0730.dango.data.list.WatchlistDisplayHelpers
import com.manny0730.dango.data.list.WatchlistMode
import com.manny0730.dango.ui.components.ShimmerBox
import com.manny0730.dango.ui.components.TransientStatusBar
import com.manny0730.dango.ui.components.providerDisplayName
import com.manny0730.dango.ui.theme.DangoTheme
import com.manny0730.dango.ui.watchlist.AnimePosterThumbnail
import com.manny0730.dango.ui.watchlist.CatalogErrorUi
import com.manny0730.dango.ui.watchlist.TransientStatusNotice
import com.manny0730.dango.ui.watchlist.WatchlistRowSkeleton
import com.manny0730.dango.ui.watchlist.formatScoreDisplay

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DiscoverScreen(
    uiState: DiscoverUiState,
    statusNotice: TransientStatusNotice?,
    onDismissStatusNotice: () -> Unit,
    onActivated: () -> Unit,
    onSelectMediaKind: (MediaTypeKind) -> Unit,
    onSearchQueryChange: (MediaTypeKind, String) -> Unit,
    onRetrySearch: (MediaTypeKind) -> Unit,
    onPullToRefresh: (MediaTypeKind) -> Unit,
    onRetryBrowse: (MediaTypeKind) -> Unit,
    onOpenItemOverview: (CatalogMediaItem) -> Unit,
    onRequestAddItem: (CatalogMediaItem) -> Unit,
    onOpenTrackedQuickEdit: (CatalogMediaItem) -> Unit,
    modifier: Modifier = Modifier,
) {
    val activeKind = uiState.selectedMediaKind
    val tabState = uiState.stateFor(activeKind)
    val mode = uiState.mode
    val titleLanguage = uiState.titleLanguage

    LaunchedEffect(Unit) {
        onActivated()
    }

    Column(modifier = modifier.fillMaxSize()) {
        // Compact Anime | Manga switcher + live catalog search bar.
        DiscoverTopControls(
            selectedKind = activeKind,
            searchQuery = tabState.searchQuery,
            onSelectKind = onSelectMediaKind,
            onSearchQueryChange = { q -> onSearchQueryChange(activeKind, q) },
        )

        if ((tabState.isSearching && tabState.searchResults.isNotEmpty()) ||
            (tabState.isInitialBrowseLoading && tabState.browseShelves.isNotEmpty())
        ) {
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

        if (!tabState.isSearchMode && tabState.browseError != null && tabState.browseShelves.isNotEmpty()) {
            DiscoverInlineErrorStrip(
                error = tabState.browseError,
                onRetry = { onRetryBrowse(activeKind) },
            )
        }

        if (tabState.isSearchMode) {
            DiscoverSearchResultsContent(
                tabState = tabState,
                mode = mode,
                titleLanguage = titleLanguage,
                onRetrySearch = { onRetrySearch(activeKind) },
                onOpenOverview = onOpenItemOverview,
                onRequestAdd = onRequestAddItem,
                onOpenTrackedQuickEdit = onOpenTrackedQuickEdit,
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
            )
        } else {
            PullToRefreshBox(
                isRefreshing = tabState.isRefreshingBrowse,
                onRefresh = { onPullToRefresh(activeKind) },
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
            ) {
                when {
                    tabState.isInitialBrowseLoading && tabState.browseShelves.isEmpty() -> {
                        DiscoverBrowseSkeleton()
                    }

                    tabState.browseShelves.isEmpty() && tabState.browseError != null -> {
                        DiscoverBrowseErrorEmptyState(
                            error = tabState.browseError,
                            onRetry = { onRetryBrowse(activeKind) },
                        )
                    }

                    tabState.browseShelves.isEmpty() -> {
                        DiscoverEmptyBrowseState(
                            onRefresh = { onPullToRefresh(activeKind) },
                        )
                    }

                    else -> {
                        DiscoverBrowseShelvesContent(
                            kind = activeKind,
                            shelves = tabState.browseShelves,
                            mode = mode,
                            titleLanguage = titleLanguage,
                            onOpenOverview = onOpenItemOverview,
                            onRequestAdd = onRequestAddItem,
                            onOpenTrackedQuickEdit = onOpenTrackedQuickEdit,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun DiscoverTopControls(
    selectedKind: MediaTypeKind,
    searchQuery: String,
    onSelectKind: (MediaTypeKind) -> Unit,
    onSearchQueryChange: (String) -> Unit,
) {
    val haptics = LocalHapticFeedback.current
    val kinds = remember { listOf(MediaTypeKind.ANIME, MediaTypeKind.MANGA) }
    val placeholderRes = if (selectedKind == MediaTypeKind.MANGA) {
        R.string.discover_search_manga_placeholder
    } else {
        R.string.discover_search_anime_placeholder
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp)
            .padding(top = 2.dp, bottom = 4.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        // Compact 38.dp segmented control inside a 48.dp touch target.
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp),
            contentAlignment = Alignment.Center,
        ) {
            SingleChoiceSegmentedButtonRow(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(38.dp),
            ) {
                kinds.forEachIndexed { index, kind ->
                    val selected = kind == selectedKind
                    val label = stringResource(
                        if (kind == MediaTypeKind.ANIME) R.string.nav_anime else R.string.nav_manga,
                    )
                    SegmentedButton(
                        selected = selected,
                        onClick = {
                            if (!selected) {
                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onSelectKind(kind)
                            }
                        },
                        shape = SegmentedButtonDefaults.itemShape(
                            index = index,
                            count = kinds.size,
                        ),
                        icon = {},
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                        modifier = Modifier.height(38.dp),
                    ) {
                        Text(
                            text = label,
                            style = MaterialTheme.typography.labelLarge,
                            maxLines = 1,
                        )
                    }
                }
            }
        }

        // Sleek compact search bar matching WatchlistUtilityBar.
        Box(
            modifier = Modifier
                .fillMaxWidth()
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
                        contentDescription = stringResource(R.string.discover_clear_search_cd),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(16.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun DiscoverBrowseShelvesContent(
    kind: MediaTypeKind,
    shelves: List<DiscoverShelf>,
    mode: WatchlistMode?,
    titleLanguage: TitleLanguagePreference,
    onOpenOverview: (CatalogMediaItem) -> Unit,
    onRequestAdd: (CatalogMediaItem) -> Unit,
    onOpenTrackedQuickEdit: (CatalogMediaItem) -> Unit,
) {
    val listState = rememberLazyListState()

    LaunchedEffect(kind) {
        if (listState.firstVisibleItemIndex != 0 || listState.firstVisibleItemScrollOffset != 0) {
            listState.scrollToItem(0)
        }
    }

    LazyColumn(
        state = listState,
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(top = 8.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp),
    ) {
        items(
            items = shelves,
            key = { "${kind.name}_${it.kind.name}" },
            contentType = { "discover_shelf" },
        ) { shelf ->
            DiscoverShelfSection(
                shelf = shelf,
                mode = mode,
                titleLanguage = titleLanguage,
                onOpenOverview = onOpenOverview,
                onRequestAdd = onRequestAdd,
                onOpenTrackedQuickEdit = onOpenTrackedQuickEdit,
            )
        }
    }
}

@Composable
private fun DiscoverShelfSection(
    shelf: DiscoverShelf,
    mode: WatchlistMode?,
    titleLanguage: TitleLanguagePreference,
    onOpenOverview: (CatalogMediaItem) -> Unit,
    onRequestAdd: (CatalogMediaItem) -> Unit,
    onOpenTrackedQuickEdit: (CatalogMediaItem) -> Unit,
) {
    val title = shelfTitle(shelf)

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 16.dp),
        )

        if (shelf.items.isEmpty()) {
            Text(
                text = stringResource(R.string.discover_empty_browse),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 16.dp),
            )
        } else {
            LazyRow(
                contentPadding = PaddingValues(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                itemsIndexed(
                    items = shelf.items,
                    key = { _, item -> "${shelf.kind.name}:${item.provider.name}:${item.providerMediaId}" },
                    contentType = { _, _ -> "discover_poster_card" },
                ) { index, item ->
                    DiscoverPosterCard(
                        item = item,
                        mode = mode,
                        titleLanguage = titleLanguage,
                        rank = if (shelf.showRankBadges) index + 1 else null,
                        onCardClick = { onOpenOverview(item) },
                        onActionClick = {
                            if (item.isInUserList) {
                                onOpenTrackedQuickEdit(item)
                            } else {
                                onRequestAdd(item)
                            }
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun DiscoverPosterCard(
    item: CatalogMediaItem,
    mode: WatchlistMode?,
    titleLanguage: TitleLanguagePreference,
    rank: Int?,
    onCardClick: () -> Unit,
    onActionClick: () -> Unit,
) {
    val haptics = LocalHapticFeedback.current
    val displayTitle = remember(item, titleLanguage) { item.resolveTitle(titleLanguage) }
    val isManga = item.mediaTypeKind == MediaTypeKind.MANGA
    val unitLower = if (isManga) "ch" else "ep"

    val formatLabel = remember(item.mediaFormat, item.mediaTypeKind) {
        WatchlistDisplayHelpers.formatMediaTypeLabel(item.mediaFormat, item.mediaTypeKind)
    }
    val metadataLine = remember(formatLabel, item.totalUnits, item.meanScore10, unitLower) {
        buildList {
            formatLabel?.let(::add)
            item.totalUnits?.let { add("$it $unitLower") }
            item.meanScore10?.let { s -> formatScoreDisplay(s)?.let { add("★ $it") } }
        }.joinToString(" · ")
    }
    val trackedStatusLabel = remember(item.isInUserList, item.userListStatus, mode, item.mediaTypeKind) {
        if (item.isInUserList && item.userListStatus != null) {
            WatchlistDisplayHelpers.statusDisplayLabel(item.userListStatus, mode, item.mediaTypeKind)
        } else {
            null
        }
    }
    val actionCd = stringResource(
        if (item.isInUserList) R.string.discover_edit_tracked_cd else R.string.discover_add_item_cd,
        displayTitle,
    )

    Column(
        modifier = Modifier
            .width(126.dp)
            .clip(RoundedCornerShape(topStart = 12.dp, topEnd = 12.dp))
            .clickable(onClick = onCardClick),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(2f / 3f)
                .clip(RoundedCornerShape(12.dp)),
        ) {
            DiscoverShelfPosterImage(
                coverUrl = item.coverUrl,
                title = displayTitle,
                modifier = Modifier.fillMaxSize(),
            )

            if (rank != null) {
                // Subtle dark top gradient + crisp rank badge on TopStart so TopEnd remains clear
                // for the 48.dp + / ✓ touch target with guaranteed WCAG AA contrast over bright art.
                Box(
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .fillMaxWidth()
                        .height(42.dp)
                        .background(
                            Brush.verticalGradient(
                                colors = listOf(
                                    Color.Black.copy(alpha = 0.56f),
                                    Color.Transparent,
                                ),
                            ),
                        ),
                )
                Surface(
                    shape = RoundedCornerShape(6.dp),
                    color = Color.Black.copy(alpha = 0.76f),
                    contentColor = Color.White,
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(6.dp),
                ) {
                    Text(
                        text = stringResource(R.string.discover_rank_badge, rank),
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontWeight = FontWeight.Bold,
                            fontFeatureSettings = "tnum",
                        ),
                        maxLines = 1,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                    )
                }
            }

            // Compact 30.dp circular + / ✓ button centered inside a 48.dp minimum touch target.
            Box(
                contentAlignment = Alignment.TopEnd,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .size(48.dp)
                    .clickable {
                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                        onActionClick()
                    }
                    .semantics { contentDescription = actionCd }
                    .padding(6.dp),
            ) {
                Surface(
                    shape = CircleShape,
                    color = if (item.isInUserList) {
                        MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.94f)
                    } else {
                        MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.92f)
                    },
                    contentColor = if (item.isInUserList) {
                        MaterialTheme.colorScheme.onSecondaryContainer
                    } else {
                        MaterialTheme.colorScheme.primary
                    },
                    modifier = Modifier.size(30.dp),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = if (item.isInUserList) Icons.Rounded.Check else Icons.Rounded.Add,
                            contentDescription = null,
                            modifier = Modifier.size(17.dp),
                        )
                    }
                }
            }
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 2.dp, vertical = 2.dp)
                .semantics(mergeDescendants = true) {},
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = displayTitle,
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface,
                minLines = 2,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = metadataLine.ifEmpty { " " },
                style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                minLines = 1,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = if (metadataLine.isEmpty()) Modifier.clearAndSetSemantics {} else Modifier,
            )
            Text(
                text = trackedStatusLabel ?: " ",
                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Medium),
                color = if (item.userListStatus == UnifiedWatchStatus.COMPLETED) {
                    MaterialTheme.colorScheme.secondary
                } else {
                    MaterialTheme.colorScheme.primary
                },
                minLines = 1,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = if (trackedStatusLabel == null) Modifier.clearAndSetSemantics {} else Modifier,
            )
        }
    }
}

@Composable
private fun DiscoverShelfPosterImage(
    coverUrl: String?,
    title: String,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val density = LocalDensity.current
    val targetWidthPx = remember(density) { with(density) { 140.dp.roundToPx() } }
    val targetHeightPx = remember(density) { with(density) { 210.dp.roundToPx() } }

    Box(
        modifier = modifier.background(MaterialTheme.colorScheme.surfaceContainerHigh),
        contentAlignment = Alignment.Center,
    ) {
        if (!coverUrl.isNullOrBlank()) {
            val request = remember(coverUrl, targetWidthPx, targetHeightPx) {
                ImageRequest.Builder(context)
                    .data(coverUrl)
                    .size(Size(targetWidthPx, targetHeightPx))
                    .crossfade(false)
                    .build()
            }
            AsyncImage(
                model = request,
                contentDescription = title,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        }
    }
}

@Composable
private fun DiscoverSearchResultsContent(
    tabState: DiscoverMediaTabState,
    mode: WatchlistMode?,
    titleLanguage: TitleLanguagePreference,
    onRetrySearch: () -> Unit,
    onOpenOverview: (CatalogMediaItem) -> Unit,
    onRequestAdd: (CatalogMediaItem) -> Unit,
    onOpenTrackedQuickEdit: (CatalogMediaItem) -> Unit,
    modifier: Modifier = Modifier,
) {
    Box(modifier = modifier) {
        when {
            tabState.searchError == CatalogErrorUi.QueryTooShort -> {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 24.dp, vertical = 32.dp),
                    contentAlignment = Alignment.TopCenter,
                ) {
                    Text(
                        text = stringResource(R.string.link_sheet_mal_min_chars_hint),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                    )
                }
            }

            tabState.isSearching && tabState.searchResults.isEmpty() -> {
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

            tabState.searchError != null && tabState.searchResults.isEmpty() -> {
                DiscoverSearchErrorEmptyState(
                    error = tabState.searchError,
                    onRetry = onRetrySearch,
                )
            }

            tabState.hasSubmittedSearch && !tabState.isSearching && tabState.searchResults.isEmpty() -> {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 24.dp, vertical = 32.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = stringResource(
                            R.string.discover_no_search_results,
                            tabState.searchQuery.trim(),
                        ),
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                    )
                }
            }

            else -> {
                LazyColumn(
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
                        items = tabState.searchResults,
                        key = { "${it.provider.name}:${it.mediaTypeKind.name}:${it.providerMediaId}" },
                        contentType = { "discover_search_row" },
                    ) { item ->
                        DiscoverSearchResultRow(
                            item = item,
                            mode = mode,
                            titleLanguage = titleLanguage,
                            onRowClick = { onOpenOverview(item) },
                            onActionClick = {
                                if (item.isInUserList) {
                                    onOpenTrackedQuickEdit(item)
                                } else {
                                    onRequestAdd(item)
                                }
                            },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun DiscoverSearchResultRow(
    item: CatalogMediaItem,
    mode: WatchlistMode?,
    titleLanguage: TitleLanguagePreference,
    onRowClick: () -> Unit,
    onActionClick: () -> Unit,
) {
    val haptics = LocalHapticFeedback.current
    val displayTitle = remember(item, titleLanguage) { item.resolveTitle(titleLanguage) }
    val altTitle = remember(item, titleLanguage) { item.resolveAlternativeTitle(titleLanguage) }
    val isManga = item.mediaTypeKind == MediaTypeKind.MANGA
    val unitLower = if (isManga) "ch" else "ep"

    val formatLabel = remember(item.mediaFormat, item.mediaTypeKind) {
        WatchlistDisplayHelpers.formatMediaTypeLabel(item.mediaFormat, item.mediaTypeKind)
    }
    val seasonLabel = remember(item.season, item.seasonYear) {
        WatchlistDisplayHelpers.formatSeasonLabel(item.season, item.seasonYear)
    }
    val metadataLine = remember(formatLabel, seasonLabel, item.totalUnits, item.meanScore10, unitLower) {
        buildList {
            formatLabel?.let(::add)
            seasonLabel?.let(::add)
            item.totalUnits?.let { add("$it $unitLower") }
            item.meanScore10?.let { s -> formatScoreDisplay(s)?.let { add("★ $it") } }
        }.joinToString(" · ")
    }
    val trackedLabel = remember(item.isInUserList, item.userListStatus, mode, item.mediaTypeKind) {
        if (item.isInUserList && item.userListStatus != null) {
            WatchlistDisplayHelpers.statusDisplayLabel(item.userListStatus, mode, item.mediaTypeKind)
        } else {
            null
        }
    }
    val actionCd = stringResource(
        if (item.isInUserList) R.string.discover_edit_tracked_cd else R.string.discover_add_item_cd,
        displayTitle,
    )

    Surface(
        onClick = onRowClick,
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = Modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.medium),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(IntrinsicSize.Min),
        ) {
            AnimePosterThumbnail(
                coverUrl = item.coverUrl,
                title = displayTitle,
                flushToCardEdge = true,
                modifier = Modifier
                    .width(76.dp)
                    .aspectRatio(2f / 3f)
                    .fillMaxHeight(),
            )

            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .padding(start = 12.dp, top = 8.dp, end = 6.dp, bottom = 4.dp),
                verticalArrangement = Arrangement.SpaceBetween,
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(end = 6.dp)
                        .semantics(mergeDescendants = true) {},
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Text(
                        text = displayTitle,
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (altTitle != null) {
                        Text(
                            text = altTitle,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    if (metadataLine.isNotEmpty()) {
                        Text(
                            text = metadataLine,
                            style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    if (!item.synopsis.isNullOrBlank()) {
                        Text(
                            text = item.synopsis,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(top = 2.dp),
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.End,
                ) {
                    if (trackedLabel != null) {
                        Box(
                            contentAlignment = Alignment.CenterEnd,
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .widthIn(min = 48.dp)
                                .clip(MaterialTheme.shapes.small)
                                .clickable {
                                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                    onActionClick()
                                }
                                .semantics { contentDescription = actionCd }
                                .padding(horizontal = 6.dp),
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Check,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.secondary,
                                    modifier = Modifier.size(15.dp),
                                )
                                Text(
                                    text = trackedLabel,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.secondary,
                                    maxLines = 1,
                                )
                            }
                        }
                    } else {
                        Box(
                            contentAlignment = Alignment.CenterEnd,
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .widthIn(min = 48.dp)
                                .clip(MaterialTheme.shapes.small)
                                .clickable {
                                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                    onActionClick()
                                }
                                .semantics { contentDescription = actionCd }
                                .padding(horizontal = 4.dp),
                        ) {
                            Surface(
                                shape = CircleShape,
                                color = MaterialTheme.colorScheme.secondaryContainer,
                                contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                                modifier = Modifier.height(30.dp),
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(3.dp),
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Add,
                                        contentDescription = null,
                                        modifier = Modifier.size(15.dp),
                                    )
                                    Text(
                                        text = stringResource(R.string.discover_action_add),
                                        style = MaterialTheme.typography.labelMedium,
                                        maxLines = 1,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DiscoverBrowseSkeleton() {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(top = 8.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp),
    ) {
        repeat(3) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                ShimmerBox(
                    modifier = Modifier
                        .padding(horizontal = 16.dp)
                        .width(156.dp)
                        .height(20.dp),
                    shape = MaterialTheme.shapes.extraSmall,
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    repeat(3) {
                        Column(
                            modifier = Modifier.width(126.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            ShimmerBox(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .aspectRatio(2f / 3f),
                                shape = RoundedCornerShape(12.dp),
                            )
                            ShimmerBox(
                                modifier = Modifier
                                    .fillMaxWidth(0.86f)
                                    .height(14.dp),
                                shape = MaterialTheme.shapes.extraSmall,
                            )
                            ShimmerBox(
                                modifier = Modifier
                                    .fillMaxWidth(0.58f)
                                    .height(11.dp),
                                shape = MaterialTheme.shapes.extraSmall,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DiscoverInlineErrorStrip(
    error: DiscoverBrowseErrorUi,
    onRetry: () -> Unit,
) {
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
                imageVector = Icons.Rounded.CloudOff,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(16.dp),
            )
            Text(
                text = browseErrorMessage(error),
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
private fun DiscoverBrowseErrorEmptyState(
    error: DiscoverBrowseErrorUi,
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
                text = browseErrorMessage(error),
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
private fun DiscoverSearchErrorEmptyState(
    error: CatalogErrorUi,
    onRetry: () -> Unit,
) {
    val message = when (error) {
        is CatalogErrorUi.RateLimited -> stringResource(
            R.string.discover_error_rate_limited,
            providerDisplayName(error.provider),
            error.retryAfterSeconds,
        )

        is CatalogErrorUi.AuthExpired -> stringResource(
            R.string.discover_error_auth_expired,
            providerDisplayName(error.provider),
        )

        is CatalogErrorUi.Network -> stringResource(
            R.string.discover_error_generic,
            providerDisplayName(error.provider),
        )

        CatalogErrorUi.QueryTooShort -> stringResource(R.string.link_sheet_mal_min_chars_hint)
    }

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
                text = message,
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurface,
                textAlign = TextAlign.Center,
            )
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
private fun DiscoverEmptyBrowseState(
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
                imageVector = Icons.Rounded.Explore,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(34.dp),
            )
            Text(
                text = stringResource(R.string.discover_empty_browse),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
                textAlign = TextAlign.Center,
            )
            FilledTonalButton(
                onClick = onRefresh,
                contentPadding = PaddingValues(horizontal = 18.dp, vertical = 8.dp),
            ) {
                Text(text = stringResource(R.string.action_refresh))
            }
        }
    }
}

@Composable
private fun shelfTitle(shelf: DiscoverShelf): String = when (shelf.kind) {
    DiscoverShelfKind.CURRENT_SEASON -> {
        val label = shelf.seasonWindow?.displayLabel
        if (label != null) {
            stringResource(R.string.discover_shelf_current_season, label)
        } else {
            stringResource(R.string.discover_shelf_trending_now)
        }
    }

    DiscoverShelfKind.TRENDING_NOW -> stringResource(R.string.discover_shelf_trending_now)
    DiscoverShelfKind.TOP_10_AIRING -> stringResource(R.string.discover_shelf_top_10_airing)
    DiscoverShelfKind.TOP_10_UPCOMING -> stringResource(R.string.discover_shelf_top_10_upcoming)
    DiscoverShelfKind.TOP_10_RATED -> stringResource(R.string.discover_shelf_top_10_rated)
    DiscoverShelfKind.JUST_ADDED -> stringResource(R.string.discover_shelf_just_added)
    DiscoverShelfKind.POPULAR_RELEASING -> stringResource(R.string.discover_shelf_popular_releasing)
    DiscoverShelfKind.TOP_AIRING -> stringResource(R.string.discover_shelf_top_airing)
    DiscoverShelfKind.POPULAR_MANGA -> stringResource(R.string.discover_shelf_popular_manga)
    DiscoverShelfKind.TOP_RANKED -> stringResource(R.string.discover_shelf_top_ranked)
}

@Composable
private fun browseErrorMessage(error: DiscoverBrowseErrorUi): String = when (error) {
    is DiscoverBrowseErrorUi.RateLimited -> stringResource(
        R.string.discover_error_rate_limited,
        providerDisplayName(error.provider),
        error.retryAfterSeconds,
    )

    is DiscoverBrowseErrorUi.AuthExpired -> stringResource(
        R.string.discover_error_auth_expired,
        providerDisplayName(error.provider),
    )

    is DiscoverBrowseErrorUi.Offline -> stringResource(R.string.discover_error_offline)
}

@Preview(name = "Discover Browse Light", showBackground = true, showSystemUi = true)
@Preview(
    name = "Discover Browse Dark",
    showBackground = true,
    showSystemUi = true,
    uiMode = Configuration.UI_MODE_NIGHT_YES,
)
@Composable
private fun DiscoverScreenBrowsePreview() {
    val sample1 = CatalogMediaItem(
        provider = AuthProvider.ANILIST,
        mediaTypeKind = MediaTypeKind.ANIME,
        providerMediaId = 154587L,
        idMal = 52991L,
        titleRomaji = "Sousou no Frieren",
        titleEnglish = "Frieren: Beyond Journey's End",
        totalUnits = 28,
        mediaFormat = "TV",
        meanScore10 = 9.1,
        isInUserList = true,
        userListStatus = UnifiedWatchStatus.WATCHING,
        userProgress = 14,
    )
    val sample2 = CatalogMediaItem(
        provider = AuthProvider.ANILIST,
        mediaTypeKind = MediaTypeKind.ANIME,
        providerMediaId = 171018L,
        idMal = 57334L,
        titleRomaji = "Dandadan",
        titleEnglish = "DAN DA DAN",
        totalUnits = 12,
        mediaFormat = "TV",
        meanScore10 = 8.4,
        isInUserList = false,
    )
    val shelves = listOf(
        DiscoverShelf(
            kind = DiscoverShelfKind.CURRENT_SEASON,
            items = listOf(sample1, sample2),
            seasonWindow = MediaSeasonWindow(AnimeSeason.WINTER, 2027),
        ),
        DiscoverShelf(
            kind = DiscoverShelfKind.TRENDING_NOW,
            items = listOf(sample2, sample1),
        ),
    )
    DangoTheme(dynamicColor = false) {
        Surface(color = MaterialTheme.colorScheme.surface) {
            DiscoverScreen(
                uiState = DiscoverUiState(
                    mode = WatchlistMode.MERGED,
                    selectedMediaKind = MediaTypeKind.ANIME,
                    anime = DiscoverMediaTabState(
                        mediaTypeKind = MediaTypeKind.ANIME,
                        rawBrowseShelves = shelves,
                        browseShelves = shelves,
                    ),
                ),
                statusNotice = null,
                onDismissStatusNotice = {},
                onActivated = {},
                onSelectMediaKind = {},
                onSearchQueryChange = { _, _ -> },
                onRetrySearch = {},
                onPullToRefresh = {},
                onRetryBrowse = {},
                onOpenItemOverview = {},
                onRequestAddItem = {},
                onOpenTrackedQuickEdit = {},
            )
        }
    }
}
