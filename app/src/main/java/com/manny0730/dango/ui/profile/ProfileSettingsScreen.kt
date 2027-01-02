package com.manny0730.dango.ui.profile

import android.Manifest
import android.content.Intent
import android.content.res.Configuration
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.indication
import androidx.compose.foundation.interaction.MutableInteractionSource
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.BatteryChargingFull
import androidx.compose.material.icons.rounded.CalendarToday
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material.icons.rounded.SyncProblem
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import coil3.request.crossfade
import coil3.size.Size
import com.manny0730.dango.BuildConfig
import com.manny0730.dango.R
import com.manny0730.dango.core.database.MediaTypeKind
import com.manny0730.dango.core.notifications.EpisodeNotificationPoster
import com.manny0730.dango.core.preferences.AnimeCategoryPreference
import com.manny0730.dango.core.preferences.AnimeSortPreference
import com.manny0730.dango.core.preferences.ColorPalettePreference
import com.manny0730.dango.core.preferences.MangaCategoryPreference
import com.manny0730.dango.core.preferences.MangaSortPreference
import com.manny0730.dango.core.preferences.NotificationScope
import com.manny0730.dango.core.preferences.StartTabPreference
import com.manny0730.dango.core.preferences.ThemeModePreference
import com.manny0730.dango.core.preferences.TitleLanguagePreference
import com.manny0730.dango.core.preferences.UserPreferences
import com.manny0730.dango.core.security.AuthProvider
import com.manny0730.dango.data.catalog.CatalogMediaItem
import com.manny0730.dango.data.profile.GenreStat
import com.manny0730.dango.data.profile.MediaStatsSnapshot
import com.manny0730.dango.data.profile.MergedProfileStatsBundle
import com.manny0730.dango.data.profile.ProfileLens
import com.manny0730.dango.data.profile.ProviderProfileSnapshot
import com.manny0730.dango.data.profile.StatusDistribution
import com.manny0730.dango.data.profile.SyncHealthSummary
import com.manny0730.dango.data.profile.YearToDateSummary
import com.manny0730.dango.data.schedule.ScheduleFilterMode
import com.manny0730.dango.ui.auth.AuthUiState
import com.manny0730.dango.ui.auth.ConnectedAccountUi
import com.manny0730.dango.ui.components.ShimmerBox
import com.manny0730.dango.ui.components.TransientStatusBar
import com.manny0730.dango.ui.components.providerDisplayName
import com.manny0730.dango.ui.shell.MergedModeRow
import com.manny0730.dango.ui.shell.ProviderAccountRow
import com.manny0730.dango.ui.theme.DangoTheme
import com.manny0730.dango.ui.watchlist.TransientStatusNotice
import com.manny0730.dango.ui.watchlist.formatScoreDisplay
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

private enum class ActiveSettingsPicker {
    START_TAB,
    ANIME_CATEGORY,
    ANIME_SORT,
    MANGA_CATEGORY,
    MANGA_SORT,
    SCHEDULE_FILTER,
    DISCOVER_KIND,
    TITLE_LANGUAGE,
    NOTIFICATION_SCOPE,
    NOTIFICATION_DELAY,
    THEME_MODE,
    COLOR_PALETTE,
}

