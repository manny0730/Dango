package com.manny0730.dango.ui.auth

import androidx.compose.runtime.Immutable
import com.manny0730.dango.core.security.AuthProvider
import com.manny0730.dango.data.list.WatchlistMode

@Immutable
data class ConnectedAccountUi(
    val provider: AuthProvider,
    val username: String,
    val avatarUrl: String?,
    val isExpired: Boolean,
)

@Immutable
sealed interface AuthErrorUi {
    val retryProvider: AuthProvider?

    @Immutable
    data class Cancelled(override val retryProvider: AuthProvider) : AuthErrorUi

    @Immutable
    data class SessionExpired(override val retryProvider: AuthProvider?) : AuthErrorUi

    @Immutable
    data class StateMismatch(override val retryProvider: AuthProvider) : AuthErrorUi

    @Immutable
    data class MissingClientId(override val retryProvider: AuthProvider) : AuthErrorUi

    @Immutable
    data class NoBrowser(override val retryProvider: AuthProvider) : AuthErrorUi

    @Immutable
    data class RateLimited(
        override val retryProvider: AuthProvider,
        val retryAfterSeconds: Int,
    ) : AuthErrorUi

    @Immutable
    data class Generic(override val retryProvider: AuthProvider?) : AuthErrorUi
}

@Immutable
sealed interface AuthOperationState {
    @Immutable
    data object Idle : AuthOperationState

    @Immutable
    data class AwaitingBrowser(val provider: AuthProvider) : AuthOperationState

    @Immutable
    data class Verifying(val provider: AuthProvider?) : AuthOperationState

    @Immutable
    data class Error(val error: AuthErrorUi) : AuthOperationState
}

@Immutable
data class AuthUiState(
    val isLoadingSessions: Boolean = true,
    val activeProvider: AuthProvider? = null,
    val isMergedMode: Boolean = false,
    val malAccount: ConnectedAccountUi? = null,
    val anilistAccount: ConnectedAccountUi? = null,
    val authOperation: AuthOperationState = AuthOperationState.Idle,
    val isAccountSwitcherVisible: Boolean = false,
) {
    val isAuthenticated: Boolean
        get() = activeProvider != null && activeAccount != null

    val canUseMergedMode: Boolean
        get() = malAccount != null && anilistAccount != null

    val effectiveMergedMode: Boolean
        get() = isMergedMode && canUseMergedMode

    val watchlistMode: WatchlistMode?
        get() = when {
            effectiveMergedMode -> WatchlistMode.MERGED
            activeProvider == AuthProvider.MAL -> WatchlistMode.MAL_ONLY
            activeProvider == AuthProvider.ANILIST -> WatchlistMode.ANILIST_ONLY
            else -> null
        }

    val activeAccount: ConnectedAccountUi?
        get() = when (activeProvider) {
            AuthProvider.MAL -> malAccount
            AuthProvider.ANILIST -> anilistAccount
            null -> null
        }

    val isAuthBusy: Boolean
        get() = authOperation is AuthOperationState.AwaitingBrowser ||
            authOperation is AuthOperationState.Verifying

    fun accountFor(provider: AuthProvider): ConnectedAccountUi? = when (provider) {
        AuthProvider.MAL -> malAccount
        AuthProvider.ANILIST -> anilistAccount
    }
}

sealed interface AuthSnackbarMessage {
    data class Connected(val provider: AuthProvider, val username: String) : AuthSnackbarMessage
    data class SwitchedProvider(val provider: AuthProvider) : AuthSnackbarMessage
    data class MergedModeChanged(val enabled: Boolean) : AuthSnackbarMessage
    data class SignedOut(val provider: AuthProvider) : AuthSnackbarMessage
}

sealed interface AuthEffect {
    data class LaunchCustomTab(
        val provider: AuthProvider,
        val authorizeUrl: String,
    ) : AuthEffect

    data class ShowSnackbar(
        val message: AuthSnackbarMessage,
    ) : AuthEffect
}
