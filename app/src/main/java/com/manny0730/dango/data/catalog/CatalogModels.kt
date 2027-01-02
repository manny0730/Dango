package com.manny0730.dango.data.catalog

import androidx.compose.runtime.Immutable
import com.manny0730.dango.core.database.MediaTypeKind
import com.manny0730.dango.core.database.ProviderAnimeEntryEntity
import com.manny0730.dango.core.database.UnifiedWatchStatus
import com.manny0730.dango.core.preferences.TitleLanguagePreference
import com.manny0730.dango.core.preferences.TitleResolver
import com.manny0730.dango.core.security.AuthProvider
import com.manny0730.dango.data.list.ListNormalizer

@Immutable
data class CatalogMediaItem(
    val provider: AuthProvider,
    val mediaTypeKind: MediaTypeKind,
    val providerMediaId: Long,
    val idMal: Long?,
    val titleRomaji: String,
    val titleEnglish: String? = null,
    val titleNative: String? = null,
    val coverUrl: String? = null,
    /** Episodes for [MediaTypeKind.ANIME], chapters for [MediaTypeKind.MANGA]. */
    val totalUnits: Int? = null,
    val totalVolumes: Int? = null,
    val mediaFormat: String? = null,
    val airingStatus: String? = null,
    val meanScore10: Double? = null,
    val season: String? = null,
    val seasonYear: Int? = null,
    val synopsis: String? = null,
    val genres: List<String> = emptyList(),
    val isInUserList: Boolean = false,
    val userListStatus: UnifiedWatchStatus? = null,
    val userProgress: Int? = null,
    val nextAiringEpisode: Int? = null,
    val nextAiringAtEpochSec: Long? = null,
) {
    val primaryTitle: String
        get() = resolveTitle(TitleLanguagePreference.ENGLISH)

    fun resolveTitle(preference: TitleLanguagePreference): String =
        TitleResolver.resolve(
            titleEnglish = titleEnglish,
            titleRomaji = titleRomaji,
            titleNative = titleNative,
            preference = preference,
            fallback = "#$providerMediaId",
        )

    /**
     * Secondary display title shown beneath [primaryTitle] when it differs, so Japanese Romaji
     * vs. localized English titles are immediately distinguishable.
     */
    val alternativeTitle: String?
        get() = resolveAlternativeTitle(TitleLanguagePreference.ENGLISH)

    fun resolveAlternativeTitle(preference: TitleLanguagePreference): String? =
        TitleResolver.resolveAlternative(
            titleEnglish = titleEnglish,
            titleRomaji = titleRomaji,
            titleNative = titleNative,
            preference = preference,
            resolvedPrimary = resolveTitle(preference),
        )
}

@Immutable
data class MediaOverviewDetail(
    val provider: AuthProvider,
    val mediaTypeKind: MediaTypeKind,
    val providerMediaId: Long,
    val idMal: Long? = null,
    val titleRomaji: String,
    val titleEnglish: String? = null,
    val titleNative: String? = null,
    val coverUrl: String? = null,
    val mediaFormat: String? = null,
    val airingStatus: String? = null,
    val season: String? = null,
    val seasonYear: Int? = null,
    /** Episodes for [MediaTypeKind.ANIME], chapters for [MediaTypeKind.MANGA]. */
    val totalUnits: Int? = null,
    val totalVolumes: Int? = null,
    val communityScore10: Double? = null,
    val globalRank: Int? = null,
    val popularity: Int? = null,
    val genres: List<String> = emptyList(),
    /** Studios for [MediaTypeKind.ANIME], authors for [MediaTypeKind.MANGA]. */
    val creators: List<String> = emptyList(),
    val synopsis: String? = null,
    val nextAiringEpisode: Int? = null,
    val nextAiringAtEpochSec: Long? = null,
) {
    val primaryTitle: String
        get() = resolveTitle(TitleLanguagePreference.ENGLISH)

    fun resolveTitle(preference: TitleLanguagePreference): String =
        TitleResolver.resolve(
            titleEnglish = titleEnglish,
            titleRomaji = titleRomaji,
            titleNative = titleNative,
            preference = preference,
            fallback = "#$providerMediaId",
        )

    val alternativeTitle: String?
        get() = resolveAlternativeTitle(TitleLanguagePreference.ENGLISH)

    fun resolveAlternativeTitle(preference: TitleLanguagePreference): String? =
        TitleResolver.resolveAlternative(
            titleEnglish = titleEnglish,
            titleRomaji = titleRomaji,
            titleNative = titleNative,
            preference = preference,
            resolvedPrimary = resolveTitle(preference),
        )
}

