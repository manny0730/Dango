package com.manny0730.dango.ui.auth

import android.content.res.Configuration
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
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
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.manny0730.dango.R
import com.manny0730.dango.core.security.AuthProvider
import com.manny0730.dango.ui.components.AuthErrorBanner
import com.manny0730.dango.ui.components.ProviderPill
import com.manny0730.dango.ui.components.providerContainerColor
import com.manny0730.dango.ui.components.providerOnContainerColor
import com.manny0730.dango.ui.theme.DangoTheme

@Composable
fun OnboardingScreen(
    uiState: AuthUiState,
    snackbarHostState: SnackbarHostState,
    onConnectProvider: (AuthProvider) -> Unit,
    onDismissError: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val scrollState = rememberScrollState()

    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = MaterialTheme.colorScheme.surface,
        contentWindowInsets = WindowInsets.safeDrawing,
        snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(scrollState)
                .padding(horizontal = 20.dp, vertical = 24.dp),
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                HanamiDangoEmblem()
                Text(
                    text = stringResource(R.string.onboarding_eyebrow),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary,
                )
                Text(
                    text = stringResource(R.string.onboarding_title),
                    style = MaterialTheme.typography.headlineLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = stringResource(R.string.onboarding_subtitle),
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )

                val errorState = uiState.authOperation as? AuthOperationState.Error
                AnimatedVisibility(visible = errorState != null) {
                    if (errorState != null) {
                        AuthErrorBanner(
                            error = errorState.error,
                            onRetry = onConnectProvider,
                            onDismiss = onDismissError,
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(28.dp))

            // Thumb-zone connect cards for one-handed reachability.
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                ProviderConnectCard(
                    provider = AuthProvider.MAL,
                    title = stringResource(R.string.onboarding_connect_mal),
                    subtitle = stringResource(R.string.onboarding_connect_mal_desc),
                    authOperation = uiState.authOperation,
                    enabled = !uiState.isAuthBusy,
                    onClick = { onConnectProvider(AuthProvider.MAL) },
                )

                ProviderConnectCard(
                    provider = AuthProvider.ANILIST,
                    title = stringResource(R.string.onboarding_connect_anilist),
                    subtitle = stringResource(R.string.onboarding_connect_anilist_desc),
                    authOperation = uiState.authOperation,
                    enabled = !uiState.isAuthBusy,
                    onClick = { onConnectProvider(AuthProvider.ANILIST) },
                )

                Spacer(modifier = Modifier.height(4.dp))

                Surface(
                    shape = MaterialTheme.shapes.medium,
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 12.dp)
                            .semantics(mergeDescendants = true) {},
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Lock,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.secondary,
                            modifier = Modifier.size(18.dp),
                        )
                        Text(
                            text = stringResource(R.string.onboarding_security_note),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun HanamiDangoEmblem(modifier: Modifier = Modifier) {
    Surface(
        modifier = modifier,
        shape = CircleShape,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .size(12.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primary),
            )
            Box(
                modifier = Modifier
                    .size(12.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.tertiaryContainer),
            )
            Box(
                modifier = Modifier
                    .size(12.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.secondary),
            )
        }
    }
}

@Composable
private fun ProviderConnectCard(
    provider: AuthProvider,
    title: String,
    subtitle: String,
    authOperation: AuthOperationState,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    val isThisProviderBusy = when (authOperation) {
        is AuthOperationState.AwaitingBrowser -> authOperation.provider == provider
        is AuthOperationState.Verifying -> authOperation.provider == provider ||
            authOperation.provider == null

        else -> false
    }

    val statusText = when {
        authOperation is AuthOperationState.AwaitingBrowser &&
            authOperation.provider == provider -> stringResource(R.string.onboarding_connecting)

        authOperation is AuthOperationState.Verifying &&
            (authOperation.provider == provider || authOperation.provider == null) ->
            stringResource(R.string.onboarding_verifying)

        else -> subtitle
    }

    Surface(
        onClick = onClick,
        enabled = enabled,
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surfaceContainer,
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 76.dp),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            // Nested corner radius: 20dp outer card - 12dp inset -> 8dp inner badge tile.
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(MaterialTheme.shapes.small)
                    .background(providerContainerColor(provider)),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = if (provider == AuthProvider.MAL) "M" else "AL",
                    style = MaterialTheme.typography.titleMedium,
                    color = providerOnContainerColor(provider),
                )
            }

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    ProviderPill(provider = provider, compact = true)
                    Text(
                        text = statusText,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            if (isThisProviderBusy) {
                CircularProgressIndicator(
                    modifier = Modifier.size(22.dp),
                    strokeWidth = 2.5.dp,
                )
            } else {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.ArrowForward,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Preview(name = "Onboarding Light", showBackground = true, showSystemUi = true)
@Preview(
    name = "Onboarding Dark",
    showBackground = true,
    showSystemUi = true,
    uiMode = Configuration.UI_MODE_NIGHT_YES,
)
@Composable
private fun OnboardingScreenPreview() {
    DangoTheme(dynamicColor = false) {
        OnboardingScreen(
            uiState = AuthUiState(isLoadingSessions = false),
            snackbarHostState = remember { SnackbarHostState() },
            onConnectProvider = {},
            onDismissError = {},
        )
    }
}

@Preview(name = "Onboarding Error Light", showBackground = true, showSystemUi = true)
@Preview(
    name = "Onboarding Error Dark",
    showBackground = true,
    showSystemUi = true,
    uiMode = Configuration.UI_MODE_NIGHT_YES,
)
@Composable
private fun OnboardingScreenErrorPreview() {
    DangoTheme(dynamicColor = false) {
        OnboardingScreen(
            uiState = AuthUiState(
                isLoadingSessions = false,
                authOperation = AuthOperationState.Error(
                    AuthErrorUi.Cancelled(AuthProvider.ANILIST),
                ),
            ),
            snackbarHostState = remember { SnackbarHostState() },
            onConnectProvider = {},
            onDismissError = {},
        )
    }
}
