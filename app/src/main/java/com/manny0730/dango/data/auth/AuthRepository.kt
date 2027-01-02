package com.manny0730.dango.data.auth

import com.manny0730.dango.core.network.RateLimitException
import com.manny0730.dango.core.security.AniListSession
import com.manny0730.dango.core.security.AuthProvider
import com.manny0730.dango.core.security.MalSession
import com.manny0730.dango.core.security.OAuthRandomGenerator
import com.manny0730.dango.core.security.PkceGenerator
import com.manny0730.dango.core.security.SessionStore
import com.manny0730.dango.core.security.StoredSessions
import com.manny0730.dango.core.security.UserProfile
import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import retrofit2.HttpException

class MissingMalSessionException : IllegalStateException("No active MAL session.")

sealed interface PrepareAuthResult {
    data class Ready(
        val provider: AuthProvider,
        val authorizeUrl: String,
    ) : PrepareAuthResult

    data class MissingClientId(
        val provider: AuthProvider,
    ) : PrepareAuthResult
}

sealed interface AuthCallbackOutcome {
    data class Connected(
        val provider: AuthProvider,
        val username: String,
    ) : AuthCallbackOutcome

    data class SessionExpired(
        val provider: AuthProvider?,
    ) : AuthCallbackOutcome

    data class StateMismatch(
        val provider: AuthProvider,
    ) : AuthCallbackOutcome

    data class CancelledByProvider(
        val provider: AuthProvider,
    ) : AuthCallbackOutcome

    data class RateLimited(
        val provider: AuthProvider,
        val retryAfterSeconds: Int,
    ) : AuthCallbackOutcome

    data class Failed(
        val provider: AuthProvider?,
    ) : AuthCallbackOutcome
}

