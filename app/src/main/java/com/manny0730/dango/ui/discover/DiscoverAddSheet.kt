package com.manny0730.dango.ui.discover

import android.content.res.Configuration
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsBottomHeight
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.manny0730.dango.R
import com.manny0730.dango.core.database.MediaTypeKind
import com.manny0730.dango.core.database.ProviderAnimeEntryEntity
import com.manny0730.dango.core.database.UnifiedWatchStatus
import com.manny0730.dango.core.preferences.TitleLanguagePreference
import com.manny0730.dango.core.security.AuthProvider
import com.manny0730.dango.data.catalog.CatalogMediaItem
import com.manny0730.dango.data.list.WatchlistDisplayHelpers
import com.manny0730.dango.data.list.WatchlistMode
import com.manny0730.dango.ui.components.CatalogSearchPanel
import com.manny0730.dango.ui.components.DangoProviderMark
import com.manny0730.dango.ui.components.MatchVerificationPreviewContent
import com.manny0730.dango.ui.components.ShimmerBox
import com.manny0730.dango.ui.components.mergeCachedAndRemoteCandidates
import com.manny0730.dango.ui.components.providerAccentColor
import com.manny0730.dango.ui.components.providerDisplayName
import com.manny0730.dango.ui.theme.DangoTheme
import com.manny0730.dango.ui.watchlist.AnimePosterThumbnail
import com.manny0730.dango.ui.watchlist.CatalogErrorUi
import com.manny0730.dango.ui.watchlist.formatScoreDisplay

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DiscoverAddSheet(
    state: DiscoverAddSheetState,
    malLocalEntries: List<ProviderAnimeEntryEntity>,
    anilistLocalEntries: List<ProviderAnimeEntryEntity>,
    onDismiss: () -> Unit,
    onSelectStatus: (UnifiedWatchStatus) -> Unit,
    onRetryAutoMatch: () -> Unit,
    onToggleSkipProvider: (AuthProvider, Boolean) -> Unit,
    onStartOverrideSearch: (AuthProvider) -> Unit,
    onOverrideSearchQueryChange: (String) -> Unit,
    onRetryOverrideSearch: () -> Unit,
    onCloseOverrideSearch: () -> Unit,
    onInspectOverrideCandidate: (CatalogMediaItem) -> Unit,
    onCloseOverridePreview: () -> Unit,
    onConfirmOverrideCandidate: () -> Unit,
    onConfirmAdd: () -> Unit,
    titleLanguage: TitleLanguagePreference = TitleLanguagePreference.ENGLISH,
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
        when (state) {
            is DiscoverAddSheetState.SingleAccount -> {
                SingleAccountAddSheetContent(
                    state = state,
                    titleLanguage = titleLanguage,
                    onDismiss = onDismiss,
                    onSelectStatus = onSelectStatus,
                    onConfirmAdd = onConfirmAdd,
                )
            }

            is DiscoverAddSheetState.MergedVerify -> {
                MergedAddSheetContent(
                    state = state,
                    malLocalEntries = malLocalEntries,
                    anilistLocalEntries = anilistLocalEntries,
                    titleLanguage = titleLanguage,
                    onDismiss = onDismiss,
                    onSelectStatus = onSelectStatus,
                    onRetryAutoMatch = onRetryAutoMatch,
                    onToggleSkipProvider = onToggleSkipProvider,
                    onStartOverrideSearch = onStartOverrideSearch,
                    onOverrideSearchQueryChange = onOverrideSearchQueryChange,
                    onRetryOverrideSearch = onRetryOverrideSearch,
                    onCloseOverrideSearch = onCloseOverrideSearch,
                    onInspectOverrideCandidate = onInspectOverrideCandidate,
                    onCloseOverridePreview = onCloseOverridePreview,
                    onConfirmOverrideCandidate = onConfirmOverrideCandidate,
                    onConfirmAdd = onConfirmAdd,
                )
            }
        }
        Spacer(
            modifier = Modifier.windowInsetsBottomHeight(
                WindowInsets.navigationBars.union(WindowInsets.ime),
            ),
        )
    }
}

