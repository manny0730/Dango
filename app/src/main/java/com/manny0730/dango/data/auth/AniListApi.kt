package com.manny0730.dango.data.auth

import retrofit2.http.Body
import retrofit2.http.Header
import retrofit2.http.Headers
import retrofit2.http.POST

interface AniListApi {
    @Headers(
        "Content-Type: application/json",
        "Accept: application/json",
    )
    @POST("/")
    suspend fun queryViewer(
        @Header("Authorization") authorization: String,
        @Body request: GraphQlRequest = GraphQlRequest(VIEWER_QUERY),
    ): AniListViewerResponseDto

    companion object {
        const val VIEWER_QUERY =
            "query { Viewer { id name avatar { large } mediaListOptions { scoreFormat } } }"
    }
}
