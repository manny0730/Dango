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
    private val includeAdultContentProvider: suspend () -> Boolean = { false },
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
        val includeAdultContent: Boolean,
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
        includeAdultContent: Boolean = false,
    ): DiscoverBrowseFeed? {
        val key = DiscoverBrowseCacheKey(
            effectiveCatalogProvider = discoverProviderForMode(mode),
            mediaTypeKind = mediaTypeKind,
            includeAdultContent = includeAdultContent,
        )
        return discoverBrowseCache[key]
    }

    suspend fun getDiscoverBrowseFeed(
        mode: WatchlistMode,
        mediaTypeKind: MediaTypeKind,
        forceRefresh: Boolean = false,
        includeAdultContent: Boolean? = null,
    ): DiscoverBrowseResult = withContext(ioDispatcher) {
        val effectiveAdult = includeAdultContent ?: includeAdultContentProvider()
        val effectiveProvider = discoverProviderForMode(mode)
        val cacheKey = DiscoverBrowseCacheKey(
            effectiveCatalogProvider = effectiveProvider,
            mediaTypeKind = mediaTypeKind,
            includeAdultContent = effectiveAdult,
        )
        if (!forceRefresh) {
            discoverBrowseCache[cacheKey]?.let { cached ->
                return@withContext DiscoverBrowseResult.Success(cached)
            }
        }

        val result = when (effectiveProvider) {
            AuthProvider.ANILIST -> fetchAniListDiscoverBrowse(mediaTypeKind, effectiveAdult)
            AuthProvider.MAL -> fetchMalDiscoverBrowse(mediaTypeKind, effectiveAdult)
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
        includeAdultContent: Boolean? = null,
    ): CatalogSearchResult = withContext(ioDispatcher) {
        val effectiveAdult = includeAdultContent ?: includeAdultContentProvider()
        when (provider) {
            AuthProvider.MAL -> searchMal(mediaTypeKind, query, effectiveAdult)
            AuthProvider.ANILIST -> searchAniList(mediaTypeKind, query, effectiveAdult)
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
     * Synchronously peeks [detailCache] for an already-fetched overview detail matching [item] so
     * popups like Watch Memory can render cached broadcast season on frame 0 without flicker.
     */
    fun getCachedOverviewDetail(
        item: ReconciledWatchlistItem,
        mode: WatchlistMode?,
    ): MediaOverviewDetail? {
        val targets = overviewDetailTargets(item, mode)
        for ((provider, mediaId) in targets) {
            detailCache[DetailCacheKey(provider, item.mediaTypeKind, mediaId)]?.let { return it }
        }
        return null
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
        val targets = overviewDetailTargets(item, mode)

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

    private fun overviewDetailTargets(
        item: ReconciledWatchlistItem,
        mode: WatchlistMode?,
    ): List<Pair<AuthProvider, Long>> {
        val malId = item.malParts.firstOrNull()?.entry?.providerMediaId
        val alId = item.anilistParts.firstOrNull()?.entry?.providerMediaId

        return when (mode) {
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
    }

    fun clearDiscoverBrowseCache() {
        discoverBrowseCache.clear()
    }

    fun clearCache() {
        detailCache.clear()
        discoverBrowseCache.clear()
    }

    private suspend fun fetchAniListDiscoverBrowse(
        mediaTypeKind: MediaTypeKind,
        includeAdultContent: Boolean,
    ): DiscoverBrowseResult {
        val authorization = sessionStore.currentSessions().anilistSession
            ?.accessToken
            ?.takeIf { it.isNotBlank() }
            ?.let { "Bearer $it" }

        return try {
            val shelves = when (mediaTypeKind) {
                MediaTypeKind.ANIME -> {
                    val seasonWindow = SeasonCalculator.currentSeason(clock)
                    val response = aniListCatalogApi.getDiscoverAnimeBatch(
                        authorization = authorization,
                        request = GraphQlVariablesRequest(
                            query = AniListCatalogApi.DISCOVER_ANIME_BATCH_QUERY,
                            variables = buildJsonObject {
                                put("season", seasonWindow.season.aniListName)
                                put("seasonYear", seasonWindow.year)
                                if (!includeAdultContent) {
                                    put("isAdult", false)
                                }
                            },
                        ),
                    )
                    val firstError = response.errors?.firstOrNull()
                    if (firstError != null) {
                        throw AniListGraphQlStatusException(
                            status = firstError.status,
                            message = firstError.message ?: "AniList GraphQL error",
                        )
                    }
                    val data = response.data
                    listOf(
                        DiscoverShelf(
                            kind = DiscoverShelfKind.CURRENT_SEASON,
                            items = mapAniListPage(data?.currentSeason, MediaTypeKind.ANIME),
                            seasonWindow = seasonWindow,
                        ),
                        DiscoverShelf(
                            kind = DiscoverShelfKind.TRENDING_NOW,
                            items = mapAniListPage(data?.trending, MediaTypeKind.ANIME),
                        ),
                        DiscoverShelf(
                            kind = DiscoverShelfKind.TOP_10_AIRING,
                            items = mapAniListPage(data?.topAiring, MediaTypeKind.ANIME)
                                .take(AniListCatalogApi.TOP_10_PER_PAGE),
                            showRankBadges = true,
                        ),
                        DiscoverShelf(
                            kind = DiscoverShelfKind.TOP_10_UPCOMING,
                            items = mapAniListPage(data?.topUpcoming, MediaTypeKind.ANIME)
                                .take(AniListCatalogApi.TOP_10_PER_PAGE),
                            showRankBadges = true,
                        ),
                        DiscoverShelf(
                            kind = DiscoverShelfKind.JUST_ADDED,
                            items = mapAniListJustAddedPage(data?.justAdded, MediaTypeKind.ANIME),
                        ),
                    )
                }

                MediaTypeKind.MANGA -> {
                    val response = aniListCatalogApi.getDiscoverMangaBatch(
                        authorization = authorization,
                        request = GraphQlVariablesRequest(
                            query = AniListCatalogApi.DISCOVER_MANGA_BATCH_QUERY,
                            variables = buildJsonObject {
                                if (!includeAdultContent) {
                                    put("isAdult", false)
                                }
                            },
                        ),
                    )
                    val firstError = response.errors?.firstOrNull()
                    if (firstError != null) {
                        throw AniListGraphQlStatusException(
                            status = firstError.status,
                            message = firstError.message ?: "AniList GraphQL error",
                        )
                    }
                    val data = response.data
                    listOf(
                        DiscoverShelf(
                            kind = DiscoverShelfKind.TRENDING_NOW,
                            items = mapAniListPage(data?.trending, MediaTypeKind.MANGA),
                        ),
                        DiscoverShelf(
                            kind = DiscoverShelfKind.POPULAR_RELEASING,
                            items = mapAniListPage(data?.popularReleasing, MediaTypeKind.MANGA),
                        ),
                        DiscoverShelf(
                            kind = DiscoverShelfKind.TOP_10_RATED,
                            items = mapAniListPage(data?.topRated, MediaTypeKind.MANGA)
                                .take(AniListCatalogApi.TOP_10_PER_PAGE),
                            showRankBadges = true,
                        ),
                        DiscoverShelf(
                            kind = DiscoverShelfKind.JUST_ADDED,
                            items = mapAniListJustAddedPage(data?.justAdded, MediaTypeKind.MANGA),
                        ),
                    )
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

    private fun mapAniListPage(
        page: AniListCatalogPageDto?,
        mediaTypeKind: MediaTypeKind,
    ): List<CatalogMediaItem> = page?.media
        .orEmpty()
        .map { CatalogDtoMapper.fromAniListMedia(it, mediaTypeKind) }
        .distinctBy { it.providerMediaId }

    private fun mapAniListJustAddedPage(
        page: AniListCatalogPageDto?,
        mediaTypeKind: MediaTypeKind,
    ): List<CatalogMediaItem> = page?.media
        .orEmpty()
        .asSequence()
        .filter(CatalogDtoMapper::isValidJustAddedCandidate)
        .map { CatalogDtoMapper.fromAniListMedia(it, mediaTypeKind) }
        .distinctBy { it.providerMediaId }
        .take(AniListCatalogApi.DEFAULT_BROWSE_PER_PAGE)
        .toList()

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
                    val popularDeferred = async {
                        val response = executeMalCatalogCall { authorization, clientId ->
                            malCatalogApi.getAnimeRanking(
                                authorization = authorization,
                                clientId = clientId,
                                rankingType = MalCatalogApi.ANIME_RANKING_POPULAR,
                                limit = MalCatalogApi.DEFAULT_BROWSE_LIMIT,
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
                                limit = MalCatalogApi.TOP_10_LIMIT,
                                nsfw = includeNsfwMal,
                            )
                        }
                        response.data
                            .map { CatalogDtoMapper.fromMalAnimeNode(it.node) }
                            .distinctBy { it.providerMediaId }
                            .take(MalCatalogApi.TOP_10_LIMIT)
                    }
                    val upcomingDeferred = async {
                        val response = executeMalCatalogCall { authorization, clientId ->
                            malCatalogApi.getAnimeRanking(
                                authorization = authorization,
                                clientId = clientId,
                                rankingType = MalCatalogApi.ANIME_RANKING_UPCOMING,
                                limit = MalCatalogApi.TOP_10_LIMIT,
                                nsfw = includeNsfwMal,
                            )
                        }
                        response.data
                            .map { CatalogDtoMapper.fromMalAnimeNode(it.node) }
                            .distinctBy { it.providerMediaId }
                            .take(MalCatalogApi.TOP_10_LIMIT)
                    }
                    // MAL v2 has no newest-added (ID_DESC) sort; omit Just Added cleanly so all
                    // cards stay backed by verified MAL IDs.
                    listOf(
                        DiscoverShelf(
                            kind = DiscoverShelfKind.CURRENT_SEASON,
                            items = seasonalDeferred.await(),
                            seasonWindow = seasonWindow,
                        ),
                        DiscoverShelf(
                            kind = DiscoverShelfKind.TRENDING_NOW,
                            items = popularDeferred.await(),
                        ),
                        DiscoverShelf(
                            kind = DiscoverShelfKind.TOP_10_AIRING,
                            items = airingDeferred.await(),
                            showRankBadges = true,
                        ),
                        DiscoverShelf(
                            kind = DiscoverShelfKind.TOP_10_UPCOMING,
                            items = upcomingDeferred.await(),
                            showRankBadges = true,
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
                                limit = MalCatalogApi.DEFAULT_BROWSE_LIMIT,
                                nsfw = includeNsfwMal,
                            )
                        }
                        response.data
                            .map { CatalogDtoMapper.fromMalMangaNode(it.node) }
                            .distinctBy { it.providerMediaId }
                    }
                    val top10RatedDeferred = async {
                        val response = executeMalCatalogCall { authorization, clientId ->
                            malCatalogApi.getMangaRanking(
                                authorization = authorization,
                                clientId = clientId,
                                rankingType = MalCatalogApi.MANGA_RANKING_ALL,
                                limit = MalCatalogApi.TOP_10_LIMIT,
                                nsfw = includeNsfwMal,
                            )
                        }
                        response.data
                            .map { CatalogDtoMapper.fromMalMangaNode(it.node) }
                            .distinctBy { it.providerMediaId }
                            .take(MalCatalogApi.TOP_10_LIMIT)
                    }
                    listOf(
                        DiscoverShelf(
                            kind = DiscoverShelfKind.POPULAR_MANGA,
                            items = popularDeferred.await(),
                        ),
                        DiscoverShelf(
                            kind = DiscoverShelfKind.TOP_10_RATED,
                            items = top10RatedDeferred.await(),
                            showRankBadges = true,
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
        includeAdultContent: Boolean,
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
                    if (!includeAdultContent) {
                        put("isAdult", false)
                    }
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
