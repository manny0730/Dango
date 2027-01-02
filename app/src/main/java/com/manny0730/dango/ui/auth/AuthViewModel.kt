package com.manny0730.dango.ui.auth

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.manny0730.dango.core.security.AuthProvider
import com.manny0730.dango.core.security.StoredSessions
import com.manny0730.dango.data.auth.AuthCallbackOutcome
import com.manny0730.dango.data.auth.AuthRepository
import com.manny0730.dango.data.auth.PrepareAuthResult
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

class AuthViewModel(
    private val authRepository: AuthRepository,
    private val clockMillis: () -> Long = System::currentTimeMillis,
) : ViewModel() {

    private val _uiState = MutableStateFlow(AuthUiState())
    val uiState: StateFlow<AuthUiState> = _uiState.asStateFlow()

    private val _effects = MutableSharedFlow<AuthEffect>(extraBufferCapacity = 4)
    val effects: SharedFlow<AuthEffect> = _effects.asSharedFlow()

    val isAwaitingBrowserReturn: Boolean
        get() = _uiState.value.authOperation is AuthOperationState.AwaitingBrowser &&
            authRepository.hasPendingBrowserAuth

    init {
        viewModelScope.launch {
            authRepository.sessions.collect { sessions ->
                applySessions(sessions)
            }
        }
    }

    fun onConnectProvider(provider: AuthProvider) {
        if (_uiState.value.isAuthBusy) return
        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isAccountSwitcherVisible = false,
                    authOperation = AuthOperationState.AwaitingBrowser(provider),
                )
            }
            when (val result = authRepository.prepareAuth(provider)) {
                is PrepareAuthResult.Ready -> {
                    _effects.emit(
                        AuthEffect.LaunchCustomTab(
                            provider = provider,
                            authorizeUrl = result.authorizeUrl,
                        ),
                    )
                }

                is PrepareAuthResult.MissingClientId -> {
                    _uiState.update {
                        it.copy(
                            authOperation = AuthOperationState.Error(
                                AuthErrorUi.MissingClientId(provider),
                            ),
                        )
                    }
                }
            }
        }
    }

    fun onBrowserLaunchFailed(provider: AuthProvider) {
        viewModelScope.launch {
            authRepository.onBrowserAuthCancelled()
            _uiState.update {
                it.copy(
                    authOperation = AuthOperationState.Error(
                        AuthErrorUi.NoBrowser(provider),
                    ),
                )
            }
        }
    }

    /**
     * Marks the active OAuth transition as verifying synchronously before launching the
     * network exchange coroutine, eliminating races with Activity onResume cancel checks.
     */
    fun onAuthCallbackReceived(uriString: String) {
        val awaitingProvider = (_uiState.value.authOperation as? AuthOperationState.AwaitingBrowser)
            ?.provider
        _uiState.update {
            it.copy(
                isAccountSwitcherVisible = false,
                authOperation = AuthOperationState.Verifying(awaitingProvider),
            )
        }

        viewModelScope.launch {
            when (val outcome = authRepository.handleCallbackUri(uriString)) {
                is AuthCallbackOutcome.Connected -> {
                    _uiState.update { it.copy(authOperation = AuthOperationState.Idle) }
                    _effects.emit(
                        AuthEffect.ShowSnackbar(
                            AuthSnackbarMessage.Connected(
                                provider = outcome.provider,
                                username = outcome.username,
                            ),
                        ),
                    )
                }

                is AuthCallbackOutcome.SessionExpired -> {
                    _uiState.update {
                        it.copy(
                            authOperation = AuthOperationState.Error(
                                AuthErrorUi.SessionExpired(outcome.provider),
                            ),
                        )
                    }
                }

                is AuthCallbackOutcome.StateMismatch -> {
                    _uiState.update {
                        it.copy(
                            authOperation = AuthOperationState.Error(
                                AuthErrorUi.StateMismatch(outcome.provider),
                            ),
                        )
                    }
                }

                is AuthCallbackOutcome.CancelledByProvider -> {
                    _uiState.update {
                        it.copy(
                            authOperation = AuthOperationState.Error(
                                AuthErrorUi.Cancelled(outcome.provider),
                            ),
                        )
                    }
                }

                is AuthCallbackOutcome.RateLimited -> {
                    _uiState.update {
                        it.copy(
                            authOperation = AuthOperationState.Error(
                                AuthErrorUi.RateLimited(
                                    retryProvider = outcome.provider,
                                    retryAfterSeconds = outcome.retryAfterSeconds,
                                ),
                            ),
                        )
                    }
                }

                is AuthCallbackOutcome.Failed -> {
                    _uiState.update {
                        it.copy(
                            authOperation = AuthOperationState.Error(
                                AuthErrorUi.Generic(outcome.provider),
                            ),
                        )
                    }
                }
            }
        }
    }

    fun onActivityResumedWithoutCallback() {
        val currentOperation = _uiState.value.authOperation
        if (currentOperation !is AuthOperationState.AwaitingBrowser) return

        viewModelScope.launch {
            val cancelledProvider = authRepository.onBrowserAuthCancelled()
            if (cancelledProvider != null) {
                _uiState.update {
                    it.copy(
                        authOperation = AuthOperationState.Error(
                            AuthErrorUi.Cancelled(cancelledProvider),
                        ),
                    )
                }
            }
        }
    }

    fun onSwitchProvider(provider: AuthProvider) {
        val state = _uiState.value
        if (state.accountFor(provider) == null) return
        val wasAlreadySingleActive = !state.effectiveMergedMode && state.activeProvider == provider

        if (wasAlreadySingleActive) {
            _uiState.update { it.copy(isAccountSwitcherVisible = false) }
            return
        }

        // Optimistically update UI state so the top-right Dango indicator switches on the same
        // frame while EncryptedSessionStore atomically persists activeProvider + isMergedMode=false.
        _uiState.update {
            it.copy(
                activeProvider = provider,
                isMergedMode = false,
                isAccountSwitcherVisible = false,
            )
        }

        viewModelScope.launch {
            authRepository.switchActiveProvider(provider)
            _effects.emit(
                AuthEffect.ShowSnackbar(AuthSnackbarMessage.SwitchedProvider(provider)),
            )
        }
    }

    fun onToggleMergedMode(enabled: Boolean) {
        val state = _uiState.value
        if (!state.canUseMergedMode) return
        if (state.effectiveMergedMode == enabled) return

        _uiState.update { it.copy(isMergedMode = enabled) }

        viewModelScope.launch {
            authRepository.setMergedMode(enabled)
            _effects.emit(
                AuthEffect.ShowSnackbar(AuthSnackbarMessage.MergedModeChanged(enabled)),
            )
        }
    }

    fun onSignOutProvider(provider: AuthProvider) {
        viewModelScope.launch {
            authRepository.signOut(provider)
            val hasRemainingAccount = _uiState.value.isAuthenticated
            _uiState.update {
                it.copy(
                    isAccountSwitcherVisible = if (hasRemainingAccount) {
                        it.isAccountSwitcherVisible
                    } else {
                        false
                    },
                )
            }
            _effects.emit(
                AuthEffect.ShowSnackbar(AuthSnackbarMessage.SignedOut(provider)),
            )
        }
    }

    fun onOpenAccountSwitcher() {
        _uiState.update { it.copy(isAccountSwitcherVisible = true) }
    }

    fun onDismissAccountSwitcher() {
        _uiState.update { it.copy(isAccountSwitcherVisible = false) }
    }

    fun onDismissError() {
        _uiState.update { state ->
            if (state.authOperation is AuthOperationState.Error) {
                state.copy(authOperation = AuthOperationState.Idle)
            } else {
                state
            }
        }
    }

    private fun applySessions(sessions: StoredSessions) {
        val now = clockMillis()
        val malUi = sessions.malSession?.let { session ->
            ConnectedAccountUi(
                provider = AuthProvider.MAL,
                username = session.profile.username,
                avatarUrl = session.profile.avatarUrl,
                isExpired = session.expiresAtEpochMillis <= now,
            )
        }
        val anilistUi = sessions.anilistSession?.let { session ->
            ConnectedAccountUi(
                provider = AuthProvider.ANILIST,
                username = session.profile.username,
                avatarUrl = session.profile.avatarUrl,
                isExpired = session.expiresAtEpochMillis <= now,
            )
        }
        val active = sessions.resolvedActiveProvider
        _uiState.update { current ->
            current.copy(
                isLoadingSessions = false,
                activeProvider = active,
                isMergedMode = sessions.effectiveMergedMode,
                malAccount = malUi,
                anilistAccount = anilistUi,
                isAccountSwitcherVisible = if (active == null) {
                    false
                } else {
                    current.isAccountSwitcherVisible
                },
            )
        }
    }

    companion object {
        fun factory(authRepository: AuthRepository): ViewModelProvider.Factory =
            object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : ViewModel> create(modelClass: Class<T>): T {
                    return AuthViewModel(authRepository) as T
                }
            }
    }
}
