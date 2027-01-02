package com.manny0730.dango.core.database

import androidx.room.Entity
import androidx.room.Index
import com.manny0730.dango.core.security.AuthProvider

@Entity(
    tableName = "media_link_map",
    primaryKeys = ["provider", "mediaTypeKind", "providerMediaId"],
    indices = [
        Index(value = ["mediaTypeKind", "mergeGroupId", "sequenceOrder"]),
    ],
)
data class MediaLinkMapEntity(
    val mergeGroupId: String,
    val provider: AuthProvider,
    val mediaTypeKind: MediaTypeKind = MediaTypeKind.ANIME,
    val providerMediaId: Long,
    val sequenceOrder: Int = 0,
    val episodeOffset: Int = 0,
    val episodeSpan: Int = 0,
    val isManualOverride: Boolean = false,
    val primaryDisplayProvider: AuthProvider? = null,
)
