package com.manny0730.dango.ui.watchlist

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
import com.manny0730.dango.data.catalog.AniListCatalogSearchResponseDto
import com.manny0730.dango.data.catalog.AniListDiscoverAnimeBatchResponseDto
import com.manny0730.dango.data.catalog.AniListDiscoverMangaBatchResponseDto
import com.manny0730.dango.data.catalog.AniListMediaDetailResponseDto
import com.manny0730.dango.data.catalog.CatalogMediaItem
import com.manny0730.dango.data.catalog.CatalogSearchRepository
import com.manny0730.dango.data.catalog.MalAnimeCatalogNodeDto
import com.manny0730.dango.data.catalog.MalAnimeRankingResponseDto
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
import com.manny0730.dango.data.list.DateOverride
import com.manny0730.dango.data.list.GraphQlVariablesRequest
import com.manny0730.dango.data.list.LinkedProviderPart
import com.manny0730.dango.data.list.MalAnimeListItemDto
import com.manny0730.dango.data.list.MalAnimeListResponseDto
import com.manny0730.dango.data.list.MalAnimeNodeDto
import com.manny0730.dango.data.list.MalListApi
import com.manny0730.dango.data.list.MalListStatusDto
import com.manny0730.dango.data.list.MalMangaListItemDto
import com.manny0730.dango.data.list.MalMangaListResponseDto
import com.manny0730.dango.data.list.MalMangaListStatusDto
import com.manny0730.dango.data.list.MalMangaNodeDto
import com.manny0730.dango.data.list.ReconciledWatchlistItem
import com.manny0730.dango.data.list.WatchlistRepository
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset
import kotlinx.coroutines.CompletableDeferred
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
class WatchlistViewModelTest {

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
    fun inlineUndo_rapidMultiTapBurstPreservesOriginalSnapshotResetsTimerAndRevertsCleanly() =
        runTest(testDispatcher) {
            val env = createTestEnv(
                initialAnime = listOf(
                    malAnimeNode(id = 101L, title = "Devils' Crest", totalEpisodes = 0, progress = 7),
                ),
            )
            advanceUntilIdle()

            val item0 = env.viewModel.uiState.value.anime.allItems.single()
            assertEquals(7, item0.effectiveProgress)
            assertNull(item0.effectiveTotalEpisodes)

            // Tap 1: 7 -> 8
            env.viewModel.onIncrementEpisode(item0)
            advanceTimeBy(2_500L)
            runCurrent()
            val afterTap1 = env.viewModel.uiState.value.anime
            assertEquals(8, afterTap1.allItems.single().effectiveProgress)
            assertEquals(1, afterTap1.inlineUndos[item0.groupId]?.burstCount)
            assertEquals(7, afterTap1.inlineUndos[item0.groupId]?.snapshot?.previousEntries?.single()?.progress)

            // Tap 2: 8 -> 9 (resets 4s timer)
            env.viewModel.onIncrementEpisode(afterTap1.allItems.single())
            advanceTimeBy(2_500L)
            runCurrent()
            val afterTap2 = env.viewModel.uiState.value.anime
            assertEquals(9, afterTap2.allItems.single().effectiveProgress)
            assertTrue(item0.groupId in afterTap2.inlineUndos)
            assertEquals(2, afterTap2.inlineUndos[item0.groupId]?.burstCount)
            assertEquals(7, afterTap2.inlineUndos[item0.groupId]?.snapshot?.previousEntries?.single()?.progress)

            // Tap 3: 9 -> 10 (still preserves original pre-burst snapshot of 7)
            env.viewModel.onIncrementEpisode(afterTap2.allItems.single())
            advanceTimeBy(1_000L)
            runCurrent()
            val afterTap3 = env.viewModel.uiState.value.anime
            assertEquals(10, afterTap3.allItems.single().effectiveProgress)
            assertEquals(3, afterTap3.inlineUndos[item0.groupId]?.burstCount)
            assertEquals(7, afterTap3.inlineUndos[item0.groupId]?.snapshot?.previousEntries?.single()?.progress)

            // Undo reverts the entire burst back to 7 cleanly.
            env.viewModel.onUndoInline(MediaTypeKind.ANIME, item0.groupId)
            advanceUntilIdle()

            val afterUndo = env.viewModel.uiState.value.anime
            assertFalse(item0.groupId in afterUndo.inlineUndos)
            assertEquals(7, afterUndo.allItems.single().effectiveProgress)
            assertEquals(7, env.malApi.animeUpdates.last().progress)
        }

