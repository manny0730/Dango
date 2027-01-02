package com.manny0730.dango.data.list

import com.manny0730.dango.core.database.MediaLinkMapEntity
import com.manny0730.dango.core.database.MediaTypeKind
import com.manny0730.dango.core.database.PendingMutationEntity
import com.manny0730.dango.core.database.ProviderAnimeEntryEntity
import com.manny0730.dango.core.database.UnifiedWatchStatus
import com.manny0730.dango.core.preferences.TitleLanguagePreference
import com.manny0730.dango.core.security.AuthProvider

object WatchlistReconciler {

    fun reconcile(
        mode: WatchlistMode,
        entries: List<ProviderAnimeEntryEntity>,
        linkMaps: List<MediaLinkMapEntity>,
        pendingMutations: List<PendingMutationEntity>,
        mediaTypeKind: MediaTypeKind = MediaTypeKind.ANIME,
        titleLanguage: TitleLanguagePreference = TitleLanguagePreference.ENGLISH,
    ): List<ReconciledWatchlistItem> {
        val scopedEntries = entries.filter { it.mediaTypeKind == mediaTypeKind }
        val scopedLinks = linkMaps.filter { it.mediaTypeKind == mediaTypeKind }
        val pendingKeys = pendingMutations
            .asSequence()
            .filter { it.mediaTypeKind == mediaTypeKind }
            .mapTo(HashSet()) { it.provider to it.providerMediaId }

        return when (mode) {
            WatchlistMode.MAL_ONLY -> reconcileSingleProvider(
                provider = AuthProvider.MAL,
                mediaTypeKind = mediaTypeKind,
                entries = scopedEntries,
                pendingKeys = pendingKeys,
                titleLanguage = titleLanguage,
            )

            WatchlistMode.ANILIST_ONLY -> reconcileSingleProvider(
                provider = AuthProvider.ANILIST,
                mediaTypeKind = mediaTypeKind,
                entries = scopedEntries,
                pendingKeys = pendingKeys,
                titleLanguage = titleLanguage,
            )

            WatchlistMode.MERGED -> reconcileMerged(
                mediaTypeKind = mediaTypeKind,
                entries = scopedEntries,
                linkMaps = scopedLinks,
                pendingKeys = pendingKeys,
                titleLanguage = titleLanguage,
            )
        }
    }

    private fun reconcileSingleProvider(
        provider: AuthProvider,
        mediaTypeKind: MediaTypeKind,
        entries: List<ProviderAnimeEntryEntity>,
        pendingKeys: Set<Pair<AuthProvider, Long>>,
        titleLanguage: TitleLanguagePreference,
    ): List<ReconciledWatchlistItem> = entries
        .asSequence()
        .filter { it.provider == provider }
        .map { entry ->
            val part = LinkedProviderPart(entry = entry)
            ReconciledWatchlistItem(
                groupId = "single:${mediaTypeKind.name}:${provider.name}:${entry.providerMediaId}",
                mediaTypeKind = mediaTypeKind,
                displayTitle = entry.resolveTitle(titleLanguage),
                searchTitles = collectSearchTitles(listOf(part)),
                coverUrl = entry.coverUrl,
                mediaFormat = entry.mediaType,
                effectiveStatus = entry.userStatus,
                effectiveProgress = entry.progress,
                effectiveTotalEpisodes = entry.totalEpisodes,
                effectiveProgressVolumes = entry.progressVolumes,
                effectiveTotalVolumes = entry.totalVolumes,
                effectiveScoreNormalized10 = entry.scoreNormalized10,
                effectiveIsRewatching = entry.isRewatching,
                effectiveStartedAtIso = entry.startedAtIso,
                effectiveCompletedAtIso = entry.completedAtIso,
                updatedAtEpochSec = entry.updatedAtEpochSec,
                nextAiringEpisode = entry.nextAiringEpisode,
                nextAiringAtEpochSec = entry.nextAiringAtEpochSec,
                primaryDisplayProvider = provider,
                malParts = if (provider == AuthProvider.MAL) listOf(part) else emptyList(),
                anilistParts = if (provider == AuthProvider.ANILIST) listOf(part) else emptyList(),
                mismatch = null,
                isManualOverride = false,
                isExplicitlyUnlinked = false,
                hasPendingSync = (provider to entry.providerMediaId) in pendingKeys,
                singleSourceProvider = null,
            )
        }
        .sortedWith(WATCHLIST_COMPARATOR)
        .toList()

