package com.manny0730.dango.data.list

import com.manny0730.dango.core.database.MediaTypeKind
import com.manny0730.dango.core.database.ProviderAnimeEntryEntity
import com.manny0730.dango.core.database.UnifiedWatchStatus
import com.manny0730.dango.core.security.AuthProvider
import java.time.Instant
import java.time.OffsetDateTime
import kotlin.math.ceil
import kotlin.math.roundToInt

enum class AniListScoreFormat {
    POINT_100,
    POINT_10_DECIMAL,
    POINT_10,
    POINT_5,
    POINT_3;

    companion object {
        fun fromRaw(raw: String?): AniListScoreFormat = when (raw?.uppercase()) {
            "POINT_100" -> POINT_100
            "POINT_10_DECIMAL" -> POINT_10_DECIMAL
            "POINT_10" -> POINT_10
            "POINT_5" -> POINT_5
            "POINT_3" -> POINT_3
            else -> POINT_10
        }
    }
}

data class NormalizedStatus(
    val status: UnifiedWatchStatus,
    val isRewatching: Boolean,
)

data class MalStatusPair(
    val status: String,
    val isRewatching: Boolean,
)

object ListNormalizer {

    fun fromMalStatus(
        malStatus: String?,
        isRewatching: Boolean,
        mediaTypeKind: MediaTypeKind = MediaTypeKind.ANIME,
    ): NormalizedStatus {
        // On MAL, a rewatching anime or rereading manga may carry status="completed" or
        // "watching"/"reading" with is_rewatching/is_rereading=true. Normalize both to
        // WATCHING + isRewatching=true so they align cleanly with AniList REPEATING.
        if (isRewatching) {
            return NormalizedStatus(
                status = UnifiedWatchStatus.WATCHING,
                isRewatching = true,
            )
        }
        val unified = when (malStatus?.lowercase()) {
            "watching", "reading" -> UnifiedWatchStatus.WATCHING
            "completed" -> UnifiedWatchStatus.COMPLETED
            "on_hold" -> UnifiedWatchStatus.ON_HOLD
            "dropped" -> UnifiedWatchStatus.DROPPED
            "plan_to_watch", "plan_to_read" -> UnifiedWatchStatus.PLAN_TO_WATCH
            else -> UnifiedWatchStatus.PLAN_TO_WATCH
        }
        return NormalizedStatus(status = unified, isRewatching = false)
    }

    fun toMalStatus(
        status: UnifiedWatchStatus,
        isRewatching: Boolean,
        mediaTypeKind: MediaTypeKind = MediaTypeKind.ANIME,
    ): MalStatusPair {
        val activeStatus = if (mediaTypeKind == MediaTypeKind.MANGA) "reading" else "watching"
        val plannedStatus = if (mediaTypeKind == MediaTypeKind.MANGA) "plan_to_read" else "plan_to_watch"
        if (isRewatching && status == UnifiedWatchStatus.WATCHING) {
            return MalStatusPair(status = activeStatus, isRewatching = true)
        }
        val malString = when (status) {
            UnifiedWatchStatus.WATCHING -> activeStatus
            UnifiedWatchStatus.COMPLETED -> "completed"
            UnifiedWatchStatus.ON_HOLD -> "on_hold"
            UnifiedWatchStatus.DROPPED -> "dropped"
            UnifiedWatchStatus.PLAN_TO_WATCH -> plannedStatus
        }
        return MalStatusPair(status = malString, isRewatching = false)
    }

    fun fromAniListStatus(aniListStatus: String?): NormalizedStatus = when (aniListStatus?.uppercase()) {
        "CURRENT" -> NormalizedStatus(UnifiedWatchStatus.WATCHING, isRewatching = false)
        "REPEATING" -> NormalizedStatus(UnifiedWatchStatus.WATCHING, isRewatching = true)
        "COMPLETED" -> NormalizedStatus(UnifiedWatchStatus.COMPLETED, isRewatching = false)
        "PAUSED" -> NormalizedStatus(UnifiedWatchStatus.ON_HOLD, isRewatching = false)
        "DROPPED" -> NormalizedStatus(UnifiedWatchStatus.DROPPED, isRewatching = false)
        "PLANNING" -> NormalizedStatus(UnifiedWatchStatus.PLAN_TO_WATCH, isRewatching = false)
        else -> NormalizedStatus(UnifiedWatchStatus.PLAN_TO_WATCH, isRewatching = false)
    }

