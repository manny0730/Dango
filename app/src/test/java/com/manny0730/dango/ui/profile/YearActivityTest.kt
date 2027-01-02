package com.manny0730.dango.ui.profile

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
import com.manny0730.dango.data.catalog.AniListCatalogMediaDto
import com.manny0730.dango.data.catalog.AniListCatalogSearchResponseDto
import com.manny0730.dango.data.catalog.AniListDiscoverAnimeBatchResponseDto
import com.manny0730.dango.data.catalog.AniListDiscoverMangaBatchResponseDto
import com.manny0730.dango.data.catalog.AniListMediaDetailDataDto
import com.manny0730.dango.data.catalog.AniListMediaDetailResponseDto
import com.manny0730.dango.data.catalog.AnimeSeason
import com.manny0730.dango.data.catalog.CatalogSearchRepository
import com.manny0730.dango.data.catalog.MalAnimeCatalogNodeDto
import com.manny0730.dango.data.catalog.MalAnimeRankingResponseDto
import com.manny0730.dango.data.catalog.MalAnimeSearchResponseDto
import com.manny0730.dango.data.catalog.MalCatalogApi
import com.manny0730.dango.data.catalog.MalMangaCatalogNodeDto
import com.manny0730.dango.data.catalog.MalMangaRankingResponseDto
import com.manny0730.dango.data.catalog.MalMangaSearchResponseDto
import com.manny0730.dango.data.catalog.MediaSeasonWindow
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
import com.manny0730.dango.data.list.LinkedProviderPart
import com.manny0730.dango.data.list.MalAnimeListResponseDto
import com.manny0730.dango.data.list.MalListApi
import com.manny0730.dango.data.list.MalListStatusDto
import com.manny0730.dango.data.list.MalMangaListResponseDto
import com.manny0730.dango.data.list.MalMangaListStatusDto
import com.manny0730.dango.data.list.ReconciledWatchlistItem
import com.manny0730.dango.data.list.WatchlistMode
import com.manny0730.dango.data.list.WatchlistReconciler
import com.manny0730.dango.data.list.WatchlistRepository
import com.manny0730.dango.data.profile.ProfileLens
import com.manny0730.dango.data.profile.ProfileStatsAggregator
import com.manny0730.dango.data.profile.YearActivityExtractor
import com.manny0730.dango.data.profile.YearActivityMediaFilter
import com.manny0730.dango.data.profile.YearActivityStatusFilter
import java.io.IOException
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import retrofit2.Response

