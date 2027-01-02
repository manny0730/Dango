package com.manny0730.dango.data.list

import com.manny0730.dango.core.database.DatePatchMode
import com.manny0730.dango.core.database.ProviderAnimeEntryEntity
import com.manny0730.dango.core.database.UnifiedWatchStatus
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

sealed interface DateOverride {
    data object Auto : DateOverride
    data class Set(val isoDate: String) : DateOverride
    data object Clear : DateOverride
}

data class ResolvedWatchDates(
    val startedAtIso: String?,
    val startedAtMode: DatePatchMode,
    val completedAtIso: String?,
    val completedAtMode: DatePatchMode,
)

object WatchDateRules {

    private val ISO_DATE_REGEX = Regex("^\\d{4}-\\d{2}-\\d{2}$")

    fun parseIsoDate(raw: String?): LocalDate? {
        val trimmed = raw?.trim() ?: return null
        if (!ISO_DATE_REGEX.matches(trimmed)) return null
        return runCatching { LocalDate.parse(trimmed, DateTimeFormatter.ISO_LOCAL_DATE) }
            .getOrNull()
    }

    /**
     * Parses full `YYYY-MM-DD` dates from MAL, gracefully returning `null` for partial or invalid
     * strings (e.g., `"2026"`, `"2026-04"`, `"0000-00-00"`).
     */
    fun normalizeMalDateIso(raw: String?): String? = parseIsoDate(raw)?.toString()

    /**
     * Converts an AniList `FuzzyDate` (`year`, `month`, `day`) into `"YYYY-MM-DD"` only when all
     * three components are present and form a valid calendar date.
     */
    fun fromAniListFuzzyDate(year: Int?, month: Int?, day: Int?): String? {
        if (year == null || month == null || day == null) return null
        if (year <= 0 || month !in 1..12 || day !in 1..31) return null
        return runCatching { LocalDate.of(year, month, day).toString() }.getOrNull()
    }

    /**
     * Builds the `FuzzyDateInput` JSON object for AniList `SaveMediaListEntry`:
     * - [DatePatchMode.UNCHANGED] -> `null` (caller omits the variable entirely).
     * - [DatePatchMode.SET] -> `{"year":2027,"month":1,"day":1}`.
     * - [DatePatchMode.CLEAR] -> explicit `{"year":null,"month":null,"day":null}` using [JsonNull]
     *   so `explicitNulls = false` never strips the nulls into `{}`.
     */
    fun toAniListFuzzyDateJson(
        isoDate: String?,
        mode: DatePatchMode,
    ): JsonObject? = when (mode) {
        DatePatchMode.UNCHANGED -> null
        DatePatchMode.CLEAR -> buildJsonObject {
            put("year", JsonNull)
            put("month", JsonNull)
            put("day", JsonNull)
        }

        DatePatchMode.SET -> {
            val parsed = parseIsoDate(isoDate) ?: return null
            buildJsonObject {
                put("year", parsed.year)
                put("month", parsed.monthValue)
                put("day", parsed.dayOfMonth)
            }
        }
    }

    /**
     * Converts `"YYYY-MM-DD"` into UTC-midnight epoch milliseconds as required by Material 3's
     * `DatePickerState`, preventing negative UTC offsets from shifting dates back by one day.
     */
    fun isoToDatePickerUtcMillis(isoDate: String?): Long? =
        parseIsoDate(isoDate)?.atStartOfDay(ZoneOffset.UTC)?.toInstant()?.toEpochMilli()

    fun datePickerUtcMillisToIso(utcMillis: Long?): String? =
        utcMillis?.let { Instant.ofEpochMilli(it).atZone(ZoneOffset.UTC).toLocalDate().toString() }

