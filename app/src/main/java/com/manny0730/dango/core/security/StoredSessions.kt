package com.manny0730.dango.core.security

import kotlinx.serialization.Serializable

@Serializable
data class UserProfile(
    val id: Long,
    val username: String,
    val avatarUrl: String? = null,
    val scoreFormat: String? = null,
)

@Serializable
data class MalSession(
    val accessToken: String,
    val refreshToken: String,
    val expiresAtEpochMillis: Long,
    val profile: UserProfile,
)

@Serializable
data class AniListSession(
    val accessToken: String,
    val expiresAtEpochMillis: Long,
    val profile: UserProfile,
)

@Serializable
data class StoredSessions(
    val activeProvider: AuthProvider? = null,
    val malSession: MalSession? = null,
    val anilistSession: AniListSession? = null,
    val isMergedMode: Boolean = false,
) {
    val hasAnySession: Boolean
        get() = malSession != null || anilistSession != null

    val hasBothSessions: Boolean
        get() = malSession != null && anilistSession != null

    val effectiveMergedMode: Boolean
        get() = isMergedMode && hasBothSessions

    val resolvedActiveProvider: AuthProvider?
        get() = when {
            activeProvider == AuthProvider.MAL && malSession != null -> AuthProvider.MAL
            activeProvider == AuthProvider.ANILIST && anilistSession != null -> AuthProvider.ANILIST
            malSession != null -> AuthProvider.MAL
            anilistSession != null -> AuthProvider.ANILIST
            else -> null
        }

    fun isConnected(provider: AuthProvider): Boolean = when (provider) {
        AuthProvider.MAL -> malSession != null
        AuthProvider.ANILIST -> anilistSession != null
    }
}
