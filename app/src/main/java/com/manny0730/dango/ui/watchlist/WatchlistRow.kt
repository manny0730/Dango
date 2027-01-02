package com.manny0730.dango.ui.watchlist

import android.content.res.Configuration
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CloudQueue
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material.icons.rounded.SyncProblem
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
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
import com.manny0730.dango.data.list.LinkedProviderPart
import com.manny0730.dango.data.list.MismatchInfo
import com.manny0730.dango.data.list.ReconciledWatchlistItem
import com.manny0730.dango.data.list.WatchlistDisplayHelpers
import com.manny0730.dango.data.list.WatchlistMode
import com.manny0730.dango.ui.components.ShimmerBox
import com.manny0730.dango.ui.components.providerAccentColor
import com.manny0730.dango.ui.theme.DangoTheme
import java.util.Locale
import kotlin.math.abs
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

private val SWIPE_ACTION_TRAY_WIDTH = 132.dp
private val SWIPE_OVERVIEW_TRIGGER_DISTANCE = 68.dp
private val SWIPE_OVERVIEW_MAX_DRAG = 96.dp
// Combined with LazyColumn's 16.dp horizontal padding, this provides a 20.dp buffer away from
// Android's outer screen back edges without starving horizontal card swipes.
private val SWIPE_CARD_EDGE_GUARD = 4.dp
private val SWIPE_FLICK_VELOCITY = 560.dp
private val SWIPE_FLICK_MIN_DISTANCE = 28.dp
private val OVERVIEW_BADGE_SIZE = 38.dp

private enum class RowSwipeDirection {
    NONE,
    TO_ACTIONS,
    TO_OVERVIEW,
}

/**
 * Wraps [WatchlistRow] with bidirectional conflict-free card swipes:
 * - **Right-to-left:** reveals the anchored `Move` / `Remove` action tray.
 * - **Left-to-right:** reveals a centered Overview icon cue on the left edge and opens Media
 *   Overview past [SWIPE_OVERVIEW_TRIGGER_DISTANCE] (or brisk right flick) with a single haptic tick.
 */
