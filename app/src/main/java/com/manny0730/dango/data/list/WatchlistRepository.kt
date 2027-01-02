package com.manny0730.dango.data.list

import com.manny0730.dango.core.database.DatePatchMode
import com.manny0730.dango.core.database.MediaLinkMapEntity
import com.manny0730.dango.core.database.MediaTypeKind
import com.manny0730.dango.core.database.PendingMutationEntity
import com.manny0730.dango.core.database.PendingMutationPayload
import com.manny0730.dango.core.database.ProviderAnimeEntryEntity
import com.manny0730.dango.core.database.UnifiedWatchStatus
import com.manny0730.dango.core.database.WatchlistDao
import com.manny0730.dango.core.network.NetworkFactory
import com.manny0730.dango.core.network.RateLimitException
import com.manny0730.dango.core.preferences.InMemoryUserPreferencesStore
import com.manny0730.dango.core.preferences.UserPreferencesStore
import com.manny0730.dango.core.security.AuthProvider
import com.manny0730.dango.core.security.SessionStore
import com.manny0730.dango.data.auth.AuthRepository
import com.manny0730.dango.data.auth.MissingMalSessionException
import com.manny0730.dango.data.catalog.CatalogMediaItem
import java.io.IOException
import java.time.Clock
import java.time.LocalDate
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import retrofit2.HttpException

