package com.manny0730.dango.core.database

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Upsert
import com.manny0730.dango.core.security.AuthProvider
import kotlinx.coroutines.flow.Flow

@Dao
interface WatchlistDao {

    @Query("SELECT * FROM provider_anime_entries")
    fun observeAllEntries(): Flow<List<ProviderAnimeEntryEntity>>

    @Query("SELECT * FROM provider_anime_entries WHERE mediaTypeKind = :mediaTypeKind")
    fun observeEntriesByMediaType(mediaTypeKind: MediaTypeKind): Flow<List<ProviderAnimeEntryEntity>>

    @Query("SELECT * FROM provider_anime_entries")
    suspend fun getAllEntries(): List<ProviderAnimeEntryEntity>

    @Query("SELECT * FROM provider_anime_entries WHERE mediaTypeKind = :mediaTypeKind")
    suspend fun getEntriesByMediaType(mediaTypeKind: MediaTypeKind): List<ProviderAnimeEntryEntity>

    @Query(
        "SELECT * FROM provider_anime_entries WHERE provider = :provider AND mediaTypeKind = :mediaTypeKind",
    )
    suspend fun getEntriesForProvider(
        provider: AuthProvider,
        mediaTypeKind: MediaTypeKind,
    ): List<ProviderAnimeEntryEntity>

    @Query(
        "SELECT providerMediaId FROM provider_anime_entries WHERE provider = :provider AND mediaTypeKind = :mediaTypeKind",
    )
    suspend fun getMediaIdsForProvider(
        provider: AuthProvider,
        mediaTypeKind: MediaTypeKind,
    ): List<Long>

    @Query(
        """
        SELECT * FROM provider_anime_entries
        WHERE provider = :provider AND mediaTypeKind = :mediaTypeKind AND providerMediaId = :providerMediaId
        LIMIT 1
        """,
    )
    suspend fun getEntry(
        provider: AuthProvider,
        mediaTypeKind: MediaTypeKind,
        providerMediaId: Long,
    ): ProviderAnimeEntryEntity?

    @Upsert
    suspend fun upsertEntries(entries: List<ProviderAnimeEntryEntity>)

    @Upsert
    suspend fun upsertEntry(entry: ProviderAnimeEntryEntity)

    @Query(
        """
        DELETE FROM provider_anime_entries
        WHERE provider = :provider AND mediaTypeKind = :mediaTypeKind AND providerMediaId = :providerMediaId
        """,
    )
    suspend fun deleteEntry(
        provider: AuthProvider,
        mediaTypeKind: MediaTypeKind,
        providerMediaId: Long,
    )

    @Query(
        """
        DELETE FROM provider_anime_entries
        WHERE provider = :provider AND mediaTypeKind = :mediaTypeKind AND providerMediaId IN (:mediaIds)
        """,
    )
    suspend fun deleteEntriesByIds(
        provider: AuthProvider,
        mediaTypeKind: MediaTypeKind,
        mediaIds: List<Long>,
    )

    @Query("DELETE FROM provider_anime_entries WHERE provider = :provider")
    suspend fun deleteEntriesForProvider(provider: AuthProvider)

    @Query("SELECT * FROM media_link_map ORDER BY mediaTypeKind, mergeGroupId, sequenceOrder")
    fun observeAllLinkMaps(): Flow<List<MediaLinkMapEntity>>

    @Query(
        "SELECT * FROM media_link_map WHERE mediaTypeKind = :mediaTypeKind ORDER BY mergeGroupId, sequenceOrder",
    )
    fun observeLinkMapsByMediaType(mediaTypeKind: MediaTypeKind): Flow<List<MediaLinkMapEntity>>

    @Query("SELECT * FROM media_link_map ORDER BY mediaTypeKind, mergeGroupId, sequenceOrder")
    suspend fun getAllLinkMaps(): List<MediaLinkMapEntity>

    @Query(
        "SELECT * FROM media_link_map WHERE mediaTypeKind = :mediaTypeKind ORDER BY mergeGroupId, sequenceOrder",
    )
    suspend fun getLinkMapsByMediaType(mediaTypeKind: MediaTypeKind): List<MediaLinkMapEntity>

    @Query(
        "SELECT * FROM media_link_map WHERE mediaTypeKind = :mediaTypeKind AND mergeGroupId = :mergeGroupId ORDER BY sequenceOrder",
    )
    suspend fun getLinkMapsForGroup(
        mediaTypeKind: MediaTypeKind,
        mergeGroupId: String,
    ): List<MediaLinkMapEntity>

    @Upsert
    suspend fun upsertLinkMaps(links: List<MediaLinkMapEntity>)

    @Query("DELETE FROM media_link_map WHERE mediaTypeKind = :mediaTypeKind AND mergeGroupId = :mergeGroupId")
    suspend fun deleteLinkMapsByGroup(
        mediaTypeKind: MediaTypeKind,
        mergeGroupId: String,
    )

