package com.manny0730.dango.data.list

import com.manny0730.dango.data.auth.AniListMediaListOptionsDto
import com.manny0730.dango.data.auth.GraphQlErrorDto
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonObject

@Serializable
data class GraphQlVariablesRequest(
    val query: String,
    val variables: JsonObject,
)

@Serializable
data class AniListMediaListCollectionResponseDto(
    val data: AniListMediaListCollectionDataDto? = null,
    val errors: List<GraphQlErrorDto>? = null,
)

@Serializable
data class AniListMediaListCollectionDataDto(
    @SerialName("MediaListCollection")
    val mediaListCollection: AniListMediaListCollectionDto? = null,
)

@Serializable
data class AniListMediaListCollectionDto(
    val user: AniListCollectionUserDto? = null,
    val lists: List<AniListMediaListGroupDto> = emptyList(),
)

@Serializable
data class AniListCollectionUserDto(
    val mediaListOptions: AniListMediaListOptionsDto? = null,
)

@Serializable
data class AniListMediaListGroupDto(
    val name: String? = null,
    val status: String? = null,
    val isCustomList: Boolean = false,
    val entries: List<AniListMediaListEntryDto> = emptyList(),
)

@Serializable
data class AniListDateDto(
    val year: Int? = null,
    val month: Int? = null,
    val day: Int? = null,
)

@Serializable
data class AniListMediaListEntryDto(
    val id: Long,
    val status: String,
    val score: Double = 0.0,
    val progress: Int = 0,
    val progressVolumes: Int = 0,
    val updatedAt: Long = 0L,
    val startedAt: AniListDateDto? = null,
    val completedAt: AniListDateDto? = null,
    val media: AniListMediaDto,
)

@Serializable
data class AniListMediaDto(
    val id: Long,
    val idMal: Long? = null,
    val title: AniListTitleDto? = null,
    val episodes: Int? = null,
    val chapters: Int? = null,
    val volumes: Int? = null,
    val coverImage: AniListCoverImageDto? = null,
    val status: String? = null,
    val format: String? = null,
    val averageScore: Int? = null,
    val nextAiringEpisode: AniListNextAiringEpisodeDto? = null,
)

@Serializable
data class AniListNextAiringEpisodeDto(
    val episode: Int,
    val airingAt: Long,
    val timeUntilAiring: Long? = null,
)

@Serializable
data class AniListTitleDto(
    val romaji: String? = null,
    val english: String? = null,
    val native: String? = null,
)

@Serializable
data class AniListCoverImageDto(
    val large: String? = null,
)

@Serializable
data class AniListSaveEntryResponseDto(
    val data: AniListSaveEntryDataDto? = null,
    val errors: List<GraphQlErrorDto>? = null,
)

@Serializable
data class AniListSaveEntryDataDto(
    @SerialName("SaveMediaListEntry")
    val saveMediaListEntry: AniListSavedEntryDto? = null,
)

@Serializable
data class AniListSavedEntryDto(
    val id: Long,
    val status: String,
    val score: Double = 0.0,
    val progress: Int = 0,
    val progressVolumes: Int? = null,
    val updatedAt: Long = 0L,
    val startedAt: AniListDateDto? = null,
    val completedAt: AniListDateDto? = null,
)

@Serializable
data class AniListDeleteEntryResponseDto(
    val data: AniListDeleteEntryDataDto? = null,
    val errors: List<GraphQlErrorDto>? = null,
)

@Serializable
data class AniListDeleteEntryDataDto(
    @SerialName("DeleteMediaListEntry")
    val deleteMediaListEntry: AniListDeletedFlagDto? = null,
)

@Serializable
data class AniListDeletedFlagDto(
    val deleted: Boolean = false,
)
