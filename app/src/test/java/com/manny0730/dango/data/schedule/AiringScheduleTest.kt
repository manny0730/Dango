package com.manny0730.dango.data.schedule

import com.manny0730.dango.core.database.MediaTypeKind
import com.manny0730.dango.core.database.ProviderAnimeEntryEntity
import com.manny0730.dango.core.database.UnifiedWatchStatus
import com.manny0730.dango.core.security.AniListSession
import com.manny0730.dango.core.security.AuthProvider
import com.manny0730.dango.core.security.MalSession
import com.manny0730.dango.core.security.SessionStore
import com.manny0730.dango.core.security.StoredSessions
import com.manny0730.dango.core.security.UserProfile
import com.manny0730.dango.data.catalog.AniListAiringScheduleDataDto
import com.manny0730.dango.data.catalog.AniListAiringScheduleItemDto
import com.manny0730.dango.data.catalog.AniListAiringSchedulePageDto
import com.manny0730.dango.data.catalog.AniListAiringScheduleResponseDto
import com.manny0730.dango.data.catalog.AniListCatalogApi
import com.manny0730.dango.data.catalog.AniListCatalogMediaDto
import com.manny0730.dango.data.catalog.AniListCatalogSearchResponseDto
import com.manny0730.dango.data.catalog.AniListDiscoverAnimeBatchResponseDto
import com.manny0730.dango.data.catalog.AniListDiscoverMangaBatchResponseDto
import com.manny0730.dango.data.catalog.AniListMediaDetailResponseDto
import com.manny0730.dango.data.catalog.AniListPageInfoDto
import com.manny0730.dango.data.list.AniListTitleDto
import com.manny0730.dango.data.list.GraphQlVariablesRequest
import com.manny0730.dango.data.list.WatchlistMode
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime
import java.util.Locale
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class AiringScheduleTest {

    private val testDispatcher = StandardTestDispatcher()

    @Test
    fun repository_paginatesAcrossPagesFiltersAdultWithoutStoppingAndIncludesExactLocalMidnight() =
        runTest(testDispatcher) {
            val chicago = ZoneId.of("America/Chicago")
            // Local time: 2027-01-01 12:00 CST (UTC-6)
            val fixedClock = Clock.fixed(
                ZonedDateTime.of(2027, 1, 1, 12, 0, 0, 0, chicago).toInstant(),
                chicago,
            )
            // 8-day window starts at local midnight of Yesterday (2026-12-31 00:00 CST).
            val expectedStartEpoch = LocalDate.of(2026, 12, 31).atStartOfDay(chicago).toEpochSecond()
            val expectedEndExclusiveEpoch = LocalDate.of(2027, 1, 8).atStartOfDay(chicago).toEpochSecond()
            val capturedRequests = mutableListOf<GraphQlVariablesRequest>()
            val capturedAuthHeaders = mutableListOf<String?>()

            // MAL-only user (no AniList token) still fetches AniList public schedule cleanly!
            val malOnlyStore = FakeSessionStore(
                StoredSessions(
                    activeProvider = AuthProvider.MAL,
                    malSession = MalSession(
                        accessToken = "mal_tok",
                        refreshToken = "mal_ref",
                        expiresAtEpochMillis = Long.MAX_VALUE,
                        profile = UserProfile(id = 1L, username = "MalUser"),
                    ),
                    anilistSession = null,
                ),
            )

            val api = object : AniListCatalogApi {
                override suspend fun searchMedia(authorization: String?, request: GraphQlVariablesRequest) =
                    AniListCatalogSearchResponseDto()

                override suspend fun getDiscoverAnimeBatch(authorization: String?, request: GraphQlVariablesRequest) =
                    AniListDiscoverAnimeBatchResponseDto()

                override suspend fun getDiscoverMangaBatch(authorization: String?, request: GraphQlVariablesRequest) =
                    AniListDiscoverMangaBatchResponseDto()

                override suspend fun getMediaDetail(authorization: String?, request: GraphQlVariablesRequest) =
                    AniListMediaDetailResponseDto()

                override suspend fun queryAiringSchedules(
                    authorization: String?,
                    request: GraphQlVariablesRequest,
                ): AniListAiringScheduleResponseDto {
                    capturedAuthHeaders.add(authorization)
                    capturedRequests.add(request)
                    val page = request.variables["page"]!!.jsonPrimitive.int
                    return if (page == 1) {
                        // Page 1 contains ONLY an adult entry + hasNextPage = true -> must keep paginating!
                        AniListAiringScheduleResponseDto(
                            data = AniListAiringScheduleDataDto(
                                page = AniListAiringSchedulePageDto(
                                    pageInfo = AniListPageInfoDto(hasNextPage = true),
                                    airingSchedules = listOf(
                                        AniListAiringScheduleItemDto(
                                            id = 1L,
                                            airingAt = expectedStartEpoch,
                                            episode = 1,
                                            mediaId = 9001L,
                                            media = AniListCatalogMediaDto(
                                                id = 9001L,
                                                idMal = 90010L,
                                                isAdult = true,
                                                title = AniListTitleDto(romaji = "Adult Entry"),
                                            ),
                                        ),
                                    ),
                                ),
                            ),
                        )
                    } else {
                        AniListAiringScheduleResponseDto(
                            data = AniListAiringScheduleDataDto(
                                page = AniListAiringSchedulePageDto(
                                    pageInfo = AniListPageInfoDto(hasNextPage = false),
                                    airingSchedules = listOf(
                                        AniListAiringScheduleItemDto(
                                            id = 2L,
                                            airingAt = expectedStartEpoch,
                                            episode = 7,
                                            mediaId = 154587L,
                                            media = AniListCatalogMediaDto(
                                                id = 154587L,
                                                idMal = 52991L,
                                                isAdult = false,
                                                title = AniListTitleDto(
                                                    romaji = "Sousou no Frieren",
                                                    english = "Frieren",
                                                ),
                                                episodes = 28,
                                                format = "TV",
                                            ),
                                        ),
                                    ),
                                ),
                            ),
                        )
                    }
                }
            }

            val repo = AiringScheduleRepository(
                sessionStore = malOnlyStore,
                aniListCatalogApi = api,
                clock = fixedClock,
                ioDispatcher = testDispatcher,
            )

            val result = repo.getSevenDaySchedule()
            assertTrue(result is AiringScheduleFetchResult.Success)
            val entries = (result as AiringScheduleFetchResult.Success).entries
            assertEquals(1, entries.size)
            assertEquals(154587L, entries.single().anilistMediaId)
            assertEquals(2, capturedRequests.size)
            assertTrue(capturedAuthHeaders.all { it == null })
            // Safeguard: airingAt_greater must be yesterdayStartEpoch - 1 so Yesterday 00:00:00 is included.
            assertEquals(
                (expectedStartEpoch - 1L).toInt(),
                capturedRequests.first().variables["airingAtGreater"]!!.jsonPrimitive.int,
            )
            assertEquals(
                expectedEndExclusiveEpoch.toInt(),
                capturedRequests.first().variables["airingAtLesser"]!!.jsonPrimitive.int,
            )

            // Cached call returns immediately without extra network hits.
            repo.getSevenDaySchedule(forceRefresh = false)
            assertEquals(2, capturedRequests.size)
        }

    @Test
    fun grouper_splitsAcrossTimezoneBoundariesMatchesAllModesAndFormats12h24hTimes() {
        val chicago = ZoneId.of("America/Chicago")
        val utc = ZoneId.of("UTC")
        // 2026-12-31 20:00 CST (Yesterday in Chicago!)
        val yesterdayEveningEpoch = ZonedDateTime.of(2026, 12, 31, 20, 0, 0, 0, chicago).toEpochSecond()
        // 2027-01-02T02:30:00Z = Jan 1 8:30 PM in America/Chicago (Today CST), Jan 2 02:30 in UTC!
        val boundaryEpoch = Instant.parse("2027-01-02T02:30:00Z").epochSecond
        val laterEpoch = Instant.parse("2027-01-02T19:00:00Z").epochSecond // Jan 2 1:00 PM CST

        val rawEntries = listOf(
            RawAiringScheduleEntry(
                scheduleId = 9L,
                airingAtEpochSec = yesterdayEveningEpoch,
                episode = 4,
                anilistMediaId = 154587L,
                idMal = 52991L,
                titleRomaji = "Frieren",
            ),
            RawAiringScheduleEntry(
                scheduleId = 10L,
                airingAtEpochSec = boundaryEpoch,
                episode = 5,
                anilistMediaId = 154587L,
                idMal = 52991L,
                titleRomaji = "Frieren",
            ),
            RawAiringScheduleEntry(
                scheduleId = 11L,
                airingAtEpochSec = laterEpoch,
                episode = 3,
                anilistMediaId = 171018L,
                idMal = 57334L,
                titleRomaji = "Dandadan",
            ),
            RawAiringScheduleEntry(
                scheduleId = 12L,
                airingAtEpochSec = laterEpoch + 3600L,
                episode = 2,
                anilistMediaId = 200001L,
                idMal = null,
                titleRomaji = "AniList Only Anime",
            ),
        )

        val localEntries = listOf(
            ProviderAnimeEntryEntity(
                provider = AuthProvider.MAL,
                mediaTypeKind = MediaTypeKind.ANIME,
                providerMediaId = 52991L,
                idMal = 52991L,
                titleRomaji = "Frieren",
                userStatus = UnifiedWatchStatus.WATCHING,
                progress = 4,
                scoreRaw = 9.0,
                scoreNormalized10 = 9.0,
            ),
            ProviderAnimeEntryEntity(
                provider = AuthProvider.ANILIST,
                mediaTypeKind = MediaTypeKind.ANIME,
                providerMediaId = 171018L,
                idMal = 57334L,
                titleRomaji = "Dandadan",
                userStatus = UnifiedWatchStatus.COMPLETED,
                progress = 12,
                scoreRaw = 8.0,
                scoreNormalized10 = 8.0,
            ),
        )

        // 8-day range: index 0 = Yesterday (2026-12-31), index 1 = Today (2027-01-01), indices 2..7 = Jan 2..Jan 7.
        val chicagoMalOnly = AiringScheduleGrouper.buildScheduleBuckets(
            entries = rawEntries,
            localAnimeEntries = localEntries,
            mode = WatchlistMode.MAL_ONLY,
            today = LocalDate.of(2027, 1, 1),
            zoneId = chicago,
        )
        assertEquals(8, chicagoMalOnly.size)
        assertEquals(1, AiringScheduleGrouper.DEFAULT_TODAY_INDEX)
        assertEquals(LocalDate.of(2026, 12, 31), chicagoMalOnly[0].date)
        assertTrue(chicagoMalOnly[0].isYesterday)
        assertFalse(chicagoMalOnly[0].isToday)
        assertEquals(1, chicagoMalOnly[0].entries.size)
        assertTrue(chicagoMalOnly[0].hasTrackedWatchOrPlan)

        assertEquals(LocalDate.of(2027, 1, 1), chicagoMalOnly[1].date)
        assertFalse(chicagoMalOnly[1].isYesterday)
        assertTrue(chicagoMalOnly[1].isToday)
        assertEquals(1, chicagoMalOnly[1].entries.size)
        assertTrue(chicagoMalOnly[1].entries.single().isTracked)
        assertTrue(chicagoMalOnly[1].hasTrackedWatchOrPlan)

        assertEquals(LocalDate.of(2027, 1, 2), chicagoMalOnly[2].date)
        assertEquals(LocalDate.of(2027, 1, 7), chicagoMalOnly[7].date)
        assertEquals(2, chicagoMalOnly[2].entries.size)
        // In MAL_ONLY, Dandadan (only on AniList) is NOT tracked and dot is false.
        assertFalse(chicagoMalOnly[2].entries.any { it.isTracked })
        assertFalse(chicagoMalOnly[2].hasTrackedWatchOrPlan)

        // My List filter on Today keeps Frieren; on Day 2 (Jan 2) returns empty in MAL_ONLY.
        assertEquals(1, AiringScheduleGrouper.filterEntries(chicagoMalOnly[1].entries, ScheduleFilterMode.MY_LIST).size)
        assertTrue(AiringScheduleGrouper.filterEntries(chicagoMalOnly[2].entries, ScheduleFilterMode.MY_LIST).isEmpty())

        // In MERGED mode, Day 2 (Jan 2) has Dandadan tracked (COMPLETED), so My List has 1 item,
        // while Day 2 dot stays false because COMPLETED does not trigger the Watching/PTW dot.
        val chicagoMerged = AiringScheduleGrouper.buildScheduleBuckets(
            entries = rawEntries,
            localAnimeEntries = localEntries,
            mode = WatchlistMode.MERGED,
            today = LocalDate.of(2027, 1, 1),
            zoneId = chicago,
        )
        assertEquals(1, AiringScheduleGrouper.filterEntries(chicagoMerged[2].entries, ScheduleFilterMode.MY_LIST).size)
        assertFalse(chicagoMerged[2].hasTrackedWatchOrPlan)

        // UTC places yesterdayEveningEpoch (Jan 1 02:00 UTC) on Today (index 1) and boundaryEpoch on Jan 2 (index 2).
        val utcBuckets = AiringScheduleGrouper.buildScheduleBuckets(
            entries = rawEntries,
            localAnimeEntries = localEntries,
            mode = WatchlistMode.ANILIST_ONLY,
            today = LocalDate.of(2027, 1, 1),
            zoneId = utc,
        )
        assertTrue(utcBuckets[0].entries.isEmpty())
        assertEquals(1, utcBuckets[1].entries.size)
        assertEquals(3, utcBuckets[2].entries.size)

        // Default ScheduleUiState selects Today (index 1).
        val defaultState = com.manny0730.dango.ui.schedule.ScheduleUiState(days = chicagoMalOnly)
        assertEquals(1, defaultState.selectedDayIndex)
        assertEquals(LocalDate.of(2027, 1, 1), defaultState.selectedDay?.date)

        // MAL-only CatalogMediaItem maps idMal when present.
        val malMapped = rawEntries[1].toCatalogMediaItem(WatchlistMode.MAL_ONLY)
        assertEquals(AuthProvider.MAL, malMapped.provider)
        assertEquals(52991L, malMapped.providerMediaId)
        val unlinkedMalFallback = rawEntries[3].toCatalogMediaItem(WatchlistMode.MAL_ONLY)
        assertEquals(AuthProvider.ANILIST, unlinkedMalFallback.provider)
        assertNull(unlinkedMalFallback.idMal)

        // Time formatting: 12h & 24h upcoming + Aired.
        val now2h15Before = boundaryEpoch - (2 * 3600L + 15 * 60L)
        assertEquals(
            "8:30 PM · In 2h 15m",
            AiringScheduleGrouper.formatAiringTimeLine(
                airingAtEpochSec = boundaryEpoch,
                nowEpochSec = now2h15Before,
                zoneId = chicago,
                is24HourFormat = false,
                locale = Locale.US,
            ),
        )
        assertEquals(
            "20:30 · In 2h 15m",
            AiringScheduleGrouper.formatAiringTimeLine(
                airingAtEpochSec = boundaryEpoch,
                nowEpochSec = now2h15Before,
                zoneId = chicago,
                is24HourFormat = true,
                locale = Locale.US,
            ),
        )
        assertEquals(
            "8:30 PM · Aired",
            AiringScheduleGrouper.formatAiringTimeLine(
                airingAtEpochSec = boundaryEpoch,
                nowEpochSec = boundaryEpoch + 60L,
                zoneId = chicago,
                is24HourFormat = false,
                locale = Locale.US,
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
}
