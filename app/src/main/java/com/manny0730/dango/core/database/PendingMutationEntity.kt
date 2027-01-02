package com.manny0730.dango.core.database

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import com.manny0730.dango.core.security.AuthProvider
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Entity(
    tableName = "pending_mutations",
    indices = [
        Index(value = ["provider", "mediaTypeKind", "providerMediaId"], unique = true),
    ],
)
data class PendingMutationEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0L,
    val provider: AuthProvider,
    val mediaTypeKind: MediaTypeKind = MediaTypeKind.ANIME,
    val providerMediaId: Long,
    val payloadJson: String,
    val retryCount: Int = 0,
    val lastError: String? = null,
    val createdAt: Long,
    val nextRetryAfterMillis: Long = 0L,
)

@Serializable
enum class DatePatchMode {
    UNCHANGED,
    SET,
    CLEAR,
}

@Serializable
sealed interface PendingMutationPayload {
    @Serializable
    @SerialName("upsert")
    data class UpsertEntry(
        val userStatus: UnifiedWatchStatus,
        val progress: Int,
        val progressVolumes: Int = 0,
        val scoreNormalized10: Double,
        val scoreRaw: Double,
        val isRewatching: Boolean,
        val startedAtIso: String? = null,
        val startedAtMode: DatePatchMode = DatePatchMode.UNCHANGED,
        val completedAtIso: String? = null,
        val completedAtMode: DatePatchMode = DatePatchMode.UNCHANGED,
    ) : PendingMutationPayload

    @Serializable
    @SerialName("delete")
    data class DeleteEntry(
        val providerListEntryId: Long? = null,
    ) : PendingMutationPayload
}