class WatchlistRepository(
    private val watchlistDao: WatchlistDao,
    private val sessionStore: SessionStore,
    private val authRepository: AuthRepository,
    private val malListApi: MalListApi,
    private val aniListListApi: AniListListApi,
    private val userPreferencesStore: UserPreferencesStore = InMemoryUserPreferencesStore(),
    private val json: Json = NetworkFactory.sharedJson,
    private val clock: Clock = Clock.systemDefaultZone(),
    private val clockMillis: () -> Long = { clock.millis() },
    private val todayIsoProvider: () -> String = { LocalDate.now(clock).toString() },
    private val onAnimeWatchlistChanged: suspend () -> Unit = {},
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val computeDispatcher: CoroutineDispatcher = Dispatchers.Default,
) {
    fun observeWatchlist(
        mode: WatchlistMode,
        mediaTypeKind: MediaTypeKind = MediaTypeKind.ANIME,
    ): Flow<List<ReconciledWatchlistItem>> =
        combine(
            watchlistDao.observeEntriesByMediaType(mediaTypeKind),
            watchlistDao.observeLinkMapsByMediaType(mediaTypeKind),
            watchlistDao.observePendingMutationsByMediaType(mediaTypeKind),
            userPreferencesStore.preferences.map { it.titleLanguage }.distinctUntilChanged(),
        ) { entries, links, pending, titleLanguage ->
            WatchlistReconciler.reconcile(
                mode = mode,
                entries = entries,
                linkMaps = links,
                pendingMutations = pending,
                mediaTypeKind = mediaTypeKind,
                titleLanguage = titleLanguage,
            )
        }.flowOn(computeDispatcher)

    fun observePendingMutations(
        mediaTypeKind: MediaTypeKind? = null,
    ): Flow<List<PendingMutationEntity>> = if (mediaTypeKind == null) {
        watchlistDao.observePendingMutations()
    } else {
        watchlistDao.observePendingMutationsByMediaType(mediaTypeKind)
    }

    fun observeEntriesForProvider(
        provider: AuthProvider,
        mediaTypeKind: MediaTypeKind = MediaTypeKind.ANIME,
    ): Flow<List<ProviderAnimeEntryEntity>> =
        watchlistDao.observeEntriesByMediaType(mediaTypeKind).map { entries ->
            entries.filter { it.provider == provider }.sortedBy { it.preferredTitle.lowercase() }
        }.flowOn(computeDispatcher)

    fun observeEntriesByMediaType(
        mediaTypeKind: MediaTypeKind,
    ): Flow<List<ProviderAnimeEntryEntity>> =
        watchlistDao.observeEntriesByMediaType(mediaTypeKind)

    suspend fun sync(
        mode: WatchlistMode,
        mediaTypeKind: MediaTypeKind = MediaTypeKind.ANIME,
        includeNsfwMal: Boolean = true,
    ): SyncOutcome = withContext(ioDispatcher) {
        // Flush any queued offline mutations before pulling remote snapshots so pending edits
        // are pushed first and never clobbered by stale remote state.
        flushPendingMutations()

        val targets = when (mode) {
            WatchlistMode.MAL_ONLY -> listOf(AuthProvider.MAL)
            WatchlistMode.ANILIST_ONLY -> listOf(AuthProvider.ANILIST)
            WatchlistMode.MERGED -> listOf(AuthProvider.MAL, AuthProvider.ANILIST)
        }

        val succeeded = LinkedHashSet<AuthProvider>()
        val failed = LinkedHashSet<AuthProvider>()
        var rateLimitedProvider: AuthProvider? = null
        var rateLimitedSeconds: Int? = null
        var authExpiredProvider: AuthProvider? = null

        for (provider in targets) {
            when (val outcome = syncSingleProvider(provider, mediaTypeKind, includeNsfwMal)) {
                is ProviderSyncResult.Success -> succeeded.add(provider)
                is ProviderSyncResult.RateLimited -> {
                    failed.add(provider)
                    rateLimitedProvider = provider
                    rateLimitedSeconds = outcome.retryAfterSeconds
                }

                is ProviderSyncResult.AuthExpired -> {
                    failed.add(provider)
                    authExpiredProvider = provider
                }

                is ProviderSyncResult.Failed -> failed.add(provider)
            }
        }

        val syncOutcome = when {
            failed.isEmpty() -> SyncOutcome.Success
            succeeded.isNotEmpty() -> SyncOutcome.PartialFailure(
                succeededProviders = succeeded,
                failedProviders = failed,
                retryAfterSeconds = rateLimitedSeconds,
            )

            rateLimitedProvider != null && rateLimitedSeconds != null -> SyncOutcome.RateLimited(
                provider = rateLimitedProvider,
                retryAfterSeconds = rateLimitedSeconds,
            )

            authExpiredProvider != null -> SyncOutcome.AuthExpired(authExpiredProvider)
            else -> SyncOutcome.NetworkError(failedProviders = failed)
        }
        if (mediaTypeKind == MediaTypeKind.ANIME && succeeded.isNotEmpty()) {
            notifyAnimeWatchlistChangedSafe()
        }
        syncOutcome
    }

    suspend fun flushPendingMutations(): FlushOutcome = withContext(ioDispatcher) {
        val pending = watchlistDao.getAllPendingMutations()
        if (pending.isEmpty()) {
            return@withContext FlushOutcome(flushedCount = 0, remainingCount = 0)
        }

        val now = clockMillis()
        var flushed = 0
        var remaining = 0
        var maxRetryAfterSeconds: Int? = null

        for (item in pending) {
            if (item.nextRetryAfterMillis > now) {
                remaining++
                val remainingSec = ((item.nextRetryAfterMillis - now + 999L) / 1000L).toInt().coerceAtLeast(1)
                maxRetryAfterSeconds = maxOf(maxRetryAfterSeconds ?: 0, remainingSec)
                continue
            }

            val payload = runCatching {
                json.decodeFromString(PendingMutationPayload.serializer(), item.payloadJson)
            }.getOrNull()

            if (payload == null) {
                watchlistDao.deletePendingMutation(item.provider, item.mediaTypeKind, item.providerMediaId)
                continue
            }

            when (
                val result = executeRemotePayload(
                    provider = item.provider,
                    mediaTypeKind = item.mediaTypeKind,
                    providerMediaId = item.providerMediaId,
                    payload = payload,
                )
            ) {
                is RemoteWriteResult.Success -> {
                    watchlistDao.deletePendingMutation(item.provider, item.mediaTypeKind, item.providerMediaId)
                    if (result.updatedEntryId != null && item.provider == AuthProvider.ANILIST) {
                        val existing = watchlistDao.getEntry(
                            provider = item.provider,
                            mediaTypeKind = item.mediaTypeKind,
                            providerMediaId = item.providerMediaId,
                        )
                        if (existing != null) {
                            watchlistDao.upsertEntry(
                                existing.copy(
                                    providerListEntryId = result.updatedEntryId,
                                    updatedAtEpochSec = result.updatedAtEpochSec ?: existing.updatedAtEpochSec,
                                ),
                            )
                        }
                    }
                    flushed++
                }

                is RemoteWriteResult.Failed -> {
                    remaining++
                    val nextRetryCount = item.retryCount + 1
                    val backoffSeconds = result.retryAfterSeconds
                        ?: computeBackoffSeconds(nextRetryCount)
                    maxRetryAfterSeconds = maxOf(maxRetryAfterSeconds ?: 0, backoffSeconds)
                    watchlistDao.insertOrReplacePendingMutation(
                        item.copy(
                            retryCount = nextRetryCount,
                            lastError = result.reason,
                            nextRetryAfterMillis = clockMillis() + (backoffSeconds * 1000L),
                        ),
                    )
                }
            }
        }

        FlushOutcome(
            flushedCount = flushed,
            remainingCount = remaining,
            retryAfterSeconds = maxRetryAfterSeconds,
        )
    }

    suspend fun incrementEpisode(
        item: ReconciledWatchlistItem,
    ): Pair<MutationUndoSnapshot, MutationDispatchResult> {
        val rawNext = item.effectiveProgress + 1
        val nextProgress = item.effectiveTotalEpisodes?.let { rawNext.coerceAtMost(it) } ?: rawNext
        val nextStatus = if (item.effectiveStatus == UnifiedWatchStatus.PLAN_TO_WATCH) {
            UnifiedWatchStatus.WATCHING
        } else {
            item.effectiveStatus
        }
        val unit = if (item.mediaTypeKind == MediaTypeKind.MANGA) "Ch" else "Ep"
        return updateEntry(
            item = item,
            status = nextStatus,
            progress = nextProgress,
            progressVolumes = item.effectiveProgressVolumes,
            scoreNormalized10 = item.effectiveScoreNormalized10,
            isRewatching = item.effectiveIsRewatching,
            undoDescription = "${item.displayTitle} $unit $nextProgress",
        )
    }

    suspend fun quickMoveStatus(
        item: ReconciledWatchlistItem,
        targetStatus: UnifiedWatchStatus,
    ): Pair<MutationUndoSnapshot, MutationDispatchResult> {
        val targetProgress = if (
            targetStatus == UnifiedWatchStatus.COMPLETED &&
            item.effectiveTotalEpisodes != null
        ) {
            item.effectiveTotalEpisodes
        } else {
            item.effectiveProgress
        }
        val targetRewatching = if (targetStatus == UnifiedWatchStatus.WATCHING) {
            item.effectiveIsRewatching
        } else {
            false
        }
        return updateEntry(
            item = item,
            status = targetStatus,
            progress = targetProgress,
            progressVolumes = item.effectiveProgressVolumes,
            scoreNormalized10 = item.effectiveScoreNormalized10,
            isRewatching = targetRewatching,
            undoDescription = item.displayTitle,
        )
    }

    suspend fun updateEntry(
        item: ReconciledWatchlistItem,
        status: UnifiedWatchStatus,
        progress: Int,
        scoreNormalized10: Double,
        isRewatching: Boolean,
        progressVolumes: Int = item.effectiveProgressVolumes,
        undoDescription: String = item.displayTitle,
        startedAtOverride: DateOverride = DateOverride.Auto,
        completedAtOverride: DateOverride = DateOverride.Auto,
    ): Pair<MutationUndoSnapshot, MutationDispatchResult> = withContext(ioDispatcher) {
        val (snapshot, plans) = applyOptimisticEntryUpdate(
            item = item,
            status = status,
            progress = progress,
            scoreNormalized10 = scoreNormalized10,
            isRewatching = isRewatching,
            progressVolumes = progressVolumes,
            undoDescription = undoDescription,
            startedAtOverride = startedAtOverride,
            completedAtOverride = completedAtOverride,
        )
        if (plans.isEmpty()) {
            return@withContext snapshot to MutationDispatchResult.Synced
        }
        val dispatchResult = dispatchEntryUpdatePlans(plans)
        snapshot to dispatchResult
    }

    /**
     * Applies an optimistic local Room write immediately without blocking on remote HTTP calls,
     * returning the pre-edit snapshot and minimal per-part remote plans to dispatch sequentially.
     */
    suspend fun applyOptimisticEntryUpdate(
        item: ReconciledWatchlistItem,
        status: UnifiedWatchStatus,
        progress: Int,
        scoreNormalized10: Double,
        isRewatching: Boolean,
        progressVolumes: Int = item.effectiveProgressVolumes,
        undoDescription: String = item.displayTitle,
        startedAtOverride: DateOverride = DateOverride.Auto,
        completedAtOverride: DateOverride = DateOverride.Auto,
    ): Pair<MutationUndoSnapshot, List<PartMutationPlan>> = withContext(ioDispatcher) {
        val autoStampDates = userPreferencesStore.awaitLoaded().autoStampDates
        val plans = SplitCourRouter.planGroupUpdate(
            item = item,
            targetProgress = progress,
            targetStatus = status,
            targetScoreNormalized10 = scoreNormalized10,
            targetIsRewatching = isRewatching,
            targetProgressVolumes = progressVolumes,
            todayIso = todayIsoProvider(),
            startedAtOverride = startedAtOverride,
            completedAtOverride = completedAtOverride,
            autoStampDates = autoStampDates,
        )

        val previousEntries = plans.mapNotNull { plan ->
            watchlistDao.getEntry(plan.provider, plan.mediaTypeKind, plan.providerMediaId)
        }
        val snapshot = MutationUndoSnapshot(
            description = undoDescription,
            previousEntries = previousEntries,
            wasDelete = false,
        )

        if (plans.isEmpty()) {
            return@withContext snapshot to emptyList()
        }

        val scoreFormat = currentAniListScoreFormat()
        val nowSec = clockMillis() / 1000L

        val optimisticEntries = previousEntries.mapNotNull { existing ->
            val plan = plans.firstOrNull {
                it.provider == existing.provider &&
                    it.mediaTypeKind == existing.mediaTypeKind &&
                    it.providerMediaId == existing.providerMediaId
            } ?: return@mapNotNull null

            val scoreRaw = when (existing.provider) {
                AuthProvider.MAL -> ListNormalizer.normalized10ToMalInt(plan.targetScoreNormalized10).toDouble()
                AuthProvider.ANILIST -> ListNormalizer.normalized10ToAniListRaw(
                    plan.targetScoreNormalized10,
                    scoreFormat,
                )
            }
            existing.copy(
                userStatus = plan.targetStatus,
                progress = plan.targetProgress,
                progressVolumes = plan.targetProgressVolumes,
                scoreRaw = scoreRaw,
                scoreNormalized10 = plan.targetScoreNormalized10,
                isRewatching = plan.targetIsRewatching,
                startedAtIso = plan.targetStartedAtIso,
                completedAtIso = plan.targetCompletedAtIso,
                updatedAtEpochSec = nowSec,
            )
        }
        if (optimisticEntries.isNotEmpty()) {
            watchlistDao.upsertEntries(optimisticEntries)
            if (item.mediaTypeKind == MediaTypeKind.ANIME) {
                notifyAnimeWatchlistChangedSafe()
            }
        }

        snapshot to plans
    }

    /**
     * Dispatches pre-computed part mutation plans to MAL / AniList (queuing failures offline).
     */
    suspend fun dispatchEntryUpdatePlans(
        plans: List<PartMutationPlan>,
    ): MutationDispatchResult = withContext(ioDispatcher) {
        if (plans.isEmpty()) {
            return@withContext MutationDispatchResult.Synced
        }
        dispatchUpsertPlans(plans, currentAniListScoreFormat())
    }

    /**
     * Immediately restores [snapshot] entries in Room without blocking on network calls and returns
     * the remote upsert plans needed to reconcile MAL / AniList sequentially.
     */
    suspend fun applyOptimisticUndo(
        snapshot: MutationUndoSnapshot,
    ): List<PartMutationPlan> = withContext(ioDispatcher) {
        if (snapshot.previousEntries.isEmpty()) {
            return@withContext emptyList()
        }
        val currentByKey = snapshot.previousEntries.associate { prev ->
            Triple(prev.provider, prev.mediaTypeKind, prev.providerMediaId) to watchlistDao.getEntry(
                provider = prev.provider,
                mediaTypeKind = prev.mediaTypeKind,
                providerMediaId = prev.providerMediaId,
            )
        }
        watchlistDao.upsertEntries(snapshot.previousEntries)
        if (snapshot.previousEntries.any { it.mediaTypeKind == MediaTypeKind.ANIME }) {
            notifyAnimeWatchlistChangedSafe()
        }
        snapshot.previousEntries.map { entry ->
            val current = currentByKey[Triple(entry.provider, entry.mediaTypeKind, entry.providerMediaId)]
            val undoDates = WatchDateRules.resolveForUndo(
                currentEntry = current,
                previousEntry = entry,
                wasDelete = snapshot.wasDelete,
            )
            PartMutationPlan(
                provider = entry.provider,
                mediaTypeKind = entry.mediaTypeKind,
                providerMediaId = entry.providerMediaId,
                targetStatus = entry.userStatus,
                targetProgress = entry.progress,
                targetProgressVolumes = entry.progressVolumes,
                targetScoreNormalized10 = entry.scoreNormalized10,
                targetIsRewatching = entry.isRewatching,
                targetStartedAtIso = undoDates.startedAtIso,
                startedAtMode = undoDates.startedAtMode,
                targetCompletedAtIso = undoDates.completedAtIso,
                completedAtMode = undoDates.completedAtMode,
            )
        }
    }

    suspend fun deleteEntry(
        item: ReconciledWatchlistItem,
    ): Pair<MutationUndoSnapshot, MutationDispatchResult> = withContext(ioDispatcher) {
        val snapshot = applyOptimisticDelete(item)
        if (snapshot.previousEntries.isEmpty()) {
            return@withContext snapshot to MutationDispatchResult.Synced
        }
        val dispatchResult = dispatchEntryDeletes(snapshot.previousEntries)
        snapshot to dispatchResult
    }

    /**
     * Removes [item]'s provider entries from Room immediately without blocking on remote HTTP
     * calls, returning the pre-delete snapshot so Undo can restore cleanly.
     */
    suspend fun applyOptimisticDelete(
        item: ReconciledWatchlistItem,
    ): MutationUndoSnapshot = withContext(ioDispatcher) {
        val allParts = item.malParts + item.anilistParts
        val previousEntries = allParts.mapNotNull { part ->
            watchlistDao.getEntry(
                provider = part.entry.provider,
                mediaTypeKind = part.entry.mediaTypeKind,
                providerMediaId = part.entry.providerMediaId,
            )
        }
        val snapshot = MutationUndoSnapshot(
            description = item.displayTitle,
            previousEntries = previousEntries,
            wasDelete = true,
        )
        for (entry in previousEntries) {
            watchlistDao.deleteEntry(entry.provider, entry.mediaTypeKind, entry.providerMediaId)
        }
        if (previousEntries.isNotEmpty() && item.mediaTypeKind == MediaTypeKind.ANIME) {
            notifyAnimeWatchlistChangedSafe()
        }
        snapshot
    }

    /**
     * Dispatches remote delete calls for [entries], queuing failures for offline retry.
     */
    suspend fun dispatchEntryDeletes(
        entries: List<ProviderAnimeEntryEntity>,
    ): MutationDispatchResult = withContext(ioDispatcher) {
        if (entries.isEmpty()) {
            return@withContext MutationDispatchResult.Synced
        }

        val succeeded = LinkedHashSet<AuthProvider>()
        val queued = LinkedHashSet<AuthProvider>()
        var retryAfterSec: Int? = null

        for (entry in entries) {
            val payload = PendingMutationPayload.DeleteEntry(
                providerListEntryId = entry.providerListEntryId,
            )
            when (
                val result = executeRemotePayload(
                    provider = entry.provider,
                    mediaTypeKind = entry.mediaTypeKind,
                    providerMediaId = entry.providerMediaId,
                    payload = payload,
                )
            ) {
                is RemoteWriteResult.Success -> {
                    watchlistDao.deletePendingMutation(
                        provider = entry.provider,
                        mediaTypeKind = entry.mediaTypeKind,
                        providerMediaId = entry.providerMediaId,
                    )
                    succeeded.add(entry.provider)
                }

                is RemoteWriteResult.Failed -> {
                    enqueuePendingMutation(
                        provider = entry.provider,
                        mediaTypeKind = entry.mediaTypeKind,
                        providerMediaId = entry.providerMediaId,
                        payload = payload,
                        reason = result.reason,
                        retryAfterSeconds = result.retryAfterSeconds,
                    )
                    queued.add(entry.provider)
                    if (result.retryAfterSeconds != null) {
                        retryAfterSec = maxOf(retryAfterSec ?: 0, result.retryAfterSeconds)
                    }
                }
            }
        }

        classifyDispatchResult(succeeded, queued, retryAfterSec)
    }

    suspend fun undoMutation(
        snapshot: MutationUndoSnapshot,
    ): MutationDispatchResult = withContext(ioDispatcher) {
        val plans = applyOptimisticUndo(snapshot)
        if (plans.isEmpty()) {
            return@withContext MutationDispatchResult.Synced
        }
        dispatchEntryUpdatePlans(plans)
    }

    suspend fun resolveDivergence(
        item: ReconciledWatchlistItem,
        sourceProvider: AuthProvider,
    ): Pair<MutationUndoSnapshot, MutationDispatchResult> {
        val mismatch = item.mismatch
        val targetProgress = when {
            mismatch == null -> item.effectiveProgress
            sourceProvider == AuthProvider.MAL -> mismatch.malProgress
            else -> mismatch.anilistProgress
        }
        val targetStatus = when {
            mismatch == null -> item.effectiveStatus
            sourceProvider == AuthProvider.MAL -> mismatch.malStatus
            else -> mismatch.anilistStatus
        }
        val targetRewatching = when {
            mismatch == null -> item.effectiveIsRewatching
            sourceProvider == AuthProvider.MAL -> mismatch.malIsRewatching
            else -> mismatch.anilistIsRewatching
        }
        val sourceScore = when (sourceProvider) {
            AuthProvider.MAL -> item.malParts.lastOrNull { it.entry.scoreNormalized10 > 0.0 }?.entry?.scoreNormalized10
            AuthProvider.ANILIST -> item.anilistParts.lastOrNull { it.entry.scoreNormalized10 > 0.0 }?.entry?.scoreNormalized10
        } ?: item.effectiveScoreNormalized10
        val sourceVolumes = when (sourceProvider) {
            AuthProvider.MAL -> item.malParts.sumOf { it.entry.progressVolumes }
            AuthProvider.ANILIST -> item.anilistParts.sumOf { it.entry.progressVolumes }
        }

        return updateEntry(
            item = item,
            status = targetStatus,
            progress = targetProgress,
            progressVolumes = sourceVolumes,
            scoreNormalized10 = sourceScore,
            isRewatching = targetRewatching,
            undoDescription = item.displayTitle,
        )
    }

    suspend fun unlinkGroup(item: ReconciledWatchlistItem) = withContext(ioDispatcher) {
        val mediaTypeKind = item.mediaTypeKind
        val newLinks = ArrayList<MediaLinkMapEntity>()
        for (part in item.malParts) {
            val entry = part.entry
            newLinks += MediaLinkMapEntity(
                mergeGroupId = "${WatchlistReconciler.UNLINKED_GROUP_PREFIX}${mediaTypeKind.name}:${AuthProvider.MAL.name}:${entry.providerMediaId}",
                provider = AuthProvider.MAL,
                mediaTypeKind = mediaTypeKind,
                providerMediaId = entry.providerMediaId,
                sequenceOrder = 0,
                episodeOffset = 0,
                episodeSpan = entry.totalEpisodes ?: 0,
                isManualOverride = true,
                primaryDisplayProvider = AuthProvider.MAL,
            )
        }
        for (part in item.anilistParts) {
            val entry = part.entry
            newLinks += MediaLinkMapEntity(
                mergeGroupId = "${WatchlistReconciler.UNLINKED_GROUP_PREFIX}${mediaTypeKind.name}:${AuthProvider.ANILIST.name}:${entry.providerMediaId}",
                provider = AuthProvider.ANILIST,
                mediaTypeKind = mediaTypeKind,
                providerMediaId = entry.providerMediaId,
                sequenceOrder = 0,
                episodeOffset = 0,
                episodeSpan = entry.totalEpisodes ?: 0,
                isManualOverride = true,
                primaryDisplayProvider = AuthProvider.ANILIST,
            )
        }
        watchlistDao.replaceLinkGroup(
            mediaTypeKind = mediaTypeKind,
            groupIdsToDelete = listOf(item.groupId),
            newLinks = newLinks,
        )
    }

    suspend fun saveSplitCourChain(
        existingGroupIds: List<String>,
        malPartIds: List<Long>,
        anilistPartIds: List<Long>,
        primaryDisplayProvider: AuthProvider,
        mediaTypeKind: MediaTypeKind = MediaTypeKind.ANIME,
        catalogAdditions: List<CatalogMediaItem> = emptyList(),
    ): MutationDispatchResult = withContext(ioDispatcher) {
        val distinctMalIds = malPartIds.distinct()
        val distinctAlIds = anilistPartIds.distinct()
        if (distinctMalIds.isEmpty() && distinctAlIds.isEmpty()) {
            return@withContext MutationDispatchResult.Synced
        }

        val existingMalEntries = distinctMalIds.mapNotNull { id ->
            watchlistDao.getEntry(AuthProvider.MAL, mediaTypeKind, id)
        }
        val existingAlEntries = distinctAlIds.mapNotNull { id ->
            watchlistDao.getEntry(AuthProvider.ANILIST, mediaTypeKind, id)
        }
        val existingMalById = existingMalEntries.associateBy { it.providerMediaId }
        val existingAlById = existingAlEntries.associateBy { it.providerMediaId }
        val additionsByKey = catalogAdditions
            .filter { it.mediaTypeKind == mediaTypeKind }
            .associateBy { it.provider to it.providerMediaId }

        val malExistingSummary = summarizeEntriesForPairing(existingMalEntries)
        val alExistingSummary = summarizeEntriesForPairing(existingAlEntries)

        val scoreFormat = currentAniListScoreFormat()
        val autoStampDates = userPreferencesStore.awaitLoaded().autoStampDates
        val nowSec = clockMillis() / 1000L
        val newEntriesToUpsert = ArrayList<ProviderAnimeEntryEntity>()
        val additionPlans = ArrayList<PartMutationPlan>()

        fun stageUnlistedAdditions(
            provider: AuthProvider,
            orderedIds: List<Long>,
            existingById: Map<Long, ProviderAnimeEntryEntity>,
            pairedOppositeSummary: PairedEntrySummary?,
        ) {
            val isSingleOneToOneLink = orderedIds.size == 1 && pairedOppositeSummary != null
            for (mediaId in orderedIds) {
                if (mediaId in existingById) continue
                val catalogItem = additionsByKey[provider to mediaId] ?: continue

                val initialStatus: UnifiedWatchStatus
                val initialProgress: Int
                val initialVolumes: Int
                val initialScore10: Double
                val initialRewatching: Boolean

                if (isSingleOneToOneLink) {
                    val paired = pairedOppositeSummary!!
                    initialStatus = paired.status
                    initialProgress = catalogItem.totalUnits?.let { paired.progress.coerceIn(0, it) }
                        ?: paired.progress.coerceAtLeast(0)
                    initialVolumes = if (mediaTypeKind == MediaTypeKind.MANGA) {
                        catalogItem.totalVolumes?.let { paired.progressVolumes.coerceIn(0, it) }
                            ?: paired.progressVolumes.coerceAtLeast(0)
                    } else {
                        0
                    }
                    initialScore10 = paired.scoreNormalized10
                    initialRewatching = paired.isRewatching
                } else {
                    initialStatus = UnifiedWatchStatus.PLAN_TO_WATCH
                    initialProgress = 0
                    initialVolumes = 0
                    initialScore10 = 0.0
                    initialRewatching = false
                }

                val scoreRaw = when (provider) {
                    AuthProvider.MAL -> ListNormalizer.normalized10ToMalInt(initialScore10).toDouble()
                    AuthProvider.ANILIST -> ListNormalizer.normalized10ToAniListRaw(
                        normalized10 = initialScore10,
                        format = scoreFormat,
                    )
                }
                val resolvedDates = WatchDateRules.resolveForNewEntry(
                    initialStatus = initialStatus,
                    todayIso = todayIsoProvider(),
                    isRewatching = initialRewatching,
                    inheritedStartedAt = if (isSingleOneToOneLink) pairedOppositeSummary?.startedAtIso else null,
                    inheritedCompletedAt = if (isSingleOneToOneLink) pairedOppositeSummary?.completedAtIso else null,
                    autoStampDates = autoStampDates,
                )

                newEntriesToUpsert += ProviderAnimeEntryEntity(
                    provider = provider,
                    mediaTypeKind = mediaTypeKind,
                    providerMediaId = catalogItem.providerMediaId,
                    providerListEntryId = null,
                    idMal = catalogItem.idMal ?: if (provider == AuthProvider.MAL) catalogItem.providerMediaId else null,
                    titleRomaji = catalogItem.titleRomaji,
                    titleEnglish = catalogItem.titleEnglish,
                    titleNative = catalogItem.titleNative,
                    coverUrl = catalogItem.coverUrl,
                    totalEpisodes = catalogItem.totalUnits,
                    totalVolumes = if (mediaTypeKind == MediaTypeKind.MANGA) catalogItem.totalVolumes else null,
                    mediaType = catalogItem.mediaFormat,
                    airingStatus = catalogItem.airingStatus,
                    meanScore = catalogItem.meanScore10,
                    userStatus = initialStatus,
                    progress = initialProgress,
                    progressVolumes = initialVolumes,
                    scoreRaw = scoreRaw,
                    scoreNormalized10 = initialScore10,
                    isRewatching = initialRewatching,
                    updatedAtEpochSec = nowSec,
                    nextAiringEpisode = null,
                    nextAiringAtEpochSec = null,
                    startedAtIso = resolvedDates.startedAtIso,
                    completedAtIso = resolvedDates.completedAtIso,
                )

                additionPlans += PartMutationPlan(
                    provider = provider,
                    mediaTypeKind = mediaTypeKind,
                    providerMediaId = catalogItem.providerMediaId,
                    targetStatus = initialStatus,
                    targetProgress = initialProgress,
                    targetProgressVolumes = initialVolumes,
                    targetScoreNormalized10 = initialScore10,
                    targetIsRewatching = initialRewatching,
                    targetStartedAtIso = resolvedDates.startedAtIso,
                    startedAtMode = resolvedDates.startedAtMode,
                    targetCompletedAtIso = resolvedDates.completedAtIso,
                    completedAtMode = resolvedDates.completedAtMode,
                )
            }
        }

        stageUnlistedAdditions(
            provider = AuthProvider.MAL,
            orderedIds = distinctMalIds,
            existingById = existingMalById,
            pairedOppositeSummary = alExistingSummary,
        )
        stageUnlistedAdditions(
            provider = AuthProvider.ANILIST,
            orderedIds = distinctAlIds,
            existingById = existingAlById,
            pairedOppositeSummary = malExistingSummary,
        )

        if (newEntriesToUpsert.isNotEmpty()) {
            watchlistDao.upsertEntries(newEntriesToUpsert)
            if (mediaTypeKind == MediaTypeKind.ANIME) {
                notifyAnimeWatchlistChangedSafe()
            }
        }

        val groupId = "manual:${mediaTypeKind.name}:${UUID.randomUUID()}"
        val links = ArrayList<MediaLinkMapEntity>(distinctMalIds.size + distinctAlIds.size)

        var malOffset = 0
        distinctMalIds.forEachIndexed { index, malId ->
            val entry = watchlistDao.getEntry(AuthProvider.MAL, mediaTypeKind, malId)
            val span = entry?.totalEpisodes ?: 0
            links += MediaLinkMapEntity(
                mergeGroupId = groupId,
                provider = AuthProvider.MAL,
                mediaTypeKind = mediaTypeKind,
                providerMediaId = malId,
                sequenceOrder = index,
                episodeOffset = malOffset,
                episodeSpan = span,
                isManualOverride = true,
                primaryDisplayProvider = primaryDisplayProvider,
            )
            malOffset += span
        }

        var alOffset = 0
        distinctAlIds.forEachIndexed { index, alId ->
            val entry = watchlistDao.getEntry(AuthProvider.ANILIST, mediaTypeKind, alId)
            val span = entry?.totalEpisodes ?: 0
            links += MediaLinkMapEntity(
                mergeGroupId = groupId,
                provider = AuthProvider.ANILIST,
                mediaTypeKind = mediaTypeKind,
                providerMediaId = alId,
                sequenceOrder = index,
                episodeOffset = alOffset,
                episodeSpan = span,
                isManualOverride = true,
                primaryDisplayProvider = primaryDisplayProvider,
            )
            alOffset += span
        }

        val allExistingLinks = watchlistDao.getLinkMapsByMediaType(mediaTypeKind)
        val touchedGroupIds = LinkedHashSet<String>(existingGroupIds)
        for (link in allExistingLinks) {
            val isTouched = (link.provider == AuthProvider.MAL && link.providerMediaId in distinctMalIds) ||
                (link.provider == AuthProvider.ANILIST && link.providerMediaId in distinctAlIds)
            if (isTouched) {
                touchedGroupIds.add(link.mergeGroupId)
            }
        }

        watchlistDao.replaceLinkGroup(
            mediaTypeKind = mediaTypeKind,
            groupIdsToDelete = touchedGroupIds.toList(),
            newLinks = links,
        )

        if (additionPlans.isEmpty()) {
            MutationDispatchResult.Synced
        } else {
            dispatchUpsertPlans(additionPlans, scoreFormat)
        }
    }

    private data class PairedEntrySummary(
        val status: UnifiedWatchStatus,
        val progress: Int,
        val progressVolumes: Int,
        val scoreNormalized10: Double,
        val isRewatching: Boolean,
        val startedAtIso: String?,
        val completedAtIso: String?,
    )

    private fun summarizeEntriesForPairing(
        entries: List<ProviderAnimeEntryEntity>,
    ): PairedEntrySummary? {
        if (entries.isEmpty()) return null
        if (entries.size == 1) {
            val single = entries.first()
            return PairedEntrySummary(
                status = single.userStatus,
                progress = single.progress,
                progressVolumes = single.progressVolumes,
                scoreNormalized10 = single.scoreNormalized10,
                isRewatching = single.isRewatching,
                startedAtIso = single.startedAtIso,
                completedAtIso = single.completedAtIso,
            )
        }
        val statuses = entries.map { it.userStatus }
        val combinedStatus = when {
            statuses.all { it == UnifiedWatchStatus.COMPLETED } -> UnifiedWatchStatus.COMPLETED
            statuses.any { it == UnifiedWatchStatus.WATCHING } -> UnifiedWatchStatus.WATCHING
            statuses.any { it == UnifiedWatchStatus.ON_HOLD } -> UnifiedWatchStatus.ON_HOLD
            statuses.any { it == UnifiedWatchStatus.DROPPED } -> UnifiedWatchStatus.DROPPED
            statuses.any { it == UnifiedWatchStatus.COMPLETED } -> UnifiedWatchStatus.WATCHING
            else -> UnifiedWatchStatus.PLAN_TO_WATCH
        }
        return PairedEntrySummary(
            status = combinedStatus,
            progress = entries.sumOf { it.progress.coerceAtLeast(0) },
            progressVolumes = entries.sumOf { it.progressVolumes.coerceAtLeast(0) },
            scoreNormalized10 = entries.lastOrNull { it.scoreNormalized10 > 0.0 }?.scoreNormalized10 ?: 0.0,
            isRewatching = entries.any { it.isRewatching },
            startedAtIso = entries.firstNotNullOfOrNull { it.startedAtIso },
            completedAtIso = entries.lastOrNull { it.completedAtIso != null }?.completedAtIso,
        )
    }

    suspend fun resetManualLink(
        groupId: String,
        mediaTypeKind: MediaTypeKind = MediaTypeKind.ANIME,
    ) = withContext(ioDispatcher) {
        watchlistDao.deleteLinkMapsByGroup(mediaTypeKind, groupId)
    }

    /**
     * Adds one or both confirmed catalog items from Discover / Unlisted Overview.
     *
     * Safeguards:
     * - If a selected MAL or AniList entry already exists in `provider_anime_entries`, its local
     *   progress, status, score, and `providerListEntryId` are preserved untouched (zero silent
     *   overwrite to progress `0` and no redundant remote write).
     * - When both MAL and AniList sides are present, persists the link in `media_link_map` (using
     *   `"manual:${mediaTypeKind.name}:${UUID.randomUUID()}"` with `isManualOverride = true` when
     *   manually overridden or when `aniListItem.idMal != malItem.providerMediaId`, otherwise
     *   `"auto:${mediaTypeKind.name}:mal:${malItem.providerMediaId}"` with `isManualOverride = false`).
     * - When only one side is present (single-account mode or the other side was skipped), writes
     *   zero rows into `media_link_map` so no orphan single-provider links are created.
     */
    suspend fun addCatalogMedia(
        mediaTypeKind: MediaTypeKind,
        malItem: CatalogMediaItem?,
        aniListItem: CatalogMediaItem?,
        initialStatus: UnifiedWatchStatus,
        isManualOverride: Boolean = false,
    ): MutationDispatchResult = withContext(ioDispatcher) {
        val validMal = malItem?.takeIf {
            it.provider == AuthProvider.MAL && it.mediaTypeKind == mediaTypeKind
        }
        val validAl = aniListItem?.takeIf {
            it.provider == AuthProvider.ANILIST && it.mediaTypeKind == mediaTypeKind
        }
        if (validMal == null && validAl == null) {
            return@withContext MutationDispatchResult.Synced
        }

        val existingMal = validMal?.let {
            watchlistDao.getEntry(AuthProvider.MAL, mediaTypeKind, it.providerMediaId)
        }
        val existingAl = validAl?.let {
            watchlistDao.getEntry(AuthProvider.ANILIST, mediaTypeKind, it.providerMediaId)
        }

        val scoreFormat = currentAniListScoreFormat()
        val autoStampDates = userPreferencesStore.awaitLoaded().autoStampDates
        val nowSec = clockMillis() / 1000L
        val newEntriesToUpsert = ArrayList<ProviderAnimeEntryEntity>(2)
        val plansToDispatch = ArrayList<PartMutationPlan>(2)

        fun stageIfUnlisted(
            item: CatalogMediaItem?,
            existing: ProviderAnimeEntryEntity?,
        ) {
            if (item == null || existing != null) return

            val targetProgress = if (initialStatus == UnifiedWatchStatus.COMPLETED) {
                item.totalUnits ?: 0
            } else {
                0
            }
            val targetVolumes = if (
                mediaTypeKind == MediaTypeKind.MANGA &&
                initialStatus == UnifiedWatchStatus.COMPLETED
            ) {
                item.totalVolumes ?: 0
            } else {
                0
            }
            val resolvedDates = WatchDateRules.resolveForNewEntry(
                initialStatus = initialStatus,
                todayIso = todayIsoProvider(),
                isRewatching = false,
                autoStampDates = autoStampDates,
            )

            newEntriesToUpsert += ProviderAnimeEntryEntity(
                provider = item.provider,
                mediaTypeKind = mediaTypeKind,
                providerMediaId = item.providerMediaId,
                providerListEntryId = null,
                idMal = item.idMal ?: if (item.provider == AuthProvider.MAL) item.providerMediaId else null,
                titleRomaji = item.titleRomaji,
                titleEnglish = item.titleEnglish,
                titleNative = item.titleNative,
                coverUrl = item.coverUrl,
                totalEpisodes = item.totalUnits,
                totalVolumes = if (mediaTypeKind == MediaTypeKind.MANGA) item.totalVolumes else null,
                mediaType = item.mediaFormat,
                airingStatus = item.airingStatus,
                meanScore = item.meanScore10,
                userStatus = initialStatus,
                progress = targetProgress,
                progressVolumes = targetVolumes,
                scoreRaw = 0.0,
                scoreNormalized10 = 0.0,
                isRewatching = false,
                updatedAtEpochSec = nowSec,
                nextAiringEpisode = if (mediaTypeKind == MediaTypeKind.ANIME) item.nextAiringEpisode else null,
                nextAiringAtEpochSec = if (mediaTypeKind == MediaTypeKind.ANIME) item.nextAiringAtEpochSec else null,
                startedAtIso = resolvedDates.startedAtIso,
                completedAtIso = resolvedDates.completedAtIso,
            )

            plansToDispatch += PartMutationPlan(
                provider = item.provider,
                mediaTypeKind = mediaTypeKind,
                providerMediaId = item.providerMediaId,
                targetStatus = initialStatus,
                targetProgress = targetProgress,
                targetProgressVolumes = targetVolumes,
                targetScoreNormalized10 = 0.0,
                targetIsRewatching = false,
                targetStartedAtIso = resolvedDates.startedAtIso,
                startedAtMode = resolvedDates.startedAtMode,
                targetCompletedAtIso = resolvedDates.completedAtIso,
                completedAtMode = resolvedDates.completedAtMode,
            )
        }

        stageIfUnlisted(validMal, existingMal)
        stageIfUnlisted(validAl, existingAl)

        if (newEntriesToUpsert.isNotEmpty()) {
            watchlistDao.upsertEntries(newEntriesToUpsert)
            if (mediaTypeKind == MediaTypeKind.ANIME) {
                notifyAnimeWatchlistChangedSafe()
            }
        }

        if (validMal != null && validAl != null) {
            val effectiveManual = isManualOverride || validAl.idMal != validMal.providerMediaId
            val mergeGroupId = if (effectiveManual) {
                "manual:${mediaTypeKind.name}:${UUID.randomUUID()}"
            } else {
                "auto:${mediaTypeKind.name}:mal:${validMal.providerMediaId}"
            }
            val malSpan = existingMal?.totalEpisodes ?: validMal.totalUnits ?: 0
            val alSpan = existingAl?.totalEpisodes ?: validAl.totalUnits ?: 0
            val newLinks = listOf(
                MediaLinkMapEntity(
                    mergeGroupId = mergeGroupId,
                    provider = AuthProvider.MAL,
                    mediaTypeKind = mediaTypeKind,
                    providerMediaId = validMal.providerMediaId,
                    sequenceOrder = 0,
                    episodeOffset = 0,
                    episodeSpan = malSpan,
                    isManualOverride = effectiveManual,
                    primaryDisplayProvider = AuthProvider.ANILIST,
                ),
                MediaLinkMapEntity(
                    mergeGroupId = mergeGroupId,
                    provider = AuthProvider.ANILIST,
                    mediaTypeKind = mediaTypeKind,
                    providerMediaId = validAl.providerMediaId,
                    sequenceOrder = 0,
                    episodeOffset = 0,
                    episodeSpan = alSpan,
                    isManualOverride = effectiveManual,
                    primaryDisplayProvider = AuthProvider.ANILIST,
                ),
            )
            val allExistingLinks = watchlistDao.getLinkMapsByMediaType(mediaTypeKind)
            val touchedGroupIds = LinkedHashSet<String>()
            for (link in allExistingLinks) {
                val isTouched =
                    (link.provider == AuthProvider.MAL && link.providerMediaId == validMal.providerMediaId) ||
                        (link.provider == AuthProvider.ANILIST && link.providerMediaId == validAl.providerMediaId)
                if (isTouched) {
                    touchedGroupIds.add(link.mergeGroupId)
                }
            }
            watchlistDao.replaceLinkGroup(
                mediaTypeKind = mediaTypeKind,
                groupIdsToDelete = touchedGroupIds.toList(),
                newLinks = newLinks,
            )
        }

        if (plansToDispatch.isEmpty()) {
            MutationDispatchResult.Synced
        } else {
            dispatchUpsertPlans(plansToDispatch, scoreFormat)
        }
    }

    suspend fun clearProviderData(provider: AuthProvider) = withContext(ioDispatcher) {
        watchlistDao.clearProviderData(provider)
    }

    private suspend fun dispatchUpsertPlans(
        plans: List<PartMutationPlan>,
        scoreFormat: AniListScoreFormat,
    ): MutationDispatchResult {
        val succeeded = LinkedHashSet<AuthProvider>()
        val queued = LinkedHashSet<AuthProvider>()
        var retryAfterSec: Int? = null

        for (plan in plans) {
            val scoreRaw = when (plan.provider) {
                AuthProvider.MAL -> ListNormalizer.normalized10ToMalInt(plan.targetScoreNormalized10).toDouble()
                AuthProvider.ANILIST -> ListNormalizer.normalized10ToAniListRaw(
                    plan.targetScoreNormalized10,
                    scoreFormat,
                )
            }
            val payload = PendingMutationPayload.UpsertEntry(
                userStatus = plan.targetStatus,
                progress = plan.targetProgress,
                progressVolumes = plan.targetProgressVolumes,
                scoreNormalized10 = plan.targetScoreNormalized10,
                scoreRaw = scoreRaw,
                isRewatching = plan.targetIsRewatching,
                startedAtIso = plan.targetStartedAtIso,
                startedAtMode = plan.startedAtMode,
                completedAtIso = plan.targetCompletedAtIso,
                completedAtMode = plan.completedAtMode,
            )

            when (
                val result = executeRemotePayload(
                    provider = plan.provider,
                    mediaTypeKind = plan.mediaTypeKind,
                    providerMediaId = plan.providerMediaId,
                    payload = payload,
                )
            ) {
                is RemoteWriteResult.Success -> {
                    watchlistDao.deletePendingMutation(
                        provider = plan.provider,
                        mediaTypeKind = plan.mediaTypeKind,
                        providerMediaId = plan.providerMediaId,
                    )
                    if (result.updatedEntryId != null || result.updatedAtEpochSec != null) {
                        val existing = watchlistDao.getEntry(
                            provider = plan.provider,
                            mediaTypeKind = plan.mediaTypeKind,
                            providerMediaId = plan.providerMediaId,
                        )
                        if (existing != null) {
                            watchlistDao.upsertEntry(
                                existing.copy(
                                    providerListEntryId = result.updatedEntryId ?: existing.providerListEntryId,
                                    updatedAtEpochSec = result.updatedAtEpochSec ?: existing.updatedAtEpochSec,
                                ),
                            )
                        }
                    }
                    succeeded.add(plan.provider)
                }

                is RemoteWriteResult.Failed -> {
                    enqueuePendingMutation(
                        provider = plan.provider,
                        mediaTypeKind = plan.mediaTypeKind,
                        providerMediaId = plan.providerMediaId,
                        payload = payload,
                        reason = result.reason,
                        retryAfterSeconds = result.retryAfterSeconds,
                    )
                    queued.add(plan.provider)
                    if (result.retryAfterSeconds != null) {
                        retryAfterSec = maxOf(retryAfterSec ?: 0, result.retryAfterSeconds)
                    }
                }
            }
        }

        return classifyDispatchResult(succeeded, queued, retryAfterSec)
    }

    private suspend fun syncSingleProvider(
        provider: AuthProvider,
        mediaTypeKind: MediaTypeKind,
        includeNsfwMal: Boolean,
    ): ProviderSyncResult = when (provider) {
        AuthProvider.MAL -> syncMal(mediaTypeKind, includeNsfwMal)
        AuthProvider.ANILIST -> syncAniList(mediaTypeKind)
    }

    private suspend fun syncMal(
        mediaTypeKind: MediaTypeKind,
        includeNsfwMal: Boolean,
    ): ProviderSyncResult {
        return try {
            val normalized: List<ProviderAnimeEntryEntity> = when (mediaTypeKind) {
                MediaTypeKind.ANIME -> {
                    val allItems = ArrayList<MalAnimeListItemDto>()
                    val visitedNextUrls = HashSet<String>()

                    var page = executeWithMalAuthRetry { authorization ->
                        malListApi.getAnimeList(
                            authorization = authorization,
                            nsfw = includeNsfwMal,
                        )
                    }
                    allItems.addAll(page.data)

                    var nextUrl = page.paging?.next
                    var pageCount = 1
                    while (nextUrl != null && pageCount < MAX_MAL_PAGES) {
                        if (!MalListApi.isAllowedNextPageUrl(nextUrl) || !visitedNextUrls.add(nextUrl)) {
                            break
                        }
                        val safeNextUrl = nextUrl
                        page = executeWithMalAuthRetry { authorization ->
                            malListApi.getAnimeListPage(
                                authorization = authorization,
                                nextUrl = safeNextUrl,
                            )
                        }
                        allItems.addAll(page.data)
                        nextUrl = page.paging?.next
                        pageCount++
                    }
                    allItems.map(ListNormalizer::normalizeMalEntry)
                }

                MediaTypeKind.MANGA -> {
                    val allItems = ArrayList<MalMangaListItemDto>()
                    val visitedNextUrls = HashSet<String>()

                    var page = executeWithMalAuthRetry { authorization ->
                        malListApi.getMangaList(
                            authorization = authorization,
                            nsfw = includeNsfwMal,
                        )
                    }
                    allItems.addAll(page.data)

                    var nextUrl = page.paging?.next
                    var pageCount = 1
                    while (nextUrl != null && pageCount < MAX_MAL_PAGES) {
                        if (!MalListApi.isAllowedNextPageUrl(nextUrl) || !visitedNextUrls.add(nextUrl)) {
                            break
                        }
                        val safeNextUrl = nextUrl
                        page = executeWithMalAuthRetry { authorization ->
                            malListApi.getMangaListPage(
                                authorization = authorization,
                                nextUrl = safeNextUrl,
                            )
                        }
                        allItems.addAll(page.data)
                        nextUrl = page.paging?.next
                        pageCount++
                    }
                    allItems.map(ListNormalizer::normalizeMalMangaEntry)
                }
            }

            watchlistDao.replaceProviderEntriesPreservingPending(
                provider = AuthProvider.MAL,
                mediaTypeKind = mediaTypeKind,
                fetchedEntries = normalized,
            )
            ProviderSyncResult.Success
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (rateLimited: RateLimitException) {
            ProviderSyncResult.RateLimited(rateLimited.retryAfterSeconds)
        } catch (http: HttpException) {
            when (http.code()) {
                401 -> ProviderSyncResult.AuthExpired
                429 -> ProviderSyncResult.RateLimited(DEFAULT_RETRY_AFTER_SECONDS)
                else -> ProviderSyncResult.Failed("MAL HTTP ${http.code()}")
            }
        } catch (_: MissingMalSessionException) {
            ProviderSyncResult.AuthExpired
        } catch (io: IOException) {
            ProviderSyncResult.Failed(io.message ?: "Network error")
        } catch (exception: Exception) {
            ProviderSyncResult.Failed(exception.message ?: "MAL sync failed")
        }
    }

    private suspend fun syncAniList(
        mediaTypeKind: MediaTypeKind,
    ): ProviderSyncResult {
        val session = sessionStore.currentSessions().anilistSession
            ?: return ProviderSyncResult.AuthExpired

        return try {
            val query = when (mediaTypeKind) {
                MediaTypeKind.ANIME -> AniListListApi.ANIME_LIST_COLLECTION_QUERY
                MediaTypeKind.MANGA -> AniListListApi.MANGA_LIST_COLLECTION_QUERY
            }
            val request = GraphQlVariablesRequest(
                query = query,
                variables = buildJsonObject {
                    put("userId", session.profile.id.toInt())
                    put("type", mediaTypeKind.name)
                },
            )
            val response = aniListListApi.queryMediaListCollection(
                authorization = "Bearer ${session.accessToken}",
                request = request,
            )

            val firstError = response.errors?.firstOrNull()
            if (firstError != null) {
                return when (firstError.status) {
                    401 -> ProviderSyncResult.AuthExpired
                    429 -> ProviderSyncResult.RateLimited(DEFAULT_RETRY_AFTER_SECONDS)
                    else -> ProviderSyncResult.Failed(firstError.message ?: "AniList GraphQL error")
                }
            }

            val collection = response.data?.mediaListCollection
                ?: return ProviderSyncResult.Failed("Empty AniList collection response")

            val remoteScoreFormatRaw = collection.user?.mediaListOptions?.scoreFormat
                ?.takeIf { it.isNotBlank() }
            if (remoteScoreFormatRaw != null && remoteScoreFormatRaw != session.profile.scoreFormat) {
                sessionStore.updateAniListScoreFormat(remoteScoreFormatRaw)
            }
            val scoreFormat = AniListScoreFormat.fromRaw(
                remoteScoreFormatRaw ?: session.profile.scoreFormat,
            )

            val normalized = ListNormalizer.normalizeAniListCollection(
                collection = collection,
                scoreFormat = scoreFormat,
                mediaTypeKind = mediaTypeKind,
            )
            watchlistDao.replaceProviderEntriesPreservingPending(
                provider = AuthProvider.ANILIST,
                mediaTypeKind = mediaTypeKind,
                fetchedEntries = normalized,
            )
            ProviderSyncResult.Success
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (rateLimited: RateLimitException) {
            ProviderSyncResult.RateLimited(rateLimited.retryAfterSeconds)
        } catch (http: HttpException) {
            when (http.code()) {
                401 -> ProviderSyncResult.AuthExpired
                429 -> ProviderSyncResult.RateLimited(DEFAULT_RETRY_AFTER_SECONDS)
                else -> ProviderSyncResult.Failed("AniList HTTP ${http.code()}")
            }
        } catch (io: IOException) {
            ProviderSyncResult.Failed(io.message ?: "Network error")
        } catch (exception: Exception) {
            ProviderSyncResult.Failed(exception.message ?: "AniList sync failed")
        }
    }

    private suspend fun executeRemotePayload(
        provider: AuthProvider,
        mediaTypeKind: MediaTypeKind,
        providerMediaId: Long,
        payload: PendingMutationPayload,
    ): RemoteWriteResult = when (provider) {
        AuthProvider.MAL -> executeMalPayload(mediaTypeKind, providerMediaId, payload)
        AuthProvider.ANILIST -> executeAniListPayload(mediaTypeKind, providerMediaId, payload)
    }

    private suspend fun executeMalPayload(
        mediaTypeKind: MediaTypeKind,
        mediaId: Long,
        payload: PendingMutationPayload,
    ): RemoteWriteResult = try {
        when (payload) {
            is PendingMutationPayload.UpsertEntry -> {
                val (malStatus, malRepeating) = ListNormalizer.toMalStatus(
                    status = payload.userStatus,
                    isRewatching = payload.isRewatching,
                    mediaTypeKind = mediaTypeKind,
                )
                val malScore = ListNormalizer.normalized10ToMalInt(payload.scoreNormalized10)
                val malStartDate = payload.startedAtIso
                    ?.takeIf { payload.startedAtMode == DatePatchMode.SET }
                    ?.let(WatchDateRules::normalizeMalDateIso)
                val malFinishDate = payload.completedAtIso
                    ?.takeIf { payload.completedAtMode == DatePatchMode.SET }
                    ?.let(WatchDateRules::normalizeMalDateIso)
                val hasDateFields = malStartDate != null || malFinishDate != null

                suspend fun dispatchMalPatch(includeDates: Boolean): String? = when (mediaTypeKind) {
                    MediaTypeKind.ANIME -> executeWithMalAuthRetry { authorization ->
                        malListApi.updateListStatus(
                            authorization = authorization,
                            animeId = mediaId,
                            status = malStatus,
                            isRewatching = malRepeating,
                            score = malScore,
                            numWatchedEpisodes = payload.progress,
                            startDate = if (includeDates) malStartDate else null,
                            finishDate = if (includeDates) malFinishDate else null,
                        )
                    }.updatedAt

                    MediaTypeKind.MANGA -> executeWithMalAuthRetry { authorization ->
                        malListApi.updateMangaListStatus(
                            authorization = authorization,
                            mangaId = mediaId,
                            status = malStatus,
                            isRereading = malRepeating,
                            score = malScore,
                            numChaptersRead = payload.progress,
                            numVolumesRead = payload.progressVolumes,
                            startDate = if (includeDates) malStartDate else null,
                            finishDate = if (includeDates) malFinishDate else null,
                        )
                    }.updatedAt
                }

                val updatedAtRaw = try {
                    dispatchMalPatch(includeDates = true)
                } catch (http: HttpException) {
                    if (http.code() == 400 && hasDateFields) {
                        // Defensive 1-shot retry omitting date fields so progress/status never fail
                        // on MAL HTTP 400, while preserving the dates locally in Room.
                        dispatchMalPatch(includeDates = false)
                    } else {
                        throw http
                    }
                }
                val updatedSec = ListNormalizer.parseMalUpdatedAtEpochSec(updatedAtRaw)
                    .takeIf { it > 0L }
                RemoteWriteResult.Success(updatedAtEpochSec = updatedSec)
            }

            is PendingMutationPayload.DeleteEntry -> {
                val response = executeWithMalAuthRetry { authorization ->
                    when (mediaTypeKind) {
                        MediaTypeKind.ANIME -> malListApi.deleteListStatus(
                            authorization = authorization,
                            animeId = mediaId,
                        )

                        MediaTypeKind.MANGA -> malListApi.deleteMangaListStatus(
                            authorization = authorization,
                            mangaId = mediaId,
                        )
                    }
                }
                if (response.isSuccessful || response.code() == 404) {
                    RemoteWriteResult.Success()
                } else {
                    RemoteWriteResult.Failed(
                        reason = "MAL delete HTTP ${response.code()}",
                        retryAfterSeconds = if (response.code() == 429) DEFAULT_RETRY_AFTER_SECONDS else null,
                    )
                }
            }
        }
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (rateLimited: RateLimitException) {
        RemoteWriteResult.Failed(
            reason = "MAL rate limit",
            retryAfterSeconds = rateLimited.retryAfterSeconds,
        )
    } catch (http: HttpException) {
        RemoteWriteResult.Failed(
            reason = "MAL HTTP ${http.code()}",
            retryAfterSeconds = if (http.code() == 429) DEFAULT_RETRY_AFTER_SECONDS else null,
        )
    } catch (io: IOException) {
        RemoteWriteResult.Failed(reason = io.message ?: "Network error")
    } catch (exception: Exception) {
        RemoteWriteResult.Failed(reason = exception.message ?: "MAL update failed")
    }

    private suspend fun executeAniListPayload(
        mediaTypeKind: MediaTypeKind,
        mediaId: Long,
        payload: PendingMutationPayload,
    ): RemoteWriteResult {
        val session = sessionStore.currentSessions().anilistSession
            ?: return RemoteWriteResult.Failed(reason = "AniList session unavailable")
        val authorization = "Bearer ${session.accessToken}"

        return try {
            when (payload) {
                is PendingMutationPayload.UpsertEntry -> {
                    val aniListStatus = ListNormalizer.toAniListStatus(
                        status = payload.userStatus,
                        isRewatching = payload.isRewatching,
                    )
                    val format = AniListScoreFormat.fromRaw(session.profile.scoreFormat)
                    val scoreForAniList = ListNormalizer.normalized10ToAniListRaw(
                        normalized10 = payload.scoreNormalized10,
                        format = format,
                    )
                    val startedAtJson = WatchDateRules.toAniListFuzzyDateJson(
                        isoDate = payload.startedAtIso,
                        mode = payload.startedAtMode,
                    )
                    val completedAtJson = WatchDateRules.toAniListFuzzyDateJson(
                        isoDate = payload.completedAtIso,
                        mode = payload.completedAtMode,
                    )
                    val request = GraphQlVariablesRequest(
                        query = AniListListApi.SAVE_MEDIA_LIST_ENTRY_MUTATION,
                        variables = buildJsonObject {
                            put("mediaId", mediaId.toInt())
                            put("status", aniListStatus)
                            put("score", scoreForAniList)
                            put("progress", payload.progress)
                            if (mediaTypeKind == MediaTypeKind.MANGA) {
                                put("progressVolumes", payload.progressVolumes)
                            }
                            if (startedAtJson != null) {
                                put("startedAt", startedAtJson)
                            }
                            if (completedAtJson != null) {
                                put("completedAt", completedAtJson)
                            }
                        },
                    )
                    val response = aniListListApi.saveMediaListEntry(
                        authorization = authorization,
                        request = request,
                    )
                    val error = response.errors?.firstOrNull()
                    if (error != null) {
                        return RemoteWriteResult.Failed(
                            reason = error.message ?: "AniList mutation failed",
                            retryAfterSeconds = if (error.status == 429) DEFAULT_RETRY_AFTER_SECONDS else null,
                        )
                    }
                    val saved = response.data?.saveMediaListEntry
                    RemoteWriteResult.Success(
                        updatedEntryId = saved?.id,
                        updatedAtEpochSec = saved?.updatedAt?.takeIf { it > 0L },
                    )
                }

                is PendingMutationPayload.DeleteEntry -> {
                    val entryId = payload.providerListEntryId
                        ?: return RemoteWriteResult.Success()
                    val request = GraphQlVariablesRequest(
                        query = AniListListApi.DELETE_MEDIA_LIST_ENTRY_MUTATION,
                        variables = buildJsonObject {
                            put("id", entryId.toInt())
                        },
                    )
                    val response = aniListListApi.deleteMediaListEntry(
                        authorization = authorization,
                        request = request,
                    )
                    val error = response.errors?.firstOrNull()
                    if (error != null && error.status != 404) {
                        return RemoteWriteResult.Failed(
                            reason = error.message ?: "AniList delete failed",
                            retryAfterSeconds = if (error.status == 429) DEFAULT_RETRY_AFTER_SECONDS else null,
                        )
                    }
                    RemoteWriteResult.Success()
                }
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (rateLimited: RateLimitException) {
            RemoteWriteResult.Failed(
                reason = "AniList rate limit",
                retryAfterSeconds = rateLimited.retryAfterSeconds,
            )
        } catch (http: HttpException) {
            RemoteWriteResult.Failed(
                reason = "AniList HTTP ${http.code()}",
                retryAfterSeconds = if (http.code() == 429) DEFAULT_RETRY_AFTER_SECONDS else null,
            )
        } catch (io: IOException) {
            RemoteWriteResult.Failed(reason = io.message ?: "Network error")
        } catch (exception: Exception) {
            RemoteWriteResult.Failed(reason = exception.message ?: "AniList update failed")
        }
    }

    private suspend fun <T> executeWithMalAuthRetry(
        block: suspend (authorization: String) -> T,
    ): T = authRepository.withMalAuthRetry(block)

    private suspend fun enqueuePendingMutation(
        provider: AuthProvider,
        mediaTypeKind: MediaTypeKind,
        providerMediaId: Long,
        payload: PendingMutationPayload,
        reason: String,
        retryAfterSeconds: Int?,
    ) {
        val existing = watchlistDao.getPendingMutation(provider, mediaTypeKind, providerMediaId)
        val now = clockMillis()
        val encoded = json.encodeToString(PendingMutationPayload.serializer(), payload)
        val nextRetryMillis = if (retryAfterSeconds != null) {
            now + (retryAfterSeconds * 1000L)
        } else {
            0L
        }
        watchlistDao.insertOrReplacePendingMutation(
            PendingMutationEntity(
                id = existing?.id ?: 0L,
                provider = provider,
                mediaTypeKind = mediaTypeKind,
                providerMediaId = providerMediaId,
                payloadJson = encoded,
                retryCount = existing?.retryCount ?: 0,
                lastError = reason,
                createdAt = existing?.createdAt ?: now,
                nextRetryAfterMillis = nextRetryMillis,
            ),
        )
    }

    private suspend fun notifyAnimeWatchlistChangedSafe() {
        runCatching { onAnimeWatchlistChanged() }
    }

    private suspend fun currentAniListScoreFormat(): AniListScoreFormat =
        AniListScoreFormat.fromRaw(sessionStore.currentSessions().anilistSession?.profile?.scoreFormat)

    private fun classifyDispatchResult(
        succeeded: Set<AuthProvider>,
        queued: Set<AuthProvider>,
        retryAfterSeconds: Int?,
    ): MutationDispatchResult = when {
        queued.isEmpty() -> MutationDispatchResult.Synced
        succeeded.isNotEmpty() -> MutationDispatchResult.PartiallyQueued(
            succeededProviders = succeeded,
            queuedProviders = queued,
            retryAfterSeconds = retryAfterSeconds,
        )

        else -> MutationDispatchResult.QueuedOffline(
            queuedProviders = queued,
            retryAfterSeconds = retryAfterSeconds,
        )
    }

    private fun computeBackoffSeconds(retryCount: Int): Int {
        val clampedShift = retryCount.coerceIn(0, 4)
        return (5 * (1 shl clampedShift)).coerceAtMost(MAX_BACKOFF_SECONDS)
    }

    private sealed interface ProviderSyncResult {
        data object Success : ProviderSyncResult
        data class RateLimited(val retryAfterSeconds: Int) : ProviderSyncResult
        data object AuthExpired : ProviderSyncResult
        data class Failed(val reason: String) : ProviderSyncResult
    }

    private sealed interface RemoteWriteResult {
        data class Success(
            val updatedEntryId: Long? = null,
            val updatedAtEpochSec: Long? = null,
        ) : RemoteWriteResult

        data class Failed(
            val reason: String,
            val retryAfterSeconds: Int? = null,
        ) : RemoteWriteResult
    }

    private companion object {
        const val MAX_MAL_PAGES = 100
        const val DEFAULT_RETRY_AFTER_SECONDS = 30
        const val MAX_BACKOFF_SECONDS = 120
    }
}
