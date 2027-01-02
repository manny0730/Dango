package com.manny0730.dango.data.catalog

import com.manny0730.dango.core.database.MediaTypeKind
import com.manny0730.dango.core.database.ProviderAnimeEntryEntity
import com.manny0730.dango.core.database.UnifiedWatchStatus
import com.manny0730.dango.core.network.NetworkFactory
import com.manny0730.dango.core.network.RateLimitException
import com.manny0730.dango.core.security.AniListSession
import com.manny0730.dango.core.security.AuthProvider
import com.manny0730.dango.core.security.MalSession
import com.manny0730.dango.core.security.SessionStore
import com.manny0730.dango.core.security.StoredSessions
import com.manny0730.dango.core.security.UserProfile
import com.manny0730.dango.data.auth.AniListApi
import com.manny0730.dango.data.auth.AniListViewerResponseDto
import com.manny0730.dango.data.auth.AuthRepository
import com.manny0730.dango.data.auth.GraphQlRequest
import com.manny0730.dango.data.auth.MalAuthApi
import com.manny0730.dango.data.auth.MalTokenResponseDto
import com.manny0730.dango.data.auth.MalUserApi
import com.manny0730.dango.data.auth.MalUserDto
import com.manny0730.dango.data.auth.PendingOAuthStore
import com.manny0730.dango.data.list.GraphQlVariablesRequest
import com.manny0730.dango.data.list.LinkedProviderPart
import com.manny0730.dango.data.list.ReconciledWatchlistItem
import com.manny0730.dango.data.list.WatchlistMode
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import retrofit2.HttpException
import retrofit2.Response

@OptIn(ExperimentalCoroutinesApi::class)
class CatalogDtosAndRepositoryTest {

    private val testDispatcher = StandardTestDispatcher()

    @Test
    fun malSearchAndDetailJson_deserializesAnimeAndMangaWithAlternativeTitlesSynopsisAndMyListStatus() {
        val animeSearchJson = """
            {
              "data": [
                {
                  "node": {
                    "id": 52991,
                    "title": "Sousou no Frieren",
                    "main_picture": {
                      "medium": "https://cdn.myanimelist.net/images/anime/1015/138006.jpg",
                      "large": "https://cdn.myanimelist.net/images/anime/1015/138006l.jpg"
                    },
                    "alternative_titles": {
                      "en": "Frieren: Beyond Journey's End",
                      "ja": "葬送のフリーレン"
                    },
                    "num_episodes": 28,
                    "mean": 9.31,
                    "media_type": "tv",
                    "status": "finished_airing",
                    "synopsis": "During their decade-long quest to defeat the Demon King...",
                    "start_season": {
                      "year": 2023,
                      "season": "fall"
                    },
                    "my_list_status": {
                      "status": "watching",
                      "score": 9,
                      "num_episodes_watched": 14,
                      "is_rewatching": false,
                      "updated_at": "2026-12-01T10:00:00+00:00"
                    }
                  }
                }
              ]
            }
        """.trimIndent()

        val animeResp = NetworkFactory.sharedJson.decodeFromString(
            MalAnimeSearchResponseDto.serializer(),
            animeSearchJson,
        )
        val animeItem = CatalogDtoMapper.fromMalAnimeNode(animeResp.data.single().node)

        assertEquals(52991L, animeItem.providerMediaId)
        assertEquals("Frieren: Beyond Journey's End", animeItem.primaryTitle)
        assertEquals("Sousou no Frieren", animeItem.alternativeTitle)
        assertEquals(28, animeItem.totalUnits)
        assertEquals("fall", animeItem.season)
        assertEquals(2023, animeItem.seasonYear)
        assertEquals("During their decade-long quest to defeat the Demon King...", animeItem.synopsis)
        assertTrue(animeItem.isInUserList)
        assertEquals(UnifiedWatchStatus.WATCHING, animeItem.userListStatus)
        assertEquals(14, animeItem.userProgress)

        val mangaSearchJson = """
            {
              "data": [
                {
                  "node": {
                    "id": 136210,
                    "title": "Sudachi no Maoujou",
                    "main_picture": {
                      "large": "https://cdn.myanimelist.net/images/manga/1/250000l.jpg"
                    },
                    "alternative_titles": {
                      "en": "The Fledgling Demon Lord's Starter Shop",
                      "ja": "すだちの魔王城"
                    },
                    "num_chapters": 42,
                    "num_volumes": 8,
                    "mean": 7.64,
                    "media_type": "manga",
                    "status": "currently_publishing",
                    "synopsis": "A starter-town item shopkeeper tries to keep business alive.",
                    "start_date": "2021-10-06",
                    "authors": [
                      {
                        "node": { "id": 100, "first_name": "Makoto", "last_name": "Morishita" },
                        "role": "Story & Art"
                      }
                    ],
                    "my_list_status": {
                      "status": "reading",
                      "score": 8,
                      "num_volumes_read": 3,
                      "num_chapters_read": 19,
                      "is_rereading": false
                    }
                  }
                }
              ]
            }
        """.trimIndent()

        val mangaResp = NetworkFactory.sharedJson.decodeFromString(
            MalMangaSearchResponseDto.serializer(),
            mangaSearchJson,
        )
        val mangaNode = mangaResp.data.single().node
        val mangaItem = CatalogDtoMapper.fromMalMangaNode(mangaNode)
        val mangaDetail = CatalogDtoMapper.toMalMangaDetail(mangaNode)

        assertEquals(136210L, mangaItem.providerMediaId)
        assertEquals("The Fledgling Demon Lord's Starter Shop", mangaItem.primaryTitle)
        assertEquals("Sudachi no Maoujou", mangaItem.alternativeTitle)
        assertEquals(42, mangaItem.totalUnits)
        assertEquals(8, mangaItem.totalVolumes)
        assertEquals(2021, mangaItem.seasonYear)
        assertTrue(mangaItem.isInUserList)
        assertEquals(19, mangaItem.userProgress)
        assertEquals(listOf("Makoto Morishita"), mangaDetail.creators)
    }

