package com.manny0730.dango.ui.profile

import com.manny0730.dango.core.database.MediaLinkMapEntity
import com.manny0730.dango.core.database.MediaTypeKind
import com.manny0730.dango.core.database.PendingMutationEntity
import com.manny0730.dango.core.database.PendingMutationPayload
import com.manny0730.dango.core.database.ProviderAnimeEntryEntity
import com.manny0730.dango.core.database.UnifiedWatchStatus
import com.manny0730.dango.core.database.WatchlistDao
import com.manny0730.dango.core.network.NetworkFactory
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
import com.manny0730.dango.data.list.GraphQlVariablesRequest
import com.manny0730.dango.data.list.MalAnimeListResponseDto
import com.manny0730.dango.data.list.MalListApi
import com.manny0730.dango.data.list.MalListStatusDto
import com.manny0730.dango.data.list.MalMangaListResponseDto
import com.manny0730.dango.data.list.MalMangaListStatusDto
import com.manny0730.dango.data.list.SyncMismatchDetector
import com.manny0730.dango.data.list.WatchlistMode
import com.manny0730.dango.data.list.WatchlistReconciler
import com.manny0730.dango.data.list.WatchlistRepository
import com.manny0730.dango.data.profile.ProfileStatsAggregator
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import retrofit2.Response

@OptIn(ExperimentalCoroutinesApi::class)
class SyncHealthViewModelTest {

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
    fun sharedDetectorParity_matchesProfileStatsAggregatorAcrossProgressStatusAndSplitCour() =
        runTest(testDispatcher) {
            val entries = listOf(
                // 1. Anime progress divergence only
                entry(AuthProvider.MAL, MediaTypeKind.ANIME, 10L, 10L, "Progress Show", 12, UnifiedWatchStatus.WATCHING, 6),
                entry(AuthProvider.ANILIST, MediaTypeKind.ANIME, 1010L, 10L, "Progress Show", 12, UnifiedWatchStatus.WATCHING, 8),
                // 2. Anime status divergence only
                entry(AuthProvider.MAL, MediaTypeKind.ANIME, 20L, 20L, "Status Show", 12, UnifiedWatchStatus.WATCHING, 12),
                entry(AuthProvider.ANILIST, MediaTypeKind.ANIME, 1020L, 20L, "Status Show", 12, UnifiedWatchStatus.COMPLETED, 12),
                // 3. Anime split-cour / total mismatch only
                entry(AuthProvider.MAL, MediaTypeKind.ANIME, 30L, 30L, "Split Cour Show", 12, UnifiedWatchStatus.COMPLETED, 12),
                entry(AuthProvider.ANILIST, MediaTypeKind.ANIME, 1030L, 30L, "Split Cour Show", 24, UnifiedWatchStatus.COMPLETED, 12),
                // 4. Manga combined divergence + total mismatch
                entry(AuthProvider.MAL, MediaTypeKind.MANGA, 40L, 40L, "Diverged Manga", 100, UnifiedWatchStatus.WATCHING, 50),
                entry(AuthProvider.ANILIST, MediaTypeKind.MANGA, 1040L, 40L, "Diverged Manga", 120, UnifiedWatchStatus.ON_HOLD, 55),
                // 5. Synced anime (must NOT appear)
                entry(AuthProvider.MAL, MediaTypeKind.ANIME, 50L, 50L, "Synced Show", 24, UnifiedWatchStatus.COMPLETED, 24),
                entry(AuthProvider.ANILIST, MediaTypeKind.ANIME, 1050L, 50L, "Synced Show", 24, UnifiedWatchStatus.COMPLETED, 24),
                // 6. Single-source MAL-only anime (must NOT appear)
                entry(AuthProvider.MAL, MediaTypeKind.ANIME, 60L, 60L, "MAL Only Show", 12, UnifiedWatchStatus.WATCHING, 3),
            )

            val env = createEnv(initialEntries = entries)
            advanceUntilIdle()

            val mergedAnime = WatchlistReconciler.reconcile(
                mode = WatchlistMode.MERGED,
                entries = entries,
                linkMaps = emptyList(),
                pendingMutations = emptyList(),
                mediaTypeKind = MediaTypeKind.ANIME,
            )
            val mergedManga = WatchlistReconciler.reconcile(
                mode = WatchlistMode.MERGED,
                entries = entries,
                linkMaps = emptyList(),
                pendingMutations = emptyList(),
                mediaTypeKind = MediaTypeKind.MANGA,
            )

            val profileSummary = ProfileStatsAggregator.computeSyncHealth(
                mergedAnime = mergedAnime,
                mergedManga = mergedManga,
                pendingMutationCount = 0,
            )
            val detected = SyncMismatchDetector.detectMismatches(mergedAnime, mergedManga)
            val vmState = env.viewModel.uiState.value

            // Exact count parity across ProfileStatsAggregator, SyncMismatchDetector, and SyncHealthViewModel
            assertEquals(4, profileSummary.mismatchCount)
            assertEquals(profileSummary.mismatchCount, detected.size)
            assertEquals(profileSummary.mismatchCount, vmState.allMismatches.size)
            assertTrue(vmState.showMediaFilter)
            assertEquals(3, vmState.animeMismatchCount)
            assertEquals(1, vmState.mangaMismatchCount)

            val combinedManga = vmState.allMismatches.first { it.mediaTypeKind == MediaTypeKind.MANGA }
            assertTrue(combinedManga.hasCombinedMismatch)
            assertTrue(combinedManga.hasProgressOrStatusDivergence)
            assertTrue(combinedManga.hasTotalCountMismatch)

            val splitCour = vmState.allMismatches.first { it.item.displayTitle == "Split Cour Show" }
            assertFalse(splitCour.hasProgressOrStatusDivergence)
            assertTrue(splitCour.hasTotalCountMismatch)
            assertFalse(splitCour.hasCombinedMismatch)

            // Filtering by Anime / Manga works cleanly
            env.viewModel.onSelectMediaFilter(SyncHealthMediaFilter.MANGA)
            assertEquals(1, env.viewModel.uiState.value.visibleMismatches.size)
            env.viewModel.onSelectMediaFilter(SyncHealthMediaFilter.ANIME)
            assertEquals(3, env.viewModel.uiState.value.visibleMismatches.size)
        }