    @Test
    fun inlineUndo_autoClearsAfterTimeout() = runTest(testDispatcher) {
        val env = createTestEnv(
            initialAnime = listOf(
                malAnimeNode(id = 102L, title = "Ongoing Show", totalEpisodes = 0, progress = 3),
            ),
        )
        advanceUntilIdle()

        val item = env.viewModel.uiState.value.anime.allItems.single()
        env.viewModel.onIncrementEpisode(item)
        advanceTimeBy(3_900L)
        runCurrent()
        assertTrue(item.groupId in env.viewModel.uiState.value.anime.inlineUndos)

        advanceTimeBy(200L)
        runCurrent()
        assertFalse(item.groupId in env.viewModel.uiState.value.anime.inlineUndos)
        assertEquals(4, env.viewModel.uiState.value.anime.allItems.single().effectiveProgress)
    }

    @Test
    fun inlineUndo_cancelsQueuedUnstartedBurstWritesAndRunsSequentiallyAfterActiveHttp() =
        runTest(testDispatcher) {
            val firstHttpGate = CompletableDeferred<Unit>()
            val env = createTestEnv(
                initialAnime = listOf(
                    malAnimeNode(id = 103L, title = "Burst Show", totalEpisodes = 0, progress = 7),
                ),
                malUpdateGateProvider = { callIndex ->
                    if (callIndex == 1) firstHttpGate else null
                },
            )
            advanceUntilIdle()

            val item = env.viewModel.uiState.value.anime.allItems.single()

            // Tap 1: starts HTTP for 8 and suspends on firstHttpGate.
            env.viewModel.onIncrementEpisode(item)
            runCurrent()
            assertEquals(8, env.viewModel.uiState.value.anime.allItems.single().effectiveProgress)
            assertEquals(listOf(8), env.malApi.animeUpdateStartedProgress)
            assertTrue(env.malApi.animeUpdates.isEmpty())

            // Tap 2 & Tap 3 while HTTP 8 is still in flight.
            env.viewModel.onIncrementEpisode(env.viewModel.uiState.value.anime.allItems.single())
            runCurrent()
            env.viewModel.onIncrementEpisode(env.viewModel.uiState.value.anime.allItems.single())
            runCurrent()
            assertEquals(10, env.viewModel.uiState.value.anime.allItems.single().effectiveProgress)

            // Tap Undo while HTTP 8 is STILL in flight: local Room reverts immediately to 7,
            // queued 9/10 increments are cancelled, and Undo waits for HTTP 8 before sending 7.
            env.viewModel.onUndoInline(MediaTypeKind.ANIME, item.groupId)
            runCurrent()
            assertEquals(7, env.viewModel.uiState.value.anime.allItems.single().effectiveProgress)
            assertEquals(listOf(8), env.malApi.animeUpdateStartedProgress)

            // Complete active HTTP 8 -> Undo now sends 7 strictly after 8 finishes.
            firstHttpGate.complete(Unit)
            advanceUntilIdle()

            assertEquals(listOf(8, 7), env.malApi.animeUpdates.map { it.progress })
            assertEquals(7, env.viewModel.uiState.value.anime.allItems.single().effectiveProgress)
        }

