package com.manny0730.dango.ui.shell

import android.content.res.Configuration
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Explore
import androidx.compose.material.icons.outlined.PlayCircle
import androidx.compose.material.icons.rounded.Explore
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.PlayCircle
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.manny0730.dango.R
import com.manny0730.dango.core.security.AuthProvider
import com.manny0730.dango.ui.auth.AuthOperationState
import com.manny0730.dango.ui.auth.AuthUiState
import com.manny0730.dango.ui.auth.ConnectedAccountUi
import com.manny0730.dango.ui.components.AccountAvatar
import com.manny0730.dango.ui.components.AuthErrorBanner
import com.manny0730.dango.ui.components.ProviderPill
import com.manny0730.dango.ui.components.providerContainerColor
import com.manny0730.dango.ui.components.providerDisplayName
import com.manny0730.dango.ui.components.providerOnContainerColor
import com.manny0730.dango.ui.theme.DangoTheme
import kotlinx.serialization.Serializable

@Serializable
private data object WatchingRoute

@Serializable
private data object DiscoverRoute

private data class TopLevelTab(
    val route: Any,
    val labelRes: Int,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DangoAppShell(
    uiState: AuthUiState,
    snackbarHostState: SnackbarHostState,
    onOpenAccountSwitcher: () -> Unit,
    onDismissAccountSwitcher: () -> Unit,
    onSwitchProvider: (AuthProvider) -> Unit,
    onConnectProvider: (AuthProvider) -> Unit,
    onSignOutProvider: (AuthProvider) -> Unit,
    onDismissError: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentDestination = backStackEntry?.destination
    val activeAccount = uiState.activeAccount
    val activeProvider = uiState.activeProvider

    val tabs = remember {
        listOf(
            TopLevelTab(
                route = WatchingRoute,
                labelRes = R.string.nav_watching,
                selectedIcon = Icons.Rounded.PlayCircle,
                unselectedIcon = Icons.Outlined.PlayCircle,
            ),
            TopLevelTab(
                route = DiscoverRoute,
                labelRes = R.string.nav_discover,
                selectedIcon = Icons.Rounded.Explore,
                unselectedIcon = Icons.Outlined.Explore,
            ),
        )
    }

    val topBarTitle = if (currentDestination?.hasRoute(DiscoverRoute::class) == true) {
        stringResource(R.string.nav_discover)
    } else {
        stringResource(R.string.nav_watching)
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = MaterialTheme.colorScheme.surface,
        contentWindowInsets = WindowInsets.safeDrawing,
        snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
        topBar = {
            Column {
                TopAppBar(
                    title = {
                        Text(
                            text = topBarTitle,
                            style = MaterialTheme.typography.headlineSmall,
                        )
                    },
                    actions = {
                        if (activeAccount != null && activeProvider != null) {
                            AccountSwitcherTriggerPill(
                                account = activeAccount,
                                onClick = onOpenAccountSwitcher,
                                modifier = Modifier.padding(end = 12.dp),
                            )
                        }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = MaterialTheme.colorScheme.surface,
                        scrolledContainerColor = MaterialTheme.colorScheme.surfaceContainer,
                    ),
                )
                AnimatedVisibility(visible = uiState.isAuthBusy) {
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                }
            }
        },
        bottomBar = {
            NavigationBar(
                containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
            ) {
                tabs.forEach { tab ->
                    val selected = currentDestination?.hasRoute(tab.route::class) == true
                    NavigationBarItem(
                        selected = selected,
                        onClick = {
                            navController.navigate(tab.route) {
                                popUpTo(navController.graph.findStartDestination().id) {
                                    saveState = true
                                }
                                launchSingleTop = true
                                restoreState = true
                            }
                        },
                        icon = {
                            Icon(
                                imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                                contentDescription = null,
                            )
                        },
                        label = {
                            Text(
                                text = stringResource(tab.labelRes),
                                style = MaterialTheme.typography.labelMedium,
                            )
                        },
                    )
                }
            }
        },
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
        ) {
            val errorState = uiState.authOperation as? AuthOperationState.Error
            AnimatedVisibility(visible = errorState != null) {
                if (errorState != null) {
                    AuthErrorBanner(
                        error = errorState.error,
                        onRetry = onConnectProvider,
                        onDismiss = onDismissError,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                    )
                }
            }

            NavHost(
                navController = navController,
                startDestination = WatchingRoute,
                modifier = Modifier.weight(1f),
            ) {
                composable<WatchingRoute> {
                    if (activeAccount != null) {
                        ShellPlaceholderTab(
                            icon = Icons.Rounded.PlayCircle,
                            activeAccount = activeAccount,
                            title = stringResource(
                                R.string.watching_empty_title,
                                providerDisplayName(activeAccount.provider),
                            ),
                            subtitle = stringResource(
                                R.string.watching_empty_subtitle,
                                providerDisplayName(activeAccount.provider),
                            ),
                            ctaLabel = stringResource(R.string.watching_empty_cta),
                            onCtaClick = onOpenAccountSwitcher,
                        )
                    }
                }
                composable<DiscoverRoute> {
                    if (activeAccount != null) {
                        ShellPlaceholderTab(
                            icon = Icons.Rounded.Explore,
                            activeAccount = activeAccount,
                            title = stringResource(
                                R.string.discover_empty_title,
                                providerDisplayName(activeAccount.provider),
                            ),
                            subtitle = stringResource(R.string.discover_empty_subtitle),
                            ctaLabel = stringResource(R.string.discover_empty_cta),
                            onCtaClick = onOpenAccountSwitcher,
                        )
                    }
                }
            }
        }
    }

    if (uiState.isAccountSwitcherVisible) {
        AccountSwitcherSheet(
            uiState = uiState,
            onDismiss = onDismissAccountSwitcher,
            onSwitchProvider = onSwitchProvider,
            onConnectProvider = onConnectProvider,
            onSignOutProvider = onSignOutProvider,
        )
    }
}

