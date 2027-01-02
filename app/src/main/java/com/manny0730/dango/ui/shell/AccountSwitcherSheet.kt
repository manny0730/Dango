package com.manny0730.dango.ui.shell

import android.content.res.Configuration
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsBottomHeight
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Logout
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.manny0730.dango.R
import com.manny0730.dango.core.security.AuthProvider
import com.manny0730.dango.ui.auth.AuthUiState
import com.manny0730.dango.ui.auth.ConnectedAccountUi
import com.manny0730.dango.ui.components.DangoProviderMark
import com.manny0730.dango.ui.components.providerDisplayName
import com.manny0730.dango.ui.theme.DangoTheme

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AccountSwitcherSheet(
    uiState: AuthUiState,
    onDismiss: () -> Unit,
    onSwitchProvider: (AuthProvider) -> Unit,
    onToggleMergedMode: (Boolean) -> Unit,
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
            onToggleMergedMode = { enabled ->
                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                onToggleMergedMode(enabled)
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
    onToggleMergedMode: (Boolean) -> Unit,
    onConnectProvider: (AuthProvider) -> Unit,
    onSignOutProvider: (AuthProvider) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp)
            .padding(bottom = 20.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text(
            text = stringResource(R.string.account_switcher_title),
            style = MaterialTheme.typography.headlineSmall,
            color = MaterialTheme.colorScheme.onSurface,
        )

        if (uiState.canUseMergedMode) {
            MergedModeRow(
                enabled = uiState.effectiveMergedMode,
                isBusy = uiState.isAuthBusy,
                onToggle = onToggleMergedMode,
            )
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        }

        ProviderAccountRow(
            provider = AuthProvider.MAL,
            account = uiState.malAccount,
            isSelected = !uiState.effectiveMergedMode && uiState.activeProvider == AuthProvider.MAL,
            isBusy = uiState.isAuthBusy,
            onSelect = { onSwitchProvider(AuthProvider.MAL) },
            onConnect = { onConnectProvider(AuthProvider.MAL) },
            onSignOut = { onSignOutProvider(AuthProvider.MAL) },
        )

        ProviderAccountRow(
            provider = AuthProvider.ANILIST,
            account = uiState.anilistAccount,
            isSelected = !uiState.effectiveMergedMode && uiState.activeProvider == AuthProvider.ANILIST,
            isBusy = uiState.isAuthBusy,
            onSelect = { onSwitchProvider(AuthProvider.ANILIST) },
            onConnect = { onConnectProvider(AuthProvider.ANILIST) },
            onSignOut = { onSignOutProvider(AuthProvider.ANILIST) },
        )
    }
}

@Composable
internal fun MergedModeRow(
    enabled: Boolean,
    isBusy: Boolean,
    onToggle: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        onClick = { onToggle(!enabled) },
        enabled = !isBusy,
        shape = MaterialTheme.shapes.medium,
        color = if (enabled) {
            MaterialTheme.colorScheme.surfaceContainerHigh
        } else {
            MaterialTheme.colorScheme.surfaceContainer
        },
        border = if (enabled) {
            BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary)
        } else {
            null
        },
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Image(
                painter = painterResource(R.drawable.ic_dango_merged),
                contentDescription = null,
                modifier = Modifier.size(width = 44.dp, height = 20.dp),
            )
            Text(
                text = stringResource(R.string.mode_merged),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                softWrap = false,
                modifier = Modifier.weight(1f),
            )
            Switch(
                checked = enabled,
                onCheckedChange = onToggle,
                enabled = !isBusy,
            )
        }
    }
}

@Composable
internal fun ProviderAccountRow(
    provider: AuthProvider,
    account: ConnectedAccountUi?,
    isSelected: Boolean,
    isBusy: Boolean,
    onSelect: () -> Unit,
    onConnect: () -> Unit,
    onSignOut: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val containerColor = if (isSelected) {
        MaterialTheme.colorScheme.surfaceContainerHigh
    } else {
        MaterialTheme.colorScheme.surfaceContainer
    }
    val border = if (isSelected) {
        BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary)
    } else {
        null
    }

    Surface(
        onClick = { if (account != null) onSelect() else onConnect() },
        enabled = !isBusy,
        shape = MaterialTheme.shapes.medium,
        color = containerColor,
        border = border,
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 14.dp, end = 6.dp, top = 4.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            DangoProviderMark(
                provider = provider,
                width = 38.dp,
                height = 28.dp,
            )

            when {
                account == null -> {
                    Text(
                        text = providerDisplayName(provider),
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    FilledTonalButton(
                        onClick = onConnect,
                        enabled = !isBusy,
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                        modifier = Modifier.padding(end = 6.dp),
                    ) {
                        Text(
                            text = stringResource(R.string.account_switcher_connect_action),
                            maxLines = 1,
                            softWrap = false,
                        )
                    }
                }

                account.isExpired -> {
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(1.dp),
                    ) {
                        Text(
                            text = account.username,
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = stringResource(R.string.account_switcher_expired_label),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.error,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    FilledTonalButton(
                        onClick = onConnect,
                        enabled = !isBusy,
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                    ) {
                        Text(
                            text = stringResource(R.string.account_switcher_reconnect_action),
                            maxLines = 1,
                            softWrap = false,
                        )
                    }
                    IconButton(
                        onClick = onSignOut,
                        enabled = !isBusy,
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.Logout,
                            contentDescription = stringResource(
                                R.string.account_switcher_sign_out_cd,
                                providerDisplayName(provider),
                            ),
                            tint = MaterialTheme.colorScheme.error,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }

                else -> {
                    Row(
                        modifier = Modifier.weight(1f),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Text(
                            text = account.username,
                            style = MaterialTheme.typography.titleMedium,
                            color = if (isSelected) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.onSurface
                            },
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false),
                        )
                        if (isSelected) {
                            Icon(
                                imageVector = Icons.Rounded.Check,
                                contentDescription = stringResource(R.string.account_switcher_active_cd),
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    }

                    TextButton(
                        onClick = onSignOut,
                        enabled = !isBusy,
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                        colors = ButtonDefaults.textButtonColors(
                            contentColor = MaterialTheme.colorScheme.error,
                        ),
                        modifier = Modifier.heightIn(min = 48.dp),
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.Logout,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = stringResource(R.string.account_switcher_sign_out_action),
                            style = MaterialTheme.typography.labelLarge,
                            maxLines = 1,
                            softWrap = false,
                        )
                    }
                }
            }
        }
    }
}

@Preview(name = "Accounts Dual Merged Light", showBackground = true)
@Preview(
    name = "Accounts Dual Merged Dark",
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
                onSwitchProvider = {},
                onToggleMergedMode = {},
                onConnectProvider = {},
                onSignOutProvider = {},
            )
        }
    }
}
