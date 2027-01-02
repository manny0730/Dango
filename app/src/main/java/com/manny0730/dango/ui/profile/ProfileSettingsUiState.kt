package com.manny0730.dango.ui.profile

import androidx.compose.runtime.Immutable
import com.manny0730.dango.core.preferences.UserPreferences
import com.manny0730.dango.core.security.AuthProvider
import com.manny0730.dango.data.catalog.CatalogMediaItem
import com.manny0730.dango.data.profile.GenreStat
import com.manny0730.dango.data.profile.MediaStatsSnapshot
import com.manny0730.dango.data.profile.MergedProfileStatsBundle
import com.manny0730.dango.data.profile.ProfileLens
import com.manny0730.dango.data.profile.ProviderProfileSnapshot
import com.manny0730.dango.data.profile.SyncHealthSummary
import com.manny0730.dango.data.profile.YearToDateSummary
import java.time.LocalDate

@Immutable
sealed interface ProfileErrorUi {
    @Immutable
    data class RateLimited(
        val provider: AuthProvider,
        val retryAfterSeconds: Int,
    ) : ProfileErrorUi

    @Immutable
    data class AuthExpired(
        val provider: AuthProvider,
    ) : ProfileErrorUi

    @Immutable
    data object Generic : ProfileErrorUi
}

@Immutable
data class ProfileSettingsUiState(
    val activeLens: ProfileLens = ProfileLens.MERGED,
    val canSwitchLens: Boolean = false,
    val isLoadingProfile: Boolean = false,
    val isRefreshing: Boolean = false,
    val isForcingSync: Boolean = false,
    val isClearingCache: Boolean = false,
    val profileError: ProfileErrorUi? = null,
    val malRemoteProfile: ProviderProfileSnapshot? = null,
    val anilistRemoteProfile: ProviderProfileSnapshot? = null,
    val mergedStats: MergedProfileStatsBundle? = null,
    val malLocalAnimeStats: MediaStatsSnapshot = MediaStatsSnapshot(isLocalComputed = true),
    val malLocalMangaStats: MediaStatsSnapshot = MediaStatsSnapshot(isLocalComputed = true),
    val anilistLocalAnimeStats: MediaStatsSnapshot = MediaStatsSnapshot(isLocalComputed = true),
    val anilistLocalMangaStats: MediaStatsSnapshot = MediaStatsSnapshot(isLocalComputed = true),
    val syncHealth: SyncHealthSummary = SyncHealthSummary(),
    val mergedYearToDate: YearToDateSummary = YearToDateSummary(year = LocalDate.now().year),
    val malYearToDate: YearToDateSummary = YearToDateSummary(year = LocalDate.now().year),
    val anilistYearToDate: YearToDateSummary = YearToDateSummary(year = LocalDate.now().year),
    val preferences: UserPreferences = UserPreferences(),
    val coilDiskCacheBytes: Long = 0L,
    val isCacheSizeLoaded: Boolean = false,
) {
    val effectiveAnimeStats: MediaStatsSnapshot
        get() = when (activeLens) {
            ProfileLens.MERGED -> mergedStats?.animeStats ?: MediaStatsSnapshot()
            ProfileLens.MAL -> malRemoteProfile?.animeStats ?: malLocalAnimeStats
            ProfileLens.ANILIST -> anilistRemoteProfile?.animeStats ?: anilistLocalAnimeStats
        }

    val effectiveMangaStats: MediaStatsSnapshot
        get() = when (activeLens) {
            ProfileLens.MERGED -> mergedStats?.mangaStats ?: MediaStatsSnapshot()
            ProfileLens.MAL -> malLocalMangaStats
            ProfileLens.ANILIST -> anilistRemoteProfile?.mangaStats ?: anilistLocalMangaStats
        }

    val effectiveTopGenres: List<GenreStat>
        get() = when (activeLens) {
            ProfileLens.MERGED -> mergedStats?.topGenres.orEmpty()
            ProfileLens.ANILIST -> anilistRemoteProfile?.animeStats?.topGenres
                .orEmpty()
                .ifEmpty { anilistRemoteProfile?.mangaStats?.topGenres.orEmpty() }

            ProfileLens.MAL -> emptyList()
        }

    val effectiveFavouriteAnime: List<CatalogMediaItem>
        get() = when (activeLens) {
            ProfileLens.MERGED, ProfileLens.ANILIST -> anilistRemoteProfile?.favouriteAnime.orEmpty()
            ProfileLens.MAL -> emptyList()
        }

    val effectiveFavouriteManga: List<CatalogMediaItem>
        get() = when (activeLens) {
            ProfileLens.MERGED, ProfileLens.ANILIST -> anilistRemoteProfile?.favouriteManga.orEmpty()
            ProfileLens.MAL -> emptyList()
        }

    val effectiveBannerUrl: String?
        get() = when (activeLens) {
            ProfileLens.MERGED, ProfileLens.ANILIST -> anilistRemoteProfile?.bannerUrl
            ProfileLens.MAL -> null
        }

    val effectiveJoinedEpochSec: Long?
        get() = when (activeLens) {
            ProfileLens.MAL -> malRemoteProfile?.joinedEpochSec
            ProfileLens.ANILIST -> anilistRemoteProfile?.joinedEpochSec
            ProfileLens.MERGED -> listOfNotNull(
                malRemoteProfile?.joinedEpochSec,
                anilistRemoteProfile?.joinedEpochSec,
            ).minOrNull()
        }

    val effectiveYearToDate: YearToDateSummary
        get() = when (activeLens) {
            ProfileLens.MERGED -> mergedYearToDate
            ProfileLens.MAL -> malYearToDate
            ProfileLens.ANILIST -> anilistYearToDate
        }
}

sealed interface ProfileSettingsEffect {
    data class StatusNotice(
        val message: String,
        val isError: Boolean = false,
    ) : ProfileSettingsEffect
}