    private fun reconcileMerged(
        mediaTypeKind: MediaTypeKind,
        entries: List<ProviderAnimeEntryEntity>,
        linkMaps: List<MediaLinkMapEntity>,
        pendingKeys: Set<Pair<AuthProvider, Long>>,
        titleLanguage: TitleLanguagePreference,
    ): List<ReconciledWatchlistItem> {
        val entriesByKey = entries.associateBy { it.provider to it.providerMediaId }
        val consumedKeys = HashSet<Pair<AuthProvider, Long>>()
        val result = ArrayList<ReconciledWatchlistItem>(entries.size)

        // 1. Honor persisted manual overrides first (split-cour chains & explicit unlinks).
        val manualGroups = linkMaps
            .filter { it.isManualOverride }
            .groupBy { it.mergeGroupId }

        for ((groupId, rows) in manualGroups) {
            val malParts = rows
                .filter { it.provider == AuthProvider.MAL }
                .sortedBy { it.sequenceOrder }
                .mapNotNull { row ->
                    val entry = entriesByKey[AuthProvider.MAL to row.providerMediaId] ?: return@mapNotNull null
                    LinkedProviderPart(
                        entry = entry,
                        sequenceOrder = row.sequenceOrder,
                        episodeOffset = row.episodeOffset,
                        episodeSpan = row.episodeSpan.takeIf { it > 0 } ?: (entry.totalEpisodes ?: 0),
                    )
                }
            val anilistParts = rows
                .filter { it.provider == AuthProvider.ANILIST }
                .sortedBy { it.sequenceOrder }
                .mapNotNull { row ->
                    val entry = entriesByKey[AuthProvider.ANILIST to row.providerMediaId] ?: return@mapNotNull null
                    LinkedProviderPart(
                        entry = entry,
                        sequenceOrder = row.sequenceOrder,
                        episodeOffset = row.episodeOffset,
                        episodeSpan = row.episodeSpan.takeIf { it > 0 } ?: (entry.totalEpisodes ?: 0),
                    )
                }

            if (malParts.isEmpty() && anilistParts.isEmpty()) continue

            malParts.forEach { consumedKeys.add(AuthProvider.MAL to it.entry.providerMediaId) }
            anilistParts.forEach { consumedKeys.add(AuthProvider.ANILIST to it.entry.providerMediaId) }

            val preferredProvider = rows.firstNotNullOfOrNull { it.primaryDisplayProvider }
            val isExplicitlyUnlinked = groupId.startsWith(UNLINKED_GROUP_PREFIX)
            result.add(
                buildMergedItem(
                    groupId = groupId,
                    mediaTypeKind = mediaTypeKind,
                    malParts = malParts,
                    anilistParts = anilistParts,
                    preferredDisplayProvider = preferredProvider,
                    isManualOverride = true,
                    isExplicitlyUnlinked = isExplicitlyUnlinked,
                    pendingKeys = pendingKeys,
                    titleLanguage = titleLanguage,
                ),
            )
        }

        // 2. Auto-match remaining MAL and AniList entries sharing `idMal`.
        val remainingMal = entries
            .filter { it.provider == AuthProvider.MAL && (AuthProvider.MAL to it.providerMediaId) !in consumedKeys }
            .associateBy { it.providerMediaId }

        val remainingAniList = entries
            .filter { it.provider == AuthProvider.ANILIST && (AuthProvider.ANILIST to it.providerMediaId) !in consumedKeys }
            .sortedBy { it.providerMediaId }

        val matchedMalIds = HashSet<Long>()
        for (alEntry in remainingAniList) {
            val malId = alEntry.idMal
            val malEntry = if (malId != null && malId !in matchedMalIds) remainingMal[malId] else null
            if (malId != null && malEntry != null) {
                matchedMalIds.add(malId)
                result.add(
                    buildMergedItem(
                        groupId = "auto:${mediaTypeKind.name}:mal:$malId",
                        mediaTypeKind = mediaTypeKind,
                        malParts = listOf(LinkedProviderPart(entry = malEntry)),
                        anilistParts = listOf(LinkedProviderPart(entry = alEntry)),
                        preferredDisplayProvider = null,
                        isManualOverride = false,
                        isExplicitlyUnlinked = false,
                        pendingKeys = pendingKeys,
                        titleLanguage = titleLanguage,
                    ),
                )
            } else {
                result.add(
                    buildMergedItem(
                        groupId = "single:${mediaTypeKind.name}:${AuthProvider.ANILIST.name}:${alEntry.providerMediaId}",
                        mediaTypeKind = mediaTypeKind,
                        malParts = emptyList(),
                        anilistParts = listOf(LinkedProviderPart(entry = alEntry)),
                        preferredDisplayProvider = AuthProvider.ANILIST,
                        isManualOverride = false,
                        isExplicitlyUnlinked = false,
                        pendingKeys = pendingKeys,
                        titleLanguage = titleLanguage,
                    ),
                )
            }
        }

        // 3. Emit remaining MAL-only entries seamlessly with a quiet single-source label.
        for ((malId, malEntry) in remainingMal) {
            if (malId in matchedMalIds) continue
            result.add(
                buildMergedItem(
                    groupId = "single:${mediaTypeKind.name}:${AuthProvider.MAL.name}:$malId",
                    mediaTypeKind = mediaTypeKind,
                    malParts = listOf(LinkedProviderPart(entry = malEntry)),
                    anilistParts = emptyList(),
                    preferredDisplayProvider = AuthProvider.MAL,
                    isManualOverride = false,
                    isExplicitlyUnlinked = false,
                    pendingKeys = pendingKeys,
                    titleLanguage = titleLanguage,
                ),
            )
        }

        return result.sortedWith(WATCHLIST_COMPARATOR)
    }

