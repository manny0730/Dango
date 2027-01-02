package com.manny0730.dango

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.manny0730.dango.core.security.AuthProvider
import com.manny0730.dango.data.auth.CustomTabsLauncher
import com.manny0730.dango.data.auth.OAuthUriCodec
import com.manny0730.dango.ui.auth.AuthEffect
import com.manny0730.dango.ui.auth.AuthSnackbarMessage
import com.manny0730.dango.ui.auth.AuthViewModel
import com.manny0730.dango.ui.auth.OnboardingScreen
import com.manny0730.dango.ui.components.SessionBootstrapSkeleton
import com.manny0730.dango.ui.discover.DiscoverEffect
import com.manny0730.dango.ui.discover.DiscoverViewModel
import com.manny0730.dango.ui.shell.DangoAppShell
import com.manny0730.dango.ui.theme.DangoTheme
import com.manny0730.dango.ui.watchlist.WatchlistViewModel

class MainActivity : ComponentActivity() {

    private val authViewModel: AuthViewModel by viewModels {
        val container = (application as DangoApplication).appContainer
        AuthViewModel.factory(container.authRepository)
    }

    private val watchlistViewModel: WatchlistViewModel by viewModels {
        val container = (application as DangoApplication).appContainer
        WatchlistViewModel.factory(
            authRepository = container.authRepository,
            watchlistRepository = container.watchlistRepository,
            catalogSearchRepository = container.catalogSearchRepository,
        )
    }

    private val discoverViewModel: DiscoverViewModel by viewModels {
        val container = (application as DangoApplication).appContainer
        DiscoverViewModel.factory(
            authRepository = container.authRepository,
            watchlistRepository = container.watchlistRepository,
            catalogSearchRepository = container.catalogSearchRepository,
        )
    }

    // Tracks whether a deep-link callback has already been claimed during this return cycle
    // so onResume never races with valid OAuth redirects.
    private var callbackHandledInCurrentReturn = false
    private var pausedWhileAwaitingAuth = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        pausedWhileAwaitingAuth = savedInstanceState?.getBoolean(KEY_PAUSED_AWAITING_AUTH) == true
        enableEdgeToEdge()

        handleAuthCallbackIntent(intent)