    @Test
    fun maxUnitIntercept_opensCompletedQuickEditDraftWithoutPrematureWriteForAnimeAndManga() =
        runTest(testDispatcher) {
            val env = createTestEnv(
                initialAnime = listOf(
                    malAnimeNode(id = 201L, title = "Ten Ep Anime", totalEpisodes = 10, progress = 9),
                    malAnimeNode(id = 202L, title = "Unknown Total Anime", totalEpisodes = 0, progress = 9),
                    malAnimeNode(
                        id = 203L,
                        title = "Already Completed Anime",
                        totalEpisodes = 10,
                        progress = 9,
                        status = "completed",
                    ),
                ),
                initialManga = listOf(
                    malMangaNode(id = 301L, title = "Twenty Ch Manga", totalChapters = 20, progress = 19),
                ),
            )
            advanceUntilIdle()

            // Anime 9/10 WATCHING -> intercepts into QuickEditDraft(COMPLETED, 10) with ZERO writes.
            val anime9of10 = env.viewModel.uiState.value.anime.allItems.first { it.displayTitle == "Ten Ep Anime" }
            env.viewModel.onIncrementEpisode(anime9of10)
            advanceUntilIdle()

            val animeDraft = env.viewModel.uiState.value.anime.quickEditDraft
            assertNotNull(animeDraft)
            assertEquals(anime9of10.groupId, animeDraft!!.groupId)
            assertEquals(UnifiedWatchStatus.COMPLETED, animeDraft.initialStatus)
            assertEquals(10, animeDraft.initialProgress)
            assertEquals(false, animeDraft.initialIsRewatching)
            assertEquals("2027-01-01", animeDraft.initialStartedAtIso)
            assertEquals("2027-01-01", animeDraft.initialCompletedAtIso)
            assertTrue(env.malApi.animeUpdates.isEmpty())
            assertEquals(9, env.viewModel.uiState.value.anime.allItems.first { it.groupId == anime9of10.groupId }.effectiveProgress)

            // Dismissing QuickEdit leaves the entry unchanged with zero network calls.
            env.viewModel.onDismissQuickEdit(MediaTypeKind.ANIME)
            advanceUntilIdle()
            assertNull(env.viewModel.uiState.value.anime.quickEditDraft)
            assertTrue(env.malApi.animeUpdates.isEmpty())
            assertEquals(9, env.viewModel.uiState.value.anime.allItems.first { it.groupId == anime9of10.groupId }.effectiveProgress)

            // Re-open via + and tap Save -> commits Completed + 10 + score in one single sync call.
            env.viewModel.onIncrementEpisode(anime9of10)
            env.viewModel.onSaveQuickEdit(
                item = anime9of10,
                status = UnifiedWatchStatus.COMPLETED,
                progress = 10,
                progressVolumes = 0,
                scoreNormalized10 = 9.0,
                isRewatching = false,
            )
            runCurrent()
            assertEquals(1, env.malApi.animeUpdates.size)
            assertEquals("completed", env.malApi.animeUpdates.single().status)
            assertEquals(10, env.malApi.animeUpdates.single().progress)
            assertEquals(9, env.malApi.animeUpdates.single().score)
            assertFalse(anime9of10.groupId in env.viewModel.uiState.value.anime.inlineUndos)
            assertTrue(env.viewModel.uiState.value.anime.tombstones.any { it.message == "Moved to Completed" })
            advanceTimeBy(4_100L)
            runCurrent()
            assertTrue(env.viewModel.uiState.value.anime.tombstones.isEmpty())

            // Unknown total (9/?) does NOT open QuickEdit — increments directly to 10 with inline Undo.
            val unknownTotal = env.viewModel.uiState.value.anime.allItems.first { it.displayTitle == "Unknown Total Anime" }
            env.viewModel.onIncrementEpisode(unknownTotal)
            runCurrent()
            assertNull(env.viewModel.uiState.value.anime.quickEditDraft)
            assertEquals(10, env.viewModel.uiState.value.anime.allItems.first { it.groupId == unknownTotal.groupId }.effectiveProgress)
            assertTrue(unknownTotal.groupId in env.viewModel.uiState.value.anime.inlineUndos)

            // Already COMPLETED does NOT trigger auto-complete QuickEdit intercept.
            val alreadyCompleted = env.viewModel.uiState.value.anime.allItems.first { it.displayTitle == "Already Completed Anime" }
            env.viewModel.onIncrementEpisode(alreadyCompleted)
            advanceUntilIdle()
            assertNull(env.viewModel.uiState.value.anime.quickEditDraft)

            // Manga 19/20 READING -> intercepts into QuickEditDraft(COMPLETED, 20) with ZERO writes.
            env.viewModel.onSelectMediaKind(MediaTypeKind.MANGA)
            advanceUntilIdle()
            val manga19of20 = env.viewModel.uiState.value.manga.allItems.single()
            env.viewModel.onIncrementEpisode(manga19of20)
            advanceUntilIdle()

            val mangaDraft = env.viewModel.uiState.value.manga.quickEditDraft
            assertNotNull(mangaDraft)
            assertEquals(manga19of20.groupId, mangaDraft!!.groupId)
            assertEquals(UnifiedWatchStatus.COMPLETED, mangaDraft.initialStatus)
            assertEquals(20, mangaDraft.initialProgress)
            assertTrue(env.malApi.mangaUpdates.isEmpty())
        }

