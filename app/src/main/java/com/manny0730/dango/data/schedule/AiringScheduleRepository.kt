package com.manny0730.dango.data.schedule

import com.manny0730.dango.core.network.RateLimitException
import com.manny0730.dango.core.security.SessionStore
import com.manny0730.dango.data.catalog.AniListAiringScheduleItemDto
import com.manny0730.dango.data.catalog.AniListCatalogApi
import com.manny0730.dango.data.catalog.CatalogQuerySanitizer
import com.manny0730.dango.data.list.GraphQlVariablesRequest
import java.io.IOException
import java.time.Clock
import java.time.LocalDate
import java.time.ZoneId
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import retrofit2.HttpException

class AiringScheduleRepository(
    private val sessionStore: SessionStore,
    private val aniListCatalogApi: AniListCatalogApi,
    private val includeAdultContentProvider: suspend () -> Boolean = { false },
    private val clock: Clock = Clock.systemDefaultZone(),
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) {
    private data class CachedSevenDaySchedule(
        val startDate: LocalDate,
        val zoneId: ZoneId,
        val includeAdultContent: Boolean,
        val entries: List<RawAiringScheduleEntry>,
    )

    @Volatile
    private var cachedSevenDay: CachedSevenDaySchedule? = null

    fun getCachedEntries(): List<RawAiringScheduleEntry> = cachedSevenDay?.entries.orEmpty()

    fun clearCache() {
        cachedSevenDay = null
    }

    /**
     * Fetches the 8-day airing schedule starting at local midnight of Yesterday (`today - 1`)
     * through the end of `today + 6`. Uses `airingAt_greater = yesterdayStartEpoch - 1` because
     * AniList's filter is strictly `>`, ensuring midnight releases on Yesterday are never missed.
     */
    suspend fun getSevenDaySchedule(
        forceRefresh: Boolean = false,
        includeAdultContent: Boolean? = null,
    ): AiringScheduleFetchResult = withContext(ioDispatcher) {
        val effectiveAdult = includeAdultContent ?: includeAdultContentProvider()
        val zone = clock.zone
        val today = LocalDate.now(clock)

        if (!forceRefresh) {
            val cached = cachedSevenDay
            if (cached != null &&
                cached.startDate == today &&
                cached.zoneId == zone &&
                cached.includeAdultContent == effectiveAdult
            ) {
                return@withContext AiringScheduleFetchResult.Success(cached.entries)
            }
        }

        val yesterday = today.minusDays(AiringScheduleGrouper.DAYS_BEFORE_TODAY.toLong())
        val startEpoch = yesterday.atStartOfDay(zone).toEpochSecond()
        val endExclusiveEpoch = today.plusDays((AiringScheduleGrouper.DAYS_AFTER_TODAY + 1).toLong())
            .atStartOfDay(zone)
            .toEpochSecond()

        val result = fetchScheduleWindow(
            airingAtGreater = startEpoch - 1L,
            airingAtLesser = endExclusiveEpoch,
            includeAdultContent = effectiveAdult,
        )
        if (result is AiringScheduleFetchResult.Success) {
            cachedSevenDay = CachedSevenDaySchedule(
                startDate = today,
                zoneId = zone,
                includeAdultContent = effectiveAdult,
                entries = result.entries,
            )
        }
        result
    }

    /**
     * Fetches upcoming episodes strictly after `now` within the next [windowHours] hours
     * (used by WorkManager to schedule one-shot airing alerts for AniList, Merged, and MAL-only).
     */
    suspend fun fetchUpcomingWindow(
        windowHours: Long = DEFAULT_NOTIFICATION_WINDOW_HOURS,
        includeAdultContent: Boolean? = null,
    ): AiringScheduleFetchResult = withContext(ioDispatcher) {
        val effectiveAdult = includeAdultContent ?: includeAdultContentProvider()
        val nowEpoch = clock.instant().epochSecond
        val endEpoch = nowEpoch + (windowHours * 3600L)
        fetchScheduleWindow(
            airingAtGreater = nowEpoch,
            airingAtLesser = endEpoch + 1L,
            includeAdultContent = effectiveAdult,
        )
    }

    private suspend fun fetchScheduleWindow(
        airingAtGreater: Long,
        airingAtLesser: Long,
        includeAdultContent: Boolean,
    ): AiringScheduleFetchResult {
        val authorization = sessionStore.currentSessions().anilistSession
            ?.accessToken
            ?.takeIf { it.isNotBlank() }
            ?.let { "Bearer $it" }

        return try {
            val collected = LinkedHashMap<Long, RawAiringScheduleEntry>()
            var page = 1
            while (page <= MAX_SCHEDULE_PAGES) {
                val request = GraphQlVariablesRequest(
                    query = AniListCatalogApi.AIRING_SCHEDULE_QUERY,
                    variables = buildJsonObject {
                        put("airingAtGreater", airingAtGreater.toInt())
                        put("airingAtLesser", airingAtLesser.toInt())
                        put("page", page)
                        put("perPage", AniListCatalogApi.AIRING_SCHEDULE_PER_PAGE)
                    },
                )
                val response = aniListCatalogApi.queryAiringSchedules(
                    authorization = authorization,
                    request = request,
                )
                val firstError = response.errors?.firstOrNull()
                if (firstError != null) {
                    return when (firstError.status) {
                        429 -> AiringScheduleFetchResult.RateLimited(DEFAULT_RETRY_AFTER_SECONDS)
                        else -> AiringScheduleFetchResult.NetworkError(
                            firstError.message ?: "AniList schedule error",
                        )
                    }
                }

                val pageDto = response.data?.page
                val hasNextPage = pageDto?.pageInfo?.hasNextPage == true
                val rows = pageDto?.airingSchedules.orEmpty()

                for (row in rows) {
                    val mapped = mapScheduleItemOrNull(row, includeAdultContent) ?: continue
                    collected[mapped.scheduleId] = mapped
                }

                if (!hasNextPage) break
                page++
            }

            val sorted = collected.values.sortedWith(
                compareBy<RawAiringScheduleEntry> { it.airingAtEpochSec }
                    .thenBy { it.anilistMediaId }
                    .thenBy { it.scheduleId },
            )
            AiringScheduleFetchResult.Success(sorted)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (rateLimited: RateLimitException) {
            AiringScheduleFetchResult.RateLimited(rateLimited.retryAfterSeconds)
        } catch (http: HttpException) {
            when (http.code()) {
                429 -> AiringScheduleFetchResult.RateLimited(DEFAULT_RETRY_AFTER_SECONDS)
                else -> AiringScheduleFetchResult.NetworkError("AniList HTTP ${http.code()}")
            }
        } catch (io: IOException) {
            AiringScheduleFetchResult.NetworkError(io.message ?: "Network error")
        } catch (exception: Exception) {
            AiringScheduleFetchResult.NetworkError(exception.message ?: "Schedule load failed")
        }
    }

    private fun mapScheduleItemOrNull(
        item: AniListAiringScheduleItemDto,
        includeAdultContent: Boolean,
    ): RawAiringScheduleEntry? {
        val media = item.media ?: return null
        if (!includeAdultContent && media.isAdult) return null
        if (item.episode <= 0 || item.airingAt <= 0L) return null

        val romaji = media.title?.romaji?.takeIf { it.isNotBlank() }
            ?: media.title?.english?.takeIf { it.isNotBlank() }
            ?: media.title?.native?.takeIf { it.isNotBlank() }
            ?: "#${media.id}"

        return RawAiringScheduleEntry(
            scheduleId = item.id,
            airingAtEpochSec = item.airingAt,
            episode = item.episode,
            anilistMediaId = media.id,
            idMal = media.idMal,
            titleRomaji = romaji,
            titleEnglish = media.title?.english?.takeIf { it.isNotBlank() },
            titleNative = media.title?.native?.takeIf { it.isNotBlank() },
            coverUrl = media.coverImage?.extraLarge ?: media.coverImage?.large,
            totalEpisodes = media.episodes?.takeIf { it > 0 },
            mediaFormat = media.format,
            airingStatus = media.status,
            meanScore10 = media.averageScore?.takeIf { it > 0 }?.let { it / 10.0 },
            genres = media.genres.mapNotNull { it.takeIf(String::isNotBlank) }.distinct(),
            synopsis = CatalogQuerySanitizer.stripSynopsisHtml(media.description),
        )
    }

    private companion object {
        const val MAX_SCHEDULE_PAGES = 12
        const val DEFAULT_RETRY_AFTER_SECONDS = 30
        const val DEFAULT_NOTIFICATION_WINDOW_HOURS = 48L
    }
}
