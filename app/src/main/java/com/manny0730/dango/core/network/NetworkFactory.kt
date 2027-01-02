package com.manny0730.dango.core.network

import com.manny0730.dango.BuildConfig
import com.manny0730.dango.data.auth.AniListApi
import com.manny0730.dango.data.auth.MalAuthApi
import com.manny0730.dango.data.auth.MalUserApi
import com.manny0730.dango.data.catalog.AniListCatalogApi
import com.manny0730.dango.data.catalog.MalCatalogApi
import com.manny0730.dango.data.list.AniListListApi
import com.manny0730.dango.data.list.MalListApi
import com.manny0730.dango.data.profile.AniListProfileApi
import com.manny0730.dango.data.profile.MalProfileApi
import java.io.IOException
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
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

    fun createMalListApi(okHttpClient: OkHttpClient): MalListApi =
        createRetrofit(MAL_API_BASE_URL, okHttpClient).create(MalListApi::class.java)

    fun createAniListListApi(okHttpClient: OkHttpClient): AniListListApi =
        createRetrofit(ANILIST_GRAPHQL_BASE_URL, okHttpClient).create(AniListListApi::class.java)

    fun createMalCatalogApi(okHttpClient: OkHttpClient): MalCatalogApi =
        createRetrofit(MAL_API_BASE_URL, okHttpClient).create(MalCatalogApi::class.java)

    fun createAniListCatalogApi(okHttpClient: OkHttpClient): AniListCatalogApi =
        createRetrofit(ANILIST_GRAPHQL_BASE_URL, okHttpClient).create(AniListCatalogApi::class.java)

    fun createMalProfileApi(okHttpClient: OkHttpClient): MalProfileApi =
        createRetrofit(MAL_API_BASE_URL, okHttpClient).create(MalProfileApi::class.java)

    fun createAniListProfileApi(okHttpClient: OkHttpClient): AniListProfileApi =
        createRetrofit(ANILIST_GRAPHQL_BASE_URL, okHttpClient).create(AniListProfileApi::class.java)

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
        private val remainingRequests = AtomicInteger(Int.MAX_VALUE)
        private val resetAtEpochMillis = AtomicLong(0L)

        override fun intercept(chain: Interceptor.Chain): Response {
            val remaining = remainingRequests.get()
            val resetMillis = resetAtEpochMillis.get()
            val now = System.currentTimeMillis()
            if (remaining <= PROACTIVE_THROTTLE_THRESHOLD && resetMillis > now) {
                val delayMillis = (resetMillis - now).coerceAtMost(MAX_PROACTIVE_DELAY_MILLIS)
                if (delayMillis > 0L) {
                    try {
                        Thread.sleep(delayMillis)
                    } catch (_: InterruptedException) {
                        Thread.currentThread().interrupt()
                    }
                }
            }

            val response = chain.proceed(chain.request())

            response.header("X-RateLimit-Remaining")?.toIntOrNull()?.let { headerRemaining ->
                remainingRequests.set(headerRemaining)
            }
            response.header("X-RateLimit-Reset")?.toLongOrNull()?.let { resetEpochSec ->
                resetAtEpochMillis.set(resetEpochSec * 1000L)
            }

            if (response.code == 429) {
                val retryAfter = response.header("Retry-After")
                    ?.toIntOrNull()
                    ?.coerceIn(1, MAX_RETRY_AFTER_SECONDS)
                    ?: DEFAULT_RETRY_AFTER_SECONDS
                remainingRequests.set(0)
                resetAtEpochMillis.set(System.currentTimeMillis() + (retryAfter * 1000L))
                response.close()
                throw RateLimitException(retryAfter)
            }
            return response
        }

        private companion object {
            const val PROACTIVE_THROTTLE_THRESHOLD = 2
            const val MAX_PROACTIVE_DELAY_MILLIS = 3_000L
        }
    }
}