    @Test
    fun aniListSearchAndDetailJson_stripsHtmlAndSelectsAllTimeRatedGlobalRank() {
        val detailJson = """
            {
              "data": {
                "Media": {
                  "id": 154587,
                  "idMal": 52991,
                  "title": {
                    "romaji": "Sousou no Frieren",
                    "english": "Frieren: Beyond Journey's End",
                    "native": "葬送のフリーレン"
                  },
                  "coverImage": {
                    "extraLarge": "https://s4.anilist.co/file/anilistcdn/media/anime/cover/large/frieren.jpg",
                    "large": "https://s4.anilist.co/file/anilistcdn/media/anime/cover/medium/frieren.jpg"
                  },
                  "format": "TV",
                  "status": "FINISHED",
                  "season": "FALL",
                  "seasonYear": 2023,
                  "episodes": 28,
                  "averageScore": 91,
                  "popularity": 340000,
                  "rankings": [
                    { "rank": 1, "type": "POPULAR", "allTime": false },
                    { "rank": 1, "type": "RATED", "allTime": false },
                    { "rank": 3, "type": "RATED", "allTime": true }
                  ],
                  "genres": ["Adventure", "Drama", "Fantasy"],
                  "studios": {
                    "edges": [
                      { "isMain": false, "node": { "name": "Aniplex" } },
                      { "isMain": true, "node": { "name": "MADHOUSE" } }
                    ]
                  },
                  "description": "The adventure is over.<br><br><i>Frieren</i> &amp; friends reflect on &#039;time&#039;."
                }
              }
            }
        """.trimIndent()

        val resp = NetworkFactory.sharedJson.decodeFromString(
            AniListMediaDetailResponseDto.serializer(),
            detailJson,
        )
        val media = resp.data!!.media!!
        val catalogItem = CatalogDtoMapper.fromAniListMedia(media, MediaTypeKind.ANIME)
        val overviewDetail = CatalogDtoMapper.toAniListDetail(media, MediaTypeKind.ANIME)

        assertEquals(52991L, catalogItem.idMal)
        assertEquals(
            "The adventure is over.\n\nFrieren & friends reflect on 'time'.",
            catalogItem.synopsis,
        )
        assertEquals(
            "The adventure is over.\n\nFrieren & friends reflect on 'time'.",
            overviewDetail.synopsis,
        )
        assertEquals(3, overviewDetail.globalRank)
        assertEquals(listOf("MADHOUSE"), overviewDetail.creators)
        assertEquals(listOf("Adventure", "Drama", "Fantasy"), overviewDetail.genres)
        assertEquals(9.1, overviewDetail.communityScore10!!, 0.001)
    }

