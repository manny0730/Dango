package com.manny0730.dango.ui.auth

import com.manny0730.dango.core.security.AniListSession
import com.manny0730.dango.core.security.AuthProvider
import com.manny0730.dango.core.security.MalSession
import com.manny0730.dango.core.security.SessionStore
import com.manny0730.dango.core.security.StoredSessions
import com.manny0730.dango.core.security.UserProfile
import com.manny0730.dango.data.auth.AniListApi
import com.manny0730.dango.data.auth.AniListViewerResponseDto
import com.manny0730.dango.data.auth.AuthRepository
import com.manny0730.dango.data.auth.GraphQlRequest
import com.manny0730.dango.data.auth.MalAuthApi
import com.manny0730.dango.data.auth.MalTokenResponseDto
import com.manny0730.dango.data.auth.MalUserApi
import com.manny0730.dango.data.auth.MalUserDto
import com.manny0730.dango.data.auth.PendingOAuthStore
import com.manny0730.dango.data.list.WatchlistMode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class AuthViewModelTest {

    private val testDispatcher = StandardTestDispatcher()

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun switchProviderFromMergedMode_immediatelyDisablesMergedAndPersistsAtomically() = runTest(testDispatcher) {
        val store = FakeSessionStore(initialDualMergedSessions())
        val repository = createAuthRepository(store)
        val viewModel = AuthViewModel(
            authRepository = repository,
            clockMillis = { 1_000_000L },
        )
        advanceUntilIdle()

        viewModel.onOpenAccountSwitcher()
        assertTrue(viewModel.uiState.value.isAccountSwitcherVisible)
        assertTrue(viewModel.uiState.value.effectiveMergedMode)
        assertEquals(WatchlistMode.MERGED, viewModel.uiState.value.watchlistMode)

        // Tap MAL row while Merged Mode is active.
        viewModel.onSwitchProvider(AuthProvider.MAL)

        // UI state flips synchronously on the same frame without waiting for IO.
        assertFalse(viewModel.uiState.value.isAccountSwitcherVisible)
        assertFalse(viewModel.uiState.value.isMergedMode)
        assertFalse(viewModel.uiState.value.effectiveMergedMode)
        assertEquals(AuthProvider.MAL, viewModel.uiState.value.activeProvider)
        assertEquals(WatchlistMode.MAL_ONLY, viewModel.uiState.value.watchlistMode)

        advanceUntilIdle()

        // Persisted session atomically stores both activeProvider and isMergedMode = false.
        val persisted = store.currentSessions()
        assertEquals(AuthProvider.MAL, persisted.activeProvider)
        assertFalse(persisted.isMergedMode)
        assertFalse(persisted.effectiveMergedMode)

        // A fresh ViewModel instance (simulating app restart) restores MAL-only single mode.
        val restartedViewModel = AuthViewModel(
            authRepository = repository,
            clockMillis = { 1_000_000L },
        )
        advanceUntilIdle()
        assertFalse(restartedViewModel.uiState.value.effectiveMergedMode)
        assertEquals(AuthProvider.MAL, restartedViewModel.uiState.value.activeProvider)
        assertEquals(WatchlistMode.MAL_ONLY, restartedViewModel.uiState.value.watchlistMode)
    }

    @Test
    fun switchToAniListFromMergedMode_turnsOffMergedAndActivatesAniList() = runTest(testDispatcher) {
        val store = FakeSessionStore(initialDualMergedSessions())
        val repository = createAuthRepository(store)
        val viewModel = AuthViewModel(
            authRepository = repository,
            clockMillis = { 1_000_000L },
        )
        advanceUntilIdle()

        assertEquals(WatchlistMode.MERGED, viewModel.uiState.value.watchlistMode)

        viewModel.onSwitchProvider(AuthProvider.ANILIST)
        assertFalse(viewModel.uiState.value.isMergedMode)
        assertEquals(AuthProvider.ANILIST, viewModel.uiState.value.activeProvider)
        assertEquals(WatchlistMode.ANILIST_ONLY, viewModel.uiState.value.watchlistMode)

        advanceUntilIdle()

        val persisted = store.currentSessions()
        assertEquals(AuthProvider.ANILIST, persisted.activeProvider)
        assertFalse(persisted.isMergedMode)

        // Re-enabling Merged works in 1 tap as well.
        viewModel.onToggleMergedMode(true)
        assertTrue(viewModel.uiState.value.effectiveMergedMode)
        advanceUntilIdle()
        assertTrue(store.currentSessions().effectiveMergedMode)
    }

    private fun initialDualMergedSessions(): StoredSessions = StoredSessions(
        activeProvider = AuthProvider.MAL,
        isMergedMode = true,
        malSession = MalSession(
            accessToken = "mal_token",
            refreshToken = "mal_refresh",
            expiresAtEpochMillis = 9_999_999_999L,
            profile = UserProfile(id = 1L, username = "manny0730"),
        ),
        anilistSession = AniListSession(
            accessToken = "al_token",
            expiresAtEpochMillis = 9_999_999_999L,
            profile = UserProfile(id = 2L, username = "manny0730", scoreFormat = "POINT_10_DECIMAL"),
        ),
    )

    private fun createAuthRepository(store: SessionStore): AuthRepository = AuthRepository(
        sessionStore = store,
        malAuthApi = object : MalAuthApi {
            override suspend fun exchangeAuthorizationCode(
                clientId: String,
                grantType: String,
                code: String,
                codeVerifier: String,
                redirectUri: String,
            ): MalTokenResponseDto = error("Unused in test")

            override suspend fun refreshAccessToken(
                clientId: String,
                grantType: String,
                refreshToken: String,
            ): MalTokenResponseDto = error("Unused in test")
        },
        malUserApi = object : MalUserApi {
            override suspend fun getCurrentUser(authorization: String, fields: String): MalUserDto =
                error("Unused in test")
        },
        aniListApi = object : AniListApi {
            override suspend fun queryViewer(
                authorization: String,
                request: GraphQlRequest,
            ): AniListViewerResponseDto = error("Unused in test")
        },
        pendingOAuthStore = PendingOAuthStore(),
        malClientId = "test_mal_client",
        aniListClientId = "test_al_client",
        ioDispatcher = testDispatcher,
    )

    private class FakeSessionStore(initial: StoredSessions) : SessionStore {
        private val state = MutableStateFlow(initial)
        override val sessions: Flow<StoredSessions> = state

        override suspend fun currentSessions(): StoredSessions = state.value

        override suspend fun saveMalSession(session: MalSession, makeActive: Boolean) {
            state.value = state.value.copy(
                activeProvider = if (makeActive) AuthProvider.MAL else state.value.resolvedActiveProvider,
                malSession = session,
            )
        }

        override suspend fun updateMalTokens(
            accessToken: String,
            refreshToken: String,
            expiresAtEpochMillis: Long,
        ) = Unit

        override suspend fun saveAniListSession(session: AniListSession, makeActive: Boolean) {
            state.value = state.value.copy(
                activeProvider = if (makeActive) AuthProvider.ANILIST else state.value.resolvedActiveProvider,
                anilistSession = session,
            )
        }

        override suspend fun updateAniListScoreFormat(scoreFormat: String) = Unit

        override suspend fun setActiveProvider(provider: AuthProvider) {
            val current = state.value
            if (current.isConnected(provider)) {
                state.value = current.copy(activeProvider = provider, isMergedMode = false)
            }
        }

        override suspend fun setMergedMode(enabled: Boolean) {
            val current = state.value
            state.value = current.copy(isMergedMode = enabled && current.hasBothSessions)
        }

        override suspend fun clearSession(provider: AuthProvider) {
            val current = state.value
            state.value = when (provider) {
                AuthProvider.MAL -> current.copy(
                    malSession = null,
                    activeProvider = if (current.anilistSession != null) AuthProvider.ANILIST else null,
                    isMergedMode = false,
                )

                AuthProvider.ANILIST -> current.copy(
                    anilistSession = null,
                    activeProvider = if (current.malSession != null) AuthProvider.MAL else null,
                    isMergedMode = false,
                )
            }
        }
    }
}
