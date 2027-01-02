package com.manny0730.dango.data.list

import com.manny0730.dango.core.database.MediaLinkMapEntity
import com.manny0730.dango.core.database.MediaTypeKind
import com.manny0730.dango.core.database.PendingMutationEntity
import com.manny0730.dango.core.database.ProviderAnimeEntryEntity
import com.manny0730.dango.core.database.UnifiedWatchStatus
import com.manny0730.dango.core.database.WatchlistDao
import com.manny0730.dango.core.network.NetworkFactory
import com.manny0730.dango.core.network.RateLimitException
import com.manny0730.dango.core.security.AniListSession
import com.manny0730.dango.core.security.AuthProvider
import com.manny0730.dango.core.security.MalSession
import com.manny0730.dango.core.security.SessionStore
import com.manny0730.dango.core.security.StoredSessions
import com.manny0730.dango.core.security.UserProfile
import com.manny0730.dango.data.auth.AniListApi
import com.manny0730.dango.data.auth.AniListMediaListOptionsDto
import com.manny0730.dango.data.auth.AniListViewerResponseDto
import com.manny0730.dango.data.auth.AuthRepository
import com.manny0730.dango.data.auth.GraphQlRequest
import com.manny0730.dango.data.auth.MalAuthApi
import com.manny0730.dango.data.auth.MalTokenResponseDto
import com.manny0730.dango.data.auth.MalUserApi
import com.manny0730.dango.data.auth.MalUserDto
import com.manny0730.dango.data.auth.PendingOAuthStore
import com.manny0730.dango.data.catalog.CatalogMediaItem
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonObject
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
class WatchlistRepositorySyncTest {

    private val testDispatcher = StandardTestDispatcher()

    @Test
    fun partialFailure_queuesOnlyFailedProviderInOutboxAndFlushesOnRecovery() = runTest(testDispatcher) {
        var nowMillis = 10_000L
        val dao = FakeWatchlistDao()
        val sessionStore = createDualSessionStore()
        val malApi = FakeMalListApi()
        val alApi = FakeAniListListApi(saveRateLimitSeconds = 18)
        val repository = createRepository(
            dao = dao,
            sessionStore = sessionStore,
            malListApi = malApi,
            aniListListApi = alApi,
            clockMillis = { nowMillis },
        )

        dao.upsertEntries(
            listOf(
                ProviderAnimeEntryEntity(
                    provider = AuthProvider.MAL,
                    mediaTypeKind = MediaTypeKind.ANIME,
                    providerMediaId = 52991L,
                    idMal = 52991L,
                    titleRomaji = "Frieren",
                    totalEpisodes = 28,
                    userStatus = UnifiedWatchStatus.WATCHING,
                    progress = 10,
                    scoreRaw = 9.0,
                    scoreNormalized10 = 9.0,
                ),
                ProviderAnimeEntryEntity(
                    provider = AuthProvider.ANILIST,
                    mediaTypeKind = MediaTypeKind.ANIME,
                    providerMediaId = 154587L,
                    providerListEntryId = 700L,
                    idMal = 52991L,
                    titleRomaji = "Frieren",
                    totalEpisodes = 28,
                    userStatus = UnifiedWatchStatus.WATCHING,
                    progress = 10,
                    scoreRaw = 90.0,
                    scoreNormalized10 = 9.0,
                ),
            ),
        )

        val item = repository.observeWatchlist(WatchlistMode.MERGED, MediaTypeKind.ANIME).first().single()
        val (_, dispatchResult) = repository.incrementEpisode(item)

        assertTrue(dispatchResult is MutationDispatchResult.PartiallyQueued)
        val partial = dispatchResult as MutationDispatchResult.PartiallyQueued
        assertEquals(setOf(AuthProvider.MAL), partial.succeededProviders)
        assertEquals(setOf(AuthProvider.ANILIST), partial.queuedProviders)
        assertEquals(18, partial.retryAfterSeconds)

        assertEquals(11, dao.getEntry(AuthProvider.MAL, MediaTypeKind.ANIME, 52991L)?.progress)
        assertEquals(11, dao.getEntry(AuthProvider.ANILIST, MediaTypeKind.ANIME, 154587L)?.progress)

        val queued = dao.getAllPendingMutations()
        assertEquals(1, queued.size)
        assertEquals(AuthProvider.ANILIST, queued.first().provider)
        assertEquals(MediaTypeKind.ANIME, queued.first().mediaTypeKind)
        assertEquals(154587L, queued.first().providerMediaId)
        assertEquals(nowMillis + 18_000L, queued.first().nextRetryAfterMillis)

        nowMillis += 5_000L
        val earlyFlush = repository.flushPendingMutations()
        assertEquals(0, earlyFlush.flushedCount)
        assertEquals(1, earlyFlush.remainingCount)

        nowMillis += 20_000L
        alApi.saveRateLimitSeconds = null
        val recoveredFlush = repository.flushPendingMutations()
        assertEquals(1, recoveredFlush.flushedCount)
        assertEquals(0, recoveredFlush.remainingCount)
        assertTrue(dao.getAllPendingMutations().isEmpty())
        assertEquals(1, alApi.savedCalls.size)
    }

    @Test
    fun fullSync_prunesStaleRowsWhilePreservingPendingAndIsolatingAnimeAndManga() = runTest(testDispatcher) {
        val dao = FakeWatchlistDao()
        val sessionStore = createDualSessionStore(aniListScoreFormat = "POINT_10")
        val malApi = FakeMalListApi(
            pages = listOf(
                MalAnimeListResponseDto(
                    data = listOf(malItem(id = 1L, title = "Cowboy Bebop", episodes = 26, watched = 5)),
                    paging = MalPagingDto(next = "https://api.myanimelist.net/v2/users/@me/animelist?offset=100"),
                ),
                MalAnimeListResponseDto(
                    data = listOf(malItem(id = 2L, title = "Page 2 Show", episodes = 24, watched = 2)),
                    paging = null,
                ),
            ),
            mangaPages = listOf(
                MalMangaListResponseDto(
                    data = listOf(malMangaItem(id = 1L, title = "Monster", chapters = 162, volumes = 18, readChapters = 40, readVolumes = 5)),
                ),
            ),
            failFirstWith401 = true,
        )
        val alApi = FakeAniListListApi(
            animeCollection = AniListMediaListCollectionDto(
                user = AniListCollectionUserDto(
                    mediaListOptions = AniListMediaListOptionsDto(scoreFormat = "POINT_100"),
                ),
                lists = listOf(
                    AniListMediaListGroupDto(
                        name = "Watching",
                        isCustomList = false,
                        entries = listOf(
                            AniListMediaListEntryDto(
                                id = 50L,
                                status = "CURRENT",
                                score = 85.0,
                                progress = 4,
                                updatedAt = 500L,
                                media = AniListMediaDto(
                                    id = 100L,
                                    idMal = 1L,
                                    title = AniListTitleDto(romaji = "Cowboy Bebop"),
                                    episodes = 26,
                                ),
                            ),
                        ),
                    ),
                ),
            ),
            mangaCollection = AniListMediaListCollectionDto(
                lists = listOf(
                    AniListMediaListGroupDto(
                        name = "Reading",
                        isCustomList = false,
                        entries = listOf(
                            AniListMediaListEntryDto(
                                id = 60L,
                                status = "CURRENT",
                                score = 90.0,
                                progress = 40,
                                progressVolumes = 5,
                                updatedAt = 600L,
                                media = AniListMediaDto(
                                    id = 30001L,
                                    idMal = 1L,
                                    title = AniListTitleDto(romaji = "Monster"),
                                    chapters = 162,
                                    volumes = 18,
                                ),
                            ),
                        ),
                    ),
                ),
            ),
        )
        val repository = createRepository(
            dao = dao,
            sessionStore = sessionStore,
            malListApi = malApi,
            aniListListApi = alApi,
        )

        dao.upsertEntries(
            listOf(
                ProviderAnimeEntryEntity(
                    provider = AuthProvider.MAL,
                    mediaTypeKind = MediaTypeKind.ANIME,
                    providerMediaId = 99L,
                    idMal = 99L,
                    titleRomaji = "Deleted Remotely",
                    userStatus = UnifiedWatchStatus.WATCHING,
                    progress = 1,
                    scoreRaw = 0.0,
                    scoreNormalized10 = 0.0,
                ),
                ProviderAnimeEntryEntity(
                    provider = AuthProvider.MAL,
                    mediaTypeKind = MediaTypeKind.ANIME,
                    providerMediaId = 88L,
                    idMal = 88L,
                    titleRomaji = "Pending Offline Edit",
                    userStatus = UnifiedWatchStatus.WATCHING,
                    progress = 7,
                    scoreRaw = 0.0,
                    scoreNormalized10 = 0.0,
                ),
            ),
        )
        dao.insertOrReplacePendingMutation(
            PendingMutationEntity(
                provider = AuthProvider.MAL,
                mediaTypeKind = MediaTypeKind.ANIME,
                providerMediaId = 88L,
                payloadJson = "{}",
                createdAt = 1000L,
                nextRetryAfterMillis = Long.MAX_VALUE,
            ),
        )

        // Sync Manga first, then Anime: neither sync may collide with or prune the other even
        // though both have MAL ID = 1.
        assertEquals(SyncOutcome.Success, repository.sync(WatchlistMode.MERGED, MediaTypeKind.MANGA))
        assertEquals(SyncOutcome.Success, repository.sync(WatchlistMode.MERGED, MediaTypeKind.ANIME))

        assertEquals("mal_access_refreshed", sessionStore.currentSessions().malSession?.accessToken)
        assertEquals(5, dao.getEntry(AuthProvider.MAL, MediaTypeKind.ANIME, 1L)?.progress)
        assertEquals(2, dao.getEntry(AuthProvider.MAL, MediaTypeKind.ANIME, 2L)?.progress)
        assertEquals(40, dao.getEntry(AuthProvider.MAL, MediaTypeKind.MANGA, 1L)?.progress)
        assertEquals(5, dao.getEntry(AuthProvider.MAL, MediaTypeKind.MANGA, 1L)?.progressVolumes)

        assertNull(dao.getEntry(AuthProvider.MAL, MediaTypeKind.ANIME, 99L))
        assertEquals(7, dao.getEntry(AuthProvider.MAL, MediaTypeKind.ANIME, 88L)?.progress)

        assertEquals("POINT_100", sessionStore.currentSessions().anilistSession?.profile?.scoreFormat)
        assertEquals(8.5, dao.getEntry(AuthProvider.ANILIST, MediaTypeKind.ANIME, 100L)!!.scoreNormalized10, 0.001)
    }