    fun toAniListStatus(
        status: UnifiedWatchStatus,
        isRewatching: Boolean,
    ): String {
        if (isRewatching && status == UnifiedWatchStatus.WATCHING) {
            return "REPEATING"
        }
        return when (status) {
            UnifiedWatchStatus.WATCHING -> "CURRENT"
            UnifiedWatchStatus.COMPLETED -> "COMPLETED"
            UnifiedWatchStatus.ON_HOLD -> "PAUSED"
            UnifiedWatchStatus.DROPPED -> "DROPPED"
            UnifiedWatchStatus.PLAN_TO_WATCH -> "PLANNING"
        }
    }

    fun aniListRawToNormalized10(
        rawScore: Double,
        format: AniListScoreFormat,
    ): Double {
        if (rawScore <= 0.0) return 0.0
        return when (format) {
            AniListScoreFormat.POINT_100 -> roundOneDecimal((rawScore.coerceIn(0.0, 100.0)) / 10.0)
            AniListScoreFormat.POINT_10_DECIMAL -> roundOneDecimal(rawScore.coerceIn(0.0, 10.0))
            AniListScoreFormat.POINT_10 -> rawScore.roundToInt().coerceIn(0, 10).toDouble()
            AniListScoreFormat.POINT_5 -> (rawScore.coerceIn(0.0, 5.0) * 2.0).let(::roundOneDecimal)
            AniListScoreFormat.POINT_3 -> when (rawScore.roundToInt().coerceIn(1, 3)) {
                1 -> 3.5
                2 -> 6.0
                else -> 8.5
            }
        }
    }

    fun normalized10ToAniListRaw(
        normalized10: Double,
        format: AniListScoreFormat,
    ): Double {
        if (normalized10 <= 0.0) return 0.0
        val clamped = normalized10.coerceIn(0.0, 10.0)
        return when (format) {
            AniListScoreFormat.POINT_100 -> (clamped * 10.0).roundToInt().coerceIn(1, 100).toDouble()
            AniListScoreFormat.POINT_10_DECIMAL -> roundOneDecimal(clamped).coerceAtLeast(0.5)
            AniListScoreFormat.POINT_10 -> clamped.roundToInt().coerceIn(1, 10).toDouble()
            AniListScoreFormat.POINT_5 -> ceil(clamped / 2.0).toInt().coerceIn(1, 5).toDouble()
            AniListScoreFormat.POINT_3 -> when {
                clamped <= 4.5 -> 1.0
                clamped <= 7.4 -> 2.0
                else -> 3.0
            }
        }
    }

    fun normalized10ToMalInt(normalized10: Double): Int {
        if (normalized10 <= 0.0) return 0
        return normalized10.roundToInt().coerceIn(1, 10)
    }

    fun malIntToNormalized10(malScore: Int): Double = malScore.coerceIn(0, 10).toDouble()

    fun aniListRawToMalInt(
        rawScore: Double,
        format: AniListScoreFormat,
    ): Int = normalized10ToMalInt(aniListRawToNormalized10(rawScore, format))

    fun malIntToAniListRaw(
        malScore: Int,
        format: AniListScoreFormat,
    ): Double = normalized10ToAniListRaw(malIntToNormalized10(malScore), format)

    fun parseMalUpdatedAtEpochSec(isoTimestamp: String?): Long {
        if (isoTimestamp.isNullOrBlank()) return 0L
        return runCatching { Instant.parse(isoTimestamp).epochSecond }
            .recoverCatching { OffsetDateTime.parse(isoTimestamp).toEpochSecond() }
            .getOrDefault(0L)
    }

