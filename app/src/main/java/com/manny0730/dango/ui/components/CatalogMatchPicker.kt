package com.manny0730.dango.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.manny0730.dango.R
import com.manny0730.dango.core.database.MediaTypeKind
import com.manny0730.dango.core.database.ProviderAnimeEntryEntity
import com.manny0730.dango.core.preferences.TitleLanguagePreference
import com.manny0730.dango.core.security.AuthProvider
import com.manny0730.dango.data.catalog.CatalogDtoMapper
import com.manny0730.dango.data.catalog.CatalogMediaItem
import com.manny0730.dango.data.catalog.MediaOverviewDetail
import com.manny0730.dango.data.list.WatchlistDisplayHelpers
import com.manny0730.dango.data.list.WatchlistMode
import com.manny0730.dango.ui.watchlist.AnimePosterThumbnail
import com.manny0730.dango.ui.watchlist.CatalogErrorUi
import com.manny0730.dango.ui.watchlist.formatScoreDisplay

/**
 * Shared full-catalog search surface reused by `SplitCourLinkSheet` and `MergedAddSheet`.
 */
@Composable
fun CatalogSearchPanel(
    provider: AuthProvider,
    query: String,
    isLoading: Boolean,
    error: CatalogErrorUi?,
    candidates: List<CatalogMediaItem>,
    unitLower: String,
    onQueryChange: (String) -> Unit,
    onRetry: () -> Unit,
    onSelectCandidate: (CatalogMediaItem) -> Unit,
    modifier: Modifier = Modifier,
    titleLanguage: TitleLanguagePreference = TitleLanguagePreference.ENGLISH,
) {
    Surface(
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceContainer,
        modifier = modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            OutlinedTextField(
                value = query,
                onValueChange = onQueryChange,
                singleLine = true,
                placeholder = {
                    Text(
                        text = stringResource(
                            R.string.link_sheet_search_placeholder,
                            if (provider == AuthProvider.MAL) "MAL" else "AniList",
                        ),
                    )
                },
                trailingIcon = if (query.isNotEmpty()) {
                    {
                        IconButton(onClick = { onQueryChange("") }) {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = stringResource(R.string.action_clear),
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    }
                } else {
                    null
                },
                modifier = Modifier.fillMaxWidth(),
            )

            if (isLoading) {
                LinearProgressIndicator(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(2.dp),
                )
            }

            if (error != null) {
                CatalogSearchErrorRow(
                    error = error,
                    onRetry = onRetry,
                )
            }

            if (candidates.isEmpty() && !isLoading && error == null) {
                Text(
                    text = stringResource(R.string.link_sheet_no_candidates),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(vertical = 4.dp),
                )
            } else {
                candidates.forEach { candidate ->
                    CatalogCandidateRow(
                        candidate = candidate,
                        unitLower = unitLower,
                        titleLanguage = titleLanguage,
                        onClick = { onSelectCandidate(candidate) },
                    )
                }
            }
        }
    }
}

@Composable
fun CatalogCandidateRow(
    candidate: CatalogMediaItem,
    unitLower: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    titleLanguage: TitleLanguagePreference = TitleLanguagePreference.ENGLISH,
) {
    val displayTitle = remember(candidate, titleLanguage) {
        candidate.resolveTitle(titleLanguage)
    }
    val altTitle = remember(candidate, titleLanguage) {
        candidate.resolveAlternativeTitle(titleLanguage)
    }
    val formatLabel = remember(candidate.mediaFormat, candidate.mediaTypeKind) {
        WatchlistDisplayHelpers.formatMediaTypeLabel(candidate.mediaFormat, candidate.mediaTypeKind)
    }
    val seasonLabel = remember(candidate.season, candidate.seasonYear) {
        WatchlistDisplayHelpers.formatSeasonLabel(candidate.season, candidate.seasonYear)
    }
    val metadataLine = remember(formatLabel, seasonLabel, candidate.totalUnits, unitLower, candidate.meanScore10) {
        buildList {
            formatLabel?.let(::add)
            seasonLabel?.let(::add)
            candidate.totalUnits?.let { add("$it $unitLower") }
            candidate.meanScore10?.let { score -> formatScoreDisplay(score)?.let { add("★ $it") } }
        }.joinToString(" · ")
    }

    Surface(
        onClick = onClick,
        shape = MaterialTheme.shapes.small,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            AnimePosterThumbnail(
                coverUrl = candidate.coverUrl,
                title = displayTitle,
                modifier = Modifier
                    .width(34.dp)
                    .aspectRatio(2f / 3f),
            )
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        text = displayTitle,
                        style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    if (candidate.isInUserList) {
                        Text(
                            text = stringResource(R.string.link_sheet_in_list_tag),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary,
                            maxLines = 1,
                        )
                    }
                }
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
            }
        }
    }
}

/**
 * Shared match double-check preview displaying cover art, primary & alternative titles,
 * format/season/units/score, list status, and expandable synopsis before confirming an override.
 */
