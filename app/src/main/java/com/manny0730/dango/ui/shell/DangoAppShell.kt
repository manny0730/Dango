package com.manny0730.dango.ui.shell

import android.content.res.Configuration
import androidx.activity.compose.BackHandler
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.MenuBook
import androidx.compose.material.icons.automirrored.rounded.MenuBook
import androidx.compose.material.icons.outlined.Explore
import androidx.compose.material.icons.outlined.PlayCircle
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Explore
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.PlayCircle
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import com.manny0730.dango.R
import com.manny0730.dango.core.database.MediaTypeKind
import com.manny0730.dango.core.database.UnifiedWatchStatus
import com.manny0730.dango.core.security.AuthProvider
import com.manny0730.dango.data.catalog.CatalogMediaItem
import com.manny0730.dango.data.list.ReconciledWatchlistItem
import com.manny0730.dango.data.list.WATCHLIST_TAB_ORDER
import com.manny0730.dango.data.list.WatchlistDisplayHelpers
import com.manny0730.dango.data.list.WatchlistMode
import com.manny0730.dango.data.list.WatchlistSortOption
import com.manny0730.dango.ui.auth.AuthOperationState
import com.manny0730.dango.ui.auth.AuthUiState
import com.manny0730.dango.ui.auth.ConnectedAccountUi
import com.manny0730.dango.ui.components.AuthErrorBanner
import com.manny0730.dango.ui.components.DangoModeIndicator
import com.manny0730.dango.ui.discover.DiscoverAddSheet
import com.manny0730.dango.ui.discover.DiscoverScreen
import com.manny0730.dango.ui.discover.DiscoverUiState
import com.manny0730.dango.ui.overview.MediaOverviewScreen
import com.manny0730.dango.ui.theme.DangoTheme
import com.manny0730.dango.ui.watchlist.MediaListUiState
import com.manny0730.dango.ui.watchlist.QuickEditSheet
import com.manny0730.dango.ui.watchlist.SplitCourLinkSheet
import com.manny0730.dango.ui.watchlist.WatchlistScreen
import com.manny0730.dango.ui.watchlist.WatchlistUiState
import kotlin.math.roundToInt
import kotlinx.serialization.Serializable

@Serializable
private data object MainShellRoute

@Serializable
private data class MediaOverviewRoute(
    val mediaTypeKind: String,
    val groupId: String? = null,
    val catalogProvider: String? = null,
    val catalogMediaTypeKind: String? = null,
    val catalogMediaId: Long = -1L,
)

private data class TopLevelTabSpec(
    val tab: ShellTab,
    val labelRes: Int,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
)