private enum class PendingNotificationPermissionAction {
    ENABLE_ALERTS,
    SEND_TEST,
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ProfileSettingsScreen(
    authUiState: AuthUiState,
    profileUiState: ProfileSettingsUiState,
    statusNotice: TransientStatusNotice?,
    onDismissStatusNotice: () -> Unit,
    onPostStatusNotice: (String, Boolean) -> Unit,
    onNavigateBack: () -> Unit,
    onScreenOpened: () -> Unit,
    onPullToRefresh: () -> Unit,
    onRetryProfile: () -> Unit,
    onSelectLens: (ProfileLens) -> Unit,
    onOpenSyncHealth: () -> Unit,
    onOpenYearActivity: (year: Int, lens: ProfileLens) -> Unit,
    onOpenFavoriteOverview: (CatalogMediaItem) -> Unit,
    onSwitchProvider: (AuthProvider) -> Unit,
    onToggleMergedMode: (Boolean) -> Unit,
    onConnectProvider: (AuthProvider) -> Unit,
    onSignOutProvider: (AuthProvider) -> Unit,
    onSetStartTab: (StartTabPreference) -> Unit,
    onSetDefaultAnimeCategory: (AnimeCategoryPreference) -> Unit,
    onSetDefaultAnimeSort: (AnimeSortPreference) -> Unit,
    onSetDefaultMangaCategory: (MangaCategoryPreference) -> Unit,
    onSetDefaultMangaSort: (MangaSortPreference) -> Unit,
    onSetDefaultScheduleFilter: (ScheduleFilterMode) -> Unit,
    onSetDefaultDiscoverKind: (MediaTypeKind) -> Unit,
    onSetTitleLanguage: (TitleLanguagePreference) -> Unit,
    onSetIncludeAdultContent: (Boolean) -> Unit,
    onSetAutoCompleteOnMax: (Boolean) -> Unit,
    onSetAutoStampDates: (Boolean) -> Unit,
    onSetHapticsEnabled: (Boolean) -> Unit,
    onSetNotificationsEnabled: (Boolean) -> Unit,
    onSetNotificationScope: (NotificationScope) -> Unit,
    onSetNotificationDelayMinutes: (Int) -> Unit,
    onSetThemeMode: (ThemeModePreference) -> Unit,
    onSetColorPalette: (ColorPalettePreference) -> Unit,
    onForceFullSync: (successMessage: String, partialMessage: String) -> Unit,
    onClearImageAndBrowseCache: (clearedMessage: String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val haptics = LocalHapticFeedback.current
    val prefs = profileUiState.preferences
    val supportsMaterialYou = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S

    var activePicker by remember { mutableStateOf<ActiveSettingsPicker?>(null) }
    var pendingPermissionAction by remember { mutableStateOf<PendingNotificationPermissionAction?>(null) }

    val alertsEnabledNotice = stringResource(R.string.schedule_alerts_enabled_notice)
    val alertsPausedNotice = stringResource(R.string.schedule_alerts_paused_notice)
    val alertsDeniedNotice = stringResource(R.string.schedule_alerts_denied_notice)
    val testSentNotice = stringResource(R.string.settings_test_notification_sent)
    val testBlockedNotice = stringResource(R.string.settings_test_notification_blocked)
    val syncDoneNotice = stringResource(R.string.settings_force_sync_done)
    val syncPartialNotice = stringResource(R.string.settings_force_sync_partial)
    val cacheClearedNotice = stringResource(R.string.settings_cache_cleared)

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { granted ->
        val action = pendingPermissionAction
        pendingPermissionAction = null
        if (!granted) {
            if (action == PendingNotificationPermissionAction.ENABLE_ALERTS) {
                onSetNotificationsEnabled(false)
            }
            onPostStatusNotice(alertsDeniedNotice, true)
            return@rememberLauncherForActivityResult
        }
        when (action) {
            PendingNotificationPermissionAction.ENABLE_ALERTS -> {
                onSetNotificationsEnabled(true)
                onPostStatusNotice(alertsEnabledNotice, false)
            }

            PendingNotificationPermissionAction.SEND_TEST -> {
                val posted = EpisodeNotificationPoster.postTestNotification(context)
                onPostStatusNotice(
                    if (posted) testSentNotice else testBlockedNotice,
                    !posted,
                )
            }

            null -> Unit
        }
    }

    LaunchedEffect(Unit) {
        onScreenOpened()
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
                            text = stringResource(R.string.profile_settings_title),
                            style = MaterialTheme.typography.titleLarge,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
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
                if (authUiState.isAuthBusy || profileUiState.isForcingSync || profileUiState.isClearingCache) {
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
        PullToRefreshBox(
            isRefreshing = profileUiState.isRefreshing,
            onRefresh = onPullToRefresh,
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
        ) {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(
                    start = 16.dp,
                    top = 8.dp,
                    end = 16.dp,
                    bottom = 32.dp,
                ),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                // 1. Profile Hero & Stats Card
                item(key = "profile_hero", contentType = "profile_hero") {
                    ProfileHeroCard(
                        authUiState = authUiState,
                        profileUiState = profileUiState,
                        onSelectLens = { lens ->
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onSelectLens(lens)
                        },
                        onRetryProfile = onRetryProfile,
                        onForceSync = {
                            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                            onForceFullSync(syncDoneNotice, syncPartialNotice)
                        },
                        onOpenSyncHealth = onOpenSyncHealth,
                        onOpenYearActivity = onOpenYearActivity,
                        onOpenFavoriteOverview = onOpenFavoriteOverview,
                    )
                }

                // 2. Accounts Section (slim single-line rows directly below Profile)
                item(key = "section_accounts", contentType = "settings_group") {
                    SettingsSectionContainer(
                        title = stringResource(R.string.settings_section_accounts),
                    ) {
                        Column(
                            modifier = Modifier.padding(10.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            if (authUiState.canUseMergedMode) {
                                MergedModeRow(
                                    enabled = authUiState.effectiveMergedMode,
                                    isBusy = authUiState.isAuthBusy,
                                    onToggle = { enabled ->
                                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                        onToggleMergedMode(enabled)
                                    },
                                )
                            }
                            ProviderAccountRow(
                                provider = AuthProvider.MAL,
                                account = authUiState.malAccount,
                                isSelected = !authUiState.effectiveMergedMode &&
                                    authUiState.activeProvider == AuthProvider.MAL,
                                isBusy = authUiState.isAuthBusy,
                                onSelect = {
                                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                    onSwitchProvider(AuthProvider.MAL)
                                },
                                onConnect = { onConnectProvider(AuthProvider.MAL) },
                                onSignOut = {
                                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                    onSignOutProvider(AuthProvider.MAL)
                                },
                            )
                            ProviderAccountRow(
                                provider = AuthProvider.ANILIST,
                                account = authUiState.anilistAccount,
                                isSelected = !authUiState.effectiveMergedMode &&
                                    authUiState.activeProvider == AuthProvider.ANILIST,
                                isBusy = authUiState.isAuthBusy,
                                onSelect = {
                                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                    onSwitchProvider(AuthProvider.ANILIST)
                                },
                                onConnect = { onConnectProvider(AuthProvider.ANILIST) },
                                onSignOut = {
                                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                    onSignOutProvider(AuthProvider.ANILIST)
                                },
                            )
                        }
                    }
                }

                // 3. Launch & Defaults
                item(key = "section_launch", contentType = "settings_group") {
                    SettingsSectionContainer(
                        title = stringResource(R.string.settings_section_launch),
                    ) {
                        SettingsValueRow(
                            label = stringResource(R.string.settings_start_tab),
                            value = startTabLabel(prefs.startTab),
                            onClick = { activePicker = ActiveSettingsPicker.START_TAB },
                        )
                        SettingsDivider()
                        SettingsValueRow(
                            label = stringResource(R.string.settings_default_anime_category),
                            value = animeCategoryLabel(prefs.defaultAnimeCategory),
                            onClick = { activePicker = ActiveSettingsPicker.ANIME_CATEGORY },
                        )
                        SettingsDivider()
                        SettingsValueRow(
                            label = stringResource(R.string.settings_default_anime_sort),
                            value = animeSortLabel(prefs.defaultAnimeSort),
                            onClick = { activePicker = ActiveSettingsPicker.ANIME_SORT },
                        )
                        SettingsDivider()
                        SettingsValueRow(
                            label = stringResource(R.string.settings_default_manga_category),
                            value = mangaCategoryLabel(prefs.defaultMangaCategory),
                            onClick = { activePicker = ActiveSettingsPicker.MANGA_CATEGORY },
                        )
                        SettingsDivider()
                        SettingsValueRow(
                            label = stringResource(R.string.settings_default_manga_sort),
                            value = mangaSortLabel(prefs.defaultMangaSort),
                            onClick = { activePicker = ActiveSettingsPicker.MANGA_SORT },
                        )
                        SettingsDivider()
                        SettingsValueRow(
                            label = stringResource(R.string.settings_default_schedule_filter),
                            value = scheduleFilterLabel(prefs.defaultScheduleFilter),
                            onClick = { activePicker = ActiveSettingsPicker.SCHEDULE_FILTER },
                        )
                        SettingsDivider()
                        SettingsValueRow(
                            label = stringResource(R.string.settings_default_discover_kind),
                            value = discoverKindLabel(prefs.defaultDiscoverKind),
                            onClick = { activePicker = ActiveSettingsPicker.DISCOVER_KIND },
                        )
                    }
                }

                // 4. Display & Titles
                item(key = "section_display", contentType = "settings_group") {
                    SettingsSectionContainer(
                        title = stringResource(R.string.settings_section_display),
                    ) {
                        SettingsValueRow(
                            label = stringResource(R.string.settings_title_language),
                            value = titleLanguageLabel(prefs.titleLanguage),
                            onClick = { activePicker = ActiveSettingsPicker.TITLE_LANGUAGE },
                        )
                        SettingsDivider()
                        SettingsToggleRow(
                            label = stringResource(R.string.settings_include_adult),
                            checked = prefs.includeAdultContent,
                            onCheckedChange = { checked ->
                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onSetIncludeAdultContent(checked)
                            },
                        )
                    }
                }

                // 5. Tracking & Controls
                item(key = "section_tracking", contentType = "settings_group") {
                    SettingsSectionContainer(
                        title = stringResource(R.string.settings_section_tracking),
                    ) {
                        SettingsToggleRow(
                            label = stringResource(R.string.settings_auto_complete),
                            checked = prefs.autoCompleteOnMax,
                            onCheckedChange = { checked ->
                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onSetAutoCompleteOnMax(checked)
                            },
                        )
                        SettingsDivider()
                        SettingsToggleRow(
                            label = stringResource(R.string.settings_auto_stamp_dates),
                            checked = prefs.autoStampDates,
                            onCheckedChange = { checked ->
                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onSetAutoStampDates(checked)
                            },
                        )
                        SettingsDivider()
                        SettingsToggleRow(
                            label = stringResource(R.string.settings_haptics),
                            checked = prefs.hapticsEnabled,
                            onCheckedChange = { checked ->
                                if (checked) {
                                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                }
                                onSetHapticsEnabled(checked)
                            },
                        )
                    }
                }

                // 6. Notifications
                item(key = "section_notifications", contentType = "settings_group") {
                    SettingsSectionContainer(
                        title = stringResource(R.string.settings_section_notifications),
                    ) {
                        SettingsToggleRow(
                            label = stringResource(R.string.settings_episode_alerts),
                            checked = prefs.episodeNotificationsEnabled,
                            onCheckedChange = { enabled ->
                                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                if (!enabled) {
                                    onSetNotificationsEnabled(false)
                                    onPostStatusNotice(alertsPausedNotice, false)
                                } else if (
                                    Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                                    !EpisodeNotificationPoster.hasNotificationPermission(context)
                                ) {
                                    pendingPermissionAction =
                                        PendingNotificationPermissionAction.ENABLE_ALERTS
                                    notificationPermissionLauncher.launch(
                                        Manifest.permission.POST_NOTIFICATIONS,
                                    )
                                } else {
                                    onSetNotificationsEnabled(true)
                                    onPostStatusNotice(alertsEnabledNotice, false)
                                }
                            },
                        )
                        SettingsDivider()
                        SettingsValueRow(
                            label = stringResource(R.string.settings_notify_scope),
                            value = notificationScopeLabel(prefs.notificationScope),
                            onClick = { activePicker = ActiveSettingsPicker.NOTIFICATION_SCOPE },
                        )
                        SettingsDivider()
                        SettingsValueRow(
                            label = stringResource(R.string.settings_notify_delay),
                            value = notificationDelayLabel(prefs.notificationDelayMinutes),
                            onClick = { activePicker = ActiveSettingsPicker.NOTIFICATION_DELAY },
                        )
                        SettingsDivider()
                        SettingsActionRow(
                            icon = Icons.Rounded.NotificationsActive,
                            label = stringResource(R.string.settings_send_test_notification),
                            onClick = {
                                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                if (
                                    Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                                    !EpisodeNotificationPoster.hasNotificationPermission(context)
                                ) {
                                    pendingPermissionAction =
                                        PendingNotificationPermissionAction.SEND_TEST
                                    notificationPermissionLauncher.launch(
                                        Manifest.permission.POST_NOTIFICATIONS,
                                    )
                                } else {
                                    val posted = EpisodeNotificationPoster.postTestNotification(context)
                                    onPostStatusNotice(
                                        if (posted) testSentNotice else testBlockedNotice,
                                        !posted,
                                    )
                                }
                            },
                        )
                    }
                }

                // 7. Appearance
                item(key = "section_appearance", contentType = "settings_group") {
                    SettingsSectionContainer(
                        title = stringResource(R.string.settings_section_appearance),
                    ) {
                        SettingsValueRow(
                            label = stringResource(R.string.settings_theme_mode),
                            value = themeModeLabel(prefs.themeMode),
                            onClick = { activePicker = ActiveSettingsPicker.THEME_MODE },
                        )
                        if (supportsMaterialYou) {
                            SettingsDivider()
                            SettingsValueRow(
                                label = stringResource(R.string.settings_color_palette),
                                value = colorPaletteLabel(prefs.colorPalette),
                                onClick = { activePicker = ActiveSettingsPicker.COLOR_PALETTE },
                            )
                        }
                    }
                }

                // 8. Data & Beta Diagnostics
                item(key = "section_diagnostics", contentType = "settings_group") {
                    val pendingCount = profileUiState.syncHealth.pendingMutationCount
                    val pendingText = if (pendingCount == 0) {
                        stringResource(R.string.settings_pending_sync_zero)
                    } else {
                        stringResource(R.string.settings_pending_sync_count, pendingCount)
                    }
                    val cacheText = if (profileUiState.isCacheSizeLoaded) {
                        formatByteSize(profileUiState.coilDiskCacheBytes)
                    } else {
                        "—"
                    }

                    SettingsSectionContainer(
                        title = stringResource(R.string.settings_section_diagnostics),
                    ) {
                        SettingsInlineActionRow(
                            icon = Icons.Rounded.Sync,
                            label = stringResource(R.string.settings_pending_sync_label),
                            value = pendingText,
                            actionLabel = stringResource(R.string.settings_force_full_sync),
                            enabled = !profileUiState.isForcingSync,
                            onActionClick = {
                                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                onForceFullSync(syncDoneNotice, syncPartialNotice)
                            },
                        )
                        SettingsDivider()
                        SettingsInlineActionRow(
                            icon = Icons.Rounded.DeleteSweep,
                            label = stringResource(R.string.settings_cache_label),
                            value = cacheText,
                            actionLabel = stringResource(R.string.settings_clear_cache),
                            enabled = !profileUiState.isClearingCache,
                            onActionClick = {
                                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                onClearImageAndBrowseCache(cacheClearedNotice)
                            },
                        )
                        SettingsDivider()
                        SettingsActionRow(
                            icon = Icons.Rounded.BatteryChargingFull,
                            label = stringResource(R.string.settings_battery_settings),
                            trailingValue = stringResource(R.string.settings_battery_settings_value),
                            onClick = {
                                val intent = Intent(
                                    Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                    Uri.fromParts("package", context.packageName, null),
                                )
                                runCatching { context.startActivity(intent) }
                            },
                        )
                    }
                }

                // 9. About
                item(key = "section_about", contentType = "settings_about") {
                    SettingsSectionContainer(
                        title = stringResource(R.string.settings_section_about),
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 14.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Text(
                                    text = stringResource(R.string.app_name),
                                    style = MaterialTheme.typography.titleMedium,
                                    color = MaterialTheme.colorScheme.onSurface,
                                )
                                Text(
                                    text = stringResource(
                                        R.string.settings_about_version,
                                        BuildConfig.VERSION_NAME,
                                    ),
                                    style = MaterialTheme.typography.labelLarge.copy(
                                        fontFeatureSettings = "tnum",
                                    ),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            Text(
                                text = stringResource(R.string.settings_about_attribution),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
        }
    }

    val currentPicker = activePicker
    if (currentPicker != null) {
        SettingsPickerDialogHost(
            picker = currentPicker,
            prefs = prefs,
            onDismiss = { activePicker = null },
            onSetStartTab = onSetStartTab,
            onSetDefaultAnimeCategory = onSetDefaultAnimeCategory,
            onSetDefaultAnimeSort = onSetDefaultAnimeSort,
            onSetDefaultMangaCategory = onSetDefaultMangaCategory,
            onSetDefaultMangaSort = onSetDefaultMangaSort,
            onSetDefaultScheduleFilter = onSetDefaultScheduleFilter,
            onSetDefaultDiscoverKind = onSetDefaultDiscoverKind,
            onSetTitleLanguage = onSetTitleLanguage,
            onSetNotificationScope = onSetNotificationScope,
            onSetNotificationDelayMinutes = onSetNotificationDelayMinutes,
            onSetThemeMode = onSetThemeMode,
            onSetColorPalette = onSetColorPalette,
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ProfileHeroCard(
    authUiState: AuthUiState,
    profileUiState: ProfileSettingsUiState,
    onSelectLens: (ProfileLens) -> Unit,
    onRetryProfile: () -> Unit,
    onForceSync: () -> Unit,
    onOpenSyncHealth: () -> Unit,
    onOpenYearActivity: (year: Int, lens: ProfileLens) -> Unit,
    onOpenFavoriteOverview: (CatalogMediaItem) -> Unit,
) {
    val lens = profileUiState.activeLens
    val bannerUrl = profileUiState.effectiveBannerUrl
    val malUser = profileUiState.malRemoteProfile?.username ?: authUiState.malAccount?.username
    val alUser = profileUiState.anilistRemoteProfile?.username ?: authUiState.anilistAccount?.username

    val displayName = when (lens) {
        ProfileLens.MAL -> malUser.orEmpty()
        ProfileLens.ANILIST -> alUser.orEmpty()
        ProfileLens.MERGED -> when {
            !malUser.isNullOrBlank() && !alUser.isNullOrBlank() &&
                !malUser.equals(alUser, ignoreCase = true) -> "$malUser × $alUser"

            !alUser.isNullOrBlank() -> alUser
            else -> malUser.orEmpty()
        }
    }

    val avatarUrl = when (lens) {
        ProfileLens.MAL -> profileUiState.malRemoteProfile?.avatarUrl ?: authUiState.malAccount?.avatarUrl
        ProfileLens.ANILIST -> profileUiState.anilistRemoteProfile?.avatarUrl ?: authUiState.anilistAccount?.avatarUrl
        ProfileLens.MERGED -> profileUiState.anilistRemoteProfile?.avatarUrl
            ?: authUiState.anilistAccount?.avatarUrl
            ?: profileUiState.malRemoteProfile?.avatarUrl
            ?: authUiState.malAccount?.avatarUrl
    }

    val joinedLabel = remember(profileUiState.effectiveJoinedEpochSec) {
        profileUiState.effectiveJoinedEpochSec?.let(::formatJoinedMonthYear)
    }

    val animeStats = profileUiState.effectiveAnimeStats
    val mangaStats = profileUiState.effectiveMangaStats
    val topGenres = profileUiState.effectiveTopGenres
    val favAnime = profileUiState.effectiveFavouriteAnime
    val favManga = profileUiState.effectiveFavouriteManga
    val ytd = profileUiState.effectiveYearToDate
    val syncHealth = profileUiState.syncHealth
    val titleLanguage = profileUiState.preferences.titleLanguage

    Surface(
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = Modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.medium),
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            // Banner / tonal header with avatar, username(s), and joined date
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(104.dp)
                    .background(MaterialTheme.colorScheme.surfaceContainerHigh),
            ) {
                if (!bannerUrl.isNullOrBlank()) {
                    val context = LocalContext.current
                    val density = LocalDensity.current
                    val targetWidthPx = remember(density) { with(density) { 420.dp.roundToPx() } }
                    val targetHeightPx = remember(density) { with(density) { 120.dp.roundToPx() } }
                    val bannerRequest = remember(bannerUrl, targetWidthPx, targetHeightPx) {
                        ImageRequest.Builder(context)
                            .data(bannerUrl)
                            .size(Size(targetWidthPx, targetHeightPx))
                            .crossfade(false)
                            .build()
                    }
                    AsyncImage(
                        model = bannerRequest,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                    // Dark gradient scrim guaranteeing WCAG AA contrast over arbitrary user banners.
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(
                                Brush.verticalGradient(
                                    colors = listOf(
                                        Color.Black.copy(alpha = 0.25f),
                                        Color.Black.copy(alpha = 0.78f),
                                    ),
                                ),
                            ),
                    )
                }

                val overBanner = !bannerUrl.isNullOrBlank()
                val primaryHeaderColor = if (overBanner) Color.White else MaterialTheme.colorScheme.onSurface
                val secondaryHeaderColor = if (overBanner) {
                    Color.White.copy(alpha = 0.84f)
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                }

                Row(
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    ProfileAvatar(
                        avatarUrl = avatarUrl,
                        fallbackLens = lens,
                    )
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        Text(
                            text = displayName.ifBlank { stringResource(R.string.app_name) },
                            style = MaterialTheme.typography.titleLarge,
                            color = primaryHeaderColor,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        if (joinedLabel != null) {
                            Text(
                                text = stringResource(R.string.profile_joined_date, joinedLabel),
                                style = MaterialTheme.typography.labelMedium,
                                color = secondaryHeaderColor,
                                maxLines = 1,
                            )
                        }
                    }
                }
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                // Compact Merged | MAL | AL lens toggle when both platforms are connected
                if (profileUiState.canSwitchLens) {
                    val lenses = remember {
                        listOf(ProfileLens.MERGED, ProfileLens.MAL, ProfileLens.ANILIST)
                    }
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        SingleChoiceSegmentedButtonRow(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(36.dp),
                        ) {
                            lenses.forEachIndexed { index, option ->
                                val selected = option == lens
                                SegmentedButton(
                                    selected = selected,
                                    onClick = { if (!selected) onSelectLens(option) },
                                    shape = SegmentedButtonDefaults.itemShape(
                                        index = index,
                                        count = lenses.size,
                                    ),
                                    icon = {},
                                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                                    modifier = Modifier.height(36.dp),
                                ) {
                                    Text(
                                        text = stringResource(
                                            when (option) {
                                                ProfileLens.MERGED -> R.string.profile_lens_merged
                                                ProfileLens.MAL -> R.string.profile_lens_mal
                                                ProfileLens.ANILIST -> R.string.profile_lens_anilist
                                            },
                                        ),
                                        style = MaterialTheme.typography.labelLarge,
                                        maxLines = 1,
                                    )
                                }
                            }
                        }
                    }
                }

                // Non-blocking remote profile fetch error strip
                if (profileUiState.profileError != null) {
                    ProfileErrorStrip(
                        error = profileUiState.profileError,
                        onRetry = onRetryProfile,
                    )
                }

                // Shimmer skeleton strictly while first remote profile fetch is pending and local stats are empty
                if (profileUiState.isLoadingProfile && animeStats.totalCount == 0 && mangaStats.totalCount == 0) {
                    ProfileStatsSkeleton()
                } else {
                    // Anime KPI Block + Status Distribution
                    MediaStatsBlock(
                        title = stringResource(R.string.profile_section_anime),
                        stats = animeStats,
                        isManga = false,
                        showLocalTag = false,
                    )

                    if (mangaStats.totalCount > 0 || lens != ProfileLens.MAL || mangaStats.isLocalComputed) {
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))
                        MediaStatsBlock(
                            title = stringResource(R.string.profile_section_manga),
                            stats = mangaStats,
                            isManga = true,
                            showLocalTag = lens == ProfileLens.MAL,
                        )
                    }
                }

                // Top Genres (AniList / Merged when available)
                if (topGenres.isNotEmpty()) {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = stringResource(R.string.profile_top_genres),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            topGenres.forEach { stat ->
                                Surface(
                                    shape = MaterialTheme.shapes.extraSmall,
                                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                                ) {
                                    Text(
                                        text = "${stat.genre} · ${stat.count}",
                                        style = MaterialTheme.typography.labelSmall.copy(
                                            fontFeatureSettings = "tnum",
                                        ),
                                        color = MaterialTheme.colorScheme.onSurface,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                    )
                                }
                            }
                        }
                    }
                }

                // Sync Health Row + Current Year ("2027 So Far") Mini-Stat
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (authUiState.canUseMergedMode || syncHealth.pendingMutationCount > 0) {
                        SyncHealthRow(
                            syncHealth = syncHealth,
                            isSyncing = profileUiState.isForcingSync,
                            onOpenSyncHealth = onOpenSyncHealth,
                            onRefreshClick = onForceSync,
                        )
                    }

                    YearToDateMiniRow(
                        ytd = ytd,
                        onClick = { onOpenYearActivity(ytd.year, lens) },
                    )
                }

                // Horizontal 2:3 Favorites Poster Strip (AniList / Merged when favorites exist)
                if (favAnime.isNotEmpty() || favManga.isNotEmpty()) {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))
                    ProfileFavoritesStrip(
                        favouriteAnime = favAnime,
                        favouriteManga = favManga,
                        titleLanguage = titleLanguage,
                        onOpenFavoriteOverview = onOpenFavoriteOverview,
                    )
                }
            }
        }
    }
}

