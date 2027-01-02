package com.manny0730.dango.data.schedule

import com.manny0730.dango.core.database.MediaTypeKind
import com.manny0730.dango.core.database.ProviderAnimeEntryEntity
import com.manny0730.dango.core.preferences.TitleLanguagePreference
import com.manny0730.dango.core.security.AuthProvider
import com.manny0730.dango.data.list.WatchlistMode
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale

object AiringScheduleGrouper {

    const val DAYS_BEFORE_TODAY = 1
    const val DAYS_AFTER_TODAY = 6
    const val SCHEDULE_DAY_COUNT = DAYS_BEFORE_TODAY + 1 + DAYS_AFTER_TODAY
    const val DEFAULT_TODAY_INDEX = DAYS_BEFORE_TODAY

    /**
     * Groups airing schedule entries into 8 local-timezone day buckets starting at Yesterday
     * (`today - 1`) through `today + 6`, matching each item against Room's cached Anime entries
     * for the active [mode] (including `idMal` matching for [WatchlistMode.MAL_ONLY] and
     * [WatchlistMode.MERGED]).
     */
    fun buildScheduleBuckets(
        entries: List<RawAiringScheduleEntry>,
        localAnimeEntries: List<ProviderAnimeEntryEntity>,
        mode: WatchlistMode?,
        today: LocalDate,
        zoneId: ZoneId,
        titleLanguage: TitleLanguagePreference = TitleLanguagePreference.ENGLISH,
    ): List<ScheduleDayBucket> {
        val index = if (mode != null) {
            TrackedAnimeIndex.build(localAnimeEntries, allowedProvidersForMode(mode))
        } else {
            null
        }

        val dayDates = List(SCHEDULE_DAY_COUNT) { idx ->
            today.plusDays((idx - DAYS_BEFORE_TODAY).toLong())
        }
        val entriesByDay = HashMap<LocalDate, MutableList<ScheduleEntryUi>>(SCHEDULE_DAY_COUNT)
        for (day in dayDates) {
            entriesByDay[day] = ArrayList()
        }

        for (raw in entries) {
            val localDate = Instant.ofEpochSecond(raw.airingAtEpochSec)
                .atZone(zoneId)
                .toLocalDate()
            val bucket = entriesByDay[localDate] ?: continue
            val match = index?.match(raw)
            bucket.add(
                ScheduleEntryUi(
                    raw = raw,
                    isTracked = match != null,
                    trackedStatus = match?.status,
                    trackedProgress = match?.progress,
                    trackedProviders = match?.providers.orEmpty(),
                ),
            )
        }

        val entryComparator = compareBy<ScheduleEntryUi> { it.raw.airingAtEpochSec }
            .thenBy { it.raw.resolveTitle(titleLanguage).lowercase(Locale.ROOT) }
            .thenBy { it.raw.scheduleId }

        return dayDates.mapIndexed { idx, date ->
            val sorted = entriesByDay[date].orEmpty().sortedWith(entryComparator)
            ScheduleDayBucket(
                date = date,
                isYesterday = idx == 0,
                isToday = idx == DEFAULT_TODAY_INDEX,
                entries = sorted,
                hasTrackedWatchOrPlan = sorted.any { it.isWatchOrPlan },
            )
        }
    }

    fun filterEntries(
        entries: List<ScheduleEntryUi>,
        filterMode: ScheduleFilterMode,
    ): List<ScheduleEntryUi> = when (filterMode) {
        ScheduleFilterMode.ALL -> entries
        ScheduleFilterMode.MY_LIST -> entries.filter { it.isTracked }
    }

