package com.manny0730.dango.ui.schedule

import android.content.res.Configuration
import android.text.format.DateFormat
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.manny0730.dango.R
import com.manny0730.dango.core.database.MediaTypeKind
import com.manny0730.dango.core.database.UnifiedWatchStatus
import com.manny0730.dango.core.preferences.TitleLanguagePreference
import com.manny0730.dango.core.security.AuthProvider
import com.manny0730.dango.data.list.WatchlistDisplayHelpers
import com.manny0730.dango.data.list.WatchlistMode
import com.manny0730.dango.data.schedule.AiringScheduleGrouper
import com.manny0730.dango.data.schedule.RawAiringScheduleEntry
import com.manny0730.dango.data.schedule.ScheduleDayBucket
import com.manny0730.dango.data.schedule.ScheduleEntryUi
import com.manny0730.dango.data.schedule.ScheduleFilterMode
import com.manny0730.dango.ui.components.TransientStatusBar
import com.manny0730.dango.ui.theme.DangoTheme
import com.manny0730.dango.ui.watchlist.AnimePosterThumbnail
import com.manny0730.dango.ui.watchlist.TransientStatusNotice
import com.manny0730.dango.ui.watchlist.WatchlistRowSkeleton
import com.manny0730.dango.ui.watchlist.formatScoreDisplay
import java.time.LocalDate
import java.time.ZoneId
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ScheduleScreen(
    uiState: ScheduleUiState,
    statusNotice: TransientStatusNotice?,
    onDismissStatusNotice: () -> Unit,
    onActivated: () -> Unit,
    onSelectDay: (Int) -> Unit,
    onSelectFilter: (ScheduleFilterMode) -> Unit,
    onPullToRefresh: () -> Unit,
    onRetry: () -> Unit,
    onOpenEntryOverview: (ScheduleEntryUi) -> Unit,
    onEntryActionClick: (ScheduleEntryUi) -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val is24Hour = remember(context) { DateFormat.is24HourFormat(context) }
    val zoneId = remember { ZoneId.systemDefault() }
    val nowEpochSec by produceState(initialValue = System.currentTimeMillis() / 1000L) {
        while (true) {
            delay(60_000L)
            value = System.currentTimeMillis() / 1000L
        }
    }

    val pageCount = uiState.days.size.coerceAtLeast(1)
    val clampedSelectedIndex = uiState.selectedDayIndex.coerceIn(0, pageCount - 1)
    val pagerState = rememberPagerState(
        initialPage = clampedSelectedIndex,
        pageCount = { pageCount },
    )
    var programmaticTargetPage by remember { mutableStateOf<Int?>(null) }

    // Sync horizontal swipe -> ViewModel selected day without fighting programmatic pill taps.
    LaunchedEffect(pagerState, uiState.days.size) {
        snapshotFlow { pagerState.currentPage }
            .distinctUntilChanged()
            .collect { page ->
                if (programmaticTargetPage == null && page in uiState.days.indices) {
                    onSelectDay(page)
                }
            }
    }

    // Keep pager aligned if selectedDayIndex changes externally (e.g. session reset).
    LaunchedEffect(clampedSelectedIndex, pageCount) {
        if (programmaticTargetPage == null &&
            pagerState.currentPage != clampedSelectedIndex &&
            !pagerState.isScrollInProgress
        ) {
            pagerState.scrollToPage(clampedSelectedIndex)
        }
    }

    LaunchedEffect(Unit) {
        onActivated()
    }

    Column(modifier = modifier.fillMaxSize()) {
        if (uiState.days.isNotEmpty()) {
            ScheduleDayStrip(
                days = uiState.days,
                selectedIndex = clampedSelectedIndex,
                onSelectDay = { index ->
                    if (index in uiState.days.indices) {
                        programmaticTargetPage = index
                        onSelectDay(index)
                        scope.launch {
                            try {
                                pagerState.animateScrollToPage(index)
                            } finally {
                                if (programmaticTargetPage == index) {
                                    programmaticTargetPage = null
                                }
                            }
                        }
                    }
                },
            )
        }

        ScheduleFilterBar(
            selectedFilter = uiState.filterMode,
            onSelectFilter = onSelectFilter,
        )

        if (uiState.isInitialLoading && uiState.hasLoadedOnce) {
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

        if (uiState.error != null && uiState.hasLoadedOnce) {
            ScheduleInlineErrorStrip(
                error = uiState.error,
                onRetry = onRetry,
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
                uiState.isInitialLoading && !uiState.hasLoadedOnce -> {
                    ScheduleLoadingSkeleton()
                }

                !uiState.hasLoadedOnce && uiState.error != null -> {
                    ScheduleErrorEmptyState(
                        error = uiState.error,
                        onRetry = onRetry,
                    )
                }

                else -> {
                    HorizontalPager(
                        state = pagerState,
                        key = { pageIndex ->
                            uiState.days.getOrNull(pageIndex)?.date?.toEpochDay() ?: pageIndex.toLong()
                        },
                        beyondViewportPageCount = 1,
                        modifier = Modifier.fillMaxSize(),
                    ) { pageIndex ->
                        val dayBucket = uiState.days.getOrNull(pageIndex)
                        val pageEntries = remember(dayBucket, uiState.filterMode) {
                            dayBucket?.let {
                                AiringScheduleGrouper.filterEntries(it.entries, uiState.filterMode)
                            }.orEmpty()
                        }

                        if (pageEntries.isEmpty()) {
                            ScheduleEmptyDayState(
                                day = dayBucket,
                                filterMode = uiState.filterMode,
                                onShowAll = { onSelectFilter(ScheduleFilterMode.ALL) },
                            )
                        } else {
                            ScheduleChronologicalFeed(
                                filterMode = uiState.filterMode,
                                entries = pageEntries,
                                mode = uiState.mode,
                                titleLanguage = uiState.titleLanguage,
                                nowEpochSec = nowEpochSec,
                                zoneId = zoneId,
                                is24HourFormat = is24Hour,
                                onOpenOverview = onOpenEntryOverview,
                                onActionClick = onEntryActionClick,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ScheduleDayStrip(
    days: List<ScheduleDayBucket>,
    selectedIndex: Int,
    onSelectDay: (Int) -> Unit,
) {
    val haptics = LocalHapticFeedback.current
    val yesterdayShortLabel = stringResource(R.string.schedule_day_yesterday_short)
    val yesterdayFullLabel = stringResource(R.string.schedule_day_yesterday)
    val todayLabel = stringResource(R.string.schedule_day_today)

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 8.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        days.forEachIndexed { index, bucket ->
            val selected = index == selectedIndex
            val topLabel = remember(bucket.date, bucket.isYesterday, bucket.isToday, yesterdayShortLabel, todayLabel) {
                when {
                    bucket.isYesterday -> yesterdayShortLabel
                    bucket.isToday -> todayLabel
                    else -> AiringScheduleGrouper.formatShortWeekday(bucket.date)
                }
            }
            val spokenDay = remember(bucket.date, bucket.isYesterday, bucket.isToday, yesterdayFullLabel, todayLabel) {
                when {
                    bucket.isYesterday -> yesterdayFullLabel
                    bucket.isToday -> todayLabel
                    else -> AiringScheduleGrouper.formatFullWeekday(bucket.date)
                }
            }
            val dayNumber = bucket.date.dayOfMonth.toString()

            Surface(
                onClick = {
                    if (!selected) {
                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onSelectDay(index)
                    }
                },
                shape = RoundedCornerShape(10.dp),
                color = if (selected) {
                    MaterialTheme.colorScheme.secondaryContainer
                } else {
                    Color.Transparent
                },
                contentColor = if (selected) {
                    MaterialTheme.colorScheme.onSecondaryContainer
                } else {
                    MaterialTheme.colorScheme.onSurface
                },
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 54.dp)
                    .semantics(mergeDescendants = true) {
                        contentDescription = "$spokenDay $dayNumber"
                    },
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 1.dp, vertical = 6.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Text(
                        text = topLabel,
                        style = MaterialTheme.typography.labelSmall.copy(
                            letterSpacing = 0.sp,
                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                        ),
                        color = if (selected) {
                            MaterialTheme.colorScheme.onSecondaryContainer
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Clip,
                    )
                    Text(
                        text = dayNumber,
                        style = MaterialTheme.typography.titleSmall.copy(
                            fontFeatureSettings = "tnum",
                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                        ),
                        maxLines = 1,
                    )
                    Box(
                        modifier = Modifier.height(6.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        if (bucket.hasTrackedWatchOrPlan) {
                            Box(
                                modifier = Modifier
                                    .size(5.dp)
                                    .clip(CircleShape)
                                    .background(
                                        if (selected) {
                                            MaterialTheme.colorScheme.primary
                                        } else {
                                            MaterialTheme.colorScheme.primary.copy(alpha = 0.85f)
                                        },
                                    ),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ScheduleFilterBar(
    selectedFilter: ScheduleFilterMode,
    onSelectFilter: (ScheduleFilterMode) -> Unit,
) {
    val haptics = LocalHapticFeedback.current
    val options = remember { listOf(ScheduleFilterMode.ALL, ScheduleFilterMode.MY_LIST) }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp)
            .heightIn(min = 48.dp),
        contentAlignment = Alignment.Center,
    ) {
        SingleChoiceSegmentedButtonRow(
            modifier = Modifier
                .fillMaxWidth()
                .height(36.dp),
        ) {
            options.forEachIndexed { index, option ->
                val selected = option == selectedFilter
                val label = stringResource(
                    when (option) {
                        ScheduleFilterMode.ALL -> R.string.schedule_filter_all
                        ScheduleFilterMode.MY_LIST -> R.string.schedule_filter_my_list
                    },
                )
                SegmentedButton(
                    selected = selected,
                    onClick = {
                        if (!selected) {
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onSelectFilter(option)
                        }
                    },
                    shape = SegmentedButtonDefaults.itemShape(
                        index = index,
                        count = options.size,
                    ),
                    icon = {},
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                    modifier = Modifier.height(36.dp),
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
}

@Composable
private fun ScheduleChronologicalFeed(
    filterMode: ScheduleFilterMode,
    entries: List<ScheduleEntryUi>,
    mode: WatchlistMode?,
    titleLanguage: TitleLanguagePreference,
    nowEpochSec: Long,
    zoneId: ZoneId,
    is24HourFormat: Boolean,
    onOpenOverview: (ScheduleEntryUi) -> Unit,
    onActionClick: (ScheduleEntryUi) -> Unit,
) {
    val listState = rememberLazyListState()

    LaunchedEffect(filterMode) {
        if (listState.firstVisibleItemIndex != 0 || listState.firstVisibleItemScrollOffset != 0) {
            listState.scrollToItem(0)
        }
    }

    LazyColumn(
        state = listState,
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, top = 6.dp, end = 16.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        items(
            items = entries,
            key = { it.raw.scheduleId },
            contentType = { "schedule_airing_row" },
        ) { entry ->
            ScheduleAiringRow(
                entry = entry,
                mode = mode,
                titleLanguage = titleLanguage,
                nowEpochSec = nowEpochSec,
                zoneId = zoneId,
                is24HourFormat = is24HourFormat,
                onRowClick = { onOpenOverview(entry) },
                onActionClick = { onActionClick(entry) },
            )
        }
    }
}

@Composable
private fun ScheduleAiringRow(
    entry: ScheduleEntryUi,
    mode: WatchlistMode?,
    titleLanguage: TitleLanguagePreference,
    nowEpochSec: Long,
    zoneId: ZoneId,
    is24HourFormat: Boolean,
    onRowClick: () -> Unit,
    onActionClick: () -> Unit,
) {
    val haptics = LocalHapticFeedback.current
    val raw = entry.raw
    val displayTitle = remember(raw, titleLanguage) { raw.resolveTitle(titleLanguage) }
    val airedWord = stringResource(R.string.schedule_status_aired)
    val isUpcoming = raw.airingAtEpochSec > nowEpochSec

    val timeLine = remember(raw.airingAtEpochSec, nowEpochSec, zoneId, is24HourFormat, airedWord) {
        AiringScheduleGrouper.formatAiringTimeLine(
            airingAtEpochSec = raw.airingAtEpochSec,
            nowEpochSec = nowEpochSec,
            zoneId = zoneId,
            is24HourFormat = is24HourFormat,
            airedLabel = airedWord,
        )
    }

    val episodeLabel = stringResource(R.string.schedule_episode_label, raw.episode)
    val formatLabel = remember(raw.mediaFormat) {
        WatchlistDisplayHelpers.formatMediaTypeLabel(raw.mediaFormat, MediaTypeKind.ANIME)
    }
    val scoreText = remember(raw.meanScore10) {
        raw.meanScore10?.let(::formatScoreDisplay)?.let { "★ $it" }
    }
    val episodeMetaLine = remember(episodeLabel, formatLabel, scoreText) {
        listOfNotNull(episodeLabel, formatLabel, scoreText).joinToString(" · ")
    }

    val trackedStatusLabel = remember(entry.isTracked, entry.trackedStatus, mode) {
        if (entry.isTracked && entry.trackedStatus != null) {
            WatchlistDisplayHelpers.statusDisplayLabel(
                status = entry.trackedStatus,
                mode = mode,
                mediaTypeKind = MediaTypeKind.ANIME,
            )
        } else {
            null
        }
    }

    val accentBarColor = when {
        !entry.isTracked -> null
        entry.trackedStatus == UnifiedWatchStatus.COMPLETED -> MaterialTheme.colorScheme.secondary
        entry.isWatchOrPlan -> MaterialTheme.colorScheme.primary
        else -> MaterialTheme.colorScheme.outlineVariant
    }

    val actionCd = stringResource(
        if (entry.isTracked) R.string.discover_edit_tracked_cd else R.string.discover_add_item_cd,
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
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (accentBarColor != null) {
                Box(
                    modifier = Modifier
                        .width(3.dp)
                        .fillMaxHeight()
                        .background(accentBarColor),
                )
            }

            AnimePosterThumbnail(
                coverUrl = raw.coverUrl,
                title = displayTitle,
                flushToCardEdge = accentBarColor == null,
                modifier = Modifier
                    .width(72.dp)
                    .aspectRatio(2f / 3f)
                    .fillMaxHeight(),
            )

            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(start = 12.dp, top = 8.dp, end = 4.dp, bottom = 8.dp)
                    .semantics(mergeDescendants = true) {},
                verticalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                Text(
                    text = timeLine,
                    style = MaterialTheme.typography.labelMedium.copy(
                        fontFeatureSettings = "tnum",
                        fontWeight = if (isUpcoming) FontWeight.SemiBold else FontWeight.Normal,
                    ),
                    color = if (isUpcoming) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )

                Text(
                    text = displayTitle,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )

                Text(
                    text = episodeMetaLine,
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontFeatureSettings = "tnum",
                    ),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )

                if (trackedStatusLabel != null) {
                    Text(
                        text = trackedStatusLabel,
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontWeight = FontWeight.Medium,
                        ),
                        color = if (entry.trackedStatus == UnifiedWatchStatus.COMPLETED) {
                            MaterialTheme.colorScheme.secondary
                        } else {
                            MaterialTheme.colorScheme.primary
                        },
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }

            // Compact 32.dp circular + / ✓ trigger centered inside a 48.dp touch target.
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .padding(end = 4.dp)
                    .size(48.dp)
                    .clip(CircleShape)
                    .clickable {
                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                        onActionClick()
                    }
                    .semantics { contentDescription = actionCd },
            ) {
                Surface(
                    shape = CircleShape,
                    color = if (entry.isTracked) {
                        MaterialTheme.colorScheme.secondaryContainer
                    } else {
                        MaterialTheme.colorScheme.surfaceContainerHigh
                    },
                    contentColor = if (entry.isTracked) {
                        MaterialTheme.colorScheme.onSecondaryContainer
                    } else {
                        MaterialTheme.colorScheme.primary
                    },
                    modifier = Modifier.size(32.dp),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = if (entry.isTracked) Icons.Rounded.Check else Icons.Rounded.Add,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ScheduleLoadingSkeleton() {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        repeat(6) {
            WatchlistRowSkeleton()
        }
    }
}

@Composable
private fun ScheduleInlineErrorStrip(
    error: ScheduleErrorUi,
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
                text = scheduleErrorMessage(error),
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
private fun ScheduleErrorEmptyState(
    error: ScheduleErrorUi,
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
                text = scheduleErrorMessage(error),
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
private fun ScheduleEmptyDayState(
    day: ScheduleDayBucket?,
    filterMode: ScheduleFilterMode,
    onShowAll: () -> Unit,
) {
    val yesterdayWord = stringResource(R.string.schedule_day_yesterday)
    val todayWord = stringResource(R.string.schedule_day_today)
    val dayName = remember(day, yesterdayWord, todayWord) {
        when {
            day == null || day.isToday -> todayWord
            day.isYesterday -> yesterdayWord
            else -> AiringScheduleGrouper.formatFullWeekday(day.date)
        }
    }
    val message = if (filterMode == ScheduleFilterMode.MY_LIST) {
        stringResource(R.string.schedule_empty_my_list, dayName)
    } else {
        stringResource(R.string.schedule_empty_all, dayName)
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
                imageVector = Icons.Rounded.CalendarMonth,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(34.dp),
            )
            Text(
                text = message,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
                textAlign = TextAlign.Center,
            )
            if (filterMode == ScheduleFilterMode.MY_LIST) {
                FilledTonalButton(
                    onClick = onShowAll,
                    contentPadding = PaddingValues(horizontal = 18.dp, vertical = 8.dp),
                ) {
                    Text(text = stringResource(R.string.schedule_show_all_action))
                }
            }
        }
    }
}

@Composable
private fun scheduleErrorMessage(error: ScheduleErrorUi): String = when (error) {
    is ScheduleErrorUi.RateLimited -> stringResource(
        R.string.schedule_error_rate_limited,
        error.retryAfterSeconds,
    )

    ScheduleErrorUi.Offline -> stringResource(R.string.schedule_error_offline)
}

@Preview(name = "Schedule Light", showBackground = true, showSystemUi = true)
@Preview(
    name = "Schedule Dark",
    showBackground = true,
    showSystemUi = true,
    uiMode = Configuration.UI_MODE_NIGHT_YES,
)
@Composable
private fun ScheduleScreenPreview() {
    val today = LocalDate.of(2027, 1, 1)
    val nowEpoch = today.atTime(18, 0).atZone(ZoneId.systemDefault()).toEpochSecond()
    val sampleEntries = listOf(
        ScheduleEntryUi(
            raw = RawAiringScheduleEntry(
                scheduleId = 1L,
                airingAtEpochSec = nowEpoch - 7200L,
                episode = 12,
                anilistMediaId = 154587L,
                idMal = 52991L,
                titleRomaji = "Sousou no Frieren",
                titleEnglish = "Frieren: Beyond Journey's End",
                mediaFormat = "TV",
                meanScore10 = 9.1,
            ),
            isTracked = true,
            trackedStatus = UnifiedWatchStatus.WATCHING,
            trackedProgress = 11,
            trackedProviders = setOf(AuthProvider.ANILIST, AuthProvider.MAL),
        ),
        ScheduleEntryUi(
            raw = RawAiringScheduleEntry(
                scheduleId = 2L,
                airingAtEpochSec = nowEpoch + 8100L,
                episode = 4,
                anilistMediaId = 171018L,
                idMal = 57334L,
                titleRomaji = "Dandadan",
                titleEnglish = "DAN DA DAN",
                mediaFormat = "TV",
                meanScore10 = 8.4,
            ),
            isTracked = false,
        ),
    )
    val days = List(AiringScheduleGrouper.SCHEDULE_DAY_COUNT) { idx ->
        val offset = idx - AiringScheduleGrouper.DAYS_BEFORE_TODAY
        ScheduleDayBucket(
            date = today.plusDays(offset.toLong()),
            isYesterday = idx == 0,
            isToday = idx == AiringScheduleGrouper.DEFAULT_TODAY_INDEX,
            entries = if (idx == AiringScheduleGrouper.DEFAULT_TODAY_INDEX) sampleEntries else emptyList(),
            hasTrackedWatchOrPlan = idx == AiringScheduleGrouper.DEFAULT_TODAY_INDEX || idx == 4,
        )
    }
    DangoTheme(dynamicColor = false) {
        Surface(color = MaterialTheme.colorScheme.surface) {
            ScheduleScreen(
                uiState = ScheduleUiState(
                    mode = WatchlistMode.MERGED,
                    days = days,
                    selectedDayIndex = AiringScheduleGrouper.DEFAULT_TODAY_INDEX,
                    filterMode = ScheduleFilterMode.ALL,
                    hasLoadedOnce = true,
                    notificationsEnabled = true,
                ),
                statusNotice = null,
                onDismissStatusNotice = {},
                onActivated = {},
                onSelectDay = {},
                onSelectFilter = {},
                onPullToRefresh = {},
                onRetry = {},
                onOpenEntryOverview = {},
                onEntryActionClick = {},
            )
        }
    }
}