@OptIn(ExperimentalCoroutinesApi::class)
class YearActivityTest {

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
    fun extractCoalescesLinkedDatesAndScoresSortsDescendingAndMatchesProfileStatsParity() {
        // Linked show where ONLY AniList holds startedAt & score 8.5, and ONLY MAL holds completedAt (2027-02-14).
        val malFrieren = entry(
            provider = AuthProvider.MAL,
            kind = MediaTypeKind.ANIME,
            id = 52991L,
            idMal = 52991L,
            title = "Frieren",
            status = UnifiedWatchStatus.COMPLETED,
            score10 = 0.0,
            startedAtIso = null,
            completedAtIso = "2027-02-14",
        )
        val alFrieren = entry(
            provider = AuthProvider.ANILIST,
            kind = MediaTypeKind.ANIME,
            id = 154587L,
            idMal = 52991L,
            title = "Frieren",
            status = UnifiedWatchStatus.COMPLETED,
            score10 = 8.5,
            startedAtIso = "2027-01-03",
            completedAtIso = null,
        )
        // More recent in-progress anime started on 2027-03-20 (should sort BEFORE 2027-02-14).
        val marchAnime = entry(
            provider = AuthProvider.MAL,
            kind = MediaTypeKind.ANIME,
            id = 700L,
            idMal = 700L,
            title = "March Show",
            status = UnifiedWatchStatus.WATCHING,
            score10 = 0.0,
            startedAtIso = "2027-03-20",
            completedAtIso = null,
        )
        // Prior-year 2026 anime (must be excluded from 2027).
        val priorYear = entry(
            provider = AuthProvider.MAL,
            kind = MediaTypeKind.ANIME,
            id = 701L,
            idMal = 701L,
            title = "Old 2026 Show",
            status = UnifiedWatchStatus.COMPLETED,
            startedAtIso = "2026-10-01",
            completedAtIso = "2026-12-31",
        )
        // Started in 2026, completed in 2027-01-05 (counts as completed in 2027, NOT started in 2027).
        val crossoverManga = entry(
            provider = AuthProvider.ANILIST,
            kind = MediaTypeKind.MANGA,
            id = 800L,
            idMal = 800L,
            title = "Crossover Manga",
            status = UnifiedWatchStatus.COMPLETED,
            score10 = 9.0,
            startedAtIso = "2026-11-15",
            completedAtIso = "2027-01-05",
        )

        val linkedFrieren = ReconciledWatchlistItem(
            groupId = "auto:ANIME:mal:52991",
            mediaTypeKind = MediaTypeKind.ANIME,
            displayTitle = "Frieren",
            coverUrl = null,
            mediaFormat = "TV",
            effectiveStatus = UnifiedWatchStatus.COMPLETED,
            effectiveProgress = 28,
            effectiveTotalEpisodes = 28,
            effectiveScoreNormalized10 = 0.0, // Intentionally 0 to verify part-level score coalescing
            effectiveIsRewatching = false,
            effectiveStartedAtIso = null,
            effectiveCompletedAtIso = null,
            updatedAtEpochSec = 100L,
            primaryDisplayProvider = AuthProvider.MAL,
            malParts = listOf(LinkedProviderPart(malFrieren)),
            anilistParts = listOf(LinkedProviderPart(alFrieren)),
            mismatch = null,
            isManualOverride = false,
            isExplicitlyUnlinked = false,
            hasPendingSync = false,
            singleSourceProvider = null,
        )

        val restAnime = WatchlistReconciler.reconcile(
            mode = WatchlistMode.MERGED,
            entries = listOf(marchAnime, priorYear),
            linkMaps = emptyList(),
            pendingMutations = emptyList(),
            mediaTypeKind = MediaTypeKind.ANIME,
        )
        val mergedManga = WatchlistReconciler.reconcile(
            mode = WatchlistMode.MERGED,
            entries = listOf(crossoverManga),
            linkMaps = emptyList(),
            pendingMutations = emptyList(),
            mediaTypeKind = MediaTypeKind.MANGA,
        )

        val allAnime = listOf(linkedFrieren) + restAnime
        val extracted = YearActivityExtractor.extract(
            animeItems = allAnime,
            mangaItems = mergedManga,
            year = 2027,
        )
        val summary = YearActivityExtractor.summarize(extracted, 2027)
        val profileYtd = ProfileStatsAggregator.computeYearToDate(allAnime, mergedManga, 2027)

        // Exact parity with ProfileStatsAggregator
        assertEquals(profileYtd, summary)
        assertEquals(2, summary.totalStarted)
        assertEquals(2, summary.totalCompleted)

        // Sorted by most recent activityDate descending: 2027-03-20 -> 2027-02-14 -> 2027-01-05
        assertEquals(listOf("March Show", "Frieren", "Crossover Manga"), extracted.map { it.item.displayTitle })
        assertEquals(LocalDate.of(2027, 3, 20), extracted[0].activityDate)
        assertEquals(LocalDate.of(2027, 2, 14), extracted[1].activityDate)
        assertEquals(LocalDate.of(2027, 1, 5), extracted[2].activityDate)

        // Coalesced dates & score on linked Frieren
        val frierenEntry = extracted[1]
        assertEquals("2027-01-03", frierenEntry.startedAtIso)
        assertEquals("2027-02-14", frierenEntry.completedAtIso)
        assertEquals(8.5, frierenEntry.coalescedScoreNormalized10, 0.001)

        // Filters
        assertEquals(
            listOf("Frieren", "Crossover Manga"),
            YearActivityExtractor.filter(extracted, YearActivityStatusFilter.COMPLETED, YearActivityMediaFilter.ALL)
                .map { it.item.displayTitle },
        )
        assertEquals(
            listOf("March Show", "Frieren"),
            YearActivityExtractor.filter(extracted, YearActivityStatusFilter.STARTED, YearActivityMediaFilter.ALL)
                .map { it.item.displayTitle },
        )
        assertEquals(
            listOf("Crossover Manga"),
            YearActivityExtractor.filter(extracted, YearActivityStatusFilter.ALL, YearActivityMediaFilter.MANGA)
                .map { it.item.displayTitle },
        )
    }