@Composable
fun SwipeableWatchlistRow(
    item: ReconciledWatchlistItem,
    mode: WatchlistMode?,
    nowEpochSec: Long,
    isRevealed: Boolean,
    hasInlineUndo: Boolean,
    onRevealChange: (Boolean) -> Unit,
    onSwipeStart: () -> Unit,
    onRowClick: () -> Unit,
    onLongClick: () -> Unit,
    onOpenOverview: () -> Unit,
    onIncrementClick: () -> Unit,
    onUndoClick: () -> Unit,
    onMismatchClick: () -> Unit,
    onMoveActionClick: () -> Unit,
    onRemoveActionClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val density = LocalDensity.current
    val haptics = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val trayWidthPx = remember(density) { with(density) { SWIPE_ACTION_TRAY_WIDTH.toPx() } }
    val overviewTriggerPx = remember(density) { with(density) { SWIPE_OVERVIEW_TRIGGER_DISTANCE.toPx() } }
    val overviewMaxDragPx = remember(density) { with(density) { SWIPE_OVERVIEW_MAX_DRAG.toPx() } }
    val cardEdgeGuardPx = remember(density) { with(density) { SWIPE_CARD_EDGE_GUARD.toPx() } }
    val flickVelocityPx = remember(density) { with(density) { SWIPE_FLICK_VELOCITY.toPx() } }
    val flickMinDistPx = remember(density) { with(density) { SWIPE_FLICK_MIN_DISTANCE.toPx() } }
    val badgeSizePx = remember(density) { with(density) { OVERVIEW_BADGE_SIZE.toPx() } }
    val minBadgePaddingPx = remember(density) { with(density) { 10.dp.toPx() } }

    val offsetPxState = remember(item.groupId) { mutableFloatStateOf(0f) }
    var settleJob by remember(item.groupId) { mutableStateOf<Job?>(null) }
    val latestIsRevealed by rememberUpdatedState(isRevealed)
    val latestOnRevealChange by rememberUpdatedState(onRevealChange)
    val latestOnSwipeStart by rememberUpdatedState(onSwipeStart)
    val latestOnOpenOverview by rememberUpdatedState(onOpenOverview)

    fun animateOffsetTo(target: Float, initialVelocity: Float = 0f) {
        settleJob?.cancel()
        settleJob = scope.launch {
            animate(
                initialValue = offsetPxState.floatValue,
                targetValue = target,
                initialVelocity = initialVelocity,
                animationSpec = spring(
                    dampingRatio = Spring.DampingRatioNoBouncy,
                    stiffness = Spring.StiffnessMedium,
                ),
            ) { value, _ ->
                offsetPxState.floatValue = value
            }
        }
    }

    LaunchedEffect(isRevealed, trayWidthPx) {
        val target = if (isRevealed) -trayWidthPx else 0f
        if (abs(offsetPxState.floatValue - target) > 0.5f) {
            animateOffsetTo(target)
        }
    }

    val cardShape = MaterialTheme.shapes.medium

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(IntrinsicSize.Min)
            .clip(cardShape),
    ) {
        // Left-edge Overview icon cue shown while dragging left-to-right (never clips text).
        val currentOffset = offsetPxState.floatValue
        if (currentOffset > 1f) {
            val overviewFraction = (currentOffset / overviewTriggerPx).coerceIn(0f, 1f)
            val pastThreshold = currentOffset >= overviewTriggerPx
            Box(
                modifier = Modifier
                    .align(Alignment.CenterStart)
                    .fillMaxWidth()
                    .fillMaxHeight()
                    .background(
                        if (pastThreshold) {
                            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.72f)
                        } else {
                            MaterialTheme.colorScheme.surfaceContainerHigh
                        },
                    ),
                contentAlignment = Alignment.CenterStart,
            ) {
                Box(
                    modifier = Modifier
                        .size(OVERVIEW_BADGE_SIZE)
                        .graphicsLayer {
                            val centeredX = ((offsetPxState.floatValue - badgeSizePx) / 2f)
                                .coerceAtLeast(minBadgePaddingPx)
                            translationX = centeredX
                            val scale = if (pastThreshold) {
                                1.06f
                            } else {
                                0.72f + (0.28f * overviewFraction)
                            }
                            scaleX = scale
                            scaleY = scale
                            alpha = (overviewFraction * 1.35f).coerceIn(0.30f, 1f)
                        }
                        .clip(CircleShape)
                        .background(
                            if (pastThreshold) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.surfaceContainerHighest
                            },
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Info,
                        contentDescription = null,
                        tint = if (pastThreshold) {
                            MaterialTheme.colorScheme.onPrimary
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        modifier = Modifier.size(20.dp),
                    )
                }
            }
        }

        // Anchored non-destructive action tray revealed behind the right edge of the card.
        if (currentOffset < -1f || isRevealed) {
            Row(
                modifier = Modifier
                    .align(Alignment.CenterEnd)
                    .width(SWIPE_ACTION_TRAY_WIDTH)
                    .fillMaxHeight(),
            ) {
                Surface(
                    onClick = {
                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                        onRevealChange(false)
                        onMoveActionClick()
                    },
                    color = MaterialTheme.colorScheme.secondaryContainer,
                    contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight(),
                ) {
                    Column(
                        modifier = Modifier.fillMaxSize(),
                        verticalArrangement = Arrangement.Center,
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.SwapHoriz,
                            contentDescription = null,
                            modifier = Modifier.size(20.dp),
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = stringResource(R.string.row_action_move),
                            style = MaterialTheme.typography.labelSmall,
                            maxLines = 1,
                        )
                    }
                }

                Surface(
                    onClick = {
                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                        onRevealChange(false)
                        onRemoveActionClick()
                    },
                    color = MaterialTheme.colorScheme.errorContainer,
                    contentColor = MaterialTheme.colorScheme.onErrorContainer,
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight(),
                ) {
                    Column(
                        modifier = Modifier.fillMaxSize(),
                        verticalArrangement = Arrangement.Center,
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.DeleteOutline,
                            contentDescription = null,
                            modifier = Modifier.size(20.dp),
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = stringResource(R.string.row_action_remove),
                            style = MaterialTheme.typography.labelSmall,
                            maxLines = 1,
                        )
                    }
                }
            }
        }

        WatchlistRow(
            item = item,
            mode = mode,
            nowEpochSec = nowEpochSec,
            hasInlineUndo = hasInlineUndo,
            onRowClick = {
                if (isRevealed) {
                    onRevealChange(false)
                } else {
                    onRowClick()
                }
            },
            onLongClick = {
                onRevealChange(false)
                onLongClick()
            },
            onOpenOverview = {
                onRevealChange(false)
                onOpenOverview()
            },
            onIncrementClick = {
                if (isRevealed) {
                    onRevealChange(false)
                } else {
                    onIncrementClick()
                }
            },
            onUndoClick = {
                if (isRevealed) {
                    onRevealChange(false)
                }
                onUndoClick()
            },
            onMismatchClick = {
                if (isRevealed) {
                    onRevealChange(false)
                } else {
                    onMismatchClick()
                }
            },
            modifier = Modifier
                .fillMaxWidth()
                .graphicsLayer { translationX = offsetPxState.floatValue }
                .pointerInput(
                    item.groupId,
                    trayWidthPx,
                    overviewTriggerPx,
                    overviewMaxDragPx,
                    cardEdgeGuardPx,
                    flickVelocityPx,
                    flickMinDistPx,
                ) {
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        val startX = down.position.x
                        val width = size.width.toFloat()
                        val startedOpen = latestIsRevealed
                        val inHorizontalSafeZone =
                            startX >= cardEdgeGuardPx && startX <= (width - cardEdgeGuardPx)

                        if (!startedOpen && !inHorizontalSafeZone) {
                            return@awaitEachGesture
                        }

                        val touchSlop = viewConfiguration.touchSlop
                        val velocityTracker = VelocityTracker()
                        velocityTracker.addPosition(down.uptimeMillis, down.position)

                        var totalDx = 0f
                        var totalDy = 0f
                        var direction = RowSwipeDirection.NONE
                        var crossedOverviewThreshold = false

                        while (true) {
                            val event = awaitPointerEvent()
                            val change = event.changes.firstOrNull { it.id == down.id } ?: break
                            if (!change.pressed) break

                            val delta = change.positionChange()
                            velocityTracker.addPosition(change.uptimeMillis, change.position)

                            if (direction == RowSwipeDirection.NONE) {
                                totalDx += delta.x
                                totalDy += delta.y
                                val absX = abs(totalDx)
                                val absY = abs(totalDy)

                                if (absY > touchSlop && absY >= absX) {
                                    // Vertical LazyColumn scroll — yield immediately.
                                    break
                                }
                                if (absX > touchSlop && absX > absY * 1.25f) {
                                    direction = when {
                                        startedOpen -> RowSwipeDirection.TO_ACTIONS
                                        totalDx < 0f -> RowSwipeDirection.TO_ACTIONS
                                        else -> RowSwipeDirection.TO_OVERVIEW
                                    }
                                    settleJob?.cancel()
                                    latestOnSwipeStart()
                                    change.consume()
                                    val initialOffset = when (direction) {
                                        RowSwipeDirection.TO_ACTIONS -> {
                                            val base = if (startedOpen) -trayWidthPx else 0f
                                            (base + totalDx).coerceIn(-trayWidthPx, 0f)
                                        }

                                        RowSwipeDirection.TO_OVERVIEW -> {
                                            (totalDx * 0.9f).coerceIn(0f, overviewMaxDragPx)
                                        }

                                        RowSwipeDirection.NONE -> 0f
                                    }
                                    if (direction == RowSwipeDirection.TO_OVERVIEW &&
                                        initialOffset >= overviewTriggerPx &&
                                        !crossedOverviewThreshold
                                    ) {
                                        crossedOverviewThreshold = true
                                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                    }
                                    offsetPxState.floatValue = initialOffset
                                }
                            } else {
                                change.consume()
                                when (direction) {
                                    RowSwipeDirection.TO_ACTIONS -> {
                                        offsetPxState.floatValue =
                                            (offsetPxState.floatValue + delta.x).coerceIn(-trayWidthPx, 0f)
                                    }

                                    RowSwipeDirection.TO_OVERVIEW -> {
                                        val resistedDelta = if (offsetPxState.floatValue >= overviewTriggerPx) {
                                            delta.x * 0.30f
                                        } else {
                                            delta.x * 0.90f
                                        }
                                        val next = (offsetPxState.floatValue + resistedDelta)
                                            .coerceIn(0f, overviewMaxDragPx)
                                        if (next >= overviewTriggerPx && !crossedOverviewThreshold) {
                                            crossedOverviewThreshold = true
                                            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                        } else if (next < overviewTriggerPx * 0.85f) {
                                            crossedOverviewThreshold = false
                                        }
                                        offsetPxState.floatValue = next
                                    }

                                    RowSwipeDirection.NONE -> Unit
                                }
                            }
                        }

                        val velocityX = velocityTracker.calculateVelocity().x
                        when (direction) {
                            RowSwipeDirection.TO_ACTIONS -> {
                                val flickOpen = !startedOpen &&
                                    velocityX <= -flickVelocityPx &&
                                    offsetPxState.floatValue <= -flickMinDistPx
                                val flickClose = startedOpen &&
                                    velocityX >= flickVelocityPx
                                val shouldReveal = when {
                                    flickOpen -> true
                                    flickClose -> false
                                    startedOpen -> offsetPxState.floatValue < -trayWidthPx * 0.62f
                                    else -> offsetPxState.floatValue < -trayWidthPx * 0.32f
                                }
                                if (shouldReveal && !startedOpen) {
                                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                }
                                latestOnRevealChange(shouldReveal)
                                animateOffsetTo(
                                    target = if (shouldReveal) -trayWidthPx else 0f,
                                    initialVelocity = velocityX,
                                )
                            }

                            RowSwipeDirection.TO_OVERVIEW -> {
                                val flickOverview = velocityX >= flickVelocityPx &&
                                    offsetPxState.floatValue >= flickMinDistPx
                                val shouldOpen =
                                    offsetPxState.floatValue >= overviewTriggerPx || flickOverview
                                if (shouldOpen && !crossedOverviewThreshold) {
                                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                }
                                animateOffsetTo(target = 0f)
                                if (shouldOpen) {
                                    latestOnRevealChange(false)
                                    latestOnOpenOverview()
                                }
                            }

                            RowSwipeDirection.NONE -> Unit
                        }
                    }
                },
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun WatchlistRow(
    item: ReconciledWatchlistItem,
    mode: WatchlistMode?,
    nowEpochSec: Long,
    onRowClick: () -> Unit,
    onLongClick: () -> Unit,
    onIncrementClick: () -> Unit,
    onMismatchClick: () -> Unit,
    modifier: Modifier = Modifier,
    hasInlineUndo: Boolean = false,
    onUndoClick: () -> Unit = {},
    onOpenOverview: (() -> Unit)? = null,
) {
    val haptics = LocalHapticFeedback.current
    val mismatch = item.mismatch
    val isManga = item.mediaTypeKind == MediaTypeKind.MANGA
    val canIncrement = item.effectiveTotalEpisodes == null ||
        item.effectiveProgress < item.effectiveTotalEpisodes

    val targetProgressFraction = remember(item.effectiveProgress, item.effectiveTotalEpisodes) {
        val total = item.effectiveTotalEpisodes
        when {
            total != null && total > 0 -> (item.effectiveProgress.toFloat() / total.toFloat()).coerceIn(0f, 1f)
            item.effectiveProgress > 0 -> 0.18f
            else -> 0f
        }
    }
    val animatedProgressFraction by animateFloatAsState(
        targetValue = targetProgressFraction,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioNoBouncy,
            stiffness = Spring.StiffnessMedium,
        ),
        label = "watchlist_row_progress",
    )

    val ratioText = remember(item.effectiveProgress, item.effectiveTotalEpisodes) {
        val totalText = item.effectiveTotalEpisodes?.toString() ?: "?"
        "${item.effectiveProgress}/$totalText"
    }

    val formattedScore = remember(item.effectiveScoreNormalized10) {
        formatScoreDisplay(item.effectiveScoreNormalized10)
    }

    val formatLabel = remember(item.mediaFormat, item.mediaTypeKind) {
        WatchlistDisplayHelpers.formatMediaTypeLabel(item.mediaFormat, item.mediaTypeKind)
    }

    val airingInfo = remember(
        item.mediaTypeKind,
        item.nextAiringEpisode,
        item.nextAiringAtEpochSec,
        item.effectiveProgress,
        item.effectiveStatus,
        nowEpochSec,
    ) {
        if (item.mediaTypeKind == MediaTypeKind.ANIME) {
            WatchlistDisplayHelpers.computeAiringDisplayInfo(
                nextAiringEpisode = item.nextAiringEpisode,
                nextAiringAtEpochSec = item.nextAiringAtEpochSec,
                currentProgress = item.effectiveProgress,
                status = item.effectiveStatus,
                nowEpochSec = nowEpochSec,
            )
        } else {
            null
        }
    }

    val mismatchSummary = remember(mismatch, item.mediaTypeKind, mode) {
        mismatch?.let { formatMismatchInlineSummary(it, item.mediaTypeKind, mode) }
    }

    val incrementCd = stringResource(
        if (isManga) R.string.watchlist_increment_chapter_cd else R.string.watchlist_increment_cd,
        item.displayTitle,
    )
    val inlineUndoCd = stringResource(R.string.watchlist_inline_undo_cd, item.displayTitle)
    val repeatingLabel = stringResource(
        if (isManga) R.string.watchlist_rereading_short else R.string.watchlist_rewatching_short,
    )
    val moveActionLabel = stringResource(R.string.row_action_move)
    val overviewActionLabel = stringResource(R.string.row_action_open_overview_cd)

    val primaryColor = MaterialTheme.colorScheme.primary
    val secondaryTextColor = MaterialTheme.colorScheme.onSurfaceVariant

    val metadataText = remember(
        formatLabel,
        airingInfo,
        isManga,
        item.effectiveProgressVolumes,
        item.effectiveTotalVolumes,
        item.effectiveIsRewatching,
        repeatingLabel,
        formattedScore,
        primaryColor,
        secondaryTextColor,
    ) {
        buildAnnotatedString {
            var hasPrefix = false
            fun appendDot() {
                if (hasPrefix) {
                    withStyle(SpanStyle(color = secondaryTextColor)) { append(" · ") }
                }
                hasPrefix = true
            }

            if (formatLabel != null) {
                appendDot()
                withStyle(SpanStyle(color = secondaryTextColor)) { append(formatLabel) }
            }

            if (airingInfo != null) {
                appendDot()
                withStyle(SpanStyle(color = secondaryTextColor)) { append(airingInfo.countdownText) }
                if (airingInfo.episodesBehind > 0) {
                    withStyle(SpanStyle(color = secondaryTextColor)) { append(" · ") }
                    withStyle(SpanStyle(color = primaryColor, fontWeight = FontWeight.Medium)) {
                        append("${airingInfo.episodesBehind} behind")
                    }
                }
            } else if (isManga && (item.effectiveProgressVolumes > 0 || item.effectiveTotalVolumes != null)) {
                appendDot()
                val volText = if (item.effectiveTotalVolumes != null) {
                    "Vol ${item.effectiveProgressVolumes}/${item.effectiveTotalVolumes}"
                } else {
                    "Vol ${item.effectiveProgressVolumes}"
                }
                withStyle(SpanStyle(color = secondaryTextColor)) { append(volText) }
            }

            if (item.effectiveIsRewatching) {
                appendDot()
                withStyle(SpanStyle(color = primaryColor, fontWeight = FontWeight.Medium)) {
                    append(repeatingLabel)
                }
            }

            if (formattedScore != null) {
                appendDot()
                withStyle(SpanStyle(color = secondaryTextColor)) { append("★ $formattedScore") }
            }
        }
    }

    Surface(
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.medium)
            .combinedClickable(
                onClick = onRowClick,
                onLongClick = {
                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                    onLongClick()
                },
            )
            .semantics {
                customActions = buildList {
                    if (onOpenOverview != null) {
                        add(
                            CustomAccessibilityAction(label = overviewActionLabel) {
                                onOpenOverview()
                                true
                            },
                        )
                    }
                    add(
                        CustomAccessibilityAction(label = moveActionLabel) {
                            onLongClick()
                            true
                        },
                    )
                }
            },
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(IntrinsicSize.Min),
        ) {
            // Flush-left 2:3 cover poster anchored directly to the card's left/top/bottom edges.
            AnimePosterThumbnail(
                coverUrl = item.coverUrl,
                title = item.displayTitle,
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
                    .padding(start = 12.dp, top = 9.dp, end = 6.dp, bottom = 2.dp),
                verticalArrangement = Arrangement.SpaceBetween,
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(end = 6.dp)
                        .semantics(mergeDescendants = true) {},
                    verticalArrangement = Arrangement.spacedBy(3.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.Top,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Text(
                            text = item.displayTitle,
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )

                        if (item.singleSourceProvider != null) {
                            Text(
                                text = if (item.singleSourceProvider == AuthProvider.MAL) {
                                    stringResource(R.string.provider_mal_short)
                                } else {
                                    stringResource(R.string.provider_anilist_abbr)
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = providerAccentColor(item.singleSourceProvider),
                                maxLines = 1,
                                modifier = Modifier.padding(top = 3.dp),
                            )
                        } else if (item.isChained) {
                            Icon(
                                imageVector = Icons.Rounded.Link,
                                contentDescription = stringResource(R.string.watchlist_chained_cd),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier
                                    .padding(top = 3.dp)
                                    .size(14.dp),
                            )
                        }

                        if (item.hasPendingSync) {
                            Icon(
                                imageVector = Icons.Rounded.CloudQueue,
                                contentDescription = stringResource(R.string.watchlist_pending_sync_cd),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier
                                    .padding(top = 3.dp)
                                    .size(14.dp),
                            )
                        }
                    }

                    if (metadataText.isNotEmpty()) {
                        Text(
                            text = metadataText,
                            style = MaterialTheme.typography.bodySmall.copy(
                                fontFeatureSettings = "tnum",
                            ),
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }

                    if (mismatchSummary != null) {
                        Row(
                            modifier = Modifier
                                .clip(MaterialTheme.shapes.extraSmall)
                                .clickable(onClick = onMismatchClick)
                                .padding(vertical = 1.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.SyncProblem,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.tertiary,
                                modifier = Modifier.size(13.dp),
                            )
                            Text(
                                text = mismatchSummary,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.tertiary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }

                // Bottom row: slim progress bar on left + optional inline Undo + compact `12/25 +`
                // trigger on right (both inside 48.dp minimum accessible touch targets).
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    LinearProgressIndicator(
                        progress = { animatedProgressFraction },
                        modifier = Modifier
                            .weight(1f)
                            .height(4.dp)
                            .clip(RoundedCornerShape(2.dp)),
                        color = if (item.effectiveStatus == UnifiedWatchStatus.COMPLETED) {
                            MaterialTheme.colorScheme.secondary
                        } else {
                            MaterialTheme.colorScheme.primary
                        },
                        trackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                        strokeCap = StrokeCap.Round,
                        drawStopIndicator = {},
                    )

                    AnimatedVisibility(
                        visible = hasInlineUndo,
                        enter = expandHorizontally(
                            animationSpec = spring(
                                dampingRatio = Spring.DampingRatioNoBouncy,
                                stiffness = Spring.StiffnessMedium,
                            ),
                            expandFrom = Alignment.End,
                        ) + fadeIn(animationSpec = tween(durationMillis = 120)),
                        exit = shrinkHorizontally(
                            animationSpec = spring(
                                dampingRatio = Spring.DampingRatioNoBouncy,
                                stiffness = Spring.StiffnessMedium,
                            ),
                            shrinkTowards = Alignment.End,
                        ) + fadeOut(animationSpec = tween(durationMillis = 120)),
                    ) {
                        InlineUndoAction(
                            contentDescription = inlineUndoCd,
                            onClick = {
                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onUndoClick()
                            },
                        )
                    }

                    if (canIncrement && item.effectiveStatus != UnifiedWatchStatus.COMPLETED) {
                        Box(
                            contentAlignment = Alignment.CenterEnd,
                            modifier = Modifier
                                .widthIn(min = 48.dp)
                                .heightIn(min = 48.dp)
                                .clip(MaterialTheme.shapes.small)
                                .clickable(onClick = {
                                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                    onIncrementClick()
                                })
                                .semantics { contentDescription = incrementCd }
                                .padding(horizontal = 6.dp),
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(3.dp),
                            ) {
                                Text(
                                    text = ratioText,
                                    style = MaterialTheme.typography.labelMedium.copy(
                                        fontWeight = FontWeight.SemiBold,
                                        fontFeatureSettings = "tnum",
                                    ),
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    softWrap = false,
                                )
                                Icon(
                                    imageVector = Icons.Rounded.Add,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(16.dp),
                                )
                            }
                        }
                    } else {
                        Box(
                            contentAlignment = Alignment.CenterEnd,
                            modifier = Modifier
                                .heightIn(min = 34.dp)
                                .padding(horizontal = 6.dp),
                        ) {
                            Text(
                                text = ratioText,
                                style = MaterialTheme.typography.labelMedium.copy(
                                    fontWeight = FontWeight.Medium,
                                    fontFeatureSettings = "tnum",
                                ),
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                softWrap = false,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun InlineUndoAction(
    contentDescription: String,
    onClick: () -> Unit,
) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .widthIn(min = 48.dp)
            .heightIn(min = 48.dp)
            .clip(MaterialTheme.shapes.small)
            .clickable(onClick = onClick)
            .semantics { this.contentDescription = contentDescription },
    ) {
        Surface(
            shape = CircleShape,
            color = MaterialTheme.colorScheme.secondaryContainer,
            contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
            modifier = Modifier.height(26.dp),
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.Undo,
                    contentDescription = null,
                    modifier = Modifier.size(13.dp),
                )
                Text(
                    text = stringResource(R.string.action_undo),
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontWeight = FontWeight.SemiBold,
                    ),
                    maxLines = 1,
                    softWrap = false,
                )
            }
        }
    }
}

@Composable
fun WatchlistTombstoneRow(
    tombstone: ListTombstoneUi,
    onUndo: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val haptics = LocalHapticFeedback.current
    val dismissCd = stringResource(R.string.watchlist_tombstone_dismiss_cd)

    Surface(
        onClick = onDismiss,
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)),
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 52.dp)
            .semantics { contentDescription = dismissCd },
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 14.dp, end = 6.dp, top = 2.dp, bottom = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Icon(
                imageVector = if (tombstone.isRemoval) {
                    Icons.Rounded.DeleteOutline
                } else {
                    Icons.Rounded.SwapHoriz
                },
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(17.dp),
            )
            Text(
                text = tombstone.message,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            TextButton(
                onClick = {
                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onUndo()
                },
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                modifier = Modifier.heightIn(min = 48.dp),
            ) {
                Text(
                    text = stringResource(R.string.action_undo),
                    style = MaterialTheme.typography.labelLarge,
                    maxLines = 1,
                    softWrap = false,
                )
            }
        }
    }
}