@Composable
internal fun SingleAccountAddSheetContent(
    state: DiscoverAddSheetState.SingleAccount,
    onDismiss: () -> Unit,
    onSelectStatus: (UnifiedWatchStatus) -> Unit,
    onConfirmAdd: () -> Unit,
    modifier: Modifier = Modifier,
    titleLanguage: TitleLanguagePreference = TitleLanguagePreference.ENGLISH,
) {
    val haptics = LocalHapticFeedback.current
    val item = state.item
    val displayTitle = remember(item, titleLanguage) { item.resolveTitle(titleLanguage) }
    val altTitle = remember(item, titleLanguage) { item.resolveAlternativeTitle(titleLanguage) }
    val isManga = item.mediaTypeKind == MediaTypeKind.MANGA
    val unitLower = if (isManga) "ch" else "ep"
    val formatLabel = WatchlistDisplayHelpers.formatMediaTypeLabel(item.mediaFormat, item.mediaTypeKind)
    val metadata = remember(formatLabel, item.totalUnits, item.meanScore10, unitLower) {
        buildList {
            formatLabel?.let(::add)
            item.totalUnits?.let { add("$it $unitLower") }
            item.meanScore10?.let { s -> formatScoreDisplay(s)?.let { add("★ $it") } }
        }.joinToString(" · ")
    }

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
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            AnimePosterThumbnail(
                coverUrl = item.coverUrl,
                title = displayTitle,
                modifier = Modifier
                    .width(44.dp)
                    .aspectRatio(2f / 3f),
            )
            Column(
                modifier = Modifier.weight(1f),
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
                val providerAndMeta = buildList {
                    add(providerDisplayName(item.provider))
                    if (metadata.isNotEmpty()) add(metadata)
                }.joinToString(" · ")
                Text(
                    text = providerAndMeta,
                    style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }

        InitialStatusChipRow(
            selectedStatus = state.selectedStatus,
            mode = state.mode,
            mediaTypeKind = item.mediaTypeKind,
            onSelectStatus = onSelectStatus,
        )

        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            TextButton(
                onClick = onDismiss,
                enabled = !state.isSubmitting,
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
            ) {
                Text(text = stringResource(R.string.action_cancel))
            }
            Button(
                onClick = {
                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                    onConfirmAdd()
                },
                enabled = !state.isSubmitting,
                contentPadding = PaddingValues(horizontal = 20.dp, vertical = 8.dp),
            ) {
                Text(text = stringResource(R.string.discover_action_add))
            }
        }
    }
}

