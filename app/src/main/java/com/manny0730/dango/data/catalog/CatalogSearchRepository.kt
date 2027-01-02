package com.manny0730.dango.data.catalog

import com.manny0730.dango.core.database.MediaTypeKind
import com.manny0730.dango.core.network.RateLimitException
import com.manny0730.dango.core.security.AuthProvider
import com.manny0730.dango.core.security.SessionStore
import com.manny0730.dango.data.auth.AuthRepository
import com.manny0730.dango.data.auth.MissingMalSessionException
import com.manny0730.dango.data.list.GraphQlVariablesRequest
import com.manny0730.dango.data.list.ReconciledWatchlistItem
import com.manny0730.dango.data.list.WatchlistMode
import java.io.IOException
import java.time.Clock
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import retrofit2.HttpException

class CatalogSearchRepository(
    private val sessionStore: SessionStore,
    private val authRepository: AuthRepository,
    private val malCatalogApi: MalCatalogApi,
    private val aniListCatalogApi: AniListCatalogApi,
    private val malClientId: String,
    private val clock: Clock = Clock.systemDefaultZone(),
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) {
    private data class DetailCacheKey(
        val provider: AuthProvider,
        val mediaTypeKind: MediaTypeKind,
        val providerMediaId: Long,
    )

    private data class DiscoverBrowseCacheKey(
        val effectiveCatalogProvider: AuthProvider,
        val mediaTypeKind: MediaTypeKind,
    )

    private val detailCache = ConcurrentHashMap<DetailCacheKey, MediaOverviewDetail>()
    private val discoverBrowseCache = ConcurrentHashMap<DiscoverBrowseCacheKey, DiscoverBrowseFeed>()

    fun discoverProviderForMode(mode: WatchlistMode): AuthProvider = when (mode) {
        WatchlistMode.MAL_ONLY -> AuthProvider.MAL
        WatchlistMode.ANILIST_ONLY, WatchlistMode.MERGED -> AuthProvider.ANILIST
    }

    fun getCachedDiscoverBrowseFeed(
        mode: WatchlistMode,
        mediaTypeKind: MediaTypeKind,
    ): DiscoverBrowseFeed? {
        val key = DiscoverBrowseCacheKey(
            effectiveCatalogProvider = discoverProviderForMode(mode),
            mediaTypeKind = mediaTypeKind,
        )
        return discoverBrowseCache[key]
    }

    suspend fun getDiscoverBrowseFeed(
        mode: WatchlistMode,
        mediaTypeKind: MediaTypeKind,
        forceRefresh: Boolean = false,
        includeNsfwMal: Boolean = true,
    ): DiscoverBrowseResult = withContext(ioDispatcher) {
        val effectiveProvider = discoverProviderForMode(mode)
        val cacheKey = DiscoverBrowseCacheKey(
            effectiveCatalogProvider = effectiveProvider,
            mediaTypeKind = mediaTypeKind,
        )
        if (!forceRefresh) {
            discoverBrowseCache[cacheKey]?.let { cached ->
                return@withContext DiscoverBrowseResult.Success(cached)
            }
        }

        val result = when (effectiveProvider) {
            AuthProvider.ANILIST -> fetchAniListDiscoverBrowse(mediaTypeKind)
            AuthProvider.MAL -> fetchMalDiscoverBrowse(mediaTypeKind, includeNsfwMal)
        }
        if (result is DiscoverBrowseResult.Success) {
            discoverBrowseCache[cacheKey] = result.feed
        }
        result
    }

    suspend fun lookupCatalogMatchById(
        provider: AuthProvider,
        mediaTypeKind: MediaTypeKind,
        providerMediaId: Long,
        forceRefresh: Boolean = false,
    ): CatalogMatchLookupResult = when (
        val detailResult = getMediaDetail(
            provider = provider,
            mediaTypeKind = mediaTypeKind,
            providerMediaId = providerMediaId,
            forceRefresh = forceRefresh,
        )
    ) {
        is MediaDetailResult.Success -> CatalogMatchLookupResult.Found(
            CatalogDtoMapper.toCatalogMediaItem(detailResult.detail),
        )

        is MediaDetailResult.NotFound -> CatalogMatchLookupResult.NotFound(detailResult.provider)
        is MediaDetailResult.RateLimited -> CatalogMatchLookupResult.RateLimited(
            detailResult.provider,
            detailResult.retryAfterSeconds,
        )

        is MediaDetailResult.AuthExpired -> CatalogMatchLookupResult.AuthExpired(detailResult.provider)
        is MediaDetailResult.NetworkError -> CatalogMatchLookupResult.NetworkError(
            detailResult.provider,
            detailResult.message,
        )
    }

    suspend fun searchCatalog(
        provider: AuthProvider,
        mediaTypeKind: MediaTypeKind,
        query: String,
        includeNsfwMal: Boolean = true,
    ): CatalogSearchResult = withContext(ioDispatcher) {
        when (provider) {
            AuthProvider.MAL -> searchMal(mediaTypeKind, query, includeNsfwMal)
            AuthProvider.ANILIST -> searchAniList(mediaTypeKind, query)
        }
    }

    suspend fun getMediaDetail(
        provider: AuthProvider,
        mediaTypeKind: MediaTypeKind,
        providerMediaId: Long,
        forceRefresh: Boolean = false,
    ): MediaDetailResult = withContext(ioDispatcher) {
        val cacheKey = DetailCacheKey(provider, mediaTypeKind, providerMediaId)
        if (!forceRefresh) {
            detailCache[cacheKey]?.let { cached ->
                return@withContext MediaDetailResult.Success(cached)
            }
        }

        val result = when (provider) {
            AuthProvider.MAL -> fetchMalDetail(mediaTypeKind, providerMediaId)
            AuthProvider.ANILIST -> fetchAniListDetail(mediaTypeKind, providerMediaId)
        }
        if (result is MediaDetailResult.Success) {
            cacheDetail(cacheKey, result.detail)
        }
        result
    }

    /**
     * Fetches rich overview details for a tracked watchlist item.
     * In Merged Mode, prefers AniList when linked (for airing countdowns and structured metadata)
     * and falls back automatically to MAL if AniList fails or is rate-limited.
     */
    suspend fun fetchOverviewDetail(
        item: ReconciledWatchlistItem,
        mode: WatchlistMode?,
        forceRefresh: Boolean = false,
    ): MediaDetailResult {
        val malId = item.malParts.firstOrNull()?.entry?.providerMediaId
        val alId = item.anilistParts.firstOrNull()?.entry?.providerMediaId

        val targets: List<Pair<AuthProvider, Long>> = when (mode) {
            WatchlistMode.MAL_ONLY -> listOfNotNull(
                malId?.let { AuthProvider.MAL to it },
            )

            WatchlistMode.ANILIST_ONLY -> listOfNotNull(
                alId?.let { AuthProvider.ANILIST to it },
            )

            WatchlistMode.MERGED, null -> buildList {
                if (alId != null) add(AuthProvider.ANILIST to alId)
                if (malId != null) add(AuthProvider.MAL to malId)
            }
        }

        if (targets.isEmpty()) {
            return MediaDetailResult.NetworkError(
                provider = item.primaryDisplayProvider,
                message = "No provider entry available",
            )
        }

        var firstFailure: MediaDetailResult? = null
        for ((provider, mediaId) in targets) {
            val result = getMediaDetail(
                provider = provider,
                mediaTypeKind = item.mediaTypeKind,
                providerMediaId = mediaId,
                forceRefresh = forceRefresh,
            )
            if (result is MediaDetailResult.Success) {
                return result
            }
            if (firstFailure == null) {
                firstFailure = result
            }
        }
        return firstFailure ?: MediaDetailResult.NetworkError(
            provider = item.primaryDisplayProvider,
            message = "Could not load details",
        )
    }

    fun clearCache() {
        detailCache.clear()
        discoverBrowseCache.clear()
    }

    private suspend fun fetchAniListDiscoverBrowse(
        mediaTypeKind: MediaTypeKind,
    ): DiscoverBrowseResult {
        val authorization = sessionStore.currentSessions().anilistSession
            ?.accessToken
            ?.takeIf { it.isNotBlank() }
            ?.let { "Bearer $it" }

        return try {
            val shelves = coroutineScope {
                when (mediaTypeKind) {
                    MediaTypeKind.ANIME -> {
                        val seasonWindow = SeasonCalculator.currentSeason(clock)
                        val seasonalDeferred = async {
                            queryAniListPage(
                                authorization = authorization,
                                mediaTypeKind = MediaTypeKind.ANIME,
                                request = GraphQlVariablesRequest(
                                    query = AniListCatalogApi.CURRENT_SEASON_ANIME_QUERY,
                                    variables = buildJsonObject {
                                        put("season", seasonWindow.season.aniListName)
                                        put("seasonYear", seasonWindow.year)
                                        put("page", 1)
                                        put("perPage", AniListCatalogApi.DEFAULT_BROWSE_PER_PAGE)
                                    },
                                ),
                            )
                        }
                        val trendingDeferred = async {
                            queryAniListPage(
                                authorization = authorization,
                                mediaTypeKind = MediaTypeKind.ANIME,
                                request = GraphQlVariablesRequest(
                                    query = AniListCatalogApi.TRENDING_MEDIA_QUERY,
                                    variables = buildJsonObject {
                                        put("type", MediaTypeKind.ANIME.name)
                                        put("page", 1)
                                        put("perPage", AniListCatalogApi.DEFAULT_BROWSE_PER_PAGE)
                                    },
                                ),
                            )
                        }
                        listOf(
                            DiscoverShelf(
                                kind = DiscoverShelfKind.CURRENT_SEASON,
                                items = seasonalDeferred.await(),
                                seasonWindow = seasonWindow,
                            ),
                            DiscoverShelf(
                                kind = DiscoverShelfKind.TRENDING_NOW,
                                items = trendingDeferred.await(),
                            ),
                        )
                    }

                    MediaTypeKind.MANGA -> {
                        val trendingDeferred = async {
                            queryAniListPage(
                                authorization = authorization,
                                mediaTypeKind = MediaTypeKind.MANGA,
                                request = GraphQlVariablesRequest(
                                    query = AniListCatalogApi.TRENDING_MEDIA_QUERY,
                                    variables = buildJsonObject {
                                        put("type", MediaTypeKind.MANGA.name)
                                        put("page", 1)
                                        put("perPage", AniListCatalogApi.DEFAULT_BROWSE_PER_PAGE)
                                    },
                                ),
                            )
                        }
                        val popularReleasingDeferred = async {
                            queryAniListPage(
                                authorization = authorization,
                                mediaTypeKind = MediaTypeKind.MANGA,
                                request = GraphQlVariablesRequest(
                                    query = AniListCatalogApi.POPULAR_RELEASING_MANGA_QUERY,
                                    variables = buildJsonObject {
                                        put("page", 1)
                                        put("perPage", AniListCatalogApi.DEFAULT_BROWSE_PER_PAGE)
                                    },
                                ),
                            )
                        }
                        listOf(
                            DiscoverShelf(
                                kind = DiscoverShelfKind.TRENDING_NOW,
                                items = trendingDeferred.await(),
                            ),
                            DiscoverShelf(
                                kind = DiscoverShelfKind.POPULAR_RELEASING,
                                items = popularReleasingDeferred.await(),
                            ),
                        )
                    }
                }
            }
            DiscoverBrowseResult.Success(
                DiscoverBrowseFeed(
                    provider = AuthProvider.ANILIST,
                    mediaTypeKind = mediaTypeKind,
                    shelves = shelves,
                ),
            )
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (graphQlError: AniListGraphQlStatusException) {
            when (graphQlError.status) {
                401 -> DiscoverBrowseResult.AuthExpired(AuthProvider.ANILIST)
                429 -> DiscoverBrowseResult.RateLimited(AuthProvider.ANILIST, DEFAULT_RETRY_AFTER_SECONDS)
                else -> DiscoverBrowseResult.NetworkError(AuthProvider.ANILIST, graphQlError.message ?: "AniList browse failed")
            }
        } catch (rateLimited: RateLimitException) {
            DiscoverBrowseResult.RateLimited(AuthProvider.ANILIST, rateLimited.retryAfterSeconds)
        } catch (http: HttpException) {
            when (http.code()) {
                401 -> DiscoverBrowseResult.AuthExpired(AuthProvider.ANILIST)
                429 -> DiscoverBrowseResult.RateLimited(AuthProvider.ANILIST, DEFAULT_RETRY_AFTER_SECONDS)
                else -> DiscoverBrowseResult.NetworkError(AuthProvider.ANILIST, "AniList HTTP ${http.code()}")
            }
        } catch (io: IOException) {
            DiscoverBrowseResult.NetworkError(AuthProvider.ANILIST, io.message ?: "Network error")
        } catch (exception: Exception) {
            DiscoverBrowseResult.NetworkError(AuthProvider.ANILIST, exception.message ?: "AniList browse failed")
        }
    }

    private suspend fun queryAniListPage(
        authorization: String?,
        mediaTypeKind: MediaTypeKind,
        request: GraphQlVariablesRequest,
    ): List<CatalogMediaItem> {
        val response = aniListCatalogApi.searchMedia(
            authorization = authorization,
            request = request,
        )
        val firstError = response.errors?.firstOrNull()
        if (firstError != null) {
            throw AniListGraphQlStatusException(
                status = firstError.status,
                message = firstError.message ?: "AniList GraphQL error",
            )
        }
        return response.data?.page?.media
            .orEmpty()
            .map { CatalogDtoMapper.fromAniListMedia(it, mediaTypeKind) }
            .distinctBy { it.providerMediaId }
    }

    private suspend fun fetchMalDiscoverBrowse(
        mediaTypeKind: MediaTypeKind,
        includeNsfwMal: Boolean,
    ): DiscoverBrowseResult = try {
        val shelves = coroutineScope {
            when (mediaTypeKind) {
                MediaTypeKind.ANIME -> {
                    val seasonWindow = SeasonCalculator.currentSeason(clock)
                    val seasonalDeferred = async {
                        val response = executeMalCatalogCall { authorization, clientId ->
                            malCatalogApi.getSeasonalAnime(
                                authorization = authorization,
                                clientId = clientId,
                                year = seasonWindow.year,
                                season = seasonWindow.season.malName,
                                nsfw = includeNsfwMal,
                            )
                        }
                        response.data
                            .map { CatalogDtoMapper.fromMalAnimeNode(it.node) }
                            .distinctBy { it.providerMediaId }
                    }
                    val airingDeferred = async {
                        val response = executeMalCatalogCall { authorization, clientId ->
                            malCatalogApi.getAnimeRanking(
                                authorization = authorization,
                                clientId = clientId,
                                rankingType = MalCatalogApi.ANIME_RANKING_AIRING,
                                nsfw = includeNsfwMal,
                            )
                        }
                        response.data
                            .map { CatalogDtoMapper.fromMalAnimeNode(it.node) }
                            .distinctBy { it.providerMediaId }
                    }
                    listOf(
                        DiscoverShelf(
                            kind = DiscoverShelfKind.CURRENT_SEASON,
                            items = seasonalDeferred.await(),
                            seasonWindow = seasonWindow,
                        ),
                        DiscoverShelf(
                            kind = DiscoverShelfKind.TOP_AIRING,
                            items = airingDeferred.await(),
                        ),
                    )
                }

                MediaTypeKind.MANGA -> {
                    val popularDeferred = async {
                        val response = executeMalCatalogCall { authorization, clientId ->
                            malCatalogApi.getMangaRanking(
                                authorization = authorization,
                                clientId = clientId,
                                rankingType = MalCatalogApi.MANGA_RANKING_POPULAR,
                                nsfw = includeNsfwMal,
                            )
                        }
                        response.data
                            .map { CatalogDtoMapper.fromMalMangaNode(it.node) }
                            .distinctBy { it.providerMediaId }
                    }
                    val topRankedDeferred = async {
                        val response = executeMalCatalogCall { authorization, clientId ->
                            malCatalogApi.getMangaRanking(
                                authorization = authorization,
                                clientId = clientId,
                                rankingType = MalCatalogApi.MANGA_RANKING_ALL,
                                nsfw = includeNsfwMal,
                            )
                        }
                        response.data
                            .map { CatalogDtoMapper.fromMalMangaNode(it.node) }
                            .distinctBy { it.providerMediaId }
                    }
                    listOf(
                        DiscoverShelf(
                            kind = DiscoverShelfKind.POPULAR_MANGA,
                            items = popularDeferred.await(),
                        ),
                        DiscoverShelf(
                            kind = DiscoverShelfKind.TOP_RANKED,
                            items = topRankedDeferred.await(),
                        ),
                    )
                }
            }
        }
        DiscoverBrowseResult.Success(
            DiscoverBrowseFeed(
                provider = AuthProvider.MAL,
                mediaTypeKind = mediaTypeKind,
                shelves = shelves,
            ),
        )
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (rateLimited: RateLimitException) {
        DiscoverBrowseResult.RateLimited(AuthProvider.MAL, rateLimited.retryAfterSeconds)
    } catch (http: HttpException) {
        when (http.code()) {
            401 -> DiscoverBrowseResult.AuthExpired(AuthProvider.MAL)
            429 -> DiscoverBrowseResult.RateLimited(AuthProvider.MAL, DEFAULT_RETRY_AFTER_SECONDS)
            else -> DiscoverBrowseResult.NetworkError(AuthProvider.MAL, "MAL HTTP ${http.code()}")
        }
    } catch (_: MissingMalSessionException) {
        DiscoverBrowseResult.AuthExpired(AuthProvider.MAL)
    } catch (io: IOException) {
        DiscoverBrowseResult.NetworkError(AuthProvider.MAL, io.message ?: "Network error")
    } catch (exception: Exception) {
        DiscoverBrowseResult.NetworkError(AuthProvider.MAL, exception.message ?: "MAL browse failed")
    }

    private suspend fun searchMal(
        mediaTypeKind: MediaTypeKind,
        rawQuery: String,
        includeNsfwMal: Boolean,
    ): CatalogSearchResult {
        val sanitized = CatalogQuerySanitizer.sanitizeMalQuery(rawQuery)
            ?: return CatalogSearchResult.QueryTooShort

        return try {
            val items = when (mediaTypeKind) {
                MediaTypeKind.ANIME -> {
                    val response = executeMalCatalogCall { authorization, clientId ->
                        malCatalogApi.searchAnime(
                            authorization = authorization,
                            clientId = clientId,
                            query = sanitized,
                            nsfw = includeNsfwMal,
                        )
                    }
                    response.data.map { CatalogDtoMapper.fromMalAnimeNode(it.node) }
                }

                MediaTypeKind.MANGA -> {
                    val response = executeMalCatalogCall { authorization, clientId ->
                        malCatalogApi.searchManga(
                            authorization = authorization,
                            clientId = clientId,
                            query = sanitized,
                            nsfw = includeNsfwMal,
                        )
                    }
                    response.data.map { CatalogDtoMapper.fromMalMangaNode(it.node) }
                }
            }
            CatalogSearchResult.Success(items)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (rateLimited: RateLimitException) {
            CatalogSearchResult.RateLimited(AuthProvider.MAL, rateLimited.retryAfterSeconds)
        } catch (http: HttpException) {
            when (http.code()) {
                401 -> CatalogSearchResult.AuthExpired(AuthProvider.MAL)
                429 -> CatalogSearchResult.RateLimited(AuthProvider.MAL, DEFAULT_RETRY_AFTER_SECONDS)
                else -> CatalogSearchResult.NetworkError(AuthProvider.MAL, "MAL HTTP ${http.code()}")
            }
        } catch (_: MissingMalSessionException) {
            CatalogSearchResult.AuthExpired(AuthProvider.MAL)
        } catch (io: IOException) {
            CatalogSearchResult.NetworkError(AuthProvider.MAL, io.message ?: "Network error")
        } catch (exception: Exception) {
            CatalogSearchResult.NetworkError(AuthProvider.MAL, exception.message ?: "MAL search failed")
        }
    }

    private suspend fun searchAniList(
        mediaTypeKind: MediaTypeKind,
        rawQuery: String,
    ): CatalogSearchResult {
        val sanitized = CatalogQuerySanitizer.sanitizeAniListQuery(rawQuery)
            ?: return CatalogSearchResult.QueryTooShort

        val authorization = sessionStore.currentSessions().anilistSession
            ?.accessToken
            ?.takeIf { it.isNotBlank() }
            ?.let { "Bearer $it" }

        return try {
            val request = GraphQlVariablesRequest(
                query = AniListCatalogApi.SEARCH_MEDIA_QUERY,
                variables = buildJsonObject {
                    put("search", sanitized)
                    put("type", mediaTypeKind.name)
                    put("page", 1)
                    put("perPage", AniListCatalogApi.DEFAULT_SEARCH_PER_PAGE)
                },
            )
            val response = aniListCatalogApi.searchMedia(
                authorization = authorization,
                request = request,
            )
            val firstError = response.errors?.firstOrNull()
            if (firstError != null) {
                return when (firstError.status) {
                    401 -> CatalogSearchResult.AuthExpired(AuthProvider.ANILIST)
                    429 -> CatalogSearchResult.RateLimited(AuthProvider.ANILIST, DEFAULT_RETRY_AFTER_SECONDS)
                    else -> CatalogSearchResult.NetworkError(
                        AuthProvider.ANILIST,
                        firstError.message ?: "AniList search failed",
                    )
                }
            }
            val items = response.data?.page?.media
                .orEmpty()
                .map { CatalogDtoMapper.fromAniListMedia(it, mediaTypeKind) }
            CatalogSearchResult.Success(items)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (rateLimited: RateLimitException) {
            CatalogSearchResult.RateLimited(AuthProvider.ANILIST, rateLimited.retryAfterSeconds)
        } catch (http: HttpException) {
            when (http.code()) {
                401 -> CatalogSearchResult.AuthExpired(AuthProvider.ANILIST)
                429 -> CatalogSearchResult.RateLimited(AuthProvider.ANILIST, DEFAULT_RETRY_AFTER_SECONDS)
                else -> CatalogSearchResult.NetworkError(AuthProvider.ANILIST, "AniList HTTP ${http.code()}")
            }
        } catch (io: IOException) {
            CatalogSearchResult.NetworkError(AuthProvider.ANILIST, io.message ?: "Network error")
        } catch (exception: Exception) {
            CatalogSearchResult.NetworkError(AuthProvider.ANILIST, exception.message ?: "AniList search failed")
        }
    }

    private suspend fun fetchMalDetail(
        mediaTypeKind: MediaTypeKind,
        mediaId: Long,
    ): MediaDetailResult = try {
        val detail = when (mediaTypeKind) {
            MediaTypeKind.ANIME -> {
                val node = executeMalCatalogCall { authorization, clientId ->
                    malCatalogApi.getAnimeDetail(
                        authorization = authorization,
                        clientId = clientId,
                        animeId = mediaId,
                    )
                }
                CatalogDtoMapper.toMalAnimeDetail(node)
            }

            MediaTypeKind.MANGA -> {
                val node = executeMalCatalogCall { authorization, clientId ->
                    malCatalogApi.getMangaDetail(
                        authorization = authorization,
                        clientId = clientId,
                        mangaId = mediaId,
                    )
                }
                CatalogDtoMapper.toMalMangaDetail(node)
            }
        }
        MediaDetailResult.Success(detail)
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (rateLimited: RateLimitException) {
        MediaDetailResult.RateLimited(AuthProvider.MAL, rateLimited.retryAfterSeconds)
    } catch (http: HttpException) {
        when (http.code()) {
            401 -> MediaDetailResult.AuthExpired(AuthProvider.MAL)
            404 -> MediaDetailResult.NotFound(AuthProvider.MAL)
            429 -> MediaDetailResult.RateLimited(AuthProvider.MAL, DEFAULT_RETRY_AFTER_SECONDS)
            else -> MediaDetailResult.NetworkError(AuthProvider.MAL, "MAL HTTP ${http.code()}")
        }
    } catch (_: MissingMalSessionException) {
        MediaDetailResult.AuthExpired(AuthProvider.MAL)
    } catch (io: IOException) {
        MediaDetailResult.NetworkError(AuthProvider.MAL, io.message ?: "Network error")
    } catch (exception: Exception) {
        MediaDetailResult.NetworkError(AuthProvider.MAL, exception.message ?: "MAL detail fetch failed")
    }

    private suspend fun fetchAniListDetail(
        mediaTypeKind: MediaTypeKind,
        mediaId: Long,
    ): MediaDetailResult {
        val authorization = sessionStore.currentSessions().anilistSession
            ?.accessToken
            ?.takeIf { it.isNotBlank() }
            ?.let { "Bearer $it" }

        return try {
            val request = GraphQlVariablesRequest(
                query = AniListCatalogApi.MEDIA_DETAIL_QUERY,
                variables = buildJsonObject {
                    put("id", mediaId.toInt())
                    put("type", mediaTypeKind.name)
                },
            )
            val response = aniListCatalogApi.getMediaDetail(
                authorization = authorization,
                request = request,
            )
            val firstError = response.errors?.firstOrNull()
            if (firstError != null) {
                return when (firstError.status) {
                    401 -> MediaDetailResult.AuthExpired(AuthProvider.ANILIST)
                    404 -> MediaDetailResult.NotFound(AuthProvider.ANILIST)
                    429 -> MediaDetailResult.RateLimited(AuthProvider.ANILIST, DEFAULT_RETRY_AFTER_SECONDS)
                    else -> MediaDetailResult.NetworkError(
                        AuthProvider.ANILIST,
                        firstError.message ?: "AniList detail fetch failed",
                    )
                }
            }
            val media = response.data?.media
                ?: return MediaDetailResult.NotFound(AuthProvider.ANILIST)
            MediaDetailResult.Success(CatalogDtoMapper.toAniListDetail(media, mediaTypeKind))
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (rateLimited: RateLimitException) {
            MediaDetailResult.RateLimited(AuthProvider.ANILIST, rateLimited.retryAfterSeconds)
        } catch (http: HttpException) {
            when (http.code()) {
                401 -> MediaDetailResult.AuthExpired(AuthProvider.ANILIST)
                404 -> MediaDetailResult.NotFound(AuthProvider.ANILIST)
                429 -> MediaDetailResult.RateLimited(AuthProvider.ANILIST, DEFAULT_RETRY_AFTER_SECONDS)
                else -> MediaDetailResult.NetworkError(AuthProvider.ANILIST, "AniList HTTP ${http.code()}")
            }
        } catch (io: IOException) {
            MediaDetailResult.NetworkError(AuthProvider.ANILIST, io.message ?: "Network error")
        } catch (exception: Exception) {
            MediaDetailResult.NetworkError(AuthProvider.ANILIST, exception.message ?: "AniList detail fetch failed")
        }
    }

    /**
     * Sends `Authorization: Bearer` via [AuthRepository.withMalAuthRetry] when signed into MAL so
     * `my_list_status` is returned; falls back to `X-MAL-Client-ID` for unauthenticated calls.
     */
    private suspend fun <T> executeMalCatalogCall(
        block: suspend (authorization: String?, clientId: String?) -> T,
    ): T {
        val hasMalSession = sessionStore.currentSessions().malSession != null
        return if (hasMalSession) {
            authRepository.withMalAuthRetry { authorization ->
                block(authorization, null)
            }
        } else if (malClientId.isNotBlank()) {
            block(null, malClientId)
        } else {
            throw MissingMalSessionException()
        }
    }

    private fun cacheDetail(key: DetailCacheKey, detail: MediaOverviewDetail) {
        if (detailCache.size >= MAX_CACHE_ENTRIES) {
            detailCache.keys.firstOrNull()?.let(detailCache::remove)
        }
        detailCache[key] = detail
    }

    private class AniListGraphQlStatusException(
        val status: Int?,
        override val message: String,
    ) : Exception(message)

    private companion object {
        const val DEFAULT_RETRY_AFTER_SECONDS = 30
        const val MAX_CACHE_ENTRIES = 64
    }
}

sealed interface CatalogMatchLookupResult {
    data class Found(val item: CatalogMediaItem) : CatalogMatchLookupResult
    data class NotFound(val provider: AuthProvider) : CatalogMatchLookupResult
    data class RateLimited(val provider: AuthProvider, val retryAfterSeconds: Int) : CatalogMatchLookupResult
    data class AuthExpired(val provider: AuthProvider) : CatalogMatchLookupResult
    data class NetworkError(val provider: AuthProvider, val message: String) : CatalogMatchLookupResult
}