@Composable
fun AnimePosterThumbnail(
    coverUrl: String?,
    title: String,
    modifier: Modifier = Modifier,
    flushToCardEdge: Boolean = false,
) {
    val context = LocalContext.current
    val density = LocalDensity.current
    val targetWidthPx = remember(density) { with(density) { 96.dp.roundToPx() } }
    val targetHeightPx = remember(density) { with(density) { 144.dp.roundToPx() } }

    val boxModifier = if (flushToCardEdge) {
        modifier.background(MaterialTheme.colorScheme.surfaceContainerHigh)
    } else {
        modifier
            .clip(MaterialTheme.shapes.small)
            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
    }

    Box(
        modifier = boxModifier,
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
fun WatchlistRowSkeleton(modifier: Modifier = Modifier) {
    Surface(
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.medium),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(IntrinsicSize.Min),
        ) {
            ShimmerBox(
                modifier = Modifier
                    .width(76.dp)
                    .aspectRatio(2f / 3f),
                shape = RoundedCornerShape(0.dp),
            )
            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .padding(horizontal = 12.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.SpaceBetween,
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    ShimmerBox(
                        modifier = Modifier
                            .fillMaxWidth(0.82f)
                            .height(16.dp),
                        shape = MaterialTheme.shapes.extraSmall,
                    )
                    ShimmerBox(
                        modifier = Modifier
                            .fillMaxWidth(0.55f)
                            .height(12.dp),
                        shape = MaterialTheme.shapes.extraSmall,
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    ShimmerBox(
                        modifier = Modifier
                            .weight(1f)
                            .height(4.dp),
                        shape = RoundedCornerShape(2.dp),
                    )
                    ShimmerBox(
                        modifier = Modifier
                            .width(48.dp)
                            .height(16.dp),
                        shape = MaterialTheme.shapes.extraSmall,
                    )
                }
            }
        }
    }
}