    @Test
    fun mangaMergedMutation_incrementsChapterUpdatesVolumesAndSupportsQuickMoveAndUndo() = runTest(testDispatcher) {
        val dao = FakeWatchlistDao()
        val sessionStore = createDualSessionStore()
        val malApi = FakeMalListApi()
        val alApi = FakeAniListListApi()
        val repository = createRepository(
            dao = dao,
            sessionStore = sessionStore,
            malListApi = malApi,
            aniListListApi = alApi,
        )

        dao.upsertEntries(
            listOf(
                ProviderAnimeEntryEntity(
                    provider = AuthProvider.MAL,
                    mediaTypeKind = MediaTypeKind.MANGA,
                    providerMediaId = 2L,
                    idMal = 2L,
                    titleRomaji = "Berserk",
                    totalEpisodes = 376,
                    totalVolumes = 42,
                    userStatus = UnifiedWatchStatus.WATCHING,
                    progress = 50,
                    progressVolumes = 6,
                    scoreRaw = 9.0,
                    scoreNormalized10 = 9.0,
                ),
                ProviderAnimeEntryEntity(
                    provider = AuthProvider.ANILIST,
                    mediaTypeKind = MediaTypeKind.MANGA,
                    providerMediaId = 30002L,
                    providerListEntryId = 801L,
                    idMal = 2L,
                    titleRomaji = "Berserk",
                    totalEpisodes = 376,
                    totalVolumes = 42,
                    userStatus = UnifiedWatchStatus.WATCHING,
                    progress = 50,
                    progressVolumes = 6,
                    scoreRaw = 90.0,
                    scoreNormalized10 = 9.0,
                ),
            ),
        )

        val mangaItem = repository.observeWatchlist(WatchlistMode.MERGED, MediaTypeKind.MANGA).first().single()
        val (snapshot, dispatch) = repository.updateEntry(
            item = mangaItem,
            status = UnifiedWatchStatus.WATCHING,
            progress = 55,
            progressVolumes = 7,
            scoreNormalized10 = 9.5,
            isRewatching = true,
        )
        assertEquals(MutationDispatchResult.Synced, dispatch)

        assertEquals(1, malApi.mangaUpdatedCalls.size)
        val malCall = malApi.mangaUpdatedCalls.single()
        assertEquals(2L, malCall.mangaId)
        assertEquals("reading", malCall.status)
        assertEquals(true, malCall.isRereading)
        assertEquals(55, malCall.numChaptersRead)
        assertEquals(7, malCall.numVolumesRead)

        assertEquals(1, alApi.savedCalls.size)
        val alVars = alApi.savedCalls.single().variables
        assertEquals(55, alVars["progress"]?.jsonPrimitive?.int)
        assertEquals(7, alVars["progressVolumes"]?.jsonPrimitive?.int)
        assertEquals("REPEATING", alVars["status"]?.jsonPrimitive?.content)

        // Undo restores chapters & volumes cleanly.
        assertEquals(MutationDispatchResult.Synced, repository.undoMutation(snapshot))
        assertEquals(50, dao.getEntry(AuthProvider.MAL, MediaTypeKind.MANGA, 2L)?.progress)
        assertEquals(6, dao.getEntry(AuthProvider.MAL, MediaTypeKind.MANGA, 2L)?.progressVolumes)

        // Quick-move to ON_HOLD clears isRewatching and moves status cleanly.
        val reloaded = repository.observeWatchlist(WatchlistMode.MERGED, MediaTypeKind.MANGA).first().single()
        val (_, moveResult) = repository.quickMoveStatus(reloaded, UnifiedWatchStatus.ON_HOLD)
        assertEquals(MutationDispatchResult.Synced, moveResult)
        assertEquals(UnifiedWatchStatus.ON_HOLD, dao.getEntry(AuthProvider.MAL, MediaTypeKind.MANGA, 2L)?.userStatus)
        assertEquals(UnifiedWatchStatus.ON_HOLD, dao.getEntry(AuthProvider.ANILIST, MediaTypeKind.MANGA, 30002L)?.userStatus)
    }

