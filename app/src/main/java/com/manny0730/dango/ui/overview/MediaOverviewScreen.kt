package com.manny0730.dango.ui.overview

import android.content.res.Configuration
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.SyncProblem
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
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
import com.manny0730.dango.core.preferences.TitleLanguagePreference
import com.manny0730.dango.core.preferences.TitleResolver
import com.manny0730.dango.core.security.AuthProvider
import com.manny0730.dango.data.catalog.CatalogDtoMapper
import com.manny0730.dango.data.catalog.CatalogMediaItem
import com.manny0730.dango.data.catalog.MediaOverviewDetail
import com.manny0730.dango.data.list.LinkedProviderPart
import com.manny0730.dango.data.list.ReconciledWatchlistItem
import com.manny0730.dango.data.list.WatchlistDisplayHelpers
import com.manny0730.dango.data.list.WatchlistMode
import com.manny0730.dango.ui.components.ShimmerBox
import com.manny0730.dango.ui.components.TransientStatusBar
import com.manny0730.dango.ui.components.providerAccentColor
import com.manny0730.dango.ui.components.providerDisplayName
import com.manny0730.dango.ui.theme.DangoTheme
import com.manny0730.dango.ui.watchlist.CatalogErrorUi
import com.manny0730.dango.ui.watchlist.MediaOverviewUiState
import com.manny0730.dango.ui.watchlist.TransientStatusNotice
import com.manny0730.dango.ui.watchlist.formatMismatchInlineSummary
import com.manny0730.dango.ui.watchlist.formatScoreDisplay
import kotlinx.coroutines.delay

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun MediaOverviewScreen(
    item: ReconciledWatchlistItem?,
    seedCatalogItem: CatalogMediaItem?,
    mode: WatchlistMode?,
    overviewState: MediaOverviewUiState,
    statusNotice: TransientStatusNotice?,
    onDismissStatusNotice: () -> Unit,
    onNavigateBack: () -> Unit,
    onRetryDetail: () -> Unit,
    onOpenQuickEdit: () -> Unit,
    onOpenSyncAndLink: () -> Unit,
    onRequestAddToList: (CatalogMediaItem) -> Unit,
    modifier: Modifier = Modifier,
    titleLanguage: TitleLanguagePreference = TitleLanguagePreference.ENGLISH,
) {
    val haptics = LocalHapticFeedback.current
    val mediaTypeKind = item?.mediaTypeKind
        ?: seedCatalogItem?.mediaTypeKind
        ?: overviewState.mediaTypeKind
        ?: MediaTypeKind.ANIME
    val isManga = mediaTypeKind == MediaTypeKind.MANGA
    val detail = overviewState.detail

    val nowEpochSec by produceState(initialValue = System.currentTimeMillis() / 1000L) {
        while (true) {
            delay(60_000L)
            value = System.currentTimeMillis() / 1000L
        }
    }

    val cachedPrimaryEntry = remember(item) {
        when (item?.primaryDisplayProvider) {
            AuthProvider.MAL -> item.malParts.firstOrNull()?.entry ?: item.anilistParts.firstOrNull()?.entry
            AuthProvider.ANILIST -> item.anilistParts.firstOrNull()?.entry ?: item.malParts.firstOrNull()?.entry
            null -> null
        }
    }

    val primaryTitle = remember(detail, item, seedCatalogItem, titleLanguage) {
        detail?.resolveTitle(titleLanguage)?.takeIf { it.isNotBlank() }
            ?: item?.displayTitle?.takeIf { it.isNotBlank() }
            ?: seedCatalogItem?.resolveTitle(titleLanguage)
            ?: ""
    }
    val alternativeTitle = remember(detail, cachedPrimaryEntry, seedCatalogItem, primaryTitle, titleLanguage) {
        detail?.resolveAlternativeTitle(titleLanguage)
            ?: seedCatalogItem?.resolveAlternativeTitle(titleLanguage)
            ?: cachedPrimaryEntry?.let { entry ->
                TitleResolver.resolveAlternative(
                    titleEnglish = entry.titleEnglish,
                    titleRomaji = entry.titleRomaji,
                    titleNative = entry.titleNative,
                    preference = titleLanguage,
                    resolvedPrimary = primaryTitle,
                )
            }
    }

    val coverUrl = detail?.coverUrl ?: item?.coverUrl ?: seedCatalogItem?.coverUrl
    val formatLabel = WatchlistDisplayHelpers.formatMediaTypeLabel(
        rawMediaType = detail?.mediaFormat ?: item?.mediaFormat ?: seedCatalogItem?.mediaFormat,
        mediaTypeKind = mediaTypeKind,
    )
    val airingStatusLabel = WatchlistDisplayHelpers.formatAiringStatusLabel(
        rawStatus = detail?.airingStatus ?: cachedPrimaryEntry?.airingStatus ?: seedCatalogItem?.airingStatus,
        mediaTypeKind = mediaTypeKind,
    )
    val seasonLabel = WatchlistDisplayHelpers.formatSeasonLabel(
        season = detail?.season ?: seedCatalogItem?.season,
        year = detail?.seasonYear ?: seedCatalogItem?.seasonYear,
    )
    val totalUnits = item?.effectiveTotalEpisodes ?: detail?.totalUnits ?: seedCatalogItem?.totalUnits
    val totalVolumes = item?.effectiveTotalVolumes ?: detail?.totalVolumes ?: seedCatalogItem?.totalVolumes
    val communityScore = detail?.communityScore10 ?: cachedPrimaryEntry?.meanScore ?: seedCatalogItem?.meanScore10
    val globalRank = detail?.globalRank

    val airingInfo = remember(
        mediaTypeKind,
        detail?.nextAiringEpisode,
        detail?.nextAiringAtEpochSec,
        item?.nextAiringEpisode,
        item?.nextAiringAtEpochSec,
        item?.effectiveProgress,
        item?.effectiveStatus,
        seedCatalogItem?.nextAiringEpisode,
        seedCatalogItem?.nextAiringAtEpochSec,
        nowEpochSec,
    ) {
        if (mediaTypeKind == MediaTypeKind.ANIME) {
            val nextEp = detail?.nextAiringEpisode
                ?: item?.nextAiringEpisode
                ?: seedCatalogItem?.nextAiringEpisode
            val nextAt = detail?.nextAiringAtEpochSec
                ?: item?.nextAiringAtEpochSec
                ?: seedCatalogItem?.nextAiringAtEpochSec
            val computed = WatchlistDisplayHelpers.computeAiringDisplayInfo(
                nextAiringEpisode = nextEp,
                nextAiringAtEpochSec = nextAt,
                currentProgress = item?.effectiveProgress ?: 0,
                status = item?.effectiveStatus ?: UnifiedWatchStatus.COMPLETED,
                nowEpochSec = nowEpochSec,
            )
            if (item == null && computed != null) {
                computed.copy(episodesBehind = 0)
            } else {
                computed
            }
        } else {
            null
        }
    }

    val metadataSummary = remember(
        formatLabel,
        seasonLabel,
        totalUnits,
        totalVolumes,
        airingStatusLabel,
        isManga,
    ) {
        buildList {
            formatLabel?.let(::add)
            seasonLabel?.let(::add)
            if (isManga) {
                totalUnits?.let { add("$it ch") }
                totalVolumes?.let { add("$it vol") }
            } else {
                totalUnits?.let { add("$it ep") }
            }
            airingStatusLabel?.let(::add)
        }.joinToString(" · ")
    }

    val overviewKey = item?.groupId
        ?: seedCatalogItem?.let { "${it.provider.name}:${it.mediaTypeKind.name}:${it.providerMediaId}" }
        ?: "overview"
    var synopsisExpanded by remember(overviewKey) { mutableStateOf(false) }
    var synopsisHasOverflow by remember(overviewKey) { mutableStateOf(false) }

    val effectiveGenres = detail?.genres?.takeIf { it.isNotEmpty() }
        ?: seedCatalogItem?.genres.orEmpty()
    val effectiveCreators = detail?.creators.orEmpty()
    val effectiveSynopsis = detail?.synopsis?.takeIf { it.isNotBlank() }
        ?: seedCatalogItem?.synopsis?.takeIf { it.isNotBlank() }
    val addableCatalogItem = remember(seedCatalogItem, detail) {
        when {
            seedCatalogItem != null && detail != null -> seedCatalogItem.copy(
                idMal = seedCatalogItem.idMal ?: detail.idMal,
                coverUrl = detail.coverUrl ?: seedCatalogItem.coverUrl,
                totalUnits = detail.totalUnits ?: seedCatalogItem.totalUnits,
                totalVolumes = detail.totalVolumes ?: seedCatalogItem.totalVolumes,
                mediaFormat = detail.mediaFormat ?: seedCatalogItem.mediaFormat,
                airingStatus = detail.airingStatus ?: seedCatalogItem.airingStatus,
                meanScore10 = detail.communityScore10 ?: seedCatalogItem.meanScore10,
                season = detail.season ?: seedCatalogItem.season,
                seasonYear = detail.seasonYear ?: seedCatalogItem.seasonYear,
                synopsis = detail.synopsis ?: seedCatalogItem.synopsis,
                genres = detail.genres.ifEmpty { seedCatalogItem.genres },
                nextAiringEpisode = detail.nextAiringEpisode ?: seedCatalogItem.nextAiringEpisode,
                nextAiringAtEpochSec = detail.nextAiringAtEpochSec ?: seedCatalogItem.nextAiringAtEpochSec,
            )

            seedCatalogItem != null -> seedCatalogItem
            detail != null -> CatalogDtoMapper.toCatalogMediaItem(detail)
            else -> null
        }
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = MaterialTheme.colorScheme.surface,
        contentWindowInsets = WindowInsets.safeDrawing,
        topBar = {
            Column {
                TopAppBar(
                    title = {
                        Text(
                            text = stringResource(
                                if (isManga) R.string.nav_manga else R.string.nav_anime,
                            ),
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                        )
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
                if (overviewState.isLoadingDetail && detail != null) {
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
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            // Hero header: 2:3 artwork + titles + metadata + score/rank
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.Top,
                horizontalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                OverviewPosterImage(
                    coverUrl = coverUrl,
                    title = primaryTitle,
                    modifier = Modifier
                        .width(116.dp)
                        .aspectRatio(2f / 3f),
                )

                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        text = primaryTitle,
                        style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis,
                    )

                    if (alternativeTitle != null) {
                        Text(
                            text = alternativeTitle,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }

                    if (metadataSummary.isNotEmpty()) {
                        Text(
                            text = metadataSummary,
                            style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }

                    if (airingInfo != null) {
                        val behindSuffix = if (airingInfo.episodesBehind > 0) {
                            " · ${airingInfo.episodesBehind} behind"
                        } else {
                            ""
                        }
                        Text(
                            text = "${airingInfo.countdownText}$behindSuffix",
                            style = MaterialTheme.typography.labelMedium.copy(
                                fontFeatureSettings = "tnum",
                                fontWeight = FontWeight.SemiBold,
                            ),
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }

                    val formattedCommunityScore = communityScore?.let(::formatScoreDisplay)
                    if (formattedCommunityScore != null || globalRank != null) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            if (formattedCommunityScore != null) {
                                Text(
                                    text = stringResource(
                                        R.string.overview_community_score,
                                        formattedCommunityScore,
                                    ),
                                    style = MaterialTheme.typography.titleSmall.copy(
                                        fontFeatureSettings = "tnum",
                                        fontWeight = FontWeight.SemiBold,
                                    ),
                                    color = MaterialTheme.colorScheme.tertiary,
                                )
                            }
                            if (globalRank != null) {
                                Text(
                                    text = stringResource(R.string.overview_global_rank, globalRank),
                                    style = MaterialTheme.typography.labelLarge.copy(
                                        fontFeatureSettings = "tnum",
                                    ),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                }
            }

            // User tracking summary (when in list) or compact Add to List action (when unlisted)
            if (item != null) {
                OverviewTrackingCard(
                    item = item,
                    mode = mode,
                    onOpenQuickEdit = {
                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                        onOpenQuickEdit()
                    },
                    onOpenSyncAndLink = {
                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                        onOpenSyncAndLink()
                    },
                )
            } else if (addableCatalogItem != null) {
                OverviewUnlistedCard(
                    onAddClick = {
                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                        onRequestAddToList(addableCatalogItem)
                    },
                )
            }

            // Non-blocking error strip if background detail fetch failed
            val detailError = overviewState.error
            if (detailError != null) {
                OverviewDetailErrorStrip(
                    error = detailError,
                    onRetry = onRetryDetail,
                )
            }

            // Rich metadata sections (render immediately from seed where available, shimmer missing pieces)
            if (effectiveGenres.isNotEmpty()) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = stringResource(R.string.overview_genres_label),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        effectiveGenres.forEach { genre ->
                            Surface(
                                shape = MaterialTheme.shapes.extraSmall,
                                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                            ) {
                                Text(
                                    text = genre,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                                )
                            }
                        }
                    }
                }
            }

            if (effectiveCreators.isNotEmpty()) {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = stringResource(
                            if (isManga) R.string.overview_authors_label else R.string.overview_studios_label,
                        ),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(
                        text = effectiveCreators.joinToString(", "),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                }
            }

            if (!effectiveSynopsis.isNullOrBlank()) {
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = stringResource(R.string.overview_synopsis_label),
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        text = effectiveSynopsis,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = if (synopsisExpanded) Int.MAX_VALUE else 5,
                        overflow = TextOverflow.Ellipsis,
                        onTextLayout = { layoutResult ->
                            if (!synopsisExpanded) {
                                synopsisHasOverflow = layoutResult.hasVisualOverflow
                            }
                        },
                    )
                    if (synopsisHasOverflow || synopsisExpanded) {
                        TextButton(
                            onClick = { synopsisExpanded = !synopsisExpanded },
                            contentPadding = PaddingValues(horizontal = 4.dp, vertical = 2.dp),
                        ) {
                            Text(
                                text = stringResource(
                                    if (synopsisExpanded) {
                                        R.string.overview_show_less
                                    } else {
                                        R.string.overview_read_more
                                    },
                                ),
                                style = MaterialTheme.typography.labelLarge,
                            )
                        }
                    }
                }
            }

            if (overviewState.isLoadingDetail && detail == null &&
                (effectiveGenres.isEmpty() || effectiveCreators.isEmpty() || effectiveSynopsis.isNullOrBlank())
            ) {
                OverviewDetailsSkeleton(
                    showGenres = effectiveGenres.isEmpty(),
                    showCreators = effectiveCreators.isEmpty(),
                    showSynopsis = effectiveSynopsis.isNullOrBlank(),
                )
            }

            Spacer(modifier = Modifier.height(16.dp))
        }
    }
}

@Composable
private fun OverviewPosterImage(
    coverUrl: String?,
    title: String,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val density = LocalDensity.current
    val targetWidthPx = remember(density) { with(density) { 140.dp.roundToPx() } }
    val targetHeightPx = remember(density) { with(density) { 210.dp.roundToPx() } }

    Box(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .background(MaterialTheme.colorScheme.surfaceContainerHigh),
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
private fun OverviewTrackingCard(
    item: ReconciledWatchlistItem,
    mode: WatchlistMode?,
    onOpenQuickEdit: () -> Unit,
    onOpenSyncAndLink: () -> Unit,
) {
    val isManga = item.mediaTypeKind == MediaTypeKind.MANGA
    val statusLabel = WatchlistDisplayHelpers.statusDisplayLabel(
        status = item.effectiveStatus,
        mode = mode,
        mediaTypeKind = item.mediaTypeKind,
    )
    val progressFraction = remember(item.effectiveProgress, item.effectiveTotalEpisodes) {
        val total = item.effectiveTotalEpisodes
        when {
            total != null && total > 0 -> (item.effectiveProgress.toFloat() / total.toFloat()).coerceIn(0f, 1f)
            item.effectiveProgress > 0 -> 0.18f
            else -> 0f
        }
    }
    val unitPrefix = if (isManga) "Ch" else "Ep"
    val progressRatio = "$unitPrefix ${item.effectiveProgress} / ${item.effectiveTotalEpisodes?.toString() ?: "?"}"
    val userScore = formatScoreDisplay(item.effectiveScoreNormalized10)
    val mismatchText = item.mismatch?.let { formatMismatchInlineSummary(it, item.mediaTypeKind, mode) }

    Surface(
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = statusLabel,
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    if (userScore != null) {
                        Text(
                            text = stringResource(R.string.overview_your_score, userScore),
                            style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    if (item.singleSourceProvider != null) {
                        Text(
                            text = if (item.singleSourceProvider == AuthProvider.MAL) {
                                stringResource(R.string.provider_mal_short)
                            } else {
                                stringResource(R.string.provider_anilist_abbr)
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = providerAccentColor(item.singleSourceProvider),
                        )
                    }
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = progressRatio,
                        style = MaterialTheme.typography.labelLarge.copy(fontFeatureSettings = "tnum"),
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    if (isManga && (item.effectiveProgressVolumes > 0 || item.effectiveTotalVolumes != null)) {
                        val volText = if (item.effectiveTotalVolumes != null) {
                            "Vol ${item.effectiveProgressVolumes}/${item.effectiveTotalVolumes}"
                        } else {
                            "Vol ${item.effectiveProgressVolumes}"
                        }
                        Text(
                            text = volText,
                            style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }

                LinearProgressIndicator(
                    progress = { progressFraction },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(5.dp)
                        .clip(RoundedCornerShape(3.dp)),
                    color = if (item.effectiveStatus == UnifiedWatchStatus.COMPLETED) {
                        MaterialTheme.colorScheme.secondary
                    } else {
                        MaterialTheme.colorScheme.primary
                    },
                    trackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                    strokeCap = StrokeCap.Round,
                    drawStopIndicator = {},
                )
            }

            if (mismatchText != null) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.SyncProblem,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.tertiary,
                        modifier = Modifier.size(15.dp),
                    )
                    Text(
                        text = mismatchText,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.tertiary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                FilledTonalButton(
                    onClick = onOpenQuickEdit,
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                    modifier = Modifier.weight(1f),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Edit,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = stringResource(R.string.overview_quick_edit),
                        style = MaterialTheme.typography.labelLarge,
                        maxLines = 1,
                    )
                }

                if (mode == WatchlistMode.MERGED) {
                    OutlinedButton(
                        onClick = onOpenSyncAndLink,
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                        modifier = Modifier.weight(1f),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Link,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = stringResource(R.string.overview_sync_and_link),
                            style = MaterialTheme.typography.labelLarge,
                            maxLines = 1,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun OverviewDetailErrorStrip(
    error: CatalogErrorUi,
    onRetry: () -> Unit,
) {
    val message = when (error) {
        is CatalogErrorUi.RateLimited -> stringResource(
            R.string.overview_detail_error_rate_limited,
            providerDisplayName(error.provider),
            error.retryAfterSeconds,
        )

        is CatalogErrorUi.AuthExpired -> stringResource(
            R.string.overview_detail_error_auth,
            providerDisplayName(error.provider),
        )

        is CatalogErrorUi.Network,
        CatalogErrorUi.QueryTooShort,
        -> stringResource(R.string.overview_detail_error_generic)
    }

    Surface(
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceContainer,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 12.dp, end = 6.dp, top = 4.dp, bottom = 4.dp),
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
private fun OverviewUnlistedCard(
    onAddClick: () -> Unit,
) {
    Surface(
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = stringResource(R.string.overview_not_on_list),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f),
            )
            Spacer(modifier = Modifier.width(12.dp))
            Button(
                onClick = onAddClick,
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Add,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp),
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = stringResource(R.string.discover_action_add_to_list),
                    style = MaterialTheme.typography.labelLarge,
                    maxLines = 1,
                )
            }
        }
    }
}

@Composable
private fun OverviewDetailsSkeleton(
    showGenres: Boolean = true,
    showCreators: Boolean = true,
    showSynopsis: Boolean = true,
) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        if (showGenres) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                repeat(3) {
                    ShimmerBox(
                        modifier = Modifier
                            .width(68.dp)
                            .height(26.dp),
                        shape = MaterialTheme.shapes.extraSmall,
                    )
                }
            }
        }
        if (showCreators) {
            ShimmerBox(
                modifier = Modifier
                    .fillMaxWidth(0.45f)
                    .height(14.dp),
                shape = MaterialTheme.shapes.extraSmall,
            )
        }
        if (showSynopsis) {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                ShimmerBox(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(14.dp),
                    shape = MaterialTheme.shapes.extraSmall,
                )
                ShimmerBox(
                    modifier = Modifier
                        .fillMaxWidth(0.95f)
                        .height(14.dp),
                    shape = MaterialTheme.shapes.extraSmall,
                )
                ShimmerBox(
                    modifier = Modifier
                        .fillMaxWidth(0.72f)
                        .height(14.dp),
                    shape = MaterialTheme.shapes.extraSmall,
                )
            }
        }
    }
}

