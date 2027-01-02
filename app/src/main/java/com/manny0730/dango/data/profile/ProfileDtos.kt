package com.manny0730.dango.data.profile

import com.manny0730.dango.data.auth.AniListAvatarDto
import com.manny0730.dango.data.auth.AniListMediaListOptionsDto
import com.manny0730.dango.data.auth.GraphQlErrorDto
import com.manny0730.dango.data.list.AniListCoverImageDto
import com.manny0730.dango.data.list.AniListTitleDto
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
data class MalUserProfileDto(
    val id: Long,
    val name: String,
    val picture: String? = null,
    val location: String? = null,
    @SerialName("joined_at") val joinedAt: String? = null,
    @SerialName("anime_statistics") val animeStatistics: MalAnimeStatisticsDto? = null,
)

@Serializable
data class MalAnimeStatisticsDto(
    @SerialName("num_items_watching") val numItemsWatching: Int = 0,
    @SerialName("num_items_completed") val numItemsCompleted: Int = 0,
    @SerialName("num_items_on_hold") val numItemsOnHold: Int = 0,
    @SerialName("num_items_dropped") val numItemsDropped: Int = 0,
    @SerialName("num_items_plan_to_watch") val numItemsPlanToWatch: Int = 0,
    @SerialName("num_items") val numItems: Int = 0,
    @SerialName("num_days_watched") val numDaysWatched: Double = 0.0,
    @SerialName("num_days_watching") val numDaysWatching: Double = 0.0,
    @SerialName("num_days_completed") val numDaysCompleted: Double = 0.0,
    @SerialName("num_days_on_hold") val numDaysOnHold: Double = 0.0,
    @SerialName("num_days_dropped") val numDaysDropped: Double = 0.0,
    @SerialName("num_days") val numDays: Double = 0.0,
    @SerialName("num_episodes") val numEpisodes: Int = 0,
    @SerialName("num_times_rewatched") val numTimesRewatched: Int = 0,
    @SerialName("mean_score") val meanScore: Double = 0.0,
)

@Serializable
data class AniListFullViewerResponseDto(
    val data: AniListFullViewerDataDto? = null,
    val errors: List<GraphQlErrorDto>? = null,
)

@Serializable
data class AniListFullViewerDataDto(
    @SerialName("Viewer") val viewer: AniListFullViewerDto? = null,
)

@Serializable
data class AniListFullViewerDto(
    val id: Long,
    val name: String,
    val avatar: AniListAvatarDto? = null,
    val bannerImage: String? = null,
    val createdAt: Long? = null,
    val mediaListOptions: AniListMediaListOptionsDto? = null,
    val statistics: AniListUserStatisticsBundleDto? = null,
    val favourites: AniListFavouritesBundleDto? = null,
)

@Serializable
data class AniListUserStatisticsBundleDto(
    val anime: AniListAnimeStatisticsDto? = null,
    val manga: AniListMangaStatisticsDto? = null,
)

@Serializable
data class AniListAnimeStatisticsDto(
    val count: Int = 0,
    val meanScore: Double = 0.0,
    val minutesWatched: Long = 0L,
    val episodesWatched: Int = 0,
    val statuses: List<AniListStatusCountDto> = emptyList(),
    val genres: List<AniListGenreStatDto> = emptyList(),
)

@Serializable
data class AniListMangaStatisticsDto(
    val count: Int = 0,
    val meanScore: Double = 0.0,
    val chaptersRead: Int = 0,
    val volumesRead: Int = 0,
    val statuses: List<AniListStatusCountDto> = emptyList(),
    val genres: List<AniListGenreStatDto> = emptyList(),
)

@Serializable
data class AniListStatusCountDto(
    val status: String? = null,
    val count: Int = 0,
)

@Serializable
data class AniListGenreStatDto(
    val genre: String? = null,
    val count: Int = 0,
)

@Serializable
data class AniListFavouritesBundleDto(
    val anime: AniListFavouriteConnectionDto? = null,
    val manga: AniListFavouriteConnectionDto? = null,
)

@Serializable
data class AniListFavouriteConnectionDto(
    val nodes: List<AniListFavouriteNodeDto> = emptyList(),
)

@Serializable
data class AniListFavouriteNodeDto(
    val id: Long,
    val idMal: Long? = null,
    val title: AniListTitleDto? = null,
    val coverImage: AniListCoverImageDto? = null,
    val format: String? = null,
    val episodes: Int? = null,
    val chapters: Int? = null,
    val volumes: Int? = null,
    val averageScore: Int? = null,
    val status: String? = null,
)