    @Test
    fun splitCourIncrementAndUndo_restoresExactPreviousStatesAcrossBothProviders() = runTest(testDispatcher) {
        val dao = FakeWatchlistDao()
        val sessionStore = createDualSessionStore()
        val malApi = FakeMalListApi()
        val alApi = FakeAniListListApi()
        val repository = createRepository(
            dao = dao,
            sessionStore = sessionStore,
            malListApi = malApi,
            aniListListApi = alApi,
        )

        dao.upsertEntries(
            listOf(
                ProviderAnimeEntryEntity(
                    provider = AuthProvider.MAL,
                    mediaTypeKind = MediaTypeKind.ANIME,
                    providerMediaId = 51179L,
                    idMal = 51179L,
                    titleRomaji = "Show Part 1",
                    totalEpisodes = 12,
                    userStatus = UnifiedWatchStatus.WATCHING,
                    progress = 12,
                    scoreRaw = 8.0,
                    scoreNormalized10 = 8.0,
                ),
                ProviderAnimeEntryEntity(
                    provider = AuthProvider.MAL,
                    mediaTypeKind = MediaTypeKind.ANIME,
                    providerMediaId = 55888L,
                    idMal = 55888L,
                    titleRomaji = "Show Part 2",
                    totalEpisodes = 12,
                    userStatus = UnifiedWatchStatus.PLAN_TO_WATCH,
                    progress = 0,
                    scoreRaw = 0.0,
                    scoreNormalized10 = 0.0,
                ),
                ProviderAnimeEntryEntity(
                    provider = AuthProvider.ANILIST,
                    mediaTypeKind = MediaTypeKind.ANIME,
                    providerMediaId = 146065L,
                    providerListEntryId = 701L,
                    idMal = 51179L,
                    titleRomaji = "Show",
                    totalEpisodes = 24,
                    userStatus = UnifiedWatchStatus.WATCHING,
                    progress = 12,
                    scoreRaw = 80.0,
                    scoreNormalized10 = 8.0,
                ),
            ),
        )
        repository.saveSplitCourChain(
            existingGroupIds = emptyList(),
            malPartIds = listOf(51179L, 55888L),
            anilistPartIds = listOf(146065L),
            primaryDisplayProvider = AuthProvider.ANILIST,
            mediaTypeKind = MediaTypeKind.ANIME,
        )

        val chained = repository.observeWatchlist(WatchlistMode.MERGED, MediaTypeKind.ANIME).first().single()
        val (snapshot, dispatch) = repository.incrementEpisode(chained)
        assertEquals(MutationDispatchResult.Synced, dispatch)

        assertEquals(13, dao.getEntry(AuthProvider.ANILIST, MediaTypeKind.ANIME, 146065L)?.progress)
        assertEquals(UnifiedWatchStatus.COMPLETED, dao.getEntry(AuthProvider.MAL, MediaTypeKind.ANIME, 51179L)?.userStatus)
        assertEquals(1, dao.getEntry(AuthProvider.MAL, MediaTypeKind.ANIME, 55888L)?.progress)
        assertEquals(UnifiedWatchStatus.WATCHING, dao.getEntry(AuthProvider.MAL, MediaTypeKind.ANIME, 55888L)?.userStatus)

        val undoDispatch = repository.undoMutation(snapshot)
        assertEquals(MutationDispatchResult.Synced, undoDispatch)
        assertEquals(12, dao.getEntry(AuthProvider.ANILIST, MediaTypeKind.ANIME, 146065L)?.progress)
        assertEquals(UnifiedWatchStatus.WATCHING, dao.getEntry(AuthProvider.MAL, MediaTypeKind.ANIME, 51179L)?.userStatus)
        assertEquals(0, dao.getEntry(AuthProvider.MAL, MediaTypeKind.ANIME, 55888L)?.progress)
        assertEquals(UnifiedWatchStatus.PLAN_TO_WATCH, dao.getEntry(AuthProvider.MAL, MediaTypeKind.ANIME, 55888L)?.userStatus)
    }

    @Test
    fun clearProviderData_wipesSignedOutProviderAnimeAndMangaAndPrunesOrphanLinkMapRows() = runTest(testDispatcher) {
        val dao = FakeWatchlistDao()
        val sessionStore = createDualSessionStore()
        val repository = createRepository(dao = dao, sessionStore = sessionStore)

        dao.upsertEntries(
            listOf(
                ProviderAnimeEntryEntity(
                    provider = AuthProvider.MAL,
                    mediaTypeKind = MediaTypeKind.ANIME,
                    providerMediaId = 10L,
                    idMal = 10L,
                    titleRomaji = "MAL Show",
                    totalEpisodes = 12,
                    userStatus = UnifiedWatchStatus.WATCHING,
                    progress = 3,
                    scoreRaw = 0.0,
                    scoreNormalized10 = 0.0,
                ),
                ProviderAnimeEntryEntity(
                    provider = AuthProvider.MAL,
                    mediaTypeKind = MediaTypeKind.MANGA,
                    providerMediaId = 10L,
                    idMal = 10L,
                    titleRomaji = "MAL Manga",
                    totalEpisodes = 50,
                    userStatus = UnifiedWatchStatus.WATCHING,
                    progress = 12,
                    scoreRaw = 0.0,
                    scoreNormalized10 = 0.0,
                ),
                ProviderAnimeEntryEntity(
                    provider = AuthProvider.ANILIST,
                    mediaTypeKind = MediaTypeKind.ANIME,
                    providerMediaId = 20L,
                    idMal = 10L,
                    titleRomaji = "AL Show",
                    totalEpisodes = 12,
                    userStatus = UnifiedWatchStatus.WATCHING,
                    progress = 3,
                    scoreRaw = 0.0,
                    scoreNormalized10 = 0.0,
                ),
            ),
        )
        repository.saveSplitCourChain(
            existingGroupIds = emptyList(),
            malPartIds = listOf(10L),
            anilistPartIds = listOf(20L),
            primaryDisplayProvider = AuthProvider.ANILIST,
            mediaTypeKind = MediaTypeKind.ANIME,
        )
        assertEquals(2, dao.getAllLinkMaps().size)

        repository.clearProviderData(AuthProvider.MAL)

        assertNull(dao.getEntry(AuthProvider.MAL, MediaTypeKind.ANIME, 10L))
        assertNull(dao.getEntry(AuthProvider.MAL, MediaTypeKind.MANGA, 10L))
        assertEquals(3, dao.getEntry(AuthProvider.ANILIST, MediaTypeKind.ANIME, 20L)?.progress)
        assertTrue(dao.getAllLinkMaps().isEmpty())
    }

    @Test
    fun saveSplitCourChain_autoAddsUnlistedAniListEntrySyncsOneToOneAndPersistsEntryIdForDelete() = runTest(testDispatcher) {
        val dao = FakeWatchlistDao()
        val sessionStore = createDualSessionStore(aniListScoreFormat = "POINT_100")
        val malApi = FakeMalListApi()
        val alApi = FakeAniListListApi()
        val repository = createRepository(
            dao = dao,
            sessionStore = sessionStore,
            malListApi = malApi,
            aniListListApi = alApi,
        )

        // Existing MAL-only Manga entry
        dao.upsertEntry(
            ProviderAnimeEntryEntity(
                provider = AuthProvider.MAL,
                mediaTypeKind = MediaTypeKind.MANGA,
                providerMediaId = 136210L,
                idMal = 136210L,
                titleRomaji = "Sudachi no Maoujou",
                titleEnglish = "The Fledgling Demon Lord's Starter Shop",
                totalEpisodes = 42,
                totalVolumes = 8,
                userStatus = UnifiedWatchStatus.WATCHING,
                progress = 19,
                progressVolumes = 3,
                scoreRaw = 8.0,
                scoreNormalized10 = 8.0,
            ),
        )

        val unlistedAniListMatch = CatalogMediaItem(
            provider = AuthProvider.ANILIST,
            mediaTypeKind = MediaTypeKind.MANGA,
            providerMediaId = 140999L,
            idMal = 136210L,
            titleRomaji = "Sudachi no Maoujou",
            titleEnglish = "The Fledgling Demon Lord's Starter Shop",
            totalUnits = 42,
            totalVolumes = 8,
            mediaFormat = "MANGA",
            meanScore10 = 7.6,
            isInUserList = false,
        )

        val dispatch = repository.saveSplitCourChain(
            existingGroupIds = listOf("single:MANGA:MAL:136210"),
            malPartIds = listOf(136210L),
            anilistPartIds = listOf(140999L),
            primaryDisplayProvider = AuthProvider.ANILIST,
            mediaTypeKind = MediaTypeKind.MANGA,
            catalogAdditions = listOf(unlistedAniListMatch),
        )

        assertEquals(MutationDispatchResult.Synced, dispatch)

        // Inserted into provider_anime_entries synced 1:1 from MAL + persisted returned MediaList.id (700L).
        val addedAl = dao.getEntry(AuthProvider.ANILIST, MediaTypeKind.MANGA, 140999L)!!
        assertEquals(UnifiedWatchStatus.WATCHING, addedAl.userStatus)
        assertEquals(19, addedAl.progress)
        assertEquals(3, addedAl.progressVolumes)
        assertEquals(8.0, addedAl.scoreNormalized10, 0.001)
        assertEquals(80.0, addedAl.scoreRaw, 0.001)
        assertEquals(700L, addedAl.providerListEntryId)

        // Persisted media_link_map binds both MAL and AniList under the same manual group.
        val links = dao.getLinkMapsByMediaType(MediaTypeKind.MANGA)
        assertEquals(2, links.size)
        assertEquals(1, links.map { it.mergeGroupId }.distinct().size)

        // Dispatched SaveMediaListEntry to AniList with synced progress/volumes.
        assertEquals(1, alApi.savedCalls.size)
        val savedVars = alApi.savedCalls.single().variables
        assertEquals(140999, savedVars["mediaId"]?.jsonPrimitive?.int)
        assertEquals(19, savedVars["progress"]?.jsonPrimitive?.int)
        assertEquals(3, savedVars["progressVolumes"]?.jsonPrimitive?.int)

        // Subsequent delete immediately works using the persisted providerListEntryId (700L) without refresh.
        val reconciled = repository.observeWatchlist(WatchlistMode.MERGED, MediaTypeKind.MANGA).first().single()
        val (_, deleteDispatch) = repository.deleteEntry(reconciled)
        assertEquals(MutationDispatchResult.Synced, deleteDispatch)
        assertEquals(listOf(700), alApi.deletedIds)
    }