    private fun buildMergedItem(
        groupId: String,
        mediaTypeKind: MediaTypeKind,
        malParts: List<LinkedProviderPart>,
        anilistParts: List<LinkedProviderPart>,
        preferredDisplayProvider: AuthProvider?,
        isManualOverride: Boolean,
        isExplicitlyUnlinked: Boolean,
        pendingKeys: Set<Pair<AuthProvider, Long>>,
        titleLanguage: TitleLanguagePreference,
    ): ReconciledWatchlistItem {
        val malSummary = if (malParts.isNotEmpty()) summarizeChain(malParts, titleLanguage) else null
        val alSummary = if (anilistParts.isNotEmpty()) summarizeChain(anilistParts, titleLanguage) else null

        val primaryProvider = when {
            preferredDisplayProvider == AuthProvider.MAL && malSummary != null -> AuthProvider.MAL
            preferredDisplayProvider == AuthProvider.ANILIST && alSummary != null -> AuthProvider.ANILIST
            alSummary != null && malSummary != null -> {
                // Default to whichever side is a single unified entry if the other is chained,
                // otherwise prefer whichever side was updated most recently (tie-break AniList).
                when {
                    anilistParts.size == 1 && malParts.size > 1 -> AuthProvider.ANILIST
                    malParts.size == 1 && anilistParts.size > 1 -> AuthProvider.MAL
                    malSummary.updatedAtEpochSec > alSummary.updatedAtEpochSec -> AuthProvider.MAL
                    else -> AuthProvider.ANILIST
                }
            }

            malSummary != null -> AuthProvider.MAL
            else -> AuthProvider.ANILIST
        }

        val primarySummary = if (primaryProvider == AuthProvider.MAL) {
            malSummary!!
        } else {
            alSummary!!
        }
        val secondarySummary = if (primaryProvider == AuthProvider.MAL) alSummary else malSummary

        val mismatch = if (malSummary != null && alSummary != null) {
            SyncMismatchDetector.computeMismatchInfo(
                malTotalEpisodes = malSummary.totalEpisodes,
                anilistTotalEpisodes = alSummary.totalEpisodes,
                malProgress = malSummary.progress,
                anilistProgress = alSummary.progress,
                malStatus = malSummary.status,
                anilistStatus = alSummary.status,
                malIsRewatching = malSummary.isRewatching,
                anilistIsRewatching = alSummary.isRewatching,
            )
        } else {
            null
        }

        val hasPendingSync = malParts.any { (AuthProvider.MAL to it.entry.providerMediaId) in pendingKeys } ||
            anilistParts.any { (AuthProvider.ANILIST to it.entry.providerMediaId) in pendingKeys }

        val singleSource = when {
            malParts.isNotEmpty() && anilistParts.isEmpty() -> AuthProvider.MAL
            anilistParts.isNotEmpty() && malParts.isEmpty() -> AuthProvider.ANILIST
            else -> null
        }

        val effectiveScore = primarySummary.scoreNormalized10
            .takeIf { it > 0.0 }
            ?: secondarySummary?.scoreNormalized10
            ?: 0.0

        val displayTitle = primarySummary.title.ifBlank { secondarySummary?.title.orEmpty() }
        val coverUrl = primarySummary.coverUrl ?: secondarySummary?.coverUrl
        val mediaFormat = primarySummary.mediaFormat ?: secondarySummary?.mediaFormat
        val effectiveTotalVolumes = primarySummary.totalVolumes ?: secondarySummary?.totalVolumes
        val effectiveProgressVolumes = primarySummary.progressVolumes
            .takeIf { it > 0 }
            ?: secondarySummary?.progressVolumes
            ?: 0

        // Airing countdown metadata comes from AniList; keep it visible even when MAL is primary.
        val airingSource = alSummary?.takeIf {
            it.nextAiringEpisode != null && it.nextAiringAtEpochSec != null
        } ?: primarySummary

        return ReconciledWatchlistItem(
            groupId = groupId,
            mediaTypeKind = mediaTypeKind,
            displayTitle = displayTitle,
            searchTitles = collectSearchTitles(malParts + anilistParts),
            coverUrl = coverUrl,
            mediaFormat = mediaFormat,
            effectiveStatus = primarySummary.status,
            effectiveProgress = primarySummary.progress,
            effectiveTotalEpisodes = primarySummary.totalEpisodes ?: secondarySummary?.totalEpisodes,
            effectiveProgressVolumes = effectiveProgressVolumes,
            effectiveTotalVolumes = effectiveTotalVolumes,
            effectiveScoreNormalized10 = effectiveScore,
            effectiveIsRewatching = primarySummary.isRewatching,
            effectiveStartedAtIso = primarySummary.startedAtIso ?: secondarySummary?.startedAtIso,
            effectiveCompletedAtIso = primarySummary.completedAtIso ?: secondarySummary?.completedAtIso,
            updatedAtEpochSec = maxOf(
                malSummary?.updatedAtEpochSec ?: 0L,
                alSummary?.updatedAtEpochSec ?: 0L,
            ),
            nextAiringEpisode = airingSource.nextAiringEpisode,
            nextAiringAtEpochSec = airingSource.nextAiringAtEpochSec,
            primaryDisplayProvider = primaryProvider,
            malParts = malParts,
            anilistParts = anilistParts,
            mismatch = mismatch,
            isManualOverride = isManualOverride,
            isExplicitlyUnlinked = isExplicitlyUnlinked,
            hasPendingSync = hasPendingSync,
            singleSourceProvider = singleSource,
        )
    }

