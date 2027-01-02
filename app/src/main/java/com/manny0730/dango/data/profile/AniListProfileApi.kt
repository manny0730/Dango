package com.manny0730.dango.data.profile

import com.manny0730.dango.data.auth.GraphQlRequest
import retrofit2.http.Body
import retrofit2.http.Header
import retrofit2.http.Headers
import retrofit2.http.POST

interface AniListProfileApi {
    @Headers(
        "Content-Type: application/json",
        "Accept: application/json",
    )
    @POST("/")
    suspend fun queryFullViewer(
        @Header("Authorization") authorization: String,
        @Body request: GraphQlRequest = GraphQlRequest(FULL_VIEWER_QUERY),
    ): AniListFullViewerResponseDto

    companion object {
        const val FULL_VIEWER_QUERY = """
            query {
              Viewer {
                id
                name
                avatar {
                  large
                }
                bannerImage
                createdAt
                mediaListOptions {
                  scoreFormat
                }
                statistics {
                  anime {
                    count
                    meanScore
                    minutesWatched
                    episodesWatched
                    statuses {
                      status
                      count
                    }
                    genres(limit: 5, sort: [COUNT_DESC]) {
                      genre
                      count
                    }
                  }
                  manga {
                    count
                    meanScore
                    chaptersRead
                    volumesRead
                    statuses {
                      status
                      count
                    }
                    genres(limit: 5, sort: [COUNT_DESC]) {
                      genre
                      count
                    }
                  }
                }
                favourites {
                  anime(page: 1, perPage: 10) {
                    nodes {
                      id
                      idMal
                      title {
                        romaji
                        english
                        native
                      }
                      coverImage {
                        large
                      }
                      format
                      episodes
                      averageScore
                      status
                    }
                  }
                  manga(page: 1, perPage: 10) {
                    nodes {
                      id
                      idMal
                      title {
                        romaji
                        english
                        native
                      }
                      coverImage {
                        large
                      }
                      format
                      chapters
                      volumes
                      averageScore
                      status
                    }
                  }
                }
              }
            }
        """
    }
}
