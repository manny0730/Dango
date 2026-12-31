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
import com.manny0730.dango.ui.shell.DangoAppShell
import com.manny0730.dango.ui.theme.DangoTheme

class MainActivity : ComponentActivity() {

    private val authViewModel: AuthViewModel by viewModels {
        val container = (application as DangoApplication).appContainer
        AuthViewModel.factory(container.authRepository)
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
    onCustomTabLaunchResult: (AuthProvider, Boolean) -> Unit,
) {
    val uiState by authViewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    val context = LocalContext.current
    val toolbarColor by rememberUpdatedState(MaterialTheme.colorScheme.surface.toArgb())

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

                        is AuthSnackbarMessage.SignedOut -> context.getString(
                            R.string.account_switcher_signed_out_snackbar,
                            providerLabel(context, msg.provider),
                        )
                    }
                    snackbarHostState.showSnackbar(message)
                }
            }
        }
    }

    when {
        uiState.isLoadingSessions -> SessionBootstrapSkeleton()

        uiState.isAuthenticated -> DangoAppShell(
            uiState = uiState,
            snackbarHostState = snackbarHostState,
            onOpenAccountSwitcher = authViewModel::onOpenAccountSwitcher,
            onDismissAccountSwitcher = authViewModel::onDismissAccountSwitcher,
            onSwitchProvider = authViewModel::onSwitchProvider,
            onConnectProvider = authViewModel::onConnectProvider,
            onSignOutProvider = authViewModel::onSignOutProvider,
            onDismissError = authViewModel::onDismissError,
        )

        else -> OnboardingScreen(
            uiState = uiState,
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
