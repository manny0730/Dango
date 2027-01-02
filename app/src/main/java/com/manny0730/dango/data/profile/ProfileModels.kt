package com.manny0730.dango.data.profile

import androidx.compose.runtime.Immutable
import com.manny0730.dango.core.database.MediaTypeKind
import com.manny0730.dango.core.security.AuthProvider
import com.manny0730.dango.data.catalog.CatalogMediaItem
import java.time.Instant
import java.time.LocalDate
import java.time.OffsetDateTime
import java.time.ZoneOffset

enum class ProfileLens {
    MERGED,
    MAL,
    ANILIST,
}

@Immutable
data class GenreStat(
    val genre: String,
    val count: Int,
)

@Immutable
data class StatusDistribution(
    val watching: Int = 0,
    val completed: Int = 0,
    val onHold: Int = 0,
    val planToWatch: Int = 0,
    val dropped: Int = 0,
) {
    val total: Int
        get() = watching + completed + onHold + planToWatch + dropped
}

@Immutable
data class MediaStatsSnapshot(
    val totalCount: Int = 0,
    val statusDistribution: StatusDistribution = StatusDistribution(),
    /** Episodes watched for Anime, chapters read for Manga. */
    val unitsCompleted: Int = 0,
    val volumesRead: Int = 0,
    val daysWatched: Double? = null,
    val meanScore10: Double = 0.0,
    val rewatchedCount: Int = 0,
    val topGenres: List<GenreStat> = emptyList(),
    val isLocalComputed: Boolean = false,
)

@Immutable
data class ProviderProfileSnapshot(
    val provider: AuthProvider,
    val userId: Long,
    val username: String,
    val avatarUrl: String? = null,
    val bannerUrl: String? = null,
    val joinedEpochSec: Long? = null,
    val location: String? = null,
    val animeStats: MediaStatsSnapshot? = null,
    val mangaStats: MediaStatsSnapshot? = null,
    val favouriteAnime: List<CatalogMediaItem> = emptyList(),
    val favouriteManga: List<CatalogMediaItem> = emptyList(),
)

@Immutable
data class SyncHealthSummary(
    val mismatchCount: Int = 0,
    val pendingMutationCount: Int = 0,
) {
    val isHealthy: Boolean
        get() = mismatchCount == 0 && pendingMutationCount == 0
}

@Immutable
data class YearToDateSummary(
    val year: Int,
    val animeStarted: Int = 0,
    val animeCompleted: Int = 0,
    val mangaStarted: Int = 0,
    val mangaCompleted: Int = 0,
) {
    val totalStarted: Int
        get() = animeStarted + mangaStarted

    val totalCompleted: Int
        get() = animeCompleted + mangaCompleted

    val hasActivity: Boolean
        get() = totalStarted > 0 || totalCompleted > 0
}

@Immutable
data class MergedProfileStatsBundle(
    val animeStats: MediaStatsSnapshot,
    val mangaStats: MediaStatsSnapshot,
    val topGenres: List<GenreStat> = emptyList(),
    val favouriteAnime: List<CatalogMediaItem> = emptyList(),
    val favouriteManga: List<CatalogMediaItem> = emptyList(),
)

sealed interface ProfileFetchResult {
    data class Success(val profile: ProviderProfileSnapshot) : ProfileFetchResult
    data class RateLimited(val provider: AuthProvider, val retryAfterSeconds: Int) : ProfileFetchResult
    data class AuthExpired(val provider: AuthProvider) : ProfileFetchResult
    data class NetworkError(val provider: AuthProvider, val message: String) : ProfileFetchResult
}

object ProfileDtoMapper {

    fun fromMalUserProfile(dto: MalUserProfileDto): ProviderProfileSnapshot {
        val stats = dto.animeStatistics?.let { s ->
            val distribution = StatusDistribution(
                watching = s.numItemsWatching.coerceAtLeast(0),
                completed = s.numItemsCompleted.coerceAtLeast(0),
                onHold = s.numItemsOnHold.coerceAtLeast(0),
                planToWatch = s.numItemsPlanToWatch.coerceAtLeast(0),
                dropped = s.numItemsDropped.coerceAtLeast(0),
            )
            val total = s.numItems.takeIf { it > 0 } ?: distribution.total
            MediaStatsSnapshot(
                totalCount = total,
                statusDistribution = distribution,
                unitsCompleted = s.numEpisodes.coerceAtLeast(0),
                volumesRead = 0,
                daysWatched = s.numDaysWatched.coerceAtLeast(0.0),
                meanScore10 = s.meanScore.coerceIn(0.0, 10.0),
                rewatchedCount = s.numTimesRewatched.coerceAtLeast(0),
                topGenres = emptyList(),
                isLocalComputed = false,
            )
        }
        return ProviderProfileSnapshot(
            provider = AuthProvider.MAL,
            userId = dto.id,
            username = dto.name,
            avatarUrl = dto.picture?.takeIf { it.isNotBlank() },
            bannerUrl = null,
            joinedEpochSec = parseMalJoinedAtEpochSec(dto.joinedAt),
            location = dto.location?.takeIf { it.isNotBlank() },
            animeStats = stats,
            mangaStats = null,
            favouriteAnime = emptyList(),
            favouriteManga = emptyList(),
        )
    }

