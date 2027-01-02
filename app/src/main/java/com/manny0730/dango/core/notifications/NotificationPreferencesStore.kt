package com.manny0730.dango.core.notifications

import android.content.Context
import androidx.datastore.core.CorruptionException
import androidx.datastore.core.DataStore
import androidx.datastore.core.DataStoreFactory
import androidx.datastore.core.Serializer
import androidx.datastore.core.handlers.ReplaceFileCorruptionHandler
import androidx.datastore.dataStoreFile
import com.manny0730.dango.core.network.NetworkFactory
import java.io.InputStream
import java.io.OutputStream
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException

@Serializable
data class NotificationPreferences(
    val episodeNotificationsEnabled: Boolean = false,
    /** Map of `"$mediaKey:$episode"` -> epoch second when notification was posted. */
    val notifiedEpisodes: Map<String, Long> = emptyMap(),
)

interface NotificationPreferencesStore {
    val preferences: Flow<NotificationPreferences>

    suspend fun current(): NotificationPreferences

    suspend fun setEpisodeNotificationsEnabled(enabled: Boolean)

    suspend fun markNotifiedAndPrune(
        mediaKey: String,
        episode: Int,
        nowEpochSec: Long,
    )

    suspend fun pruneExpired(nowEpochSec: Long)
}

private object NotificationPreferencesSerializer : Serializer<NotificationPreferences> {
    override val defaultValue: NotificationPreferences = NotificationPreferences()

    override suspend fun readFrom(input: InputStream): NotificationPreferences {
        val text = input.readBytes().decodeToString()
        if (text.isBlank()) return defaultValue
        return try {
            NetworkFactory.sharedJson.decodeFromString(NotificationPreferences.serializer(), text)
        } catch (e: SerializationException) {
            throw CorruptionException("Unable to read notification preferences.", e)
        }
    }

    override suspend fun writeTo(t: NotificationPreferences, output: OutputStream) {
        val encoded = NetworkFactory.sharedJson.encodeToString(NotificationPreferences.serializer(), t)
        output.write(encoded.encodeToByteArray())
    }
}

/**
 * Lightweight unencrypted DataStore dedicated solely to episode notification preferences and
 * 7-day deduplication history, kept strictly separate from Tink-encrypted OAuth sessions.
 */
class DataStoreNotificationPreferencesStore(
    context: Context,
    ioScope: CoroutineScope,
) : NotificationPreferencesStore {

    private val dataStore: DataStore<NotificationPreferences> = DataStoreFactory.create(
        serializer = NotificationPreferencesSerializer,
        corruptionHandler = ReplaceFileCorruptionHandler { NotificationPreferences() },
        scope = ioScope,
        produceFile = { context.applicationContext.dataStoreFile(DATASTORE_FILE_NAME) },
    )

    override val preferences: Flow<NotificationPreferences> = dataStore.data

    override suspend fun current(): NotificationPreferences = dataStore.data.first()

    override suspend fun setEpisodeNotificationsEnabled(enabled: Boolean) {
        dataStore.updateData { current ->
            current.copy(episodeNotificationsEnabled = enabled)
        }
    }

    override suspend fun markNotifiedAndPrune(
        mediaKey: String,
        episode: Int,
        nowEpochSec: Long,
    ) {
        dataStore.updateData { current ->
            val pruned = EpisodeNotificationEvaluator.pruneExpiredNotified(
                notified = current.notifiedEpisodes,
                nowEpochSec = nowEpochSec,
            ).toMutableMap()
            pruned[EpisodeNotificationEvaluator.dedupKey(mediaKey, episode)] = nowEpochSec
            current.copy(notifiedEpisodes = pruned)
        }
    }

    override suspend fun pruneExpired(nowEpochSec: Long) {
        dataStore.updateData { current ->
            val pruned = EpisodeNotificationEvaluator.pruneExpiredNotified(
                notified = current.notifiedEpisodes,
                nowEpochSec = nowEpochSec,
            )
            if (pruned.size == current.notifiedEpisodes.size) {
                current
            } else {
                current.copy(notifiedEpisodes = pruned)
            }
        }
    }

    private companion object {
        const val DATASTORE_FILE_NAME = "dango_notifications.json"
    }
}
