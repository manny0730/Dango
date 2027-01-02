package com.manny0730.dango.data.catalog

import com.manny0730.dango.data.list.MalAlternativeTitlesDto
import com.manny0730.dango.data.list.MalListStatusDto
import com.manny0730.dango.data.list.MalMangaListStatusDto
import com.manny0730.dango.data.list.MalPagingDto
import com.manny0730.dango.data.list.MalPictureDto
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
data class MalAnimeSearchResponseDto(
    val data: List<MalAnimeSearchItemDto> = emptyList(),
    val paging: MalPagingDto? = null,
)

@Serializable
data class MalAnimeSearchItemDto(
    val node: MalAnimeCatalogNodeDto,
)

@Serializable
data class MalRankingDto(
    val rank: Int? = null,
)

@Serializable
data class MalAnimeRankingResponseDto(
    val data: List<MalAnimeRankingItemDto> = emptyList(),
    val paging: MalPagingDto? = null,
)

@Serializable
data class MalAnimeRankingItemDto(
    val node: MalAnimeCatalogNodeDto,
    val ranking: MalRankingDto? = null,
)

@Serializable
data class MalMangaRankingResponseDto(
    val data: List<MalMangaRankingItemDto> = emptyList(),
    val paging: MalPagingDto? = null,
)

@Serializable
data class MalMangaRankingItemDto(
    val node: MalMangaCatalogNodeDto,
    val ranking: MalRankingDto? = null,
)

/**
 * Shared MAL v2 anime node for both `GET /v2/anime` catalog search (`data[].node`) and
 * `GET /v2/anime/{anime_id}` detail responses. Unlike `/users/@me/animelist` where `list_status`
 * is a sibling of `node`, search and detail endpoints embed `my_list_status` inside the media
 * object and report watched progress as `num_episodes_watched`.
 */
@Serializable
data class MalAnimeCatalogNodeDto(
    val id: Long,
    val title: String,
    @SerialName("main_picture") val mainPicture: MalPictureDto? = null,
    @SerialName("alternative_titles") val alternativeTitles: MalAlternativeTitlesDto? = null,
    @SerialName("num_episodes") val numEpisodes: Int = 0,
    val mean: Double? = null,
    val rank: Int? = null,
    val popularity: Int? = null,
    @SerialName("media_type") val mediaType: String? = null,
    val status: String? = null,
    val synopsis: String? = null,
    @SerialName("start_season") val startSeason: MalStartSeasonDto? = null,
    @SerialName("start_date") val startDate: String? = null,
    @SerialName("end_date") val endDate: String? = null,
    val genres: List<MalNamedRefDto> = emptyList(),
    val studios: List<MalNamedRefDto> = emptyList(),
    @SerialName("my_list_status") val myListStatus: MalListStatusDto? = null,
)

@Serializable
data class MalMangaSearchResponseDto(
    val data: List<MalMangaSearchItemDto> = emptyList(),
    val paging: MalPagingDto? = null,
)

@Serializable
data class MalMangaSearchItemDto(
    val node: MalMangaCatalogNodeDto,
)

/**
 * Shared MAL v2 manga node for both `GET /v2/manga` catalog search (`data[].node`) and
 * `GET /v2/manga/{manga_id}` detail responses. `my_list_status` uses `num_chapters_read` and
 * `num_volumes_read` consistent with [MalMangaListStatusDto].
 */
@Serializable
data class MalMangaCatalogNodeDto(
    val id: Long,
    val title: String,
    @SerialName("main_picture") val mainPicture: MalPictureDto? = null,
    @SerialName("alternative_titles") val alternativeTitles: MalAlternativeTitlesDto? = null,
    @SerialName("num_chapters") val numChapters: Int = 0,
    @SerialName("num_volumes") val numVolumes: Int = 0,
    val mean: Double? = null,
    val rank: Int? = null,
    val popularity: Int? = null,
    @SerialName("media_type") val mediaType: String? = null,
    val status: String? = null,
    val synopsis: String? = null,
    @SerialName("start_date") val startDate: String? = null,
    @SerialName("end_date") val endDate: String? = null,
    val genres: List<MalNamedRefDto> = emptyList(),
    val authors: List<MalAuthorEdgeDto> = emptyList(),
    @SerialName("my_list_status") val myListStatus: MalMangaListStatusDto? = null,
)

@Serializable
data class MalStartSeasonDto(
    val year: Int? = null,
    val season: String? = null,
)

@Serializable
data class MalNamedRefDto(
    val id: Long = 0L,
    val name: String,
)

@Serializable
data class MalAuthorEdgeDto(
    val node: MalAuthorPersonDto? = null,
    val role: String? = null,
)

@Serializable
data class MalAuthorPersonDto(
    val id: Long = 0L,
    @SerialName("first_name") val firstName: String? = null,
    @SerialName("last_name") val lastName: String? = null,
) {
    fun fullName(): String? = listOfNotNull(
        firstName?.trim()?.takeIf { it.isNotEmpty() },
        lastName?.trim()?.takeIf { it.isNotEmpty() },
    ).joinToString(" ").takeIf { it.isNotBlank() }
}