@Composable
private fun ProfileAvatar(
    avatarUrl: String?,
    fallbackLens: ProfileLens,
) {
    val context = LocalContext.current
    val density = LocalDensity.current
    val sizePx = remember(density) { with(density) { 64.dp.roundToPx() } }

    Box(
        modifier = Modifier
            .size(56.dp)
            .clip(CircleShape)
            .background(MaterialTheme.colorScheme.surfaceContainerHighest),
        contentAlignment = Alignment.Center,
    ) {
        if (!avatarUrl.isNullOrBlank()) {
            val request = remember(avatarUrl, sizePx) {
                ImageRequest.Builder(context)
                    .data(avatarUrl)
                    .size(Size(sizePx, sizePx))
                    .crossfade(false)
                    .build()
            }
            AsyncImage(
                model = request,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        } else {
            val fallbackDrawable = when (fallbackLens) {
                ProfileLens.MAL -> R.drawable.ic_dango_single_mal
                ProfileLens.ANILIST -> R.drawable.ic_dango_single_anilist
                ProfileLens.MERGED -> R.drawable.ic_dango_logo
            }
            Image(
                painter = painterResource(fallbackDrawable),
                contentDescription = null,
                modifier = Modifier.size(34.dp),
            )
        }
    }
}

@Composable
private fun MediaStatsBlock(
    title: String,
    stats: MediaStatsSnapshot,
    isManga: Boolean,
    showLocalTag: Boolean,
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                color = MaterialTheme.colorScheme.onSurface,
            )
            if (showLocalTag) {
                Text(
                    text = stringResource(R.string.profile_local_tag),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            KpiTile(
                label = stringResource(R.string.profile_kpi_titles),
                value = formatCompactInt(stats.totalCount),
                modifier = Modifier.weight(1f),
            )
            if (isManga) {
                KpiTile(
                    label = stringResource(R.string.profile_kpi_chapters),
                    value = formatCompactInt(stats.unitsCompleted),
                    modifier = Modifier.weight(1f),
                )
                KpiTile(
                    label = stringResource(R.string.profile_kpi_volumes),
                    value = formatCompactInt(stats.volumesRead),
                    modifier = Modifier.weight(1f),
                )
            } else {
                val daysText = stats.daysWatched?.let { String.format(Locale.US, "%.1f", it) } ?: "0.0"
                KpiTile(
                    label = stringResource(R.string.profile_kpi_days),
                    value = daysText,
                    modifier = Modifier.weight(1f),
                )
                KpiTile(
                    label = stringResource(R.string.profile_kpi_episodes),
                    value = formatCompactInt(stats.unitsCompleted),
                    modifier = Modifier.weight(1f),
                )
            }
            val scoreText = formatScoreDisplay(stats.meanScore10) ?: "—"
            KpiTile(
                label = stringResource(R.string.profile_kpi_mean),
                value = scoreText,
                modifier = Modifier.weight(1f),
            )
        }

        if (stats.statusDistribution.total > 0) {
            StatusDistributionBar(
                distribution = stats.statusDistribution,
                isManga = isManga,
            )
        }
    }
}