        setContent {
            DangoTheme {
                DangoRootContent(
                    authViewModel = authViewModel,
                    watchlistViewModel = watchlistViewModel,
                    discoverViewModel = discoverViewModel,
                    onCustomTabLaunchResult = { provider, launched ->
                        if (!launched) {
                            pausedWhileAwaitingAuth = false
                            authViewModel.onBrowserLaunchFailed(provider)
                        }
                    },
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleAuthCallbackIntent(intent)
    }

    override fun onPause() {
        super.onPause()
        if (authViewModel.isAwaitingBrowserReturn) {
            pausedWhileAwaitingAuth = true
        }
    }

    override fun onResume() {
        super.onResume()
        if (callbackHandledInCurrentReturn) {
            callbackHandledInCurrentReturn = false
            pausedWhileAwaitingAuth = false
            return
        }
        if (pausedWhileAwaitingAuth) {
            pausedWhileAwaitingAuth = false
            authViewModel.onActivityResumedWithoutCallback()
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putBoolean(KEY_PAUSED_AWAITING_AUTH, pausedWhileAwaitingAuth)
    }

    private fun handleAuthCallbackIntent(incomingIntent: Intent?) {
        val uriString = incomingIntent?.data?.toString() ?: return
        if (!OAuthUriCodec.isAuthCallbackUri(uriString)) return

        // Mark callback handled synchronously before onResume runs, and clear intent data so
        // configuration changes cannot replay the same OAuth redirect.
        callbackHandledInCurrentReturn = true
        pausedWhileAwaitingAuth = false
        setIntent(Intent(incomingIntent).apply { data = null })
        authViewModel.onAuthCallbackReceived(uriString)
    }

    private companion object {
        const val KEY_PAUSED_AWAITING_AUTH = "dango_paused_awaiting_auth"
    }
}

@Composable
private fun DangoRootContent(
    authViewModel: AuthViewModel,
    watchlistViewModel: WatchlistViewModel,
    discoverViewModel: DiscoverViewModel,
    onCustomTabLaunchResult: (AuthProvider, Boolean) -> Unit,
) {
    val authUiState by authViewModel.uiState.collectAsStateWithLifecycle()
    val watchlistUiState by watchlistViewModel.uiState.collectAsStateWithLifecycle()
    val discoverUiState by discoverViewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    val context = LocalContext.current
    val toolbarColor by rememberUpdatedState(MaterialTheme.colorScheme.surface.toArgb())

    LaunchedEffect(discoverViewModel, watchlistViewModel) {
        discoverViewModel.effects.collect { effect ->
            when (effect) {
                is DiscoverEffect.StatusNotice -> {
                    watchlistViewModel.onPostStatusNotice(
                        message = effect.message,
                        isError = effect.isError,
                    )
                }
            }
        }
    }

    LaunchedEffect(authViewModel) {
        authViewModel.effects.collect { effect ->
            when (effect) {
                is AuthEffect.LaunchCustomTab -> {
                    val launched = CustomTabsLauncher.launch(
                        context = context,
                        url = effect.authorizeUrl,
                        toolbarColor = toolbarColor,
                    )
                    onCustomTabLaunchResult(effect.provider, launched)
                }

                is AuthEffect.ShowSnackbar -> {
                    val message = when (val msg = effect.message) {
                        is AuthSnackbarMessage.Connected -> context.getString(
                            R.string.account_switcher_connected_snackbar,
                            providerLabel(context, msg.provider),
                            msg.username,
                        )

                        is AuthSnackbarMessage.SwitchedProvider -> context.getString(
                            R.string.account_switcher_switched_snackbar,
                            providerLabel(context, msg.provider),
                        )

                        is AuthSnackbarMessage.MergedModeChanged -> context.getString(
                            if (msg.enabled) {
                                R.string.account_switcher_merged_on_snackbar
                            } else {
                                R.string.account_switcher_merged_off_snackbar
                            },
                        )

                        is AuthSnackbarMessage.SignedOut -> context.getString(
                            R.string.account_switcher_signed_out_snackbar,
                            providerLabel(context, msg.provider),
                        )
                    }
                    if (authViewModel.uiState.value.isAuthenticated) {
                        watchlistViewModel.onPostStatusNotice(message)
                    } else {
                        snackbarHostState.currentSnackbarData?.dismiss()
                        snackbarHostState.showSnackbar(message)
                    }
                }
            }
        }
    }

    when {
        authUiState.isLoadingSessions -> SessionBootstrapSkeleton()

        authUiState.isAuthenticated -> DangoAppShell(
            uiState = authUiState,
            watchlistUiState = watchlistUiState,
            discoverUiState = discoverUiState,
            onOpenAccountSwitcher = authViewModel::onOpenAccountSwitcher,
            onDismissAccountSwitcher = authViewModel::onDismissAccountSwitcher,
            onSwitchProvider = authViewModel::onSwitchProvider,
            onToggleMergedMode = authViewModel::onToggleMergedMode,
            onConnectProvider = authViewModel::onConnectProvider,
            onSignOutProvider = authViewModel::onSignOutProvider,
            onDismissError = authViewModel::onDismissError,
            onSelectMediaKind = watchlistViewModel::onSelectMediaKind,
            onSelectStatus = watchlistViewModel::onSelectStatus,
            onSelectAll = watchlistViewModel::onSelectAll,
            onSearchQueryChange = watchlistViewModel::onSearchQueryChange,
            onSelectSort = watchlistViewModel::onSelectSort,
            onPullToRefresh = watchlistViewModel::onPullToRefresh,
            onRetrySync = watchlistViewModel::onRetrySync,
            onIncrementEpisode = watchlistViewModel::onIncrementEpisode,
            onUndoInline = watchlistViewModel::onUndoInline,
            onUndoTombstone = watchlistViewModel::onUndoTombstone,
            onDismissTombstone = watchlistViewModel::onDismissTombstone,
            onDismissAllTombstones = watchlistViewModel::onDismissAllTombstones,
            onDismissStatusNotice = watchlistViewModel::onDismissStatusNotice,
            onQuickMoveStatus = watchlistViewModel::onQuickMoveStatus,
            onOpenQuickEdit = watchlistViewModel::onOpenQuickEdit,
            onDismissQuickEdit = watchlistViewModel::onDismissQuickEdit,
            onSaveQuickEdit = watchlistViewModel::onSaveQuickEdit,
            onDeleteEntry = watchlistViewModel::onDeleteEntry,
            onOpenSplitCourSheet = watchlistViewModel::onOpenSplitCourSheet,
            onDismissSplitCourSheet = watchlistViewModel::onDismissSplitCourSheet,
            onStartLinkCatalogSearch = watchlistViewModel::onStartLinkCatalogSearch,
            onLinkCatalogQueryChange = watchlistViewModel::onLinkCatalogQueryChange,
            onRetryLinkCatalogSearch = watchlistViewModel::onRetryLinkCatalogSearch,
            onClearLinkCatalogSearch = watchlistViewModel::onClearLinkCatalogSearch,
            onInspectLinkCandidate = watchlistViewModel::onInspectLinkCandidate,
            onCloseLinkCandidatePreview = watchlistViewModel::onCloseLinkCandidatePreview,
            onResolveDivergence = watchlistViewModel::onResolveDivergence,
            onUnlinkGroup = watchlistViewModel::onUnlinkGroup,
            onSaveSplitCourChain = watchlistViewModel::onSaveSplitCourChain,
            onResetManualLink = watchlistViewModel::onResetManualLink,
            onOpenMediaOverview = watchlistViewModel::onOpenMediaOverview,
            onOpenUnlistedMediaOverview = watchlistViewModel::onOpenUnlistedMediaOverview,
            onOpenCatalogOverviewById = watchlistViewModel::onOpenCatalogOverviewById,
            onClearMediaOverview = watchlistViewModel::onClearMediaOverview,
            onDiscoverActivated = discoverViewModel::onDiscoverTabActivated,
            onDiscoverSelectMediaKind = discoverViewModel::onSelectMediaKind,
            onDiscoverSearchQueryChange = discoverViewModel::onSearchQueryChange,
            onDiscoverRetrySearch = discoverViewModel::onRetrySearch,
            onDiscoverPullToRefresh = discoverViewModel::onPullToRefresh,
            onDiscoverRetryBrowse = discoverViewModel::onRetryBrowse,
            onDiscoverOpenAddSheet = discoverViewModel::onOpenAddSheet,
            onDiscoverDismissAddSheet = discoverViewModel::onDismissAddSheet,
            onDiscoverSelectAddStatus = discoverViewModel::onSelectAddStatus,
            onDiscoverRetryAutoMatch = discoverViewModel::onRetryAutoMatch,
            onDiscoverToggleSkipProvider = discoverViewModel::onToggleSkipProvider,
            onDiscoverStartOverrideSearch = discoverViewModel::onStartOverrideSearch,
            onDiscoverOverrideSearchQueryChange = discoverViewModel::onOverrideSearchQueryChange,
            onDiscoverRetryOverrideSearch = discoverViewModel::onRetryOverrideSearch,
            onDiscoverCloseOverrideSearch = discoverViewModel::onCloseOverrideSearch,
            onDiscoverInspectOverrideCandidate = discoverViewModel::onInspectOverrideCandidate,
            onDiscoverCloseOverridePreview = discoverViewModel::onCloseOverridePreview,
            onDiscoverConfirmOverrideCandidate = discoverViewModel::onConfirmOverrideCandidate,
            onDiscoverConfirmAdd = discoverViewModel::onConfirmAdd,
        )

        else -> OnboardingScreen(
            uiState = authUiState,
            snackbarHostState = snackbarHostState,
            onConnectProvider = authViewModel::onConnectProvider,
            onDismissError = authViewModel::onDismissError,
        )
    }
}

private fun providerLabel(context: android.content.Context, provider: AuthProvider): String =
    when (provider) {
        AuthProvider.MAL -> context.getString(R.string.provider_mal_name)
        AuthProvider.ANILIST -> context.getString(R.string.provider_anilist_name)
    }
