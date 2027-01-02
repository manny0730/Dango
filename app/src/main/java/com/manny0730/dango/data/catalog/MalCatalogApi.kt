package com.manny0730.dango.data.catalog

import retrofit2.http.GET
import retrofit2.http.Header
import retrofit2.http.Path
import retrofit2.http.Query

interface MalCatalogApi {

    @GET("anime")
    suspend fun searchAnime(
        @Header("Authorization") authorization: String? = null,
        @Header("X-MAL-Client-ID") clientId: String? = null,
        @Query("q") query: String,
        @Query("limit") limit: Int = DEFAULT_SEARCH_LIMIT,
        @Query("nsfw") nsfw: Boolean = true,
        @Query("fields") fields: String = ANIME_SEARCH_FIELDS,
    ): MalAnimeSearchResponseDto

    @GET("manga")
    suspend fun searchManga(
        @Header("Authorization") authorization: String? = null,
        @Header("X-MAL-Client-ID") clientId: String? = null,
        @Query("q") query: String,
        @Query("limit") limit: Int = DEFAULT_SEARCH_LIMIT,
        @Query("nsfw") nsfw: Boolean = true,
        @Query("fields") fields: String = MANGA_SEARCH_FIELDS,
    ): MalMangaSearchResponseDto

    @GET("anime/{animeId}")
    suspend fun getAnimeDetail(
        @Header("Authorization") authorization: String? = null,
        @Header("X-MAL-Client-ID") clientId: String? = null,
        @Path("animeId") animeId: Long,
        @Query("fields") fields: String = ANIME_DETAIL_FIELDS,
    ): MalAnimeCatalogNodeDto

    @GET("manga/{mangaId}")
    suspend fun getMangaDetail(
        @Header("Authorization") authorization: String? = null,
        @Header("X-MAL-Client-ID") clientId: String? = null,
        @Path("mangaId") mangaId: Long,
        @Query("fields") fields: String = MANGA_DETAIL_FIELDS,
    ): MalMangaCatalogNodeDto

    @GET("anime/season/{year}/{season}")
    suspend fun getSeasonalAnime(
        @Header("Authorization") authorization: String? = null,
        @Header("X-MAL-Client-ID") clientId: String? = null,
        @Path("year") year: Int,
        @Path("season") season: String,
        @Query("sort") sort: String = SEASON_SORT_USERS,
        @Query("limit") limit: Int = DEFAULT_BROWSE_LIMIT,
        @Query("offset") offset: Int = 0,
        @Query("nsfw") nsfw: Boolean = true,
        @Query("fields") fields: String = ANIME_SEARCH_FIELDS,
    ): MalAnimeSearchResponseDto

    @GET("anime/ranking")
    suspend fun getAnimeRanking(
        @Header("Authorization") authorization: String? = null,
        @Header("X-MAL-Client-ID") clientId: String? = null,
        @Query("ranking_type") rankingType: String,
        @Query("limit") limit: Int = DEFAULT_BROWSE_LIMIT,
        @Query("offset") offset: Int = 0,
        @Query("nsfw") nsfw: Boolean = true,
        @Query("fields") fields: String = ANIME_SEARCH_FIELDS,
    ): MalAnimeRankingResponseDto

    @GET("manga/ranking")
    suspend fun getMangaRanking(
        @Header("Authorization") authorization: String? = null,
        @Header("X-MAL-Client-ID") clientId: String? = null,
        @Query("ranking_type") rankingType: String,
        @Query("limit") limit: Int = DEFAULT_BROWSE_LIMIT,
        @Query("offset") offset: Int = 0,
        @Query("nsfw") nsfw: Boolean = true,
        @Query("fields") fields: String = MANGA_SEARCH_FIELDS,
    ): MalMangaRankingResponseDto

    companion object {
        const val DEFAULT_SEARCH_LIMIT = 20
        const val DEFAULT_BROWSE_LIMIT = 20
        const val TOP_10_LIMIT = 10
        const val SEASON_SORT_USERS = "anime_num_list_users"
        const val ANIME_RANKING_AIRING = "airing"
        const val ANIME_RANKING_UPCOMING = "upcoming"
        const val ANIME_RANKING_POPULAR = "bypopularity"
        const val MANGA_RANKING_POPULAR = "bypopularity"
        const val MANGA_RANKING_ALL = "all"

        const val ANIME_SEARCH_FIELDS =
            "id,title,main_picture,alternative_titles,num_episodes,mean,media_type,status,synopsis,start_season,my_list_status"

        const val MANGA_SEARCH_FIELDS =
            "id,title,main_picture,alternative_titles,num_chapters,num_volumes,mean,media_type,status,synopsis,start_date,my_list_status"

        const val ANIME_DETAIL_FIELDS =
            "id,title,main_picture,alternative_titles,start_date,end_date,synopsis,mean,rank,popularity,num_episodes,media_type,status,start_season,genres,studios,my_list_status"

        const val MANGA_DETAIL_FIELDS =
            "id,title,main_picture,alternative_titles,start_date,end_date,synopsis,mean,rank,popularity,num_chapters,num_volumes,media_type,status,genres,authors{first_name,last_name},my_list_status"
    }
}