@Composable
private fun KpiTile(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
) {
    Surface(
        shape = MaterialTheme.shapes.small,
        color = MaterialTheme.colorScheme.surfaceContainer,
        modifier = modifier,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = value,
                style = MaterialTheme.typography.titleMedium.copy(
                    fontFeatureSettings = "tnum",
                    fontWeight = FontWeight.SemiBold,
                ),
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                softWrap = false,
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun StatusDistributionBar(
    distribution: StatusDistribution,
    isManga: Boolean,
) {
    val total = distribution.total
    if (total <= 0) return

    val watchingColor = MaterialTheme.colorScheme.primary
    val completedColor = MaterialTheme.colorScheme.secondary
    val onHoldColor = MaterialTheme.colorScheme.tertiary
    val plannedColor = MaterialTheme.colorScheme.outline
    val droppedColor = MaterialTheme.colorScheme.error

    val segments = listOf(
        Triple(if (isManga) "Read" else "Watch", distribution.watching, watchingColor),
        Triple("Done", distribution.completed, completedColor),
        Triple("Hold", distribution.onHold, onHoldColor),
        Triple("Plan", distribution.planToWatch, plannedColor),
        Triple("Drop", distribution.dropped, droppedColor),
    ).filter { it.second > 0 }

    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(7.dp)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.surfaceContainerHighest),
            horizontalArrangement = Arrangement.spacedBy(1.5.dp),
        ) {
            segments.forEach { (_, count, color) ->
                Box(
                    modifier = Modifier
                        .weight(count.toFloat())
                        .fillMaxHeight()
                        .background(color),
                )
            }
        }

        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            segments.forEach { (label, count, color) ->
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .size(7.dp)
                            .clip(CircleShape)
                            .background(color),
                    )
                    Text(
                        text = "$label $count",
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontFeatureSettings = "tnum",
                        ),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                    )
                }
            }
        }
    }
}

