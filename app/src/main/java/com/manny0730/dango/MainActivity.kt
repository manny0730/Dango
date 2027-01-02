package com.manny0730.dango

import android.content.Intent
import android.graphics.Color as AndroidColor
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.manny0730.dango.core.notifications.EpisodeNotificationPoster
import com.manny0730.dango.core.preferences.ColorPalettePreference
import com.manny0730.dango.core.preferences.ThemeModePreference
import com.manny0730.dango.core.preferences.UserPreferences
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
import com.manny0730.dango.ui.profile.ProfileSettingsEffect
import com.manny0730.dango.ui.profile.ProfileSettingsViewModel
import com.manny0730.dango.ui.profile.SyncHealthEffect
import com.manny0730.dango.ui.profile.SyncHealthViewModel
import com.manny0730.dango.ui.profile.YearActivityViewModel
import com.manny0730.dango.ui.schedule.ScheduleViewModel
import com.manny0730.dango.ui.shell.DangoAppShell
import com.manny0730.dango.ui.shell.PendingMediaDeepLink
import com.manny0730.dango.ui.theme.DangoTheme
import com.manny0730.dango.ui.watchlist.WatchlistViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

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
            userPreferencesStore = container.userPreferencesStore,
        )
    }

    private val discoverViewModel: DiscoverViewModel by viewModels {
        val container = (application as DangoApplication).appContainer
        DiscoverViewModel.factory(
            authRepository = container.authRepository,
            watchlistRepository = container.watchlistRepository,
            catalogSearchRepository = container.catalogSearchRepository,
            userPreferencesStore = container.userPreferencesStore,
        )
    }

    private val scheduleViewModel: ScheduleViewModel by viewModels {
        val container = (application as DangoApplication).appContainer
        ScheduleViewModel.factory(
            authRepository = container.authRepository,
            watchlistRepository = container.watchlistRepository,
            airingScheduleRepository = container.airingScheduleRepository,
            notificationPreferencesStore = container.notificationPreferencesStore,
            episodeNotificationScheduler = container.episodeNotificationScheduler,
            userPreferencesStore = container.userPreferencesStore,
        )
    }

    private val profileSettingsViewModel: ProfileSettingsViewModel by viewModels {
        val container = (application as DangoApplication).appContainer
        ProfileSettingsViewModel.factory(
            appContext = applicationContext,
            authRepository = container.authRepository,
            userPreferencesStore = container.userPreferencesStore,
            profileRepository = container.profileRepository,
            watchlistRepository = container.watchlistRepository,
            watchlistDao = container.watchlistDao,
            catalogSearchRepository = container.catalogSearchRepository,
            airingScheduleRepository = container.airingScheduleRepository,
            episodeNotificationScheduler = container.episodeNotificationScheduler,
        )
    }

    private val syncHealthViewModel: SyncHealthViewModel by viewModels {
        val container = (application as DangoApplication).appContainer
        SyncHealthViewModel.factory(
            watchlistRepository = container.watchlistRepository,
        )
    }

    private val yearActivityViewModel: YearActivityViewModel by viewModels {
        val container = (application as DangoApplication).appContainer
        YearActivityViewModel.factory(
            watchlistRepository = container.watchlistRepository,
            catalogSearchRepository = container.catalogSearchRepository,
        )
    }

    // Tracks whether a deep-link callback has already been claimed during this return cycle
    // so onResume never races with valid OAuth redirects.
    private var callbackHandledInCurrentReturn = false
    private var pausedWhileAwaitingAuth = false

    private val _pendingMediaDeepLink = MutableStateFlow<PendingMediaDeepLink?>(null)
    private val pendingMediaDeepLink: StateFlow<PendingMediaDeepLink?> =
        _pendingMediaDeepLink.asStateFlow()
    private var deepLinkSequence: Long = 0L

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        pausedWhileAwaitingAuth = savedInstanceState?.getBoolean(KEY_PAUSED_AWAITING_AUTH) == true
        enableEdgeToEdge()

        handleAuthCallbackIntent(intent)
        handleNotificationDeepLinkIntent(intent)

        val prefsStore = (application as DangoApplication).appContainer.userPreferencesStore

        setContent {
            val userPreferences by prefsStore.preferences.collectAsStateWithLifecycle()
            val isPreferencesLoaded by prefsStore.isLoaded.collectAsStateWithLifecycle()
            val systemDark = isSystemInDarkTheme()
            val darkTheme = when (userPreferences.themeMode) {
                ThemeModePreference.SYSTEM -> systemDark
                ThemeModePreference.DARK -> true
                ThemeModePreference.LIGHT -> false
            }
            val dynamicColor = userPreferences.colorPalette == ColorPalettePreference.DYNAMIC_MATERIAL_YOU

            DisposableEffect(darkTheme) {
                enableEdgeToEdge(
                    statusBarStyle = SystemBarStyle.auto(
                        AndroidColor.TRANSPARENT,
                        AndroidColor.TRANSPARENT,
                    ) { darkTheme },
                    navigationBarStyle = SystemBarStyle.auto(
                        LIGHT_NAV_BAR_SCRIM,
                        DARK_NAV_BAR_SCRIM,
                    ) { darkTheme },
                )
                onDispose {}
            }

            DangoTheme(
                darkTheme = darkTheme,
                dynamicColor = dynamicColor,
                hapticsEnabled = userPreferences.hapticsEnabled,
            ) {
                DangoRootContent(
                    authViewModel = authViewModel,
                    watchlistViewModel = watchlistViewModel,
                    discoverViewModel = discoverViewModel,
                    scheduleViewModel = scheduleViewModel,
                    profileSettingsViewModel = profileSettingsViewModel,
                    syncHealthViewModel = syncHealthViewModel,
                    yearActivityViewModel = yearActivityViewModel,
                    userPreferences = userPreferences,
                    isPreferencesLoaded = isPreferencesLoaded,
                    pendingMediaDeepLinkFlow = pendingMediaDeepLink,
                    onConsumeMediaDeepLink = { id ->
                        if (_pendingMediaDeepLink.value?.id == id) {
                            _pendingMediaDeepLink.value = null
                        }
                    },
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
        handleNotificationDeepLinkIntent(intent)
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

    private fun handleNotificationDeepLinkIntent(incomingIntent: Intent?) {
        val parsed = EpisodeNotificationPoster.parseDeepLink(incomingIntent) ?: return
        // Strip deep-link extras from the Activity Intent so configuration changes cannot replay it.
        val cleaned = Intent(incomingIntent).also(EpisodeNotificationPoster::stripDeepLinkExtras)
        setIntent(cleaned)
        _pendingMediaDeepLink.value = PendingMediaDeepLink(
            id = ++deepLinkSequence,
            target = parsed,
        )
    }

    private companion object {
        const val KEY_PAUSED_AWAITING_AUTH = "dango_paused_awaiting_auth"
        val LIGHT_NAV_BAR_SCRIM = AndroidColor.argb(0xe6, 0xFF, 0xFF, 0xFF)
        val DARK_NAV_BAR_SCRIM = AndroidColor.argb(0x80, 0x1b, 0x1b, 0x1b)
    }
}

@Composable
private fun DangoRootContent(
    authViewModel: AuthViewModel,
    watchlistViewModel: WatchlistViewModel,
    discoverViewModel: DiscoverViewModel,
    scheduleViewModel: ScheduleViewModel,
    profileSettingsViewModel: ProfileSettingsViewModel,
    syncHealthViewModel: SyncHealthViewModel,
    yearActivityViewModel: YearActivityViewModel,
    userPreferences: UserPreferences,
    isPreferencesLoaded: Boolean,
    pendingMediaDeepLinkFlow: StateFlow<PendingMediaDeepLink?>,
    onConsumeMediaDeepLink: (Long) -> Unit,
    onCustomTabLaunchResult: (AuthProvider, Boolean) -> Unit,
) {
    val authUiState by authViewModel.uiState.collectAsStateWithLifecycle()
    val watchlistUiState by watchlistViewModel.uiState.collectAsStateWithLifecycle()
    val discoverUiState by discoverViewModel.uiState.collectAsStateWithLifecycle()
    val scheduleUiState by scheduleViewModel.uiState.collectAsStateWithLifecycle()
    val profileSettingsUiState by profileSettingsViewModel.uiState.collectAsStateWithLifecycle()
    val syncHealthUiState by syncHealthViewModel.uiState.collectAsStateWithLifecycle()
    val yearActivityUiState by yearActivityViewModel.uiState.collectAsStateWithLifecycle()
    val pendingMediaDeepLink by pendingMediaDeepLinkFlow.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    val context = LocalContext.current
    val toolbarColor by rememberUpdatedState(MaterialTheme.colorScheme.surface.toArgb())

    // Ignore notification deep links whenever the user is not authenticated.
    LaunchedEffect(authUiState.isLoadingSessions, authUiState.isAuthenticated, pendingMediaDeepLink) {
        val pending = pendingMediaDeepLink
        if (!authUiState.isLoadingSessions && !authUiState.isAuthenticated && pending != null) {
            onConsumeMediaDeepLink(pending.id)
        }
    }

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

    LaunchedEffect(profileSettingsViewModel, watchlistViewModel) {
        profileSettingsViewModel.effects.collect { effect ->
            when (effect) {
                is ProfileSettingsEffect.StatusNotice -> {
                    watchlistViewModel.onPostStatusNotice(
                        message = effect.message,
                        isError = effect.isError,
                    )
                }
            }
        }
    }

    LaunchedEffect(syncHealthViewModel, watchlistViewModel) {
        syncHealthViewModel.effects.collect { effect ->
            when (effect) {
                is SyncHealthEffect.StatusNotice -> {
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
        authUiState.isLoadingSessions || !isPreferencesLoaded -> SessionBootstrapSkeleton()

        authUiState.isAuthenticated -> DangoAppShell(
            uiState = authUiState,
            watchlistUiState = watchlistUiState,
            discoverUiState = discoverUiState,
            scheduleUiState = scheduleUiState,
            profileSettingsUiState = profileSettingsUiState,
            syncHealthUiState = syncHealthUiState,
            yearActivityUiState = yearActivityUiState,
            initialStartTab = userPreferences.resolveStartupTab(),
            pendingMediaDeepLink = pendingMediaDeepLink,
            onConsumeMediaDeepLink = onConsumeMediaDeepLink,
            onRecordLastVisitedTab = profileSettingsViewModel::onRecordLastVisitedTab,
            onOpenAccountSwitcher = authViewModel::onOpenAccountSwitcher,
            onDismissAccountSwitcher = authViewModel::onDismissAccountSwitcher,
            onSwitchProvider = authViewModel::onSwitchProvider,
            onToggleMergedMode = authViewModel::onToggleMergedMode,
            onConnectProvider = authViewModel::onConnectProvider,
            onSignOutProvider = authViewModel::onSignOutProvider,
            onDismissError = authViewModel::onDismissError,
            onProfileScreenOpened = profileSettingsViewModel::onScreenOpened,
            onProfilePullToRefresh = profileSettingsViewModel::onPullToRefresh,
            onProfileRetry = profileSettingsViewModel::onRetryProfile,
            onProfileSelectLens = profileSettingsViewModel::onSelectLens,
            onSyncHealthSelectMediaFilter = syncHealthViewModel::onSelectMediaFilter,
            onSyncHealthRetryPending = syncHealthViewModel::onRetryPendingSync,
            onSyncHealthUseProvider = syncHealthViewModel::onUseProvider,
            onYearActivityRouteOpened = yearActivityViewModel::onRouteOpened,
            onYearActivitySelectStatusFilter = yearActivityViewModel::onSelectStatusFilter,
            onYearActivitySelectMediaFilter = yearActivityViewModel::onSelectMediaFilter,
            onYearActivityOpenMemory = yearActivityViewModel::onOpenMemory,
            onYearActivityDismissMemory = yearActivityViewModel::onDismissMemory,
            onSetStartTab = profileSettingsViewModel::onSetStartTab,
            onSetDefaultAnimeCategory = profileSettingsViewModel::onSetDefaultAnimeCategory,
            onSetDefaultAnimeSort = profileSettingsViewModel::onSetDefaultAnimeSort,
            onSetDefaultMangaCategory = profileSettingsViewModel::onSetDefaultMangaCategory,
            onSetDefaultMangaSort = profileSettingsViewModel::onSetDefaultMangaSort,
            onSetDefaultScheduleFilter = profileSettingsViewModel::onSetDefaultScheduleFilter,
            onSetDefaultDiscoverKind = profileSettingsViewModel::onSetDefaultDiscoverKind,
            onSetTitleLanguage = profileSettingsViewModel::onSetTitleLanguage,
            onSetIncludeAdultContent = profileSettingsViewModel::onSetIncludeAdultContent,
            onSetAutoCompleteOnMax = profileSettingsViewModel::onSetAutoCompleteOnMax,
            onSetAutoStampDates = profileSettingsViewModel::onSetAutoStampDates,
            onSetHapticsEnabled = profileSettingsViewModel::onSetHapticsEnabled,
            onSetNotificationScope = profileSettingsViewModel::onSetNotificationScope,
            onSetNotificationDelayMinutes = profileSettingsViewModel::onSetNotificationDelayMinutes,
            onSetThemeMode = profileSettingsViewModel::onSetThemeMode,
            onSetColorPalette = profileSettingsViewModel::onSetColorPalette,
            onForceFullSync = profileSettingsViewModel::onForceFullSync,
            onClearImageAndBrowseCache = profileSettingsViewModel::onClearImageAndBrowseCache,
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
            onPostStatusNotice = watchlistViewModel::onPostStatusNotice,
            onDismissStatusNotice = watchlistViewModel::onDismissStatusNotice,
            onQuickMoveStatus = watchlistViewModel::onQuickMoveStatus,
            onOpenQuickEdit = watchlistViewModel::onOpenQuickEdit,
            onOpenQuickEditItem = watchlistViewModel::onOpenQuickEditItem,
            onDismissQuickEdit = watchlistViewModel::onDismissQuickEdit,
            onSaveQuickEdit = watchlistViewModel::onSaveQuickEdit,
            onDeleteEntry = watchlistViewModel::onDeleteEntry,
            onOpenSplitCourSheet = watchlistViewModel::onOpenSplitCourSheet,
            onOpenSplitCourSheetItem = watchlistViewModel::onOpenSplitCourSheetItem,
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
            onScheduleActivated = scheduleViewModel::onScheduleTabActivated,
            onScheduleSelectDay = scheduleViewModel::onSelectDay,
            onScheduleSelectFilter = scheduleViewModel::onSelectFilter,
            onSchedulePullToRefresh = scheduleViewModel::onPullToRefresh,
            onScheduleRetry = scheduleViewModel::onRetry,
            onScheduleSetNotificationsEnabled = scheduleViewModel::onSetNotificationsEnabled,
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
