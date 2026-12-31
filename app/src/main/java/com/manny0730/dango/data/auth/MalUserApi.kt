package com.manny0730.dango.data.auth

import retrofit2.http.GET
import retrofit2.http.Header
import retrofit2.http.Query

interface MalUserApi {
    @GET("users/@me")
    suspend fun getCurrentUser(
        @Header("Authorization") authorization: String,
        @Query("fields") fields: String = DEFAULT_USER_FIELDS,
    ): MalUserDto

    companion object {
        const val DEFAULT_USER_FIELDS = "id,name,picture"
    }
}
