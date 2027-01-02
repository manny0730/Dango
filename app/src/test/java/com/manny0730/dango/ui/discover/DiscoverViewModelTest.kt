package com.manny0730.dango.ui.discover

import com.manny0730.dango.core.database.MediaLinkMapEntity
import com.manny0730.dango.core.database.MediaTypeKind
import com.manny0730.dango.core.database.PendingMutationEntity
import com.manny0730.dango.core.database.ProviderAnimeEntryEntity
import com.manny0730.dango.core.database.UnifiedWatchStatus
import com.manny0730.dango.core.database.WatchlistDao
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
import com.manny0730.dango.data.catalog.AniListAiringScheduleResponseDto
import com.manny0730.dango.data.catalog.AniListCatalogApi
import com.manny0730.dango.data.catalog.AniListCatalogCoverImageDto
import com.manny0730.dango.data.catalog.AniListCatalogMediaDto
import com.manny0730.dango.data.catalog.AniListCatalogPageDto
import com.manny0730.dango.data.catalog.AniListCatalogSearchDataDto
import com.manny0730.dango.data.catalog.AniListCatalogSearchResponseDto
import com.manny0730.dango.data.catalog.AniListDiscoverAnimeBatchDataDto
import com.manny0730.dango.data.catalog.AniListDiscoverAnimeBatchResponseDto
import com.manny0730.dango.data.catalog.AniListDiscoverMangaBatchDataDto
import com.manny0730.dango.data.catalog.AniListDiscoverMangaBatchResponseDto
import com.manny0730.dango.data.catalog.AniListMediaDetailResponseDto
import com.manny0730.dango.data.catalog.CatalogMediaItem
import com.manny0730.dango.data.catalog.CatalogSearchRepository
import com.manny0730.dango.data.catalog.MalAnimeCatalogNodeDto
import com.manny0730.dango.data.catalog.MalAnimeRankingResponseDto
import com.manny0730.dango.data.catalog.MalAnimeSearchItemDto
import com.manny0730.dango.data.catalog.MalAnimeSearchResponseDto
import com.manny0730.dango.data.catalog.MalCatalogApi
import com.manny0730.dango.data.catalog.MalMangaCatalogNodeDto
import com.manny0730.dango.data.catalog.MalMangaRankingResponseDto
import com.manny0730.dango.data.catalog.MalMangaSearchResponseDto
import com.manny0730.dango.data.list.AniListDeleteEntryDataDto
import com.manny0730.dango.data.list.AniListDeleteEntryResponseDto
import com.manny0730.dango.data.list.AniListDeletedFlagDto
import com.manny0730.dango.data.list.AniListListApi
import com.manny0730.dango.data.list.AniListMediaListCollectionDataDto
import com.manny0730.dango.data.list.AniListMediaListCollectionDto
import com.manny0730.dango.data.list.AniListMediaListCollectionResponseDto
import com.manny0730.dango.data.list.AniListSaveEntryDataDto
import com.manny0730.dango.data.list.AniListSaveEntryResponseDto
import com.manny0730.dango.data.list.AniListSavedEntryDto
import com.manny0730.dango.data.list.AniListTitleDto
import com.manny0730.dango.data.list.GraphQlVariablesRequest
import com.manny0730.dango.data.list.MalAnimeListResponseDto
import com.manny0730.dango.data.list.MalListApi
import com.manny0730.dango.data.list.MalListStatusDto
import com.manny0730.dango.data.list.MalMangaListResponseDto
import com.manny0730.dango.data.list.MalMangaListStatusDto
import com.manny0730.dango.data.list.WatchlistRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import retrofit2.HttpException
import retrofit2.Response

@OptIn(ExperimentalCoroutinesApi::class)
class DiscoverViewModelTest {

