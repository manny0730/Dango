package com.manny0730.dango.ui.profile

import android.content.res.Configuration
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.indication
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsBottomHeight
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.CalendarToday
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SheetValue
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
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
import com.manny0730.dango.core.database.ProviderAnimeEntryEntity
import com.manny0730.dango.core.database.UnifiedWatchStatus
import com.manny0730.dango.core.security.AuthProvider
import com.manny0730.dango.data.catalog.AnimeSeason
import com.manny0730.dango.data.catalog.MediaSeasonWindow
import com.manny0730.dango.data.list.LinkedProviderPart
import com.manny0730.dango.data.list.ReconciledWatchlistItem
import com.manny0730.dango.data.list.WatchlistDisplayHelpers
import com.manny0730.dango.data.profile.ProfileLens
import com.manny0730.dango.data.profile.YearActivityEntry
import com.manny0730.dango.data.profile.YearActivityExtractor
import com.manny0730.dango.data.profile.YearActivityMediaFilter
import com.manny0730.dango.data.profile.YearActivityStatusFilter
import com.manny0730.dango.data.profile.YearToDateSummary
import com.manny0730.dango.ui.components.TransientStatusBar
import com.manny0730.dango.ui.theme.DangoTheme
import com.manny0730.dango.ui.watchlist.TransientStatusNotice
import com.manny0730.dango.ui.watchlist.formatScoreDisplay
import java.time.LocalDate

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun YearActivityScreen(
    uiState: YearActivityUiState,
    statusNotice: TransientStatusNotice?,
    onDismissStatusNotice: () -> Unit,
    onNavigateBack: () -> Unit,
    onSelectStatusFilter: (YearActivityStatusFilter) -> Unit,
    onSelectMediaFilter: (YearActivityMediaFilter) -> Unit,
    onOpenMemory: (YearActivityEntry) -> Unit,
    onDismissMemory: () -> Unit,
    onOpenOverview: (ReconciledWatchlistItem) -> Unit,
    modifier: Modifier = Modifier,
) {
    val haptics = LocalHapticFeedback.current
    val summary = uiState.summary

    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = MaterialTheme.colorScheme.surface,
        contentWindowInsets = WindowInsets.safeDrawing,
        topBar = {
            Column {
                TopAppBar(
                    title = {
                        Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
                            Text(
                                text = stringResource(R.string.profile_ytd_title, uiState.year),
                                style = MaterialTheme.typography.titleLarge.copy(
                                    fontFeatureSettings = "tnum",
                                ),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = if (summary.hasActivity) {
                                    stringResource(
                                        R.string.profile_ytd_summary,
                                        summary.totalStarted,
                                        summary.totalCompleted,
                                    )
                                } else {
                                    stringResource(R.string.profile_ytd_empty)
                                },
                                style = MaterialTheme.typography.labelMedium.copy(
                                    fontFeatureSettings = "tnum",
                                ),
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    },
                    navigationIcon = {
                        IconButton(
                            onClick = onNavigateBack,
                            modifier = Modifier.size(48.dp),
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                                contentDescription = stringResource(R.string.overview_back_cd),
                            )
                        }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = MaterialTheme.colorScheme.surface,
                        scrolledContainerColor = MaterialTheme.colorScheme.surfaceContainer,
                    ),
                )
                TransientStatusBar(
                    notice = statusNotice,
                    onDismiss = onDismissStatusNotice,
                )
            }
        },
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
        ) {
            if (uiState.allEntries.isNotEmpty()) {
                YearActivityFilterBar(
                    statusFilter = uiState.statusFilter,
                    mediaFilter = uiState.effectiveMediaFilter,
                    showMediaFilter = uiState.hasBothMediaKinds,
                    onSelectStatusFilter = { filter ->
                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onSelectStatusFilter(filter)
                    },
                    onSelectMediaFilter = { filter ->
                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onSelectMediaFilter(filter)
                    },
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                )
            }

            if (uiState.visibleEntries.isEmpty()) {
                YearActivityEmptyState(
                    year = uiState.year,
                    hasAnyActivity = uiState.allEntries.isNotEmpty(),
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                )
            } else {
                LazyVerticalGrid(
                    columns = GridCells.Fixed(3),
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    contentPadding = PaddingValues(
                        start = 16.dp,
                        top = 8.dp,
                        end = 16.dp,
                        bottom = 28.dp,
                    ),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    items(
                        items = uiState.visibleEntries,
                        key = { it.item.groupId },
                        contentType = { "year_activity_poster" },
                    ) { entry ->
                        YearActivityPosterCell(
                            entry = entry,
                            onClick = {
                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onOpenMemory(entry)
                            },
                        )
                    }
                }
            }
        }
    }

    val activeMemory = uiState.selectedMemory
    if (activeMemory != null) {
        WatchMemoryBottomSheet(
            memory = activeMemory,
            onDismiss = onDismissMemory,
            onOpenOverview = {
                onDismissMemory()
                onOpenOverview(activeMemory.entry.item)
            },
        )
    }
}

