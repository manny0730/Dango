package com.manny0730.dango.core.database

import androidx.room.Entity
import androidx.room.Index
import com.manny0730.dango.core.preferences.TitleLanguagePreference
import com.manny0730.dango.core.preferences.TitleResolver
import com.manny0730.dango.core.security.AuthProvider

@Entity(
    tableName = "provider_anime_entries",
    primaryKeys = ["provider", "mediaTypeKind", "providerMediaId"],
    indices = [
        Index(value = ["mediaTypeKind", "idMal"]),
        Index(value = ["provider", "mediaTypeKind", "userStatus"]),
    ],
)
data class ProviderAnimeEntryEntity(
    val provider: AuthProvider,
    val mediaTypeKind: MediaTypeKind = MediaTypeKind.ANIME,
    val providerMediaId: Long,
    val providerListEntryId: Long? = null,
    val idMal: Long?,
    val titleRomaji: String,
    val titleEnglish: String? = null,
    val titleNative: String? = null,
    val coverUrl: String? = null,
    val totalEpisodes: Int? = null,
    val totalVolumes: Int? = null,
    val mediaType: String? = null,
    val airingStatus: String? = null,
    val meanScore: Double? = null,
    val userStatus: UnifiedWatchStatus,
    val progress: Int,
    val progressVolumes: Int = 0,
    val scoreRaw: Double,
    val scoreNormalized10: Double,
    val isRewatching: Boolean = false,
    val updatedAtEpochSec: Long = 0L,
    val nextAiringEpisode: Int? = null,
    val nextAiringAtEpochSec: Long? = null,
    val startedAtIso: String? = null,
    val completedAtIso: String? = null,
) {
    val preferredTitle: String
        get() = resolveTitle(TitleLanguagePreference.ENGLISH)

    fun resolveTitle(preference: TitleLanguagePreference): String =
        TitleResolver.resolve(
            titleEnglish = titleEnglish,
            titleRomaji = titleRomaji,
            titleNative = titleNative,
            preference = preference,
            fallback = "#$providerMediaId",
        )

    /** Episodes for [MediaTypeKind.ANIME], chapters for [MediaTypeKind.MANGA]. */
    val totalUnits: Int?
        get() = totalEpisodes
}
