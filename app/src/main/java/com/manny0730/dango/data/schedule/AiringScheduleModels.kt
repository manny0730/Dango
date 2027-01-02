package com.manny0730.dango.data.schedule

import androidx.compose.runtime.Immutable
import com.manny0730.dango.core.database.MediaTypeKind
import com.manny0730.dango.core.database.UnifiedWatchStatus
import com.manny0730.dango.core.preferences.TitleLanguagePreference
import com.manny0730.dango.core.preferences.TitleResolver
import com.manny0730.dango.core.security.AuthProvider
import com.manny0730.dango.data.catalog.CatalogMediaItem
import com.manny0730.dango.data.list.WatchlistMode
import java.time.LocalDate
import kotlinx.serialization.Serializable

@Serializable
enum class ScheduleFilterMode {
    ALL,
    MY_LIST,
}

@Immutable
data class RawAiringScheduleEntry(
    val scheduleId: Long,
    val airingAtEpochSec: Long,
    val episode: Int,
    val anilistMediaId: Long,
    val idMal: Long?,
    val titleRomaji: String,
    val titleEnglish: String? = null,
    val titleNative: String? = null,
    val coverUrl: String? = null,
    val totalEpisodes: Int? = null,
    val mediaFormat: String? = null,
    val airingStatus: String? = null,
    val meanScore10: Double? = null,
    val genres: List<String> = emptyList(),
    val synopsis: String? = null,
) {
    val primaryTitle: String
        get() = resolveTitle(TitleLanguagePreference.ENGLISH)

    fun resolveTitle(preference: TitleLanguagePreference): String =
        TitleResolver.resolve(
            titleEnglish = titleEnglish,
            titleRomaji = titleRomaji,
            titleNative = titleNative,
            preference = preference,
            fallback = "#$anilistMediaId",
        )

    /**
     * Converts this schedule item into a [CatalogMediaItem] aligned with the active [mode].
     * In [WatchlistMode.MAL_ONLY], returns a MAL-backed item when [idMal] is available so Add &
     * Overview flows stay on MAL; returns an AniList public seed otherwise.
     */
    fun toCatalogMediaItem(mode: WatchlistMode?): CatalogMediaItem {
        val useMal = mode == WatchlistMode.MAL_ONLY && idMal != null
        return CatalogMediaItem(
            provider = if (useMal) AuthProvider.MAL else AuthProvider.ANILIST,
            mediaTypeKind = MediaTypeKind.ANIME,
            providerMediaId = if (useMal) idMal!! else anilistMediaId,
            idMal = idMal,
            titleRomaji = titleRomaji,
            titleEnglish = titleEnglish,
            titleNative = titleNative,
            coverUrl = coverUrl,
            totalUnits = totalEpisodes,
            totalVolumes = null,
            mediaFormat = mediaFormat,
            airingStatus = airingStatus,
            meanScore10 = meanScore10,
            season = null,
            seasonYear = null,
            synopsis = synopsis,
            genres = genres,
            isInUserList = false,
            userListStatus = null,
            userProgress = null,
            nextAiringEpisode = episode.takeIf { it > 0 },
            nextAiringAtEpochSec = airingAtEpochSec.takeIf { it > 0L },
        )
    }
}

@Immutable
data class ScheduleEntryUi(
    val raw: RawAiringScheduleEntry,
    val isTracked: Boolean = false,
    val trackedStatus: UnifiedWatchStatus? = null,
    val trackedProgress: Int? = null,
    val trackedProviders: Set<AuthProvider> = emptySet(),
) {
    val isWatchOrPlan: Boolean
        get() = trackedStatus == UnifiedWatchStatus.WATCHING ||
            trackedStatus == UnifiedWatchStatus.PLAN_TO_WATCH
}

@Immutable
data class ScheduleDayBucket(
    val date: LocalDate,
    val isYesterday: Boolean = false,
    val isToday: Boolean = false,
    val entries: List<ScheduleEntryUi>,
    val hasTrackedWatchOrPlan: Boolean,
)

sealed interface AiringScheduleFetchResult {
    data class Success(val entries: List<RawAiringScheduleEntry>) : AiringScheduleFetchResult
    data class RateLimited(val retryAfterSeconds: Int) : AiringScheduleFetchResult
    data class NetworkError(val message: String) : AiringScheduleFetchResult
}