    private val testDispatcher = StandardTestDispatcher()

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun browseCachingAndModeSwitch_reusesAniListCacheBetweenMergedAndAniListOnly() = runTest(testDispatcher) {
        val env = createEnv()
        env.viewModel.onDiscoverTabActivated()
        advanceUntilIdle()

        assertEquals(1, env.aniListCatalogCalls)
        assertEquals(5, env.viewModel.uiState.value.anime.browseShelves.size)

        // Switching to Manga fetches all 4 Manga shelves in 1 single batched call.
        env.viewModel.onSelectMediaKind(MediaTypeKind.MANGA)
        advanceUntilIdle()
        assertEquals(2, env.aniListCatalogCalls)
        assertEquals(4, env.viewModel.uiState.value.manga.browseShelves.size)

        // Switching back to Anime hits cache with zero extra calls.
        env.viewModel.onSelectMediaKind(MediaTypeKind.ANIME)
        advanceUntilIdle()
        assertEquals(2, env.aniListCatalogCalls)

        // Switching from MERGED to ANILIST_ONLY shares AniList cache (zero extra calls).
        env.sessionStore.setMergedMode(false)
        env.sessionStore.setActiveProvider(AuthProvider.ANILIST)
        advanceUntilIdle()
        assertEquals(2, env.aniListCatalogCalls)
        assertEquals(5, env.viewModel.uiState.value.anime.browseShelves.size)
    }

    @Test
    fun searchDebounceAndClear_returnsImmediatelyToBrowseShelves() = runTest(testDispatcher) {
        val env = createEnv()
        env.viewModel.onDiscoverTabActivated()
        advanceUntilIdle()
        val callsAfterBrowse = env.aniListCatalogCalls

        env.viewModel.onSearchQueryChange(MediaTypeKind.ANIME, "Frieren")
        advanceTimeBy(200L)
        runCurrent()
        assertEquals(callsAfterBrowse, env.aniListCatalogCalls)

        advanceTimeBy(200L)
        advanceUntilIdle()
        assertEquals(callsAfterBrowse + 1, env.aniListCatalogCalls)
        assertTrue(env.viewModel.uiState.value.anime.isSearchMode)
        assertFalse(env.viewModel.uiState.value.anime.searchResults.isEmpty())

        // Clearing returns immediately to browse shelves.
        env.viewModel.onSearchQueryChange(MediaTypeKind.ANIME, "")
        runCurrent()
        assertFalse(env.viewModel.uiState.value.anime.isSearchMode)
        assertTrue(env.viewModel.uiState.value.anime.searchResults.isEmpty())
    }

