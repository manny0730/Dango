package com.manny0730.dango.data.profile

import com.manny0730.dango.core.network.RateLimitException
import com.manny0730.dango.core.security.AuthProvider
import com.manny0730.dango.core.security.SessionStore
import com.manny0730.dango.data.auth.AuthRepository
import com.manny0730.dango.data.auth.MissingMalSessionException
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import retrofit2.HttpException

class ProfileRepository(
    private val sessionStore: SessionStore,
    private val authRepository: AuthRepository,
    private val malProfileApi: MalProfileApi,
    private val aniListProfileApi: AniListProfileApi,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) {
    private val cache = ConcurrentHashMap<AuthProvider, ProviderProfileSnapshot>()

    fun getCachedProfile(provider: AuthProvider): ProviderProfileSnapshot? = cache[provider]

    fun clearProviderCache(provider: AuthProvider) {
        cache.remove(provider)
    }

    fun clearAllCaches() {
        cache.clear()
    }

    suspend fun getProfile(
        provider: AuthProvider,
        forceRefresh: Boolean = false,
    ): ProfileFetchResult = withContext(ioDispatcher) {
        if (!forceRefresh) {
            cache[provider]?.let { cached ->
                return@withContext ProfileFetchResult.Success(cached)
            }
        }
        val result = when (provider) {
            AuthProvider.MAL -> fetchMalProfile()
            AuthProvider.ANILIST -> fetchAniListProfile()
        }
        if (result is ProfileFetchResult.Success) {
            cache[provider] = result.profile
        }
        result
    }

    private suspend fun fetchMalProfile(): ProfileFetchResult = try {
        val dto = authRepository.withMalAuthRetry { authorization ->
            malProfileApi.getUserProfile(authorization = authorization)
        }
        ProfileFetchResult.Success(ProfileDtoMapper.fromMalUserProfile(dto))
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (rateLimited: RateLimitException) {
        ProfileFetchResult.RateLimited(AuthProvider.MAL, rateLimited.retryAfterSeconds)
    } catch (http: HttpException) {
        when (http.code()) {
            401 -> ProfileFetchResult.AuthExpired(AuthProvider.MAL)
            429 -> ProfileFetchResult.RateLimited(AuthProvider.MAL, DEFAULT_RETRY_AFTER_SECONDS)
            else -> ProfileFetchResult.NetworkError(AuthProvider.MAL, "MAL HTTP ${http.code()}")
        }
    } catch (_: MissingMalSessionException) {
        ProfileFetchResult.AuthExpired(AuthProvider.MAL)
    } catch (io: IOException) {
        ProfileFetchResult.NetworkError(AuthProvider.MAL, io.message ?: "Network error")
    } catch (exception: Exception) {
        ProfileFetchResult.NetworkError(AuthProvider.MAL, exception.message ?: "MAL profile failed")
    }

    private suspend fun fetchAniListProfile(): ProfileFetchResult {
        val session = sessionStore.currentSessions().anilistSession
            ?: return ProfileFetchResult.AuthExpired(AuthProvider.ANILIST)

        return try {
            val response = aniListProfileApi.queryFullViewer(
                authorization = "Bearer ${session.accessToken}",
            )
            val firstError = response.errors?.firstOrNull()
            if (firstError != null) {
                return when (firstError.status) {
                    401 -> ProfileFetchResult.AuthExpired(AuthProvider.ANILIST)
                    429 -> ProfileFetchResult.RateLimited(AuthProvider.ANILIST, DEFAULT_RETRY_AFTER_SECONDS)
                    else -> ProfileFetchResult.NetworkError(
                        AuthProvider.ANILIST,
                        firstError.message ?: "AniList profile error",
                    )
                }
            }
            val viewer = response.data?.viewer
                ?: return ProfileFetchResult.NetworkError(AuthProvider.ANILIST, "Empty viewer response")

            viewer.mediaListOptions?.scoreFormat
                ?.takeIf { it.isNotBlank() && it != session.profile.scoreFormat }
                ?.let { sessionStore.updateAniListScoreFormat(it) }

            ProfileFetchResult.Success(ProfileDtoMapper.fromAniListFullViewer(viewer))
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (rateLimited: RateLimitException) {
            ProfileFetchResult.RateLimited(AuthProvider.ANILIST, rateLimited.retryAfterSeconds)
        } catch (http: HttpException) {
            when (http.code()) {
                401 -> ProfileFetchResult.AuthExpired(AuthProvider.ANILIST)
                429 -> ProfileFetchResult.RateLimited(AuthProvider.ANILIST, DEFAULT_RETRY_AFTER_SECONDS)
                else -> ProfileFetchResult.NetworkError(AuthProvider.ANILIST, "AniList HTTP ${http.code()}")
            }
        } catch (io: IOException) {
            ProfileFetchResult.NetworkError(AuthProvider.ANILIST, io.message ?: "Network error")
        } catch (exception: Exception) {
            ProfileFetchResult.NetworkError(
                AuthProvider.ANILIST,
                exception.message ?: "AniList profile failed",
            )
        }
    }

    private companion object {
        const val DEFAULT_RETRY_AFTER_SECONDS = 30
    }
}