    @Test
    fun repository_enforcesMalGuardRefreshes401AndFallsBackToMalWhenAniListRateLimited() = runTest(testDispatcher) {
        val sessionStore = TestSessionStore()
        var malSearchCalls = 0
        var failFirstMal401 = true
        var malDetailCalls = 0

        val malCatalogApi = object : MalCatalogApi {
            override suspend fun searchAnime(
                authorization: String?,
                clientId: String?,
                query: String,
                limit: Int,
                nsfw: Boolean,
                fields: String,
            ): MalAnimeSearchResponseDto {
                malSearchCalls++
                if (failFirstMal401) {
                    failFirstMal401 = false
                    throw HttpException(
                        Response.error<Any>(401, "Unauthorized".toResponseBody("text/plain".toMediaType())),
                    )
                }
                assertEquals("Bearer mal_access_refreshed", authorization)
                assertNull(clientId)
                return MalAnimeSearchResponseDto(
                    data = listOf(
                        MalAnimeSearchItemDto(
                            node = MalAnimeCatalogNodeDto(
                                id = 52991L,
                                title = "Sousou no Frieren",
                                numEpisodes = 28,
                            ),
                        ),
                    ),
                )
            }

            override suspend fun searchManga(
                authorization: String?,
                clientId: String?,
                query: String,
                limit: Int,
                nsfw: Boolean,
                fields: String,
            ): MalMangaSearchResponseDto = MalMangaSearchResponseDto()

            override suspend fun getAnimeDetail(
                authorization: String?,
                clientId: String?,
                animeId: Long,
                fields: String,
            ): MalAnimeCatalogNodeDto {
                malDetailCalls++
                return MalAnimeCatalogNodeDto(
                    id = animeId,
                    title = "Sousou no Frieren",
                    numEpisodes = 28,
                    rank = 1,
                    mean = 9.31,
                    synopsis = "Fallback synopsis from MAL",
                )
            }

            override suspend fun getMangaDetail(
                authorization: String?,
                clientId: String?,
                mangaId: Long,
                fields: String,
            ): MalMangaCatalogNodeDto = error("Unused")

            override suspend fun getSeasonalAnime(
                authorization: String?,
                clientId: String?,
                year: Int,
                season: String,
                sort: String,
                limit: Int,
                offset: Int,
                nsfw: Boolean,
                fields: String,
            ): MalAnimeSearchResponseDto = MalAnimeSearchResponseDto()

            override suspend fun getAnimeRanking(
                authorization: String?,
                clientId: String?,
                rankingType: String,
                limit: Int,
                offset: Int,
                nsfw: Boolean,
                fields: String,
            ): MalAnimeRankingResponseDto = MalAnimeRankingResponseDto()

            override suspend fun getMangaRanking(
                authorization: String?,
                clientId: String?,
                rankingType: String,
                limit: Int,
                offset: Int,
                nsfw: Boolean,
                fields: String,
            ): MalMangaRankingResponseDto = MalMangaRankingResponseDto()
        }

        val alCatalogApi = object : AniListCatalogApi {
            override suspend fun searchMedia(
                authorization: String?,
                request: GraphQlVariablesRequest,
            ): AniListCatalogSearchResponseDto = AniListCatalogSearchResponseDto()

            override suspend fun getDiscoverAnimeBatch(
                authorization: String?,
                request: GraphQlVariablesRequest,
            ): AniListDiscoverAnimeBatchResponseDto = AniListDiscoverAnimeBatchResponseDto()

            override suspend fun getDiscoverMangaBatch(
                authorization: String?,
                request: GraphQlVariablesRequest,
            ): AniListDiscoverMangaBatchResponseDto = AniListDiscoverMangaBatchResponseDto()

            override suspend fun queryAiringSchedules(
                authorization: String?,
                request: GraphQlVariablesRequest,
            ): AniListAiringScheduleResponseDto = AniListAiringScheduleResponseDto()

            override suspend fun getMediaDetail(
                authorization: String?,
                request: GraphQlVariablesRequest,
            ): AniListMediaDetailResponseDto {
                throw RateLimitException(20)
            }
        }

        val authRepo = AuthRepository(
            sessionStore = sessionStore,
            malAuthApi = object : MalAuthApi {
                override suspend fun exchangeAuthorizationCode(
                    clientId: String,
                    grantType: String,
                    code: String,
                    codeVerifier: String,
                    redirectUri: String,
                ): MalTokenResponseDto = error("Unused")

                override suspend fun refreshAccessToken(
                    clientId: String,
                    grantType: String,
                    refreshToken: String,
                ): MalTokenResponseDto = MalTokenResponseDto(
                    tokenType = "Bearer",
                    expiresIn = 3600L,
                    accessToken = "mal_access_refreshed",
                    refreshToken = "mal_refresh_refreshed",
                )
            },
            malUserApi = object : MalUserApi {
                override suspend fun getCurrentUser(authorization: String, fields: String): MalUserDto =
                    error("Unused")
            },
            aniListApi = object : AniListApi {
                override suspend fun queryViewer(
                    authorization: String,
                    request: GraphQlRequest,
                ): AniListViewerResponseDto = error("Unused")
            },
            pendingOAuthStore = PendingOAuthStore(),
            malClientId = "mal_client_test",
            aniListClientId = "al_client_test",
            ioDispatcher = testDispatcher,
        )

        val repo = CatalogSearchRepository(
            sessionStore = sessionStore,
            authRepository = authRepo,
            malCatalogApi = malCatalogApi,
            aniListCatalogApi = alCatalogApi,
            malClientId = "mal_client_test",
            ioDispatcher = testDispatcher,
        )

        // 2-char Latin query is rejected locally before hitting MAL API.
        assertEquals(
            CatalogSearchResult.QueryTooShort,
            repo.searchCatalog(AuthProvider.MAL, MediaTypeKind.ANIME, "ab"),
        )
        assertEquals(0, malSearchCalls)

        // Valid query triggers 401 refresh and retries with refreshed Bearer token.
        val searchOutcome = repo.searchCatalog(AuthProvider.MAL, MediaTypeKind.ANIME, "Frieren")
        assertTrue(searchOutcome is CatalogSearchResult.Success)
        assertEquals(1, (searchOutcome as CatalogSearchResult.Success).items.size)
        assertEquals(2, malSearchCalls)

        // Merged Mode overview prefers AniList, then falls back cleanly to MAL on 429 and caches.
        val malEntry = ProviderAnimeEntryEntity(
            provider = AuthProvider.MAL,
            mediaTypeKind = MediaTypeKind.ANIME,
            providerMediaId = 52991L,
            idMal = 52991L,
            titleRomaji = "Sousou no Frieren",
            totalEpisodes = 28,
            userStatus = UnifiedWatchStatus.WATCHING,
            progress = 10,
            scoreRaw = 9.0,
            scoreNormalized10 = 9.0,
        )
        val alEntry = malEntry.copy(provider = AuthProvider.ANILIST, providerMediaId = 154587L)
        val reconciled = ReconciledWatchlistItem(
            groupId = "auto:ANIME:mal:52991",
            mediaTypeKind = MediaTypeKind.ANIME,
            displayTitle = "Sousou no Frieren",
            coverUrl = null,
            effectiveStatus = UnifiedWatchStatus.WATCHING,
            effectiveProgress = 10,
            effectiveTotalEpisodes = 28,
            effectiveScoreNormalized10 = 9.0,
            effectiveIsRewatching = false,
            updatedAtEpochSec = 100L,
            primaryDisplayProvider = AuthProvider.ANILIST,
            malParts = listOf(LinkedProviderPart(malEntry)),
            anilistParts = listOf(LinkedProviderPart(alEntry)),
            mismatch = null,
            isManualOverride = false,
            isExplicitlyUnlinked = false,
            hasPendingSync = false,
            singleSourceProvider = null,
        )

        val detailFirst = repo.fetchOverviewDetail(reconciled, WatchlistMode.MERGED)
        assertTrue(detailFirst is MediaDetailResult.Success)
        assertEquals(AuthProvider.MAL, (detailFirst as MediaDetailResult.Success).detail.provider)
        assertEquals("Fallback synopsis from MAL", detailFirst.detail.synopsis)
        assertEquals(1, malDetailCalls)

        // Second call hits in-memory MAL detail cache (no extra MAL network call).
        val detailCached = repo.getMediaDetail(AuthProvider.MAL, MediaTypeKind.ANIME, 52991L)
        assertTrue(detailCached is MediaDetailResult.Success)
        assertEquals(1, malDetailCalls)
        assertFalse(detailCached is MediaDetailResult.NetworkError)
    }