@Composable
private fun YearActivityFilterBar(
    statusFilter: YearActivityStatusFilter,
    mediaFilter: YearActivityMediaFilter,
    showMediaFilter: Boolean,
    onSelectStatusFilter: (YearActivityStatusFilter) -> Unit,
    onSelectMediaFilter: (YearActivityMediaFilter) -> Unit,
    modifier: Modifier = Modifier,
) {
    val statusOptions = remember {
        listOf(
            YearActivityStatusFilter.ALL,
            YearActivityStatusFilter.COMPLETED,
            YearActivityStatusFilter.STARTED,
        )
    }
    val mediaOptions = remember {
        listOf(
            YearActivityMediaFilter.ALL,
            YearActivityMediaFilter.ANIME,
            YearActivityMediaFilter.MANGA,
        )
    }

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp),
            contentAlignment = Alignment.Center,
        ) {
            SingleChoiceSegmentedButtonRow(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(36.dp),
            ) {
                statusOptions.forEachIndexed { index, option ->
                    val selected = option == statusFilter
                    val label = stringResource(
                        when (option) {
                            YearActivityStatusFilter.ALL -> R.string.status_all
                            YearActivityStatusFilter.COMPLETED -> R.string.status_completed
                            YearActivityStatusFilter.STARTED -> R.string.year_activity_filter_started
                        },
                    )
                    SegmentedButton(
                        selected = selected,
                        onClick = { if (!selected) onSelectStatusFilter(option) },
                        shape = SegmentedButtonDefaults.itemShape(
                            index = index,
                            count = statusOptions.size,
                        ),
                        icon = {},
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                        modifier = Modifier.height(36.dp),
                    ) {
                        Text(
                            text = label,
                            style = MaterialTheme.typography.labelMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }

        if (showMediaFilter) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                mediaOptions.forEach { option ->
                    val selected = option == mediaFilter
                    val label = stringResource(
                        when (option) {
                            YearActivityMediaFilter.ALL -> R.string.status_all
                            YearActivityMediaFilter.ANIME -> R.string.nav_anime
                            YearActivityMediaFilter.MANGA -> R.string.nav_manga
                        },
                    )
                    Box(
                        modifier = Modifier.heightIn(min = 48.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Surface(
                            onClick = { if (!selected) onSelectMediaFilter(option) },
                            shape = CircleShape,
                            color = if (selected) {
                                MaterialTheme.colorScheme.secondaryContainer
                            } else {
                                Color.Transparent
                            },
                            contentColor = if (selected) {
                                MaterialTheme.colorScheme.onSecondaryContainer
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                            modifier = Modifier.height(32.dp),
                        ) {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier.padding(horizontal = 12.dp),
                            ) {
                                Text(
                                    text = label,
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

@Composable
private fun YearActivityPosterCell(
    entry: YearActivityEntry,
    onClick: () -> Unit,
) {
    val context = LocalContext.current
    val density = LocalDensity.current
    val targetWidthPx = remember(density) { with(density) { 136.dp.roundToPx() } }
    val targetHeightPx = remember(density) { with(density) { 204.dp.roundToPx() } }
    val interactionSource = remember { MutableInteractionSource() }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick,
            ),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(2f / 3f)
                .clip(RoundedCornerShape(12.dp))
                .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                .indication(interactionSource, ripple()),
        ) {
            val coverUrl = entry.item.coverUrl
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
                    contentDescription = entry.item.displayTitle,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }

        Text(
            text = entry.item.displayTitle,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurface,
            minLines = 2,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun WatchMemoryBottomSheet(
    memory: WatchMemoryPopupState,
    onDismiss: () -> Unit,
    onOpenOverview: () -> Unit,
) {
    val sheetState = rememberBottomSheetState(
        initialValue = SheetValue.Hidden,
        enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded),
    )

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        contentWindowInsets = { WindowInsets(0, 0, 0, 0) },
    ) {
        WatchMemorySheetContent(
            memory = memory,
            onOpenOverview = onOpenOverview,
        )
        Spacer(
            modifier = Modifier.windowInsetsBottomHeight(WindowInsets.navigationBars),
        )
    }
}

@Composable
internal fun WatchMemorySheetContent(
    memory: WatchMemoryPopupState,
    onOpenOverview: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val density = LocalDensity.current
    val haptics = LocalHapticFeedback.current
    val entry = memory.entry
    val item = entry.item
    val isManga = item.mediaTypeKind == MediaTypeKind.MANGA

    val formatLabel = remember(item.mediaFormat, item.mediaTypeKind) {
        WatchlistDisplayHelpers.formatMediaTypeLabel(item.mediaFormat, item.mediaTypeKind)
    }
    val kindLabel = stringResource(if (isManga) R.string.nav_manga else R.string.nav_anime)
    val formatSubtitle = remember(formatLabel, kindLabel) {
        when {
            formatLabel == null -> kindLabel
            formatLabel.equals(kindLabel, ignoreCase = true) -> kindLabel
            else -> "$kindLabel · $formatLabel"
        }
    }

    val startedFormatted = remember(entry.startedAtIso) {
        YearActivityExtractor.formatMemoryDate(entry.startedAtIso)
    }
    val finishedFormatted = remember(entry.completedAtIso) {
        YearActivityExtractor.formatMemoryDate(entry.completedAtIso)
    }
    val startedDisplay = startedFormatted ?: "—"
    val finishedDisplay = when {
        finishedFormatted != null -> finishedFormatted
        startedFormatted != null -> stringResource(R.string.year_activity_in_progress)
        else -> "—"
    }

    val seasonLabel = stringResource(
        when {
            memory.isBroadcastSeason -> R.string.year_activity_season_label
            isManga -> R.string.year_activity_read_season_label
            else -> R.string.year_activity_watched_season_label
        },
    )
    val seasonDisplay = memory.seasonDisplayValue ?: "—"

    val formattedScore = remember(entry.coalescedScoreNormalized10) {
        formatScoreDisplay(entry.coalescedScoreNormalized10)
    }
    val scoreDisplay = if (formattedScore != null) {
        stringResource(R.string.year_activity_score_out_of_ten, formattedScore)
    } else {
        stringResource(R.string.quick_edit_score_unrated)
    }

    val targetWidthPx = remember(density) { with(density) { 96.dp.roundToPx() } }
    val targetHeightPx = remember(density) { with(density) { 144.dp.roundToPx() } }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp)
            .padding(bottom = 18.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.Top,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Box(
                modifier = Modifier
                    .width(78.dp)
                    .aspectRatio(2f / 3f)
                    .clip(RoundedCornerShape(12.dp))
                    .background(MaterialTheme.colorScheme.surfaceContainerHigh),
            ) {
                if (!item.coverUrl.isNullOrBlank()) {
                    val request = remember(item.coverUrl, targetWidthPx, targetHeightPx) {
                        ImageRequest.Builder(context)
                            .data(item.coverUrl)
                            .size(Size(targetWidthPx, targetHeightPx))
                            .crossfade(false)
                            .build()
                    }
                    AsyncImage(
                        model = request,
                        contentDescription = item.displayTitle,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                }
            }

            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(top = 2.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    text = item.displayTitle,
                    style = MaterialTheme.typography.titleMedium.copy(
                        fontWeight = FontWeight.SemiBold,
                    ),
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = formatSubtitle,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }

        Surface(
            shape = MaterialTheme.shapes.medium,
            color = MaterialTheme.colorScheme.surfaceContainer,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                WatchMemoryRow(
                    label = stringResource(R.string.quick_edit_started_label),
                    value = startedDisplay,
                    isMuted = startedFormatted == null,
                )
                HorizontalDivider(
                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f),
                )
                WatchMemoryRow(
                    label = stringResource(R.string.quick_edit_finished_label),
                    value = finishedDisplay,
                    isMuted = finishedFormatted == null && startedFormatted == null,
                )
                HorizontalDivider(
                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f),
                )
                // Fixed single-row height keeps broadcast-season hydration completely free of layout jump.
                WatchMemoryRow(
                    label = seasonLabel,
                    value = seasonDisplay,
                    isMuted = memory.seasonDisplayValue == null,
                )
                HorizontalDivider(
                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f),
                )
                WatchMemoryRow(
                    label = stringResource(R.string.year_activity_your_score_label),
                    value = scoreDisplay,
                    valueColor = if (formattedScore != null) {
                        MaterialTheme.colorScheme.tertiary
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                    isMuted = formattedScore == null,
                )
            }
        }

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp),
            contentAlignment = Alignment.Center,
        ) {
            FilledTonalButton(
                onClick = {
                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onOpenOverview()
                },
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 0.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(40.dp),
            ) {
                Text(
                    text = stringResource(R.string.year_activity_open_overview),
                    style = MaterialTheme.typography.labelLarge,
                    maxLines = 1,
                )
            }
        }
    }
}

@Composable
private fun WatchMemoryRow(
    label: String,
    value: String,
    isMuted: Boolean = false,
    valueColor: Color = if (isMuted) {
        MaterialTheme.colorScheme.onSurfaceVariant
    } else {
        MaterialTheme.colorScheme.onSurface
    },
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .semantics(mergeDescendants = true) {},
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
        )
        Spacer(modifier = Modifier.width(12.dp))
        Text(
            text = value,
            style = MaterialTheme.typography.titleSmall.copy(
                fontFeatureSettings = "tnum",
                fontWeight = if (isMuted) FontWeight.Normal else FontWeight.SemiBold,
            ),
            color = valueColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.End,
        )
    }
}

@Composable
private fun YearActivityEmptyState(
    year: Int,
    hasAnyActivity: Boolean,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 24.dp, vertical = 32.dp),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Icon(
                imageVector = Icons.Rounded.CalendarToday,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(34.dp),
            )
            Text(
                text = if (hasAnyActivity) {
                    stringResource(R.string.year_activity_empty_filtered)
                } else {
                    stringResource(R.string.year_activity_empty_year, year)
                },
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
                textAlign = TextAlign.Center,
            )
        }
    }
}