    fun formatDisplayDate(
        isoDate: String?,
        locale: Locale = Locale.getDefault(),
    ): String? {
        val parsed = parseIsoDate(isoDate) ?: return null
        return parsed.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withLocale(locale))
    }

    /**
     * Resolves initial start/finish dates for newly added catalog entries (Discover, Schedule,
     * or `Sync & link` opposite-provider additions).
     */
    fun resolveForNewEntry(
        initialStatus: UnifiedWatchStatus,
        todayIso: String,
        isRewatching: Boolean = false,
        inheritedStartedAt: String? = null,
        inheritedCompletedAt: String? = null,
        autoStampDates: Boolean = true,
    ): ResolvedWatchDates {
        val validInheritedStart = normalizeMalDateIso(inheritedStartedAt)
        val validInheritedFinish = normalizeMalDateIso(inheritedCompletedAt)

        val startedAt = when {
            validInheritedStart != null -> validInheritedStart
            !autoStampDates || isRewatching -> null
            initialStatus == UnifiedWatchStatus.WATCHING -> todayIso
            initialStatus == UnifiedWatchStatus.COMPLETED -> todayIso
            else -> null
        }
        val completedAt = when {
            validInheritedFinish != null -> validInheritedFinish
            !autoStampDates || isRewatching -> null
            initialStatus == UnifiedWatchStatus.COMPLETED -> todayIso
            else -> null
        }

        return ResolvedWatchDates(
            startedAtIso = startedAt,
            startedAtMode = if (startedAt != null) DatePatchMode.SET else DatePatchMode.UNCHANGED,
            completedAtIso = completedAt,
            completedAtMode = if (completedAt != null) DatePatchMode.SET else DatePatchMode.UNCHANGED,
        )
    }

    /**
     * Resolves start/finish dates and remote patch modes for updates to an existing entry.
     * Explicit [DateOverride.Clear] / [DateOverride.Set] from Quick Edit always take precedence
     * over automatic stamping.
     */
    fun resolveForExistingEntry(
        existingStartedAt: String?,
        existingCompletedAt: String?,
        previousStatus: UnifiedWatchStatus,
        previousProgress: Int,
        targetStatus: UnifiedWatchStatus,
        targetProgress: Int,
        targetIsRewatching: Boolean,
        todayIso: String,
        startedAtOverride: DateOverride = DateOverride.Auto,
        completedAtOverride: DateOverride = DateOverride.Auto,
        autoStampDates: Boolean = true,
    ): ResolvedWatchDates {
        val normalizedExistingStart = normalizeMalDateIso(existingStartedAt)
        val normalizedExistingFinish = normalizeMalDateIso(existingCompletedAt)

        val enteringWatchingFromPlan =
            targetStatus == UnifiedWatchStatus.WATCHING &&
                previousStatus == UnifiedWatchStatus.PLAN_TO_WATCH
        val startingProgressFromZero =
            targetStatus == UnifiedWatchStatus.WATCHING &&
                previousProgress == 0 &&
                targetProgress > 0
        val transitioningToCompleted =
            targetStatus == UnifiedWatchStatus.COMPLETED &&
                previousStatus != UnifiedWatchStatus.COMPLETED

        val targetStartedAt = when (startedAtOverride) {
            DateOverride.Clear -> null
            is DateOverride.Set -> normalizeMalDateIso(startedAtOverride.isoDate)
            DateOverride.Auto -> when {
                normalizedExistingStart != null -> normalizedExistingStart
                !autoStampDates || targetIsRewatching -> null
                enteringWatchingFromPlan || startingProgressFromZero || transitioningToCompleted -> todayIso
                else -> null
            }
        }

        val targetCompletedAt = when (completedAtOverride) {
            DateOverride.Clear -> null
            is DateOverride.Set -> normalizeMalDateIso(completedAtOverride.isoDate)
            DateOverride.Auto -> when {
                normalizedExistingFinish != null -> normalizedExistingFinish
                !autoStampDates || targetIsRewatching -> null
                transitioningToCompleted -> todayIso
                else -> null
            }
        }

        return ResolvedWatchDates(
            startedAtIso = targetStartedAt,
            startedAtMode = computePatchMode(normalizedExistingStart, targetStartedAt),
            completedAtIso = targetCompletedAt,
            completedAtMode = computePatchMode(normalizedExistingFinish, targetCompletedAt),
        )
    }

    /**
     * Computes exact patch modes needed to roll back [currentEntry] to [previousEntry] on Undo,
     * clearing any newly auto-stamped date remotely if the previous entry had `null`.
     */
    fun resolveForUndo(
        currentEntry: ProviderAnimeEntryEntity?,
        previousEntry: ProviderAnimeEntryEntity,
        wasDelete: Boolean,
    ): ResolvedWatchDates {
        val prevStart = normalizeMalDateIso(previousEntry.startedAtIso)
        val prevFinish = normalizeMalDateIso(previousEntry.completedAtIso)

        if (wasDelete || currentEntry == null) {
            return ResolvedWatchDates(
                startedAtIso = prevStart,
                startedAtMode = if (prevStart != null) DatePatchMode.SET else DatePatchMode.UNCHANGED,
                completedAtIso = prevFinish,
                completedAtMode = if (prevFinish != null) DatePatchMode.SET else DatePatchMode.UNCHANGED,
            )
        }

        val currStart = normalizeMalDateIso(currentEntry.startedAtIso)
        val currFinish = normalizeMalDateIso(currentEntry.completedAtIso)
        return ResolvedWatchDates(
            startedAtIso = prevStart,
            startedAtMode = computePatchMode(currStart, prevStart),
            completedAtIso = prevFinish,
            completedAtMode = computePatchMode(currFinish, prevFinish),
        )
    }

    /**
     * Computes pre-filled start and finish dates when max-episode auto-complete opens Quick Edit.
     */
    fun prefillDatesForMaxCompletion(
        existingStartedAt: String?,
        existingCompletedAt: String?,
        isRewatching: Boolean,
        todayIso: String,
        autoStampDates: Boolean = true,
    ): Pair<String?, String?> {
        val start = normalizeMalDateIso(existingStartedAt)
        val finish = normalizeMalDateIso(existingCompletedAt)
        if (!autoStampDates || isRewatching) return start to finish
        return (start ?: todayIso) to (finish ?: todayIso)
    }

    fun computePatchMode(previousIso: String?, targetIso: String?): DatePatchMode = when {
        previousIso == targetIso -> DatePatchMode.UNCHANGED
        targetIso != null -> DatePatchMode.SET
        else -> DatePatchMode.CLEAR
    }
}