    @Test
    fun saveSplitCourChain_unlistedPart2QueuesOfflineAndDefaultsToPlanToWatchZero() = runTest(testDispatcher) {
        val dao = FakeWatchlistDao()
        val sessionStore = createDualSessionStore()
        val malApi = FakeMalListApi(failUpdatesWithRateLimitSeconds = 25)
        val alApi = FakeAniListListApi()
        val repository = createRepository(
            dao = dao,
            sessionStore = sessionStore,
            malListApi = malApi,
            aniListListApi = alApi,
        )

        dao.upsertEntries(
            listOf(
                ProviderAnimeEntryEntity(
                    provider = AuthProvider.MAL,
                    mediaTypeKind = MediaTypeKind.ANIME,
                    providerMediaId = 51179L,
                    idMal = 51179L,
                    titleRomaji = "Show Part 1",
                    totalEpisodes = 12,
                    userStatus = UnifiedWatchStatus.WATCHING,
                    progress = 8,
                    scoreRaw = 8.0,
                    scoreNormalized10 = 8.0,
                ),
                ProviderAnimeEntryEntity(
                    provider = AuthProvider.ANILIST,
                    mediaTypeKind = MediaTypeKind.ANIME,
                    providerMediaId = 146065L,
                    providerListEntryId = 701L,
                    idMal = 51179L,
                    titleRomaji = "Show",
                    totalEpisodes = 24,
                    userStatus = UnifiedWatchStatus.WATCHING,
                    progress = 8,
                    scoreRaw = 80.0,
                    scoreNormalized10 = 8.0,
                ),
            ),
        )

        val unlistedPart2 = CatalogMediaItem(
            provider = AuthProvider.MAL,
            mediaTypeKind = MediaTypeKind.ANIME,
            providerMediaId = 55888L,
            idMal = 55888L,
            titleRomaji = "Show Part 2",
            totalUnits = 12,
            mediaFormat = "tv",
            isInUserList = false,
        )

        val dispatch = repository.saveSplitCourChain(
            existingGroupIds = listOf("auto:ANIME:mal:51179"),
            malPartIds = listOf(51179L, 55888L),
            anilistPartIds = listOf(146065L),
            primaryDisplayProvider = AuthProvider.ANILIST,
            mediaTypeKind = MediaTypeKind.ANIME,
            catalogAdditions = listOf(unlistedPart2),
        )

        assertTrue(dispatch is MutationDispatchResult.QueuedOffline)
        val queued = dispatch as MutationDispatchResult.QueuedOffline
        assertEquals(setOf(AuthProvider.MAL), queued.queuedProviders)
        assertEquals(25, queued.retryAfterSeconds)

        // Part 2 inserted locally as PLAN_TO_WATCH progress 0.
        val part2 = dao.getEntry(AuthProvider.MAL, MediaTypeKind.ANIME, 55888L)!!
        assertEquals(UnifiedWatchStatus.PLAN_TO_WATCH, part2.userStatus)
        assertEquals(0, part2.progress)

        // Link map stores offset 12 and span 12 for Part 2.
        val malLinks = dao.getLinkMapsByMediaType(MediaTypeKind.ANIME)
            .filter { it.provider == AuthProvider.MAL }
            .sortedBy { it.sequenceOrder }
        assertEquals(listOf(51179L, 55888L), malLinks.map { it.providerMediaId })
        assertEquals(12, malLinks[1].episodeOffset)
        assertEquals(12, malLinks[1].episodeSpan)

        // Pending mutation queued for MAL Part 2 so it flushes once rate-limit clears.
        val outbox = dao.getAllPendingMutations()
        assertEquals(1, outbox.size)
        assertEquals(AuthProvider.MAL, outbox.single().provider)
        assertEquals(55888L, outbox.single().providerMediaId)
    }

    @Test
    fun addCatalogMedia_autoMatchedIdMalAddsBothLinksMapPersistsEntryIdAndSupportsDelete() = runTest(testDispatcher) {
        val dao = FakeWatchlistDao()
        val sessionStore = createDualSessionStore(aniListScoreFormat = "POINT_100")
        val malApi = FakeMalListApi()
        val alApi = FakeAniListListApi()
        val repository = createRepository(
            dao = dao,
            sessionStore = sessionStore,
            malListApi = malApi,
            aniListListApi = alApi,
        )

        val malItem = CatalogMediaItem(
            provider = AuthProvider.MAL,
            mediaTypeKind = MediaTypeKind.ANIME,
            providerMediaId = 52991L,
            idMal = 52991L,
            titleRomaji = "Sousou no Frieren",
            titleEnglish = "Frieren: Beyond Journey's End",
            totalUnits = 28,
            mediaFormat = "tv",
        )
        val alItem = CatalogMediaItem(
            provider = AuthProvider.ANILIST,
            mediaTypeKind = MediaTypeKind.ANIME,
            providerMediaId = 154587L,
            idMal = 52991L,
            titleRomaji = "Sousou no Frieren",
            titleEnglish = "Frieren: Beyond Journey's End",
            totalUnits = 28,
            mediaFormat = "TV",
            nextAiringEpisode = 5,
            nextAiringAtEpochSec = 1900000000L,
        )

        val dispatch = repository.addCatalogMedia(
            mediaTypeKind = MediaTypeKind.ANIME,
            malItem = malItem,
            aniListItem = alItem,
            initialStatus = UnifiedWatchStatus.PLAN_TO_WATCH,
            isManualOverride = false,
        )
        assertEquals(MutationDispatchResult.Synced, dispatch)

        // Both entries upserted into Room, AniList providerListEntryId (700L) persisted immediately.
        val savedMal = dao.getEntry(AuthProvider.MAL, MediaTypeKind.ANIME, 52991L)!!
        val savedAl = dao.getEntry(AuthProvider.ANILIST, MediaTypeKind.ANIME, 154587L)!!
        assertEquals(UnifiedWatchStatus.PLAN_TO_WATCH, savedMal.userStatus)
        assertEquals(0, savedMal.progress)
        assertEquals(UnifiedWatchStatus.PLAN_TO_WATCH, savedAl.userStatus)
        assertEquals(700L, savedAl.providerListEntryId)
        assertEquals(5, savedAl.nextAiringEpisode)

        // Link map saved with auto groupId and isManualOverride = false.
        val links = dao.getLinkMapsByMediaType(MediaTypeKind.ANIME)
        assertEquals(2, links.size)
        assertTrue(links.all { !it.isManualOverride })
        assertTrue(links.all { it.mergeGroupId == "auto:ANIME:mal:52991" })

        // Both remote APIs were called.
        assertEquals(1, malApi.updatedCalls.size)
        assertEquals(1, alApi.savedCalls.size)

        // Reconciles cleanly as one merged item and deletes immediately using persisted entryId.
        val reconciled = repository.observeWatchlist(WatchlistMode.MERGED, MediaTypeKind.ANIME).first().single()
        assertTrue(reconciled.isLinkedAcrossProviders)
        val (_, deleteResult) = repository.deleteEntry(reconciled)
        assertEquals(MutationDispatchResult.Synced, deleteResult)
        assertEquals(listOf(700), alApi.deletedIds)
    }