sealed interface CatalogSearchResult {
    data class Success(val items: List<CatalogMediaItem>) : CatalogSearchResult
    data object QueryTooShort : CatalogSearchResult
    data class RateLimited(val provider: AuthProvider, val retryAfterSeconds: Int) : CatalogSearchResult
    data class AuthExpired(val provider: AuthProvider) : CatalogSearchResult
    data class NetworkError(val provider: AuthProvider, val message: String) : CatalogSearchResult
}

sealed interface MediaDetailResult {
    data class Success(val detail: MediaOverviewDetail) : MediaDetailResult
    data class NotFound(val provider: AuthProvider) : MediaDetailResult
    data class RateLimited(val provider: AuthProvider, val retryAfterSeconds: Int) : MediaDetailResult
    data class AuthExpired(val provider: AuthProvider) : MediaDetailResult
    data class NetworkError(val provider: AuthProvider, val message: String) : MediaDetailResult
}

enum class DiscoverShelfKind {
    CURRENT_SEASON,
    TRENDING_NOW,
    TOP_10_AIRING,
    TOP_10_UPCOMING,
    JUST_ADDED,
    POPULAR_RELEASING,
    TOP_10_RATED,
    TOP_AIRING,
    POPULAR_MANGA,
    TOP_RANKED,
}

@Immutable
data class DiscoverShelf(
    val kind: DiscoverShelfKind,
    val items: List<CatalogMediaItem>,
    val seasonWindow: MediaSeasonWindow? = null,
    val showRankBadges: Boolean = false,
)

@Immutable
data class DiscoverBrowseFeed(
    val provider: AuthProvider,
    val mediaTypeKind: MediaTypeKind,
    val shelves: List<DiscoverShelf>,
)

sealed interface DiscoverBrowseResult {
    data class Success(val feed: DiscoverBrowseFeed) : DiscoverBrowseResult
    data class RateLimited(val provider: AuthProvider, val retryAfterSeconds: Int) : DiscoverBrowseResult
    data class AuthExpired(val provider: AuthProvider) : DiscoverBrowseResult
    data class NetworkError(val provider: AuthProvider, val message: String) : DiscoverBrowseResult
}

object CatalogDtoMapper {

    fun fromCachedEntry(entry: ProviderAnimeEntryEntity): CatalogMediaItem = CatalogMediaItem(
        provider = entry.provider,
        mediaTypeKind = entry.mediaTypeKind,
        providerMediaId = entry.providerMediaId,
        idMal = entry.idMal,
        titleRomaji = entry.titleRomaji,
        titleEnglish = entry.titleEnglish,
        titleNative = entry.titleNative,
        coverUrl = entry.coverUrl,
        totalUnits = entry.totalEpisodes,
        totalVolumes = entry.totalVolumes,
        mediaFormat = entry.mediaType,
        airingStatus = entry.airingStatus,
        meanScore10 = entry.meanScore,
        season = null,
        seasonYear = null,
        synopsis = null,
        genres = emptyList(),
        isInUserList = true,
        userListStatus = entry.userStatus,
        userProgress = entry.progress,
        nextAiringEpisode = entry.nextAiringEpisode,
        nextAiringAtEpochSec = entry.nextAiringAtEpochSec,
    )

    fun toCatalogMediaItem(detail: MediaOverviewDetail): CatalogMediaItem = CatalogMediaItem(
        provider = detail.provider,
        mediaTypeKind = detail.mediaTypeKind,
        providerMediaId = detail.providerMediaId,
        idMal = detail.idMal,
        titleRomaji = detail.titleRomaji,
        titleEnglish = detail.titleEnglish,
        titleNative = detail.titleNative,
        coverUrl = detail.coverUrl,
        totalUnits = detail.totalUnits,
        totalVolumes = detail.totalVolumes,
        mediaFormat = detail.mediaFormat,
        airingStatus = detail.airingStatus,
        meanScore10 = detail.communityScore10,
        season = detail.season,
        seasonYear = detail.seasonYear,
        synopsis = detail.synopsis,
        genres = detail.genres,
        isInUserList = false,
        userListStatus = null,
        userProgress = null,
        nextAiringEpisode = detail.nextAiringEpisode,
        nextAiringAtEpochSec = detail.nextAiringAtEpochSec,
    )

