package com.manny0730.dango.data.list

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
data class MalAnimeListResponseDto(
    val data: List<MalAnimeListItemDto> = emptyList(),
    val paging: MalPagingDto? = null,
)

@Serializable
data class MalAnimeListItemDto(
    val node: MalAnimeNodeDto,
    @SerialName("list_status") val listStatus: MalListStatusDto,
)

@Serializable
data class MalAnimeNodeDto(
    val id: Long,
    val title: String,
    @SerialName("main_picture") val mainPicture: MalPictureDto? = null,
    @SerialName("alternative_titles") val alternativeTitles: MalAlternativeTitlesDto? = null,
    @SerialName("num_episodes") val numEpisodes: Int = 0,
    val mean: Double? = null,
    @SerialName("media_type") val mediaType: String? = null,
    val status: String? = null,
)

@Serializable
data class MalMangaListResponseDto(
    val data: List<MalMangaListItemDto> = emptyList(),
    val paging: MalPagingDto? = null,
)

@Serializable
data class MalMangaListItemDto(
    val node: MalMangaNodeDto,
    @SerialName("list_status") val listStatus: MalMangaListStatusDto,
)

@Serializable
data class MalMangaNodeDto(
    val id: Long,
    val title: String,
    @SerialName("main_picture") val mainPicture: MalPictureDto? = null,
    @SerialName("alternative_titles") val alternativeTitles: MalAlternativeTitlesDto? = null,
    @SerialName("num_chapters") val numChapters: Int = 0,
    @SerialName("num_volumes") val numVolumes: Int = 0,
    val mean: Double? = null,
    @SerialName("media_type") val mediaType: String? = null,
    val status: String? = null,
)

@Serializable
data class MalPictureDto(
    val medium: String? = null,
    val large: String? = null,
)

@Serializable
data class MalAlternativeTitlesDto(
    val en: String? = null,
    val ja: String? = null,
)

@Serializable
data class MalListStatusDto(
    val status: String,
    val score: Int = 0,
    // MAL v2 GET /users/@me/animelist and PATCH response JSON return `num_episodes_watched`,
    // whereas PATCH form-encoded requests send `num_watched_episodes`.
    @SerialName("num_episodes_watched") val numEpisodesWatched: Int = 0,
    @SerialName("is_rewatching") val isRewatching: Boolean = false,
    @SerialName("updated_at") val updatedAt: String? = null,
    @SerialName("start_date") val startDate: String? = null,
    @SerialName("finish_date") val finishDate: String? = null,
)

@Serializable
data class MalMangaListStatusDto(
    val status: String,
    val score: Int = 0,
    @SerialName("num_volumes_read") val numVolumesRead: Int = 0,
    @SerialName("num_chapters_read") val numChaptersRead: Int = 0,
    @SerialName("is_rereading") val isRereading: Boolean = false,
    @SerialName("updated_at") val updatedAt: String? = null,
    @SerialName("start_date") val startDate: String? = null,
    @SerialName("finish_date") val finishDate: String? = null,
)

@Serializable
data class MalPagingDto(
    val previous: String? = null,
    val next: String? = null,
)