    @Test
    fun addCatalogMedia_manualOverrideSetsIsManualOverrideAndManualGroupId() = runTest(testDispatcher) {
        val dao = FakeWatchlistDao()
        val sessionStore = createDualSessionStore()
        val malApi = FakeMalListApi()
        val alApi = FakeAniListListApi()
        val repository = createRepository(
            dao = dao,
            sessionStore = sessionStore,
            malListApi = malApi,
            aniListListApi = alApi,
        )

        val alNoIdMal = CatalogMediaItem(
            provider = AuthProvider.ANILIST,
            mediaTypeKind = MediaTypeKind.MANGA,
            providerMediaId = 140999L,
            idMal = null,
            titleRomaji = "Unlinked Title",
            totalUnits = 42,
        )
        val manualMal = CatalogMediaItem(
            provider = AuthProvider.MAL,
            mediaTypeKind = MediaTypeKind.MANGA,
            providerMediaId = 136210L,
            idMal = 136210L,
            titleRomaji = "Unlinked Title",
            totalUnits = 42,
        )

        val dispatch = repository.addCatalogMedia(
            mediaTypeKind = MediaTypeKind.MANGA,
            malItem = manualMal,
            aniListItem = alNoIdMal,
            initialStatus = UnifiedWatchStatus.WATCHING,
            isManualOverride = true,
        )
        assertEquals(MutationDispatchResult.Synced, dispatch)

        val links = dao.getLinkMapsByMediaType(MediaTypeKind.MANGA)
        assertEquals(2, links.size)
        assertTrue(links.all { it.isManualOverride })
        assertTrue(links.all { it.mergeGroupId.startsWith("manual:") })
        assertEquals(1, links.map { it.mergeGroupId }.distinct().size)

        // Reconciler keeps them linked despite AniList idMal == null.
        val reconciled = repository.observeWatchlist(WatchlistMode.MERGED, MediaTypeKind.MANGA).first().single()
        assertTrue(reconciled.isLinkedAcrossProviders)
        assertTrue(reconciled.isManualOverride)
    }

    @Test
    fun addCatalogMedia_skippingOneSideAddsSinglePlatformWithoutOrphanLink() = runTest(testDispatcher) {
        val dao = FakeWatchlistDao()
        val sessionStore = createDualSessionStore()
        val malApi = FakeMalListApi()
        val alApi = FakeAniListListApi()
        val repository = createRepository(
            dao = dao,
            sessionStore = sessionStore,
            malListApi = malApi,
            aniListListApi = alApi,
        )

        val alOnly = CatalogMediaItem(
            provider = AuthProvider.ANILIST,
            mediaTypeKind = MediaTypeKind.ANIME,
            providerMediaId = 180001L,
            idMal = null,
            titleRomaji = "AniList Only Show",
            totalUnits = 12,
        )

        val dispatch = repository.addCatalogMedia(
            mediaTypeKind = MediaTypeKind.ANIME,
            malItem = null,
            aniListItem = alOnly,
            initialStatus = UnifiedWatchStatus.PLAN_TO_WATCH,
            isManualOverride = false,
        )
        assertEquals(MutationDispatchResult.Synced, dispatch)

        assertTrue(dao.getAllLinkMaps().isEmpty())
        assertTrue(malApi.updatedCalls.isEmpty())
        assertEquals(1, alApi.savedCalls.size)
        assertEquals(700L, dao.getEntry(AuthProvider.ANILIST, MediaTypeKind.ANIME, 180001L)?.providerListEntryId)
    }

    @Test
    fun addCatalogMedia_partialFailure429QueuesOnlyFailedProviderAndPreservesExistingTrackedSide() = runTest(testDispatcher) {
        var nowMillis = 20_000L
        val dao = FakeWatchlistDao()
        val sessionStore = createDualSessionStore()
        val malApi = FakeMalListApi()
        val alApi = FakeAniListListApi(saveRateLimitSeconds = 22)
        val repository = createRepository(
            dao = dao,
            sessionStore = sessionStore,
            malListApi = malApi,
            aniListListApi = alApi,
            clockMillis = { nowMillis },
        )

        // Case 1: Both unlisted, AniList returns 429 -> MAL succeeds, ONLY AniList queued in pending_mutations.
        val malUnlisted = CatalogMediaItem(
            provider = AuthProvider.MAL,
            mediaTypeKind = MediaTypeKind.ANIME,
            providerMediaId = 57334L,
            idMal = 57334L,
            titleRomaji = "Dandadan",
            totalUnits = 12,
        )
        val alUnlisted = CatalogMediaItem(
            provider = AuthProvider.ANILIST,
            mediaTypeKind = MediaTypeKind.ANIME,
            providerMediaId = 171018L,
            idMal = 57334L,
            titleRomaji = "Dandadan",
            totalUnits = 12,
        )
        val partialResult = repository.addCatalogMedia(
            mediaTypeKind = MediaTypeKind.ANIME,
            malItem = malUnlisted,
            aniListItem = alUnlisted,
            initialStatus = UnifiedWatchStatus.PLAN_TO_WATCH,
        )
        assertTrue(partialResult is MutationDispatchResult.PartiallyQueued)
        val partial = partialResult as MutationDispatchResult.PartiallyQueued
        assertEquals(setOf(AuthProvider.MAL), partial.succeededProviders)
        assertEquals(setOf(AuthProvider.ANILIST), partial.queuedProviders)
        assertEquals(22, partial.retryAfterSeconds)

        val pending = dao.getAllPendingMutations()
        assertEquals(1, pending.size)
        assertEquals(AuthProvider.ANILIST, pending.single().provider)
        assertEquals(171018L, pending.single().providerMediaId)
        assertEquals(nowMillis + 22_000L, pending.single().nextRetryAfterMillis)

        // Case 2 (Safeguard #2): MAL side already exists in Room at Ep 14 WATCHING -> preserved untouched!
        alApi.saveRateLimitSeconds = null
        dao.upsertEntry(
            ProviderAnimeEntryEntity(
                provider = AuthProvider.MAL,
                mediaTypeKind = MediaTypeKind.ANIME,
                providerMediaId = 52991L,
                idMal = 52991L,
                titleRomaji = "Sousou no Frieren",
                totalEpisodes = 28,
                userStatus = UnifiedWatchStatus.WATCHING,
                progress = 14,
                scoreRaw = 9.0,
                scoreNormalized10 = 9.0,
            ),
        )
        val malCallCountBefore = malApi.updatedCalls.size
        val resultWithExisting = repository.addCatalogMedia(
            mediaTypeKind = MediaTypeKind.ANIME,
            malItem = CatalogMediaItem(
                provider = AuthProvider.MAL,
                mediaTypeKind = MediaTypeKind.ANIME,
                providerMediaId = 52991L,
                idMal = 52991L,
                titleRomaji = "Sousou no Frieren",
                totalUnits = 28,
            ),
            aniListItem = CatalogMediaItem(
                provider = AuthProvider.ANILIST,
                mediaTypeKind = MediaTypeKind.ANIME,
                providerMediaId = 154587L,
                idMal = 52991L,
                titleRomaji = "Sousou no Frieren",
                totalUnits = 28,
            ),
            initialStatus = UnifiedWatchStatus.PLAN_TO_WATCH,
        )
        assertEquals(MutationDispatchResult.Synced, resultWithExisting)
        // Existing MAL entry keeps Ep 14 & WATCHING untouched and does NOT trigger a MAL write!
        val preservedMal = dao.getEntry(AuthProvider.MAL, MediaTypeKind.ANIME, 52991L)!!
        assertEquals(UnifiedWatchStatus.WATCHING, preservedMal.userStatus)
        assertEquals(14, preservedMal.progress)
        assertEquals(9.0, preservedMal.scoreNormalized10, 0.001)
        assertEquals(malCallCountBefore, malApi.updatedCalls.size)
        // Unlisted AniList entry was added and linked.
        val addedAl = dao.getEntry(AuthProvider.ANILIST, MediaTypeKind.ANIME, 154587L)!!
        assertEquals(UnifiedWatchStatus.PLAN_TO_WATCH, addedAl.userStatus)
        assertEquals(700L, addedAl.providerListEntryId)
        assertFalse(dao.getLinkMapsByMediaType(MediaTypeKind.ANIME).none { it.providerMediaId == 154587L })
    }