    @Test
    fun discoverBrowseDtos_deserializeMalSeasonalRankingAndAniListQueries() {
        val malRankingJson = """
            {
              "data": [
                {
                  "node": {
                    "id": 57334,
                    "title": "Dandadan",
                    "main_picture": { "large": "https://cdn.myanimelist.net/dandadan.jpg" },
                    "alternative_titles": { "en": "DAN DA DAN" },
                    "num_episodes": 12,
                    "mean": 8.51,
                    "media_type": "tv",
                    "status": "currently_airing",
                    "start_season": { "year": 2024, "season": "fall" }
                  },
                  "ranking": { "rank": 1 }
                }
              ]
            }
        """.trimIndent()
        val malAnimeRanking = NetworkFactory.sharedJson.decodeFromString(
            MalAnimeRankingResponseDto.serializer(),
            malRankingJson,
        )
        assertEquals(1, malAnimeRanking.data.single().ranking?.rank)
        val rankedAnime = CatalogDtoMapper.fromMalAnimeNode(malAnimeRanking.data.single().node)
        assertEquals(57334L, rankedAnime.providerMediaId)
        assertEquals("DAN DA DAN", rankedAnime.primaryTitle)

        val malMangaRankingJson = """
            {
              "data": [
                {
                  "node": {
                    "id": 2,
                    "title": "Berserk",
                    "num_chapters": 376,
                    "num_volumes": 42,
                    "mean": 9.47,
                    "media_type": "manga",
                    "status": "currently_publishing"
                  },
                  "ranking": { "rank": 1 }
                }
              ]
            }
        """.trimIndent()
        val malMangaRanking = NetworkFactory.sharedJson.decodeFromString(
            MalMangaRankingResponseDto.serializer(),
            malMangaRankingJson,
        )
        assertEquals(1, malMangaRanking.data.single().ranking?.rank)
        val rankedManga = CatalogDtoMapper.fromMalMangaNode(malMangaRanking.data.single().node)
        assertEquals(2L, rankedManga.providerMediaId)
        assertEquals(376, rankedManga.totalUnits)
        assertEquals(42, rankedManga.totalVolumes)

        val alBrowseJson = """
            {
              "data": {
                "currentSeason": {
                  "media": [
                    {
                      "id": 154587,
                      "idMal": 52991,
                      "title": { "romaji": "Sousou no Frieren", "english": "Frieren" },
                      "coverImage": { "large": "https://anilist.co/frieren.jpg" },
                      "episodes": 28,
                      "format": "TV",
                      "status": "RELEASING",
                      "season": "WINTER",
                      "seasonYear": 2027,
                      "averageScore": 91,
                      "description": "Line 1<br><i>Line 2</i>",
                      "genres": ["Fantasy"],
                      "nextAiringEpisode": { "episode": 4, "airingAt": 1900000000, "timeUntilAiring": 3600 }
                    }
                  ]
                },
                "trending": { "media": [] },
                "topAiring": { "media": [] },
                "topUpcoming": { "media": [] },
                "justAdded": {
                  "media": [
                    {
                      "id": 999901,
                      "title": { "romaji": "", "english": "   ", "native": null },
                      "coverImage": { "large": "https://anilist.co/valid.jpg" }
                    },
                    {
                      "id": 999902,
                      "title": { "romaji": "Missing Art Show" },
                      "coverImage": { "large": "https://s4.anilist.co/file/anilistcdn/media/anime/cover/medium/default.jpg" }
                    },
                    {
                      "id": 999903,
                      "title": { "romaji": "Brand New Valid Anime" },
                      "coverImage": { "large": "https://anilist.co/new.jpg" }
                    }
                  ]
                }
              }
            }
        """.trimIndent()
        val alResp = NetworkFactory.sharedJson.decodeFromString(
            AniListDiscoverAnimeBatchResponseDto.serializer(),
            alBrowseJson,
        )
        val alItem = CatalogDtoMapper.fromAniListMedia(alResp.data!!.currentSeason!!.media.single(), MediaTypeKind.ANIME)
        assertEquals(52991L, alItem.idMal)
        assertEquals(4, alItem.nextAiringEpisode)
        assertEquals(1900000000L, alItem.nextAiringAtEpochSec)
        assertEquals("Line 1\nLine 2", alItem.synopsis)

        // Pre-fallback ID_DESC stub filtering rejects blank titles and default.jpg placeholders.
        val validJustAdded = alResp.data!!.justAdded!!.media.filter(CatalogDtoMapper::isValidJustAddedCandidate)
        assertEquals(listOf(999903L), validJustAdded.map { it.id })
    }