    @Test
    fun saveQuickEdit_clearsActiveInlineUndoFromEarlierBurst() = runTest(testDispatcher) {
        val env = createTestEnv(
            initialAnime = listOf(
                malAnimeNode(id = 250L, title = "Burst Then Complete", totalEpisodes = 10, progress = 8),
            ),
        )
        advanceUntilIdle()

        val initial = env.viewModel.uiState.value.anime.allItems.single()

        // Tap + once: 8 -> 9 activates inline Undo.
        env.viewModel.onIncrementEpisode(initial)
        runCurrent()
        assertTrue(initial.groupId in env.viewModel.uiState.value.anime.inlineUndos)

        // Tap + again: 9 -> 10 intercepts into QuickEditDraft(COMPLETED, 10).
        val atNine = env.viewModel.uiState.value.anime.allItems.single()
        env.viewModel.onIncrementEpisode(atNine)
        runCurrent()
        assertNotNull(env.viewModel.uiState.value.anime.quickEditDraft)

        // Saving QuickEdit clears the earlier inline Undo and moves the card via tombstone.
        env.viewModel.onSaveQuickEdit(
            item = atNine,
            status = UnifiedWatchStatus.COMPLETED,
            progress = 10,
            progressVolumes = 0,
            scoreNormalized10 = 8.0,
            isRewatching = false,
        )
        runCurrent()
        assertFalse(initial.groupId in env.viewModel.uiState.value.anime.inlineUndos)
        assertTrue(env.viewModel.uiState.value.anime.tombstones.any { it.message == "Moved to Completed" })
    }

    @Test
    fun quickMoveAndDelete_showInlineTombstoneAndRestoreOnUndo() = runTest(testDispatcher) {
        val env = createTestEnv(
            initialAnime = listOf(
                malAnimeNode(id = 401L, title = "Show A", totalEpisodes = 12, progress = 4),
                malAnimeNode(id = 402L, title = "Show B", totalEpisodes = 12, progress = 6),
            ),
        )
        advanceUntilIdle()

        val showA = env.viewModel.uiState.value.anime.allItems.first { it.displayTitle == "Show A" }

        // Move Show A out of Watching -> On Hold -> inline tombstone created.
        env.viewModel.onQuickMoveStatus(showA, UnifiedWatchStatus.ON_HOLD)
        runCurrent()
        val moveTombstone = env.viewModel.uiState.value.anime.tombstones.single()
        assertEquals("Moved to On Hold", moveTombstone.message)
        assertFalse(moveTombstone.isRemoval)

        // Undo tombstone restores Show A to Watching.
        env.viewModel.onUndoTombstone(MediaTypeKind.ANIME, moveTombstone.id)
        advanceUntilIdle()
        assertTrue(env.viewModel.uiState.value.anime.tombstones.isEmpty())
        assertEquals(
            UnifiedWatchStatus.WATCHING,
            env.viewModel.uiState.value.anime.allItems.first { it.groupId == showA.groupId }.effectiveStatus,
        )

        // Remove Show A -> inline Removed tombstone created, Undo restores it.
        env.viewModel.onDeleteEntry(env.viewModel.uiState.value.anime.allItems.first { it.groupId == showA.groupId })
        runCurrent()
        val removeTombstone = env.viewModel.uiState.value.anime.tombstones.single()
        assertEquals("Removed", removeTombstone.message)
        assertTrue(removeTombstone.isRemoval)
        assertEquals(1, env.viewModel.uiState.value.anime.allItems.size)

        env.viewModel.onUndoTombstone(MediaTypeKind.ANIME, removeTombstone.id)
        advanceUntilIdle()
        assertEquals(2, env.viewModel.uiState.value.anime.allItems.size)
        assertTrue(env.viewModel.uiState.value.anime.tombstones.isEmpty())
    }