    @Test
    fun useMalAndUseAl_delegateToWatchlistRepositoryAlignBothSidesAndDecrementCountReactively() =
        runTest(testDispatcher) {
            val entries = listOf(
                // Anime 1: MAL Watching 10/12 vs AL Completed 12/12
                entry(AuthProvider.MAL, MediaTypeKind.ANIME, 100L, 100L, "Anime One", 12, UnifiedWatchStatus.WATCHING, 10, score10 = 8.0),
                entry(AuthProvider.ANILIST, MediaTypeKind.ANIME, 2100L, 100L, "Anime One", 12, UnifiedWatchStatus.COMPLETED, 12, score10 = 9.0),
                // Manga 1: MAL Watching 40/100 vs AL Watching 45/100
                entry(AuthProvider.MAL, MediaTypeKind.MANGA, 200L, 200L, "Manga One", 100, UnifiedWatchStatus.WATCHING, 40, score10 = 7.0),
                entry(AuthProvider.ANILIST, MediaTypeKind.MANGA, 2200L, 200L, "Manga One", 100, UnifiedWatchStatus.WATCHING, 45, score10 = 8.5),
            )
            val env = createEnv(initialEntries = entries)
            val effects = mutableListOf<SyncHealthEffect>()
            val collectJob = launch { env.viewModel.effects.collect { effects += it } }
            advanceUntilIdle()

            assertEquals(2, env.viewModel.uiState.value.allMismatches.size)
            assertTrue(env.viewModel.uiState.value.showMediaFilter)
            env.viewModel.onSelectMediaFilter(SyncHealthMediaFilter.MANGA)

            // Resolve Manga 1 using AL -> aligns MAL to 45 and auto-resets media filter since Manga bucket is now 0
            val mangaItem = env.viewModel.uiState.value.visibleMismatches.single().item
            env.viewModel.onUseProvider(mangaItem, AuthProvider.ANILIST)
            advanceUntilIdle()

            assertEquals(45, env.dao.getEntry(AuthProvider.MAL, MediaTypeKind.MANGA, 200L)?.progress)
            assertEquals(45, env.dao.getEntry(AuthProvider.ANILIST, MediaTypeKind.MANGA, 2200L)?.progress)
            assertEquals(1, env.viewModel.uiState.value.allMismatches.size)
            assertFalse(env.viewModel.uiState.value.showMediaFilter)
            assertEquals(SyncHealthMediaFilter.ALL, env.viewModel.uiState.value.selectedMediaFilter)
            assertEquals(1, env.malApi.mangaUpdateCount)
            assertTrue(effects.any { it is SyncHealthEffect.StatusNotice && it.message == "Synced to AniList" && !it.isError })

            // Resolve Anime 1 using MAL -> aligns AL to Watching 10/12, dropping mismatch count to 0
            val animeItem = env.viewModel.uiState.value.visibleMismatches.single().item
            env.viewModel.onUseProvider(animeItem, AuthProvider.MAL)
            advanceUntilIdle()

            val updatedAl = env.dao.getEntry(AuthProvider.ANILIST, MediaTypeKind.ANIME, 2100L)
            assertEquals(UnifiedWatchStatus.WATCHING, updatedAl?.userStatus)
            assertEquals(10, updatedAl?.progress)
            assertEquals(0, env.viewModel.uiState.value.allMismatches.size)
            assertTrue(env.viewModel.uiState.value.isEverythingInSync)
            assertEquals(1, env.aniListApi.saveCalls)
            assertTrue(effects.any { it is SyncHealthEffect.StatusNotice && it.message == "Synced to MAL" && !it.isError })

            collectJob.cancel()
        }

