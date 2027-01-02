package com.manny0730.dango.ui.profile

import android.content.res.Configuration
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.CloudQueue
import androidx.compose.material.icons.rounded.SyncProblem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.manny0730.dango.R
import com.manny0730.dango.core.database.MediaTypeKind
import com.manny0730.dango.core.database.ProviderAnimeEntryEntity
import com.manny0730.dango.core.database.UnifiedWatchStatus
import com.manny0730.dango.core.security.AuthProvider
import com.manny0730.dango.data.list.LinkedProviderPart
import com.manny0730.dango.data.list.MismatchInfo
import com.manny0730.dango.data.list.ReconciledWatchlistItem
import com.manny0730.dango.data.list.SyncMismatchEntry
import com.manny0730.dango.data.list.WatchlistDisplayHelpers
import com.manny0730.dango.data.list.WatchlistMode
import com.manny0730.dango.ui.components.TransientStatusBar
import com.manny0730.dango.ui.components.providerAccentColor
import com.manny0730.dango.ui.theme.DangoTheme
import com.manny0730.dango.ui.watchlist.AnimePosterThumbnail
import com.manny0730.dango.ui.watchlist.TransientStatusNotice

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SyncHealthScreen(
    uiState: SyncHealthUiState,
    statusNotice: TransientStatusNotice?,
    onDismissStatusNotice: () -> Unit,
    onNavigateBack: () -> Unit,
    onSelectMediaFilter: (SyncHealthMediaFilter) -> Unit,
    onRetryPendingSync: () -> Unit,
    onUseProvider: (ReconciledWatchlistItem, AuthProvider) -> Unit,
    onOpenQuickEdit: (ReconciledWatchlistItem) -> Unit,
    onOpenSplitCourSheet: (ReconciledWatchlistItem) -> Unit,
    onOpenOverview: (ReconciledWatchlistItem) -> Unit,
    modifier: Modifier = Modifier,
) {
    val haptics = LocalHapticFeedback.current
    val isBusy = uiState.isRetryingPending || uiState.resolvingGroupIds.isNotEmpty()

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
                                text = stringResource(R.string.sync_health_title),
                                style = MaterialTheme.typography.titleLarge,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            if (uiState.allMismatches.isNotEmpty()) {
                                Text(
                                    text = stringResource(
                                        R.string.profile_sync_health_mismatches,
                                        uiState.allMismatches.size,
                                    ),
                                    style = MaterialTheme.typography.labelMedium.copy(
                                        fontFeatureSettings = "tnum",
                                    ),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                )
                            }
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
                if (isBusy) {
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
            }
        },
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
        ) {
            if (uiState.pendingMutationCount > 0) {
                PendingMutationsBanner(
                    pendingCount = uiState.pendingMutationCount,
                    isRetrying = uiState.isRetryingPending,
                    onRetryClick = {
                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                        onRetryPendingSync()
                    },
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
                )
            }

            if (uiState.showMediaFilter) {
                SyncHealthMediaFilterRow(
                    selected = uiState.effectiveMediaFilter,
                    totalCount = uiState.allMismatches.size,
                    animeCount = uiState.animeMismatchCount,
                    mangaCount = uiState.mangaMismatchCount,
                    onSelect = { filter ->
                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onSelectMediaFilter(filter)
                    },
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                )
            }

            if (uiState.visibleMismatches.isEmpty()) {
                SyncHealthEmptyState(
                    hasPendingMutations = uiState.pendingMutationCount > 0,
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                )
            } else {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    contentPadding = PaddingValues(
                        start = 16.dp,
                        top = 6.dp,
                        end = 16.dp,
                        bottom = 28.dp,
                    ),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    items(
                        items = uiState.visibleMismatches,
                        key = { it.item.groupId },
                        contentType = {
                            if (it.hasProgressOrStatusDivergence) {
                                "sync_mismatch_divergence"
                            } else {
                                "sync_mismatch_split_cour"
                            }
                        },
                    ) { entry ->
                        val isResolving = entry.item.groupId in uiState.resolvingGroupIds
                        SyncMismatchRowCard(
                            entry = entry,
                            isResolving = isResolving,
                            onUseMal = {
                                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                onUseProvider(entry.item, AuthProvider.MAL)
                            },
                            onUseAniList = {
                                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                onUseProvider(entry.item, AuthProvider.ANILIST)
                            },
                            onEdit = {
                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onOpenQuickEdit(entry.item)
                            },
                            onSyncAndLink = {
                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onOpenSplitCourSheet(entry.item)
                            },
                            onOpenOverview = { onOpenOverview(entry.item) },
                            modifier = Modifier.animateItem(),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun PendingMutationsBanner(
    pendingCount: Int,
    isRetrying: Boolean,
    onRetryClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        modifier = modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 12.dp, end = 8.dp, top = 4.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Icon(
                imageVector = Icons.Rounded.CloudQueue,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.tertiary,
                modifier = Modifier.size(18.dp),
            )
            Text(
                text = stringResource(R.string.sync_health_pending_banner, pendingCount),
                style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            Box(
                modifier = Modifier.heightIn(min = 48.dp),
                contentAlignment = Alignment.Center,
            ) {
                FilledTonalButton(
                    onClick = onRetryClick,
                    enabled = !isRetrying,
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp),
                    modifier = Modifier.height(36.dp),
                ) {
                    Text(
                        text = stringResource(R.string.sync_health_retry_sync),
                        style = MaterialTheme.typography.labelLarge,
                        maxLines = 1,
                        softWrap = false,
                    )
                }
            }
        }
    }
}

@Composable
private fun SyncHealthMediaFilterRow(
    selected: SyncHealthMediaFilter,
    totalCount: Int,
    animeCount: Int,
    mangaCount: Int,
    onSelect: (SyncHealthMediaFilter) -> Unit,
    modifier: Modifier = Modifier,
) {
    val options = remember {
        listOf(
            SyncHealthMediaFilter.ALL,
            SyncHealthMediaFilter.ANIME,
            SyncHealthMediaFilter.MANGA,
        )
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp),
        contentAlignment = Alignment.Center,
    ) {
        SingleChoiceSegmentedButtonRow(
            modifier = Modifier
                .fillMaxWidth()
                .height(36.dp),
        ) {
            options.forEachIndexed { index, option ->
                val isSelected = option == selected
                val label = when (option) {
                    SyncHealthMediaFilter.ALL -> "${stringResource(R.string.status_all)} ($totalCount)"
                    SyncHealthMediaFilter.ANIME -> "${stringResource(R.string.nav_anime)} ($animeCount)"
                    SyncHealthMediaFilter.MANGA -> "${stringResource(R.string.nav_manga)} ($mangaCount)"
                }
                SegmentedButton(
                    selected = isSelected,
                    onClick = { if (!isSelected) onSelect(option) },
                    shape = SegmentedButtonDefaults.itemShape(index = index, count = options.size),
                    icon = {},
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                    modifier = Modifier.height(36.dp),
                ) {
                    Text(
                        text = label,
                        style = MaterialTheme.typography.labelMedium.copy(
                            fontFeatureSettings = "tnum",
                        ),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SyncMismatchRowCard(
    entry: SyncMismatchEntry,
    isResolving: Boolean,
    onUseMal: () -> Unit,
    onUseAniList: () -> Unit,
    onEdit: () -> Unit,
    onSyncAndLink: () -> Unit,
    onOpenOverview: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val item = entry.item
    val mismatch = entry.mismatch
    val isManga = item.mediaTypeKind == MediaTypeKind.MANGA
    val unitLower = if (isManga) "ch" else "ep"

    val kindLabel = stringResource(if (isManga) R.string.nav_manga else R.string.nav_anime)
    val formatLabel = remember(item.mediaFormat, item.mediaTypeKind) {
        WatchlistDisplayHelpers.formatMediaTypeLabel(item.mediaFormat, item.mediaTypeKind)
    }
    val typeLine = remember(kindLabel, formatLabel) {
        if (formatLabel != null && !formatLabel.equals(kindLabel, ignoreCase = true)) {
            "$kindLabel · $formatLabel"
        } else {
            kindLabel
        }
    }

    val malStatusLabel = remember(mismatch.malStatus, item.mediaTypeKind) {
        WatchlistDisplayHelpers.statusDisplayLabel(
            status = mismatch.malStatus,
            mode = WatchlistMode.MERGED,
            mediaTypeKind = item.mediaTypeKind,
        )
    }
    val alStatusLabel = remember(mismatch.anilistStatus, item.mediaTypeKind) {
        WatchlistDisplayHelpers.statusDisplayLabel(
            status = mismatch.anilistStatus,
            mode = WatchlistMode.MERGED,
            mediaTypeKind = item.mediaTypeKind,
        )
    }
    val repeatingLabel = stringResource(
        if (isManga) R.string.watchlist_rereading_short else R.string.watchlist_rewatching_short,
    )
    val showRewatchDiff = mismatch.malIsRewatching != mismatch.anilistIsRewatching

    val malLineBody = remember(
        entry.hasProgressOrStatusDivergence,
        mismatch,
        malStatusLabel,
        showRewatchDiff,
        repeatingLabel,
        unitLower,
    ) {
        if (entry.hasProgressOrStatusDivergence) {
            val totalStr = mismatch.malTotalEpisodes?.toString() ?: "?"
            val base = "$malStatusLabel · ${mismatch.malProgress}/$totalStr"
            if (showRewatchDiff && mismatch.malIsRewatching) "$base · $repeatingLabel" else base
        } else {
            val totalStr = mismatch.malTotalEpisodes?.toString() ?: "?"
            "$totalStr $unitLower · $malStatusLabel"
        }
    }

    val alLineBody = remember(
        entry.hasProgressOrStatusDivergence,
        mismatch,
        alStatusLabel,
        showRewatchDiff,
        repeatingLabel,
        unitLower,
    ) {
        if (entry.hasProgressOrStatusDivergence) {
            val totalStr = mismatch.anilistTotalEpisodes?.toString() ?: "?"
            val base = "$alStatusLabel · ${mismatch.anilistProgress}/$totalStr"
            if (showRewatchDiff && mismatch.anilistIsRewatching) "$base · $repeatingLabel" else base
        } else {
            val totalStr = mismatch.anilistTotalEpisodes?.toString() ?: "?"
            "$totalStr $unitLower · $alStatusLabel"
        }
    }

    val combinedTotalCue = remember(entry.hasCombinedMismatch, mismatch, unitLower) {
        if (entry.hasCombinedMismatch) {
            val malCount = mismatch.malTotalEpisodes?.toString() ?: "?"
            val alCount = mismatch.anilistTotalEpisodes?.toString() ?: "?"
            "MAL $malCount $unitLower · AL $alCount $unitLower"
        } else {
            null
        }
    }

    val malAccent = providerAccentColor(AuthProvider.MAL)
    val alAccent = providerAccentColor(AuthProvider.ANILIST)
    val valueColor = MaterialTheme.colorScheme.onSurface

    Surface(
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.medium),
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            // Top poster + title + 2-line provider divergence readout
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(IntrinsicSize.Min)
                    .clickable(onClick = onOpenOverview),
            ) {
                AnimePosterThumbnail(
                    coverUrl = item.coverUrl,
                    title = item.displayTitle,
                    flushToCardEdge = true,
                    modifier = Modifier
                        .width(74.dp)
                        .aspectRatio(2f / 3f)
                        .fillMaxHeight(),
                )

                Column(
                    modifier = Modifier
                        .weight(1f)
                        .padding(horizontal = 12.dp, vertical = 10.dp)
                        .semantics(mergeDescendants = true) {},
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Text(
                        text = item.displayTitle,
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )

                    Text(
                        text = typeLine,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )

                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        ProviderComparisonLine(
                            prefix = stringResource(R.string.provider_mal_short),
                            prefixColor = malAccent,
                            body = malLineBody,
                            bodyColor = valueColor,
                        )
                        ProviderComparisonLine(
                            prefix = stringResource(R.string.provider_anilist_abbr),
                            prefixColor = alAccent,
                            body = alLineBody,
                            bodyColor = valueColor,
                        )
                    }

                    if (combinedTotalCue != null) {
                        Row(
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
                                text = stringResource(
                                    R.string.sync_health_totals_differ_cue,
                                    combinedTotalCue,
                                ),
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontFeatureSettings = "tnum",
                                ),
                                color = MaterialTheme.colorScheme.tertiary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }

            HorizontalDivider(
                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f),
            )

            // Compact resolution controls (36.dp visual height inside 48.dp hit targets)
            FlowRow(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 10.dp, vertical = 2.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(0.dp),
            ) {
                if (entry.hasProgressOrStatusDivergence) {
                    CompactActionHitTarget {
                        FilledTonalButton(
                            onClick = onUseMal,
                            enabled = !isResolving,
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp),
                            modifier = Modifier.height(36.dp),
                        ) {
                            Text(
                                text = stringResource(R.string.sync_health_use_mal),
                                style = MaterialTheme.typography.labelLarge,
                                maxLines = 1,
                                softWrap = false,
                            )
                        }
                    }
                    CompactActionHitTarget {
                        FilledTonalButton(
                            onClick = onUseAniList,
                            enabled = !isResolving,
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp),
                            modifier = Modifier.height(36.dp),
                        ) {
                            Text(
                                text = stringResource(R.string.sync_health_use_al),
                                style = MaterialTheme.typography.labelLarge,
                                maxLines = 1,
                                softWrap = false,
                            )
                        }
                    }
                    CompactActionHitTarget {
                        OutlinedButton(
                            onClick = onEdit,
                            enabled = !isResolving,
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp),
                            modifier = Modifier.height(36.dp),
                        ) {
                            Text(
                                text = stringResource(R.string.sync_health_edit),
                                style = MaterialTheme.typography.labelLarge,
                                maxLines = 1,
                                softWrap = false,
                            )
                        }
                    }
                    CompactActionHitTarget {
                        TextButton(
                            onClick = onSyncAndLink,
                            enabled = !isResolving,
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp),
                            modifier = Modifier.height(36.dp),
                        ) {
                            Text(
                                text = stringResource(R.string.overview_sync_and_link),
                                style = MaterialTheme.typography.labelLarge,
                                maxLines = 1,
                                softWrap = false,
                            )
                        }
                    }
                } else {
                    CompactActionHitTarget {
                        FilledTonalButton(
                            onClick = onSyncAndLink,
                            enabled = !isResolving,
                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 0.dp),
                            modifier = Modifier.height(36.dp),
                        ) {
                            Text(
                                text = stringResource(R.string.overview_sync_and_link),
                                style = MaterialTheme.typography.labelLarge,
                                maxLines = 1,
                                softWrap = false,
                            )
                        }
                    }
                    CompactActionHitTarget {
                        OutlinedButton(
                            onClick = onEdit,
                            enabled = !isResolving,
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp),
                            modifier = Modifier.height(36.dp),
                        ) {
                            Text(
                                text = stringResource(R.string.sync_health_edit),
                                style = MaterialTheme.typography.labelLarge,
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
private fun CompactActionHitTarget(
    content: @Composable () -> Unit,
) {
    Box(
        modifier = Modifier.heightIn(min = 48.dp),
        contentAlignment = Alignment.Center,
    ) {
        content()
    }
}

@Composable
private fun ProviderComparisonLine(
    prefix: String,
    prefixColor: androidx.compose.ui.graphics.Color,
    body: String,
    bodyColor: androidx.compose.ui.graphics.Color,
) {
    val line = remember(prefix, prefixColor, body, bodyColor) {
        buildAnnotatedString {
            withStyle(SpanStyle(color = prefixColor, fontWeight = FontWeight.SemiBold)) {
                append("$prefix: ")
            }
            withStyle(SpanStyle(color = bodyColor)) {
                append(body)
            }
        }
    }
    Text(
        text = line,
        style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
    )
}

@Composable
private fun SyncHealthEmptyState(
    hasPendingMutations: Boolean,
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
                imageVector = Icons.Rounded.CheckCircle,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.secondary,
                modifier = Modifier.size(36.dp),
            )
            Text(
                text = stringResource(
                    if (hasPendingMutations) {
                        R.string.sync_health_empty_no_mismatches
                    } else {
                        R.string.sync_health_empty_all_synced
                    },
                ),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
                textAlign = TextAlign.Center,
            )
        }
    }
}

@Preview(name = "Sync Health Light", showBackground = true, showSystemUi = true)
@Preview(
    name = "Sync Health Dark",
    showBackground = true,
    showSystemUi = true,
    uiMode = Configuration.UI_MODE_NIGHT_YES,
)
@Composable
private fun SyncHealthScreenPreview() {
    val sampleMal = ProviderAnimeEntryEntity(
        provider = AuthProvider.MAL,
        mediaTypeKind = MediaTypeKind.ANIME,
        providerMediaId = 1001L,
        idMal = 1001L,
        titleRomaji = "Mushoku Tensei II",
        totalEpisodes = 12,
        mediaType = "TV",
        userStatus = UnifiedWatchStatus.WATCHING,
        progress = 10,
        scoreRaw = 8.0,
        scoreNormalized10 = 8.0,
    )
    val sampleAl = sampleMal.copy(
        provider = AuthProvider.ANILIST,
        providerMediaId = 2001L,
        totalEpisodes = 24,
        userStatus = UnifiedWatchStatus.COMPLETED,
        progress = 12,
    )
    val combinedMismatch = MismatchInfo(
        hasEpisodeCountMismatch = true,
        malTotalEpisodes = 12,
        anilistTotalEpisodes = 24,
        hasProgressDivergence = true,
        hasStatusDivergence = true,
        malProgress = 10,
        anilistProgress = 12,
        malStatus = UnifiedWatchStatus.WATCHING,
        anilistStatus = UnifiedWatchStatus.COMPLETED,
        malIsRewatching = false,
        anilistIsRewatching = false,
    )
    val splitCourOnly = MismatchInfo(
        hasEpisodeCountMismatch = true,
        malTotalEpisodes = 12,
        anilistTotalEpisodes = 24,
        hasProgressDivergence = false,
        hasStatusDivergence = false,
        malProgress = 12,
        anilistProgress = 12,
        malStatus = UnifiedWatchStatus.COMPLETED,
        anilistStatus = UnifiedWatchStatus.COMPLETED,
        malIsRewatching = false,
        anilistIsRewatching = false,
    )
    val item1 = ReconciledWatchlistItem(
        groupId = "auto:ANIME:mal:1001",
        mediaTypeKind = MediaTypeKind.ANIME,
        displayTitle = "Mushoku Tensei: Jobless Reincarnation Season 2",
        coverUrl = null,
        mediaFormat = "TV",
        effectiveStatus = UnifiedWatchStatus.WATCHING,
        effectiveProgress = 10,
        effectiveTotalEpisodes = 24,
        effectiveScoreNormalized10 = 8.0,
        effectiveIsRewatching = false,
        updatedAtEpochSec = 200L,
        primaryDisplayProvider = AuthProvider.ANILIST,
        malParts = listOf(LinkedProviderPart(sampleMal)),
        anilistParts = listOf(LinkedProviderPart(sampleAl)),
        mismatch = combinedMismatch,
        isManualOverride = false,
        isExplicitlyUnlinked = false,
        hasPendingSync = false,
        singleSourceProvider = null,
    )
    val item2 = item1.copy(
        groupId = "auto:MANGA:mal:2002",
        mediaTypeKind = MediaTypeKind.MANGA,
        displayTitle = "Vagabond",
        mediaFormat = "MANGA",
        mismatch = splitCourOnly,
    )
    DangoTheme(dynamicColor = false) {
        SyncHealthScreen(
            uiState = SyncHealthUiState(
                allMismatches = listOf(
                    SyncMismatchEntry(item = item1, mismatch = combinedMismatch),
                    SyncMismatchEntry(item = item2, mismatch = splitCourOnly),
                ),
                pendingMutationCount = 2,
            ),
            statusNotice = null,
            onDismissStatusNotice = {},
            onNavigateBack = {},
            onSelectMediaFilter = {},
            onRetryPendingSync = {},
            onUseProvider = { _, _ -> },
            onOpenQuickEdit = {},
            onOpenSplitCourSheet = {},
            onOpenOverview = {},
        )
    }
}