@Preview(name = "Year Activity Light", showBackground = true, showSystemUi = true)
@Preview(
    name = "Year Activity Dark",
    showBackground = true,
    showSystemUi = true,
    uiMode = Configuration.UI_MODE_NIGHT_YES,
)
@Composable
private fun YearActivityScreenPreview() {
    val sampleEntry = ProviderAnimeEntryEntity(
        provider = AuthProvider.ANILIST,
        mediaTypeKind = MediaTypeKind.ANIME,
        providerMediaId = 154587L,
        idMal = 52991L,
        titleRomaji = "Sousou no Frieren",
        titleEnglish = "Frieren: Beyond Journey's End",
        totalEpisodes = 28,
        mediaType = "TV",
        userStatus = UnifiedWatchStatus.COMPLETED,
        progress = 28,
        scoreRaw = 9.5,
        scoreNormalized10 = 9.5,
        startedAtIso = "2027-01-01",
        completedAtIso = "2027-01-01",
    )
    val item = ReconciledWatchlistItem(
        groupId = "auto:ANIME:mal:52991",
        mediaTypeKind = MediaTypeKind.ANIME,
        displayTitle = "Frieren: Beyond Journey's End",
        coverUrl = null,
        mediaFormat = "TV",
        effectiveStatus = UnifiedWatchStatus.COMPLETED,
        effectiveProgress = 28,
        effectiveTotalEpisodes = 28,
        effectiveScoreNormalized10 = 9.5,
        effectiveIsRewatching = false,
        effectiveStartedAtIso = "2027-01-01",
        effectiveCompletedAtIso = "2027-01-01",
        updatedAtEpochSec = 100L,
        primaryDisplayProvider = AuthProvider.ANILIST,
        malParts = emptyList(),
        anilistParts = listOf(LinkedProviderPart(sampleEntry)),
        mismatch = null,
        isManualOverride = false,
        isExplicitlyUnlinked = false,
        hasPendingSync = false,
        singleSourceProvider = null,
    )
    val yearEntry = YearActivityEntry(
        item = item,
        startedAtIso = "2027-01-01",
        completedAtIso = "2027-01-01",
        startedInYear = true,
        completedInYear = true,
        activityDate = LocalDate.of(2027, 1, 1),
        watchedSeason = MediaSeasonWindow(AnimeSeason.WINTER, 2027),
        coalescedScoreNormalized10 = 9.5,
    )
    DangoTheme(dynamicColor = false) {
        YearActivityScreen(
            uiState = YearActivityUiState(
                year = 2027,
                lens = ProfileLens.MERGED,
                allEntries = listOf(yearEntry),
                summary = YearToDateSummary(year = 2027, animeStarted = 1, animeCompleted = 1),
            ),
            statusNotice = null,
            onDismissStatusNotice = {},
            onNavigateBack = {},
            onSelectStatusFilter = {},
            onSelectMediaFilter = {},
            onOpenMemory = {},
            onDismissMemory = {},
            onOpenOverview = {},
        )
    }
}