    fun normalizeMalEntry(item: MalAnimeListItemDto): ProviderAnimeEntryEntity {
        val node = item.node
        val status = fromMalStatus(
            malStatus = item.listStatus.status,
            isRewatching = item.listStatus.isRewatching,
            mediaTypeKind = MediaTypeKind.ANIME,
        )
        val totalEpisodes = node.numEpisodes.takeIf { it > 0 }
        val scoreInt = item.listStatus.score.coerceIn(0, 10)
        return ProviderAnimeEntryEntity(
            provider = AuthProvider.MAL,
            mediaTypeKind = MediaTypeKind.ANIME,
            providerMediaId = node.id,
            providerListEntryId = null,
            idMal = node.id,
            titleRomaji = node.title,
            titleEnglish = node.alternativeTitles?.en?.takeIf { it.isNotBlank() },
            titleNative = node.alternativeTitles?.ja?.takeIf { it.isNotBlank() },
            coverUrl = node.mainPicture?.large ?: node.mainPicture?.medium,
            totalEpisodes = totalEpisodes,
            totalVolumes = null,
            mediaType = node.mediaType,
            airingStatus = node.status,
            meanScore = node.mean,
            userStatus = status.status,
            progress = item.listStatus.numEpisodesWatched.coerceAtLeast(0),
            progressVolumes = 0,
            scoreRaw = scoreInt.toDouble(),
            scoreNormalized10 = malIntToNormalized10(scoreInt),
            isRewatching = status.isRewatching,
            updatedAtEpochSec = parseMalUpdatedAtEpochSec(item.listStatus.updatedAt),
            nextAiringEpisode = null,
            nextAiringAtEpochSec = null,
            startedAtIso = WatchDateRules.normalizeMalDateIso(item.listStatus.startDate),
            completedAtIso = WatchDateRules.normalizeMalDateIso(item.listStatus.finishDate),
        )
    }

    fun normalizeMalMangaEntry(item: MalMangaListItemDto): ProviderAnimeEntryEntity {
        val node = item.node
        val status = fromMalStatus(
            malStatus = item.listStatus.status,
            isRewatching = item.listStatus.isRereading,
            mediaTypeKind = MediaTypeKind.MANGA,
        )
        val totalChapters = node.numChapters.takeIf { it > 0 }
        val totalVolumes = node.numVolumes.takeIf { it > 0 }
        val scoreInt = item.listStatus.score.coerceIn(0, 10)
        return ProviderAnimeEntryEntity(
            provider = AuthProvider.MAL,
            mediaTypeKind = MediaTypeKind.MANGA,
            providerMediaId = node.id,
            providerListEntryId = null,
            idMal = node.id,
            titleRomaji = node.title,
            titleEnglish = node.alternativeTitles?.en?.takeIf { it.isNotBlank() },
            titleNative = node.alternativeTitles?.ja?.takeIf { it.isNotBlank() },
            coverUrl = node.mainPicture?.large ?: node.mainPicture?.medium,
            totalEpisodes = totalChapters,
            totalVolumes = totalVolumes,
            mediaType = node.mediaType,
            airingStatus = node.status,
            meanScore = node.mean,
            userStatus = status.status,
            progress = item.listStatus.numChaptersRead.coerceAtLeast(0),
            progressVolumes = item.listStatus.numVolumesRead.coerceAtLeast(0),
            scoreRaw = scoreInt.toDouble(),
            scoreNormalized10 = malIntToNormalized10(scoreInt),
            isRewatching = status.isRewatching,
            updatedAtEpochSec = parseMalUpdatedAtEpochSec(item.listStatus.updatedAt),
            nextAiringEpisode = null,
            nextAiringAtEpochSec = null,
            startedAtIso = WatchDateRules.normalizeMalDateIso(item.listStatus.startDate),
            completedAtIso = WatchDateRules.normalizeMalDateIso(item.listStatus.finishDate),
        )
    }