    /**
     * Formats local air time paired with relative status, e.g. `8:30 PM · In 2h 15m`,
     * `20:30 · In 2h 15m`, or `1:00 PM · Aired`.
     */
    fun formatAiringTimeLine(
        airingAtEpochSec: Long,
        nowEpochSec: Long,
        zoneId: ZoneId,
        is24HourFormat: Boolean,
        airedLabel: String = "Aired",
        locale: Locale = Locale.getDefault(),
    ): String {
        val pattern = if (is24HourFormat) "HH:mm" else "h:mm a"
        val formatter = DateTimeFormatter.ofPattern(pattern, locale)
        val localTimeText = Instant.ofEpochSecond(airingAtEpochSec)
            .atZone(zoneId)
            .format(formatter)

        if (airingAtEpochSec <= nowEpochSec) {
            return "$localTimeText · $airedLabel"
        }

        val remainingSec = airingAtEpochSec - nowEpochSec
        val totalMinutes = remainingSec / 60L
        val days = totalMinutes / (60L * 24L)
        val hours = (totalMinutes % (60L * 24L)) / 60L
        val minutes = totalMinutes % 60L

        val relativePart = when {
            days > 0L -> "In ${days}d ${hours}h"
            hours > 0L -> if (minutes > 0L) "In ${hours}h ${minutes}m" else "In ${hours}h"
            else -> "In ${minutes.coerceAtLeast(1L)}m"
        }
        return "$localTimeText · $relativePart"
    }

    fun formatShortWeekday(
        date: LocalDate,
        locale: Locale = Locale.getDefault(),
    ): String = date.dayOfWeek.getDisplayName(TextStyle.SHORT, locale)

    fun formatFullWeekday(
        date: LocalDate,
        locale: Locale = Locale.getDefault(),
    ): String = date.dayOfWeek.getDisplayName(TextStyle.FULL, locale)

    private fun allowedProvidersForMode(mode: WatchlistMode): Set<AuthProvider> = when (mode) {
        WatchlistMode.MAL_ONLY -> setOf(AuthProvider.MAL)
        WatchlistMode.ANILIST_ONLY -> setOf(AuthProvider.ANILIST)
        WatchlistMode.MERGED -> setOf(AuthProvider.MAL, AuthProvider.ANILIST)
    }

    private data class TrackedMatch(
        val status: com.manny0730.dango.core.database.UnifiedWatchStatus,
        val progress: Int,
        val providers: Set<AuthProvider>,
    )

    private class TrackedAnimeIndex(
        private val anilistById: Map<Long, ProviderAnimeEntryEntity>,
        private val malById: Map<Long, ProviderAnimeEntryEntity>,
        private val anilistByIdMal: Map<Long, ProviderAnimeEntryEntity>,
    ) {
        fun match(raw: RawAiringScheduleEntry): TrackedMatch? {
            val matchedAl = anilistById[raw.anilistMediaId]
                ?: raw.idMal?.let { anilistByIdMal[it] }
            val matchedMal = raw.idMal?.let { malById[it] }

            if (matchedAl == null && matchedMal == null) return null

            val primary = when {
                matchedMal != null && matchedAl != null -> {
                    if (matchedMal.updatedAtEpochSec > matchedAl.updatedAtEpochSec) matchedMal else matchedAl
                }

                matchedAl != null -> matchedAl
                else -> matchedMal!!
            }
            val providers = buildSet {
                if (matchedMal != null) add(AuthProvider.MAL)
                if (matchedAl != null) add(AuthProvider.ANILIST)
            }
            return TrackedMatch(
                status = primary.userStatus,
                progress = primary.progress,
                providers = providers,
            )
        }

        companion object {
            fun build(
                entries: List<ProviderAnimeEntryEntity>,
                allowedProviders: Set<AuthProvider>,
            ): TrackedAnimeIndex {
                val alById = HashMap<Long, ProviderAnimeEntryEntity>()
                val malById = HashMap<Long, ProviderAnimeEntryEntity>()
                val alByIdMal = HashMap<Long, ProviderAnimeEntryEntity>()

                for (entry in entries) {
                    if (entry.mediaTypeKind != MediaTypeKind.ANIME) continue
                    if (entry.provider !in allowedProviders) continue
                    when (entry.provider) {
                        AuthProvider.ANILIST -> {
                            alById[entry.providerMediaId] = entry
                            entry.idMal?.let { alByIdMal.putIfAbsent(it, entry) }
                        }

                        AuthProvider.MAL -> {
                            malById[entry.providerMediaId] = entry
                        }
                    }
                }
                return TrackedAnimeIndex(
                    anilistById = alById,
                    malById = malById,
                    anilistByIdMal = alByIdMal,
                )
            }
        }
    }
}