    @Test
    fun mergedAddVerify_enforcesNonZeroProviderGuardHandles404AndCommitsManualOverride() = runTest(testDispatcher) {
        val env = createEnv(malDetailReturns404ForId = 404L)
        env.viewModel.onDiscoverTabActivated()
        advanceUntilIdle()

        // 1. Open Merged Add for an AniList item whose idMal returns 404 -> NotFound + cannot skip AniList.
        val missingMalItem = CatalogMediaItem(
            provider = AuthProvider.ANILIST,
            mediaTypeKind = MediaTypeKind.ANIME,
            providerMediaId = 155000L,
            idMal = 404L,
            titleRomaji = "Missing On MAL",
            totalUnits = 12,
        )
        env.viewModel.onOpenAddSheet(missingMalItem)
        advanceUntilIdle()

        val after404 = env.viewModel.uiState.value.addSheet as DiscoverAddSheetState.MergedVerify
        assertEquals(ProviderAutoMatchState.NotFound, after404.malAutoMatchState)
        assertNull(after404.malItem)
        assertFalse(after404.canSkipAnilist)
        assertTrue(after404.canSubmit)

        // Attempting to skip AniList when MAL is missing is ignored (prevents 0-provider state).
        env.viewModel.onToggleSkipProvider(AuthProvider.ANILIST, true)
        val afterBlockedSkip = env.viewModel.uiState.value.addSheet as DiscoverAddSheetState.MergedVerify
        assertFalse(afterBlockedSkip.isAnilistSkipped)

        // 2. User searches MAL manually, inspects candidate, and confirms override.
        env.viewModel.onStartOverrideSearch(AuthProvider.MAL)
        advanceUntilIdle()
        val searchState = env.viewModel.uiState.value.addSheet as DiscoverAddSheetState.MergedVerify
        assertEquals(AuthProvider.MAL, searchState.activeSearchProvider)
        val malCandidate = searchState.catalogSearch.remoteResults.first()

        env.viewModel.onInspectOverrideCandidate(malCandidate)
        env.viewModel.onConfirmOverrideCandidate()
        advanceUntilIdle()

        val afterOverride = env.viewModel.uiState.value.addSheet as DiscoverAddSheetState.MergedVerify
        assertNotNull(afterOverride.malItem)
        assertTrue(afterOverride.isManualOverride)
        assertTrue(afterOverride.canSkipAnilist)
        assertTrue(afterOverride.canSkipMal)

        // Skipping MAL disables skipping AniList so at least 1 provider always remains selected.
        env.viewModel.onToggleSkipProvider(AuthProvider.MAL, true)
        val malSkipped = env.viewModel.uiState.value.addSheet as DiscoverAddSheetState.MergedVerify
        assertTrue(malSkipped.isMalSkipped)
        assertFalse(malSkipped.canSkipAnilist)

        // Restore MAL and commit Add & Merge.
        env.viewModel.onToggleSkipProvider(AuthProvider.MAL, false)
        env.viewModel.onConfirmAdd()
        advanceUntilIdle()

        assertNull(env.viewModel.uiState.value.addSheet)
        val links = env.dao.getLinkMapsByMediaType(MediaTypeKind.ANIME)
        assertEquals(2, links.size)
        assertTrue(links.all { it.isManualOverride })
        assertTrue(links.all { it.mergeGroupId.startsWith("manual:") })
    }

    private data class TestEnv(
        val viewModel: DiscoverViewModel,
        val dao: InMemoryDao,
        val sessionStore: FakeSessionStore,
        val aniListCatalogCallsProvider: () -> Int,
    ) {
        val aniListCatalogCalls: Int
            get() = aniListCatalogCallsProvider()
    }

    private fun createEnv(malDetailReturns404ForId: Long? = null): TestEnv {
        val dao = InMemoryDao()
        val sessionStore = FakeSessionStore()
        var alCatalogCalls = 0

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
            malClientId = "mal_client",
            aniListClientId = "al_client",
            ioDispatcher = testDispatcher,
        )

        val watchlistRepo = WatchlistRepository(
            watchlistDao = dao,
            sessionStore = sessionStore,
            authRepository = authRepo,
            malListApi = object : MalListApi {
                override suspend fun getAnimeList(authorization: String, fields: String, limit: Int, offset: Int, nsfw: Boolean) = MalAnimeListResponseDto()
                override suspend fun getAnimeListPage(authorization: String, nextUrl: String) = MalAnimeListResponseDto()
                override suspend fun updateListStatus(
                    authorization: String,
                    animeId: Long,
                    status: String?,
                    isRewatching: Boolean?,
                    score: Int?,
                    numWatchedEpisodes: Int?,
                    startDate: String?,
                    finishDate: String?,
                ) = MalListStatusDto(status = status ?: "plan_to_watch")

                override suspend fun deleteListStatus(authorization: String, animeId: Long) = Response.success(Unit)
                override suspend fun getMangaList(authorization: String, fields: String, limit: Int, offset: Int, nsfw: Boolean) = MalMangaListResponseDto()
                override suspend fun getMangaListPage(authorization: String, nextUrl: String) = MalMangaListResponseDto()
                override suspend fun updateMangaListStatus(
                    authorization: String,
                    mangaId: Long,
                    status: String?,
                    isRereading: Boolean?,
                    score: Int?,
                    numChaptersRead: Int?,
                    numVolumesRead: Int?,
                    startDate: String?,
                    finishDate: String?,
                ) = MalMangaListStatusDto(status = status ?: "plan_to_read")

                override suspend fun deleteMangaListStatus(authorization: String, mangaId: Long) = Response.success(Unit)
            },
            aniListListApi = object : AniListListApi {
                override suspend fun queryMediaListCollection(authorization: String, request: GraphQlVariablesRequest) =
                    AniListMediaListCollectionResponseDto(AniListMediaListCollectionDataDto(AniListMediaListCollectionDto()))

                override suspend fun saveMediaListEntry(authorization: String, request: GraphQlVariablesRequest) =
                    AniListSaveEntryResponseDto(
                        AniListSaveEntryDataDto(AniListSavedEntryDto(id = 777L, status = "PLANNING")),
                    )

                override suspend fun deleteMediaListEntry(authorization: String, request: GraphQlVariablesRequest) =
                    AniListDeleteEntryResponseDto(AniListDeleteEntryDataDto(AniListDeletedFlagDto(true)))
            },
            ioDispatcher = testDispatcher,
            computeDispatcher = testDispatcher,
        )

