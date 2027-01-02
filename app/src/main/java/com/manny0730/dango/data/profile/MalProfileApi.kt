package com.manny0730.dango.data.profile

import retrofit2.http.GET
import retrofit2.http.Header
import retrofit2.http.Query

interface MalProfileApi {
    @GET("users/@me")
    suspend fun getUserProfile(
        @Header("Authorization") authorization: String,
        @Query("fields") fields: String = PROFILE_FIELDS,
    ): MalUserProfileDto

    companion object {
        const val PROFILE_FIELDS = "anime_statistics"
    }
}
