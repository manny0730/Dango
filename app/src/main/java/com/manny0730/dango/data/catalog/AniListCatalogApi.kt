package com.manny0730.dango.data.catalog

import com.manny0730.dango.data.list.GraphQlVariablesRequest
import retrofit2.http.Body
import retrofit2.http.Header
import retrofit2.http.Headers
import retrofit2.http.POST

interface AniListCatalogApi {

    @Headers(
        "Content-Type: application/json",
        "Accept: application/json",
    )
    @POST("/")
    suspend fun searchMedia(
        @Header("Authorization") authorization: String? = null,
        @Body request: GraphQlVariablesRequest,
    ): AniListCatalogSearchResponseDto

    @Headers(
        "Content-Type: application/json",
        "Accept: application/json",
    )
    @POST("/")
    suspend fun getMediaDetail(
        @Header("Authorization") authorization: String? = null,
        @Body request: GraphQlVariablesRequest,
    ): AniListMediaDetailResponseDto

    companion object {
        const val DEFAULT_SEARCH_PER_PAGE = 20
        const val DEFAULT_BROWSE_PER_PAGE = 20

        const val SEARCH_MEDIA_QUERY = """
            query (${'$'}search: String, ${'$'}type: MediaType, ${'$'}page: Int, ${'$'}perPage: Int) {
              Page(page: ${'$'}page, perPage: ${'$'}perPage) {
                media(search: ${'$'}search, type: ${'$'}type) {
                  id
                  idMal
                  title {
                    romaji
                    english
                    native
                  }
                  coverImage {
                    extraLarge
                    large
                  }
                  episodes
                  chapters
                  volumes
                  format
                  status
                  season
                  seasonYear
                  startDate {
                    year
                  }
                  averageScore
                  description(asHtml: false)
                  genres
                  nextAiringEpisode {
                    episode
                    airingAt
                    timeUntilAiring
                  }
                }
              }
            }
        """

        const val TRENDING_MEDIA_QUERY = """
            query (${'$'}type: MediaType, ${'$'}page: Int, ${'$'}perPage: Int) {
              Page(page: ${'$'}page, perPage: ${'$'}perPage) {
                media(type: ${'$'}type, sort: TRENDING_DESC, isAdult: false) {
                  id
                  idMal
                  title {
                    romaji
                    english
                    native
                  }
                  coverImage {
                    extraLarge
                    large
                  }
                  episodes
                  chapters
                  volumes
                  format
                  status
                  season
                  seasonYear
                  startDate {
                    year
                  }
                  averageScore
                  description(asHtml: false)
                  genres
                  nextAiringEpisode {
                    episode
                    airingAt
                    timeUntilAiring
                  }
                }
              }
            }
        """

        const val CURRENT_SEASON_ANIME_QUERY = """
            query (${'$'}season: MediaSeason, ${'$'}seasonYear: Int, ${'$'}page: Int, ${'$'}perPage: Int) {
              Page(page: ${'$'}page, perPage: ${'$'}perPage) {
                media(type: ANIME, season: ${'$'}season, seasonYear: ${'$'}seasonYear, sort: POPULARITY_DESC, isAdult: false) {
                  id
                  idMal
                  title {
                    romaji
                    english
                    native
                  }
                  coverImage {
                    extraLarge
                    large
                  }
                  episodes
                  format
                  status
                  season
                  seasonYear
                  startDate {
                    year
                  }
                  averageScore
                  description(asHtml: false)
                  genres
                  nextAiringEpisode {
                    episode
                    airingAt
                    timeUntilAiring
                  }
                }
              }
            }
        """

        const val POPULAR_RELEASING_MANGA_QUERY = """
            query (${'$'}page: Int, ${'$'}perPage: Int) {
              Page(page: ${'$'}page, perPage: ${'$'}perPage) {
                media(type: MANGA, status: RELEASING, sort: POPULARITY_DESC, isAdult: false) {
                  id
                  idMal
                  title {
                    romaji
                    english
                    native
                  }
                  coverImage {
                    extraLarge
                    large
                  }
                  chapters
                  volumes
                  format
                  status
                  seasonYear
                  startDate {
                    year
                  }
                  averageScore
                  description(asHtml: false)
                  genres
                }
              }
            }
        """

        const val MEDIA_DETAIL_QUERY = """
            query (${'$'}id: Int, ${'$'}type: MediaType) {
              Media(id: ${'$'}id, type: ${'$'}type) {
                id
                idMal
                title {
                  romaji
                  english
                  native
                }
                coverImage {
                  extraLarge
                  large
                }
                format
                status
                season
                seasonYear
                startDate {
                  year
                  month
                  day
                }
                episodes
                chapters
                volumes
                averageScore
                meanScore
                popularity
                rankings {
                  rank
                  type
                  allTime
                }
                genres
                studios {
                  edges {
                    isMain
                    node {
                      name
                    }
                  }
                }
                staff(sort: [RELEVANCE, ID], perPage: 6) {
                  edges {
                    role
                    node {
                      name {
                        full
                      }
                    }
                  }
                }
                description(asHtml: false)
                nextAiringEpisode {
                  episode
                  airingAt
                  timeUntilAiring
                }
              }
            }
        """
    }
}