    /**
     * Flattens and deduplicates an AniList MediaListCollection by `media.id`, always preferring
     * standard list entries (`isCustomList == false`) over duplicates in custom lists.
     */
    fun normalizeAniListCollection(
        collection: AniListMediaListCollectionDto,
        scoreFormat: AniListScoreFormat,
        mediaTypeKind: MediaTypeKind = MediaTypeKind.ANIME,
    ): List<ProviderAnimeEntryEntity> {
        data class Candidate(
            val isCustomList: Boolean,
            val entry: AniListMediaListEntryDto,
        )

        val chosenByMediaId = LinkedHashMap<Long, Candidate>()
        for (list in collection.lists) {
            for (entry in list.entries) {
                val mediaId = entry.media.id
                val existing = chosenByMediaId[mediaId]
                val incoming = Candidate(isCustomList = list.isCustomList, entry = entry)
                val shouldReplace = when {
                    existing == null -> true
                    existing.isCustomList && !incoming.isCustomList -> true
                    !existing.isCustomList && incoming.isCustomList -> false
                    else -> incoming.entry.updatedAt >= existing.entry.updatedAt
                }
                if (shouldReplace) {
                    chosenByMediaId[mediaId] = incoming
                }
            }
        }

        return chosenByMediaId.values.map { candidate ->
            normalizeAniListEntry(
                entry = candidate.entry,
                scoreFormat = scoreFormat,
                mediaTypeKind = mediaTypeKind,
            )
        }
    }

    fun normalizeAniListEntry(
        entry: AniListMediaListEntryDto,
        scoreFormat: AniListScoreFormat,
        mediaTypeKind: MediaTypeKind = MediaTypeKind.ANIME,
    ): ProviderAnimeEntryEntity {
        val media = entry.media
        val status = fromAniListStatus(entry.status)
        val normalizedScore = aniListRawToNormalized10(entry.score, scoreFormat)
        val romaji = media.title?.romaji?.takeIf { it.isNotBlank() }
            ?: media.title?.english?.takeIf { it.isNotBlank() }
            ?: media.title?.native?.takeIf { it.isNotBlank() }
            ?: "#${media.id}"
        val totalUnits = when (mediaTypeKind) {
            MediaTypeKind.ANIME -> media.episodes?.takeIf { it > 0 }
            MediaTypeKind.MANGA -> media.chapters?.takeIf { it > 0 }
        }
        val totalVolumes = if (mediaTypeKind == MediaTypeKind.MANGA) {
            media.volumes?.takeIf { it > 0 }
        } else {
            null
        }
        val progressVolumes = if (mediaTypeKind == MediaTypeKind.MANGA) {
            entry.progressVolumes.coerceAtLeast(0)
        } else {
            0
        }
        val nextAiring = if (mediaTypeKind == MediaTypeKind.ANIME) {
            media.nextAiringEpisode
        } else {
            null
        }
        return ProviderAnimeEntryEntity(
            provider = AuthProvider.ANILIST,
            mediaTypeKind = mediaTypeKind,
            providerMediaId = media.id,
            providerListEntryId = entry.id,
            idMal = media.idMal,
            titleRomaji = romaji,
            titleEnglish = media.title?.english?.takeIf { it.isNotBlank() },
            titleNative = media.title?.native?.takeIf { it.isNotBlank() },
            coverUrl = media.coverImage?.large,
            totalEpisodes = totalUnits,
            totalVolumes = totalVolumes,
            mediaType = media.format,
            airingStatus = media.status,
            meanScore = media.averageScore?.let { it / 10.0 },
            userStatus = status.status,
            progress = entry.progress.coerceAtLeast(0),
            progressVolumes = progressVolumes,
            scoreRaw = entry.score,
            scoreNormalized10 = normalizedScore,
            isRewatching = status.isRewatching,
            updatedAtEpochSec = entry.updatedAt.coerceAtLeast(0L),
            nextAiringEpisode = nextAiring?.episode?.takeIf { it > 0 },
            nextAiringAtEpochSec = nextAiring?.airingAt?.takeIf { it > 0L },
            startedAtIso = WatchDateRules.fromAniListFuzzyDate(
                year = entry.startedAt?.year,
                month = entry.startedAt?.month,
                day = entry.startedAt?.day,
            ),
            completedAtIso = WatchDateRules.fromAniListFuzzyDate(
                year = entry.completedAt?.year,
                month = entry.completedAt?.month,
                day = entry.completedAt?.day,
            ),
        )
    }

    private fun roundOneDecimal(value: Double): Double =
        (value * 10.0).roundToInt() / 10.0
}