@Composable
fun MatchVerificationPreviewContent(
    candidate: CatalogMediaItem,
    mode: WatchlistMode?,
    enrichedDetail: MediaOverviewDetail?,
    isDetailLoading: Boolean,
    confirmButtonLabel: String,
    onBack: () -> Unit,
    onConfirm: () -> Unit,
    modifier: Modifier = Modifier,
    statusLineOverride: String? = null,
    titleLanguage: TitleLanguagePreference = TitleLanguagePreference.ENGLISH,
) {
    val displayTitle = remember(candidate, enrichedDetail, titleLanguage) {
        enrichedDetail?.resolveTitle(titleLanguage)?.takeIf { it.isNotBlank() }
            ?: candidate.resolveTitle(titleLanguage)
    }
    val altTitle = remember(candidate, enrichedDetail, titleLanguage) {
        enrichedDetail?.resolveAlternativeTitle(titleLanguage)
            ?: candidate.resolveAlternativeTitle(titleLanguage)
    }
    val isManga = candidate.mediaTypeKind == MediaTypeKind.MANGA
    val unitLower = if (isManga) "ch" else "ep"
    val providerName = providerDisplayName(candidate.provider)

    val effectiveCover = enrichedDetail?.coverUrl ?: candidate.coverUrl
    val effectiveFormat = enrichedDetail?.mediaFormat ?: candidate.mediaFormat
    val effectiveSeason = enrichedDetail?.season ?: candidate.season
    val effectiveYear = enrichedDetail?.seasonYear ?: candidate.seasonYear
    val effectiveUnits = enrichedDetail?.totalUnits ?: candidate.totalUnits
    val effectiveVolumes = enrichedDetail?.totalVolumes ?: candidate.totalVolumes
    val effectiveScore = enrichedDetail?.communityScore10 ?: candidate.meanScore10
    val effectiveSynopsis = enrichedDetail?.synopsis ?: candidate.synopsis

    val formatLabel = WatchlistDisplayHelpers.formatMediaTypeLabel(effectiveFormat, candidate.mediaTypeKind)
    val seasonLabel = WatchlistDisplayHelpers.formatSeasonLabel(effectiveSeason, effectiveYear)
    val metadataParts = remember(
        formatLabel,
        seasonLabel,
        effectiveUnits,
        effectiveVolumes,
        isManga,
        unitLower,
        effectiveScore,
    ) {
        buildList {
            formatLabel?.let(::add)
            seasonLabel?.let(::add)
            effectiveUnits?.let { add("$it $unitLower") }
            if (isManga && effectiveVolumes != null) add("$effectiveVolumes vol")
            effectiveScore?.let { s -> formatScoreDisplay(s)?.let { add("★ $it") } }
        }.joinToString(" · ")
    }

    var synopsisExpanded by remember(candidate.provider, candidate.providerMediaId) { mutableStateOf(false) }
    var synopsisHasOverflow by remember(candidate.provider, candidate.providerMediaId) { mutableStateOf(false) }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 18.dp)
            .padding(bottom = 18.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            IconButton(
                onClick = onBack,
                modifier = Modifier.size(48.dp),
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                    contentDescription = stringResource(R.string.action_back),
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = stringResource(R.string.link_sheet_preview_title),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = providerName,
                    style = MaterialTheme.typography.labelSmall,
                    color = providerAccentColor(candidate.provider),
                )
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.Top,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            AnimePosterThumbnail(
                coverUrl = effectiveCover,
                title = displayTitle,
                modifier = Modifier
                    .width(88.dp)
                    .aspectRatio(2f / 3f),
            )

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    text = displayTitle,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                )

                if (altTitle != null) {
                    Text(
                        text = altTitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }

                if (metadataParts.isNotEmpty()) {
                    Text(
                        text = metadataParts,
                        style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }

                val listStatusLine = statusLineOverride ?: if (candidate.isInUserList) {
                    val existingStatus = candidate.userListStatus?.let { status ->
                        WatchlistDisplayHelpers.statusDisplayLabel(status, mode, candidate.mediaTypeKind)
                    }
                    val existingProgress = candidate.userProgress
                    val suffix = when {
                        existingStatus != null && existingProgress != null ->
                            " · $existingStatus (${if (isManga) "Ch" else "Ep"} $existingProgress)"
                        existingStatus != null -> " · $existingStatus"
                        else -> ""
                    }
                    stringResource(R.string.link_sheet_preview_in_list, providerName) + suffix
                } else {
                    stringResource(R.string.link_sheet_preview_will_add, providerName)
                }

                Text(
                    text = listStatusLine,
                    style = MaterialTheme.typography.labelMedium,
                    color = if (candidate.isInUserList) {
                        MaterialTheme.colorScheme.secondary
                    } else {
                        MaterialTheme.colorScheme.primary
                    },
                )
            }
        }

        when {
            !effectiveSynopsis.isNullOrBlank() -> {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = effectiveSynopsis,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = if (synopsisExpanded) Int.MAX_VALUE else 4,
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
                                    if (synopsisExpanded) R.string.overview_show_less else R.string.overview_read_more,
                                ),
                                style = MaterialTheme.typography.labelMedium,
                            )
                        }
                    }
                }
            }

            isDetailLoading -> {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    ShimmerBox(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(12.dp),
                        shape = MaterialTheme.shapes.extraSmall,
                    )
                    ShimmerBox(
                        modifier = Modifier
                            .fillMaxWidth(0.92f)
                            .height(12.dp),
                        shape = MaterialTheme.shapes.extraSmall,
                    )
                    ShimmerBox(
                        modifier = Modifier
                            .fillMaxWidth(0.68f)
                            .height(12.dp),
                        shape = MaterialTheme.shapes.extraSmall,
                    )
                }
            }
        }

        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            OutlinedButton(
                onClick = onBack,
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                modifier = Modifier.weight(1f),
            ) {
                Text(
                    text = stringResource(R.string.action_back),
                    maxLines = 1,
                )
            }
            Button(
                onClick = onConfirm,
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                modifier = Modifier.weight(1.3f),
            ) {
                Text(
                    text = confirmButtonLabel,
                    maxLines = 1,
                )
            }
        }
    }
}

