package com.manny0730.dango.data.profile

import com.manny0730.dango.core.database.MediaTypeKind
import com.manny0730.dango.core.database.ProviderAnimeEntryEntity
import com.manny0730.dango.core.database.UnifiedWatchStatus
import com.manny0730.dango.core.security.AuthProvider
import com.manny0730.dango.data.list.ReconciledWatchlistItem
import com.manny0730.dango.data.list.SyncMismatchDetector
import com.manny0730.dango.data.list.WatchDateRules

/**
 * Pure-Kotlin profile statistics aggregator covering:
 * - Deduplicated Merged Mode stats over [ReconciledWatchlistItem] lists (linked MAL+AL entries
 *   and split-cour chains are never double-counted).
 * - Local Room MAL Manga statistics (since MAL v2 `/users/@me` omits `manga_statistics`).
 * - Sync Health (active cross-provider mismatches + queued offline mutations).
 * - Current calendar year ("YYYY So Far") activity coalesced across linked provider dates.
 */
object ProfileStatsAggregator {

    private const val DEFAULT_EPISODE_MINUTES = 24.0
    private const val MINUTES_PER_DAY = 1440.0

    fun computeLocalMediaStats(
        entries: List<ProviderAnimeEntryEntity>,
        provider: AuthProvider,
        mediaTypeKind: MediaTypeKind,
    ): MediaStatsSnapshot {
        val scoped = entries.filter {
            it.provider == provider && it.mediaTypeKind == mediaTypeKind
        }
        return computeFromLocalEntities(scoped, mediaTypeKind)
    }

    fun aggregateMergedProfileStats(
        mergedAnime: List<ReconciledWatchlistItem>,
        mergedManga: List<ReconciledWatchlistItem>,
        malRemote: ProviderProfileSnapshot?,
        anilistRemote: ProviderProfileSnapshot?,
    ): MergedProfileStatsBundle {
        val animeDist = distributionFromReconciled(mergedAnime)
        val totalEpisodes = mergedAnime.sumOf { it.effectiveProgress.coerceAtLeast(0) }
        val animeMeanScore = meanScoreFromReconciled(mergedAnime)
        val watchDays = computeDeduplicatedWatchDays(
            mergedAnime = mergedAnime,
            totalDeduplicatedEpisodes = totalEpisodes,
            malRemote = malRemote,
            anilistRemote = anilistRemote,
        )

        val mangaDist = distributionFromReconciled(mergedManga)
        val totalChapters = mergedManga.sumOf { it.effectiveProgress.coerceAtLeast(0) }
        val totalVolumes = mergedManga.sumOf { it.effectiveProgressVolumes.coerceAtLeast(0) }
        val mangaMeanScore = meanScoreFromReconciled(mergedManga)

        val topAnimeGenres = anilistRemote?.animeStats?.topGenres.orEmpty()
        val topMangaGenres = anilistRemote?.mangaStats?.topGenres.orEmpty()

        return MergedProfileStatsBundle(
            animeStats = MediaStatsSnapshot(
                totalCount = mergedAnime.size,
                statusDistribution = animeDist,
                unitsCompleted = totalEpisodes,
                volumesRead = 0,
                daysWatched = watchDays,
                meanScore10 = animeMeanScore,
                rewatchedCount = malRemote?.animeStats?.rewatchedCount ?: 0,
                topGenres = topAnimeGenres,
                isLocalComputed = false,
            ),
            mangaStats = MediaStatsSnapshot(
                totalCount = mergedManga.size,
                statusDistribution = mangaDist,
                unitsCompleted = totalChapters,
                volumesRead = totalVolumes,
                daysWatched = null,
                meanScore10 = mangaMeanScore,
                rewatchedCount = 0,
                topGenres = topMangaGenres,
                isLocalComputed = false,
            ),
            topGenres = topAnimeGenres.ifEmpty { topMangaGenres },
            favouriteAnime = anilistRemote?.favouriteAnime.orEmpty(),
            favouriteManga = anilistRemote?.favouriteManga.orEmpty(),
        )
    }

    fun computeSyncHealth(
        mergedAnime: List<ReconciledWatchlistItem>,
        mergedManga: List<ReconciledWatchlistItem>,
        pendingMutationCount: Int,
    ): SyncHealthSummary {
        val mismatches = SyncMismatchDetector.detectMismatches(
            mergedAnime = mergedAnime,
            mergedManga = mergedManga,
        )
        return SyncHealthSummary(
            mismatchCount = mismatches.size,
            pendingMutationCount = pendingMutationCount.coerceAtLeast(0),
        )
    }

    /**
     * Computes unique titles started and completed in [year] from reconciled items.
     * Coalesces `startedAtIso` and `completedAtIso` across both MAL and AniList parts of every
     * linked item so a title is counted once even when only one platform holds the date.
     */
    fun computeYearToDate(
        animeItems: List<ReconciledWatchlistItem>,
        mangaItems: List<ReconciledWatchlistItem>,
        year: Int,
    ): YearToDateSummary {
        val entries = YearActivityExtractor.extract(
            animeItems = animeItems,
            mangaItems = mangaItems,
            year = year,
        )
        return YearActivityExtractor.summarize(entries = entries, year = year)
    }