@Preview(name = "Media Overview Light", showBackground = true, showSystemUi = true)
@Preview(
    name = "Media Overview Dark",
    showBackground = true,
    showSystemUi = true,
    uiMode = Configuration.UI_MODE_NIGHT_YES,
)
@Composable
private fun MediaOverviewScreenPreview() {
    val sampleEntry = ProviderAnimeEntryEntity(
        provider = AuthProvider.MAL,
        mediaTypeKind = MediaTypeKind.ANIME,
        providerMediaId = 52991L,
        idMal = 52991L,
        titleRomaji = "Sousou no Frieren",
        titleEnglish = "Frieren: Beyond Journey's End",
        totalEpisodes = 28,
        mediaType = "TV",
        airingStatus = "finished_airing",
        meanScore = 9.31,
        userStatus = UnifiedWatchStatus.WATCHING,
        progress = 14,
        scoreRaw = 9.0,
        scoreNormalized10 = 9.0,
    )
    val item = ReconciledWatchlistItem(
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
    )
    val detail = MediaOverviewDetail(
        provider = AuthProvider.ANILIST,
        mediaTypeKind = MediaTypeKind.ANIME,
        providerMediaId = 154587L,
        idMal = 52991L,
        titleRomaji = "Sousou no Frieren",
        titleEnglish = "Frieren: Beyond Journey's End",
        mediaFormat = "TV",
        airingStatus = "FINISHED",
        season = "FALL",
        seasonYear = 2023,
        totalUnits = 28,
        communityScore10 = 9.1,
        globalRank = 1,
        genres = listOf("Adventure", "Drama", "Fantasy"),
        creators = listOf("MADHOUSE"),
        synopsis = "After a ten-year quest to defeat the Demon King alongside her party of heroes, the elven mage Frieren embarks on a quiet journey to understand humanity and honor the fleeting lives of her companions.",
    )
    DangoTheme(dynamicColor = false) {
        MediaOverviewScreen(
            item = item,
            seedCatalogItem = null,
            mode = WatchlistMode.MERGED,
            overviewState = MediaOverviewUiState(
                mediaTypeKind = MediaTypeKind.ANIME,
                groupId = item.groupId,
                isLoadingDetail = false,
                detail = detail,
            ),
            statusNotice = null,
            onDismissStatusNotice = {},
            onNavigateBack = {},
            onRetryDetail = {},
            onOpenQuickEdit = {},
            onOpenSyncAndLink = {},
            onRequestAddToList = {},
        )
    }
}