    @Test
    fun discoverBrowse_batchesAniListIntoSingleQueryPerMediaTypeAndMapsMalOnlyShelves() = runTest(testDispatcher) {
        val sessionStore = TestSessionStore()
        var alAnimeBatchCalls = 0
        var alMangaBatchCalls = 0
        var malSeasonCalls = 0
        val malAnimeRankingsRequested = mutableListOf<Pair<String, Int>>()
        val malMangaRankingsRequested = mutableListOf<Pair<String, Int>>()
        val recordedAlAnimeRequests = mutableListOf<GraphQlVariablesRequest>()

        val malCatalogApi = object : MalCatalogApi {
            override suspend fun searchAnime(
                authorization: String?,
                clientId: String?,
                query: String,
                limit: Int,
                nsfw: Boolean,
                fields: String,
            ): MalAnimeSearchResponseDto = MalAnimeSearchResponseDto()

            override suspend fun searchManga(
                authorization: String?,
                clientId: String?,
                query: String,
                limit: Int,
                nsfw: Boolean,
                fields: String,
            ): MalMangaSearchResponseDto = MalMangaSearchResponseDto()

            override suspend fun getAnimeDetail(
                authorization: String?,
                clientId: String?,
                animeId: Long,
                fields: String,
            ): MalAnimeCatalogNodeDto {
                throw HttpException(
                    Response.error<Any>(404, "Not found".toResponseBody("text/plain".toMediaType())),
                )
            }

            override suspend fun getMangaDetail(
                authorization: String?,
                clientId: String?,
                mangaId: Long,
                fields: String,
            ): MalMangaCatalogNodeDto = error("Unused")

            override suspend fun getSeasonalAnime(
                authorization: String?,
                clientId: String?,
                year: Int,
                season: String,
                sort: String,
                limit: Int,
                offset: Int,
                nsfw: Boolean,
                fields: String,
            ): MalAnimeSearchResponseDto {
                malSeasonCalls++
                assertEquals(2027, year)
                assertEquals("spring", season)
                assertEquals(MalCatalogApi.SEASON_SORT_USERS, sort)
                return MalAnimeSearchResponseDto(
                    data = listOf(MalAnimeSearchItemDto(MalAnimeCatalogNodeDto(id = 10L, title = "Spring Show"))),
                )
            }

            override suspend fun getAnimeRanking(
                authorization: String?,
                clientId: String?,
                rankingType: String,
                limit: Int,
                offset: Int,
                nsfw: Boolean,
                fields: String,
            ): MalAnimeRankingResponseDto {
                malAnimeRankingsRequested.add(rankingType to limit)
                val items = (1..12).map { idx ->
                    MalAnimeRankingItemDto(MalAnimeCatalogNodeDto(id = idx.toLong(), title = "$rankingType #$idx"))
                }
                return MalAnimeRankingResponseDto(data = items)
            }

            override suspend fun getMangaRanking(
                authorization: String?,
                clientId: String?,
                rankingType: String,
                limit: Int,
                offset: Int,
                nsfw: Boolean,
                fields: String,
            ): MalMangaRankingResponseDto {
                malMangaRankingsRequested.add(rankingType to limit)
                val items = (1..12).map { idx ->
                    MalMangaRankingItemDto(MalMangaCatalogNodeDto(id = idx.toLong(), title = "Manga $rankingType #$idx"))
                }
                return MalMangaRankingResponseDto(data = items)
            }
        }

        fun mediaPage(prefix: String, count: Int): AniListCatalogPageDto = AniListCatalogPageDto(
            media = (1..count).map { idx ->
                AniListCatalogMediaDto(
                    id = (prefix.hashCode().toLong() and 0xFFFFL) * 100L + idx,
                    idMal = 500L + idx,
                    title = com.manny0730.dango.data.list.AniListTitleDto(romaji = "$prefix #$idx"),
                    coverImage = AniListCatalogCoverImageDto(large = "https://anilist.co/$prefix-$idx.jpg"),
                )
            },
        )

        val alCatalogApi = object : AniListCatalogApi {
            override suspend fun searchMedia(
                authorization: String?,
                request: GraphQlVariablesRequest,
            ): AniListCatalogSearchResponseDto = AniListCatalogSearchResponseDto()

            override suspend fun getDiscoverAnimeBatch(
                authorization: String?,
                request: GraphQlVariablesRequest,
            ): AniListDiscoverAnimeBatchResponseDto {
                alAnimeBatchCalls++
                recordedAlAnimeRequests.add(request)
                val stubMedia = listOf(
                    AniListCatalogMediaDto(
                        id = 1L,
                        title = com.manny0730.dango.data.list.AniListTitleDto(romaji = "  "),
                        coverImage = AniListCatalogCoverImageDto(large = "https://anilist.co/ok.jpg"),
                    ),
                    AniListCatalogMediaDto(
                        id = 2L,
                        title = com.manny0730.dango.data.list.AniListTitleDto(romaji = "No Cover"),
                        coverImage = null,
                    ),
                )
                return AniListDiscoverAnimeBatchResponseDto(
                    data = AniListDiscoverAnimeBatchDataDto(
                        currentSeason = mediaPage("season", 15),
                        trending = mediaPage("trend", 15),
                        topAiring = mediaPage("airing", 12),
                        topUpcoming = mediaPage("upcoming", 12),
                        justAdded = AniListCatalogPageDto(media = stubMedia + mediaPage("added", 23).media),
                    ),
                )
            }

            override suspend fun getDiscoverMangaBatch(
                authorization: String?,
                request: GraphQlVariablesRequest,
            ): AniListDiscoverMangaBatchResponseDto {
                alMangaBatchCalls++
                return AniListDiscoverMangaBatchResponseDto(
                    data = AniListDiscoverMangaBatchDataDto(
                        trending = mediaPage("mtrend", 15),
                        popularReleasing = mediaPage("mrel", 15),
                        topRated = mediaPage("mtop", 12),
                        justAdded = mediaPage("madd", 22),
                    ),
                )
            }

            override suspend fun queryAiringSchedules(
                authorization: String?,
                request: GraphQlVariablesRequest,
            ): AniListAiringScheduleResponseDto = AniListAiringScheduleResponseDto()

            override suspend fun getMediaDetail(
                authorization: String?,
                request: GraphQlVariablesRequest,
            ): AniListMediaDetailResponseDto = AniListMediaDetailResponseDto()
        }

        val authRepo = AuthRepository(
            sessionStore = sessionStore,
            malAuthApi = object : MalAuthApi {
                override suspend fun exchangeAuthorizationCode(
                    clientId: String,
                    grantType: String,
                    code: String,
                    codeVerifier: String,
                    redirectUri: String,
                ): MalTokenResponseDto = error("Unused")

                override suspend fun refreshAccessToken(
                    clientId: String,
                    grantType: String,
                    refreshToken: String,
                ): MalTokenResponseDto = error("Unused")
            },
            malUserApi = object : MalUserApi {
                override suspend fun getCurrentUser(authorization: String, fields: String): MalUserDto = error("Unused")
            },
            aniListApi = object : AniListApi {
                override suspend fun queryViewer(authorization: String, request: GraphQlRequest): AniListViewerResponseDto = error("Unused")
            },
            pendingOAuthStore = PendingOAuthStore(),
            malClientId = "mal_client_test",
            aniListClientId = "al_client_test",
            ioDispatcher = testDispatcher,
        )

        val springClock = Clock.fixed(Instant.parse("2027-04-10T10:00:00Z"), ZoneOffset.UTC)
        val repo = CatalogSearchRepository(
            sessionStore = sessionStore,
            authRepository = authRepo,
            malCatalogApi = malCatalogApi,
            aniListCatalogApi = alCatalogApi,
            malClientId = "mal_client_test",
            clock = springClock,
            ioDispatcher = testDispatcher,
        )

        // Single aliased AniList GraphQL call returns all 5 Anime shelves in order!
        val mergedAnime = repo.getDiscoverBrowseFeed(WatchlistMode.MERGED, MediaTypeKind.ANIME)
        assertTrue(mergedAnime is DiscoverBrowseResult.Success)
        val animeShelves = (mergedAnime as DiscoverBrowseResult.Success).feed.shelves
        assertEquals(
            listOf(
                DiscoverShelfKind.CURRENT_SEASON,
                DiscoverShelfKind.TRENDING_NOW,
                DiscoverShelfKind.TOP_10_AIRING,
                DiscoverShelfKind.TOP_10_UPCOMING,
                DiscoverShelfKind.JUST_ADDED,
            ),
            animeShelves.map { it.kind },
        )
        assertEquals(1, alAnimeBatchCalls)
        assertEquals(10, animeShelves[2].items.size)
        assertTrue(animeShelves[2].showRankBadges)
        assertEquals(10, animeShelves[3].items.size)
        assertTrue(animeShelves[3].showRankBadges)
        assertEquals(20, animeShelves[4].items.size)
        assertTrue(animeShelves[4].items.none { it.providerMediaId == 1L || it.providerMediaId == 2L })
        assertTrue(
            recordedAlAnimeRequests.single().variables["season"]?.jsonPrimitive?.content == "SPRING" &&
                recordedAlAnimeRequests.single().variables["seasonYear"]?.jsonPrimitive?.int == 2027,
        )

        // Switching to ANILIST_ONLY shares the exact same AniList cache (ZERO new calls!).
        val alOnlyAnime = repo.getDiscoverBrowseFeed(WatchlistMode.ANILIST_ONLY, MediaTypeKind.ANIME)
        assertTrue(alOnlyAnime is DiscoverBrowseResult.Success)
        assertEquals(1, alAnimeBatchCalls)

        // Single aliased AniList Manga call returns all 4 Manga shelves in order!
        val mergedManga = repo.getDiscoverBrowseFeed(WatchlistMode.MERGED, MediaTypeKind.MANGA)
        assertTrue(mergedManga is DiscoverBrowseResult.Success)
        val mangaShelves = (mergedManga as DiscoverBrowseResult.Success).feed.shelves
        assertEquals(
            listOf(
                DiscoverShelfKind.TRENDING_NOW,
                DiscoverShelfKind.POPULAR_RELEASING,
                DiscoverShelfKind.TOP_10_RATED,
                DiscoverShelfKind.JUST_ADDED,
            ),
            mangaShelves.map { it.kind },
        )
        assertEquals(1, alMangaBatchCalls)
        assertEquals(10, mangaShelves[2].items.size)
        assertTrue(mangaShelves[2].showRankBadges)
        assertEquals(20, mangaShelves[3].items.size)

        // forceRefresh bypasses cache.
        repo.getDiscoverBrowseFeed(WatchlistMode.MERGED, MediaTypeKind.ANIME, forceRefresh = true)
        assertEquals(2, alAnimeBatchCalls)

        // MAL-only Anime returns 4 shelves (omitting Just Added) with Top 10 capped cleanly.
        val malAnime = repo.getDiscoverBrowseFeed(WatchlistMode.MAL_ONLY, MediaTypeKind.ANIME)
        assertTrue(malAnime is DiscoverBrowseResult.Success)
        val malAnimeShelves = (malAnime as DiscoverBrowseResult.Success).feed.shelves
        assertEquals(
            listOf(
                DiscoverShelfKind.CURRENT_SEASON,
                DiscoverShelfKind.TRENDING_NOW,
                DiscoverShelfKind.TOP_10_AIRING,
                DiscoverShelfKind.TOP_10_UPCOMING,
            ),
            malAnimeShelves.map { it.kind },
        )
        assertEquals(1, malSeasonCalls)
        assertEquals(10, malAnimeShelves[2].items.size)
        assertTrue(malAnimeShelves[2].showRankBadges)
        assertEquals(10, malAnimeShelves[3].items.size)
        assertTrue(malAnimeShelves[3].showRankBadges)
        assertTrue((MalCatalogApi.ANIME_RANKING_AIRING to 10) in malAnimeRankingsRequested)
        assertTrue((MalCatalogApi.ANIME_RANKING_UPCOMING to 10) in malAnimeRankingsRequested)
        assertTrue((MalCatalogApi.ANIME_RANKING_POPULAR to 20) in malAnimeRankingsRequested)

        // MAL-only Manga returns 2 distinct non-overlapping shelves (Popular Manga + Top 10 Rated).
        val malManga = repo.getDiscoverBrowseFeed(WatchlistMode.MAL_ONLY, MediaTypeKind.MANGA)
        assertTrue(malManga is DiscoverBrowseResult.Success)
        val malMangaShelves = (malManga as DiscoverBrowseResult.Success).feed.shelves
        assertEquals(
            listOf(DiscoverShelfKind.POPULAR_MANGA, DiscoverShelfKind.TOP_10_RATED),
            malMangaShelves.map { it.kind },
        )
        assertEquals(10, malMangaShelves[1].items.size)
        assertTrue(malMangaShelves[1].showRankBadges)
        assertTrue((MalCatalogApi.MANGA_RANKING_POPULAR to 20) in malMangaRankingsRequested)
        assertTrue((MalCatalogApi.MANGA_RANKING_ALL to 10) in malMangaRankingsRequested)

        // MAL 404 maps to NotFound cleanly.
        assertEquals(
            MediaDetailResult.NotFound(AuthProvider.MAL),
            repo.getMediaDetail(AuthProvider.MAL, MediaTypeKind.ANIME, 999999L),
        )
        assertEquals(
            CatalogMatchLookupResult.NotFound(AuthProvider.MAL),
            repo.lookupCatalogMatchById(AuthProvider.MAL, MediaTypeKind.ANIME, 999999L),
        )

        // clearCache wipes Discover browse cache too.
        repo.clearCache()
        assertNull(repo.getCachedDiscoverBrowseFeed(WatchlistMode.MERGED, MediaTypeKind.ANIME))
    }