@Composable
fun CatalogSearchErrorRow(
    error: CatalogErrorUi,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
) {
    when (error) {
        CatalogErrorUi.QueryTooShort -> {
            Text(
                text = stringResource(R.string.link_sheet_mal_min_chars_hint),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = modifier.padding(vertical = 2.dp),
            )
        }

        is CatalogErrorUi.RateLimited,
        is CatalogErrorUi.AuthExpired,
        is CatalogErrorUi.Network,
        -> {
            val message = when (error) {
                is CatalogErrorUi.RateLimited -> stringResource(
                    R.string.link_sheet_search_rate_limited,
                    providerDisplayName(error.provider),
                    error.retryAfterSeconds,
                )

                is CatalogErrorUi.AuthExpired -> stringResource(
                    R.string.link_sheet_search_auth_expired,
                    providerDisplayName(error.provider),
                )

                is CatalogErrorUi.Network -> stringResource(
                    R.string.link_sheet_search_error,
                    providerDisplayName(error.provider),
                )

                CatalogErrorUi.QueryTooShort -> ""
            }
            Row(
                modifier = modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = message,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier.weight(1f),
                )
                TextButton(
                    onClick = onRetry,
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                ) {
                    Text(
                        text = stringResource(R.string.action_retry),
                        style = MaterialTheme.typography.labelLarge,
                    )
                }
            }
        }
    }
}

fun mergeCachedAndRemoteCandidates(
    localEntries: List<ProviderAnimeEntryEntity>,
    remoteItems: List<CatalogMediaItem>,
    excludedIds: Set<Long>,
    query: String,
    referenceTitle: String,
): List<CatalogMediaItem> {
    val trimmedLower = query.trim().lowercase()
    val remoteById = remoteItems.associateBy { it.providerMediaId }
    val titleTokens = referenceTitle
        .lowercase()
        .split(' ', ':', '-', '!', '?', '/', '(', ')')
        .filter { it.length >= 3 }
        .toSet()

    val localMatches = localEntries
        .asSequence()
        .filter { it.providerMediaId !in excludedIds }
        .filter { entry ->
            if (trimmedLower.isEmpty()) {
                true
            } else {
                entry.preferredTitle.lowercase().contains(trimmedLower) ||
                    entry.titleRomaji.lowercase().contains(trimmedLower) ||
                    (entry.titleEnglish?.lowercase()?.contains(trimmedLower) == true) ||
                    (entry.titleNative?.lowercase()?.contains(trimmedLower) == true)
            }
        }
        .sortedByDescending { entry ->
            val combined = "${entry.preferredTitle} ${entry.titleRomaji}".lowercase()
            titleTokens.count { token -> combined.contains(token) }
        }
        .take(6)
        .map { entry ->
            val remote = remoteById[entry.providerMediaId]
            val base = CatalogDtoMapper.fromCachedEntry(entry)
            if (remote != null) {
                base.copy(
                    coverUrl = base.coverUrl ?: remote.coverUrl,
                    season = remote.season,
                    seasonYear = remote.seasonYear,
                    synopsis = remote.synopsis,
                    genres = remote.genres,
                    meanScore10 = base.meanScore10 ?: remote.meanScore10,
                )
            } else {
                base
            }
        }
        .toList()

    val seenIds = localMatches.mapTo(HashSet(localMatches.size)) { it.providerMediaId }
    val localById = localEntries.associateBy { it.providerMediaId }

    val remoteOnly = remoteItems
        .asSequence()
        .filter { it.providerMediaId !in excludedIds && it.providerMediaId !in seenIds }
        .map { item ->
            val local = localById[item.providerMediaId]
            if (local != null) {
                item.copy(
                    isInUserList = true,
                    userListStatus = local.userStatus,
                    userProgress = local.progress,
                )
            } else {
                item
            }
        }
        .take(14)
        .toList()

    return localMatches + remoteOnly
}