@Composable
internal fun MergedAddSheetContent(
    state: DiscoverAddSheetState.MergedVerify,
    malLocalEntries: List<ProviderAnimeEntryEntity>,
    anilistLocalEntries: List<ProviderAnimeEntryEntity>,
    onDismiss: () -> Unit,
    onSelectStatus: (UnifiedWatchStatus) -> Unit,
    onRetryAutoMatch: () -> Unit,
    onToggleSkipProvider: (AuthProvider, Boolean) -> Unit,
    onStartOverrideSearch: (AuthProvider) -> Unit,
    onOverrideSearchQueryChange: (String) -> Unit,
    onRetryOverrideSearch: () -> Unit,
    onCloseOverrideSearch: () -> Unit,
    onInspectOverrideCandidate: (CatalogMediaItem) -> Unit,
    onCloseOverridePreview: () -> Unit,
    onConfirmOverrideCandidate: () -> Unit,
    onConfirmAdd: () -> Unit,
    modifier: Modifier = Modifier,
    titleLanguage: TitleLanguagePreference = TitleLanguagePreference.ENGLISH,
) {
    val haptics = LocalHapticFeedback.current
    val isManga = state.mediaTypeKind == MediaTypeKind.MANGA
    val unitLower = if (isManga) "ch" else "ep"

    // Sub-mode 1: Shared Match Double-Check Preview (zero-fade instant transition).
    val preview = state.previewCandidate
    if (preview != null) {
        MatchVerificationPreviewContent(
            candidate = preview,
            mode = WatchlistMode.MERGED,
            titleLanguage = titleLanguage,
            enrichedDetail = state.catalogSearch.previewDetail?.takeIf {
                it.provider == preview.provider && it.providerMediaId == preview.providerMediaId
            },
            isDetailLoading = state.catalogSearch.isPreviewDetailLoading,
            confirmButtonLabel = stringResource(R.string.discover_confirm_match),
            onBack = onCloseOverridePreview,
            onConfirm = {
                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                onConfirmOverrideCandidate()
            },
            modifier = modifier,
        )
        return
    }

    // Sub-mode 2: Shared full-catalog search picker for overriding/attaching MAL or AniList.
    val activeProvider = state.activeSearchProvider
    if (activeProvider != null) {
        val localCandidates = if (activeProvider == AuthProvider.MAL) {
            malLocalEntries
        } else {
            anilistLocalEntries
        }
        val referenceTitle = when (activeProvider) {
            AuthProvider.MAL -> state.anilistItem?.resolveTitle(titleLanguage)
                ?: state.malItem?.resolveTitle(titleLanguage).orEmpty()

            AuthProvider.ANILIST -> state.malItem?.resolveTitle(titleLanguage)
                ?: state.anilistItem?.resolveTitle(titleLanguage).orEmpty()
        }
        val mergedCandidates = remember(
            localCandidates,
            state.catalogSearch.remoteResults,
            state.catalogSearch.query,
            referenceTitle,
        ) {
            mergeCachedAndRemoteCandidates(
                localEntries = localCandidates,
                remoteItems = state.catalogSearch.remoteResults,
                excludedIds = emptySet(),
                query = state.catalogSearch.query,
                referenceTitle = referenceTitle,
            )
        }

        Column(
            modifier = modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 18.dp)
                .padding(bottom = 18.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                IconButton(
                    onClick = onCloseOverrideSearch,
                    modifier = Modifier.size(48.dp),
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                        contentDescription = stringResource(R.string.action_back),
                    )
                }
                Text(
                    text = stringResource(
                        R.string.discover_search_picker_title,
                        providerDisplayName(activeProvider),
                    ),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            CatalogSearchPanel(
                provider = activeProvider,
                query = state.catalogSearch.query,
                isLoading = state.catalogSearch.isLoading,
                error = state.catalogSearch.error,
                candidates = mergedCandidates,
                unitLower = unitLower,
                titleLanguage = titleLanguage,
                onQueryChange = onOverrideSearchQueryChange,
                onRetry = onRetryOverrideSearch,
                onSelectCandidate = onInspectOverrideCandidate,
            )
        }
        return
    }

    // Main Add & Verify view
    val effectiveMal = state.effectiveMalItem
    val effectiveAl = state.effectiveAnilistItem
    val confirmButtonLabel = when {
        effectiveMal != null && effectiveAl != null ->
            stringResource(R.string.discover_action_add_and_merge)

        effectiveAl != null ->
            stringResource(R.string.discover_action_add_provider_only, stringResource(R.string.provider_anilist_name))

        effectiveMal != null ->
            stringResource(R.string.discover_action_add_provider_only, stringResource(R.string.provider_mal_name))

        else -> stringResource(R.string.discover_action_add)
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 18.dp)
            .padding(bottom = 18.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(
            text = stringResource(R.string.discover_merged_sheet_title),
            style = MaterialTheme.typography.titleLarge,
            color = MaterialTheme.colorScheme.onSurface,
        )

        // AniList verification card
        MergedProviderVerificationCard(
            provider = AuthProvider.ANILIST,
            mediaTypeKind = state.mediaTypeKind,
            item = state.anilistItem,
            titleLanguage = titleLanguage,
            autoMatchState = state.anilistAutoMatchState,
            isSkipped = state.isAnilistSkipped,
            canSkip = state.canSkipAnilist,
            isManualMatch = state.isManualOverride && state.sourceProvider != AuthProvider.ANILIST && state.anilistItem != null,
            onRetry = null,
            onSearchOrChange = { onStartOverrideSearch(AuthProvider.ANILIST) },
            onSkip = { onToggleSkipProvider(AuthProvider.ANILIST, true) },
            onRestore = { onToggleSkipProvider(AuthProvider.ANILIST, false) },
        )

        // MyAnimeList verification card
        MergedProviderVerificationCard(
            provider = AuthProvider.MAL,
            mediaTypeKind = state.mediaTypeKind,
            item = state.malItem,
            titleLanguage = titleLanguage,
            autoMatchState = state.malAutoMatchState,
            isSkipped = state.isMalSkipped,
            canSkip = state.canSkipMal,
            isManualMatch = state.isManualOverride && state.sourceProvider != AuthProvider.MAL && state.malItem != null,
            onRetry = if (state.autoLookupMalId != null) onRetryAutoMatch else null,
            onSearchOrChange = { onStartOverrideSearch(AuthProvider.MAL) },
            onSkip = { onToggleSkipProvider(AuthProvider.MAL, true) },
            onRestore = { onToggleSkipProvider(AuthProvider.MAL, false) },
        )

        InitialStatusChipRow(
            selectedStatus = state.selectedStatus,
            mode = WatchlistMode.MERGED,
            mediaTypeKind = state.mediaTypeKind,
            onSelectStatus = onSelectStatus,
        )

        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            TextButton(
                onClick = onDismiss,
                enabled = !state.isSubmitting,
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
            ) {
                Text(text = stringResource(R.string.action_cancel))
            }
            Button(
                onClick = {
                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                    onConfirmAdd()
                },
                enabled = state.canSubmit,
                contentPadding = PaddingValues(horizontal = 18.dp, vertical = 8.dp),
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
private fun MergedProviderVerificationCard(
    provider: AuthProvider,
    mediaTypeKind: MediaTypeKind,
    item: CatalogMediaItem?,
    titleLanguage: TitleLanguagePreference,
    autoMatchState: ProviderAutoMatchState,
    isSkipped: Boolean,
    canSkip: Boolean,
    isManualMatch: Boolean,
    onRetry: (() -> Unit)?,
    onSearchOrChange: () -> Unit,
    onSkip: () -> Unit,
    onRestore: () -> Unit,
) {
    val providerName = providerDisplayName(provider)
    val providerShort = if (provider == AuthProvider.MAL) "MAL" else "AniList"
    val isManga = mediaTypeKind == MediaTypeKind.MANGA
    val unitLower = if (isManga) "ch" else "ep"

    Surface(
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceContainer,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            // Compact header: Dango mark + provider name + subtle badge + Change/Skip or Restore
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                DangoProviderMark(
                    provider = provider,
                    width = 28.dp,
                    height = 20.dp,
                )
                Column(modifier = Modifier.weight(1f)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Text(
                            text = providerName,
                            style = MaterialTheme.typography.labelLarge,
                            color = providerAccentColor(provider),
                            maxLines = 1,
                        )
                        if (!isSkipped && item?.isInUserList == true) {
                            Text(
                                text = stringResource(R.string.discover_verify_in_list),
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontWeight = FontWeight.SemiBold,
                                ),
                                color = MaterialTheme.colorScheme.secondary,
                                maxLines = 1,
                            )
                        } else if (!isSkipped && isManualMatch) {
                            Text(
                                text = stringResource(R.string.discover_verify_manual_match),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                            )
                        }
                    }
                }

                if (isSkipped) {
                    TextButton(
                        onClick = onRestore,
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                    ) {
                        Text(
                            text = stringResource(R.string.discover_verify_restore),
                            style = MaterialTheme.typography.labelLarge,
                        )
                    }
                } else {
                    if (item != null) {
                        TextButton(
                            onClick = onSearchOrChange,
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                        ) {
                            Text(
                                text = stringResource(R.string.discover_verify_change),
                                style = MaterialTheme.typography.labelLarge,
                            )
                        }
                    }
                    if (canSkip) {
                        TextButton(
                            onClick = onSkip,
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                        ) {
                            Text(
                                text = stringResource(R.string.discover_verify_skip),
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }

            when {
                isSkipped -> {
                    Text(
                        text = stringResource(R.string.discover_verify_skipped),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }

                autoMatchState == ProviderAutoMatchState.Loading -> {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        ShimmerBox(
                            modifier = Modifier
                                .width(40.dp)
                                .aspectRatio(2f / 3f),
                            shape = MaterialTheme.shapes.small,
                        )
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Text(
                                text = stringResource(
                                    R.string.discover_verify_checking_match,
                                    providerShort,
                                ),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            ShimmerBox(
                                modifier = Modifier
                                    .fillMaxWidth(0.75f)
                                    .height(12.dp),
                                shape = MaterialTheme.shapes.extraSmall,
                            )
                        }
                    }
                }

                item != null -> {
                    val displayTitle = remember(item, titleLanguage) { item.resolveTitle(titleLanguage) }
                    val altTitle = remember(item, titleLanguage) { item.resolveAlternativeTitle(titleLanguage) }
                    val formatLabel = WatchlistDisplayHelpers.formatMediaTypeLabel(
                        item.mediaFormat,
                        item.mediaTypeKind,
                    )
                    val meta = remember(formatLabel, item.totalUnits, item.totalVolumes, isManga, unitLower) {
                        buildList {
                            formatLabel?.let(::add)
                            item.totalUnits?.let { add("$it $unitLower") }
                            if (isManga && item.totalVolumes != null) add("${item.totalVolumes} vol")
                        }.joinToString(" · ")
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.Top,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        AnimePosterThumbnail(
                            coverUrl = item.coverUrl,
                            title = displayTitle,
                            modifier = Modifier
                                .width(40.dp)
                                .aspectRatio(2f / 3f),
                        )
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(2.dp),
                        ) {
                            Text(
                                text = displayTitle,
                                style = MaterialTheme.typography.titleSmall,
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
                            if (meta.isNotEmpty()) {
                                Text(
                                    text = meta,
                                    style = MaterialTheme.typography.labelSmall.copy(
                                        fontFeatureSettings = "tnum",
                                    ),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                )
                            }
                            if (item.isInUserList) {
                                val existingLabel = item.userListStatus?.let { status ->
                                    WatchlistDisplayHelpers.statusDisplayLabel(
                                        status = status,
                                        mode = WatchlistMode.MERGED,
                                        mediaTypeKind = item.mediaTypeKind,
                                    )
                                } ?: stringResource(R.string.discover_verify_in_list)
                                Text(
                                    text = stringResource(
                                        R.string.discover_verify_in_list_preserved,
                                        existingLabel,
                                    ),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.secondary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                }

                autoMatchState is ProviderAutoMatchState.Error -> {
                    val errorText = when (val err = autoMatchState.error) {
                        is CatalogErrorUi.RateLimited -> stringResource(
                            R.string.discover_verify_match_rate_limited,
                            providerShort,
                            err.retryAfterSeconds,
                        )

                        else -> stringResource(
                            R.string.discover_verify_match_error,
                            providerShort,
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            text = errorText,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error,
                            modifier = Modifier.weight(1f),
                        )
                        if (onRetry != null) {
                            TextButton(
                                onClick = onRetry,
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                            ) {
                                Text(text = stringResource(R.string.action_retry))
                            }
                        }
                        FilledTonalButton(
                            onClick = onSearchOrChange,
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Search,
                                contentDescription = null,
                                modifier = Modifier.size(15.dp),
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = stringResource(R.string.discover_verify_search_provider, providerShort),
                                style = MaterialTheme.typography.labelMedium,
                                maxLines = 1,
                            )
                        }
                    }
                }

                else -> {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            text = stringResource(
                                R.string.discover_verify_no_auto_match,
                                providerShort,
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.weight(1f),
                        )
                        FilledTonalButton(
                            onClick = onSearchOrChange,
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Search,
                                contentDescription = null,
                                modifier = Modifier.size(15.dp),
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = stringResource(R.string.discover_verify_search_provider, providerShort),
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

@Composable
private fun InitialStatusChipRow(
    selectedStatus: UnifiedWatchStatus,
    mode: WatchlistMode,
    mediaTypeKind: MediaTypeKind,
    onSelectStatus: (UnifiedWatchStatus) -> Unit,
) {
    val haptics = LocalHapticFeedback.current
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(
            text = stringResource(R.string.discover_add_status_label),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            DISCOVER_ADD_STATUS_ORDER.forEach { status ->
                val selected = selectedStatus == status
                val label = WatchlistDisplayHelpers.statusDisplayLabel(
                    status = status,
                    mode = mode,
                    mediaTypeKind = mediaTypeKind,
                )
                FilterChip(
                    selected = selected,
                    onClick = {
                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onSelectStatus(status)
                    },
                    leadingIcon = if (selected) {
                        {
                            Icon(
                                imageVector = Icons.Rounded.Check,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp),
                            )
                        }
                    } else {
                        null
                    },
                    label = {
                        Text(
                            text = label,
                            style = MaterialTheme.typography.labelMedium,
                            maxLines = 1,
                        )
                    },
                )
            }
        }
    }
}

@Preview(name = "Merged Add Sheet Light", showBackground = true)
@Preview(
    name = "Merged Add Sheet Dark",
    showBackground = true,
    uiMode = Configuration.UI_MODE_NIGHT_YES,
)
@Composable
private fun MergedAddSheetPreview() {
    val alItem = CatalogMediaItem(
        provider = AuthProvider.ANILIST,
        mediaTypeKind = MediaTypeKind.ANIME,
        providerMediaId = 154587L,
        idMal = 52991L,
        titleRomaji = "Sousou no Frieren",
        titleEnglish = "Frieren: Beyond Journey's End",
        totalUnits = 28,
        mediaFormat = "TV",
        meanScore10 = 9.1,
    )
    val malItem = CatalogMediaItem(
        provider = AuthProvider.MAL,
        mediaTypeKind = MediaTypeKind.ANIME,
        providerMediaId = 52991L,
        idMal = 52991L,
        titleRomaji = "Sousou no Frieren",
        titleEnglish = "Frieren: Beyond Journey's End",
        totalUnits = 28,
        mediaFormat = "tv",
        meanScore10 = 9.3,
    )
    DangoTheme(dynamicColor = false) {
        Surface(color = MaterialTheme.colorScheme.surfaceContainerLow) {
            MergedAddSheetContent(
                state = DiscoverAddSheetState.MergedVerify(
                    mediaTypeKind = MediaTypeKind.ANIME,
                    sourceProvider = AuthProvider.ANILIST,
                    anilistItem = alItem,
                    malItem = malItem,
                    anilistAutoMatchState = ProviderAutoMatchState.Matched,
                    malAutoMatchState = ProviderAutoMatchState.Matched,
                    autoLookupMalId = 52991L,
                ),
                malLocalEntries = emptyList(),
                anilistLocalEntries = emptyList(),
                onDismiss = {},
                onSelectStatus = {},
                onRetryAutoMatch = {},
                onToggleSkipProvider = { _, _ -> },
                onStartOverrideSearch = {},
                onOverrideSearchQueryChange = {},
                onRetryOverrideSearch = {},
                onCloseOverrideSearch = {},
                onInspectOverrideCandidate = {},
                onCloseOverridePreview = {},
                onConfirmOverrideCandidate = {},
                onConfirmAdd = {},
            )
        }
    }
}

@Preview(name = "Single Add Sheet Light", showBackground = true)
@Preview(
    name = "Single Add Sheet Dark",
    showBackground = true,
    uiMode = Configuration.UI_MODE_NIGHT_YES,
)
@Composable
private fun SingleAccountAddSheetPreview() {
    val item = CatalogMediaItem(
        provider = AuthProvider.MAL,
        mediaTypeKind = MediaTypeKind.MANGA,
        providerMediaId = 136210L,
        idMal = 136210L,
        titleRomaji = "Sudachi no Maoujou",
        titleEnglish = "The Fledgling Demon Lord's Starter Shop",
        totalUnits = 42,
        totalVolumes = 8,
        mediaFormat = "manga",
        meanScore10 = 7.6,
    )
    DangoTheme(dynamicColor = false) {
        Surface(color = MaterialTheme.colorScheme.surfaceContainerLow) {
            SingleAccountAddSheetContent(
                state = DiscoverAddSheetState.SingleAccount(
                    item = item,
                    mode = WatchlistMode.MAL_ONLY,
                ),
                onDismiss = {},
                onSelectStatus = {},
                onConfirmAdd = {},
            )
        }
    }
}
