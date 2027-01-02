package com.manny0730.dango.data.list

import java.net.URI
import retrofit2.Response
import retrofit2.http.DELETE
import retrofit2.http.Field
import retrofit2.http.FormUrlEncoded
import retrofit2.http.GET
import retrofit2.http.Header
import retrofit2.http.PATCH
import retrofit2.http.Path
import retrofit2.http.Query
import retrofit2.http.Url

interface MalListApi {
    @GET("users/@me/animelist")
    suspend fun getAnimeList(
        @Header("Authorization") authorization: String,
        @Query("fields") fields: String = DEFAULT_LIST_FIELDS,
        @Query("limit") limit: Int = DEFAULT_PAGE_LIMIT,
        @Query("offset") offset: Int = 0,
        @Query("nsfw") nsfw: Boolean = true,
    ): MalAnimeListResponseDto

    @GET
    suspend fun getAnimeListPage(
        @Header("Authorization") authorization: String,
        @Url nextUrl: String,
    ): MalAnimeListResponseDto

    @FormUrlEncoded
    @PATCH("anime/{animeId}/my_list_status")
    suspend fun updateListStatus(
        @Header("Authorization") authorization: String,
        @Path("animeId") animeId: Long,
        @Field("status") status: String? = null,
        @Field("is_rewatching") isRewatching: Boolean? = null,
        @Field("score") score: Int? = null,
        @Field("num_watched_episodes") numWatchedEpisodes: Int? = null,
        @Field("start_date") startDate: String? = null,
        @Field("finish_date") finishDate: String? = null,
    ): MalListStatusDto

    @DELETE("anime/{animeId}/my_list_status")
    suspend fun deleteListStatus(
        @Header("Authorization") authorization: String,
        @Path("animeId") animeId: Long,
    ): Response<Unit>

    @GET("users/@me/mangalist")
    suspend fun getMangaList(
        @Header("Authorization") authorization: String,
        @Query("fields") fields: String = DEFAULT_MANGA_LIST_FIELDS,
        @Query("limit") limit: Int = DEFAULT_PAGE_LIMIT,
        @Query("offset") offset: Int = 0,
        @Query("nsfw") nsfw: Boolean = true,
    ): MalMangaListResponseDto

    @GET
    suspend fun getMangaListPage(
        @Header("Authorization") authorization: String,
        @Url nextUrl: String,
    ): MalMangaListResponseDto

    @FormUrlEncoded
    @PATCH("manga/{mangaId}/my_list_status")
    suspend fun updateMangaListStatus(
        @Header("Authorization") authorization: String,
        @Path("mangaId") mangaId: Long,
        @Field("status") status: String? = null,
        @Field("is_rereading") isRereading: Boolean? = null,
        @Field("score") score: Int? = null,
        @Field("num_chapters_read") numChaptersRead: Int? = null,
        @Field("num_volumes_read") numVolumesRead: Int? = null,
        @Field("start_date") startDate: String? = null,
        @Field("finish_date") finishDate: String? = null,
    ): MalMangaListStatusDto

    @DELETE("manga/{mangaId}/my_list_status")
    suspend fun deleteMangaListStatus(
        @Header("Authorization") authorization: String,
        @Path("mangaId") mangaId: Long,
    ): Response<Unit>

    companion object {
        const val DEFAULT_LIST_FIELDS =
            "list_status{status,score,num_episodes_watched,is_rewatching,updated_at,start_date,finish_date},num_episodes,mean,media_type,status,alternative_titles"
        const val DEFAULT_MANGA_LIST_FIELDS =
            "list_status{status,score,num_chapters_read,num_volumes_read,is_rereading,updated_at,start_date,finish_date},num_chapters,num_volumes,mean,media_type,status,alternative_titles"
        const val DEFAULT_PAGE_LIMIT = 100

        /**
         * Ensures paginated MAL `paging.next` URLs never leak Bearer tokens to unexpected hosts
         * or insecure cleartext endpoints.
         */
        fun isAllowedNextPageUrl(url: String?): Boolean {
            if (url.isNullOrBlank()) return false
            val parsed = runCatching { URI(url) }.getOrNull() ?: return false
            return parsed.scheme.equals("https", ignoreCase = true) &&
                parsed.host.equals("api.myanimelist.net", ignoreCase = true) &&
                (parsed.path ?: "").startsWith("/v2/")
        }
    }
}