    @Test
    fun deriveWatchedSeasonAndFormatMemoryDate_coverAllFourQuartersAndHandlePartialOrMalformedDatesSafely() {
        // All 4 quarters via completedAtIso (preferred over startedAtIso)
        assertEquals(
            MediaSeasonWindow(AnimeSeason.WINTER, 2027),
            YearActivityExtractor.deriveWatchedSeason("2027-01-01", "2026-12-20"),
        )
        assertEquals(
            MediaSeasonWindow(AnimeSeason.SPRING, 2027),
            YearActivityExtractor.deriveWatchedSeason("2027-04-15", "2027-01-10"),
        )
        assertEquals(
            MediaSeasonWindow(AnimeSeason.SUMMER, 2027),
            YearActivityExtractor.deriveWatchedSeason("2027-08-30", "2027-04-01"),
        )
        assertEquals(
            MediaSeasonWindow(AnimeSeason.FALL, 2027),
            YearActivityExtractor.deriveWatchedSeason("2027-11-05", "2027-07-02"),
        )

        // Fallback to startedAtIso when completedAtIso is null (in progress)
        assertEquals(
            MediaSeasonWindow(AnimeSeason.SUMMER, 2027),
            YearActivityExtractor.deriveWatchedSeason(null, "2027-07-12"),
        )

        // Partial historical YYYY-MM dates parse safely without throwing
        assertEquals(
            MediaSeasonWindow(AnimeSeason.SPRING, 2025),
            YearActivityExtractor.deriveWatchedSeason("2025-05", null),
        )
        assertEquals("May 2025", YearActivityExtractor.formatMemoryDate("2025-05", Locale.US))

        // Year-only YYYY falls back cleanly to startedAtIso for season and formats as year string without throwing
        assertEquals(
            MediaSeasonWindow(AnimeSeason.WINTER, 2027),
            YearActivityExtractor.deriveWatchedSeason("2027", "2027-02-01"),
        )
        assertNull(YearActivityExtractor.deriveWatchedSeason("2027", null))
        assertEquals("2027", YearActivityExtractor.formatMemoryDate("2027", Locale.US))

        // Zeroed and malformed dates never throw
        assertNull(YearActivityExtractor.deriveWatchedSeason("0000-00-00", "not-a-date"))
        assertNull(YearActivityExtractor.deriveWatchedSeason("2027-13-45", "2027-99"))
        assertNull(YearActivityExtractor.formatMemoryDate("0000-00-00", Locale.US))
        assertNull(YearActivityExtractor.formatMemoryDate("2027-13", Locale.US))
    }

