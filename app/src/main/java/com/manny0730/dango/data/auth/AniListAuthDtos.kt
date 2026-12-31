package com.manny0730.dango.data.auth

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
data class GraphQlRequest(
    val query: String,
)

@Serializable
data class AniListViewerResponseDto(
    val data: AniListViewerDataDto? = null,
    val errors: List<GraphQlErrorDto>? = null,
)

@Serializable
data class AniListViewerDataDto(
    @SerialName("Viewer") val viewer: AniListViewerDto? = null,
)

@Serializable
data class AniListViewerDto(
    val id: Long,
    val name: String,
    val avatar: AniListAvatarDto? = null,
    val mediaListOptions: AniListMediaListOptionsDto? = null,
)

@Serializable
data class AniListAvatarDto(
    val large: String? = null,
)

@Serializable
data class AniListMediaListOptionsDto(
    val scoreFormat: String? = null,
)

@Serializable
data class GraphQlErrorDto(
    val message: String? = null,
    val status: Int? = null,
)
