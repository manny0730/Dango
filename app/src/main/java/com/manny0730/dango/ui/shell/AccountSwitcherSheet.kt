package com.manny0730.dango.ui.shell

import android.content.res.Configuration
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsBottomHeight
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Logout
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.manny0730.dango.R
import com.manny0730.dango.core.security.AuthProvider
import com.manny0730.dango.ui.auth.AuthUiState
import com.manny0730.dango.ui.auth.ConnectedAccountUi
import com.manny0730.dango.ui.components.AccountAvatar
import com.manny0730.dango.ui.components.ProviderPill
import com.manny0730.dango.ui.theme.DangoTheme

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AccountSwitcherSheet(
    uiState: AuthUiState,
    onDismiss: () -> Unit,
    onSwitchProvider: (AuthProvider) -> Unit,
    onConnectProvider: (AuthProvider) -> Unit,
    onSignOutProvider: (AuthProvider) -> Unit,
) {
    val sheetState = rememberBottomSheetState(
        initialValue = SheetValue.Hidden,
        enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded),
    )
    val haptics = LocalHapticFeedback.current

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        contentWindowInsets = { WindowInsets(0, 0, 0, 0) },
    ) {
        AccountSwitcherSheetContent(
            uiState = uiState,
            onSwitchProvider = { provider ->
                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                onSwitchProvider(provider)
            },
            onConnectProvider = onConnectProvider,
            onSignOutProvider = { provider ->
                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                onSignOutProvider(provider)
            },
        )
        Spacer(modifier = Modifier.windowInsetsBottomHeight(WindowInsets.navigationBars))
    }
}

@Composable
internal fun AccountSwitcherSheetContent(
    uiState: AuthUiState,
    onSwitchProvider: (AuthProvider) -> Unit,
    onConnectProvider: (AuthProvider) -> Unit,
    onSignOutProvider: (AuthProvider) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp)
            .padding(bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                text = stringResource(R.string.account_switcher_title),
                style = MaterialTheme.typography.headlineSmall,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = stringResource(R.string.account_switcher_subtitle),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        Spacer(modifier = Modifier.height(4.dp))

        ProviderAccountCard(
            provider = AuthProvider.MAL,
            account = uiState.malAccount,
            isActive = uiState.activeProvider == AuthProvider.MAL,
            isBusy = uiState.isAuthBusy,
            onSelect = { onSwitchProvider(AuthProvider.MAL) },
            onConnect = { onConnectProvider(AuthProvider.MAL) },
            onSignOut = { onSignOutProvider(AuthProvider.MAL) },
        )

        ProviderAccountCard(
            provider = AuthProvider.ANILIST,
            account = uiState.anilistAccount,
            isActive = uiState.activeProvider == AuthProvider.ANILIST,
            isBusy = uiState.isAuthBusy,
            onSelect = { onSwitchProvider(AuthProvider.ANILIST) },
            onConnect = { onConnectProvider(AuthProvider.ANILIST) },
            onSignOut = { onSignOutProvider(AuthProvider.ANILIST) },
        )
    }
}

@Composable
private fun ProviderAccountCard(
    provider: AuthProvider,
    account: ConnectedAccountUi?,
    isActive: Boolean,
    isBusy: Boolean,
    onSelect: () -> Unit,
    onConnect: () -> Unit,
    onSignOut: () -> Unit,
) {
    val containerColor = if (isActive) {
        MaterialTheme.colorScheme.surfaceContainerHigh
    } else {
        MaterialTheme.colorScheme.surfaceContainer
    }
    val border = if (isActive) {
        BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary)
    } else {
        null
    }

    Surface(
        onClick = { if (account != null) onSelect() else onConnect() },
        enabled = !isBusy,
        shape = MaterialTheme.shapes.large,
        color = containerColor,
        border = border,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (account != null) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    AccountAvatar(
                        username = account.username,
                        avatarUrl = account.avatarUrl,
                        provider = provider,
                        size = 44.dp,
                    )
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Text(
                            text = account.username,
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            ProviderPill(provider = provider)
                            if (account.isExpired) {
                                Surface(
                                    shape = CircleShape,
                                    color = MaterialTheme.colorScheme.errorContainer,
                                    contentColor = MaterialTheme.colorScheme.onErrorContainer,
                                ) {
                                    Text(
                                        text = stringResource(R.string.account_switcher_expired_badge),
                                        style = MaterialTheme.typography.labelSmall,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                                    )
                                }
                            } else if (isActive) {
                                Surface(
                                    shape = CircleShape,
                                    color = MaterialTheme.colorScheme.secondaryContainer,
                                    contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                                ) {
                                    Text(
                                        text = stringResource(R.string.account_switcher_active_badge),
                                        style = MaterialTheme.typography.labelSmall,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                                    )
                                }
                            }
                        }
                    }
                    if (isActive) {
                        Icon(
                            imageVector = Icons.Rounded.CheckCircle,
                            contentDescription = stringResource(R.string.account_switcher_active_badge),
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(24.dp),
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (account.isExpired) {
                        FilledTonalButton(
                            onClick = onConnect,
                            enabled = !isBusy,
                            modifier = Modifier.heightIn(min = 48.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Refresh,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(text = stringResource(R.string.account_switcher_reconnect_action))
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                    }
                    TextButton(
                        onClick = onSignOut,
                        enabled = !isBusy,
                        modifier = Modifier.heightIn(min = 48.dp),
                        colors = ButtonDefaults.textButtonColors(
                            contentColor = MaterialTheme.colorScheme.error,
                        ),
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.Logout,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(text = stringResource(R.string.account_switcher_sign_out_action))
                    }
                }
            } else {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        ProviderPill(provider = provider)
                        Text(
                            text = stringResource(R.string.account_switcher_not_connected),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    FilledTonalButton(
                        onClick = onConnect,
                        enabled = !isBusy,
                        modifier = Modifier.heightIn(min = 48.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Add,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = stringResource(R.string.account_switcher_connect_action),
                            maxLines = 1,
                        )
                    }
                }
            }
        }
    }
}

@Preview(name = "Account Switcher Dual Light", showBackground = true)
@Preview(
    name = "Account Switcher Dual Dark",
    showBackground = true,
    uiMode = Configuration.UI_MODE_NIGHT_YES,
)
@Composable
private fun AccountSwitcherDualPreview() {
    DangoTheme(dynamicColor = false) {
        Surface(color = MaterialTheme.colorScheme.surfaceContainerLow) {
            AccountSwitcherSheetContent(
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
                onSwitchProvider = {},
                onConnectProvider = {},
                onSignOutProvider = {},
            )
        }
    }
}

@Preview(name = "Account Switcher Single Light", showBackground = true)
@Preview(
    name = "Account Switcher Single Dark",
    showBackground = true,
    uiMode = Configuration.UI_MODE_NIGHT_YES,
)
@Composable
private fun AccountSwitcherSinglePreview() {
    DangoTheme(dynamicColor = false) {
        Surface(color = MaterialTheme.colorScheme.surfaceContainerLow) {
            AccountSwitcherSheetContent(
                uiState = AuthUiState(
                    isLoadingSessions = false,
                    activeProvider = AuthProvider.ANILIST,
                    malAccount = null,
                    anilistAccount = ConnectedAccountUi(
                        provider = AuthProvider.ANILIST,
                        username = "MannyAL",
                        avatarUrl = null,
                        isExpired = false,
                    ),
                ),
                onSwitchProvider = {},
                onConnectProvider = {},
                onSignOutProvider = {},
            )
        }
    }
}
