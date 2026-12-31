package com.manny0730.dango.core.security

import androidx.datastore.core.CorruptionException
import androidx.datastore.core.Serializer
import java.io.InputStream
import java.io.OutputStream
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json

internal object SessionSerializer : Serializer<StoredSessions> {
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    override val defaultValue: StoredSessions = StoredSessions()

    override suspend fun readFrom(input: InputStream): StoredSessions {
        val raw = input.readBytes()
        if (raw.isEmpty()) return defaultValue
        return try {
            json.decodeFromString(StoredSessions.serializer(), raw.decodeToString())
        } catch (exception: SerializationException) {
            throw CorruptionException("Unable to deserialize stored auth sessions.", exception)
        } catch (exception: IllegalArgumentException) {
            throw CorruptionException("Malformed stored auth session payload.", exception)
        }
    }

    override suspend fun writeTo(t: StoredSessions, output: OutputStream) {
        val encoded = json.encodeToString(StoredSessions.serializer(), t)
        output.write(encoded.encodeToByteArray())
    }
}