    @Test
    fun pendingMutationsBannerAndRetrySync_flushesQueuedMutationsCleanly() =
        runTest(testDispatcher) {
            val payloadJson = NetworkFactory.sharedJson.encodeToString(
                PendingMutationPayload.serializer(),
                PendingMutationPayload.UpsertEntry(
                    userStatus = UnifiedWatchStatus.WATCHING,
                    progress = 5,
                    scoreNormalized10 = 8.0,
                    scoreRaw = 8.0,
                    isRewatching = false,
                ),
            )
            val pending = PendingMutationEntity(
                provider = AuthProvider.MAL,
                mediaTypeKind = MediaTypeKind.ANIME,
                providerMediaId = 500L,
                payloadJson = payloadJson,
                createdAt = 1_000L,
                nextRetryAfterMillis = 0L,
            )

            val env = createEnv(initialPending = listOf(pending))
            val effects = mutableListOf<SyncHealthEffect>()
            val collectJob = launch { env.viewModel.effects.collect { effects += it } }
            advanceUntilIdle()

            assertEquals(1, env.viewModel.uiState.value.pendingMutationCount)
            assertFalse(env.viewModel.uiState.value.isEverythingInSync)

            env.viewModel.onRetryPendingSync()
            advanceUntilIdle()

            assertEquals(0, env.viewModel.uiState.value.pendingMutationCount)
            assertTrue(env.viewModel.uiState.value.isEverythingInSync)
            assertEquals(1, env.malApi.animeUpdateCount)
            assertTrue(effects.any { it is SyncHealthEffect.StatusNotice && it.message == "Pending updates synced" && !it.isError })

            collectJob.cancel()
        }

    private data class TestEnv(
        val viewModel: SyncHealthViewModel,
        val dao: InMemoryWatchlistDao,
        val malApi: FakeMalListApi,
        val aniListApi: FakeAniListListApi,
    )

