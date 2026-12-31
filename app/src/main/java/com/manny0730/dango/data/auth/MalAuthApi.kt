package com.manny0730.dango.data.auth

import retrofit2.http.Field
import retrofit2.http.FormUrlEncoded
import retrofit2.http.POST

interface MalAuthApi {
    @FormUrlEncoded
    @POST("v1/oauth2/token")
    suspend fun exchangeAuthorizationCode(
        @Field("client_id") clientId: String,
        @Field("grant_type") grantType: String = GRANT_TYPE_AUTHORIZATION_CODE,
        @Field("code") code: String,
        @Field("code_verifier") codeVerifier: String,
        @Field("redirect_uri") redirectUri: String = OAuthUriCodec.MAL_REDIRECT_URI,
    ): MalTokenResponseDto

    @FormUrlEncoded
    @POST("v1/oauth2/token")
    suspend fun refreshAccessToken(
        @Field("client_id") clientId: String,
        @Field("grant_type") grantType: String = GRANT_TYPE_REFRESH_TOKEN,
        @Field("refresh_token") refreshToken: String,
    ): MalTokenResponseDto

    companion object {
        const val GRANT_TYPE_AUTHORIZATION_CODE = "authorization_code"
        const val GRANT_TYPE_REFRESH_TOKEN = "refresh_token"
    }
}