    private class TestSessionStore : SessionStore {
        private val state = MutableStateFlow(
            StoredSessions(
                activeProvider = AuthProvider.MAL,
                isMergedMode = true,
                malSession = MalSession(
                    accessToken = "mal_access_1",
                    refreshToken = "mal_refresh_1",
                    expiresAtEpochMillis = Long.MAX_VALUE,
                    profile = UserProfile(id = 1L, username = "MannyMal"),
                ),
                anilistSession = AniListSession(
                    accessToken = "al_token_1",
                    expiresAtEpochMillis = Long.MAX_VALUE,
                    profile = UserProfile(id = 2L, username = "MannyAL"),
                ),
            ),
        )

        override val sessions: Flow<StoredSessions> = state
        override suspend fun currentSessions(): StoredSessions = state.value
        override suspend fun saveMalSession(session: MalSession, makeActive: Boolean) {}
        override suspend fun updateMalTokens(accessToken: String, refreshToken: String, expiresAtEpochMillis: Long) {
            val existing = state.value.malSession ?: return
            state.value = state.value.copy(
                malSession = existing.copy(
                    accessToken = accessToken,
                    refreshToken = refreshToken,
                    expiresAtEpochMillis = expiresAtEpochMillis,
                ),
            )
        }

        override suspend fun saveAniListSession(session: AniListSession, makeActive: Boolean) {}
        override suspend fun updateAniListScoreFormat(scoreFormat: String) {}
        override suspend fun setActiveProvider(provider: AuthProvider) {}
        override suspend fun setMergedMode(enabled: Boolean) {}
        override suspend fun clearSession(provider: AuthProvider) {}
    }
}