    private fun createEnv(
        initialEntries: List<ProviderAnimeEntryEntity> = emptyList(),
        initialPending: List<PendingMutationEntity> = emptyList(),
    ): TestEnv {
        val sessions = StoredSessions(
            activeProvider = AuthProvider.MAL,
            isMergedMode = true,
            malSession = MalSession(
                accessToken = "mal_token",
                refreshToken = "mal_refresh",
                expiresAtEpochMillis = 9_999_999_999_999L,
                profile = UserProfile(id = 1L, username = "MalUser"),
            ),
            anilistSession = AniListSession(
                accessToken = "al_token",
                expiresAtEpochMillis = 9_999_999_999_999L,
                profile = UserProfile(id = 2L, username = "AlUser"),
            ),
        )
        val store = FakeSessionStore(sessions)
        val dao = InMemoryWatchlistDao(initialEntries, initialPending)
        val malApi = FakeMalListApi()
        val aniListApi = FakeAniListListApi()
        val authRepository = AuthRepository(
            sessionStore = store,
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
            malClientId = "mal_client",
            aniListClientId = "al_client",
            ioDispatcher = testDispatcher,
        )
        val fixedClock = Clock.fixed(Instant.parse("2027-01-01T12:00:00Z"), ZoneOffset.UTC)
        val watchlistRepository = WatchlistRepository(
            watchlistDao = dao,
            sessionStore = store,
            authRepository = authRepository,
            malListApi = malApi,
            aniListListApi = aniListApi,
            clock = fixedClock,
            ioDispatcher = testDispatcher,
            computeDispatcher = testDispatcher,
        )
        val viewModel = SyncHealthViewModel(watchlistRepository = watchlistRepository)
        return TestEnv(
            viewModel = viewModel,
            dao = dao,
            malApi = malApi,
            aniListApi = aniListApi,
        )
    }

    private fun entry(
        provider: AuthProvider,
        kind: MediaTypeKind,
        id: Long,
        idMal: Long?,
        title: String,
        total: Int?,
        status: UnifiedWatchStatus,
        progress: Int,
        score10: Double = 0.0,
    ) = ProviderAnimeEntryEntity(
        provider = provider,
        mediaTypeKind = kind,
        providerMediaId = id,
        idMal = idMal,
        titleRomaji = title,
        titleEnglish = title,
        totalEpisodes = total,
        mediaType = if (kind == MediaTypeKind.MANGA) "manga" else "tv",
        userStatus = status,
        progress = progress,
        scoreRaw = score10,
        scoreNormalized10 = score10,
        updatedAtEpochSec = 100L,
    )

    private class FakeMalListApi : MalListApi {
        var animeUpdateCount = 0
        var mangaUpdateCount = 0

        override suspend fun getAnimeList(
            authorization: String,
            fields: String,
            limit: Int,
            offset: Int,
            nsfw: Boolean,
        ): MalAnimeListResponseDto = MalAnimeListResponseDto()

        override suspend fun getAnimeListPage(
            authorization: String,
            nextUrl: String,
        ): MalAnimeListResponseDto = MalAnimeListResponseDto()

        override suspend fun updateListStatus(
            authorization: String,
            animeId: Long,
            status: String?,
            isRewatching: Boolean?,
            score: Int?,
            numWatchedEpisodes: Int?,
            startDate: String?,
            finishDate: String?,
        ): MalListStatusDto {
            animeUpdateCount++
            return MalListStatusDto(
                status = status ?: "watching",
                score = score ?: 0,
                numEpisodesWatched = numWatchedEpisodes ?: 0,
                isRewatching = isRewatching ?: false,
            )
        }

        override suspend fun deleteListStatus(authorization: String, animeId: Long): Response<Unit> =
            Response.success(Unit)

        override suspend fun getMangaList(
            authorization: String,
            fields: String,
            limit: Int,
            offset: Int,
            nsfw: Boolean,
        ): MalMangaListResponseDto = MalMangaListResponseDto()