@Preview(name = "Watch Memory Sheet Light", showBackground = true)
@Preview(
    name = "Watch Memory Sheet Dark",
    showBackground = true,
    uiMode = Configuration.UI_MODE_NIGHT_YES,
)
@Composable
private fun WatchMemorySheetPreview() {
    val sampleEntry = ProviderAnimeEntryEntity(
        provider = AuthProvider.ANILIST,
        mediaTypeKind = MediaTypeKind.ANIME,
        providerMediaId = 154587L,
        idMal = 52991L,
        titleRomaji = "Sousou no Frieren",
        titleEnglish = "Frieren: Beyond Journey's End",
        totalEpisodes = 28,
        mediaType = "TV",
        userStatus = UnifiedWatchStatus.COMPLETED,
        progress = 28,
        scoreRaw = 9.5,
        scoreNormalized10 = 9.5,
        startedAtIso = "2027-01-01",
        completedAtIso = "2027-01-01",
    )
    val item = ReconciledWatchlistItem(
        groupId = "auto:ANIME:mal:52991",
        mediaTypeKind = MediaTypeKind.ANIME,
        displayTitle = "Frieren: Beyond Journey's End",
        coverUrl = null,
        mediaFormat = "TV",
        effectiveStatus = UnifiedWatchStatus.COMPLETED,
        effectiveProgress = 28,
        effectiveTotalEpisodes = 28,
        effectiveScoreNormalized10 = 9.5,
        effectiveIsRewatching = false,
        effectiveStartedAtIso = "2027-01-01",
        effectiveCompletedAtIso = "2027-01-01",
        updatedAtEpochSec = 100L,
        primaryDisplayProvider = AuthProvider.ANILIST,
        malParts = emptyList(),
        anilistParts = listOf(LinkedProviderPart(sampleEntry)),
        mismatch = null,
        isManualOverride = false,
        isExplicitlyUnlinked = false,
        hasPendingSync = false,
        singleSourceProvider = null,
    )
    DangoTheme(dynamicColor = false) {
        Surface(color = MaterialTheme.colorScheme.surfaceContainerLow) {
            WatchMemorySheetContent(
                memory = WatchMemoryPopupState(
                    entry = YearActivityEntry(
                        item = item,
                        startedAtIso = "2027-01-01",
                        completedAtIso = "2027-01-01",
                        startedInYear = true,
                        completedInYear = true,
                        activityDate = LocalDate.of(2027, 1, 1),
                        watchedSeason = MediaSeasonWindow(AnimeSeason.WINTER, 2027),
                        coalescedScoreNormalized10 = 9.5,
                    ),
                    broadcastSeasonLabel = "Fall 2023",
                ),
                onOpenOverview = {},
            )
        }
    }
}
