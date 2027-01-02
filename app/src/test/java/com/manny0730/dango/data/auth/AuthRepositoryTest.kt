package com.manny0730.dango.data.auth

import com.manny0730.dango.core.network.RateLimitException
import com.manny0730.dango.core.security.AniListSession
import com.manny0730.dango.core.security.AuthProvider
import com.manny0730.dango.core.security.MalSession
import com.manny0730.dango.core.security.OAuthRandomGenerator
import com.manny0730.dango.core.security.PkcePair
import com.manny0730.dango.core.security.SessionStore
import com.manny0730.dango.core.security.StoredSessions
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class AuthRepositoryTest {

    private val testDispatcher = StandardTestDispatcher()

    @Test
    fun malAuthFlow_exchangesCodePersistsSessionAndClearsPendingVerifier() = runTest(testDispatcher) {
        val store = FakeSessionStore()
        val malAuthApi = FakeMalAuthApi()
        val malUserApi = FakeMalUserApi()
        val repository = createRepository(store, malAuthApi, malUserApi)

        val prepared = repository.prepareAuth(AuthProvider.MAL)
        assertTrue(prepared is PrepareAuthResult.Ready)
        assertTrue(repository.hasPendingBrowserAuth)

        val outcome = repository.handleCallbackUri(
            "dango://auth/mal?code=code_abc&state=fixed_state",
        )

        assertEquals(AuthCallbackOutcome.Connected(AuthProvider.MAL, "MannyMal"), outcome)
        assertFalse(repository.hasPendingBrowserAuth)
        assertEquals("v".repeat(64), malAuthApi.lastVerifierUsed)
        assertEquals("Bearer mal_access_1", malUserApi.lastAuthorizationHeader)

        val stored = store.currentSessions()
        assertEquals(AuthProvider.MAL, stored.activeProvider)
        assertEquals("mal_access_1", stored.malSession?.accessToken)
        assertEquals("mal_refresh_1", stored.malSession?.refreshToken)
        assertEquals("MannyMal", stored.malSession?.profile?.username)
        assertNull(stored.anilistSession)
    }

    @Test
    fun malAuthFlow_rejectsStateMismatchAndClearsVerifierWithoutTokenCall() = runTest(testDispatcher) {
        val store = FakeSessionStore()
        val malAuthApi = FakeMalAuthApi()
        val repository = createRepository(store, malAuthApi)

        repository.prepareAuth(AuthProvider.MAL)
        val outcome = repository.handleCallbackUri(
            "dango://auth/mal?code=code_abc&state=wrong_state",
        )

        assertEquals(AuthCallbackOutcome.StateMismatch(AuthProvider.MAL), outcome)
        assertFalse(repository.hasPendingBrowserAuth)
        assertNull(malAuthApi.lastVerifierUsed)
        assertFalse(store.currentSessions().hasAnySession)
    }

    @Test
    fun callbackWithoutPendingAttempt_returnsSessionExpired() = runTest(testDispatcher) {
        val store = FakeSessionStore()
        val malAuthApi = FakeMalAuthApi()
        val repository = createRepository(store, malAuthApi)

        val malOutcome = repository.handleCallbackUri(
            "dango://auth/mal?code=stale_code&state=fixed_state",
        )
        val aniListOutcome = repository.handleCallbackUri(
            "dango://auth/anilist#access_token=stale_jwt&expires_in=3600",
        )

        assertEquals(AuthCallbackOutcome.SessionExpired(AuthProvider.MAL), malOutcome)
        assertEquals(AuthCallbackOutcome.SessionExpired(AuthProvider.ANILIST), aniListOutcome)
        assertNull(malAuthApi.lastVerifierUsed)
        assertFalse(store.currentSessions().hasAnySession)
    }

    @Test
    fun aniListAuthFlow_parsesFragmentTokenAndKeepsMalSessionIsolated() = runTest(testDispatcher) {
        val store = FakeSessionStore()
        val aniListApi = FakeAniListApi()
        val repository = createRepository(store = store, aniListApi = aniListApi)

        repository.prepareAuth(AuthProvider.MAL)
        repository.handleCallbackUri("dango://auth/mal?code=c1&state=fixed_state")

        repository.prepareAuth(AuthProvider.ANILIST)
        val outcome = repository.handleCallbackUri(
            "dango://auth/anilist#access_token=al_jwt_42&token_type=Bearer&expires_in=31536000",
        )

        assertEquals(AuthCallbackOutcome.Connected(AuthProvider.ANILIST, "MannyAL"), outcome)
        assertEquals("Bearer al_jwt_42", aniListApi.lastAuthorizationHeader)

        val stored = store.currentSessions()
        assertEquals(AuthProvider.ANILIST, stored.activeProvider)
        assertEquals("mal_access_1", stored.malSession?.accessToken)
        assertEquals("al_jwt_42", stored.anilistSession?.accessToken)
        assertEquals("POINT_10_DECIMAL", stored.anilistSession?.profile?.scoreFormat)
    }

    @Test
    fun aniListRateLimit_surfacesTypedRetryAfterSeconds() = runTest(testDispatcher) {
        val store = FakeSessionStore()
        val aniListApi = FakeAniListApi(throwRateLimitSeconds = 18)
        val repository = createRepository(store = store, aniListApi = aniListApi)

        repository.prepareAuth(AuthProvider.ANILIST)
        val outcome = repository.handleCallbackUri(
            "dango://auth/anilist#access_token=al_jwt_42&expires_in=3600",
        )

        assertEquals(AuthCallbackOutcome.RateLimited(AuthProvider.ANILIST, 18), outcome)
        assertNull(store.currentSessions().anilistSession)
    }

    @Test
    fun browserCancellation_clearsPendingAttemptSoLaterReplayFails() = runTest(testDispatcher) {
        val store = FakeSessionStore()
        val repository = createRepository(store = store)

        repository.prepareAuth(AuthProvider.MAL)
        assertEquals(AuthProvider.MAL, repository.onBrowserAuthCancelled())
        assertFalse(repository.hasPendingBrowserAuth)

        val replayOutcome = repository.handleCallbackUri(
            "dango://auth/mal?code=late_code&state=fixed_state",
        )
        assertEquals(AuthCallbackOutcome.SessionExpired(AuthProvider.MAL), replayOutcome)
    }

    @Test
    fun signOut_wipesOnlyTargetProviderAndFallsBackCleanly() = runTest(testDispatcher) {
        val store = FakeSessionStore()
        val wipedProviders = mutableListOf<AuthProvider>()
        val repository = createRepository(
            store = store,
            onProviderSignedOut = { wipedProviders.add(it) },
        )

        repository.prepareAuth(AuthProvider.MAL)
        repository.handleCallbackUri("dango://auth/mal?code=c1&state=fixed_state")
        repository.prepareAuth(AuthProvider.ANILIST)
        repository.handleCallbackUri("dango://auth/anilist#access_token=al_jwt&expires_in=3600")
        repository.setMergedMode(true)

        assertTrue(store.currentSessions().effectiveMergedMode)

        repository.signOut(AuthProvider.MAL)
        val afterMalSignOut = store.currentSessions()
        assertNull(afterMalSignOut.malSession)
        assertEquals("al_jwt", afterMalSignOut.anilistSession?.accessToken)
        assertEquals(AuthProvider.ANILIST, afterMalSignOut.activeProvider)
        assertFalse(afterMalSignOut.effectiveMergedMode)
        assertEquals(listOf(AuthProvider.MAL), wipedProviders)

        repository.signOut(AuthProvider.ANILIST)
        val afterBothSignOut = store.currentSessions()
        assertNull(afterBothSignOut.malSession)
        assertNull(afterBothSignOut.anilistSession)
        assertNull(afterBothSignOut.activeProvider)
        assertEquals(listOf(AuthProvider.MAL, AuthProvider.ANILIST), wipedProviders)
    }

    @Test
    fun mergedMode_requiresBothSessionsAndDisablesWhenSwitchingSingleProvider() = runTest(testDispatcher) {
        val store = FakeSessionStore()
        val repository = createRepository(store = store)

        repository.prepareAuth(AuthProvider.MAL)
        repository.handleCallbackUri("dango://auth/mal?code=c1&state=fixed_state")

        // Cannot enable merged mode with only one account connected.
        repository.setMergedMode(true)
        assertFalse(store.currentSessions().effectiveMergedMode)

        repository.prepareAuth(AuthProvider.ANILIST)
        repository.handleCallbackUri("dango://auth/anilist#access_token=al_jwt&expires_in=3600")

        repository.setMergedMode(true)
        assertTrue(store.currentSessions().effectiveMergedMode)

        repository.switchActiveProvider(AuthProvider.MAL)
        assertFalse(store.currentSessions().effectiveMergedMode)
        assertEquals(AuthProvider.MAL, store.currentSessions().activeProvider)
    }

    @Test
    fun refreshMalToken_rotatesBothAccessAndRefreshTokens() = runTest(testDispatcher) {
        var now = 1_000_000L
        val store = FakeSessionStore()
        val malAuthApi = FakeMalAuthApi()
        val repository = createRepository(
            store = store,
            malAuthApi = malAuthApi,
            clockMillis = { now },
        )

        repository.prepareAuth(AuthProvider.MAL)
        repository.handleCallbackUri("dango://auth/mal?code=c1&state=fixed_state")

        // Advance past expiration to trigger token refresh.
        now += 7_200_000L
        val refreshed = repository.refreshMalTokenIfNeeded()

        assertTrue(refreshed.isSuccess)
        val storedMal = store.currentSessions().malSession
        assertEquals("mal_access_refreshed", storedMal?.accessToken)
        assertEquals("mal_refresh_refreshed", storedMal?.refreshToken)
    }

    private fun createRepository(
        store: FakeSessionStore,
        malAuthApi: FakeMalAuthApi = FakeMalAuthApi(),
        malUserApi: FakeMalUserApi = FakeMalUserApi(),
        aniListApi: FakeAniListApi = FakeAniListApi(),
        onProviderSignedOut: suspend (AuthProvider) -> Unit = {},
        clockMillis: () -> Long = { 1_000_000L },
    ): AuthRepository = AuthRepository(
        sessionStore = store,
        malAuthApi = malAuthApi,
        malUserApi = malUserApi,
        aniListApi = aniListApi,
        pendingOAuthStore = PendingOAuthStore(),
        randomGenerator = object : OAuthRandomGenerator {
            override fun generateMalPkce(): PkcePair = PkcePair(
                codeVerifier = "v".repeat(64),
                codeChallenge = "v".repeat(64),
            )

            override fun generateState(): String = "fixed_state"
        },
        malClientId = "mal_client_test",
        aniListClientId = "9999",
        onProviderSignedOut = onProviderSignedOut,
        clockMillis = clockMillis,
        ioDispatcher = testDispatcher,
    )

    private class FakeSessionStore : SessionStore {
        private val state = MutableStateFlow(StoredSessions())
        override val sessions: Flow<StoredSessions> = state

        override suspend fun currentSessions(): StoredSessions = state.value

        override suspend fun saveMalSession(session: MalSession, makeActive: Boolean) {
            val current = state.value
            val nextActive = if (makeActive || current.resolvedActiveProvider == null) {
                AuthProvider.MAL
            } else {
                current.resolvedActiveProvider
            }
            state.value = current.copy(activeProvider = nextActive, malSession = session)
        }

        override suspend fun updateMalTokens(
            accessToken: String,
            refreshToken: String,
            expiresAtEpochMillis: Long,
        ) {
            val current = state.value
            val existing = current.malSession ?: return
            state.value = current.copy(
                malSession = existing.copy(
                    accessToken = accessToken,
                    refreshToken = refreshToken,
                    expiresAtEpochMillis = expiresAtEpochMillis,
                ),
            )
        }

        override suspend fun saveAniListSession(session: AniListSession, makeActive: Boolean) {
            val current = state.value
            val nextActive = if (makeActive || current.resolvedActiveProvider == null) {
                AuthProvider.ANILIST
            } else {
                current.resolvedActiveProvider
            }
            state.value = current.copy(activeProvider = nextActive, anilistSession = session)
        }

        override suspend fun updateAniListScoreFormat(scoreFormat: String) {
            val current = state.value
            val existing = current.anilistSession ?: return
            state.value = current.copy(
                anilistSession = existing.copy(
                    profile = existing.profile.copy(scoreFormat = scoreFormat),
                ),
            )
        }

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

    private class FakeMalAuthApi : MalAuthApi {
        var lastVerifierUsed: String? = null

        override suspend fun exchangeAuthorizationCode(
            clientId: String,
            grantType: String,
            code: String,
            codeVerifier: String,
            redirectUri: String,
        ): MalTokenResponseDto {
            lastVerifierUsed = codeVerifier
            return MalTokenResponseDto(
                tokenType = "Bearer",
                expiresIn = 3600L,
                accessToken = "mal_access_1",
                refreshToken = "mal_refresh_1",
            )
        }

        override suspend fun refreshAccessToken(
            clientId: String,
            grantType: String,
            refreshToken: String,
        ): MalTokenResponseDto = MalTokenResponseDto(
            tokenType = "Bearer",
            expiresIn = 3600L,
            accessToken = "mal_access_refreshed",
            refreshToken = "mal_refresh_refreshed",
        )
    }

    private class FakeMalUserApi : MalUserApi {
        var lastAuthorizationHeader: String? = null

        override suspend fun getCurrentUser(
            authorization: String,
            fields: String,
        ): MalUserDto {
            lastAuthorizationHeader = authorization
            return MalUserDto(
                id = 101L,
                name = "MannyMal",
                picture = "https://cdn.myanimelist.net/images/useravatars/101.jpg",
            )
        }
    }

    private class FakeAniListApi(
        private val throwRateLimitSeconds: Int? = null,
    ) : AniListApi {
        var lastAuthorizationHeader: String? = null

        override suspend fun queryViewer(
            authorization: String,
            request: GraphQlRequest,
        ): AniListViewerResponseDto {
            lastAuthorizationHeader = authorization
            if (throwRateLimitSeconds != null) {
                throw RateLimitException(throwRateLimitSeconds)
            }
            return AniListViewerResponseDto(
                data = AniListViewerDataDto(
                    viewer = AniListViewerDto(
                        id = 202L,
                        name = "MannyAL",
                        avatar = AniListAvatarDto(large = "https://s4.anilist.co/user/202.png"),
                        mediaListOptions = AniListMediaListOptionsDto(scoreFormat = "POINT_10_DECIMAL"),
                    ),
                ),
            )
        }
    }
}