class AuthRepository(
    private val sessionStore: SessionStore,
    private val malAuthApi: MalAuthApi,
    private val malUserApi: MalUserApi,
    private val aniListApi: AniListApi,
    private val pendingOAuthStore: PendingOAuthStore,
    private val randomGenerator: OAuthRandomGenerator = PkceGenerator,
    private val malClientId: String,
    private val aniListClientId: String,
    private val onProviderSignedOut: suspend (AuthProvider) -> Unit = {},
    private val clockMillis: () -> Long = System::currentTimeMillis,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) {
    private val malRefreshMutex = Mutex()

    val sessions: Flow<StoredSessions> = sessionStore.sessions

    val hasPendingBrowserAuth: Boolean
        get() = pendingOAuthStore.hasPendingAttempt

    suspend fun prepareAuth(provider: AuthProvider): PrepareAuthResult = when (provider) {
        AuthProvider.MAL -> {
            if (malClientId.isBlank()) {
                PrepareAuthResult.MissingClientId(AuthProvider.MAL)
            } else {
                val pkce = randomGenerator.generateMalPkce()
                val state = randomGenerator.generateState()
                pendingOAuthStore.startAttempt(
                    PendingOAuthAttempt(
                        provider = AuthProvider.MAL,
                        state = state,
                        malCodeVerifier = pkce.codeVerifier,
                        createdAtEpochMillis = clockMillis(),
                    ),
                )
                PrepareAuthResult.Ready(
                    provider = AuthProvider.MAL,
                    authorizeUrl = OAuthUriCodec.buildMalAuthorizeUrl(
                        clientId = malClientId,
                        pkce = pkce,
                        state = state,
                    ),
                )
            }
        }

        AuthProvider.ANILIST -> {
            if (aniListClientId.isBlank()) {
                PrepareAuthResult.MissingClientId(AuthProvider.ANILIST)
            } else {
                val state = randomGenerator.generateState()
                pendingOAuthStore.startAttempt(
                    PendingOAuthAttempt(
                        provider = AuthProvider.ANILIST,
                        state = state,
                        malCodeVerifier = null,
                        createdAtEpochMillis = clockMillis(),
                    ),
                )
                PrepareAuthResult.Ready(
                    provider = AuthProvider.ANILIST,
                    authorizeUrl = OAuthUriCodec.buildAniListAuthorizeUrl(
                        clientId = aniListClientId,
                        state = state,
                    ),
                )
            }
        }
    }

    suspend fun handleCallbackUri(uriString: String): AuthCallbackOutcome = withContext(ioDispatcher) {
        val parsed = OAuthUriCodec.parseCallback(uriString)
        // Atomically consume and clear in-memory state + PKCE code_verifier immediately.
        val pending = pendingOAuthStore.consumeAttempt()

        if (parsed is ParsedOAuthCallback.ProviderError) {
            return@withContext if (parsed.error.equals("access_denied", ignoreCase = true)) {
                AuthCallbackOutcome.CancelledByProvider(parsed.provider)
            } else {
                AuthCallbackOutcome.Failed(parsed.provider)
            }
        }

        if (parsed is ParsedOAuthCallback.Invalid) {
            return@withContext AuthCallbackOutcome.Failed(parsed.provider)
        }

        if (pending == null || clockMillis() - pending.createdAtEpochMillis > ATTEMPT_TTL_MILLIS) {
            return@withContext AuthCallbackOutcome.SessionExpired(parsed.provider)
        }

        when (parsed) {
            is ParsedOAuthCallback.MalSuccess -> completeMalAuth(parsed, pending)
            is ParsedOAuthCallback.AniListSuccess -> completeAniListAuth(parsed, pending)
            is ParsedOAuthCallback.ProviderError,
            is ParsedOAuthCallback.Invalid,
            -> AuthCallbackOutcome.Failed(parsed.provider)
        }
    }

    suspend fun refreshMalTokenIfNeeded(force: Boolean = false): Result<MalSession> =
        withContext(ioDispatcher) {
            malRefreshMutex.withLock {
                val current = sessionStore.currentSessions().malSession
                    ?: return@withLock Result.failure(IllegalStateException("No MAL session stored."))

                val now = clockMillis()
                if (!force && current.expiresAtEpochMillis - now > TOKEN_REFRESH_BUFFER_MILLIS) {
                    return@withLock Result.success(current)
                }

                if (malClientId.isBlank()) {
                    return@withLock Result.failure(IllegalStateException("MAL Client ID missing."))
                }

                try {
                    val refreshed = malAuthApi.refreshAccessToken(
                        clientId = malClientId,
                        refreshToken = current.refreshToken,
                    )
                    val expiresAt = clockMillis() + (refreshed.expiresIn * 1000L)
                    sessionStore.updateMalTokens(
                        accessToken = refreshed.accessToken,
                        refreshToken = refreshed.refreshToken,
                        expiresAtEpochMillis = expiresAt,
                    )
                    Result.success(
                        current.copy(
                            accessToken = refreshed.accessToken,
                            refreshToken = refreshed.refreshToken,
                            expiresAtEpochMillis = expiresAt,
                        ),
                    )
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (exception: Exception) {
                    Result.failure(exception)
                }
            }
        }

    suspend fun <T> withMalAuthRetry(
        block: suspend (authorization: String) -> T,
    ): T {
        val session = refreshMalTokenIfNeeded(force = false).getOrNull()
            ?: sessionStore.currentSessions().malSession
            ?: throw MissingMalSessionException()

        return try {
            block("Bearer ${session.accessToken}")
        } catch (http: HttpException) {
            if (http.code() != 401) throw http
            val refreshed = refreshMalTokenIfNeeded(force = true)
                .getOrElse { throw http }
            block("Bearer ${refreshed.accessToken}")
        }
    }

    suspend fun onBrowserAuthCancelled(): AuthProvider? = pendingOAuthStore.clearIfPending()

    suspend fun switchActiveProvider(provider: AuthProvider) {
        withContext(ioDispatcher) {
            sessionStore.setActiveProvider(provider)
        }
    }

    suspend fun setMergedMode(enabled: Boolean) {
        withContext(ioDispatcher) {
            sessionStore.setMergedMode(enabled)
        }
    }

    suspend fun signOut(provider: AuthProvider) {
        withContext(ioDispatcher) {
            sessionStore.clearSession(provider)
            onProviderSignedOut(provider)
        }
    }

    private suspend fun completeMalAuth(
        parsed: ParsedOAuthCallback.MalSuccess,
        pending: PendingOAuthAttempt,
    ): AuthCallbackOutcome {
        if (pending.provider != AuthProvider.MAL) {
            return AuthCallbackOutcome.StateMismatch(AuthProvider.MAL)
        }
        if (!PkceGenerator.constantTimeEquals(pending.state, parsed.state)) {
            return AuthCallbackOutcome.StateMismatch(AuthProvider.MAL)
        }
        val verifier = pending.malCodeVerifier
            ?: return AuthCallbackOutcome.SessionExpired(AuthProvider.MAL)

        return try {
            val token = malAuthApi.exchangeAuthorizationCode(
                clientId = malClientId,
                code = parsed.code,
                codeVerifier = verifier,
            )
            val user = malUserApi.getCurrentUser(
                authorization = "Bearer ${token.accessToken}",
            )
            val expiresAt = clockMillis() + (token.expiresIn * 1000L)
            sessionStore.saveMalSession(
                session = MalSession(
                    accessToken = token.accessToken,
                    refreshToken = token.refreshToken,
                    expiresAtEpochMillis = expiresAt,
                    profile = UserProfile(
                        id = user.id,
                        username = user.name,
                        avatarUrl = user.picture,
                    ),
                ),
                makeActive = true,
            )
            AuthCallbackOutcome.Connected(
                provider = AuthProvider.MAL,
                username = user.name,
            )
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (exception: HttpException) {
            AuthCallbackOutcome.Failed(AuthProvider.MAL)
        } catch (exception: IOException) {
            AuthCallbackOutcome.Failed(AuthProvider.MAL)
        } catch (exception: Exception) {
            AuthCallbackOutcome.Failed(AuthProvider.MAL)
        }
    }

    private suspend fun completeAniListAuth(
        parsed: ParsedOAuthCallback.AniListSuccess,
        pending: PendingOAuthAttempt,
    ): AuthCallbackOutcome {
        if (pending.provider != AuthProvider.ANILIST) {
            return AuthCallbackOutcome.StateMismatch(AuthProvider.ANILIST)
        }
        // AniList implicit grant may omit echoing state in the fragment; validate whenever returned.
        if (parsed.state != null && !PkceGenerator.constantTimeEquals(pending.state, parsed.state)) {
            return AuthCallbackOutcome.StateMismatch(AuthProvider.ANILIST)
        }

        return try {
            val response = aniListApi.queryViewer(
                authorization = "Bearer ${parsed.accessToken}",
            )
            val viewer = response.data?.viewer
            if (viewer == null || !response.errors.isNullOrEmpty()) {
                return AuthCallbackOutcome.Failed(AuthProvider.ANILIST)
            }

            val expiresAt = clockMillis() + (parsed.expiresInSeconds * 1000L)
            sessionStore.saveAniListSession(
                session = AniListSession(
                    accessToken = parsed.accessToken,
                    expiresAtEpochMillis = expiresAt,
                    profile = UserProfile(
                        id = viewer.id,
                        username = viewer.name,
                        avatarUrl = viewer.avatar?.large,
                        scoreFormat = viewer.mediaListOptions?.scoreFormat,
                    ),
                ),
                makeActive = true,
            )
            AuthCallbackOutcome.Connected(
                provider = AuthProvider.ANILIST,
                username = viewer.name,
            )
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (rateLimited: RateLimitException) {
            AuthCallbackOutcome.RateLimited(
                provider = AuthProvider.ANILIST,
                retryAfterSeconds = rateLimited.retryAfterSeconds,
            )
        } catch (exception: HttpException) {
            AuthCallbackOutcome.Failed(AuthProvider.ANILIST)
        } catch (exception: IOException) {
            AuthCallbackOutcome.Failed(AuthProvider.ANILIST)
        } catch (exception: Exception) {
            AuthCallbackOutcome.Failed(AuthProvider.ANILIST)
        }
    }

    private companion object {
        const val ATTEMPT_TTL_MILLIS = 15L * 60L * 1000L
        const val TOKEN_REFRESH_BUFFER_MILLIS = 5L * 60L * 1000L
    }
}
