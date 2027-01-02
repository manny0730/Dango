package com.manny0730.dango.data.catalog

import androidx.compose.runtime.Immutable
import com.manny0730.dango.core.database.MediaTypeKind
import com.manny0730.dango.core.database.ProviderAnimeEntryEntity
import com.manny0730.dango.core.database.UnifiedWatchStatus
import com.manny0730.dango.core.security.AuthProvider
import com.manny0730.dango.data.list.WatchlistMode

@Immutable
data class DiscoverTrackedMatch(
    val status: UnifiedWatchStatus,
    val progress: Int,
    val trackedProviders: Set<AuthProvider>,
    val malMediaId: Long? = null,
    val anilistMediaId: Long? = null,
)

/**
 * Cross-references Discover catalog items against Room's cached `provider_anime_entries`,
 * matching by `providerMediaId` or `idMal` strictly within the same [MediaTypeKind] and active
 * [WatchlistMode].
 */
object DiscoverListMatcher {

    fun matchItem(
        item: CatalogMediaItem,
        localEntries: List<ProviderAnimeEntryEntity>,
        mode: WatchlistMode,
    ): DiscoverTrackedMatch? {
        val kind = item.mediaTypeKind
        val allowedProviders = allowedProvidersForMode(mode)
        var matchedMal: ProviderAnimeEntryEntity? = null
        var matchedAl: ProviderAnimeEntryEntity? = null

        for (entry in localEntries) {
            if (entry.mediaTypeKind != kind) continue
            if (entry.provider !in allowedProviders) continue

            val isDirectMatch = entry.provider == item.provider &&
                entry.providerMediaId == item.providerMediaId
            val isIdMalMatch = item.idMal != null && (
                entry.idMal == item.idMal ||
                    (entry.provider == AuthProvider.MAL && entry.providerMediaId == item.idMal)
                )

            if (!isDirectMatch && !isIdMalMatch) continue

            when (entry.provider) {
                AuthProvider.MAL -> if (matchedMal == null || isDirectMatch) matchedMal = entry
                AuthProvider.ANILIST -> if (matchedAl == null || isDirectMatch) matchedAl = entry
            }
        }

        if (matchedMal == null && matchedAl == null) return null

        val primary = selectPrimaryEntry(matchedMal, matchedAl)
        val providers = buildSet {
            if (matchedMal != null) add(AuthProvider.MAL)
            if (matchedAl != null) add(AuthProvider.ANILIST)
        }
        return DiscoverTrackedMatch(
            status = primary.userStatus,
            progress = primary.progress,
            trackedProviders = providers,
            malMediaId = matchedMal?.providerMediaId,
            anilistMediaId = matchedAl?.providerMediaId,
        )
    }

    fun annotateItems(
        items: List<CatalogMediaItem>,
        localEntries: List<ProviderAnimeEntryEntity>,
        mode: WatchlistMode,
    ): List<CatalogMediaItem> {
        if (items.isEmpty()) return emptyList()
        val allowedProviders = allowedProvidersForMode(mode)
        val index = LocalEntryIndex.build(localEntries, allowedProviders)

        return items.map { item ->
            val match = index.match(item)
            if (match != null) {
                item.copy(
                    isInUserList = true,
                    userListStatus = match.status,
                    userProgress = match.progress,
                )
            } else {
                item.copy(
                    isInUserList = false,
                    userListStatus = null,
                    userProgress = null,
                )
            }
        }
    }

    fun annotateShelves(
        shelves: List<DiscoverShelf>,
        localEntries: List<ProviderAnimeEntryEntity>,
        mode: WatchlistMode,
    ): List<DiscoverShelf> {
        if (shelves.isEmpty()) return emptyList()
        val allowedProviders = allowedProvidersForMode(mode)
        val index = LocalEntryIndex.build(localEntries, allowedProviders)

        return shelves.map { shelf ->
            shelf.copy(
                items = shelf.items.map { item ->
                    val match = index.match(item)
                    if (match != null) {
                        item.copy(
                            isInUserList = true,
                            userListStatus = match.status,
                            userProgress = match.progress,
                        )
                    } else {
                        item.copy(
                            isInUserList = false,
                            userListStatus = null,
                            userProgress = null,
                        )
                    }
                },
            )
        }
    }

