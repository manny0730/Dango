package com.manny0730.dango.data.list

import com.manny0730.dango.core.database.DatePatchMode
import com.manny0730.dango.core.database.MediaTypeKind
import com.manny0730.dango.core.database.ProviderAnimeEntryEntity
import com.manny0730.dango.core.database.UnifiedWatchStatus
import com.manny0730.dango.core.network.NetworkFactory
import com.manny0730.dango.core.security.AuthProvider
import java.time.LocalDate
import java.time.ZoneOffset
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WatchDateRulesTest {

    @Test
    fun malAndAniListDateParsers_handleFullDatesAndGracefullyIgnorePartialOrInvalid() {
        assertEquals("2027-01-01", WatchDateRules.normalizeMalDateIso("2027-01-01"))
        assertNull(WatchDateRules.normalizeMalDateIso("2027-01"))
        assertNull(WatchDateRules.normalizeMalDateIso("2027"))
        assertNull(WatchDateRules.normalizeMalDateIso("0000-00-00"))
        assertNull(WatchDateRules.normalizeMalDateIso("2027-02-30"))
        assertNull(WatchDateRules.normalizeMalDateIso(null))

        assertEquals("2026-11-09", WatchDateRules.fromAniListFuzzyDate(2026, 11, 9))
        assertNull(WatchDateRules.fromAniListFuzzyDate(2026, 11, null))
        assertNull(WatchDateRules.fromAniListFuzzyDate(2026, null, null))
        assertNull(WatchDateRules.fromAniListFuzzyDate(2026, 0, 5))
        assertNull(WatchDateRules.fromAniListFuzzyDate(2026, 2, 31))
    }

    @Test
    fun aniListFuzzyDateJson_encodesSetClearWithExplicitNullsAndOmitsUnchanged() {
        // UNCHANGED -> null (caller omits variable from GraphQL variables JSON)
        assertNull(WatchDateRules.toAniListFuzzyDateJson("2027-01-01", DatePatchMode.UNCHANGED))

        // SET -> {"year":2027,"month":1,"day":1}
        val setJson = WatchDateRules.toAniListFuzzyDateJson("2027-01-01", DatePatchMode.SET)!!
        assertEquals(
            """{"year":2027,"month":1,"day":1}""",
            NetworkFactory.sharedJson.encodeToString(JsonObject.serializer(), setJson),
        )

        // CLEAR -> explicit {"year":null,"month":null,"day":null} even with explicitNulls = false!
        val clearJson = WatchDateRules.toAniListFuzzyDateJson(null, DatePatchMode.CLEAR)!!
        val wrapped = buildJsonObject {
            put("mediaId", 154587)
            put("startedAt", clearJson)
        }
        val wire = NetworkFactory.sharedJson.encodeToString(JsonObject.serializer(), wrapped)
        assertTrue(
            "Expected explicit null fields in wire JSON, got: $wire",
            wire.contains(""""startedAt":{"year":null,"month":null,"day":null}"""),
        )
        assertFalse(wire.contains(""""startedAt":{}"""))
    }

    @Test
    fun datePickerUtcMillisRoundTrip_preservesExactCalendarDayWithoutTimezoneDrift() {
        val iso = "2027-01-01"
        val millis = WatchDateRules.isoToDatePickerUtcMillis(iso)!!
        assertEquals(
            LocalDate.of(2027, 1, 1).atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli(),
            millis,
        )
        assertEquals(iso, WatchDateRules.datePickerUtcMillisToIso(millis))
        assertNull(WatchDateRules.isoToDatePickerUtcMillis("invalid"))
        assertNull(WatchDateRules.datePickerUtcMillisToIso(null))
    }

    @Test
    fun resolveForNewEntry_stampsWatchingAndCompletedAndLeavesPlanToWatchNull() {
        val today = "2027-01-01"

        val planning = WatchDateRules.resolveForNewEntry(UnifiedWatchStatus.PLAN_TO_WATCH, today)
        assertNull(planning.startedAtIso)
        assertEquals(DatePatchMode.UNCHANGED, planning.startedAtMode)
        assertNull(planning.completedAtIso)
        assertEquals(DatePatchMode.UNCHANGED, planning.completedAtMode)

        val watching = WatchDateRules.resolveForNewEntry(UnifiedWatchStatus.WATCHING, today)
        assertEquals(today, watching.startedAtIso)
        assertEquals(DatePatchMode.SET, watching.startedAtMode)
        assertNull(watching.completedAtIso)
        assertEquals(DatePatchMode.UNCHANGED, watching.completedAtMode)

        val completed = WatchDateRules.resolveForNewEntry(UnifiedWatchStatus.COMPLETED, today)
        assertEquals(today, completed.startedAtIso)
        assertEquals(DatePatchMode.SET, completed.startedAtMode)
        assertEquals(today, completed.completedAtIso)
        assertEquals(DatePatchMode.SET, completed.completedAtMode)
    }

    @Test
    fun resolveForExistingEntry_respectsAutoStampPreserveRewatchAndExplicitClear() {
        val today = "2027-01-01"

        // PLAN_TO_WATCH -> WATCHING stamps startedAtIso.
        val started = WatchDateRules.resolveForExistingEntry(
            existingStartedAt = null,
            existingCompletedAt = null,
            previousStatus = UnifiedWatchStatus.PLAN_TO_WATCH,
            previousProgress = 0,
            targetStatus = UnifiedWatchStatus.WATCHING,
            targetProgress = 1,
            targetIsRewatching = false,
            todayIso = today,
        )
        assertEquals(today, started.startedAtIso)
        assertEquals(DatePatchMode.SET, started.startedAtMode)
        assertNull(started.completedAtIso)
        assertEquals(DatePatchMode.UNCHANGED, started.completedAtMode)

        // ON_HOLD -> WATCHING preserves earlier start date without overwriting.
        val resumed = WatchDateRules.resolveForExistingEntry(
            existingStartedAt = "2026-04-10",
            existingCompletedAt = null,
            previousStatus = UnifiedWatchStatus.ON_HOLD,
            previousProgress = 5,
            targetStatus = UnifiedWatchStatus.WATCHING,
            targetProgress = 6,
            targetIsRewatching = false,
            todayIso = today,
        )
        assertEquals("2026-04-10", resumed.startedAtIso)
        assertEquals(DatePatchMode.UNCHANGED, resumed.startedAtMode)
        assertNull(resumed.completedAtIso)
        assertEquals(DatePatchMode.UNCHANGED, resumed.completedAtMode)

        // WATCHING -> COMPLETED stamps finish date AND empty start date.
        val finished = WatchDateRules.resolveForExistingEntry(
            existingStartedAt = null,
            existingCompletedAt = null,
            previousStatus = UnifiedWatchStatus.WATCHING,
            previousProgress = 11,
            targetStatus = UnifiedWatchStatus.COMPLETED,
            targetProgress = 12,
            targetIsRewatching = false,
            todayIso = today,
        )
        assertEquals(today, finished.startedAtIso)
        assertEquals(DatePatchMode.SET, finished.startedAtMode)
        assertEquals(today, finished.completedAtIso)
        assertEquals(DatePatchMode.SET, finished.completedAtMode)

        // Score-only edit on already COMPLETED preserves existing dates untouched.
        val scoreEdit = WatchDateRules.resolveForExistingEntry(
            existingStartedAt = "2025-10-01",
            existingCompletedAt = "2025-12-25",
            previousStatus = UnifiedWatchStatus.COMPLETED,
            previousProgress = 12,
            targetStatus = UnifiedWatchStatus.COMPLETED,
            targetProgress = 12,
            targetIsRewatching = false,
            todayIso = today,
        )
        assertEquals("2025-10-01", scoreEdit.startedAtIso)
        assertEquals(DatePatchMode.UNCHANGED, scoreEdit.startedAtMode)
        assertEquals("2025-12-25", scoreEdit.completedAtIso)
        assertEquals(DatePatchMode.UNCHANGED, scoreEdit.completedAtMode)

        // Rewatching never stamps or overwrites original dates.
        val rewatching = WatchDateRules.resolveForExistingEntry(
            existingStartedAt = "2024-01-05",
            existingCompletedAt = "2024-03-20",
            previousStatus = UnifiedWatchStatus.COMPLETED,
            previousProgress = 12,
            targetStatus = UnifiedWatchStatus.WATCHING,
            targetProgress = 1,
            targetIsRewatching = true,
            todayIso = today,
        )
        assertEquals("2024-01-05", rewatching.startedAtIso)
        assertEquals(DatePatchMode.UNCHANGED, rewatching.startedAtMode)
        assertEquals("2024-03-20", rewatching.completedAtIso)
        assertEquals(DatePatchMode.UNCHANGED, rewatching.completedAtMode)

        // Explicit Clear wins over auto-stamping even when transitioning to COMPLETED.
        val explicitClear = WatchDateRules.resolveForExistingEntry(
            existingStartedAt = "2026-12-01",
            existingCompletedAt = null,
            previousStatus = UnifiedWatchStatus.WATCHING,
            previousProgress = 11,
            targetStatus = UnifiedWatchStatus.COMPLETED,
            targetProgress = 12,
            targetIsRewatching = false,
            todayIso = today,
            startedAtOverride = DateOverride.Clear,
            completedAtOverride = DateOverride.Clear,
        )
        assertNull(explicitClear.startedAtIso)
        assertEquals(DatePatchMode.CLEAR, explicitClear.startedAtMode)
        assertNull(explicitClear.completedAtIso)
        assertEquals(DatePatchMode.UNCHANGED, explicitClear.completedAtMode)
    }

    @Test
    fun resolveForUndo_emitsClearForNewlyStampedDateAndSetForRestoredDate() {
        val previous = ProviderAnimeEntryEntity(
            provider = AuthProvider.ANILIST,
            mediaTypeKind = MediaTypeKind.ANIME,
            providerMediaId = 154587L,
            idMal = 52991L,
            titleRomaji = "Frieren",
            userStatus = UnifiedWatchStatus.PLAN_TO_WATCH,
            progress = 0,
            scoreRaw = 0.0,
            scoreNormalized10 = 0.0,
            startedAtIso = null,
            completedAtIso = null,
        )
        val afterStamp = previous.copy(
            userStatus = UnifiedWatchStatus.WATCHING,
            progress = 1,
            startedAtIso = "2027-01-01",
        )
        val undoDates = WatchDateRules.resolveForUndo(
            currentEntry = afterStamp,
            previousEntry = previous,
            wasDelete = false,
        )
        assertNull(undoDates.startedAtIso)
        assertEquals(DatePatchMode.CLEAR, undoDates.startedAtMode)
        assertNull(undoDates.completedAtIso)
        assertEquals(DatePatchMode.UNCHANGED, undoDates.completedAtMode)
    }
}
