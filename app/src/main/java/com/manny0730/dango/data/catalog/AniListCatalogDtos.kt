package com.manny0730.dango.data.catalog

import com.manny0730.dango.data.auth.GraphQlErrorDto
import com.manny0730.dango.data.list.AniListNextAiringEpisodeDto
import com.manny0730.dango.data.list.AniListTitleDto
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
data class AniListCatalogSearchResponseDto(
    val data: AniListCatalogSearchDataDto? = null,
    val errors: List<GraphQlErrorDto>? = null,
)

@Serializable
data class AniListCatalogSearchDataDto(
    @SerialName("Page")
    val page: AniListCatalogPageDto? = null,
)

@Serializable
data class AniListCatalogPageDto(
    val media: List<AniListCatalogMediaDto> = emptyList(),
)

@Serializable
data class AniListDiscoverAnimeBatchResponseDto(
    val data: AniListDiscoverAnimeBatchDataDto? = null,
    val errors: List<GraphQlErrorDto>? = null,
)

@Serializable
data class AniListDiscoverAnimeBatchDataDto(
    val currentSeason: AniListCatalogPageDto? = null,
    val trending: AniListCatalogPageDto? = null,
    val topAiring: AniListCatalogPageDto? = null,
    val topUpcoming: AniListCatalogPageDto? = null,
    val justAdded: AniListCatalogPageDto? = null,
)

@Serializable
data class AniListDiscoverMangaBatchResponseDto(
    val data: AniListDiscoverMangaBatchDataDto? = null,
    val errors: List<GraphQlErrorDto>? = null,
)

@Serializable
data class AniListDiscoverMangaBatchDataDto(
    val trending: AniListCatalogPageDto? = null,
    val popularReleasing: AniListCatalogPageDto? = null,
    val topRated: AniListCatalogPageDto? = null,
    val justAdded: AniListCatalogPageDto? = null,
)

@Serializable
data class AniListAiringScheduleResponseDto(
    val data: AniListAiringScheduleDataDto? = null,
    val errors: List<GraphQlErrorDto>? = null,
)

@Serializable
data class AniListAiringScheduleDataDto(
    @SerialName("Page")
    val page: AniListAiringSchedulePageDto? = null,
)

@Serializable
data class AniListPageInfoDto(
    val hasNextPage: Boolean = false,
)

@Serializable
data class AniListAiringSchedulePageDto(
    val pageInfo: AniListPageInfoDto? = null,
    val airingSchedules: List<AniListAiringScheduleItemDto> = emptyList(),
)

@Serializable
data class AniListAiringScheduleItemDto(
    val id: Long,
    val airingAt: Long,
    val timeUntilAiring: Long? = null,
    val episode: Int,
    val mediaId: Long,
    val media: AniListCatalogMediaDto? = null,
)

@Serializable
data class AniListMediaDetailResponseDto(
    val data: AniListMediaDetailDataDto? = null,
    val errors: List<GraphQlErrorDto>? = null,
)

@Serializable
data class AniListMediaDetailDataDto(
    @SerialName("Media")
    val media: AniListCatalogMediaDto? = null,
)

@Serializable
data class AniListCatalogMediaDto(
    val id: Long,
    val idMal: Long? = null,
    val isAdult: Boolean = false,
    val title: AniListTitleDto? = null,
    val coverImage: AniListCatalogCoverImageDto? = null,
    val episodes: Int? = null,
    val chapters: Int? = null,
    val volumes: Int? = null,
    val format: String? = null,
    val status: String? = null,
    val season: String? = null,
    val seasonYear: Int? = null,
    val startDate: AniListFuzzyDateDto? = null,
    val averageScore: Int? = null,
    val meanScore: Int? = null,
    val popularity: Int? = null,
    val rankings: List<AniListMediaRankingDto> = emptyList(),
    val genres: List<String> = emptyList(),
    val studios: AniListStudioConnectionDto? = null,
    val staff: AniListStaffConnectionDto? = null,
    val description: String? = null,
    val nextAiringEpisode: AniListNextAiringEpisodeDto? = null,
)

@Serializable
data class AniListCatalogCoverImageDto(
    val extraLarge: String? = null,
    val large: String? = null,
)

@Serializable
data class AniListFuzzyDateDto(
    val year: Int? = null,
    val month: Int? = null,
    val day: Int? = null,
)

@Serializable
data class AniListMediaRankingDto(
    val rank: Int? = null,
    val type: String? = null,
    val allTime: Boolean = false,
)

@Serializable
data class AniListStudioConnectionDto(
    val edges: List<AniListStudioEdgeDto> = emptyList(),
    val nodes: List<AniListStudioNodeDto> = emptyList(),
)

@Serializable
data class AniListStudioEdgeDto(
    val isMain: Boolean = false,
    val node: AniListStudioNodeDto? = null,
)

@Serializable
data class AniListStudioNodeDto(
    val name: String? = null,
)

@Serializable
data class AniListStaffConnectionDto(
    val edges: List<AniListStaffEdgeDto> = emptyList(),
)

@Serializable
data class AniListStaffEdgeDto(
    val role: String? = null,
    val node: AniListStaffNodeDto? = null,
)

@Serializable
data class AniListStaffNodeDto(
    val name: AniListStaffNameDto? = null,
)

@Serializable
data class AniListStaffNameDto(
    val full: String? = null,
)