@Composable
private fun SyncHealthRow(
    syncHealth: SyncHealthSummary,
    isSyncing: Boolean,
    onOpenSyncHealth: () -> Unit,
    onRefreshClick: () -> Unit,
) {
    val summaryText = if (syncHealth.isHealthy) {
        stringResource(R.string.profile_sync_health_all_synced)
    } else {
        buildList {
            if (syncHealth.mismatchCount > 0) {
                add(stringResource(R.string.profile_sync_health_mismatches, syncHealth.mismatchCount))
            }
            if (syncHealth.pendingMutationCount > 0) {
                add(stringResource(R.string.profile_sync_health_pending, syncHealth.pendingMutationCount))
            }
        }.joinToString(" · ")
    }

    Surface(
        onClick = onOpenSyncHealth,
        shape = MaterialTheme.shapes.small,
        color = MaterialTheme.colorScheme.surfaceContainer,
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 52.dp),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 12.dp, end = 10.dp, top = 2.dp, bottom = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Icon(
                imageVector = if (syncHealth.isHealthy) {
                    Icons.Rounded.CheckCircle
                } else {
                    Icons.Rounded.SyncProblem
                },
                contentDescription = null,
                tint = if (syncHealth.isHealthy) {
                    MaterialTheme.colorScheme.secondary
                } else {
                    MaterialTheme.colorScheme.tertiary
                },
                modifier = Modifier.size(18.dp),
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = stringResource(R.string.profile_sync_health_label),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    text = summaryText,
                    style = MaterialTheme.typography.labelLarge.copy(fontFeatureSettings = "tnum"),
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            // Keep Refresh independently clickable even while syncing so tapping it never opens Sync Health.
            IconButton(
                onClick = { if (!isSyncing) onRefreshClick() },
                modifier = Modifier.size(48.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Refresh,
                    contentDescription = stringResource(R.string.profile_sync_health_refresh_cd),
                    tint = if (isSyncing) {
                        MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.45f)
                    } else {
                        MaterialTheme.colorScheme.primary
                    },
                    modifier = Modifier.size(20.dp),
                )
            }
            Icon(
                imageVector = Icons.Rounded.ChevronRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(18.dp),
            )
        }
    }
}

@Composable
private fun YearToDateMiniRow(
    ytd: YearToDateSummary,
    onClick: () -> Unit,
) {
    Surface(
        onClick = onClick,
        shape = MaterialTheme.shapes.small,
        color = MaterialTheme.colorScheme.surfaceContainer,
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 52.dp),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 12.dp, end = 10.dp, top = 10.dp, bottom = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Icon(
                imageVector = Icons.Rounded.CalendarToday,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(17.dp),
            )
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(1.dp),
            ) {
                Text(
                    text = stringResource(R.string.profile_ytd_title, ytd.year),
                    style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    text = if (ytd.hasActivity) {
                        stringResource(
                            R.string.profile_ytd_summary,
                            ytd.totalStarted,
                            ytd.totalCompleted,
                        )
                    } else {
                        stringResource(R.string.profile_ytd_empty)
                    },
                    style = MaterialTheme.typography.labelLarge.copy(fontFeatureSettings = "tnum"),
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Icon(
                imageVector = Icons.Rounded.ChevronRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(18.dp),
            )
        }
    }
}

@Composable
private fun ProfileFavoritesStrip(
    favouriteAnime: List<CatalogMediaItem>,
    favouriteManga: List<CatalogMediaItem>,
    titleLanguage: TitleLanguagePreference,
    onOpenFavoriteOverview: (CatalogMediaItem) -> Unit,
) {
    val hasBoth = favouriteAnime.isNotEmpty() && favouriteManga.isNotEmpty()
    var selectedKind by remember(favouriteAnime.isNotEmpty(), favouriteManga.isNotEmpty()) {
        mutableStateOf(
            if (favouriteAnime.isNotEmpty()) MediaTypeKind.ANIME else MediaTypeKind.MANGA,
        )
    }
    val items = if (selectedKind == MediaTypeKind.ANIME) favouriteAnime else favouriteManga

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = stringResource(R.string.profile_favorites_title),
                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                color = MaterialTheme.colorScheme.onSurface,
            )
            if (hasBoth) {
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    FavoriteKindChip(
                        label = stringResource(R.string.nav_anime),
                        selected = selectedKind == MediaTypeKind.ANIME,
                        onClick = { selectedKind = MediaTypeKind.ANIME },
                    )
                    FavoriteKindChip(
                        label = stringResource(R.string.nav_manga),
                        selected = selectedKind == MediaTypeKind.MANGA,
                        onClick = { selectedKind = MediaTypeKind.MANGA },
                    )
                }
            }
        }

        LazyRow(
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.fillMaxWidth(),
        ) {
            items(
                items = items,
                key = { "fav:${it.mediaTypeKind.name}:${it.providerMediaId}" },
                contentType = { "profile_favorite_poster" },
            ) { item ->
                FavoritePosterCard(
                    item = item,
                    titleLanguage = titleLanguage,
                    onClick = { onOpenFavoriteOverview(item) },
                )
            }
        }
    }
}