    @Test
    fun yearActivityViewModel_hydratesBroadcastSeasonNonBlockingAndFallsBackOfflineOrForManga() =
        runTest(testDispatcher) {
            val entries = listOf(
                entry(
                    provider = AuthProvider.ANILIST,
                    kind = MediaTypeKind.ANIME,
                    id = 154587L,
                    idMal = 52991L,
                    title = "Frieren",
                    status = UnifiedWatchStatus.COMPLETED,
                    score10 = 9.0,
                    startedAtIso = "2027-01-01",
                    completedAtIso = "2027-01-10",
                ),
                entry(
                    provider = AuthProvider.ANILIST,
                    kind = MediaTypeKind.MANGA,
                    id = 30002L,
                    idMal = 2L,
                    title = "Berserk",
                    status = UnifiedWatchStatus.WATCHING,
                    score10 = 10.0,
                    startedAtIso = "2027-01-02",
                    completedAtIso = null,
                ),
            )

            // 1. Online Anime: immediately populates Watched Winter 2027, then hydrates broadcast Fall 2023
            val onlineEnv = createEnv(
                initialEntries = entries,
                detailResponse = AniListMediaDetailResponseDto(
                    data = AniListMediaDetailDataDto(
                        media = AniListCatalogMediaDto(
                            id = 154587L,
                            idMal = 52991L,
                            title = AniListTitleDto(romaji = "Sousou no Frieren", english = "Frieren"),
                            season = "FALL",
                            seasonYear = 2023,
                        ),
                    ),
                ),
            )
            onlineEnv.viewModel.onRouteOpened(2027, ProfileLens.MERGED)
            advanceUntilIdle()

            val frierenEntry = onlineEnv.viewModel.uiState.value.allEntries.first { it.item.displayTitle == "Frieren" }
            onlineEnv.viewModel.onOpenMemory(frierenEntry)
            // Before coroutine finishes, watched season is already populated (zero empty state)
            assertNotNull(onlineEnv.viewModel.uiState.value.selectedMemory)
            assertEquals("Winter 2027", onlineEnv.viewModel.uiState.value.selectedMemory?.seasonDisplayValue)
            assertFalse(onlineEnv.viewModel.uiState.value.selectedMemory!!.isBroadcastSeason)

            advanceUntilIdle()
            assertEquals("Fall 2023", onlineEnv.viewModel.uiState.value.selectedMemory?.seasonDisplayValue)
            assertTrue(onlineEnv.viewModel.uiState.value.selectedMemory!!.isBroadcastSeason)

            // Closing and reopening uses synchronous detailCache on frame 0 (no second network call)
            val detailCallsAfterFirstOpen = onlineEnv.aniListCatalogApi.detailCalls
            onlineEnv.viewModel.onDismissMemory()
            onlineEnv.viewModel.onOpenMemory(frierenEntry)
            assertEquals("Fall 2023", onlineEnv.viewModel.uiState.value.selectedMemory?.seasonDisplayValue)
            assertTrue(onlineEnv.viewModel.uiState.value.selectedMemory!!.isBroadcastSeason)
            advanceUntilIdle()
            assertEquals(detailCallsAfterFirstOpen, onlineEnv.aniListCatalogApi.detailCalls)

            // Manga never triggers broadcast-season lookup and keeps Watched/Read Winter 2027
            val mangaEntry = onlineEnv.viewModel.uiState.value.allEntries.first { it.mediaTypeKind == MediaTypeKind.MANGA }
            onlineEnv.viewModel.onOpenMemory(mangaEntry)
            advanceUntilIdle()
            assertEquals("Winter 2027", onlineEnv.viewModel.uiState.value.selectedMemory?.seasonDisplayValue)
            assertFalse(onlineEnv.viewModel.uiState.value.selectedMemory!!.isBroadcastSeason)
            assertEquals(detailCallsAfterFirstOpen, onlineEnv.aniListCatalogApi.detailCalls)

            // 2. Offline Anime: gracefully keeps Watched Winter 2027 fallback with no crash
            val offlineEnv = createEnv(
                initialEntries = entries,
                failDetailNetwork = true,
            )
            offlineEnv.viewModel.onRouteOpened(2027, ProfileLens.MERGED)
            advanceUntilIdle()
            val offlineFrieren = offlineEnv.viewModel.uiState.value.allEntries.first { it.item.displayTitle == "Frieren" }
            offlineEnv.viewModel.onOpenMemory(offlineFrieren)
            advanceUntilIdle()
            assertEquals("Winter 2027", offlineEnv.viewModel.uiState.value.selectedMemory?.seasonDisplayValue)
            assertFalse(offlineEnv.viewModel.uiState.value.selectedMemory!!.isBroadcastSeason)
        }

    private data class TestEnv(
        val viewModel: YearActivityViewModel,
        val aniListCatalogApi: FakeAniListCatalogApi,
    )