    fun fromMalAnimeNode(node: MalAnimeCatalogNodeDto): CatalogMediaItem {
        val myStatus = node.myListStatus
        val normalizedStatus = myStatus?.let {
            ListNormalizer.fromMalStatus(
                malStatus = it.status,
                isRewatching = it.isRewatching,
                mediaTypeKind = MediaTypeKind.ANIME,
            ).status
        }
        return CatalogMediaItem(
            provider = AuthProvider.MAL,
            mediaTypeKind = MediaTypeKind.ANIME,
            providerMediaId = node.id,
            idMal = node.id,
            titleRomaji = node.title,
            titleEnglish = node.alternativeTitles?.en?.takeIf { it.isNotBlank() },
            titleNative = node.alternativeTitles?.ja?.takeIf { it.isNotBlank() },
            coverUrl = node.mainPicture?.large ?: node.mainPicture?.medium,
            totalUnits = node.numEpisodes.takeIf { it > 0 },
            totalVolumes = null,
            mediaFormat = node.mediaType,
            airingStatus = node.status,
            meanScore10 = node.mean,
            season = node.startSeason?.season?.takeIf { it.isNotBlank() },
            seasonYear = node.startSeason?.year ?: parseStartYear(node.startDate),
            synopsis = CatalogQuerySanitizer.stripSynopsisHtml(node.synopsis),
            genres = node.genres.mapNotNull { it.name.takeIf(String::isNotBlank) }.distinct(),
            isInUserList = myStatus != null,
            userListStatus = normalizedStatus,
            userProgress = myStatus?.numEpisodesWatched,
        )
    }

    fun fromMalMangaNode(node: MalMangaCatalogNodeDto): CatalogMediaItem {
        val myStatus = node.myListStatus
        val normalizedStatus = myStatus?.let {
            ListNormalizer.fromMalStatus(
                malStatus = it.status,
                isRewatching = it.isRereading,
                mediaTypeKind = MediaTypeKind.MANGA,
            ).status
        }
        return CatalogMediaItem(
            provider = AuthProvider.MAL,
            mediaTypeKind = MediaTypeKind.MANGA,
            providerMediaId = node.id,
            idMal = node.id,
            titleRomaji = node.title,
            titleEnglish = node.alternativeTitles?.en?.takeIf { it.isNotBlank() },
            titleNative = node.alternativeTitles?.ja?.takeIf { it.isNotBlank() },
            coverUrl = node.mainPicture?.large ?: node.mainPicture?.medium,
            totalUnits = node.numChapters.takeIf { it > 0 },
            totalVolumes = node.numVolumes.takeIf { it > 0 },
            mediaFormat = node.mediaType,
            airingStatus = node.status,
            meanScore10 = node.mean,
            season = null,
            seasonYear = parseStartYear(node.startDate),
            synopsis = CatalogQuerySanitizer.stripSynopsisHtml(node.synopsis),
            genres = node.genres.mapNotNull { it.name.takeIf(String::isNotBlank) }.distinct(),
            isInUserList = myStatus != null,
            userListStatus = normalizedStatus,
            userProgress = myStatus?.numChaptersRead,
        )
    }

    /**
     * Filters out incomplete `ID_DESC` stub records (blank titles or missing/placeholder cover art)
     * before [fromAniListMedia] synthesizes fallback `#id` titles.
     */
    fun isValidJustAddedCandidate(media: AniListCatalogMediaDto): Boolean {
        val hasTitle = !media.title?.romaji.isNullOrBlank() ||
            !media.title?.english.isNullOrBlank() ||
            !media.title?.native.isNullOrBlank()
        if (!hasTitle) return false

        val coverUrl = media.coverImage?.extraLarge?.trim()?.takeIf { it.isNotEmpty() }
            ?: media.coverImage?.large?.trim()?.takeIf { it.isNotEmpty() }
            ?: return false

        return !coverUrl.endsWith("/default.jpg", ignoreCase = true)
    }