@Composable
private fun FavoriteKindChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    Surface(
        onClick = onClick,
        shape = CircleShape,
        color = if (selected) {
            MaterialTheme.colorScheme.secondaryContainer
        } else {
            Color.Transparent
        },
        contentColor = if (selected) {
            MaterialTheme.colorScheme.onSecondaryContainer
        } else {
            MaterialTheme.colorScheme.onSurfaceVariant
        },
        modifier = Modifier.heightIn(min = 32.dp),
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                maxLines = 1,
            )
        }
    }
}

@Composable
private fun FavoritePosterCard(
    item: CatalogMediaItem,
    titleLanguage: TitleLanguagePreference,
    onClick: () -> Unit,
) {
    val context = LocalContext.current
    val density = LocalDensity.current
    val targetWidthPx = remember(density) { with(density) { 104.dp.roundToPx() } }
    val targetHeightPx = remember(density) { with(density) { 156.dp.roundToPx() } }
    val displayTitle = remember(item, titleLanguage) { item.resolveTitle(titleLanguage) }
    val interactionSource = remember { MutableInteractionSource() }

    Column(
        modifier = Modifier
            .width(92.dp)
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick,
            ),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(2f / 3f)
                .clip(RoundedCornerShape(12.dp))
                .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                .indication(interactionSource, ripple()),
        ) {
            if (!item.coverUrl.isNullOrBlank()) {
                val request = remember(item.coverUrl, targetWidthPx, targetHeightPx) {
                    ImageRequest.Builder(context)
                        .data(item.coverUrl)
                        .size(Size(targetWidthPx, targetHeightPx))
                        .crossfade(false)
                        .build()
                }
                AsyncImage(
                    model = request,
                    contentDescription = displayTitle,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }
        Text(
            text = displayTitle,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurface,
            minLines = 2,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun ProfileErrorStrip(
    error: ProfileErrorUi,
    onRetry: () -> Unit,
) {
    val message = when (error) {
        is ProfileErrorUi.RateLimited -> stringResource(
            R.string.profile_error_rate_limited,
            providerDisplayName(error.provider),
            error.retryAfterSeconds,
        )

        is ProfileErrorUi.AuthExpired -> stringResource(
            R.string.profile_error_auth_expired,
            providerDisplayName(error.provider),
        )

        ProfileErrorUi.Generic -> stringResource(R.string.profile_error_generic)
    }

    Surface(
        shape = MaterialTheme.shapes.small,
        color = MaterialTheme.colorScheme.surfaceContainer,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 10.dp, end = 4.dp, top = 2.dp, bottom = 2.dp),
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
private fun ProfileStatsSkeleton() {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            repeat(4) {
                ShimmerBox(
                    modifier = Modifier
                        .weight(1f)
                        .height(54.dp),
                    shape = MaterialTheme.shapes.small,
                )
            }
        }
        ShimmerBox(
            modifier = Modifier
                .fillMaxWidth()
                .height(8.dp),
            shape = CircleShape,
        )
    }
}

@Composable
private fun SettingsSectionContainer(
    title: String,
    content: @Composable () -> Unit,
) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.padding(horizontal = 4.dp),
        )
        Surface(
            shape = MaterialTheme.shapes.medium,
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                content()
            }
        }
    }
}

@Composable
private fun SettingsDivider() {
    HorizontalDivider(
        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f),
        modifier = Modifier.padding(horizontal = 16.dp),
    )
}

@Composable
private fun SettingsValueRow(
    label: String,
    value: String,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 52.dp)
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 10.dp)
            .semantics(mergeDescendants = true) {},
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = value,
                style = MaterialTheme.typography.bodyMedium.copy(fontFeatureSettings = "tnum"),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Icon(
                imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(18.dp),
            )
        }
    }
}

@Composable
private fun SettingsToggleRow(
    label: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 52.dp)
            .clickable(
                role = Role.Switch,
                onClick = { onCheckedChange(!checked) },
            )
            .padding(horizontal = 16.dp, vertical = 6.dp)
            .semantics(mergeDescendants = true) {},
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
        )
    }
}

@Composable
private fun SettingsActionRow(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
    trailingValue: String? = null,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 52.dp)
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 10.dp)
            .semantics(mergeDescendants = true) {},
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(20.dp),
        )
        Text(
            text = label,
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        if (trailingValue != null) {
            Text(
                text = trailingValue,
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary,
                maxLines = 1,
            )
        }
        Icon(
            imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(18.dp),
        )
    }
}

@Composable
private fun SettingsInlineActionRow(
    icon: ImageVector,
    label: String,
    value: String,
    actionLabel: String,
    enabled: Boolean,
    onActionClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .padding(start = 16.dp, end = 6.dp, top = 4.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(20.dp),
        )
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(1.dp),
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = value,
                style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
            )
        }
        TextButton(
            onClick = onActionClick,
            enabled = enabled,
            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
            modifier = Modifier.heightIn(min = 48.dp),
        ) {
            Text(
                text = actionLabel,
                style = MaterialTheme.typography.labelLarge,
                maxLines = 1,
                softWrap = false,
            )
        }
    }
}