    private fun createEnv(
        initialEntries: List<ProviderAnimeEntryEntity>,
        detailResponse: AniListMediaDetailResponseDto = AniListMediaDetailResponseDto(),
        failDetailNetwork: Boolean = false,
    ): TestEnv {
        val store = FakeSessionStore(
            StoredSessions(
                activeProvider = AuthProvider.ANILIST,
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
            ),
        )
        val dao = InMemoryWatchlistDao(initialEntries)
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
            malListApi = FakeMalListApi(),
            aniListListApi = FakeAniListListApi(),
            clock = fixedClock,
            ioDispatcher = testDispatcher,
            computeDispatcher = testDispatcher,
        )
        val aniListCatalogApi = FakeAniListCatalogApi(
            detailResponse = detailResponse,
            failDetailNetwork = failDetailNetwork,
        )
        val catalogRepository = CatalogSearchRepository(
            sessionStore = store,
            authRepository = authRepository,
            malCatalogApi = FakeMalCatalogApi(),
            aniListCatalogApi = aniListCatalogApi,
            malClientId = "mal_client",
            clock = fixedClock,
            ioDispatcher = testDispatcher,
        )
        val viewModel = YearActivityViewModel(
            watchlistRepository = watchlistRepository,
            catalogSearchRepository = catalogRepository,
            clock = fixedClock,
        )
        return TestEnv(viewModel = viewModel, aniListCatalogApi = aniListCatalogApi)
    }

    private fun entry(
        provider: AuthProvider,
        kind: MediaTypeKind,
        id: Long,
        idMal: Long?,
        title: String,
        status: UnifiedWatchStatus,
        score10: Double = 0.0,
        startedAtIso: String? = null,
        completedAtIso: String? = null,
    ) = ProviderAnimeEntryEntity(
        provider = provider,
        mediaTypeKind = kind,
        providerMediaId = id,
        idMal = idMal,
        titleRomaji = title,
        titleEnglish = title,
        totalEpisodes = 28,
        mediaType = if (kind == MediaTypeKind.MANGA) "manga" else "tv",
        userStatus = status,
        progress = 28,
        scoreRaw = score10,
        scoreNormalized10 = score10,
        updatedAtEpochSec = 100L,
        startedAtIso = startedAtIso,
        completedAtIso = completedAtIso,
    )

    private class FakeAniListCatalogApi(
        private val detailResponse: AniListMediaDetailResponseDto,
        private val failDetailNetwork: Boolean,
    ) : AniListCatalogApi {
        var detailCalls = 0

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
            detailCalls++
            if (failDetailNetwork) throw IOException("Offline")
            return detailResponse
        }
    }

    private class FakeMalCatalogApi : MalCatalogApi {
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
        ): MalAnimeCatalogNodeDto = throw IOException("Offline")

        override suspend fun getMangaDetail(
            authorization: String?,
            clientId: String?,
            mangaId: Long,
            fields: String,
        ): MalMangaCatalogNodeDto = throw IOException("Offline")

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

    private class FakeMalListApi : MalListApi {
        override suspend fun getAnimeList(
            authorization: String,
            fields: String,
            limit: Int,
            offset: Int,
            nsfw: Boolean,
        ): MalAnimeListResponseDto = MalAnimeListResponseDto()

        override suspend fun getAnimeListPage(authorization: String, nextUrl: String): MalAnimeListResponseDto =
            MalAnimeListResponseDto()

        override suspend fun updateListStatus(
            authorization: String,
            animeId: Long,
            status: String?,
            isRewatching: Boolean?,
            score: Int?,
            numWatchedEpisodes: Int?,
            startDate: String?,
            finishDate: String?,
        ): MalListStatusDto = MalListStatusDto(status = status ?: "watching")

        override suspend fun deleteListStatus(authorization: String, animeId: Long): Response<Unit> =
            Response.success(Unit)

        override suspend fun getMangaList(
            authorization: String,
            fields: String,
            limit: Int,
            offset: Int,
            nsfw: Boolean,
        ): MalMangaListResponseDto = MalMangaListResponseDto()

        override suspend fun getMangaListPage(authorization: String, nextUrl: String): MalMangaListResponseDto =
            MalMangaListResponseDto()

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
        ): MalMangaListStatusDto = MalMangaListStatusDto(status = status ?: "reading")

        override suspend fun deleteMangaListStatus(authorization: String, mangaId: Long): Response<Unit> =
            Response.success(Unit)
    }

    private class FakeAniListListApi : AniListListApi {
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
        ): AniListSaveEntryResponseDto = AniListSaveEntryResponseDto(
            data = AniListSaveEntryDataDto(
                saveMediaListEntry = AniListSavedEntryDto(id = 1L, status = "CURRENT"),
            ),
        )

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
    ) : WatchlistDao {
        private val entriesFlow = MutableStateFlow(initialEntries)
        private val linksFlow = MutableStateFlow<List<MediaLinkMapEntity>>(emptyList())
        private val pendingFlow = MutableStateFlow<List<PendingMutationEntity>>(emptyList())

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
        override suspend fun deleteEntry(provider: AuthProvider, mediaTypeKind: MediaTypeKind, providerMediaId: Long) = Unit
        override suspend fun deleteEntriesByIds(provider: AuthProvider, mediaTypeKind: MediaTypeKind, mediaIds: List<Long>) = Unit
        override suspend fun deleteEntriesForProvider(provider: AuthProvider) = Unit
        override fun observeAllLinkMaps(): Flow<List<MediaLinkMapEntity>> = linksFlow
        override fun observeLinkMapsByMediaType(mediaTypeKind: MediaTypeKind): Flow<List<MediaLinkMapEntity>> =
            linksFlow.map { list -> list.filter { it.mediaTypeKind == mediaTypeKind } }

        override suspend fun getAllLinkMaps(): List<MediaLinkMapEntity> = linksFlow.value
        override suspend fun getLinkMapsByMediaType(mediaTypeKind: MediaTypeKind) =
            linksFlow.value.filter { it.mediaTypeKind == mediaTypeKind }

        override suspend fun getLinkMapsForGroup(mediaTypeKind: MediaTypeKind, mergeGroupId: String) =
            linksFlow.value.filter { it.mediaTypeKind == mediaTypeKind && it.mergeGroupId == mergeGroupId }

        override suspend fun upsertLinkMaps(links: List<MediaLinkMapEntity>) = Unit
        override suspend fun deleteLinkMapsByGroup(mediaTypeKind: MediaTypeKind, mergeGroupId: String) = Unit
        override suspend fun deleteLinkMap(provider: AuthProvider, mediaTypeKind: MediaTypeKind, providerMediaId: Long) = Unit
        override suspend fun deleteLinkMapsForProvider(provider: AuthProvider) = Unit
        override suspend fun deleteOrphanSingleProviderLinkGroups() = Unit
        override fun observePendingMutations(): Flow<List<PendingMutationEntity>> = pendingFlow
        override fun observePendingMutationsByMediaType(mediaTypeKind: MediaTypeKind): Flow<List<PendingMutationEntity>> =
            pendingFlow.map { list -> list.filter { it.mediaTypeKind == mediaTypeKind } }

        override suspend fun getAllPendingMutations(): List<PendingMutationEntity> = pendingFlow.value
        override suspend fun getPendingMediaIdsForProvider(provider: AuthProvider, mediaTypeKind: MediaTypeKind) = emptyList<Long>()
        override suspend fun getPendingMutation(provider: AuthProvider, mediaTypeKind: MediaTypeKind, providerMediaId: Long) = null
        override suspend fun insertOrReplacePendingMutation(mutation: PendingMutationEntity) = Unit
        override suspend fun deletePendingMutation(provider: AuthProvider, mediaTypeKind: MediaTypeKind, providerMediaId: Long) = Unit
        override suspend fun deletePendingMutationsForProvider(provider: AuthProvider) = Unit
    }
}