internal fun formatScoreDisplay(normalized10: Double): String? {
    if (normalized10 <= 0.0) return null
    val isWhole = abs(normalized10 - normalized10.toInt().toDouble()) < 0.05
    return if (isWhole) {
        normalized10.toInt().toString()
    } else {
        String.format(Locale.US, "%.1f", normalized10)
    }
}

internal fun formatMismatchInlineSummary(
    mismatch: MismatchInfo,
    mediaTypeKind: MediaTypeKind = MediaTypeKind.ANIME,
    mode: WatchlistMode? = WatchlistMode.MERGED,
): String {
    val unitLower = if (mediaTypeKind == MediaTypeKind.MANGA) "ch" else "ep"
    val unitTitle = if (mediaTypeKind == MediaTypeKind.MANGA) "Ch" else "Ep"
    return when {
        mismatch.hasEpisodeCountMismatch -> {
            val malCount = mismatch.malTotalEpisodes?.toString() ?: "?"
            val alCount = mismatch.anilistTotalEpisodes?.toString() ?: "?"
            "MAL $malCount $unitLower · AL $alCount $unitLower"
        }

        mismatch.hasProgressDivergence -> {
            "MAL $unitTitle ${mismatch.malProgress} · AL $unitTitle ${mismatch.anilistProgress}"
        }

        mismatch.hasStatusDivergence -> {
            val malLabel = WatchlistDisplayHelpers.shortStatusLabel(mismatch.malStatus, mode, mediaTypeKind)
            val alLabel = WatchlistDisplayHelpers.shortStatusLabel(mismatch.anilistStatus, mode, mediaTypeKind)
            "MAL $malLabel · AL $alLabel"
        }

        else -> ""
    }
}