@Composable
private fun SettingsPickerDialogHost(
    picker: ActiveSettingsPicker,
    prefs: UserPreferences,
    onDismiss: () -> Unit,
    onSetStartTab: (StartTabPreference) -> Unit,
    onSetDefaultAnimeCategory: (AnimeCategoryPreference) -> Unit,
    onSetDefaultAnimeSort: (AnimeSortPreference) -> Unit,
    onSetDefaultMangaCategory: (MangaCategoryPreference) -> Unit,
    onSetDefaultMangaSort: (MangaSortPreference) -> Unit,
    onSetDefaultScheduleFilter: (ScheduleFilterMode) -> Unit,
    onSetDefaultDiscoverKind: (MediaTypeKind) -> Unit,
    onSetTitleLanguage: (TitleLanguagePreference) -> Unit,
    onSetNotificationScope: (NotificationScope) -> Unit,
    onSetNotificationDelayMinutes: (Int) -> Unit,
    onSetThemeMode: (ThemeModePreference) -> Unit,
    onSetColorPalette: (ColorPalettePreference) -> Unit,
) {
    when (picker) {
        ActiveSettingsPicker.START_TAB -> SingleChoicePickerDialog(
            title = stringResource(R.string.settings_start_tab),
            options = StartTabPreference.entries,
            selected = prefs.startTab,
            labelFor = { startTabLabel(it) },
            onSelect = {
                onSetStartTab(it)
                onDismiss()
            },
            onDismiss = onDismiss,
        )

        ActiveSettingsPicker.ANIME_CATEGORY -> SingleChoicePickerDialog(
            title = stringResource(R.string.settings_default_anime_category),
            options = AnimeCategoryPreference.entries,
            selected = prefs.defaultAnimeCategory,
            labelFor = { animeCategoryLabel(it) },
            onSelect = {
                onSetDefaultAnimeCategory(it)
                onDismiss()
            },
            onDismiss = onDismiss,
        )

        ActiveSettingsPicker.ANIME_SORT -> SingleChoicePickerDialog(
            title = stringResource(R.string.settings_default_anime_sort),
            options = AnimeSortPreference.entries,
            selected = prefs.defaultAnimeSort,
            labelFor = { animeSortLabel(it) },
            onSelect = {
                onSetDefaultAnimeSort(it)
                onDismiss()
            },
            onDismiss = onDismiss,
        )

        ActiveSettingsPicker.MANGA_CATEGORY -> SingleChoicePickerDialog(
            title = stringResource(R.string.settings_default_manga_category),
            options = MangaCategoryPreference.entries,
            selected = prefs.defaultMangaCategory,
            labelFor = { mangaCategoryLabel(it) },
            onSelect = {
                onSetDefaultMangaCategory(it)
                onDismiss()
            },
            onDismiss = onDismiss,
        )

        ActiveSettingsPicker.MANGA_SORT -> SingleChoicePickerDialog(
            title = stringResource(R.string.settings_default_manga_sort),
            options = MangaSortPreference.entries,
            selected = prefs.defaultMangaSort,
            labelFor = { mangaSortLabel(it) },
            onSelect = {
                onSetDefaultMangaSort(it)
                onDismiss()
            },
            onDismiss = onDismiss,
        )

        ActiveSettingsPicker.SCHEDULE_FILTER -> SingleChoicePickerDialog(
            title = stringResource(R.string.settings_default_schedule_filter),
            options = listOf(ScheduleFilterMode.ALL, ScheduleFilterMode.MY_LIST),
            selected = prefs.defaultScheduleFilter,
            labelFor = { scheduleFilterLabel(it) },
            onSelect = {
                onSetDefaultScheduleFilter(it)
                onDismiss()
            },
            onDismiss = onDismiss,
        )

        ActiveSettingsPicker.DISCOVER_KIND -> SingleChoicePickerDialog(
            title = stringResource(R.string.settings_default_discover_kind),
            options = listOf(MediaTypeKind.ANIME, MediaTypeKind.MANGA),
            selected = prefs.defaultDiscoverKind,
            labelFor = { discoverKindLabel(it) },
            onSelect = {
                onSetDefaultDiscoverKind(it)
                onDismiss()
            },
            onDismiss = onDismiss,
        )

        ActiveSettingsPicker.TITLE_LANGUAGE -> SingleChoicePickerDialog(
            title = stringResource(R.string.settings_title_language),
            options = TitleLanguagePreference.entries,
            selected = prefs.titleLanguage,
            labelFor = { titleLanguageLabel(it) },
            onSelect = {
                onSetTitleLanguage(it)
                onDismiss()
            },
            onDismiss = onDismiss,
        )

        ActiveSettingsPicker.NOTIFICATION_SCOPE -> SingleChoicePickerDialog(
            title = stringResource(R.string.settings_notify_scope),
            options = NotificationScope.entries,
            selected = prefs.notificationScope,
            labelFor = { notificationScopeLabel(it) },
            onSelect = {
                onSetNotificationScope(it)
                onDismiss()
            },
            onDismiss = onDismiss,
        )

        ActiveSettingsPicker.NOTIFICATION_DELAY -> SingleChoicePickerDialog(
            title = stringResource(R.string.settings_notify_delay),
            options = UserPreferences.ALLOWED_NOTIFICATION_DELAYS,
            selected = prefs.notificationDelayMinutes,
            labelFor = { notificationDelayLabel(it) },
            onSelect = {
                onSetNotificationDelayMinutes(it)
                onDismiss()
            },
            onDismiss = onDismiss,
        )

        ActiveSettingsPicker.THEME_MODE -> SingleChoicePickerDialog(
            title = stringResource(R.string.settings_theme_mode),
            options = ThemeModePreference.entries,
            selected = prefs.themeMode,
            labelFor = { themeModeLabel(it) },
            onSelect = {
                onSetThemeMode(it)
                onDismiss()
            },
            onDismiss = onDismiss,
        )

        ActiveSettingsPicker.COLOR_PALETTE -> SingleChoicePickerDialog(
            title = stringResource(R.string.settings_color_palette),
            options = ColorPalettePreference.entries,
            selected = prefs.colorPalette,
            labelFor = { colorPaletteLabel(it) },
            onSelect = {
                onSetColorPalette(it)
                onDismiss()
            },
            onDismiss = onDismiss,
        )
    }
}

@Composable
private fun <T> SingleChoicePickerDialog(
    title: String,
    options: List<T>,
    selected: T,
    labelFor: @Composable (T) -> String,
    onSelect: (T) -> Unit,
    onDismiss: () -> Unit,
) {
    val haptics = LocalHapticFeedback.current
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = title,
                style = MaterialTheme.typography.titleLarge,
            )
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
            ) {
                options.forEach { option ->
                    val isSelected = option == selected
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .clip(MaterialTheme.shapes.small)
                            .clickable(role = Role.RadioButton) {
                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onSelect(option)
                            }
                            .padding(horizontal = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        RadioButton(
                            selected = isSelected,
                            onClick = null,
                        )
                        Text(
                            text = labelFor(option),
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text(text = stringResource(R.string.action_cancel))
            }
        },
    )
}

@Composable
private fun startTabLabel(tab: StartTabPreference): String = when (tab) {
    StartTabPreference.ANIME -> stringResource(R.string.nav_anime)
    StartTabPreference.MANGA -> stringResource(R.string.nav_manga)
    StartTabPreference.SCHEDULE -> stringResource(R.string.nav_schedule)
    StartTabPreference.DISCOVER -> stringResource(R.string.nav_discover)
    StartTabPreference.LAST_VISITED -> stringResource(R.string.settings_start_tab_last_visited)
}

@Composable
private fun animeCategoryLabel(category: AnimeCategoryPreference): String = when (category) {
    AnimeCategoryPreference.WATCHING -> stringResource(R.string.status_watching)
    AnimeCategoryPreference.ALL -> stringResource(R.string.status_all)
    AnimeCategoryPreference.PLAN_TO_WATCH -> stringResource(R.string.status_plan_to_watch)
    AnimeCategoryPreference.ON_HOLD -> stringResource(R.string.status_on_hold)
    AnimeCategoryPreference.COMPLETED -> stringResource(R.string.status_completed)
    AnimeCategoryPreference.DROPPED -> stringResource(R.string.status_dropped)
    AnimeCategoryPreference.REMEMBER_LAST -> stringResource(R.string.settings_remember_last)
}

@Composable
private fun animeSortLabel(sort: AnimeSortPreference): String = when (sort) {
    AnimeSortPreference.NEXT_TO_AIR -> stringResource(R.string.watchlist_sort_next_to_air)
    AnimeSortPreference.TITLE -> stringResource(R.string.watchlist_sort_title)
    AnimeSortPreference.PROGRESS -> stringResource(R.string.watchlist_sort_progress)
    AnimeSortPreference.SCORE -> stringResource(R.string.watchlist_sort_score)
    AnimeSortPreference.UPDATED_AT -> stringResource(R.string.watchlist_sort_last_updated)
    AnimeSortPreference.REMEMBER_LAST -> stringResource(R.string.settings_remember_last)
}

@Composable
private fun mangaCategoryLabel(category: MangaCategoryPreference): String = when (category) {
    MangaCategoryPreference.READING -> stringResource(R.string.status_reading)
    MangaCategoryPreference.ALL -> stringResource(R.string.status_all)
    MangaCategoryPreference.PLAN_TO_READ -> stringResource(R.string.status_plan_to_read)
    MangaCategoryPreference.ON_HOLD -> stringResource(R.string.status_on_hold)
    MangaCategoryPreference.COMPLETED -> stringResource(R.string.status_completed)
    MangaCategoryPreference.DROPPED -> stringResource(R.string.status_dropped)
    MangaCategoryPreference.REMEMBER_LAST -> stringResource(R.string.settings_remember_last)
}