        val catalogRepo = CatalogSearchRepository(
            sessionStore = sessionStore,
            authRepository = authRepo,
            malCatalogApi = object : MalCatalogApi {
                override suspend fun searchAnime(
                    authorization: String?,
                    clientId: String?,
                    query: String,
                    limit: Int,
                    nsfw: Boolean,
                    fields: String,
                ): MalAnimeSearchResponseDto = MalAnimeSearchResponseDto(
                    data = listOf(
                        MalAnimeSearchItemDto(
                            MalAnimeCatalogNodeDto(
                                id = 52991L,
                                title = "Matched MAL Entry",
                                numEpisodes = 12,
                                synopsis = "Matched synopsis",
                            ),
                        ),
                    ),
                )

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
                    if (animeId == malDetailReturns404ForId) {
                        throw HttpException(
                            Response.error<Any>(404, "Not Found".toResponseBody("text/plain".toMediaType())),
                        )
                    }
                    return MalAnimeCatalogNodeDto(id = animeId, title = "MAL #$animeId", numEpisodes = 12)
                }

                override suspend fun getMangaDetail(
                    authorization: String?,
                    clientId: String?,
                    mangaId: Long,
                    fields: String,
                ): MalMangaCatalogNodeDto = MalMangaCatalogNodeDto(id = mangaId, title = "MAL Manga #$mangaId")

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
            },
            aniListCatalogApi = object : AniListCatalogApi {
                private val samplePage = AniListCatalogPageDto(
                    media = listOf(
                        AniListCatalogMediaDto(
                            id = 154587L,
                            idMal = 52991L,
                            title = AniListTitleDto(romaji = "Sousou no Frieren"),
                            coverImage = AniListCatalogCoverImageDto(large = "https://anilist.co/frieren.jpg"),
                            episodes = 28,
                            format = "TV",
                        ),
                    ),
                )

                override suspend fun searchMedia(
                    authorization: String?,
                    request: GraphQlVariablesRequest,
                ): AniListCatalogSearchResponseDto {
                    alCatalogCalls++
                    return AniListCatalogSearchResponseDto(
                        data = AniListCatalogSearchDataDto(page = samplePage),
                    )
                }

                override suspend fun getDiscoverAnimeBatch(
                    authorization: String?,
                    request: GraphQlVariablesRequest,
                ): AniListDiscoverAnimeBatchResponseDto {
                    alCatalogCalls++
                    return AniListDiscoverAnimeBatchResponseDto(
                        data = AniListDiscoverAnimeBatchDataDto(
                            currentSeason = samplePage,
                            trending = samplePage,
                            topAiring = samplePage,
                            topUpcoming = samplePage,
                            justAdded = samplePage,
                        ),
                    )
                }

                override suspend fun getDiscoverMangaBatch(
                    authorization: String?,
                    request: GraphQlVariablesRequest,
                ): AniListDiscoverMangaBatchResponseDto {
                    alCatalogCalls++
                    return AniListDiscoverMangaBatchResponseDto(
                        data = AniListDiscoverMangaBatchDataDto(
                            trending = samplePage,
                            popularReleasing = samplePage,
                            topRated = samplePage,
                            justAdded = samplePage,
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
            },
            malClientId = "mal_client",
            ioDispatcher = testDispatcher,
        )

        val vm = DiscoverViewModel(
            authRepository = authRepo,
            watchlistRepository = watchlistRepo,
            catalogSearchRepository = catalogRepo,
        )
        return TestEnv(
            viewModel = vm,
            dao = dao,
            sessionStore = sessionStore,
            aniListCatalogCallsProvider = { alCatalogCalls },
        )
    }

    private class FakeSessionStore : SessionStore {
        private val state = MutableStateFlow(
            StoredSessions(
                activeProvider = AuthProvider.ANILIST,
                isMergedMode = true,
                malSession = MalSession(
                    accessToken = "mal_tok",
                    refreshToken = "mal_ref",
                    expiresAtEpochMillis = Long.MAX_VALUE,
                    profile = UserProfile(id = 1L, username = "MannyMal"),
                ),
                anilistSession = AniListSession(
                    accessToken = "al_tok",
                    expiresAtEpochMillis = Long.MAX_VALUE,
                    profile = UserProfile(id = 2L, username = "MannyAL"),
                ),
            ),
        )

        override val sessions: Flow<StoredSessions> = state
        override suspend fun currentSessions(): StoredSessions = state.value
        override suspend fun saveMalSession(session: MalSession, makeActive: Boolean) = Unit
        override suspend fun updateMalTokens(accessToken: String, refreshToken: String, expiresAtEpochMillis: Long) = Unit
        override suspend fun saveAniListSession(session: AniListSession, makeActive: Boolean) = Unit
        override suspend fun updateAniListScoreFormat(scoreFormat: String) = Unit
        override suspend fun setActiveProvider(provider: AuthProvider) {
            state.value = state.value.copy(activeProvider = provider, isMergedMode = false)
        }
        override suspend fun setMergedMode(enabled: Boolean) {
            state.value = state.value.copy(isMergedMode = enabled && state.value.hasBothSessions)
        }
        override suspend fun clearSession(provider: AuthProvider) = Unit
    }

    private class InMemoryDao : WatchlistDao {
        private val entriesFlow = MutableStateFlow<List<ProviderAnimeEntryEntity>>(emptyList())
        private val linksFlow = MutableStateFlow<List<MediaLinkMapEntity>>(emptyList())
        private val pendingFlow = MutableStateFlow<List<PendingMutationEntity>>(emptyList())

        override fun observeAllEntries(): Flow<List<ProviderAnimeEntryEntity>> = entriesFlow
        override fun observeEntriesByMediaType(mediaTypeKind: MediaTypeKind): Flow<List<ProviderAnimeEntryEntity>> =
            entriesFlow.map { list -> list.filter { it.mediaTypeKind == mediaTypeKind } }

        override suspend fun getAllEntries() = entriesFlow.value
        override suspend fun getEntriesByMediaType(mediaTypeKind: MediaTypeKind) =
            entriesFlow.value.filter { it.mediaTypeKind == mediaTypeKind }
        override suspend fun getEntriesForProvider(provider: AuthProvider, mediaTypeKind: MediaTypeKind) =
            entriesFlow.value.filter { it.provider == provider && it.mediaTypeKind == mediaTypeKind }

        override suspend fun getMediaIdsForProvider(provider: AuthProvider, mediaTypeKind: MediaTypeKind) =
            getEntriesForProvider(provider, mediaTypeKind).map { it.providerMediaId }

        override suspend fun getEntry(provider: AuthProvider, mediaTypeKind: MediaTypeKind, providerMediaId: Long) =
            entriesFlow.value.firstOrNull {
                it.provider == provider && it.mediaTypeKind == mediaTypeKind && it.providerMediaId == providerMediaId
            }

        override suspend fun upsertEntries(entries: List<ProviderAnimeEntryEntity>) {
            val map = entriesFlow.value.associateBy { Triple(it.provider, it.mediaTypeKind, it.providerMediaId) }.toMutableMap()
            entries.forEach { map[Triple(it.provider, it.mediaTypeKind, it.providerMediaId)] = it }
            entriesFlow.value = map.values.toList()
        }

        override suspend fun upsertEntry(entry: ProviderAnimeEntryEntity) = upsertEntries(listOf(entry))
        override suspend fun deleteEntry(provider: AuthProvider, mediaTypeKind: MediaTypeKind, providerMediaId: Long) = Unit
        override suspend fun deleteEntriesByIds(provider: AuthProvider, mediaTypeKind: MediaTypeKind, mediaIds: List<Long>) = Unit
        override suspend fun deleteEntriesForProvider(provider: AuthProvider) = Unit
        override fun observeAllLinkMaps() = linksFlow
        override fun observeLinkMapsByMediaType(mediaTypeKind: MediaTypeKind) =
            linksFlow.map { list -> list.filter { it.mediaTypeKind == mediaTypeKind } }

        override suspend fun getAllLinkMaps() = linksFlow.value
        override suspend fun getLinkMapsByMediaType(mediaTypeKind: MediaTypeKind) =
            linksFlow.value.filter { it.mediaTypeKind == mediaTypeKind }

        override suspend fun getLinkMapsForGroup(mediaTypeKind: MediaTypeKind, mergeGroupId: String) =
            linksFlow.value.filter { it.mediaTypeKind == mediaTypeKind && it.mergeGroupId == mergeGroupId }

        override suspend fun upsertLinkMaps(links: List<MediaLinkMapEntity>) {
            val map = linksFlow.value.associateBy { Triple(it.provider, it.mediaTypeKind, it.providerMediaId) }.toMutableMap()
            links.forEach { map[Triple(it.provider, it.mediaTypeKind, it.providerMediaId)] = it }
            linksFlow.value = map.values.toList()
        }

        override suspend fun deleteLinkMapsByGroup(mediaTypeKind: MediaTypeKind, mergeGroupId: String) {
            linksFlow.value = linksFlow.value.filterNot {
                it.mediaTypeKind == mediaTypeKind && it.mergeGroupId == mergeGroupId
            }
        }

        override suspend fun deleteLinkMap(provider: AuthProvider, mediaTypeKind: MediaTypeKind, providerMediaId: Long) = Unit
        override suspend fun deleteLinkMapsForProvider(provider: AuthProvider) = Unit
        override suspend fun deleteOrphanSingleProviderLinkGroups() = Unit
        override fun observePendingMutations() = pendingFlow
        override fun observePendingMutationsByMediaType(mediaTypeKind: MediaTypeKind) =
            pendingFlow.map { list -> list.filter { it.mediaTypeKind == mediaTypeKind } }

        override suspend fun getAllPendingMutations() = pendingFlow.value
        override suspend fun getPendingMediaIdsForProvider(provider: AuthProvider, mediaTypeKind: MediaTypeKind) = emptyList<Long>()
        override suspend fun getPendingMutation(provider: AuthProvider, mediaTypeKind: MediaTypeKind, providerMediaId: Long) =
            pendingFlow.value.firstOrNull {
                it.provider == provider && it.mediaTypeKind == mediaTypeKind && it.providerMediaId == providerMediaId
            }

        override suspend fun insertOrReplacePendingMutation(mutation: PendingMutationEntity) {
            val map = pendingFlow.value.associateBy { Triple(it.provider, it.mediaTypeKind, it.providerMediaId) }.toMutableMap()
            map[Triple(mutation.provider, mutation.mediaTypeKind, mutation.providerMediaId)] = mutation
            pendingFlow.value = map.values.toList()
        }

        override suspend fun deletePendingMutation(provider: AuthProvider, mediaTypeKind: MediaTypeKind, providerMediaId: Long) {
            pendingFlow.value = pendingFlow.value.filterNot {
                it.provider == provider && it.mediaTypeKind == mediaTypeKind && it.providerMediaId == providerMediaId
            }
        }

        override suspend fun deletePendingMutationsForProvider(provider: AuthProvider) = Unit
    }
}
