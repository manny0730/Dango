package com.manny0730.dango.data.list

import retrofit2.http.Body
import retrofit2.http.Header
import retrofit2.http.Headers
import retrofit2.http.POST

interface AniListListApi {
    @Headers(
        "Content-Type: application/json",
        "Accept: application/json",
    )
    @POST("/")
    suspend fun queryMediaListCollection(
        @Header("Authorization") authorization: String,
        @Body request: GraphQlVariablesRequest,
    ): AniListMediaListCollectionResponseDto

    @Headers(
        "Content-Type: application/json",
        "Accept: application/json",
    )
    @POST("/")
    suspend fun saveMediaListEntry(
        @Header("Authorization") authorization: String,
        @Body request: GraphQlVariablesRequest,
    ): AniListSaveEntryResponseDto

    @Headers(
        "Content-Type: application/json",
        "Accept: application/json",
    )
    @POST("/")
    suspend fun deleteMediaListEntry(
        @Header("Authorization") authorization: String,
        @Body request: GraphQlVariablesRequest,
    ): AniListDeleteEntryResponseDto

    companion object {
        const val ANIME_LIST_COLLECTION_QUERY = """
            query (${'$'}userId: Int, ${'$'}type: MediaType) {
              MediaListCollection(userId: ${'$'}userId, type: ${'$'}type) {
                user {
                  mediaListOptions {
                    scoreFormat
                  }
                }
                lists {
                  name
                  status
                  isCustomList
                  entries {
                    id
                    status
                    score
                    progress
                    updatedAt
                    startedAt {
                      year
                      month
                      day
                    }
                    completedAt {
                      year
                      month
                      day
                    }
                    media {
                      id
                      idMal
                      title {
                        romaji
                        english
                        native
                      }
                      episodes
                      coverImage {
                        large
                      }
                      status
                      format
                      averageScore
                      nextAiringEpisode {
                        episode
                        airingAt
                        timeUntilAiring
                      }
                    }
                  }
                }
              }
            }
        """

        const val MANGA_LIST_COLLECTION_QUERY = """
            query (${'$'}userId: Int, ${'$'}type: MediaType) {
              MediaListCollection(userId: ${'$'}userId, type: ${'$'}type) {
                user {
                  mediaListOptions {
                    scoreFormat
                  }
                }
                lists {
                  name
                  status
                  isCustomList
                  entries {
                    id
                    status
                    score
                    progress
                    progressVolumes
                    updatedAt
                    startedAt {
                      year
                      month
                      day
                    }
                    completedAt {
                      year
                      month
                      day
                    }
                    media {
                      id
                      idMal
                      title {
                        romaji
                        english
                        native
                      }
                      chapters
                      volumes
                      coverImage {
                        large
                      }
                      status
                      format
                      averageScore
                    }
                  }
                }
              }
            }
        """

        const val SAVE_MEDIA_LIST_ENTRY_MUTATION = """
            mutation (${'$'}mediaId: Int, ${'$'}status: MediaListStatus, ${'$'}score: Float, ${'$'}progress: Int, ${'$'}progressVolumes: Int, ${'$'}startedAt: FuzzyDateInput, ${'$'}completedAt: FuzzyDateInput) {
              SaveMediaListEntry(mediaId: ${'$'}mediaId, status: ${'$'}status, score: ${'$'}score, progress: ${'$'}progress, progressVolumes: ${'$'}progressVolumes, startedAt: ${'$'}startedAt, completedAt: ${'$'}completedAt) {
                id
                status
                score
                progress
                progressVolumes
                updatedAt
                startedAt {
                  year
                  month
                  day
                }
                completedAt {
                  year
                  month
                  day
                }
              }
            }
        """

        const val DELETE_MEDIA_LIST_ENTRY_MUTATION = """
            mutation (${'$'}id: Int) {
              DeleteMediaListEntry(id: ${'$'}id) {
                deleted
              }
            }
        """
    }
}