    @Test
    fun findOverviewItem_strictlyIsolatesAnimeAndMangaSharingSameNumericId() = runTest(testDispatcher) {
        val env = createTestEnv(
            initialAnime = listOf(
                malAnimeNode(id = 1L, title = "Cowboy Bebop", totalEpisodes = 26, progress = 5),
            ),
            initialManga = emptyList(),
        )
        advanceUntilIdle()

        val uiState = env.viewModel.uiState.value
        val unlistedMangaSameId = CatalogMediaItem(
            provider = AuthProvider.MAL,
            mediaTypeKind = MediaTypeKind.MANGA,
            providerMediaId = 1L,
            idMal = 1L,
            titleRomaji = "Monster",
        )
        val trackedAnimeSameId = CatalogMediaItem(
            provider = AuthProvider.MAL,
            mediaTypeKind = MediaTypeKind.ANIME,
            providerMediaId = 1L,
            idMal = 1L,
            titleRomaji = "Cowboy Bebop",
        )

        assertNull(uiState.findItemForCatalogMedia(unlistedMangaSameId))
        assertNull(
            uiState.findOverviewItem(
                kind = MediaTypeKind.MANGA,
                groupId = null,
                catalogProvider = AuthProvider.MAL,
                catalogMediaId = 1L,
                catalogIdMal = 1L,
            ),
        )
        assertNotNull(uiState.findItemForCatalogMedia(trackedAnimeSameId))
        assertEquals(
            "Cowboy Bebop",
            uiState.findOverviewItem(
                kind = MediaTypeKind.ANIME,
                groupId = null,
                catalogProvider = AuthProvider.MAL,
                catalogMediaId = 1L,
                catalogIdMal = 1L,
            )?.displayTitle,
        )
    }

    @Test
    fun quickEditSave_explicitClearOverrideBeatsAutoStampingOnCompletion() = runTest(testDispatcher) {
        val env = createTestEnv(
            initialAnime = listOf(
                malAnimeNode(id = 501L, title = "Explicit Clear Show", totalEpisodes = 12, progress = 11),
            ),
        )
        advanceUntilIdle()

        val item = env.viewModel.uiState.value.anime.allItems.single()
        env.viewModel.onSaveQuickEdit(
            item = item,
            status = UnifiedWatchStatus.COMPLETED,
            progress = 12,
            progressVolumes = 0,
            scoreNormalized10 = 8.0,
            isRewatching = false,
            startedAtOverride = DateOverride.Clear,
            completedAtOverride = DateOverride.Clear,
        )
        advanceUntilIdle()

        val updated = env.viewModel.uiState.value.anime.allItems.single()
        assertEquals(UnifiedWatchStatus.COMPLETED, updated.effectiveStatus)
        assertNull(updated.effectiveStartedAtIso)
        assertNull(updated.effectiveCompletedAtIso)
    }