    @Test
    fun startAndFinishDates_autoStampPreserveRetryMal400AndRollbackOnUndo() = runTest(testDispatcher) {
        val fixedClock = Clock.fixed(Instant.parse("2027-01-01T15:00:00Z"), ZoneOffset.UTC)
        val dao = FakeWatchlistDao()
        val sessionStore = createDualSessionStore()
        val malApi = FakeMalListApi()
        val alApi = FakeAniListListApi()
        val repository = createRepository(
            dao = dao,
            sessionStore = sessionStore,
            malListApi = malApi,
            aniListListApi = alApi,
            clock = fixedClock,
        )

        // 1. Discover Add as PLAN_TO_WATCH leaves dates null and omits date fields on AniList/MAL.
        val ptwMal = CatalogMediaItem(AuthProvider.MAL, MediaTypeKind.ANIME, 1001L, 1001L, "Plan Show", totalUnits = 12)
        val ptwAl = CatalogMediaItem(AuthProvider.ANILIST, MediaTypeKind.ANIME, 2001L, 1001L, "Plan Show", totalUnits = 12)
        assertEquals(
            MutationDispatchResult.Synced,
            repository.addCatalogMedia(MediaTypeKind.ANIME, ptwMal, ptwAl, UnifiedWatchStatus.PLAN_TO_WATCH),
        )
        assertNull(dao.getEntry(AuthProvider.MAL, MediaTypeKind.ANIME, 1001L)?.startedAtIso)
        assertNull(dao.getEntry(AuthProvider.ANILIST, MediaTypeKind.ANIME, 2001L)?.completedAtIso)
        assertFalse("startedAt" in alApi.savedCalls.last().variables)
        assertFalse("completedAt" in alApi.savedCalls.last().variables)

        // 2. Increment from PLAN_TO_WATCH (0 -> 1) auto-stamps startedAtIso = 2027-01-01.
        val ptwReconciled = repository.observeWatchlist(WatchlistMode.MERGED, MediaTypeKind.ANIME)
            .first()
            .first { it.displayTitle == "Plan Show" }
        val (startSnapshot, incResult) = repository.incrementEpisode(ptwReconciled)
        assertEquals(MutationDispatchResult.Synced, incResult)
        assertEquals("2027-01-01", dao.getEntry(AuthProvider.MAL, MediaTypeKind.ANIME, 1001L)?.startedAtIso)
        assertEquals("2027-01-01", dao.getEntry(AuthProvider.ANILIST, MediaTypeKind.ANIME, 2001L)?.startedAtIso)
        assertEquals("2027-01-01", malApi.animeUpdateCalls.last().startDate)
        val alStartWire = NetworkFactory.sharedJson.encodeToString(
            JsonObject.serializer(),
            alApi.savedCalls.last().variables,
        )
        assertTrue(alStartWire.contains(""""startedAt":{"year":2027,"month":1,"day":1}"""))
        assertFalse("completedAt" in alApi.savedCalls.last().variables)

        // 3. Undo restores startedAtIso = null locally AND sends explicit null FuzzyDateInput to AniList!
        assertEquals(MutationDispatchResult.Synced, repository.undoMutation(startSnapshot))
        assertNull(dao.getEntry(AuthProvider.MAL, MediaTypeKind.ANIME, 1001L)?.startedAtIso)
        assertNull(dao.getEntry(AuthProvider.ANILIST, MediaTypeKind.ANIME, 2001L)?.startedAtIso)
        val alUndoWire = NetworkFactory.sharedJson.encodeToString(
            JsonObject.serializer(),
            alApi.savedCalls.last().variables,
        )
        assertTrue(
            "Expected explicit null FuzzyDateInput on undo, got: $alUndoWire",
            alUndoWire.contains(""""startedAt":{"year":null,"month":null,"day":null}"""),
        )

        // 4. Discover Add directly as WATCHING stamps startedAtIso = 2027-01-01.
        val watchMal = CatalogMediaItem(AuthProvider.MAL, MediaTypeKind.ANIME, 1002L, 1002L, "Watch Show", totalUnits = 12)
        val watchAl = CatalogMediaItem(AuthProvider.ANILIST, MediaTypeKind.ANIME, 2002L, 1002L, "Watch Show", totalUnits = 12)
        repository.addCatalogMedia(MediaTypeKind.ANIME, watchMal, watchAl, UnifiedWatchStatus.WATCHING)
        assertEquals("2027-01-01", dao.getEntry(AuthProvider.MAL, MediaTypeKind.ANIME, 1002L)?.startedAtIso)
        assertNull(dao.getEntry(AuthProvider.MAL, MediaTypeKind.ANIME, 1002L)?.completedAtIso)

        // 5. MAL HTTP 400 on date-bearing PATCH retries once omitting date fields and preserves Room dates.
        malApi.rejectNextDateBearingWith400 = true
        val malCallsBeforeRetry = malApi.animeUpdateCalls.size
        val watchItem = repository.observeWatchlist(WatchlistMode.MERGED, MediaTypeKind.ANIME)
            .first()
            .first { it.displayTitle == "Watch Show" }
        val (_, completeResult) = repository.quickMoveStatus(watchItem, UnifiedWatchStatus.COMPLETED)
        assertEquals(MutationDispatchResult.Synced, completeResult)
        // First attempt carried finish_date -> 400 -> defensive retry omitted dates -> succeeded!
        val retrySlice = malApi.animeUpdateCalls.drop(malCallsBeforeRetry)
        assertEquals(2, retrySlice.size)
        assertEquals("2027-01-01", retrySlice[0].finishDate)
        assertNull(retrySlice[1].startDate)
        assertNull(retrySlice[1].finishDate)
        // Room still preserves both start and finish dates cleanly.
        assertEquals("2027-01-01", dao.getEntry(AuthProvider.MAL, MediaTypeKind.ANIME, 1002L)?.startedAtIso)
        assertEquals("2027-01-01", dao.getEntry(AuthProvider.MAL, MediaTypeKind.ANIME, 1002L)?.completedAtIso)

        // 6. Score-only edit on already COMPLETED preserves dates and omits them from API calls.
        val completedItem = repository.observeWatchlist(WatchlistMode.MERGED, MediaTypeKind.ANIME)
            .first()
            .first { it.displayTitle == "Watch Show" }
        repository.updateEntry(
            item = completedItem,
            status = UnifiedWatchStatus.COMPLETED,
            progress = 12,
            scoreNormalized10 = 9.0,
            isRewatching = false,
        )
        assertNull(malApi.animeUpdateCalls.last().startDate)
        assertNull(malApi.animeUpdateCalls.last().finishDate)
        assertFalse("startedAt" in alApi.savedCalls.last().variables)
        assertFalse("completedAt" in alApi.savedCalls.last().variables)
    }

    private fun malItem(id: Long, title: String, episodes: Int, watched: Int) = MalAnimeListItemDto(
        node = MalAnimeNodeDto(
            id = id,
            title = title,
            numEpisodes = episodes,
        ),
        listStatus = MalListStatusDto(
            status = "watching",
            numEpisodesWatched = watched,
            score = 8,
            updatedAt = "2026-12-01T10:00:00+00:00",
        ),
    )

    private fun malMangaItem(
        id: Long,
        title: String,
        chapters: Int,
        volumes: Int,
        readChapters: Int,
        readVolumes: Int,
    ) = MalMangaListItemDto(
        node = MalMangaNodeDto(
            id = id,
            title = title,
            numChapters = chapters,
            numVolumes = volumes,
        ),
        listStatus = MalMangaListStatusDto(
            status = "reading",
            numChaptersRead = readChapters,
            numVolumesRead = readVolumes,
            score = 9,
            updatedAt = "2026-12-01T10:00:00+00:00",
        ),
    )

