package com.manny0730.dango.ui.watchlist

import android.content.res.Configuration
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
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
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.LinkOff
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SheetValue
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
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
import com.manny0730.dango.data.list.LinkedProviderPart
import com.manny0730.dango.data.list.MismatchInfo
import com.manny0730.dango.data.list.ReconciledWatchlistItem
import com.manny0730.dango.data.list.WatchlistDisplayHelpers
import com.manny0730.dango.data.list.WatchlistMode
import com.manny0730.dango.ui.components.CatalogSearchPanel
import com.manny0730.dango.ui.components.MatchVerificationPreviewContent
import com.manny0730.dango.ui.components.mergeCachedAndRemoteCandidates
import com.manny0730.dango.ui.theme.DangoTheme

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SplitCourLinkSheet(
    item: ReconciledWatchlistItem,
    mode: WatchlistMode?,
    malCandidates: List<ProviderAnimeEntryEntity>,
    anilistCandidates: List<ProviderAnimeEntryEntity>,
    linkSearchState: LinkCatalogSearchUiState,
    onDismiss: () -> Unit,
    onStartCatalogSearch: (AuthProvider, String) -> Unit,
    onCatalogQueryChange: (String) -> Unit,
    onRetryCatalogSearch: () -> Unit,
    onClearCatalogSearch: () -> Unit,
    onInspectCandidate: (CatalogMediaItem) -> Unit,
    onCloseCandidatePreview: () -> Unit,
    onResolveDivergence: (AuthProvider) -> Unit,
    onUnlinkGroup: () -> Unit,
    onSaveChain: (
        malPartIds: List<Long>,
        anilistPartIds: List<Long>,
        primaryDisplayProvider: AuthProvider,
        catalogAdditions: List<CatalogMediaItem>,
    ) -> Unit,
    onResetManualLink: () -> Unit,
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
        SplitCourLinkSheetContent(
            item = item,
            mode = mode,
            malCandidates = malCandidates,
            anilistCandidates = anilistCandidates,
            linkSearchState = linkSearchState,
            titleLanguage = titleLanguage,
            onStartCatalogSearch = onStartCatalogSearch,
            onCatalogQueryChange = onCatalogQueryChange,
            onRetryCatalogSearch = onRetryCatalogSearch,
            onClearCatalogSearch = onClearCatalogSearch,
            onInspectCandidate = onInspectCandidate,
            onCloseCandidatePreview = onCloseCandidatePreview,
            onResolveDivergence = onResolveDivergence,
            onUnlinkGroup = onUnlinkGroup,
            onSaveChain = onSaveChain,
            onResetManualLink = onResetManualLink,
        )
        Spacer(
            modifier = Modifier.windowInsetsBottomHeight(
                WindowInsets.navigationBars.union(WindowInsets.ime),
            ),
        )
    }
}

