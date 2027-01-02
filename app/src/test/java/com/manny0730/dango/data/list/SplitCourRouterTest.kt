package com.manny0730.dango.data.list

import com.manny0730.dango.core.database.MediaTypeKind
import com.manny0730.dango.core.database.ProviderAnimeEntryEntity
import com.manny0730.dango.core.database.UnifiedWatchStatus
import com.manny0730.dango.core.security.AuthProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SplitCourRouterTest {

    @Test
    fun mangaSinglePartUpdate_routesChaptersAndClampsVolumes() {
        val malManga = ProviderAnimeEntryEntity(
            provider = AuthProvider.MAL,
            mediaTypeKind = MediaTypeKind.MANGA,
            providerMediaId = 2L,
            idMal = 2L,
            titleRomaji = "Berserk",
            totalEpisodes = 376,
            totalVolumes = 42,
            userStatus = UnifiedWatchStatus.WATCHING,
            progress = 100,
            progressVolumes = 12,
            scoreRaw = 9.0,
            scoreNormalized10 = 9.0,
        )
        val item = ReconciledWatchlistItem(
            groupId = "single:MANGA:MAL:2",
            mediaTypeKind = MediaTypeKind.MANGA,
            displayTitle = "Berserk",
            coverUrl = null,
            effectiveStatus = UnifiedWatchStatus.WATCHING,
            effectiveProgress = 100,
            effectiveTotalEpisodes = 376,
            effectiveProgressVolumes = 12,
            effectiveTotalVolumes = 42,
            effectiveScoreNormalized10 = 9.0,
            effectiveIsRewatching = false,
            updatedAtEpochSec = 100L,
            primaryDisplayProvider = AuthProvider.MAL,
            malParts = listOf(LinkedProviderPart(entry = malManga)),
            anilistParts = emptyList(),
            mismatch = null,
            isManualOverride = false,
            isExplicitlyUnlinked = false,
            hasPendingSync = false,
            singleSourceProvider = AuthProvider.MAL,
        )

        val plans = SplitCourRouter.planGroupUpdate(
            item = item,
            targetProgress = 101,
            targetStatus = UnifiedWatchStatus.WATCHING,
            targetScoreNormalized10 = 9.0,
            targetIsRewatching = false,
            targetProgressVolumes = 50,
        )

        assertEquals(1, plans.size)
        val plan = plans.single()
        assertEquals(MediaTypeKind.MANGA, plan.mediaTypeKind)
        assertEquals(101, plan.targetProgress)
        assertEquals(42, plan.targetProgressVolumes)
    }

    @Test
    fun crossingSplitCourBoundary_12To13_completesPart1AndStartsPart2AtEpisode1() {
        val item = buildChainedItem(
            malPart1Progress = 12,
            malPart1Status = UnifiedWatchStatus.WATCHING,
            malPart2Progress = 0,
            malPart2Status = UnifiedWatchStatus.PLAN_TO_WATCH,
            alProgress = 12,
            alStatus = UnifiedWatchStatus.WATCHING,
        )

        val plans = SplitCourRouter.planGroupUpdate(
            item = item,
            targetProgress = 13,
            targetStatus = UnifiedWatchStatus.WATCHING,
            targetScoreNormalized10 = 8.0,
            targetIsRewatching = false,
        )

        val alPlan = plans.first { it.provider == AuthProvider.ANILIST }
        assertEquals(146065L, alPlan.providerMediaId)
        assertEquals(13, alPlan.targetProgress)
        assertEquals(UnifiedWatchStatus.WATCHING, alPlan.targetStatus)

        val malPart1Plan = plans.first { it.provider == AuthProvider.MAL && it.providerMediaId == 51179L }
        assertEquals(12, malPart1Plan.targetProgress)
        assertEquals(UnifiedWatchStatus.COMPLETED, malPart1Plan.targetStatus)

        val malPart2Plan = plans.first { it.provider == AuthProvider.MAL && it.providerMediaId == 55888L }
        assertEquals(1, malPart2Plan.targetProgress)
        assertEquals(UnifiedWatchStatus.WATCHING, malPart2Plan.targetStatus)
    }

    @Test
    fun midCourIncrement_13To14_skipsUnchangedMalPart1() {
        val item = buildChainedItem(
            malPart1Progress = 12,
            malPart1Status = UnifiedWatchStatus.COMPLETED,
            malPart2Progress = 1,
            malPart2Status = UnifiedWatchStatus.WATCHING,
            alProgress = 13,
            alStatus = UnifiedWatchStatus.WATCHING,
        )

        val plans = SplitCourRouter.planGroupUpdate(
            item = item,
            targetProgress = 14,
            targetStatus = UnifiedWatchStatus.WATCHING,
            targetScoreNormalized10 = 8.0,
            targetIsRewatching = false,
        )

        assertEquals(2, plans.size)
        assertNull(plans.firstOrNull { it.provider == AuthProvider.MAL && it.providerMediaId == 51179L })

        val malPart2Plan = plans.first { it.provider == AuthProvider.MAL && it.providerMediaId == 55888L }
        assertEquals(2, malPart2Plan.targetProgress)
        assertEquals(UnifiedWatchStatus.WATCHING, malPart2Plan.targetStatus)

        val alPlan = plans.first { it.provider == AuthProvider.ANILIST }
        assertEquals(14, alPlan.targetProgress)
    }

    @Test
    fun decrementAcrossBoundary_13To12_rollsBackPart2ToZeroPlanToWatch() {
        val item = buildChainedItem(
            malPart1Progress = 12,
            malPart1Status = UnifiedWatchStatus.COMPLETED,
            malPart2Progress = 1,
            malPart2Status = UnifiedWatchStatus.WATCHING,
            alProgress = 13,
            alStatus = UnifiedWatchStatus.WATCHING,
        )

        val plans = SplitCourRouter.planGroupUpdate(
            item = item,
            targetProgress = 12,
            targetStatus = UnifiedWatchStatus.WATCHING,
            targetScoreNormalized10 = 8.0,
            targetIsRewatching = false,
        )

        val alPlan = plans.first { it.provider == AuthProvider.ANILIST }
        assertEquals(12, alPlan.targetProgress)
        assertEquals(UnifiedWatchStatus.WATCHING, alPlan.targetStatus)

        val malPart1Plan = plans.first { it.provider == AuthProvider.MAL && it.providerMediaId == 51179L }
        assertEquals(12, malPart1Plan.targetProgress)
        assertEquals(UnifiedWatchStatus.WATCHING, malPart1Plan.targetStatus)

        val malPart2Plan = plans.first { it.provider == AuthProvider.MAL && it.providerMediaId == 55888L }
        assertEquals(0, malPart2Plan.targetProgress)
        assertEquals(UnifiedWatchStatus.PLAN_TO_WATCH, malPart2Plan.targetStatus)
    }

    private fun buildChainedItem(
        malPart1Progress: Int,
        malPart1Status: UnifiedWatchStatus,
        malPart2Progress: Int,
        malPart2Status: UnifiedWatchStatus,
        alProgress: Int,
        alStatus: UnifiedWatchStatus,
    ): ReconciledWatchlistItem {
        val mal1 = ProviderAnimeEntryEntity(
            provider = AuthProvider.MAL,
            providerMediaId = 51179L,
            idMal = 51179L,
            titleRomaji = "Show Part 1",
            totalEpisodes = 12,
            userStatus = malPart1Status,
            progress = malPart1Progress,
            scoreRaw = 8.0,
            scoreNormalized10 = 8.0,
        )
        val mal2 = ProviderAnimeEntryEntity(
            provider = AuthProvider.MAL,
            providerMediaId = 55888L,
            idMal = 55888L,
            titleRomaji = "Show Part 2",
            totalEpisodes = 12,
            userStatus = malPart2Status,
            progress = malPart2Progress,
            scoreRaw = 0.0,
            scoreNormalized10 = 0.0,
        )
        val al = ProviderAnimeEntryEntity(
            provider = AuthProvider.ANILIST,
            providerMediaId = 146065L,
            idMal = 51179L,
            titleRomaji = "Show",
            totalEpisodes = 24,
            userStatus = alStatus,
            progress = alProgress,
            scoreRaw = 8.0,
            scoreNormalized10 = 8.0,
        )
        return ReconciledWatchlistItem(
            groupId = "manual:mt2",
            displayTitle = "Show",
            coverUrl = null,
            effectiveStatus = alStatus,
            effectiveProgress = alProgress,
            effectiveTotalEpisodes = 24,
            effectiveScoreNormalized10 = 8.0,
            effectiveIsRewatching = false,
            updatedAtEpochSec = 100L,
            primaryDisplayProvider = AuthProvider.ANILIST,
            malParts = listOf(
                LinkedProviderPart(entry = mal1, sequenceOrder = 0, episodeOffset = 0, episodeSpan = 12),
                LinkedProviderPart(entry = mal2, sequenceOrder = 1, episodeOffset = 12, episodeSpan = 12),
            ),
            anilistParts = listOf(
                LinkedProviderPart(entry = al, sequenceOrder = 0, episodeOffset = 0, episodeSpan = 24),
            ),
            mismatch = null,
            isManualOverride = true,
            isExplicitlyUnlinked = false,
            hasPendingSync = false,
            singleSourceProvider = null,
        )
    }
}