    fun fromAniListMedia(
        media: AniListCatalogMediaDto,
        mediaTypeKind: MediaTypeKind,
    ): CatalogMediaItem {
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
        val nextAiring = if (mediaTypeKind == MediaTypeKind.ANIME) {
            media.nextAiringEpisode
        } else {
            null
        }
        return CatalogMediaItem(
            provider = AuthProvider.ANILIST,
            mediaTypeKind = mediaTypeKind,
            providerMediaId = media.id,
            idMal = media.idMal,
            titleRomaji = romaji,
            titleEnglish = media.title?.english?.takeIf { it.isNotBlank() },
            titleNative = media.title?.native?.takeIf { it.isNotBlank() },
            coverUrl = media.coverImage?.extraLarge ?: media.coverImage?.large,
            totalUnits = totalUnits,
            totalVolumes = totalVolumes,
            mediaFormat = media.format,
            airingStatus = media.status,
            meanScore10 = (media.averageScore ?: media.meanScore)?.takeIf { it > 0 }?.let { it / 10.0 },
            season = media.season?.takeIf { it.isNotBlank() },
            seasonYear = media.seasonYear ?: media.startDate?.year,
            synopsis = CatalogQuerySanitizer.stripSynopsisHtml(media.description),
            genres = media.genres.mapNotNull { it.takeIf(String::isNotBlank) }.distinct(),
            isInUserList = false,
            userListStatus = null,
            userProgress = null,
            nextAiringEpisode = nextAiring?.episode?.takeIf { it > 0 },
            nextAiringAtEpochSec = nextAiring?.airingAt?.takeIf { it > 0L },
        )
    }

    fun toMalAnimeDetail(node: MalAnimeCatalogNodeDto): MediaOverviewDetail = MediaOverviewDetail(
        provider = AuthProvider.MAL,
        mediaTypeKind = MediaTypeKind.ANIME,
        providerMediaId = node.id,
        idMal = node.id,
        titleRomaji = node.title,
        titleEnglish = node.alternativeTitles?.en?.takeIf { it.isNotBlank() },
        titleNative = node.alternativeTitles?.ja?.takeIf { it.isNotBlank() },
        coverUrl = node.mainPicture?.large ?: node.mainPicture?.medium,
        mediaFormat = node.mediaType,
        airingStatus = node.status,
        season = node.startSeason?.season?.takeIf { it.isNotBlank() },
        seasonYear = node.startSeason?.year ?: parseStartYear(node.startDate),
        totalUnits = node.numEpisodes.takeIf { it > 0 },
        totalVolumes = null,
        communityScore10 = node.mean,
        globalRank = node.rank?.takeIf { it > 0 },
        popularity = node.popularity?.takeIf { it > 0 },
        genres = node.genres.mapNotNull { it.name.takeIf(String::isNotBlank) }.distinct(),
        creators = node.studios.mapNotNull { it.name.takeIf(String::isNotBlank) }.distinct(),
        synopsis = CatalogQuerySanitizer.stripSynopsisHtml(node.synopsis),
        nextAiringEpisode = null,
        nextAiringAtEpochSec = null,
    )

    fun toMalMangaDetail(node: MalMangaCatalogNodeDto): MediaOverviewDetail = MediaOverviewDetail(
        provider = AuthProvider.MAL,
        mediaTypeKind = MediaTypeKind.MANGA,
        providerMediaId = node.id,
        idMal = node.id,
        titleRomaji = node.title,
        titleEnglish = node.alternativeTitles?.en?.takeIf { it.isNotBlank() },
        titleNative = node.alternativeTitles?.ja?.takeIf { it.isNotBlank() },
        coverUrl = node.mainPicture?.large ?: node.mainPicture?.medium,
        mediaFormat = node.mediaType,
        airingStatus = node.status,
        season = null,
        seasonYear = parseStartYear(node.startDate),
        totalUnits = node.numChapters.takeIf { it > 0 },
        totalVolumes = node.numVolumes.takeIf { it > 0 },
        communityScore10 = node.mean,
        globalRank = node.rank?.takeIf { it > 0 },
        popularity = node.popularity?.takeIf { it > 0 },
        genres = node.genres.mapNotNull { it.name.takeIf(String::isNotBlank) }.distinct(),
        creators = node.authors.mapNotNull { it.node?.fullName() }.distinct(),
        synopsis = CatalogQuerySanitizer.stripSynopsisHtml(node.synopsis),
        nextAiringEpisode = null,
        nextAiringAtEpochSec = null,
    )