@Composable
internal fun SplitCourLinkSheetContent(
    item: ReconciledWatchlistItem,
    mode: WatchlistMode?,
    malCandidates: List<ProviderAnimeEntryEntity>,
    anilistCandidates: List<ProviderAnimeEntryEntity>,
    linkSearchState: LinkCatalogSearchUiState,
    onStartCatalogSearch: (AuthProvider, String) -> Unit,
    onCatalogQueryChange: (String) -> Unit,
    onRetryCatalogSearch: () -> Unit,
    onClearCatalogSearch: () -> Unit,
    onInspectCandidate: (CatalogMediaItem) -> Unit,
    onCloseCandidatePreview: () -> Unit,
    onResolveDivergence: (AuthProvider) -> Unit,
    onUnlinkGroup: () -> Unit,
    onSaveChain: (
        malPartIds: List<Long>,
        anilistPartIds: List<Long>,
        primaryDisplayProvider: AuthProvider,
        catalogAdditions: List<CatalogMediaItem>,
    ) -> Unit,
    onResetManualLink: () -> Unit,
    modifier: Modifier = Modifier,
    titleLanguage: TitleLanguagePreference = TitleLanguagePreference.ENGLISH,
) {
    val haptics = LocalHapticFeedback.current
    val isManga = item.mediaTypeKind == MediaTypeKind.MANGA
    val unitTitle = if (isManga) "Ch" else "Ep"
    val unitLower = if (isManga) "ch" else "ep"

    val malById = remember(malCandidates) { malCandidates.associateBy { it.providerMediaId } }
    val alById = remember(anilistCandidates) { anilistCandidates.associateBy { it.providerMediaId } }

    val malPartIds = remember(item.groupId) {
        mutableStateListOf<Long>().apply {
            addAll(item.malParts.sortedBy { it.sequenceOrder }.map { it.entry.providerMediaId })
        }
    }
    val alPartIds = remember(item.groupId) {
        mutableStateListOf<Long>().apply {
            addAll(item.anilistParts.sortedBy { it.sequenceOrder }.map { it.entry.providerMediaId })
        }
    }
    val stagedCatalogAdditions = remember(item.groupId) {
        mutableStateMapOf<Pair<AuthProvider, Long>, CatalogMediaItem>()
    }

    var primaryDisplayProvider by remember(item.groupId) {
        mutableStateOf(item.primaryDisplayProvider)
    }
    var pickingProvider by remember(item.groupId) { mutableStateOf<AuthProvider?>(null) }
    var searchQuery by remember(item.groupId) { mutableStateOf("") }
    var previewCandidate by remember(item.groupId) { mutableStateOf<CatalogMediaItem?>(null) }

    // Dedicated Match Double-Check Preview view (instant zero-fade transition).
    val inspecting = previewCandidate
    if (inspecting != null) {
        MatchVerificationPreviewContent(
            candidate = inspecting,
            mode = mode,
            titleLanguage = titleLanguage,
            enrichedDetail = linkSearchState.previewDetail?.takeIf {
                it.provider == inspecting.provider && it.providerMediaId == inspecting.providerMediaId
            },
            isDetailLoading = linkSearchState.isPreviewDetailLoading,
            confirmButtonLabel = stringResource(
                if (inspecting.isInUserList) {
                    R.string.link_sheet_confirm_and_link
                } else {
                    R.string.link_sheet_add_and_link
                },
            ),
            onBack = {
                previewCandidate = null
                onCloseCandidatePreview()
            },
            onConfirm = {
                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                val targetList = if (inspecting.provider == AuthProvider.MAL) malPartIds else alPartIds
                if (inspecting.providerMediaId !in targetList) {
                    targetList.add(inspecting.providerMediaId)
                }
                val existsInLocalCache = if (inspecting.provider == AuthProvider.MAL) {
                    malById.containsKey(inspecting.providerMediaId)
                } else {
                    alById.containsKey(inspecting.providerMediaId)
                }
                if (!existsInLocalCache) {
                    stagedCatalogAdditions[inspecting.provider to inspecting.providerMediaId] = inspecting
                }
                previewCandidate = null
                pickingProvider = null
                searchQuery = ""
                onCloseCandidatePreview()
                onClearCatalogSearch()
            },
            modifier = modifier,
        )
        return
    }

    val mismatch = item.mismatch
    val hasDivergence = mismatch != null &&
        (mismatch.hasProgressDivergence || mismatch.hasStatusDivergence)

    Column(
        modifier = modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 18.dp)
            .padding(bottom = 18.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = stringResource(R.string.link_sheet_title),
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = item.displayTitle,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }

        // Section 1: Compact one-tap divergence resolution
        if (mismatch != null && (mismatch.hasProgressDivergence || mismatch.hasStatusDivergence)) {
            Surface(
                shape = MaterialTheme.shapes.medium,
                color = MaterialTheme.colorScheme.surfaceContainer,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier.padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Text(
                        text = stringResource(
                            R.string.link_sheet_divergence_summary,
                            unitTitle,
                            mismatch.malProgress,
                            WatchlistDisplayHelpers.shortStatusLabel(mismatch.malStatus, mode, item.mediaTypeKind),
                            mismatch.anilistProgress,
                            WatchlistDisplayHelpers.shortStatusLabel(mismatch.anilistStatus, mode, item.mediaTypeKind),
                        ),
                        style = MaterialTheme.typography.labelLarge.copy(fontFeatureSettings = "tnum"),
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        FilledTonalButton(
                            onClick = { onResolveDivergence(AuthProvider.MAL) },
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                            modifier = Modifier.weight(1f),
                        ) {
                            Text(
                                text = stringResource(R.string.link_sheet_sync_to_mal),
                                style = MaterialTheme.typography.labelLarge,
                                maxLines = 1,
                            )
                        }
                        FilledTonalButton(
                            onClick = { onResolveDivergence(AuthProvider.ANILIST) },
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                            modifier = Modifier.weight(1f),
                        ) {
                            Text(
                                text = stringResource(R.string.link_sheet_sync_to_anilist),
                                style = MaterialTheme.typography.labelLarge,
                                maxLines = 1,
                            )
                        }
                    }
                    if (item.isLinkedAcrossProviders) {
                        TextButton(
                            onClick = onUnlinkGroup,
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.LinkOff,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp),
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = stringResource(R.string.link_sheet_keep_unlinked),
                                style = MaterialTheme.typography.labelLarge,
                            )
                        }
                    }
                }
            }
        }

        // Section 2: Split-cour / multi-part chaining for MAL & AniList
        ProviderChainSection(
            providerLabel = stringResource(R.string.provider_mal_name),
            unitTitle = unitTitle,
            partIds = malPartIds,
            lookup = { id ->
                val existing = malById[id] ?: item.malParts.firstOrNull { it.entry.providerMediaId == id }?.entry
                when {
                    existing != null -> StagedPartDisplay(
                        title = existing.resolveTitle(titleLanguage),
                        totalUnits = existing.totalEpisodes,
                        isPendingAddition = false,
                    )

                    else -> stagedCatalogAdditions[AuthProvider.MAL to id]?.let { added ->
                        StagedPartDisplay(
                            title = added.resolveTitle(titleLanguage),
                            totalUnits = added.totalUnits,
                            isPendingAddition = true,
                        )
                    }
                }
            },
            onRemovePart = { id ->
                if (malPartIds.size + alPartIds.size > 1) {
                    malPartIds.remove(id)
                    stagedCatalogAdditions.remove(AuthProvider.MAL to id)
                }
            },
            onAddClick = {
                if (pickingProvider == AuthProvider.MAL) {
                    pickingProvider = null
                    searchQuery = ""
                    onClearCatalogSearch()
                } else {
                    val seededQuery = item.displayTitle
                    pickingProvider = AuthProvider.MAL
                    searchQuery = seededQuery
                    onStartCatalogSearch(AuthProvider.MAL, seededQuery)
                }
            },
        )

        ProviderChainSection(
            providerLabel = stringResource(R.string.provider_anilist_name),
            unitTitle = unitTitle,
            partIds = alPartIds,
            lookup = { id ->
                val existing = alById[id] ?: item.anilistParts.firstOrNull { it.entry.providerMediaId == id }?.entry
                when {
                    existing != null -> StagedPartDisplay(
                        title = existing.resolveTitle(titleLanguage),
                        totalUnits = existing.totalEpisodes,
                        isPendingAddition = false,
                    )

                    else -> stagedCatalogAdditions[AuthProvider.ANILIST to id]?.let { added ->
                        StagedPartDisplay(
                            title = added.resolveTitle(titleLanguage),
                            totalUnits = added.totalUnits,
                            isPendingAddition = true,
                        )
                    }
                }
            },
            onRemovePart = { id ->
                if (malPartIds.size + alPartIds.size > 1) {
                    alPartIds.remove(id)
                    stagedCatalogAdditions.remove(AuthProvider.ANILIST to id)
                }
            },
            onAddClick = {
                if (pickingProvider == AuthProvider.ANILIST) {
                    pickingProvider = null
                    searchQuery = ""
                    onClearCatalogSearch()
                } else {
                    val seededQuery = item.displayTitle
                    pickingProvider = AuthProvider.ANILIST
                    searchQuery = seededQuery
                    onStartCatalogSearch(AuthProvider.ANILIST, seededQuery)
                }
            },
        )

        // Inline smart recommendations + full-library live search picker
        val activePickerProvider = pickingProvider
        if (activePickerProvider != null) {
            val excludedIds = if (activePickerProvider == AuthProvider.MAL) {
                malPartIds.toSet()
            } else {
                alPartIds.toSet()
            }
            val localCandidates = if (activePickerProvider == AuthProvider.MAL) {
                malCandidates
            } else {
                anilistCandidates
            }
            val remoteForProvider = if (linkSearchState.provider == activePickerProvider) {
                linkSearchState.remoteResults
            } else {
                emptyList()
            }
            val activeSearchError = if (linkSearchState.provider == activePickerProvider) {
                linkSearchState.error
            } else {
                null
            }
            val isRemoteSearching = linkSearchState.provider == activePickerProvider &&
                linkSearchState.isLoading

            val mergedResults = remember(
                localCandidates,
                remoteForProvider,
                excludedIds,
                searchQuery,
                item.displayTitle,
            ) {
                mergeCachedAndRemoteCandidates(
                    localEntries = localCandidates,
                    remoteItems = remoteForProvider,
                    excludedIds = excludedIds,
                    query = searchQuery,
                    referenceTitle = item.displayTitle,
                )
            }

            CatalogSearchPanel(
                provider = activePickerProvider,
                query = searchQuery,
                isLoading = isRemoteSearching,
                error = activeSearchError,
                candidates = mergedResults,
                unitLower = unitLower,
                titleLanguage = titleLanguage,
                onQueryChange = { updated ->
                    searchQuery = updated
                    onCatalogQueryChange(updated)
                },
                onRetry = onRetryCatalogSearch,
                onSelectCandidate = { candidate ->
                    previewCandidate = candidate
                    onInspectCandidate(candidate)
                },
            )
        }

        // Compact segmented display source selector
        if (malPartIds.isNotEmpty() && alPartIds.isNotEmpty()) {
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = stringResource(
                        if (isManga) {
                            R.string.link_sheet_display_source_manga
                        } else {
                            R.string.link_sheet_display_source_anime
                        },
                    ),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                val providers = listOf(AuthProvider.MAL, AuthProvider.ANILIST)
                SingleChoiceSegmentedButtonRow(
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    providers.forEachIndexed { index, provider ->
                        val label = if (provider == AuthProvider.MAL) {
                            stringResource(R.string.provider_mal_name)
                        } else {
                            stringResource(R.string.provider_anilist_name)
                        }
                        SegmentedButton(
                            selected = primaryDisplayProvider == provider,
                            onClick = { primaryDisplayProvider = provider },
                            shape = SegmentedButtonDefaults.itemShape(
                                index = index,
                                count = providers.size,
                            ),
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

        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

        // Compact footer actions
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            if (item.isManualOverride) {
                TextButton(
                    onClick = onResetManualLink,
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                ) {
                    Text(text = stringResource(R.string.link_sheet_reset_auto))
                }
            } else if (!hasDivergence && item.isLinkedAcrossProviders) {
                TextButton(
                    onClick = onUnlinkGroup,
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                ) {
                    Text(text = stringResource(R.string.link_sheet_keep_unlinked))
                }
            } else {
                Spacer(modifier = Modifier.width(1.dp))
            }

            Button(
                onClick = {
                    val activeAdditions = buildList {
                        for (id in malPartIds) {
                            stagedCatalogAdditions[AuthProvider.MAL to id]?.let(::add)
                        }
                        for (id in alPartIds) {
                            stagedCatalogAdditions[AuthProvider.ANILIST to id]?.let(::add)
                        }
                    }
                    onSaveChain(
                        malPartIds.toList(),
                        alPartIds.toList(),
                        primaryDisplayProvider,
                        activeAdditions,
                    )
                },
                enabled = malPartIds.isNotEmpty() || alPartIds.isNotEmpty(),
                contentPadding = PaddingValues(horizontal = 20.dp, vertical = 8.dp),
            ) {
                Text(text = stringResource(R.string.action_save))
            }
        }
    }
}

private data class StagedPartDisplay(
    val title: String,
    val totalUnits: Int?,
    val isPendingAddition: Boolean,
)

@Composable
private fun ProviderChainSection(
    providerLabel: String,
    unitTitle: String,
    partIds: List<Long>,
    lookup: (Long) -> StagedPartDisplay?,
    onRemovePart: (Long) -> Unit,
    onAddClick: () -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = providerLabel,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            TextButton(
                onClick = onAddClick,
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Add,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp),
                )
                Spacer(modifier = Modifier.width(4.dp))
                Text(
                    text = stringResource(R.string.link_sheet_add_part),
                    style = MaterialTheme.typography.labelLarge,
                )
            }
        }

        if (partIds.isEmpty()) {
            Text(
                text = stringResource(R.string.link_sheet_none_linked),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        } else {
            var offset = 0
            partIds.forEachIndexed { index, id ->
                val part = lookup(id)
                val span = part?.totalUnits ?: 0
                val rangeLabel = if (span > 0) {
                    "${offset + 1}–${offset + span}"
                } else {
                    "${offset + 1}–?"
                }
                offset += span

                Surface(
                    shape = MaterialTheme.shapes.small,
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 12.dp, end = 4.dp, top = 2.dp, bottom = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Text(
                                    text = part?.title ?: "#$id",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f, fill = false),
                                )
                                if (part?.isPendingAddition == true) {
                                    Text(
                                        text = stringResource(R.string.link_sheet_will_add_tag),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.primary,
                                        maxLines = 1,
                                    )
                                }
                            }
                            Text(
                                text = "Part ${index + 1} · $unitTitle $rangeLabel",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        IconButton(
                            onClick = { onRemovePart(id) },
                            modifier = Modifier.size(48.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = stringResource(R.string.action_remove),
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Preview(name = "Split Cour Sheet Light", showBackground = true)
@Preview(
    name = "Split Cour Sheet Dark",
    showBackground = true,
    uiMode = Configuration.UI_MODE_NIGHT_YES,
)
@Composable
private fun SplitCourSheetPreview() {
    val malPart1 = ProviderAnimeEntryEntity(
        provider = AuthProvider.MAL,
        mediaTypeKind = MediaTypeKind.ANIME,
        providerMediaId = 1001L,
        idMal = 1001L,
        titleRomaji = "Mushoku Tensei II",
        totalEpisodes = 12,
        userStatus = UnifiedWatchStatus.WATCHING,
        progress = 10,
        scoreRaw = 8.0,
        scoreNormalized10 = 8.0,
    )
    val alEntry = ProviderAnimeEntryEntity(
        provider = AuthProvider.ANILIST,
        mediaTypeKind = MediaTypeKind.ANIME,
        providerMediaId = 2001L,
        idMal = 1001L,
        titleRomaji = "Mushoku Tensei II",
        totalEpisodes = 24,
        userStatus = UnifiedWatchStatus.WATCHING,
        progress = 14,
        scoreRaw = 8.0,
        scoreNormalized10 = 8.0,
    )
    val item = ReconciledWatchlistItem(
        groupId = "auto:ANIME:mal:1001",
        mediaTypeKind = MediaTypeKind.ANIME,
        displayTitle = "Mushoku Tensei II",
        coverUrl = null,
        effectiveStatus = UnifiedWatchStatus.WATCHING,
        effectiveProgress = 14,
        effectiveTotalEpisodes = 24,
        effectiveScoreNormalized10 = 8.0,
        effectiveIsRewatching = false,
        updatedAtEpochSec = 100L,
        primaryDisplayProvider = AuthProvider.ANILIST,
        malParts = listOf(LinkedProviderPart(malPart1)),
        anilistParts = listOf(LinkedProviderPart(alEntry)),
        mismatch = MismatchInfo(
            hasEpisodeCountMismatch = true,
            malTotalEpisodes = 12,
            anilistTotalEpisodes = 24,
            hasProgressDivergence = true,
            hasStatusDivergence = false,
            malProgress = 10,
            anilistProgress = 14,
            malStatus = UnifiedWatchStatus.WATCHING,
            anilistStatus = UnifiedWatchStatus.WATCHING,
            malIsRewatching = false,
            anilistIsRewatching = false,
        ),
        isManualOverride = false,
        isExplicitlyUnlinked = false,
        hasPendingSync = false,
        singleSourceProvider = null,
    )
    DangoTheme(dynamicColor = false) {
        Surface(color = MaterialTheme.colorScheme.surfaceContainerLow) {
            SplitCourLinkSheetContent(
                item = item,
                mode = WatchlistMode.MERGED,
                malCandidates = listOf(malPart1),
                anilistCandidates = listOf(alEntry),
                linkSearchState = LinkCatalogSearchUiState(),
                onStartCatalogSearch = { _, _ -> },
                onCatalogQueryChange = {},
                onRetryCatalogSearch = {},
                onClearCatalogSearch = {},
                onInspectCandidate = {},
                onCloseCandidatePreview = {},
                onResolveDivergence = {},
                onUnlinkGroup = {},
                onSaveChain = { _, _, _, _ -> },
                onResetManualLink = {},
            )
        }
    }
}

@Preview(name = "Match Preview Light", showBackground = true)
@Preview(
    name = "Match Preview Dark",
    showBackground = true,
    uiMode = Configuration.UI_MODE_NIGHT_YES,
)
@Composable
private fun MatchVerificationPreviewSample() {
    DangoTheme(dynamicColor = false) {
        Surface(color = MaterialTheme.colorScheme.surfaceContainerLow) {
            MatchVerificationPreviewContent(
                candidate = CatalogMediaItem(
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
                    seasonYear = 2021,
                    synopsis = "After the Demon Lord's defeat, a struggling starter-town item shop owner inherits an unusual guest and tries to keep his shop afloat.",
                    isInUserList = false,
                ),
                mode = WatchlistMode.MERGED,
                enrichedDetail = null,
                isDetailLoading = false,
                confirmButtonLabel = stringResource(R.string.link_sheet_add_and_link),
                onBack = {},
                onConfirm = {},
            )
        }
    }
}