    fun computeYearToDateFromEntities(
        entries: List<ProviderAnimeEntryEntity>,
        provider: AuthProvider,
        year: Int,
    ): YearToDateSummary {
        var animeStarted = 0
        var animeCompleted = 0
        var mangaStarted = 0
        var mangaCompleted = 0

        for (entry in entries) {
            if (entry.provider != provider) continue
            val startedInYear = WatchDateRules.parseIsoDate(entry.startedAtIso)?.year == year
            val completedInYear = WatchDateRules.parseIsoDate(entry.completedAtIso)?.year == year
            when (entry.mediaTypeKind) {
                MediaTypeKind.ANIME -> {
                    if (startedInYear) animeStarted++
                    if (completedInYear) animeCompleted++
                }

                MediaTypeKind.MANGA -> {
                    if (startedInYear) mangaStarted++
                    if (completedInYear) mangaCompleted++
                }
            }
        }
        return YearToDateSummary(
            year = year,
            animeStarted = animeStarted,
            animeCompleted = animeCompleted,
            mangaStarted = mangaStarted,
            mangaCompleted = mangaCompleted,
        )
    }

    private fun computeDeduplicatedWatchDays(
        mergedAnime: List<ReconciledWatchlistItem>,
        totalDeduplicatedEpisodes: Int,
        malRemote: ProviderProfileSnapshot?,
        anilistRemote: ProviderProfileSnapshot?,
    ): Double {
        val alDays = anilistRemote?.animeStats?.daysWatched
        val malStats = malRemote?.animeStats
        val malDays = malStats?.daysWatched
        val defaultDaysPerEp = DEFAULT_EPISODE_MINUTES / MINUTES_PER_DAY

        return when {
            alDays != null -> {
                val malOnlyEpisodes = mergedAnime
                    .asSequence()
                    .filter { it.singleSourceProvider == AuthProvider.MAL }
                    .sumOf { it.effectiveProgress.coerceAtLeast(0) }
                val malDaysPerEp = if (malDays != null && malStats.unitsCompleted > 0 && malDays > 0.0) {
                    (malDays / malStats.unitsCompleted.toDouble()).coerceIn(0.002, 0.15)
                } else {
                    defaultDaysPerEp
                }
                (alDays + (malOnlyEpisodes * malDaysPerEp)).coerceAtLeast(0.0)
            }

            malDays != null -> {
                val alOnlyEpisodes = mergedAnime
                    .asSequence()
                    .filter { it.singleSourceProvider == AuthProvider.ANILIST }
                    .sumOf { it.effectiveProgress.coerceAtLeast(0) }
                (malDays + (alOnlyEpisodes * defaultDaysPerEp)).coerceAtLeast(0.0)
            }

            else -> totalDeduplicatedEpisodes * defaultDaysPerEp
        }
    }

    private fun computeFromLocalEntities(
        entries: List<ProviderAnimeEntryEntity>,
        mediaTypeKind: MediaTypeKind,
    ): MediaStatsSnapshot {
        var watching = 0
        var completed = 0
        var onHold = 0
        var planToWatch = 0
        var dropped = 0
        var units = 0
        var volumes = 0
        var scoreSum = 0.0
        var ratedCount = 0

        for (entry in entries) {
            when (entry.userStatus) {
                UnifiedWatchStatus.WATCHING -> watching++
                UnifiedWatchStatus.COMPLETED -> completed++
                UnifiedWatchStatus.ON_HOLD -> onHold++
                UnifiedWatchStatus.PLAN_TO_WATCH -> planToWatch++
                UnifiedWatchStatus.DROPPED -> dropped++
            }
            units += entry.progress.coerceAtLeast(0)
            if (mediaTypeKind == MediaTypeKind.MANGA) {
                volumes += entry.progressVolumes.coerceAtLeast(0)
            }
            if (entry.scoreNormalized10 > 0.0) {
                scoreSum += entry.scoreNormalized10
                ratedCount++
            }
        }

        val daysWatched = if (mediaTypeKind == MediaTypeKind.ANIME) {
            units * (DEFAULT_EPISODE_MINUTES / MINUTES_PER_DAY)
        } else {
            null
        }

        return MediaStatsSnapshot(
            totalCount = entries.size,
            statusDistribution = StatusDistribution(
                watching = watching,
                completed = completed,
                onHold = onHold,
                planToWatch = planToWatch,
                dropped = dropped,
            ),
            unitsCompleted = units,
            volumesRead = volumes,
            daysWatched = daysWatched,
            meanScore10 = if (ratedCount > 0) scoreSum / ratedCount else 0.0,
            rewatchedCount = 0,
            topGenres = emptyList(),
            isLocalComputed = true,
        )
    }

    private fun distributionFromReconciled(items: List<ReconciledWatchlistItem>): StatusDistribution {
        var watching = 0
        var completed = 0
        var onHold = 0
        var planToWatch = 0
        var dropped = 0
        for (item in items) {
            when (item.effectiveStatus) {
                UnifiedWatchStatus.WATCHING -> watching++
                UnifiedWatchStatus.COMPLETED -> completed++
                UnifiedWatchStatus.ON_HOLD -> onHold++
                UnifiedWatchStatus.PLAN_TO_WATCH -> planToWatch++
                UnifiedWatchStatus.DROPPED -> dropped++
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

    private fun meanScoreFromReconciled(items: List<ReconciledWatchlistItem>): Double {
        var sum = 0.0
        var count = 0
        for (item in items) {
            if (item.effectiveScoreNormalized10 > 0.0) {
                sum += item.effectiveScoreNormalized10
                count++
            }
        }
        return if (count > 0) sum / count else 0.0
    }
}
