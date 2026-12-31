package com.manny0730.dango.core.network

import com.manny0730.dango.BuildConfig
import com.manny0730.dango.data.auth.AniListApi
import com.manny0730.dango.data.auth.MalAuthApi
import com.manny0730.dango.data.auth.MalUserApi
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlinx.serialization.json.Json
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Response
import okhttp3.logging.HttpLoggingInterceptor
import retrofit2.Retrofit
import retrofit2.converter.kotlinx.serialization.asConverterFactory

class RateLimitException(
    val retryAfterSeconds: Int,
) : IOException("API rate limit reached. Retry after $retryAfterSeconds seconds.")

object NetworkFactory {
    private const val MAL_AUTH_BASE_URL = "https://myanimelist.net/"
    private const val MAL_API_BASE_URL = "https://api.myanimelist.net/v2/"
    private const val ANILIST_GRAPHQL_BASE_URL = "https://graphql.anilist.co/"

    private const val CONNECT_TIMEOUT_SECONDS = 15L
    private const val READ_TIMEOUT_SECONDS = 20L
    private const val WRITE_TIMEOUT_SECONDS = 20L
    private const val DEFAULT_RETRY_AFTER_SECONDS = 30
    private const val MAX_RETRY_AFTER_SECONDS = 120

    val sharedJson: Json = Json {
        ignoreUnknownKeys = true
        explicitNulls = false
    }

    fun createOkHttpClient(handleAniListRateLimit: Boolean = false): OkHttpClient {
        val builder = OkHttpClient.Builder()
            .connectTimeout(CONNECT_TIMEOUT_SECONDS, TimeUnit.SECONDS)
            .readTimeout(READ_TIMEOUT_SECONDS, TimeUnit.SECONDS)
            .writeTimeout(WRITE_TIMEOUT_SECONDS, TimeUnit.SECONDS)
            .addInterceptor(HttpsOnlyInterceptor())

        if (handleAniListRateLimit) {
            builder.addInterceptor(AniListRateLimitInterceptor())
        }

        if (BuildConfig.DEBUG) {
            // Log headers only in debug builds so OAuth tokens, refresh tokens, and PKCE
            // verifiers in request/response bodies are never written to Logcat.
            val loggingInterceptor = HttpLoggingInterceptor().apply {
                level = HttpLoggingInterceptor.Level.HEADERS
                redactHeader("Authorization")
                redactHeader("X-MAL-Client-ID")
                redactHeader("Cookie")
                redactHeader("Set-Cookie")
            }
            builder.addInterceptor(loggingInterceptor)
        }

        return builder.build()
    }

    fun createMalAuthApi(okHttpClient: OkHttpClient): MalAuthApi =
        createRetrofit(MAL_AUTH_BASE_URL, okHttpClient).create(MalAuthApi::class.java)

    fun createMalUserApi(okHttpClient: OkHttpClient): MalUserApi =
        createRetrofit(MAL_API_BASE_URL, okHttpClient).create(MalUserApi::class.java)

    fun createAniListApi(okHttpClient: OkHttpClient): AniListApi =
        createRetrofit(ANILIST_GRAPHQL_BASE_URL, okHttpClient).create(AniListApi::class.java)

    private fun createRetrofit(baseUrl: String, okHttpClient: OkHttpClient): Retrofit {
        val jsonMediaType = "application/json; charset=UTF-8".toMediaType()
        return Retrofit.Builder()
            .baseUrl(baseUrl)
            .client(okHttpClient)
            .addConverterFactory(sharedJson.asConverterFactory(jsonMediaType))
            .build()
    }

    private class HttpsOnlyInterceptor : Interceptor {
        override fun intercept(chain: Interceptor.Chain): Response {
            val request = chain.request()
            if (!request.url.isHttps) {
                throw IOException("Blocked insecure cleartext request to ${request.url.host}.")
            }
            return chain.proceed(request)
        }
    }

    private class AniListRateLimitInterceptor : Interceptor {
        override fun intercept(chain: Interceptor.Chain): Response {
            val response = chain.proceed(chain.request())
            if (response.code == 429) {
                val retryAfter = response.header("Retry-After")
                    ?.toIntOrNull()
                    ?.coerceIn(1, MAX_RETRY_AFTER_SECONDS)
                    ?: DEFAULT_RETRY_AFTER_SECONDS
                response.close()
                throw RateLimitException(retryAfter)
            }
            return response
        }
    }
}
