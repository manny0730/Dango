package com.manny0730.dango.core.security

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.core.DataStoreFactory
import androidx.datastore.core.handlers.ReplaceFileCorruptionHandler
import androidx.datastore.dataStoreFile
import androidx.datastore.tink.AeadSerializer
import com.google.crypto.tink.Aead
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first

interface SessionStore {
    val sessions: Flow<StoredSessions>

    suspend fun currentSessions(): StoredSessions

    suspend fun saveMalSession(session: MalSession, makeActive: Boolean = true)

    suspend fun updateMalTokens(
        accessToken: String,
        refreshToken: String,
        expiresAtEpochMillis: Long,
    )

    suspend fun saveAniListSession(session: AniListSession, makeActive: Boolean = true)

    suspend fun updateAniListScoreFormat(scoreFormat: String)

    suspend fun setActiveProvider(provider: AuthProvider)

    suspend fun setMergedMode(enabled: Boolean)

    suspend fun clearSession(provider: AuthProvider)
}

class EncryptedSessionStore(
    context: Context,
    aead: Aead,
    ioScope: CoroutineScope,
) : SessionStore {

    private val dataStore: DataStore<StoredSessions> = DataStoreFactory.create(
        serializer = AeadSerializer(
            aead = aead,
            wrappedSerializer = SessionSerializer,
            associatedData = ASSOCIATED_DATA,
        ),
        corruptionHandler = ReplaceFileCorruptionHandler { StoredSessions() },
        scope = ioScope,
        produceFile = { context.applicationContext.dataStoreFile(DATASTORE_FILE_NAME) },
    )

    override val sessions: Flow<StoredSessions> = dataStore.data

    override suspend fun currentSessions(): StoredSessions = dataStore.data.first()

    override suspend fun saveMalSession(session: MalSession, makeActive: Boolean) {
        dataStore.updateData { current ->
            val nextActive = if (makeActive || current.resolvedActiveProvider == null) {
                AuthProvider.MAL
            } else {
                current.resolvedActiveProvider
            }
            current.copy(
                activeProvider = nextActive,
                malSession = session,
            )
        }
    }

    override suspend fun updateMalTokens(
        accessToken: String,
        refreshToken: String,
        expiresAtEpochMillis: Long,
    ) {
        dataStore.updateData { current ->
            val existing = current.malSession ?: return@updateData current
            current.copy(
                malSession = existing.copy(
                    accessToken = accessToken,
                    refreshToken = refreshToken,
                    expiresAtEpochMillis = expiresAtEpochMillis,
                ),
            )
        }
    }

    override suspend fun saveAniListSession(session: AniListSession, makeActive: Boolean) {
        dataStore.updateData { current ->
            val nextActive = if (makeActive || current.resolvedActiveProvider == null) {
                AuthProvider.ANILIST
            } else {
                current.resolvedActiveProvider
            }
            current.copy(
                activeProvider = nextActive,
                anilistSession = session,
            )
        }
    }

    override suspend fun updateAniListScoreFormat(scoreFormat: String) {
        dataStore.updateData { current ->
            val existing = current.anilistSession ?: return@updateData current
            if (existing.profile.scoreFormat == scoreFormat) return@updateData current
            current.copy(
                anilistSession = existing.copy(
                    profile = existing.profile.copy(scoreFormat = scoreFormat),
                ),
            )
        }
    }

    override suspend fun setActiveProvider(provider: AuthProvider) {
        dataStore.updateData { current ->
            if (!current.isConnected(provider)) return@updateData current
            current.copy(
                activeProvider = provider,
                isMergedMode = false,
            )
        }
    }

    override suspend fun setMergedMode(enabled: Boolean) {
        dataStore.updateData { current ->
            val nextMerged = enabled && current.hasBothSessions
            current.copy(isMergedMode = nextMerged)
        }
    }

    override suspend fun clearSession(provider: AuthProvider) {
        dataStore.updateData { current ->
            when (provider) {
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

    private companion object {
        const val DATASTORE_FILE_NAME = "dango_sessions.enc"
        val ASSOCIATED_DATA = "com.manny0730.dango.sessions.v1".encodeToByteArray()
    }
}