@Composable
private fun AccountSwitcherTriggerPill(
    account: ConnectedAccountUi,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val providerName = providerDisplayName(account.provider)
    val openDescription = stringResource(
        R.string.account_switcher_open_cd,
        account.username,
        providerName,
    )

    Surface(
        onClick = onClick,
        shape = CircleShape,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        modifier = modifier
            .heightIn(min = 48.dp)
            .semantics(mergeDescendants = true) {
                contentDescription = openDescription
            },
    ) {
        Row(
            modifier = Modifier.padding(start = 6.dp, end = 10.dp, top = 6.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            AccountAvatar(
                username = account.username,
                avatarUrl = account.avatarUrl,
                provider = account.provider,
                size = 32.dp,
            )
            ProviderPill(
                provider = account.provider,
                compact = true,
            )
            Icon(
                imageVector = Icons.Rounded.KeyboardArrowDown,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(18.dp),
            )
        }
    }
}

@Composable
private fun ShellPlaceholderTab(
    icon: ImageVector,
    activeAccount: ConnectedAccountUi,
    title: String,
    subtitle: String,
    ctaLabel: String,
    onCtaClick: () -> Unit,
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 24.dp),
        contentAlignment = Alignment.Center,
    ) {
        Surface(
            shape = MaterialTheme.shapes.extraLarge,
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 24.dp, vertical = 28.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Surface(
                    shape = MaterialTheme.shapes.large,
                    color = providerContainerColor(activeAccount.provider),
                    contentColor = providerOnContainerColor(activeAccount.provider),
                    modifier = Modifier.size(64.dp),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = icon,
                            contentDescription = null,
                            modifier = Modifier.size(30.dp),
                        )
                    }
                }

                ProviderPill(provider = activeAccount.provider)

                Text(
                    text = title,
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                    textAlign = TextAlign.Center,
                )

                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )

                Spacer(modifier = Modifier.height(4.dp))

                FilledTonalButton(
                    onClick = onCtaClick,
                    modifier = Modifier.heightIn(min = 48.dp),
                ) {
                    Text(text = ctaLabel)
                }
            }
        }
    }
}

@Preview(name = "App Shell Light", showBackground = true, showSystemUi = true)
@Preview(
    name = "App Shell Dark",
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
            snackbarHostState = remember { SnackbarHostState() },
            onOpenAccountSwitcher = {},
            onDismissAccountSwitcher = {},
            onSwitchProvider = {},
            onConnectProvider = {},
            onSignOutProvider = {},
            onDismissError = {},
        )
    }
}