    private fun allowedProvidersForMode(mode: WatchlistMode): Set<AuthProvider> = when (mode) {
        WatchlistMode.MAL_ONLY -> setOf(AuthProvider.MAL)
        WatchlistMode.ANILIST_ONLY -> setOf(AuthProvider.ANILIST)
        WatchlistMode.MERGED -> setOf(AuthProvider.MAL, AuthProvider.ANILIST)
    }

    private fun selectPrimaryEntry(
        mal: ProviderAnimeEntryEntity?,
        al: ProviderAnimeEntryEntity?,
    ): ProviderAnimeEntryEntity = when {
        mal != null && al != null -> {
            if (mal.updatedAtEpochSec > al.updatedAtEpochSec) mal else al
        }

        al != null -> al
        else -> mal!!
    }

    private class LocalEntryIndex(
        private val byProviderAndId: Map<Triple<MediaTypeKind, AuthProvider, Long>, ProviderAnimeEntryEntity>,
        private val byKindAndIdMal: Map<Pair<MediaTypeKind, Long>, List<ProviderAnimeEntryEntity>>,
    ) {
        fun match(item: CatalogMediaItem): DiscoverTrackedMatch? {
            val kind = item.mediaTypeKind
            var matchedMal: ProviderAnimeEntryEntity? = null
            var matchedAl: ProviderAnimeEntryEntity? = null

            val direct = byProviderAndId[Triple(kind, item.provider, item.providerMediaId)]
            if (direct != null) {
                when (direct.provider) {
                    AuthProvider.MAL -> matchedMal = direct
                    AuthProvider.ANILIST -> matchedAl = direct
                }
            }

            val idMal = item.idMal
            if (idMal != null) {
                if (matchedMal == null) {
                    matchedMal = byProviderAndId[Triple(kind, AuthProvider.MAL, idMal)]
                }
                val idMalEntries = byKindAndIdMal[kind to idMal].orEmpty()
                for (entry in idMalEntries) {
                    when (entry.provider) {
                        AuthProvider.MAL -> if (matchedMal == null) matchedMal = entry
                        AuthProvider.ANILIST -> if (matchedAl == null) matchedAl = entry
                    }
                }
            }

            if (matchedMal == null && matchedAl == null) return null

            val primary = selectPrimaryEntry(matchedMal, matchedAl)
            val providers = buildSet {
                if (matchedMal != null) add(AuthProvider.MAL)
                if (matchedAl != null) add(AuthProvider.ANILIST)
            }
            return DiscoverTrackedMatch(
                status = primary.userStatus,
                progress = primary.progress,
                trackedProviders = providers,
                malMediaId = matchedMal?.providerMediaId,
                anilistMediaId = matchedAl?.providerMediaId,
            )
        }

        companion object {
            fun build(
                entries: List<ProviderAnimeEntryEntity>,
                allowedProviders: Set<AuthProvider>,
            ): LocalEntryIndex {
                val filtered = entries.filter { it.provider in allowedProviders }
                val byDirect = HashMap<Triple<MediaTypeKind, AuthProvider, Long>, ProviderAnimeEntryEntity>(filtered.size)
                val byIdMal = HashMap<Pair<MediaTypeKind, Long>, MutableList<ProviderAnimeEntryEntity>>()

                for (entry in filtered) {
                    byDirect[Triple(entry.mediaTypeKind, entry.provider, entry.providerMediaId)] = entry
                    val malId = entry.idMal
                    if (malId != null) {
                        byIdMal.getOrPut(entry.mediaTypeKind to malId) { ArrayList(2) }.add(entry)
                    }
                }

                return LocalEntryIndex(
                    byProviderAndId = byDirect,
                    byKindAndIdMal = byIdMal,
                )
            }
        }
    }
}