private const val OVERVIEW_TRANSITION_MS = 180
private const val MAIN_SHELL_PARALLAX_FRACTION = 0.18f

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DangoAppShell(
    uiState: AuthUiState,
    watchlistUiState: WatchlistUiState,
    discoverUiState: DiscoverUiState,
    onOpenAccountSwitcher: () -> Unit,
    onDismissAccountSwitcher: () -> Unit,
    onSwitchProvider: (AuthProvider) -> Unit,
    onToggleMergedMode: (Boolean) -> Unit,
    onConnectProvider: (AuthProvider) -> Unit,
    onSignOutProvider: (AuthProvider) -> Unit,
    onDismissError: () -> Unit,
    onSelectMediaKind: (MediaTypeKind) -> Unit,
    onSelectStatus: (MediaTypeKind, UnifiedWatchStatus) -> Unit,
    onSelectAll: (MediaTypeKind) -> Unit,
    onSearchQueryChange: (MediaTypeKind, String) -> Unit,
    onSelectSort: (MediaTypeKind, WatchlistSortOption) -> Unit,
    onPullToRefresh: (MediaTypeKind) -> Unit,
    onRetrySync: (MediaTypeKind) -> Unit,
    onIncrementEpisode: (ReconciledWatchlistItem) -> Unit,
    onUndoInline: (MediaTypeKind, String) -> Unit,
    onUndoTombstone: (MediaTypeKind, String) -> Unit,
    onDismissTombstone: (MediaTypeKind, String) -> Unit,
    onDismissAllTombstones: (MediaTypeKind) -> Unit,
    onDismissStatusNotice: () -> Unit,
    onQuickMoveStatus: (ReconciledWatchlistItem, UnifiedWatchStatus) -> Unit,
    onOpenQuickEdit: (MediaTypeKind, String) -> Unit,
    onDismissQuickEdit: (MediaTypeKind) -> Unit,
    onSaveQuickEdit: (
        item: ReconciledWatchlistItem,
        status: UnifiedWatchStatus,
        progress: Int,
        progressVolumes: Int,
        scoreNormalized10: Double,
        isRewatching: Boolean,
    ) -> Unit,
    onDeleteEntry: (ReconciledWatchlistItem) -> Unit,
    onOpenSplitCourSheet: (MediaTypeKind, String) -> Unit,
    onDismissSplitCourSheet: (MediaTypeKind) -> Unit,
    onStartLinkCatalogSearch: (MediaTypeKind, AuthProvider, String) -> Unit,
    onLinkCatalogQueryChange: (MediaTypeKind, String) -> Unit,
    onRetryLinkCatalogSearch: (MediaTypeKind) -> Unit,
    onClearLinkCatalogSearch: (MediaTypeKind) -> Unit,
    onInspectLinkCandidate: (MediaTypeKind, CatalogMediaItem) -> Unit,
    onCloseLinkCandidatePreview: (MediaTypeKind) -> Unit,
    onResolveDivergence: (ReconciledWatchlistItem, AuthProvider) -> Unit,
    onUnlinkGroup: (ReconciledWatchlistItem) -> Unit,
    onSaveSplitCourChain: (
        item: ReconciledWatchlistItem,
        malPartIds: List<Long>,
        anilistPartIds: List<Long>,
        primaryDisplayProvider: AuthProvider,
        catalogAdditions: List<CatalogMediaItem>,
    ) -> Unit,
    onResetManualLink: (MediaTypeKind, String) -> Unit,
    onOpenMediaOverview: (ReconciledWatchlistItem, Boolean) -> Unit,
    onOpenUnlistedMediaOverview: (CatalogMediaItem, Boolean) -> Unit,
    onOpenCatalogOverviewById: (AuthProvider, MediaTypeKind, Long, Boolean) -> Unit,
    onClearMediaOverview: () -> Unit,
    onDiscoverActivated: () -> Unit,
    onDiscoverSelectMediaKind: (MediaTypeKind) -> Unit,
    onDiscoverSearchQueryChange: (MediaTypeKind, String) -> Unit,
    onDiscoverRetrySearch: (MediaTypeKind) -> Unit,
    onDiscoverPullToRefresh: (MediaTypeKind) -> Unit,
    onDiscoverRetryBrowse: (MediaTypeKind) -> Unit,
    onDiscoverOpenAddSheet: (CatalogMediaItem) -> Unit,
    onDiscoverDismissAddSheet: () -> Unit,
    onDiscoverSelectAddStatus: (UnifiedWatchStatus) -> Unit,
    onDiscoverRetryAutoMatch: () -> Unit,
    onDiscoverToggleSkipProvider: (AuthProvider, Boolean) -> Unit,
    onDiscoverStartOverrideSearch: (AuthProvider) -> Unit,
    onDiscoverOverrideSearchQueryChange: (String) -> Unit,
    onDiscoverRetryOverrideSearch: () -> Unit,
    onDiscoverCloseOverrideSearch: () -> Unit,
    onDiscoverInspectOverrideCandidate: (CatalogMediaItem) -> Unit,
    onDiscoverCloseOverridePreview: () -> Unit,
    onDiscoverConfirmOverrideCandidate: () -> Unit,
    onDiscoverConfirmAdd: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val isOnOverview = backStackEntry?.destination?.hasRoute(MediaOverviewRoute::class) == true

    var activeShellTab by rememberSaveable { mutableStateOf(ShellTab.ANIME) }
    var categoryDropdownExpanded by remember { mutableStateOf(false) }
    val tabStateHolder = rememberSaveableStateHolder()

    LaunchedEffect(activeShellTab) {
        categoryDropdownExpanded = false
        when (activeShellTab) {
            ShellTab.ANIME -> onSelectMediaKind(MediaTypeKind.ANIME)
            ShellTab.MANGA -> onSelectMediaKind(MediaTypeKind.MANGA)
            ShellTab.DISCOVER -> Unit
        }
    }

    LaunchedEffect(isOnOverview) {
        if (isOnOverview) {
            categoryDropdownExpanded = false
        } else if (watchlistUiState.overview.groupId != null ||
            watchlistUiState.overview.seedCatalogItem != null
        ) {
            onClearMediaOverview()
        }
    }

    val tabs = remember {
        listOf(
            TopLevelTabSpec(
                tab = ShellTab.ANIME,
                labelRes = R.string.nav_anime,
                selectedIcon = Icons.Rounded.PlayCircle,
                unselectedIcon = Icons.Outlined.PlayCircle,
            ),
            TopLevelTabSpec(
                tab = ShellTab.MANGA,
                labelRes = R.string.nav_manga,
                selectedIcon = Icons.AutoMirrored.Rounded.MenuBook,
                unselectedIcon = Icons.AutoMirrored.Outlined.MenuBook,
            ),
            TopLevelTabSpec(
                tab = ShellTab.DISCOVER,
                labelRes = R.string.nav_discover,
                selectedIcon = Icons.Rounded.Explore,
                unselectedIcon = Icons.Outlined.Explore,
            ),
        )
    }

    fun openOverviewForItem(item: ReconciledWatchlistItem) {
        categoryDropdownExpanded = false
        onOpenMediaOverview(item, false)
        navController.navigate(
            MediaOverviewRoute(
                mediaTypeKind = item.mediaTypeKind.name,
                groupId = item.groupId,
            ),
        ) {
            launchSingleTop = true
        }
    }

    fun openOverviewForCatalogItem(catalogItem: CatalogMediaItem) {
        categoryDropdownExpanded = false
        val trackedMatch = watchlistUiState.findItemForCatalogMedia(catalogItem)
        if (trackedMatch != null) {
            onOpenMediaOverview(trackedMatch, false)
            navController.navigate(
                MediaOverviewRoute(
                    mediaTypeKind = trackedMatch.mediaTypeKind.name,
                    groupId = trackedMatch.groupId,
                    catalogProvider = catalogItem.provider.name,
                    catalogMediaTypeKind = catalogItem.mediaTypeKind.name,
                    catalogMediaId = catalogItem.providerMediaId,
                ),
            ) {
                launchSingleTop = true
            }
        } else {
            onOpenUnlistedMediaOverview(catalogItem, false)
            navController.navigate(
                MediaOverviewRoute(
                    mediaTypeKind = catalogItem.mediaTypeKind.name,
                    groupId = null,
                    catalogProvider = catalogItem.provider.name,
                    catalogMediaTypeKind = catalogItem.mediaTypeKind.name,
                    catalogMediaId = catalogItem.providerMediaId,
                ),
            ) {
                launchSingleTop = true
            }
        }
    }

    val predictiveOverviewPopEnter = slideInHorizontally(
        animationSpec = tween(
            durationMillis = OVERVIEW_TRANSITION_MS,
            easing = LinearEasing,
        ),
    ) { fullWidth -> -(fullWidth * MAIN_SHELL_PARALLAX_FRACTION).roundToInt() }

    val predictiveOverviewPopExit = slideOutHorizontally(
        animationSpec = tween(
            durationMillis = OVERVIEW_TRANSITION_MS,
            easing = LinearEasing,
        ),
    ) { fullWidth -> fullWidth }

    // Root NavHost decouples MainShellRoute's Scaffold from full-screen MediaOverviewRoute so
    // entering and Predictive Back exiting never trigger double-header or bottom-bar layout jumps.
    NavHost(
        navController = navController,
        startDestination = MainShellRoute,
        predictivePopEnterTransition = { predictiveOverviewPopEnter },
        predictivePopExitTransition = { predictiveOverviewPopExit },
        modifier = modifier.fillMaxSize(),
    ) {
        composable<MainShellRoute>(
            enterTransition = { EnterTransition.None },
            exitTransition = {
                slideOutHorizontally(
                    animationSpec = tween(
                        durationMillis = OVERVIEW_TRANSITION_MS,
                        easing = FastOutSlowInEasing,
                    ),
                ) { fullWidth -> -(fullWidth * MAIN_SHELL_PARALLAX_FRACTION).roundToInt() }
            },
            popEnterTransition = {
                slideInHorizontally(
                    animationSpec = tween(
                        durationMillis = OVERVIEW_TRANSITION_MS,
                        easing = FastOutSlowInEasing,
                    ),
                ) { fullWidth -> -(fullWidth * MAIN_SHELL_PARALLAX_FRACTION).roundToInt() }
            },
            popExitTransition = { ExitTransition.None },
        ) {
            BackHandler(enabled = activeShellTab != ShellTab.ANIME) {
                activeShellTab = ShellTab.ANIME
            }

            val watchlistMode = uiState.watchlistMode

            Scaffold(
                modifier = Modifier.fillMaxSize(),
                containerColor = MaterialTheme.colorScheme.surface,
                contentWindowInsets = WindowInsets.safeDrawing,
                topBar = {
                    Column {
                        TopAppBar(
                            title = {
                                ShellTopBarTitleWithDropdown(
                                    activeTab = activeShellTab,
                                    watchlistUiState = watchlistUiState,
                                    expanded = categoryDropdownExpanded,
                                    onToggleExpanded = {
                                        categoryDropdownExpanded = !categoryDropdownExpanded
                                    },
                                    onDismiss = { categoryDropdownExpanded = false },
                                    onSelectAll = { kind ->
                                        categoryDropdownExpanded = false
                                        onSelectAll(kind)
                                    },
                                    onSelectStatus = { kind, status ->
                                        categoryDropdownExpanded = false
                                        onSelectStatus(kind, status)
                                    },
                                )
                            },
                            actions = {
                                if (watchlistMode != null) {
                                    DangoModeIndicator(
                                        mode = watchlistMode,
                                        onClick = {
                                            categoryDropdownExpanded = false
                                            onOpenAccountSwitcher()
                                        },
                                        modifier = Modifier.padding(end = 4.dp),
                                    )
                                }
                            },
                            colors = TopAppBarDefaults.topAppBarColors(
                                containerColor = MaterialTheme.colorScheme.surface,
                                scrolledContainerColor = MaterialTheme.colorScheme.surfaceContainer,
                            ),
                        )
                        if (uiState.isAuthBusy) {
                            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                        }
                    }
                },
                bottomBar = {
                    DangoBottomNavigationBar(
                        tabs = tabs,
                        activeTab = activeShellTab,
                        onSelectTab = { selected ->
                            categoryDropdownExpanded = false
                            activeShellTab = selected
                        },
                    )
                },
            ) { innerPadding ->
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding),
                ) {
                    val errorState = uiState.authOperation as? AuthOperationState.Error
                    if (errorState != null) {
                        AuthErrorBanner(
                            error = errorState.error,
                            onRetry = onConnectProvider,
                            onDismiss = onDismissError,
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                        )
                    }

                    Box(modifier = Modifier.weight(1f)) {
                        tabStateHolder.SaveableStateProvider(activeShellTab) {
                            when (activeShellTab) {
                                ShellTab.ANIME -> WatchlistScreen(
                                    uiState = watchlistUiState.anime,
                                    statusNotice = watchlistUiState.statusNotice,
                                    onDismissStatusNotice = onDismissStatusNotice,
                                    onSearchQueryChange = { q ->
                                        onSearchQueryChange(MediaTypeKind.ANIME, q)
                                    },
                                    onSelectSort = { sort ->
                                        onSelectSort(MediaTypeKind.ANIME, sort)
                                    },
                                    onPullToRefresh = { onPullToRefresh(MediaTypeKind.ANIME) },
                                    onRetrySync = { onRetrySync(MediaTypeKind.ANIME) },
                                    onIncrementEpisode = onIncrementEpisode,
                                    onUndoInline = { groupId ->
                                        onUndoInline(MediaTypeKind.ANIME, groupId)
                                    },
                                    onUndoTombstone = { tombstoneId ->
                                        onUndoTombstone(MediaTypeKind.ANIME, tombstoneId)
                                    },
                                    onDismissTombstone = { tombstoneId ->
                                        onDismissTombstone(MediaTypeKind.ANIME, tombstoneId)
                                    },
                                    onDismissAllTombstones = {
                                        onDismissAllTombstones(MediaTypeKind.ANIME)
                                    },
                                    onQuickMoveStatus = onQuickMoveStatus,
                                    onOpenQuickEdit = { groupId ->
                                        onOpenQuickEdit(MediaTypeKind.ANIME, groupId)
                                    },
                                    onOpenOverview = ::openOverviewForItem,
                                    onDeleteEntry = onDeleteEntry,
                                    onOpenSplitCourSheet = { groupId ->
                                        onOpenSplitCourSheet(MediaTypeKind.ANIME, groupId)
                                    },
                                )

                                ShellTab.MANGA -> WatchlistScreen(
                                    uiState = watchlistUiState.manga,
                                    statusNotice = watchlistUiState.statusNotice,
                                    onDismissStatusNotice = onDismissStatusNotice,
                                    onSearchQueryChange = { q ->
                                        onSearchQueryChange(MediaTypeKind.MANGA, q)
                                    },
                                    onSelectSort = { sort ->
                                        onSelectSort(MediaTypeKind.MANGA, sort)
                                    },
                                    onPullToRefresh = { onPullToRefresh(MediaTypeKind.MANGA) },
                                    onRetrySync = { onRetrySync(MediaTypeKind.MANGA) },
                                    onIncrementEpisode = onIncrementEpisode,
                                    onUndoInline = { groupId ->
                                        onUndoInline(MediaTypeKind.MANGA, groupId)
                                    },
                                    onUndoTombstone = { tombstoneId ->
                                        onUndoTombstone(MediaTypeKind.MANGA, tombstoneId)
                                    },
                                    onDismissTombstone = { tombstoneId ->
                                        onDismissTombstone(MediaTypeKind.MANGA, tombstoneId)
                                    },
                                    onDismissAllTombstones = {
                                        onDismissAllTombstones(MediaTypeKind.MANGA)
                                    },
                                    onQuickMoveStatus = onQuickMoveStatus,
                                    onOpenQuickEdit = { groupId ->
                                        onOpenQuickEdit(MediaTypeKind.MANGA, groupId)
                                    },
                                    onOpenOverview = ::openOverviewForItem,
                                    onDeleteEntry = onDeleteEntry,
                                    onOpenSplitCourSheet = { groupId ->
                                        onOpenSplitCourSheet(MediaTypeKind.MANGA, groupId)
                                    },
                                )

                                ShellTab.DISCOVER -> DiscoverScreen(
                                    uiState = discoverUiState,
                                    statusNotice = watchlistUiState.statusNotice,
                                    onDismissStatusNotice = onDismissStatusNotice,
                                    onActivated = onDiscoverActivated,
                                    onSelectMediaKind = onDiscoverSelectMediaKind,
                                    onSearchQueryChange = onDiscoverSearchQueryChange,
                                    onRetrySearch = onDiscoverRetrySearch,
                                    onPullToRefresh = onDiscoverPullToRefresh,
                                    onRetryBrowse = onDiscoverRetryBrowse,
                                    onOpenItemOverview = ::openOverviewForCatalogItem,
                                    onRequestAddItem = onDiscoverOpenAddSheet,
                                    onOpenTrackedQuickEdit = { catalogItem ->
                                        val tracked = watchlistUiState.findItemForCatalogMedia(catalogItem)
                                        if (tracked != null) {
                                            onOpenQuickEdit(tracked.mediaTypeKind, tracked.groupId)
                                        } else {
                                            onDiscoverOpenAddSheet(catalogItem)
                                        }
                                    },
                                )
                            }
                        }
                    }
                }
            }
        }

        composable<MediaOverviewRoute>(
            enterTransition = {
                slideInHorizontally(
                    animationSpec = tween(
                        durationMillis = OVERVIEW_TRANSITION_MS,
                        easing = FastOutSlowInEasing,
                    ),
                ) { fullWidth -> fullWidth }
            },
            exitTransition = {
                slideOutHorizontally(
                    animationSpec = tween(
                        durationMillis = OVERVIEW_TRANSITION_MS,
                        easing = FastOutSlowInEasing,
                    ),
                ) { fullWidth -> fullWidth }
            },
            popEnterTransition = {
                slideInHorizontally(
                    animationSpec = tween(
                        durationMillis = OVERVIEW_TRANSITION_MS,
                        easing = FastOutSlowInEasing,
                    ),
                ) { fullWidth -> fullWidth }
            },
            popExitTransition = {
                slideOutHorizontally(
                    animationSpec = tween(
                        durationMillis = OVERVIEW_TRANSITION_MS,
                        easing = FastOutSlowInEasing,
                    ),
                ) { fullWidth -> fullWidth }
            },
        ) { entry ->
            val route = entry.toRoute<MediaOverviewRoute>()
            val mediaKind = runCatching {
                MediaTypeKind.valueOf(route.mediaTypeKind)
            }.getOrDefault(MediaTypeKind.ANIME)
            val catalogKind = route.catalogMediaTypeKind?.let { raw ->
                runCatching { MediaTypeKind.valueOf(raw) }.getOrNull()
            }
            val catalogProvider = route.catalogProvider?.let { raw ->
                runCatching { AuthProvider.valueOf(raw) }.getOrNull()
            }
            val catalogMediaId = route.catalogMediaId.takeIf { it > 0L }
            val catalogMatchesRouteKind = catalogKind == null || catalogKind == mediaKind

            val seedItem = watchlistUiState.overview.seedCatalogItem?.takeIf { seed ->
                seed.mediaTypeKind == mediaKind &&
                    (catalogMediaId == null || (catalogMatchesRouteKind && seed.provider == catalogProvider && seed.providerMediaId == catalogMediaId))
            }

            val resolvedItem = watchlistUiState.findOverviewItem(
                kind = mediaKind,
                groupId = route.groupId,
                catalogProvider = if (catalogMatchesRouteKind) catalogProvider else null,
                catalogMediaId = if (catalogMatchesRouteKind) catalogMediaId else null,
                catalogIdMal = seedItem?.idMal,
            )
            val mediaMode = watchlistUiState.stateFor(mediaKind).mode ?: uiState.watchlistMode
            val hasCatalogTarget = catalogMatchesRouteKind && catalogProvider != null && catalogMediaId != null

            LaunchedEffect(resolvedItem?.groupId, seedItem?.providerMediaId, catalogProvider, catalogMediaId) {
                when {
                    resolvedItem != null -> onOpenMediaOverview(resolvedItem, false)
                    seedItem != null -> onOpenUnlistedMediaOverview(seedItem, false)
                    hasCatalogTarget -> onOpenCatalogOverviewById(
                        catalogProvider!!,
                        mediaKind,
                        catalogMediaId!!,
                        false,
                    )

                    else -> navController.popBackStack()
                }
            }

            if (resolvedItem != null || seedItem != null || hasCatalogTarget) {
                MediaOverviewScreen(
                    item = resolvedItem,
                    seedCatalogItem = seedItem,
                    mode = mediaMode,
                    overviewState = watchlistUiState.overview,
                    statusNotice = watchlistUiState.statusNotice,
                    onDismissStatusNotice = onDismissStatusNotice,
                    onNavigateBack = { navController.popBackStack() },
                    onRetryDetail = {
                        when {
                            resolvedItem != null -> onOpenMediaOverview(resolvedItem, true)
                            seedItem != null -> onOpenUnlistedMediaOverview(seedItem, true)
                            hasCatalogTarget -> onOpenCatalogOverviewById(
                                catalogProvider!!,
                                mediaKind,
                                catalogMediaId!!,
                                true,
                            )
                        }
                    },
                    onOpenQuickEdit = {
                        if (resolvedItem != null) {
                            onOpenQuickEdit(resolvedItem.mediaTypeKind, resolvedItem.groupId)
                        }
                    },
                    onOpenSyncAndLink = {
                        if (resolvedItem != null) {
                            onOpenSplitCourSheet(resolvedItem.mediaTypeKind, resolvedItem.groupId)
                        }
                    },
                    onRequestAddToList = onDiscoverOpenAddSheet,
                )
            }
        }
    }

    if (uiState.isAccountSwitcherVisible) {
        AccountSwitcherSheet(
            uiState = uiState,
            onDismiss = onDismissAccountSwitcher,
            onSwitchProvider = onSwitchProvider,
            onToggleMergedMode = onToggleMergedMode,
            onConnectProvider = onConnectProvider,
            onSignOutProvider = onSignOutProvider,
        )
    }

    // Hoisted Discover Add / Merged Add & Verify sheet so both Discover and Unlisted Media Overview
    // invoke it seamlessly without navigation stack disruption.
    val activeAddSheet = discoverUiState.addSheet
    if (activeAddSheet != null) {
        val kindListState = watchlistUiState.stateFor(activeAddSheet.mediaTypeKind)
        DiscoverAddSheet(
            state = activeAddSheet,
            malLocalEntries = kindListState.malCandidateEntries,
            anilistLocalEntries = kindListState.anilistCandidateEntries,
            onDismiss = onDiscoverDismissAddSheet,
            onSelectStatus = onDiscoverSelectAddStatus,
            onRetryAutoMatch = onDiscoverRetryAutoMatch,
            onToggleSkipProvider = onDiscoverToggleSkipProvider,
            onStartOverrideSearch = onDiscoverStartOverrideSearch,
            onOverrideSearchQueryChange = onDiscoverOverrideSearchQueryChange,
            onRetryOverrideSearch = onDiscoverRetryOverrideSearch,
            onCloseOverrideSearch = onDiscoverCloseOverrideSearch,
            onInspectOverrideCandidate = onDiscoverInspectOverrideCandidate,
            onCloseOverridePreview = onDiscoverCloseOverridePreview,
            onConfirmOverrideCandidate = onDiscoverConfirmOverrideCandidate,
            onConfirmAdd = onDiscoverConfirmAdd,
        )
    }

    // Hoisted QuickEdit and Sync & link sheets so both Watchlist and Media Overview invoke them seamlessly.
    for (kind in MediaTypeKind.entries) {
        val listState = watchlistUiState.stateFor(kind)
        val quickEditItem = listState.quickEditItem
        val activeMode = listState.mode
        if (quickEditItem != null && activeMode != null) {
            QuickEditSheet(
                item = quickEditItem,
                mode = activeMode,
                aniListScoreFormat = listState.aniListScoreFormat,
                draft = listState.quickEditDraft,
                onDismiss = { onDismissQuickEdit(kind) },
                onSave = { status, progress, progressVolumes, score, isRewatching ->
                    onSaveQuickEdit(
                        quickEditItem,
                        status,
                        progress,
                        progressVolumes,
                        score,
                        isRewatching,
                    )
                },
                onDelete = { onDeleteEntry(quickEditItem) },
                onOpenLinkSettings = { onOpenSplitCourSheet(kind, quickEditItem.groupId) },
            )
        }

        val splitCourItem = listState.splitCourItem
        if (splitCourItem != null) {
            SplitCourLinkSheet(
                item = splitCourItem,
                mode = listState.mode,
                malCandidates = listState.malCandidateEntries,
                anilistCandidates = listState.anilistCandidateEntries,
                linkSearchState = listState.linkCatalogSearch,
                onDismiss = { onDismissSplitCourSheet(kind) },
                onStartCatalogSearch = { provider, initialQuery ->
                    onStartLinkCatalogSearch(kind, provider, initialQuery)
                },
                onCatalogQueryChange = { query -> onLinkCatalogQueryChange(kind, query) },
                onRetryCatalogSearch = { onRetryLinkCatalogSearch(kind) },
                onClearCatalogSearch = { onClearLinkCatalogSearch(kind) },
                onInspectCandidate = { candidate -> onInspectLinkCandidate(kind, candidate) },
                onCloseCandidatePreview = { onCloseLinkCandidatePreview(kind) },
                onResolveDivergence = { source -> onResolveDivergence(splitCourItem, source) },
                onUnlinkGroup = { onUnlinkGroup(splitCourItem) },
                onSaveChain = { malIds, alIds, displayProvider, additions ->
                    onSaveSplitCourChain(
                        splitCourItem,
                        malIds,
                        alIds,
                        displayProvider,
                        additions,
                    )
                },
                onResetManualLink = { onResetManualLink(kind, splitCourItem.groupId) },
            )
        }
    }
}