    private fun createDualSessionStore(aniListScoreFormat: String = "POINT_100"): InMemorySessionStore =
        InMemorySessionStore(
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
                    profile = UserProfile(
                        id = 2L,
                        username = "MannyAL",
                        scoreFormat = aniListScoreFormat,
                    ),
                ),
            ),
        )

    private fun createRepository(
        dao: WatchlistDao,
        sessionStore: SessionStore,
        malListApi: MalListApi = FakeMalListApi(),
        aniListListApi: AniListListApi = FakeAniListListApi(),
        clock: Clock = Clock.fixed(Instant.parse("2027-01-01T12:00:00Z"), ZoneOffset.UTC),
        clockMillis: () -> Long = { clock.millis() },
    ): WatchlistRepository {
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
            malClientId = "mal_test",
            aniListClientId = "al_test",
            clockMillis = clockMillis,
            ioDispatcher = testDispatcher,
        )
        return WatchlistRepository(
            watchlistDao = dao,
            sessionStore = sessionStore,
            authRepository = authRepo,
            malListApi = malListApi,
            aniListListApi = aniListListApi,
            clock = clock,
            clockMillis = clockMillis,
            ioDispatcher = testDispatcher,
            computeDispatcher = testDispatcher,
        )
    }

    private data class AnimeUpdateCall(
        val animeId: Long,
        val status: String?,
        val progress: Int?,
        val startDate: String?,
        val finishDate: String?,
    )

    private data class MangaUpdateCall(
        val mangaId: Long,
        val status: String?,
        val isRereading: Boolean?,
        val score: Int?,
        val numChaptersRead: Int?,
        val numVolumesRead: Int?,
        val startDate: String?,
        val finishDate: String?,
    )

    private class FakeMalListApi(
        private val pages: List<MalAnimeListResponseDto> = listOf(MalAnimeListResponseDto()),
        private val mangaPages: List<MalMangaListResponseDto> = listOf(MalMangaListResponseDto()),
        private var failFirstWith401: Boolean = false,
        private val failUpdatesWithRateLimitSeconds: Int? = null,
        var rejectNextDateBearingWith400: Boolean = false,
    ) : MalListApi {
        private var pageIndex = 0
        private var mangaPageIndex = 0
        val updatedCalls = mutableListOf<Pair<Long, Int?>>()
        val animeUpdateCalls = mutableListOf<AnimeUpdateCall>()
        val mangaUpdatedCalls = mutableListOf<MangaUpdateCall>()

        override suspend fun getAnimeList(
            authorization: String,
            fields: String,
            limit: Int,
            offset: Int,
            nsfw: Boolean,
        ): MalAnimeListResponseDto {
            if (failFirstWith401) {
                failFirstWith401 = false
                throw HttpException(
                    Response.error<Any>(401, "Unauthorized".toResponseBody("text/plain".toMediaType())),
                )
            }
            pageIndex = 1
            return pages.first()
        }

        override suspend fun getAnimeListPage(
            authorization: String,
            nextUrl: String,
        ): MalAnimeListResponseDto {
            val response = pages.getOrElse(pageIndex) { MalAnimeListResponseDto() }
            pageIndex++
            return response
        }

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
            failUpdatesWithRateLimitSeconds?.let { throw RateLimitException(it) }
            animeUpdateCalls.add(AnimeUpdateCall(animeId, status, numWatchedEpisodes, startDate, finishDate))
            if (rejectNextDateBearingWith400 && (startDate != null || finishDate != null)) {
                rejectNextDateBearingWith400 = false
                throw HttpException(
                    Response.error<Any>(400, "Bad Request".toResponseBody("text/plain".toMediaType())),
                )
            }
            updatedCalls.add(animeId to numWatchedEpisodes)
            return MalListStatusDto(
                status = status ?: "watching",
                score = score ?: 0,
                numEpisodesWatched = numWatchedEpisodes ?: 0,
                isRewatching = isRewatching ?: false,
            )
        }

        override suspend fun deleteListStatus(
            authorization: String,
            animeId: Long,
        ): Response<Unit> = Response.success(Unit)

        override suspend fun getMangaList(
            authorization: String,
            fields: String,
            limit: Int,
            offset: Int,
            nsfw: Boolean,
        ): MalMangaListResponseDto {
            if (failFirstWith401) {
                failFirstWith401 = false
                throw HttpException(
                    Response.error<Any>(401, "Unauthorized".toResponseBody("text/plain".toMediaType())),
                )
            }
            mangaPageIndex = 1
            return mangaPages.first()
        }

        override suspend fun getMangaListPage(
            authorization: String,
            nextUrl: String,
        ): MalMangaListResponseDto {
            val response = mangaPages.getOrElse(mangaPageIndex) { MalMangaListResponseDto() }
            mangaPageIndex++
            return response
        }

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
            mangaUpdatedCalls.add(
                MangaUpdateCall(
                    mangaId = mangaId,
                    status = status,
                    isRereading = isRereading,
                    score = score,
                    numChaptersRead = numChaptersRead,
                    numVolumesRead = numVolumesRead,
                    startDate = startDate,
                    finishDate = finishDate,
                ),
            )
            return MalMangaListStatusDto(
                status = status ?: "reading",
                score = score ?: 0,
                numChaptersRead = numChaptersRead ?: 0,
                numVolumesRead = numVolumesRead ?: 0,
                isRereading = isRereading ?: false,
            )
        }

        override suspend fun deleteMangaListStatus(
            authorization: String,
            mangaId: Long,
        ): Response<Unit> = Response.success(Unit)
    }

    private class FakeAniListListApi(
        private val animeCollection: AniListMediaListCollectionDto = AniListMediaListCollectionDto(),
        private val mangaCollection: AniListMediaListCollectionDto = AniListMediaListCollectionDto(),
        var saveRateLimitSeconds: Int? = null,
    ) : AniListListApi {
        val savedCalls = mutableListOf<GraphQlVariablesRequest>()
        val deletedIds = mutableListOf<Int>()

        override suspend fun queryMediaListCollection(
            authorization: String,
            request: GraphQlVariablesRequest,
        ): AniListMediaListCollectionResponseDto {
            val type = request.variables["type"]?.jsonPrimitive?.content
            val collection = if (type == "MANGA") mangaCollection else animeCollection
            return AniListMediaListCollectionResponseDto(
                data = AniListMediaListCollectionDataDto(mediaListCollection = collection),
            )
        }

        override suspend fun saveMediaListEntry(
            authorization: String,
            request: GraphQlVariablesRequest,
        ): AniListSaveEntryResponseDto {
            saveRateLimitSeconds?.let { throw RateLimitException(it) }
            savedCalls.add(request)
            return AniListSaveEntryResponseDto(
                data = AniListSaveEntryDataDto(
                    saveMediaListEntry = AniListSavedEntryDto(
                        id = 700L,
                        status = "CURRENT",
                        score = 90.0,
                        progress = 11,
                        progressVolumes = request.variables["progressVolumes"]?.jsonPrimitive?.int,
                        updatedAt = 999L,
                    ),
                ),
            )
        }

        override suspend fun deleteMediaListEntry(
            authorization: String,
            request: GraphQlVariablesRequest,
        ): AniListDeleteEntryResponseDto {
            request.variables["id"]?.jsonPrimitive?.int?.let(deletedIds::add)
            return AniListDeleteEntryResponseDto(
                data = AniListDeleteEntryDataDto(AniListDeletedFlagDto(deleted = true)),
            )
        }
    }

    private class InMemorySessionStore(initial: StoredSessions) : SessionStore {
        private val state = MutableStateFlow(initial)
        override val sessions: Flow<StoredSessions> = state
        override suspend fun currentSessions(): StoredSessions = state.value

        override suspend fun saveMalSession(session: MalSession, makeActive: Boolean) {
            state.value = state.value.copy(malSession = session)
        }

        override suspend fun updateMalTokens(
            accessToken: String,
            refreshToken: String,
            expiresAtEpochMillis: Long,
        ) {
            val existing = state.value.malSession ?: return
            state.value = state.value.copy(
                malSession = existing.copy(
                    accessToken = accessToken,
                    refreshToken = refreshToken,
                    expiresAtEpochMillis = expiresAtEpochMillis,
                ),
            )
        }

        override suspend fun saveAniListSession(session: AniListSession, makeActive: Boolean) {
            state.value = state.value.copy(anilistSession = session)
        }

        override suspend fun updateAniListScoreFormat(scoreFormat: String) {
            val existing = state.value.anilistSession ?: return
            state.value = state.value.copy(
                anilistSession = existing.copy(
                    profile = existing.profile.copy(scoreFormat = scoreFormat),
                ),
            )
        }

        override suspend fun setActiveProvider(provider: AuthProvider) {
            state.value = state.value.copy(activeProvider = provider, isMergedMode = false)
        }

        override suspend fun setMergedMode(enabled: Boolean) {
            val current = state.value
            state.value = current.copy(isMergedMode = enabled && current.hasBothSessions)
        }

        override suspend fun clearSession(provider: AuthProvider) {
            val current = state.value
            state.value = when (provider) {
                AuthProvider.MAL -> current.copy(malSession = null, isMergedMode = false)
                AuthProvider.ANILIST -> current.copy(anilistSession = null, isMergedMode = false)
            }
        }
    }

    private data class EntryKey(
        val provider: AuthProvider,
        val mediaTypeKind: MediaTypeKind,
        val providerMediaId: Long,
    )

    private class FakeWatchlistDao : WatchlistDao {
        private val entriesFlow = MutableStateFlow<Map<EntryKey, ProviderAnimeEntryEntity>>(emptyMap())
        private val linksFlow = MutableStateFlow<Map<EntryKey, MediaLinkMapEntity>>(emptyMap())
        private val pendingFlow = MutableStateFlow<Map<EntryKey, PendingMutationEntity>>(emptyMap())
        private var nextPendingId = 1L

        override fun observeAllEntries(): Flow<List<ProviderAnimeEntryEntity>> =
            entriesFlow.map { it.values.toList() }

        override fun observeEntriesByMediaType(mediaTypeKind: MediaTypeKind): Flow<List<ProviderAnimeEntryEntity>> =
            entriesFlow.map { map -> map.values.filter { it.mediaTypeKind == mediaTypeKind } }

        override suspend fun getAllEntries(): List<ProviderAnimeEntryEntity> =
            entriesFlow.value.values.toList()

        override suspend fun getEntriesByMediaType(
            mediaTypeKind: MediaTypeKind,
        ): List<ProviderAnimeEntryEntity> =
            entriesFlow.value.values.filter { it.mediaTypeKind == mediaTypeKind }

        override suspend fun getEntriesForProvider(
            provider: AuthProvider,
            mediaTypeKind: MediaTypeKind,
        ): List<ProviderAnimeEntryEntity> =
            entriesFlow.value.values.filter { it.provider == provider && it.mediaTypeKind == mediaTypeKind }

        override suspend fun getMediaIdsForProvider(
            provider: AuthProvider,
            mediaTypeKind: MediaTypeKind,
        ): List<Long> =
            entriesFlow.value.values
                .filter { it.provider == provider && it.mediaTypeKind == mediaTypeKind }
                .map { it.providerMediaId }

        override suspend fun getEntry(
            provider: AuthProvider,
            mediaTypeKind: MediaTypeKind,
            providerMediaId: Long,
        ): ProviderAnimeEntryEntity? =
            entriesFlow.value[EntryKey(provider, mediaTypeKind, providerMediaId)]

        override suspend fun upsertEntries(entries: List<ProviderAnimeEntryEntity>) {
            val updated = entriesFlow.value.toMutableMap()
            entries.forEach {
                updated[EntryKey(it.provider, it.mediaTypeKind, it.providerMediaId)] = it
            }
            entriesFlow.value = updated
        }

        override suspend fun upsertEntry(entry: ProviderAnimeEntryEntity) {
            upsertEntries(listOf(entry))
        }

        override suspend fun deleteEntry(
            provider: AuthProvider,
            mediaTypeKind: MediaTypeKind,
            providerMediaId: Long,
        ) {
            val updated = entriesFlow.value.toMutableMap()
            updated.remove(EntryKey(provider, mediaTypeKind, providerMediaId))
            entriesFlow.value = updated
        }

        override suspend fun deleteEntriesByIds(
            provider: AuthProvider,
            mediaTypeKind: MediaTypeKind,
            mediaIds: List<Long>,
        ) {
            val updated = entriesFlow.value.toMutableMap()
            mediaIds.forEach { updated.remove(EntryKey(provider, mediaTypeKind, it)) }
            entriesFlow.value = updated
        }

        override suspend fun deleteEntriesForProvider(provider: AuthProvider) {
            entriesFlow.value = entriesFlow.value.filterKeys { it.provider != provider }
        }

        override fun observeAllLinkMaps(): Flow<List<MediaLinkMapEntity>> =
            linksFlow.map {
                it.values.sortedWith(
                    compareBy({ link -> link.mediaTypeKind }, { link -> link.mergeGroupId }, { link -> link.sequenceOrder }),
                )
            }

        override fun observeLinkMapsByMediaType(mediaTypeKind: MediaTypeKind): Flow<List<MediaLinkMapEntity>> =
            linksFlow.map { map ->
                map.values
                    .filter { it.mediaTypeKind == mediaTypeKind }
                    .sortedWith(compareBy({ it.mergeGroupId }, { it.sequenceOrder }))
            }

        override suspend fun getAllLinkMaps(): List<MediaLinkMapEntity> =
            linksFlow.value.values.toList()

        override suspend fun getLinkMapsByMediaType(mediaTypeKind: MediaTypeKind): List<MediaLinkMapEntity> =
            linksFlow.value.values
                .filter { it.mediaTypeKind == mediaTypeKind }
                .sortedWith(compareBy({ it.mergeGroupId }, { it.sequenceOrder }))

        override suspend fun getLinkMapsForGroup(
            mediaTypeKind: MediaTypeKind,
            mergeGroupId: String,
        ): List<MediaLinkMapEntity> =
            linksFlow.value.values
                .filter { it.mediaTypeKind == mediaTypeKind && it.mergeGroupId == mergeGroupId }
                .sortedBy { it.sequenceOrder }

        override suspend fun upsertLinkMaps(links: List<MediaLinkMapEntity>) {
            val updated = linksFlow.value.toMutableMap()
            links.forEach {
                updated[EntryKey(it.provider, it.mediaTypeKind, it.providerMediaId)] = it
            }
            linksFlow.value = updated
        }

        override suspend fun deleteLinkMapsByGroup(
            mediaTypeKind: MediaTypeKind,
            mergeGroupId: String,
        ) {
            linksFlow.value = linksFlow.value.filterValues {
                !(it.mediaTypeKind == mediaTypeKind && it.mergeGroupId == mergeGroupId)
            }
        }

        override suspend fun deleteLinkMap(
            provider: AuthProvider,
            mediaTypeKind: MediaTypeKind,
            providerMediaId: Long,
        ) {
            val updated = linksFlow.value.toMutableMap()
            updated.remove(EntryKey(provider, mediaTypeKind, providerMediaId))
            linksFlow.value = updated
        }

        override suspend fun deleteLinkMapsForProvider(provider: AuthProvider) {
            linksFlow.value = linksFlow.value.filterKeys { it.provider != provider }
        }

        override suspend fun deleteOrphanSingleProviderLinkGroups() {
            val orphanGroups = linksFlow.value.values
                .groupBy { it.mediaTypeKind to it.mergeGroupId }
                .filterValues { group -> group.map { it.provider }.distinct().size < 2 }
                .keys
            linksFlow.value = linksFlow.value.filterValues {
                (it.mediaTypeKind to it.mergeGroupId) !in orphanGroups
            }
        }

        override fun observePendingMutations(): Flow<List<PendingMutationEntity>> =
            pendingFlow.map { it.values.sortedBy { m -> m.createdAt } }

        override fun observePendingMutationsByMediaType(mediaTypeKind: MediaTypeKind): Flow<List<PendingMutationEntity>> =
            pendingFlow.map { map ->
                map.values.filter { it.mediaTypeKind == mediaTypeKind }.sortedBy { it.createdAt }
            }

        override suspend fun getAllPendingMutations(): List<PendingMutationEntity> =
            pendingFlow.value.values.sortedBy { it.createdAt }

        override suspend fun getPendingMediaIdsForProvider(
            provider: AuthProvider,
            mediaTypeKind: MediaTypeKind,
        ): List<Long> =
            pendingFlow.value.values
                .filter { it.provider == provider && it.mediaTypeKind == mediaTypeKind }
                .map { it.providerMediaId }

        override suspend fun getPendingMutation(
            provider: AuthProvider,
            mediaTypeKind: MediaTypeKind,
            providerMediaId: Long,
        ): PendingMutationEntity? =
            pendingFlow.value[EntryKey(provider, mediaTypeKind, providerMediaId)]

        override suspend fun insertOrReplacePendingMutation(mutation: PendingMutationEntity) {
            val updated = pendingFlow.value.toMutableMap()
            val id = if (mutation.id == 0L) nextPendingId++ else mutation.id
            updated[EntryKey(mutation.provider, mutation.mediaTypeKind, mutation.providerMediaId)] =
                mutation.copy(id = id)
            pendingFlow.value = updated
        }

        override suspend fun deletePendingMutation(
            provider: AuthProvider,
            mediaTypeKind: MediaTypeKind,
            providerMediaId: Long,
        ) {
            val updated = pendingFlow.value.toMutableMap()
            updated.remove(EntryKey(provider, mediaTypeKind, providerMediaId))
            pendingFlow.value = updated
        }

        override suspend fun deletePendingMutationsForProvider(provider: AuthProvider) {
            pendingFlow.value = pendingFlow.value.filterKeys { it.provider != provider }
        }
    }
}
