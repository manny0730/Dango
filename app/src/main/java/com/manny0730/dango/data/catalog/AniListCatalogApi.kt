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
    suspend fun getDiscoverAnimeBatch(
        @Header("Authorization") authorization: String? = null,
        @Body request: GraphQlVariablesRequest,
    ): AniListDiscoverAnimeBatchResponseDto

    @Headers(
        "Content-Type: application/json",
        "Accept: application/json",
    )
    @POST("/")
    suspend fun getDiscoverMangaBatch(
        @Header("Authorization") authorization: String? = null,
        @Body request: GraphQlVariablesRequest,
    ): AniListDiscoverMangaBatchResponseDto

    @Headers(
        "Content-Type: application/json",
        "Accept: application/json",
    )
    @POST("/")
    suspend fun queryAiringSchedules(
        @Header("Authorization") authorization: String? = null,
        @Body request: GraphQlVariablesRequest,
    ): AniListAiringScheduleResponseDto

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
        const val TOP_10_PER_PAGE = 10
        const val JUST_ADDED_FETCH_PER_PAGE = 25
        const val AIRING_SCHEDULE_PER_PAGE = 50

        const val DISCOVER_ANIME_BATCH_QUERY = """
            query (${'$'}season: MediaSeason, ${'$'}seasonYear: Int, ${'$'}isAdult: Boolean) {
              currentSeason: Page(page: 1, perPage: 20) {
                media(type: ANIME, season: ${'$'}season, seasonYear: ${'$'}seasonYear, sort: [POPULARITY_DESC], isAdult: ${'$'}isAdult) {
                  ...DiscoverAnimeMediaFields
                }
              }
              trending: Page(page: 1, perPage: 20) {
                media(type: ANIME, sort: [TRENDING_DESC], isAdult: ${'$'}isAdult) {
                  ...DiscoverAnimeMediaFields
                }
              }
              topAiring: Page(page: 1, perPage: 10) {
                media(type: ANIME, status: RELEASING, sort: [SCORE_DESC, POPULARITY_DESC], isAdult: ${'$'}isAdult) {
                  ...DiscoverAnimeMediaFields
                }
              }
              topUpcoming: Page(page: 1, perPage: 10) {
                media(type: ANIME, status: NOT_YET_RELEASED, sort: [POPULARITY_DESC], isAdult: ${'$'}isAdult) {
                  ...DiscoverAnimeMediaFields
                }
              }
              justAdded: Page(page: 1, perPage: 25) {
                media(type: ANIME, sort: [ID_DESC], isAdult: ${'$'}isAdult) {
                  ...DiscoverAnimeMediaFields
                }
              }
            }

            fragment DiscoverAnimeMediaFields on Media {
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
        """

        const val DISCOVER_MANGA_BATCH_QUERY = """
            query (${'$'}isAdult: Boolean) {
              trending: Page(page: 1, perPage: 20) {
                media(type: MANGA, sort: [TRENDING_DESC], isAdult: ${'$'}isAdult) {
                  ...DiscoverMangaMediaFields
                }
              }
              popularReleasing: Page(page: 1, perPage: 20) {
                media(type: MANGA, status: RELEASING, sort: [POPULARITY_DESC], isAdult: ${'$'}isAdult) {
                  ...DiscoverMangaMediaFields
                }
              }
              topRated: Page(page: 1, perPage: 10) {
                media(type: MANGA, sort: [SCORE_DESC, POPULARITY_DESC], isAdult: ${'$'}isAdult) {
                  ...DiscoverMangaMediaFields
                }
              }
              justAdded: Page(page: 1, perPage: 25) {
                media(type: MANGA, sort: [ID_DESC], isAdult: ${'$'}isAdult) {
                  ...DiscoverMangaMediaFields
                }
              }
            }

            fragment DiscoverMangaMediaFields on Media {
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
        """

        const val AIRING_SCHEDULE_QUERY = """
            query (${'$'}airingAtGreater: Int, ${'$'}airingAtLesser: Int, ${'$'}page: Int, ${'$'}perPage: Int) {
              Page(page: ${'$'}page, perPage: ${'$'}perPage) {
                pageInfo {
                  hasNextPage
                }
                airingSchedules(airingAt_greater: ${'$'}airingAtGreater, airingAt_lesser: ${'$'}airingAtLesser, sort: [TIME]) {
                  id
                  airingAt
                  timeUntilAiring
                  episode
                  mediaId
                  media {
                    id
                    idMal
                    isAdult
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
                    averageScore
                    genres
                    description(asHtml: false)
                  }
                }
              }
            }
        """

        const val SEARCH_MEDIA_QUERY = """
            query (${'$'}search: String, ${'$'}type: MediaType, ${'$'}page: Int, ${'$'}perPage: Int, ${'$'}isAdult: Boolean) {
              Page(page: ${'$'}page, perPage: ${'$'}perPage) {
                media(search: ${'$'}search, type: ${'$'}type, isAdult: ${'$'}isAdult) {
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
