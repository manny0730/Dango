package com.manny0730.dango.ui.auth

import android.content.res.Configuration
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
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
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.manny0730.dango.R
import com.manny0730.dango.core.security.AuthProvider
import com.manny0730.dango.ui.components.AuthErrorBanner
import com.manny0730.dango.ui.components.DangoProviderMark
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
        snackbarHost = {
            SnackbarHost(hostState = snackbarHostState) { data ->
                Snackbar(
                    snackbarData = data,
                    containerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                    contentColor = MaterialTheme.colorScheme.onSurface,
                    actionColor = MaterialTheme.colorScheme.primary,
                )
            }
        },
    ) { innerPadding ->
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
        ) {
            val minContentHeight = maxHeight
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = minContentHeight)
                    .verticalScroll(scrollState)
                    .padding(horizontal = 24.dp, vertical = 32.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.SpaceBetween,
            ) {
                Spacer(modifier = Modifier.height(12.dp))

                // Centered minimalist brand header with swappable Illustrator logo slot.
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Image(
                        painter = painterResource(R.drawable.ic_dango_logo),
                        contentDescription = stringResource(R.string.onboarding_logo_cd),
                        modifier = Modifier.size(width = 104.dp, height = 48.dp),
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = stringResource(R.string.app_name),
                        style = MaterialTheme.typography.headlineLarge,
                        color = MaterialTheme.colorScheme.onSurface,
                        textAlign = TextAlign.Center,
                    )
                    Text(
                        text = stringResource(R.string.onboarding_tagline),
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                    )
                }

                Spacer(modifier = Modifier.height(32.dp))

                // Error banner (only when an error actually occurs) + two clean sign-in buttons.
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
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

                    ProviderSignInButton(
                        provider = AuthProvider.MAL,
                        label = stringResource(R.string.onboarding_connect_mal),
                        authOperation = uiState.authOperation,
                        enabled = !uiState.isAuthBusy,
                        onClick = { onConnectProvider(AuthProvider.MAL) },
                    )

                    ProviderSignInButton(
                        provider = AuthProvider.ANILIST,
                        label = stringResource(R.string.onboarding_connect_anilist),
                        authOperation = uiState.authOperation,
                        enabled = !uiState.isAuthBusy,
                        onClick = { onConnectProvider(AuthProvider.ANILIST) },
                    )
                }
            }
        }
    }
}

@Composable
private fun ProviderSignInButton(
    provider: AuthProvider,
    label: String,
    authOperation: AuthOperationState,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    val isBusy = when (authOperation) {
        is AuthOperationState.AwaitingBrowser -> authOperation.provider == provider
        is AuthOperationState.Verifying -> authOperation.provider == provider ||
            authOperation.provider == null

        else -> false
    }

    Surface(
        onClick = onClick,
        enabled = enabled,
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surfaceContainer,
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 60.dp),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 18.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            DangoProviderMark(
                provider = provider,
                width = 42.dp,
                height = 32.dp,
            )

            Text(
                text = label,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.weight(1f),
            )

            if (isBusy) {
                CircularProgressIndicator(
                    modifier = Modifier.size(20.dp),
                    strokeWidth = 2.dp,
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
@Preview(
    name = "Onboarding Landscape",
    showBackground = true,
    widthDp = 800,
    heightDp = 360,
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