@Composable
private fun mangaSortLabel(sort: MangaSortPreference): String = when (sort) {
    MangaSortPreference.UPDATED_AT -> stringResource(R.string.watchlist_sort_last_updated)
    MangaSortPreference.TITLE -> stringResource(R.string.watchlist_sort_title)
    MangaSortPreference.PROGRESS -> stringResource(R.string.watchlist_sort_progress)
    MangaSortPreference.SCORE -> stringResource(R.string.watchlist_sort_score)
    MangaSortPreference.REMEMBER_LAST -> stringResource(R.string.settings_remember_last)
}

@Composable
private fun scheduleFilterLabel(filter: ScheduleFilterMode): String = when (filter) {
    ScheduleFilterMode.ALL -> stringResource(R.string.schedule_filter_all)
    ScheduleFilterMode.MY_LIST -> stringResource(R.string.schedule_filter_my_list)
}

@Composable
private fun discoverKindLabel(kind: MediaTypeKind): String = when (kind) {
    MediaTypeKind.ANIME -> stringResource(R.string.nav_anime)
    MediaTypeKind.MANGA -> stringResource(R.string.nav_manga)
}

@Composable
private fun titleLanguageLabel(language: TitleLanguagePreference): String = when (language) {
    TitleLanguagePreference.ENGLISH -> stringResource(R.string.settings_title_lang_english)
    TitleLanguagePreference.ROMAJI -> stringResource(R.string.settings_title_lang_romaji)
    TitleLanguagePreference.NATIVE -> stringResource(R.string.settings_title_lang_native)
}

@Composable
private fun notificationScopeLabel(scope: NotificationScope): String = when (scope) {
    NotificationScope.WATCHING_AND_PLAN_TO_WATCH ->
        stringResource(R.string.settings_notify_scope_watching_plan)

    NotificationScope.WATCHING_ONLY ->
        stringResource(R.string.settings_notify_scope_watching_only)
}

@Composable
private fun notificationDelayLabel(minutes: Int): String = when (minutes) {
    30 -> stringResource(R.string.settings_notify_delay_30)
    60 -> stringResource(R.string.settings_notify_delay_60)
    else -> stringResource(R.string.settings_notify_delay_0)
}

@Composable
private fun themeModeLabel(mode: ThemeModePreference): String = when (mode) {
    ThemeModePreference.SYSTEM -> stringResource(R.string.settings_theme_system)
    ThemeModePreference.DARK -> stringResource(R.string.settings_theme_dark)
    ThemeModePreference.LIGHT -> stringResource(R.string.settings_theme_light)
}

@Composable
private fun colorPaletteLabel(palette: ColorPalettePreference): String = when (palette) {
    ColorPalettePreference.DANGO_CUSTOM -> stringResource(R.string.settings_palette_dango)
    ColorPalettePreference.DYNAMIC_MATERIAL_YOU -> stringResource(R.string.settings_palette_dynamic)
}

private fun formatJoinedMonthYear(epochSec: Long): String {
    val date = Instant.ofEpochSecond(epochSec).atZone(ZoneId.systemDefault()).toLocalDate()
    return date.format(DateTimeFormatter.ofPattern("MMM yyyy", Locale.getDefault()))
}

private fun formatCompactInt(value: Int): String =
    String.format(Locale.getDefault(), "%,d", value.coerceAtLeast(0))

internal fun formatByteSize(bytes: Long): String {
    val safe = bytes.coerceAtLeast(0L)
    return when {
        safe < 1024L -> "$safe B"
        safe < 1024L * 1024L -> String.format(Locale.US, "%.0f KB", safe / 1024.0)
        safe < 1024L * 1024L * 1024L -> String.format(Locale.US, "%.1f MB", safe / (1024.0 * 1024.0))
        else -> String.format(Locale.US, "%.2f GB", safe / (1024.0 * 1024.0 * 1024.0))
    }
}

@Preview(name = "Profile & Settings Light", showBackground = true, showSystemUi = true)
@Preview(
    name = "Profile & Settings Dark",
    showBackground = true,
    showSystemUi = true,
    uiMode = Configuration.UI_MODE_NIGHT_YES,
)
@Composable
private fun ProfileSettingsPreview() {
    val sampleFav = CatalogMediaItem(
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
    val sampleAnimeStats = MediaStatsSnapshot(
        totalCount = 142,
        statusDistribution = StatusDistribution(
            watching = 11,
            completed = 96,
            onHold = 7,
            planToWatch = 24,
            dropped = 4,
        ),
        unitsCompleted = 2418,
        daysWatched = 40.3,
        meanScore10 = 8.1,
        topGenres = listOf(
            GenreStat("Fantasy", 48),
            GenreStat("Action", 41),
            GenreStat("Drama", 36),
        ),
    )
    val sampleMangaStats = MediaStatsSnapshot(
        totalCount = 34,
        statusDistribution = StatusDistribution(
            watching = 6,
            completed = 18,
            onHold = 2,
            planToWatch = 8,
        ),
        unitsCompleted = 1840,
        volumesRead = 112,
        meanScore10 = 8.4,
    )
    DangoTheme(dynamicColor = false) {
        ProfileSettingsScreen(
            authUiState = AuthUiState(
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
            profileUiState = ProfileSettingsUiState(
                activeLens = ProfileLens.MERGED,
                canSwitchLens = true,
                anilistRemoteProfile = ProviderProfileSnapshot(
                    provider = AuthProvider.ANILIST,
                    userId = 2L,
                    username = "MannyAL",
                    joinedEpochSec = 1609459200L,
                    animeStats = sampleAnimeStats,
                    mangaStats = sampleMangaStats,
                    favouriteAnime = listOf(sampleFav),
                ),
                mergedStats = MergedProfileStatsBundle(
                    animeStats = sampleAnimeStats,
                    mangaStats = sampleMangaStats,
                    topGenres = sampleAnimeStats.topGenres,
                    favouriteAnime = listOf(sampleFav),
                ),
                syncHealth = SyncHealthSummary(mismatchCount = 1, pendingMutationCount = 0),
                mergedYearToDate = YearToDateSummary(
                    year = 2027,
                    animeStarted = 4,
                    animeCompleted = 2,
                    mangaStarted = 1,
                    mangaCompleted = 0,
                ),
                coilDiskCacheBytes = 14_889_779L,
                isCacheSizeLoaded = true,
            ),
            statusNotice = null,
            onDismissStatusNotice = {},
            onPostStatusNotice = { _, _ -> },
            onNavigateBack = {},
            onScreenOpened = {},
            onPullToRefresh = {},
            onRetryProfile = {},
            onSelectLens = {},
            onOpenSyncHealth = {},
            onOpenYearActivity = { _, _ -> },
            onOpenFavoriteOverview = {},
            onSwitchProvider = {},
            onToggleMergedMode = {},
            onConnectProvider = {},
            onSignOutProvider = {},
            onSetStartTab = {},
            onSetDefaultAnimeCategory = {},
            onSetDefaultAnimeSort = {},
            onSetDefaultMangaCategory = {},
            onSetDefaultMangaSort = {},
            onSetDefaultScheduleFilter = {},
            onSetDefaultDiscoverKind = {},
            onSetTitleLanguage = {},
            onSetIncludeAdultContent = {},
            onSetAutoCompleteOnMax = {},
            onSetAutoStampDates = {},
            onSetHapticsEnabled = {},
            onSetNotificationsEnabled = {},
            onSetNotificationScope = {},
            onSetNotificationDelayMinutes = {},
            onSetThemeMode = {},
            onSetColorPalette = {},
            onForceFullSync = { _, _ -> },
            onClearImageAndBrowseCache = {},
        )
    }
}