@Preview(name = "Watchlist Rows Light", showBackground = true)
@Preview(
    name = "Watchlist Rows Dark",
    showBackground = true,
    uiMode = Configuration.UI_MODE_NIGHT_YES,
)
@Composable
private fun WatchlistRowPreview() {
    val now = 1_700_000_000L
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
    val baseItem = ReconciledWatchlistItem(
        groupId = "auto:ANIME:mal:52991",
        mediaTypeKind = MediaTypeKind.ANIME,
        displayTitle = "Frieren: Beyond Journey's End",
        coverUrl = null,
        mediaFormat = "ONA",
        effectiveStatus = UnifiedWatchStatus.WATCHING,
        effectiveProgress = 9,
        effectiveTotalEpisodes = 28,
        effectiveScoreNormalized10 = 9.0,
        effectiveIsRewatching = false,
        updatedAtEpochSec = 100L,
        nextAiringEpisode = 11,
        nextAiringAtEpochSec = now + (6 * 86_400L) + (14 * 3_600L),
        primaryDisplayProvider = AuthProvider.ANILIST,
        malParts = listOf(LinkedProviderPart(sampleEntry)),
        anilistParts = listOf(LinkedProviderPart(sampleEntry.copy(provider = AuthProvider.ANILIST))),
        mismatch = null,
        isManualOverride = false,
        isExplicitlyUnlinked = false,
        hasPendingSync = false,
        singleSourceProvider = null,
    )
    val mismatchedItem = baseItem.copy(
        groupId = "auto:ANIME:mal:2",
        displayTitle = "Mushoku Tensei: Jobless Reincarnation Season 2",
        mediaFormat = "TV",
        nextAiringEpisode = null,
        nextAiringAtEpochSec = null,
        effectiveProgress = 12,
        effectiveTotalEpisodes = 24,
        mismatch = MismatchInfo(
            hasEpisodeCountMismatch = true,
            malTotalEpisodes = 12,
            anilistTotalEpisodes = 24,
            hasProgressDivergence = false,
            hasStatusDivergence = false,
            malProgress = 12,
            anilistProgress = 12,
            malStatus = UnifiedWatchStatus.WATCHING,
            anilistStatus = UnifiedWatchStatus.WATCHING,
            malIsRewatching = false,
            anilistIsRewatching = false,
        ),
    )

    DangoTheme(dynamicColor = false) {
        Surface(color = MaterialTheme.colorScheme.surface) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                WatchlistRow(
                    item = baseItem,
                    mode = WatchlistMode.MERGED,
                    nowEpochSec = now,
                    onRowClick = {},
                    onLongClick = {},
                    onIncrementClick = {},
                    onMismatchClick = {},
                )
                WatchlistRow(
                    item = mismatchedItem,
                    mode = WatchlistMode.MERGED,
                    nowEpochSec = now,
                    onRowClick = {},
                    onLongClick = {},
                    onIncrementClick = {},
                    onMismatchClick = {},
                )
            }
        }
    }
}