    fun toAniListDetail(
        media: AniListCatalogMediaDto,
        mediaTypeKind: MediaTypeKind,
    ): MediaOverviewDetail {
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
        val globalRank = media.rankings
            .firstOrNull { it.type.equals("RATED", ignoreCase = true) && it.allTime }
            ?.rank
            ?.takeIf { it > 0 }

        val creators = when (mediaTypeKind) {
            MediaTypeKind.ANIME -> extractAniListStudios(media.studios)
            MediaTypeKind.MANGA -> extractAniListAuthors(media.staff)
        }

        val nextAiring = if (mediaTypeKind == MediaTypeKind.ANIME) {
            media.nextAiringEpisode
        } else {
            null
        }

        return MediaOverviewDetail(
            provider = AuthProvider.ANILIST,
            mediaTypeKind = mediaTypeKind,
            providerMediaId = media.id,
            idMal = media.idMal,
            titleRomaji = romaji,
            titleEnglish = media.title?.english?.takeIf { it.isNotBlank() },
            titleNative = media.title?.native?.takeIf { it.isNotBlank() },
            coverUrl = media.coverImage?.extraLarge ?: media.coverImage?.large,
            mediaFormat = media.format,
            airingStatus = media.status,
            season = media.season?.takeIf { it.isNotBlank() },
            seasonYear = media.seasonYear ?: media.startDate?.year,
            totalUnits = totalUnits,
            totalVolumes = totalVolumes,
            communityScore10 = (media.averageScore ?: media.meanScore)?.takeIf { it > 0 }?.let { it / 10.0 },
            globalRank = globalRank,
            popularity = media.popularity?.takeIf { it > 0 },
            genres = media.genres.mapNotNull { it.takeIf(String::isNotBlank) }.distinct(),
            creators = creators,
            synopsis = CatalogQuerySanitizer.stripSynopsisHtml(media.description),
            nextAiringEpisode = nextAiring?.episode?.takeIf { it > 0 },
            nextAiringAtEpochSec = nextAiring?.airingAt?.takeIf { it > 0L },
        )
    }

    private fun extractAniListStudios(connection: AniListStudioConnectionDto?): List<String> {
        if (connection == null) return emptyList()
        val mainStudios = connection.edges
            .asSequence()
            .filter { it.isMain }
            .mapNotNull { it.node?.name?.trim()?.takeIf(String::isNotEmpty) }
            .distinct()
            .toList()
        if (mainStudios.isNotEmpty()) return mainStudios

        val edgeStudios = connection.edges
            .mapNotNull { it.node?.name?.trim()?.takeIf(String::isNotEmpty) }
            .distinct()
        if (edgeStudios.isNotEmpty()) return edgeStudios

        return connection.nodes
            .mapNotNull { it.name?.trim()?.takeIf(String::isNotEmpty) }
            .distinct()
    }

    private fun extractAniListAuthors(connection: AniListStaffConnectionDto?): List<String> {
        if (connection == null) return emptyList()
        val primaryAuthors = connection.edges
            .asSequence()
            .filter { edge ->
                val role = edge.role?.lowercase().orEmpty()
                role.contains("story") || role.contains("art") || role.contains("original creator")
            }
            .mapNotNull { it.node?.name?.full?.trim()?.takeIf(String::isNotEmpty) }
            .distinct()
            .take(4)
            .toList()
        if (primaryAuthors.isNotEmpty()) return primaryAuthors

        return connection.edges
            .mapNotNull { it.node?.name?.full?.trim()?.takeIf(String::isNotEmpty) }
            .distinct()
            .take(4)
    }

    private fun parseStartYear(rawDate: String?): Int? {
        if (rawDate.isNullOrBlank() || rawDate.length < 4) return null
        return rawDate.substring(0, 4).toIntOrNull()?.takeIf { it in 1900..2100 }
    }
}