    fun fromAniListFullViewer(dto: AniListFullViewerDto): ProviderProfileSnapshot {
        val animeStats = dto.statistics?.anime?.let { s ->
            MediaStatsSnapshot(
                totalCount = s.count.coerceAtLeast(0),
                statusDistribution = mapAniListStatuses(s.statuses),
                unitsCompleted = s.episodesWatched.coerceAtLeast(0),
                volumesRead = 0,
                daysWatched = (s.minutesWatched.coerceAtLeast(0L) / 1440.0),
                meanScore10 = normalizeAniListMeanScore(s.meanScore),
                rewatchedCount = 0,
                topGenres = mapGenres(s.genres),
                isLocalComputed = false,
            )
        }

        val mangaStats = dto.statistics?.manga?.let { s ->
            MediaStatsSnapshot(
                totalCount = s.count.coerceAtLeast(0),
                statusDistribution = mapAniListStatuses(s.statuses),
                unitsCompleted = s.chaptersRead.coerceAtLeast(0),
                volumesRead = s.volumesRead.coerceAtLeast(0),
                daysWatched = null,
                meanScore10 = normalizeAniListMeanScore(s.meanScore),
                rewatchedCount = 0,
                topGenres = mapGenres(s.genres),
                isLocalComputed = false,
            )
        }

        val favAnime = dto.favourites?.anime?.nodes
            .orEmpty()
            .map { mapFavouriteNode(it, MediaTypeKind.ANIME) }
            .distinctBy { it.providerMediaId }

        val favManga = dto.favourites?.manga?.nodes
            .orEmpty()
            .map { mapFavouriteNode(it, MediaTypeKind.MANGA) }
            .distinctBy { it.providerMediaId }

        return ProviderProfileSnapshot(
            provider = AuthProvider.ANILIST,
            userId = dto.id,
            username = dto.name,
            avatarUrl = dto.avatar?.large?.takeIf { it.isNotBlank() },
            bannerUrl = dto.bannerImage?.takeIf { it.isNotBlank() },
            joinedEpochSec = dto.createdAt?.takeIf { it > 0L },
            location = null,
            animeStats = animeStats,
            mangaStats = mangaStats,
            favouriteAnime = favAnime,
            favouriteManga = favManga,
        )
    }

    private fun mapAniListStatuses(statuses: List<AniListStatusCountDto>): StatusDistribution {
        var watching = 0
        var completed = 0
        var onHold = 0
        var planToWatch = 0
        var dropped = 0
        for (entry in statuses) {
            val count = entry.count.coerceAtLeast(0)
            when (entry.status?.uppercase()) {
                "CURRENT", "REPEATING" -> watching += count
                "COMPLETED" -> completed += count
                "PAUSED" -> onHold += count
                "PLANNING" -> planToWatch += count
                "DROPPED" -> dropped += count
            }
        }
        return StatusDistribution(
            watching = watching,
            completed = completed,
            onHold = onHold,
            planToWatch = planToWatch,
            dropped = dropped,
        )
    }

    private fun mapGenres(genres: List<AniListGenreStatDto>): List<GenreStat> = genres
        .asSequence()
        .mapNotNull { stat ->
            val name = stat.genre?.trim()?.takeIf { it.isNotEmpty() } ?: return@mapNotNull null
            GenreStat(genre = name, count = stat.count.coerceAtLeast(0))
        }
        .filter { it.count > 0 }
        .sortedByDescending { it.count }
        .take(5)
        .toList()

    private fun mapFavouriteNode(
        node: AniListFavouriteNodeDto,
        mediaTypeKind: MediaTypeKind,
    ): CatalogMediaItem {
        val romaji = node.title?.romaji?.takeIf { it.isNotBlank() }
            ?: node.title?.english?.takeIf { it.isNotBlank() }
            ?: node.title?.native?.takeIf { it.isNotBlank() }
            ?: "#${node.id}"
        val totalUnits = when (mediaTypeKind) {
            MediaTypeKind.ANIME -> node.episodes?.takeIf { it > 0 }
            MediaTypeKind.MANGA -> node.chapters?.takeIf { it > 0 }
        }
        val totalVolumes = if (mediaTypeKind == MediaTypeKind.MANGA) {
            node.volumes?.takeIf { it > 0 }
        } else {
            null
        }
        return CatalogMediaItem(
            provider = AuthProvider.ANILIST,
            mediaTypeKind = mediaTypeKind,
            providerMediaId = node.id,
            idMal = node.idMal,
            titleRomaji = romaji,
            titleEnglish = node.title?.english?.takeIf { it.isNotBlank() },
            titleNative = node.title?.native?.takeIf { it.isNotBlank() },
            coverUrl = node.coverImage?.large?.takeIf { it.isNotBlank() },
            totalUnits = totalUnits,
            totalVolumes = totalVolumes,
            mediaFormat = node.format,
            airingStatus = node.status,
            meanScore10 = node.averageScore?.takeIf { it > 0 }?.let { it / 10.0 },
        )
    }

    private fun normalizeAniListMeanScore(rawScore100: Double): Double {
        if (rawScore100 <= 0.0) return 0.0
        return (rawScore100 / 10.0).coerceIn(0.0, 10.0)
    }

    internal fun parseMalJoinedAtEpochSec(raw: String?): Long? {
        val trimmed = raw?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        return runCatching { OffsetDateTime.parse(trimmed).toEpochSecond() }.getOrNull()
            ?: runCatching { Instant.parse(trimmed).epochSecond }.getOrNull()
            ?: runCatching {
                LocalDate.parse(trimmed.take(10)).atStartOfDay(ZoneOffset.UTC).toEpochSecond()
            }.getOrNull()
    }
}