    private data class ChainSummary(
        val title: String,
        val coverUrl: String?,
        val mediaFormat: String?,
        val status: UnifiedWatchStatus,
        val progress: Int,
        val totalEpisodes: Int?,
        val progressVolumes: Int,
        val totalVolumes: Int?,
        val scoreNormalized10: Double,
        val isRewatching: Boolean,
        val startedAtIso: String?,
        val completedAtIso: String?,
        val updatedAtEpochSec: Long,
        val nextAiringEpisode: Int?,
        val nextAiringAtEpochSec: Long?,
    )

    private fun summarizeChain(
        parts: List<LinkedProviderPart>,
        titleLanguage: TitleLanguagePreference,
    ): ChainSummary {
        val ordered = parts.sortedBy { it.sequenceOrder }
        val first = ordered.first().entry
        if (ordered.size == 1) {
            return ChainSummary(
                title = first.resolveTitle(titleLanguage),
                coverUrl = first.coverUrl,
                mediaFormat = first.mediaType,
                status = first.userStatus,
                progress = first.progress,
                totalEpisodes = first.totalEpisodes,
                progressVolumes = first.progressVolumes,
                totalVolumes = first.totalVolumes,
                scoreNormalized10 = first.scoreNormalized10,
                isRewatching = first.isRewatching,
                startedAtIso = first.startedAtIso,
                completedAtIso = first.completedAtIso,
                updatedAtEpochSec = first.updatedAtEpochSec,
                nextAiringEpisode = first.nextAiringEpisode,
                nextAiringAtEpochSec = first.nextAiringAtEpochSec,
            )
        }

        val allKnownEpisodes = ordered.all { part ->
            (part.episodeSpan.takeIf { it > 0 } ?: part.entry.totalEpisodes) != null
        }
        val totalEpisodes = if (allKnownEpisodes) {
            ordered.sumOf { part ->
                part.episodeSpan.takeIf { it > 0 } ?: (part.entry.totalEpisodes ?: 0)
            }
        } else {
            null
        }

        val cumulativeProgress = ordered.sumOf { part ->
            val cap = part.episodeSpan.takeIf { it > 0 } ?: part.entry.totalEpisodes
            if (cap != null) part.entry.progress.coerceIn(0, cap) else part.entry.progress.coerceAtLeast(0)
        }

        val allKnownVolumes = ordered.all { it.entry.totalVolumes != null }
        val totalVolumes = if (allKnownVolumes) {
            ordered.sumOf { it.entry.totalVolumes ?: 0 }.takeIf { it > 0 }
        } else {
            null
        }
        val cumulativeVolumes = ordered.sumOf { it.entry.progressVolumes.coerceAtLeast(0) }

        val statuses = ordered.map { it.entry.userStatus }
        val effectiveStatus = when {
            statuses.all { it == UnifiedWatchStatus.COMPLETED } -> UnifiedWatchStatus.COMPLETED
            statuses.any { it == UnifiedWatchStatus.WATCHING } -> UnifiedWatchStatus.WATCHING
            statuses.any { it == UnifiedWatchStatus.ON_HOLD } -> UnifiedWatchStatus.ON_HOLD
            statuses.any { it == UnifiedWatchStatus.DROPPED } -> UnifiedWatchStatus.DROPPED
            statuses.any { it == UnifiedWatchStatus.COMPLETED } -> UnifiedWatchStatus.WATCHING
            else -> UnifiedWatchStatus.PLAN_TO_WATCH
        }

        val isRewatching = ordered.any { it.entry.isRewatching }
        val ratedScores = ordered.map { it.entry.scoreNormalized10 }.filter { it > 0.0 }
        val effectiveScore = ratedScores.lastOrNull() ?: 0.0
        val latestUpdated = ordered.maxOf { it.entry.updatedAtEpochSec }

        val airingPart = ordered.lastOrNull {
            it.entry.nextAiringEpisode != null && it.entry.nextAiringAtEpochSec != null
        }
        val nextAiringAbsoluteEpisode = airingPart?.let { part ->
            val ep = part.entry.nextAiringEpisode ?: return@let null
            part.episodeOffset + ep
        }

        return ChainSummary(
            title = first.resolveTitle(titleLanguage),
            coverUrl = first.coverUrl ?: ordered.firstNotNullOfOrNull { it.entry.coverUrl },
            mediaFormat = first.mediaType ?: ordered.firstNotNullOfOrNull { it.entry.mediaType },
            status = effectiveStatus,
            progress = cumulativeProgress,
            totalEpisodes = totalEpisodes,
            progressVolumes = cumulativeVolumes,
            totalVolumes = totalVolumes,
            scoreNormalized10 = effectiveScore,
            isRewatching = isRewatching,
            startedAtIso = ordered.firstNotNullOfOrNull { it.entry.startedAtIso },
            completedAtIso = ordered.lastOrNull { it.entry.completedAtIso != null }?.entry?.completedAtIso,
            updatedAtEpochSec = latestUpdated,
            nextAiringEpisode = nextAiringAbsoluteEpisode,
            nextAiringAtEpochSec = airingPart?.entry?.nextAiringAtEpochSec,
        )
    }

    private fun collectSearchTitles(parts: List<LinkedProviderPart>): List<String> {
        val titles = LinkedHashSet<String>()
        for (part in parts) {
            val entry = part.entry
            if (entry.titleRomaji.isNotBlank()) titles.add(entry.titleRomaji)
            entry.titleEnglish?.takeIf { it.isNotBlank() }?.let(titles::add)
            entry.titleNative?.takeIf { it.isNotBlank() }?.let(titles::add)
        }
        return titles.toList()
    }

    const val UNLINKED_GROUP_PREFIX = "unlinked:"

    private val WATCHLIST_COMPARATOR = compareByDescending<ReconciledWatchlistItem> { it.updatedAtEpochSec }
        .thenBy { it.displayTitle.lowercase() }
        .thenBy { it.groupId }
}