        override suspend fun getMangaListPage(
            authorization: String,
            nextUrl: String,
        ): MalMangaListResponseDto = MalMangaListResponseDto()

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
        ): MalMangaListStatusDto {
            mangaUpdateCount++
            return MalMangaListStatusDto(
                status = status ?: "reading",
                score = score ?: 0,
                numChaptersRead = numChaptersRead ?: 0,
                numVolumesRead = numVolumesRead ?: 0,
                isRereading = isRereading ?: false,
            )
        }

        override suspend fun deleteMangaListStatus(authorization: String, mangaId: Long): Response<Unit> =
            Response.success(Unit)
    }

    private class FakeAniListListApi : AniListListApi {
        var saveCalls = 0

        override suspend fun queryMediaListCollection(
            authorization: String,
            request: GraphQlVariablesRequest,
        ): AniListMediaListCollectionResponseDto = AniListMediaListCollectionResponseDto(
            data = AniListMediaListCollectionDataDto(
                mediaListCollection = AniListMediaListCollectionDto(lists = emptyList()),
            ),
        )

        override suspend fun saveMediaListEntry(
            authorization: String,
            request: GraphQlVariablesRequest,
        ): AniListSaveEntryResponseDto {
            saveCalls++
            return AniListSaveEntryResponseDto(
                data = AniListSaveEntryDataDto(
                    saveMediaListEntry = AniListSavedEntryDto(id = 1L, status = "CURRENT"),
                ),
            )
        }

        override suspend fun deleteMediaListEntry(
            authorization: String,
            request: GraphQlVariablesRequest,
        ): AniListDeleteEntryResponseDto = AniListDeleteEntryResponseDto(
            data = AniListDeleteEntryDataDto(
                deleteMediaListEntry = AniListDeletedFlagDto(deleted = true),
            ),
        )
    }

    private class FakeSessionStore(initial: StoredSessions) : SessionStore {
        private val state = MutableStateFlow(initial)
        override val sessions: Flow<StoredSessions> = state
        override suspend fun currentSessions(): StoredSessions = state.value
        override suspend fun saveMalSession(session: MalSession, makeActive: Boolean) = Unit
        override suspend fun updateMalTokens(accessToken: String, refreshToken: String, expiresAtEpochMillis: Long) = Unit
        override suspend fun saveAniListSession(session: AniListSession, makeActive: Boolean) = Unit
        override suspend fun updateAniListScoreFormat(scoreFormat: String) = Unit
        override suspend fun setActiveProvider(provider: AuthProvider) = Unit
        override suspend fun setMergedMode(enabled: Boolean) = Unit
        override suspend fun clearSession(provider: AuthProvider) = Unit
    }

    private class InMemoryWatchlistDao(
        initialEntries: List<ProviderAnimeEntryEntity>,
        initialPending: List<PendingMutationEntity>,
    ) : WatchlistDao {
        private val entriesFlow = MutableStateFlow(initialEntries)
        private val linksFlow = MutableStateFlow<List<MediaLinkMapEntity>>(emptyList())
        private val pendingFlow = MutableStateFlow(initialPending)

        override fun observeAllEntries(): Flow<List<ProviderAnimeEntryEntity>> = entriesFlow
        override fun observeEntriesByMediaType(mediaTypeKind: MediaTypeKind): Flow<List<ProviderAnimeEntryEntity>> =
            entriesFlow.map { list -> list.filter { it.mediaTypeKind == mediaTypeKind } }

        override suspend fun getAllEntries(): List<ProviderAnimeEntryEntity> = entriesFlow.value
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
            entries.forEach { entry ->
                map[Triple(entry.provider, entry.mediaTypeKind, entry.providerMediaId)] = entry
            }
            entriesFlow.value = map.values.toList()
        }

        override suspend fun upsertEntry(entry: ProviderAnimeEntryEntity) = upsertEntries(listOf(entry))

        override suspend fun deleteEntry(provider: AuthProvider, mediaTypeKind: MediaTypeKind, providerMediaId: Long) {
            entriesFlow.value = entriesFlow.value.filterNot {
                it.provider == provider && it.mediaTypeKind == mediaTypeKind && it.providerMediaId == providerMediaId
            }
        }

        override suspend fun deleteEntriesByIds(provider: AuthProvider, mediaTypeKind: MediaTypeKind, mediaIds: List<Long>) {
            val idSet = mediaIds.toSet()
            entriesFlow.value = entriesFlow.value.filterNot {
                it.provider == provider && it.mediaTypeKind == mediaTypeKind && it.providerMediaId in idSet
            }
        }

        override suspend fun deleteEntriesForProvider(provider: AuthProvider) {
            entriesFlow.value = entriesFlow.value.filterNot { it.provider == provider }
        }

        override fun observeAllLinkMaps(): Flow<List<MediaLinkMapEntity>> = linksFlow
        override fun observeLinkMapsByMediaType(mediaTypeKind: MediaTypeKind): Flow<List<MediaLinkMapEntity>> =
            linksFlow.map { list -> list.filter { it.mediaTypeKind == mediaTypeKind } }

        override suspend fun getAllLinkMaps(): List<MediaLinkMapEntity> = linksFlow.value
        override suspend fun getLinkMapsByMediaType(mediaTypeKind: MediaTypeKind) =
            linksFlow.value.filter { it.mediaTypeKind == mediaTypeKind }

        override suspend fun getLinkMapsForGroup(mediaTypeKind: MediaTypeKind, mergeGroupId: String) =
            linksFlow.value.filter { it.mediaTypeKind == mediaTypeKind && it.mergeGroupId == mergeGroupId }

        override suspend fun upsertLinkMaps(links: List<MediaLinkMapEntity>) {
            val map = linksFlow.value.associateBy { Triple(it.provider, it.mediaTypeKind, it.providerMediaId) }.toMutableMap()
            links.forEach { link ->
                map[Triple(link.provider, link.mediaTypeKind, link.providerMediaId)] = link
            }
            linksFlow.value = map.values.toList()
        }

        override suspend fun deleteLinkMapsByGroup(mediaTypeKind: MediaTypeKind, mergeGroupId: String) {
            linksFlow.value = linksFlow.value.filterNot {
                it.mediaTypeKind == mediaTypeKind && it.mergeGroupId == mergeGroupId
            }
        }

        override suspend fun deleteLinkMap(provider: AuthProvider, mediaTypeKind: MediaTypeKind, providerMediaId: Long) {
            linksFlow.value = linksFlow.value.filterNot {
                it.provider == provider && it.mediaTypeKind == mediaTypeKind && it.providerMediaId == providerMediaId
            }
        }

        override suspend fun deleteLinkMapsForProvider(provider: AuthProvider) {
            linksFlow.value = linksFlow.value.filterNot { it.provider == provider }
        }

        override suspend fun deleteOrphanSingleProviderLinkGroups() = Unit

        override fun observePendingMutations(): Flow<List<PendingMutationEntity>> = pendingFlow
        override fun observePendingMutationsByMediaType(mediaTypeKind: MediaTypeKind): Flow<List<PendingMutationEntity>> =
            pendingFlow.map { list -> list.filter { it.mediaTypeKind == mediaTypeKind } }

        override suspend fun getAllPendingMutations(): List<PendingMutationEntity> = pendingFlow.value
        override suspend fun getPendingMediaIdsForProvider(provider: AuthProvider, mediaTypeKind: MediaTypeKind) =
            pendingFlow.value.filter { it.provider == provider && it.mediaTypeKind == mediaTypeKind }
                .map { it.providerMediaId }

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

        override suspend fun deletePendingMutationsForProvider(provider: AuthProvider) {
            pendingFlow.value = pendingFlow.value.filterNot { it.provider == provider }
        }
    }
}