@Composable
private fun ShellTopBarTitleWithDropdown(
    activeTab: ShellTab,
    watchlistUiState: WatchlistUiState,
    expanded: Boolean,
    onToggleExpanded: () -> Unit,
    onDismiss: () -> Unit,
    onSelectAll: (MediaTypeKind) -> Unit,
    onSelectStatus: (MediaTypeKind, UnifiedWatchStatus) -> Unit,
) {
    if (activeTab == ShellTab.DISCOVER) {
        Text(
            text = stringResource(R.string.nav_discover),
            style = MaterialTheme.typography.headlineSmall,
            maxLines = 1,
        )
        return
    }

    val haptics = LocalHapticFeedback.current
    val kind = if (activeTab == ShellTab.MANGA) MediaTypeKind.MANGA else MediaTypeKind.ANIME
    val listState = watchlistUiState.stateFor(kind)
    val baseName = stringResource(
        if (kind == MediaTypeKind.MANGA) R.string.nav_manga else R.string.nav_anime,
    )
    val categoryName = if (listState.isShowingAll) {
        stringResource(R.string.status_all)
    } else {
        WatchlistDisplayHelpers.statusDisplayLabel(
            status = listState.selectedStatus,
            mode = listState.mode,
            mediaTypeKind = kind,
        )
    }
    val count = listState.activeCategoryCount
    val toggleCd = stringResource(R.string.nav_header_toggle_category_cd, baseName, categoryName)
    val chevronRotation by animateFloatAsState(
        targetValue = if (expanded) 180f else 0f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioNoBouncy,
            stiffness = Spring.StiffnessMedium,
        ),
        label = "header_chevron_rotation",
    )

    Box(modifier = Modifier.fillMaxWidth()) {
        Surface(
            onClick = onToggleExpanded,
            shape = MaterialTheme.shapes.small,
            color = Color.Transparent,
            modifier = Modifier
                .heightIn(min = 48.dp)
                .semantics(mergeDescendants = true) {
                    contentDescription = toggleCd
                },
        ) {
            Row(
                modifier = Modifier.padding(end = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                Text(
                    text = baseName,
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    softWrap = false,
                )
                Text(
                    text = "·",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                )
                Text(
                    text = categoryName,
                    style = MaterialTheme.typography.titleMedium.copy(
                        fontWeight = FontWeight.Medium,
                    ),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                Text(
                    text = "($count)",
                    style = MaterialTheme.typography.titleMedium.copy(
                        fontFeatureSettings = "tnum",
                        fontWeight = FontWeight.Medium,
                    ),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    softWrap = false,
                )
                Icon(
                    imageVector = Icons.Rounded.KeyboardArrowDown,
                    contentDescription = null,
                    tint = if (expanded) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                    modifier = Modifier
                        .size(18.dp)
                        .graphicsLayer { rotationZ = chevronRotation },
                )
            }
        }

        DropdownMenu(
            expanded = expanded,
            onDismissRequest = onDismiss,
            offset = DpOffset(0.dp, 2.dp),
            shape = MaterialTheme.shapes.large,
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            shadowElevation = 6.dp,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)),
            modifier = Modifier.widthIn(min = 216.dp, max = 264.dp),
        ) {
            Column(
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                CategoryMenuRow(
                    label = stringResource(R.string.status_all),
                    count = listState.totalCount,
                    selected = listState.isShowingAll,
                    onClick = {
                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onSelectAll(kind)
                    },
                )

                WATCHLIST_TAB_ORDER.forEach { status ->
                    CategoryMenuRow(
                        label = WatchlistDisplayHelpers.statusDisplayLabel(
                            status = status,
                            mode = listState.mode,
                            mediaTypeKind = kind,
                        ),
                        count = listState.countForStatus(status),
                        selected = !listState.isShowingAll && listState.selectedStatus == status,
                        onClick = {
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onSelectStatus(kind, status)
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun DangoBottomNavigationBar(
    tabs: List<TopLevelTabSpec>,
    activeTab: ShellTab,
    onSelectTab: (ShellTab) -> Unit,
) {
    NavigationBar(
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
    ) {
        tabs.forEach { spec ->
            val isSelected = activeTab == spec.tab
            val label = stringResource(spec.labelRes)
            NavigationBarItem(
                selected = isSelected,
                onClick = { onSelectTab(spec.tab) },
                icon = {
                    Icon(
                        imageVector = if (isSelected) spec.selectedIcon else spec.unselectedIcon,
                        contentDescription = null,
                    )
                },
                label = {
                    Text(
                        text = label,
                        maxLines = 1,
                    )
                },
                alwaysShowLabel = true,
            )
        }
    }
}

@Composable
private fun CategoryMenuRow(
    label: String,
    count: Int,
    selected: Boolean,
    onClick: () -> Unit,
) {
    Surface(
        onClick = onClick,
        shape = MaterialTheme.shapes.medium,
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
            .fillMaxWidth()
            .heightIn(min = 48.dp),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.weight(1f),
            ) {
                if (selected) {
                    Icon(
                        imageVector = Icons.Rounded.Check,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                    )
                }
                Text(
                    text = label,
                    style = MaterialTheme.typography.titleSmall.copy(
                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                    ),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(modifier = Modifier.width(12.dp))
            Text(
                text = count.toString(),
                style = MaterialTheme.typography.labelLarge.copy(
                    fontFeatureSettings = "tnum",
                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                ),
                color = if (selected) {
                    MaterialTheme.colorScheme.onSecondaryContainer
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
                maxLines = 1,
                softWrap = false,
            )
        }
    }
}

@Preview(name = "App Shell Merged Light", showBackground = true, showSystemUi = true)
@Preview(
    name = "App Shell Merged Dark",
    showBackground = true,
    showSystemUi = true,
    uiMode = Configuration.UI_MODE_NIGHT_YES,
)
@Composable
private fun DangoAppShellPreview() {
    DangoTheme(dynamicColor = false) {
        DangoAppShell(
            uiState = AuthUiState(
                isLoadingSessions = false,
                activeProvider = AuthProvider.MAL,
                isMergedMode = true,
                malAccount = ConnectedAccountUi(
                    provider = AuthProvider.MAL,
                    username = "manny0730",
                    avatarUrl = null,
                    isExpired = false,
                ),
                anilistAccount = ConnectedAccountUi(
                    provider = AuthProvider.ANILIST,
                    username = "MannyAL",
                    avatarUrl = null,
                    isExpired = false,
                ),
            ),
            watchlistUiState = WatchlistUiState(
                anime = MediaListUiState(
                    mediaTypeKind = MediaTypeKind.ANIME,
                    mode = WatchlistMode.MERGED,
                    isInitialLoading = false,
                ),
                manga = MediaListUiState(
                    mediaTypeKind = MediaTypeKind.MANGA,
                    mode = WatchlistMode.MERGED,
                    isInitialLoading = false,
                ),
            ),
            discoverUiState = DiscoverUiState(
                mode = WatchlistMode.MERGED,
            ),
            onOpenAccountSwitcher = {},
            onDismissAccountSwitcher = {},
            onSwitchProvider = {},
            onToggleMergedMode = {},
            onConnectProvider = {},
            onSignOutProvider = {},
            onDismissError = {},
            onSelectMediaKind = {},
            onSelectStatus = { _, _ -> },
            onSelectAll = {},
            onSearchQueryChange = { _, _ -> },
            onSelectSort = { _, _ -> },
            onPullToRefresh = {},
            onRetrySync = {},
            onIncrementEpisode = {},
            onUndoInline = { _, _ -> },
            onUndoTombstone = { _, _ -> },
            onDismissTombstone = { _, _ -> },
            onDismissAllTombstones = {},
            onDismissStatusNotice = {},
            onQuickMoveStatus = { _, _ -> },
            onOpenQuickEdit = { _, _ -> },
            onDismissQuickEdit = {},
            onSaveQuickEdit = { _, _, _, _, _, _ -> },
            onDeleteEntry = {},
            onOpenSplitCourSheet = { _, _ -> },
            onDismissSplitCourSheet = {},
            onStartLinkCatalogSearch = { _, _, _ -> },
            onLinkCatalogQueryChange = { _, _ -> },
            onRetryLinkCatalogSearch = {},
            onClearLinkCatalogSearch = {},
            onInspectLinkCandidate = { _, _ -> },
            onCloseLinkCandidatePreview = {},
            onResolveDivergence = { _, _ -> },
            onUnlinkGroup = {},
            onSaveSplitCourChain = { _, _, _, _, _ -> },
            onResetManualLink = { _, _ -> },
            onOpenMediaOverview = { _, _ -> },
            onOpenUnlistedMediaOverview = { _, _ -> },
            onOpenCatalogOverviewById = { _, _, _, _ -> },
            onClearMediaOverview = {},
            onDiscoverActivated = {},
            onDiscoverSelectMediaKind = {},
            onDiscoverSearchQueryChange = { _, _ -> },
            onDiscoverRetrySearch = {},
            onDiscoverPullToRefresh = {},
            onDiscoverRetryBrowse = {},
            onDiscoverOpenAddSheet = {},
            onDiscoverDismissAddSheet = {},
            onDiscoverSelectAddStatus = {},
            onDiscoverRetryAutoMatch = {},
            onDiscoverToggleSkipProvider = { _, _ -> },
            onDiscoverStartOverrideSearch = {},
            onDiscoverOverrideSearchQueryChange = {},
            onDiscoverRetryOverrideSearch = {},
            onDiscoverCloseOverrideSearch = {},
            onDiscoverInspectOverrideCandidate = {},
            onDiscoverCloseOverridePreview = {},
            onDiscoverConfirmOverrideCandidate = {},
            onDiscoverConfirmAdd = {},
        )
    }
}
