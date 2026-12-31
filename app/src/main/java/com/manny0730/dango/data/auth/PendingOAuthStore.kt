package com.manny0730.dango.data.auth

import com.manny0730.dango.core.security.AuthProvider
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

data class PendingOAuthAttempt(
    val provider: AuthProvider,
    val state: String,
    val malCodeVerifier: String? = null,
    val createdAtEpochMillis: Long,
)

/**
 * In-memory-only holder for active OAuth state and MAL PKCE verifiers.
 * Never persisted to disk; cleared immediately once consumed or cancelled.
 */
class PendingOAuthStore {
    private val mutex = Mutex()

    @Volatile
    private var currentAttempt: PendingOAuthAttempt? = null

    val hasPendingAttempt: Boolean
        get() = currentAttempt != null

    suspend fun startAttempt(attempt: PendingOAuthAttempt) {
        mutex.withLock {
            currentAttempt = attempt
        }
    }

    suspend fun consumeAttempt(): PendingOAuthAttempt? = mutex.withLock {
        val attempt = currentAttempt
        currentAttempt = null
        attempt
    }

    suspend fun clearIfPending(): AuthProvider? = mutex.withLock {
        val provider = currentAttempt?.provider
        currentAttempt = null
        provider
    }
}