    @Query(
        """
        DELETE FROM media_link_map
        WHERE provider = :provider AND mediaTypeKind = :mediaTypeKind AND providerMediaId = :providerMediaId
        """,
    )
    suspend fun deleteLinkMap(
        provider: AuthProvider,
        mediaTypeKind: MediaTypeKind,
        providerMediaId: Long,
    )

    @Query("DELETE FROM media_link_map WHERE provider = :provider")
    suspend fun deleteLinkMapsForProvider(provider: AuthProvider)

    @Query(
        """
        DELETE FROM media_link_map
        WHERE (mediaTypeKind || '|' || mergeGroupId) IN (
            SELECT (mediaTypeKind || '|' || mergeGroupId)
            FROM media_link_map
            GROUP BY mediaTypeKind, mergeGroupId
            HAVING COUNT(DISTINCT provider) < 2
        )
        """,
    )
    suspend fun deleteOrphanSingleProviderLinkGroups()

    @Query("SELECT * FROM pending_mutations ORDER BY createdAt ASC")
    fun observePendingMutations(): Flow<List<PendingMutationEntity>>

    @Query("SELECT * FROM pending_mutations WHERE mediaTypeKind = :mediaTypeKind ORDER BY createdAt ASC")
    fun observePendingMutationsByMediaType(mediaTypeKind: MediaTypeKind): Flow<List<PendingMutationEntity>>

    @Query("SELECT * FROM pending_mutations ORDER BY createdAt ASC")
    suspend fun getAllPendingMutations(): List<PendingMutationEntity>

    @Query(
        "SELECT providerMediaId FROM pending_mutations WHERE provider = :provider AND mediaTypeKind = :mediaTypeKind",
    )
    suspend fun getPendingMediaIdsForProvider(
        provider: AuthProvider,
        mediaTypeKind: MediaTypeKind,
    ): List<Long>

    @Query(
        """
        SELECT * FROM pending_mutations
        WHERE provider = :provider AND mediaTypeKind = :mediaTypeKind AND providerMediaId = :providerMediaId
        LIMIT 1
        """,
    )
    suspend fun getPendingMutation(
        provider: AuthProvider,
        mediaTypeKind: MediaTypeKind,
        providerMediaId: Long,
    ): PendingMutationEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertOrReplacePendingMutation(mutation: PendingMutationEntity)

    @Query(
        """
        DELETE FROM pending_mutations
        WHERE provider = :provider AND mediaTypeKind = :mediaTypeKind AND providerMediaId = :providerMediaId
        """,
    )
    suspend fun deletePendingMutation(
        provider: AuthProvider,
        mediaTypeKind: MediaTypeKind,
        providerMediaId: Long,
    )

    @Query("DELETE FROM pending_mutations WHERE provider = :provider")
    suspend fun deletePendingMutationsForProvider(provider: AuthProvider)

    /**
     * Atomically replaces a provider's cached list for a single [MediaTypeKind] while preserving
     * any row that currently has an unflushed mutation in `pending_mutations`.
     */
    @Transaction
    suspend fun replaceProviderEntriesPreservingPending(
        provider: AuthProvider,
        mediaTypeKind: MediaTypeKind,
        fetchedEntries: List<ProviderAnimeEntryEntity>,
    ) {
        val existingIds = getMediaIdsForProvider(provider, mediaTypeKind)
        val pendingIds = getPendingMediaIdsForProvider(provider, mediaTypeKind).toHashSet()
        val fetchedIdSet = fetchedEntries.mapTo(HashSet(fetchedEntries.size)) { it.providerMediaId }

        val entriesToUpsert = fetchedEntries.filter { entry ->
            entry.mediaTypeKind == mediaTypeKind && entry.providerMediaId !in pendingIds
        }
        if (entriesToUpsert.isNotEmpty()) {
            upsertEntries(entriesToUpsert)
        }

        val staleIds = existingIds.filter { id ->
            id !in fetchedIdSet && id !in pendingIds
        }
        staleIds.chunked(DELETE_CHUNK_SIZE).forEach { chunk ->
            deleteEntriesByIds(provider, mediaTypeKind, chunk)
        }
    }

    /**
     * Replaces manual link overrides for the specified group(s) atomically within one [MediaTypeKind].
     */
    @Transaction
    suspend fun replaceLinkGroup(
        mediaTypeKind: MediaTypeKind,
        groupIdsToDelete: List<String>,
        newLinks: List<MediaLinkMapEntity>,
    ) {
        groupIdsToDelete.distinct().forEach { groupId ->
            deleteLinkMapsByGroup(mediaTypeKind, groupId)
        }
        if (newLinks.isNotEmpty()) {
            upsertLinkMaps(newLinks)
        }
    }

    /**
     * Wipes only the signed-out provider's cached entries (Anime + Manga), outbox mutations,
     * and link rows, then prunes any leftover single-provider orphan groups in `media_link_map`.
     */
    @Transaction
    suspend fun clearProviderData(provider: AuthProvider) {
        deleteEntriesForProvider(provider)
        deletePendingMutationsForProvider(provider)
        deleteLinkMapsForProvider(provider)
        deleteOrphanSingleProviderLinkGroups()
    }

    companion object {
        private const val DELETE_CHUNK_SIZE = 500
    }
}