    @Test
    fun fallbackItemSafeguard_commitsQuickEditAndSplitCourAcrossBothSidesWhenWatchlistIsSingleProvider() =
        runTest(testDispatcher) {
            val env = createTestEnv(
                initialAnime = listOf(
                    malAnimeNode(id = 601L, title = "Merged Target", totalEpisodes = 12, progress = 8),
                ),
                includeAniListSession = true,
            )
            advanceUntilIdle()

            // Seed the linked AniList entry in Room even though WatchlistViewModel is in MAL_ONLY mode.
            val malEntry = env.dao.getEntry(AuthProvider.MAL, MediaTypeKind.ANIME, 601L)!!
            val alEntry = malEntry.copy(
                provider = AuthProvider.ANILIST,
                providerMediaId = 1601L,
                progress = 10,
            )
            env.dao.upsertEntry(alEntry)

            val mergedFallbackItem = ReconciledWatchlistItem(
                groupId = "auto:ANIME:mal:601",
                mediaTypeKind = MediaTypeKind.ANIME,
                displayTitle = "Merged Target",
                coverUrl = null,
                effectiveStatus = UnifiedWatchStatus.WATCHING,
                effectiveProgress = 10,
                effectiveTotalEpisodes = 12,
                effectiveScoreNormalized10 = 8.0,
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

            // 1. Open QuickEdit via fallback item -> resolves item even though allItems only has single:ANIME:MAL:601.
            env.viewModel.onOpenQuickEditItem(mergedFallbackItem)
            assertEquals("auto:ANIME:mal:601", env.viewModel.uiState.value.anime.quickEditItem?.groupId)

            env.viewModel.onSaveQuickEdit(
                item = mergedFallbackItem,
                status = UnifiedWatchStatus.COMPLETED,
                progress = 12,
                progressVolumes = 0,
                scoreNormalized10 = 9.0,
                isRewatching = false,
            )
            runCurrent()

            assertEquals(12, env.dao.getEntry(AuthProvider.MAL, MediaTypeKind.ANIME, 601L)?.progress)
            assertEquals(12, env.dao.getEntry(AuthProvider.ANILIST, MediaTypeKind.ANIME, 1601L)?.progress)
            assertEquals("Saved Merged Target", env.viewModel.uiState.value.statusNotice?.message)
            advanceUntilIdle()

            // 2. Open SplitCourLinkSheet via fallback item and unlink -> writes unlinked link rows cleanly.
            env.viewModel.onOpenSplitCourSheetItem(mergedFallbackItem)
            assertEquals("auto:ANIME:mal:601", env.viewModel.uiState.value.anime.splitCourItem?.groupId)
            env.viewModel.onUnlinkGroup(mergedFallbackItem)
            runCurrent()
            assertNull(env.viewModel.uiState.value.anime.splitCourItem)
            assertEquals(2, env.dao.getAllLinkMaps().size)
            assertEquals("Kept unlinked", env.viewModel.uiState.value.statusNotice?.message)
            advanceUntilIdle()

            // 3. Delete via fallback item -> removes both linked provider entries cleanly.
            env.viewModel.onOpenQuickEditItem(mergedFallbackItem)
            env.viewModel.onDeleteEntry(mergedFallbackItem)
            runCurrent()
            assertNull(env.dao.getEntry(AuthProvider.MAL, MediaTypeKind.ANIME, 601L))
            assertNull(env.dao.getEntry(AuthProvider.ANILIST, MediaTypeKind.ANIME, 1601L))
            assertEquals("Removed Merged Target", env.viewModel.uiState.value.statusNotice?.message)
            advanceUntilIdle()
        }

    private data class TestEnv(
        val viewModel: WatchlistViewModel,
        val malApi: FakeMalListApi,
        val dao: InMemoryWatchlistDao,
    )

    private fun createTestEnv(
        initialAnime: List<MalAnimeListItemDto> = emptyList(),
        initialManga: List<MalMangaListItemDto> = emptyList(),
        malUpdateGateProvider: (Int) -> CompletableDeferred<Unit>? = { null },
        includeAniListSession: Boolean = false,
    ): TestEnv {
        val store = FakeSessionStore(
            StoredSessions(
                activeProvider = AuthProvider.MAL,
                isMergedMode = false,
                malSession = MalSession(
                    accessToken = "mal_access",
                    refreshToken = "mal_refresh",
                    expiresAtEpochMillis = 9_999_999_999L,
                    profile = UserProfile(id = 1L, username = "manny0730"),
                ),
                anilistSession = if (includeAniListSession) {
                    AniListSession(
                        accessToken = "al_access",
                        expiresAtEpochMillis = 9_999_999_999L,
                        profile = UserProfile(id = 2L, username = "MannyAL"),
                    )
                } else {
                    null
                },
            ),
        )
        val dao = InMemoryWatchlistDao()
        val malApi = FakeMalListApi(
            animeList = initialAnime,
            mangaList = initialManga,
            updateGateProvider = malUpdateGateProvider,
        )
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
        val catalogRepository = CatalogSearchRepository(
            sessionStore = store,
            authRepository = authRepository,
            malCatalogApi = object : MalCatalogApi {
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
                ): MalAnimeCatalogNodeDto = error("Unused")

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
            },
            aniListCatalogApi = object : AniListCatalogApi {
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
                ): AniListMediaDetailResponseDto = AniListMediaDetailResponseDto()
            },
            malClientId = "mal_client",
            ioDispatcher = testDispatcher,
        )
        val viewModel = WatchlistViewModel(
            authRepository = authRepository,
            watchlistRepository = watchlistRepository,
            catalogSearchRepository = catalogRepository,
            clock = fixedClock,
        )
        return TestEnv(viewModel = viewModel, malApi = malApi, dao = dao)
    }

    private fun malAnimeNode(
        id: Long,
        title: String,
        totalEpisodes: Int,
        progress: Int,
        status: String = "watching",
    ) = MalAnimeListItemDto(
        node = MalAnimeNodeDto(
            id = id,
            title = title,
            numEpisodes = totalEpisodes,
            mediaType = "tv",
        ),
        listStatus = MalListStatusDto(
            status = status,
            numEpisodesWatched = progress,
            score = 0,
            updatedAt = "2026-01-01T00:00:00+00:00",
        ),
    )

    private fun malMangaNode(
        id: Long,
        title: String,
        totalChapters: Int,
        progress: Int,
        status: String = "reading",
    ) = MalMangaListItemDto(
        node = MalMangaNodeDto(
            id = id,
            title = title,
            numChapters = totalChapters,
            mediaType = "manga",
        ),
        listStatus = MalMangaListStatusDto(
            status = status,
            numChaptersRead = progress,
            score = 0,
            updatedAt = "2026-01-01T00:00:00+00:00",
        ),
    )

    private data class RecordedMalUpdate(
        val mediaId: Long,
        val status: String?,
        val progress: Int?,
        val score: Int?,
    )

    private class FakeMalListApi(
        private val animeList: List<MalAnimeListItemDto>,
        private val mangaList: List<MalMangaListItemDto>,
        private val updateGateProvider: (Int) -> CompletableDeferred<Unit>? = { null },
    ) : MalListApi {
        private var updateCallCount = 0
        val animeUpdateStartedProgress = mutableListOf<Int?>()
        val animeUpdates = mutableListOf<RecordedMalUpdate>()
        val mangaUpdates = mutableListOf<RecordedMalUpdate>()

        override suspend fun getAnimeList(
            authorization: String,
            fields: String,
            limit: Int,
            offset: Int,
            nsfw: Boolean,
        ): MalAnimeListResponseDto = MalAnimeListResponseDto(data = animeList)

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
            val callIndex = ++updateCallCount
            animeUpdateStartedProgress += numWatchedEpisodes
            updateGateProvider(callIndex)?.await()
            animeUpdates += RecordedMalUpdate(
                mediaId = animeId,
                status = status,
                progress = numWatchedEpisodes,
                score = score,
            )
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
        ): MalMangaListResponseDto = MalMangaListResponseDto(data = mangaList)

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
            mangaUpdates += RecordedMalUpdate(
                mediaId = mangaId,
                status = status,
                progress = numChaptersRead,
                score = score,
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
                saveMediaListEntry = AniListSavedEntryDto(
                    id = 1L,
                    status = "CURRENT",
                ),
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
        override suspend fun setActiveProvider(provider: AuthProvider) {
            state.value = state.value.copy(activeProvider = provider, isMergedMode = false)
        }
        override suspend fun setMergedMode(enabled: Boolean) {
            state.value = state.value.copy(isMergedMode = enabled && state.value.hasBothSessions)
        }
        override suspend fun clearSession(provider: AuthProvider) = Unit
    }

    private class InMemoryWatchlistDao : WatchlistDao {
        private val entriesFlow = MutableStateFlow<List<ProviderAnimeEntryEntity>>(emptyList())
        private val linksFlow = MutableStateFlow<List<MediaLinkMapEntity>>(emptyList())
        private val pendingFlow = MutableStateFlow<List<PendingMutationEntity>>(emptyList())

        override fun observeAllEntries(): Flow<List<ProviderAnimeEntryEntity>> = entriesFlow
        override fun observeEntriesByMediaType(mediaTypeKind: MediaTypeKind): Flow<List<ProviderAnimeEntryEntity>> =
            entriesFlow.map { list -> list.filter { it.mediaTypeKind == mediaTypeKind } }

        override suspend fun getAllEntries(): List<ProviderAnimeEntryEntity> = entriesFlow.value
        override suspend fun getEntriesByMediaType(mediaTypeKind: MediaTypeKind): List<ProviderAnimeEntryEntity> =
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
