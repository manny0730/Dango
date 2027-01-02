package com.manny0730.dango.core.database

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.TypeConverters
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [
        ProviderAnimeEntryEntity::class,
        MediaLinkMapEntity::class,
        PendingMutationEntity::class,
    ],
    version = 3,
    exportSchema = true,
)
@TypeConverters(DangoTypeConverters::class)
abstract class DangoDatabase : RoomDatabase() {
    abstract fun watchlistDao(): WatchlistDao

    companion object {
        private const val DATABASE_NAME = "dango_watchlist.db"

        val MIGRATION_1_2: Migration = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                // 1. Rebuild provider_anime_entries with mediaTypeKind in the composite PK plus
                //    manga volume and anime airing cache columns (no mismatched SQL DEFAULTs).
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `provider_anime_entries_new` (
                        `provider` TEXT NOT NULL,
                        `mediaTypeKind` TEXT NOT NULL,
                        `providerMediaId` INTEGER NOT NULL,
                        `providerListEntryId` INTEGER,
                        `idMal` INTEGER,
                        `titleRomaji` TEXT NOT NULL,
                        `titleEnglish` TEXT,
                        `titleNative` TEXT,
                        `coverUrl` TEXT,
                        `totalEpisodes` INTEGER,
                        `totalVolumes` INTEGER,
                        `mediaType` TEXT,
                        `airingStatus` TEXT,
                        `meanScore` REAL,
                        `userStatus` TEXT NOT NULL,
                        `progress` INTEGER NOT NULL,
                        `progressVolumes` INTEGER NOT NULL,
                        `scoreRaw` REAL NOT NULL,
                        `scoreNormalized10` REAL NOT NULL,
                        `isRewatching` INTEGER NOT NULL,
                        `updatedAtEpochSec` INTEGER NOT NULL,
                        `nextAiringEpisode` INTEGER,
                        `nextAiringAtEpochSec` INTEGER,
                        PRIMARY KEY(`provider`, `mediaTypeKind`, `providerMediaId`)
                    )
                    """.trimIndent(),
                )
                db.execSQL(
                    """
                    INSERT INTO `provider_anime_entries_new` (
                        `provider`,
                        `mediaTypeKind`,
                        `providerMediaId`,
                        `providerListEntryId`,
                        `idMal`,
                        `titleRomaji`,
                        `titleEnglish`,
                        `titleNative`,
                        `coverUrl`,
                        `totalEpisodes`,
                        `totalVolumes`,
                        `mediaType`,
                        `airingStatus`,
                        `meanScore`,
                        `userStatus`,
                        `progress`,
                        `progressVolumes`,
                        `scoreRaw`,
                        `scoreNormalized10`,
                        `isRewatching`,
                        `updatedAtEpochSec`,
                        `nextAiringEpisode`,
                        `nextAiringAtEpochSec`
                    )
                    SELECT
                        `provider`,
                        'ANIME',
                        `providerMediaId`,
                        `providerListEntryId`,
                        `idMal`,
                        `titleRomaji`,
                        `titleEnglish`,
                        `titleNative`,
                        `coverUrl`,
                        `totalEpisodes`,
                        NULL,
                        `mediaType`,
                        `airingStatus`,
                        `meanScore`,
                        `userStatus`,
                        `progress`,
                        0,
                        `scoreRaw`,
                        `scoreNormalized10`,
                        `isRewatching`,
                        `updatedAtEpochSec`,
                        NULL,
                        NULL
                    FROM `provider_anime_entries`
                    """.trimIndent(),
                )
                db.execSQL("DROP TABLE `provider_anime_entries`")
                db.execSQL("ALTER TABLE `provider_anime_entries_new` RENAME TO `provider_anime_entries`")
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_provider_anime_entries_mediaTypeKind_idMal` ON `provider_anime_entries` (`mediaTypeKind`, `idMal`)",
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_provider_anime_entries_provider_mediaTypeKind_userStatus` ON `provider_anime_entries` (`provider`, `mediaTypeKind`, `userStatus`)",
                )

                // 2. Rebuild media_link_map with mediaTypeKind in the composite PK and index.
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `media_link_map_new` (
                        `mergeGroupId` TEXT NOT NULL,
                        `provider` TEXT NOT NULL,
                        `mediaTypeKind` TEXT NOT NULL,
                        `providerMediaId` INTEGER NOT NULL,
                        `sequenceOrder` INTEGER NOT NULL,
                        `episodeOffset` INTEGER NOT NULL,
                        `episodeSpan` INTEGER NOT NULL,
                        `isManualOverride` INTEGER NOT NULL,
                        `primaryDisplayProvider` TEXT,
                        PRIMARY KEY(`provider`, `mediaTypeKind`, `providerMediaId`)
                    )
                    """.trimIndent(),
                )
                db.execSQL(
                    """
                    INSERT INTO `media_link_map_new` (
                        `mergeGroupId`,
                        `provider`,
                        `mediaTypeKind`,
                        `providerMediaId`,
                        `sequenceOrder`,
                        `episodeOffset`,
                        `episodeSpan`,
                        `isManualOverride`,
                        `primaryDisplayProvider`
                    )
                    SELECT
                        `mergeGroupId`,
                        `provider`,
                        'ANIME',
                        `providerMediaId`,
                        `sequenceOrder`,
                        `episodeOffset`,
                        `episodeSpan`,
                        `isManualOverride`,
                        `primaryDisplayProvider`
                    FROM `media_link_map`
                    """.trimIndent(),
                )
                db.execSQL("DROP TABLE `media_link_map`")
                db.execSQL("ALTER TABLE `media_link_map_new` RENAME TO `media_link_map`")
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_media_link_map_mediaTypeKind_mergeGroupId_sequenceOrder` ON `media_link_map` (`mediaTypeKind`, `mergeGroupId`, `sequenceOrder`)",
                )

                // 3. Rebuild pending_mutations with mediaTypeKind in the unique outbox index.
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `pending_mutations_new` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `provider` TEXT NOT NULL,
                        `mediaTypeKind` TEXT NOT NULL,
                        `providerMediaId` INTEGER NOT NULL,
                        `payloadJson` TEXT NOT NULL,
                        `retryCount` INTEGER NOT NULL,
                        `lastError` TEXT,
                        `createdAt` INTEGER NOT NULL,
                        `nextRetryAfterMillis` INTEGER NOT NULL
                    )
                    """.trimIndent(),
                )
                db.execSQL(
                    """
                    INSERT INTO `pending_mutations_new` (
                        `id`,
                        `provider`,
                        `mediaTypeKind`,
                        `providerMediaId`,
                        `payloadJson`,
                        `retryCount`,
                        `lastError`,
                        `createdAt`,
                        `nextRetryAfterMillis`
                    )
                    SELECT
                        `id`,
                        `provider`,
                        'ANIME',
                        `providerMediaId`,
                        `payloadJson`,
                        `retryCount`,
                        `lastError`,
                        `createdAt`,
                        `nextRetryAfterMillis`
                    FROM `pending_mutations`
                    """.trimIndent(),
                )
                db.execSQL("DROP TABLE `pending_mutations`")
                db.execSQL("ALTER TABLE `pending_mutations_new` RENAME TO `pending_mutations`")
                db.execSQL(
                    "CREATE UNIQUE INDEX IF NOT EXISTS `index_pending_mutations_provider_mediaTypeKind_providerMediaId` ON `pending_mutations` (`provider`, `mediaTypeKind`, `providerMediaId`)",
                )
            }
        }

        val MIGRATION_2_3: Migration = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `provider_anime_entries` ADD COLUMN `startedAtIso` TEXT")
                db.execSQL("ALTER TABLE `provider_anime_entries` ADD COLUMN `completedAtIso` TEXT")
            }
        }

        fun create(context: Context): DangoDatabase =
            Room.databaseBuilder(
                context.applicationContext,
                DangoDatabase::class.java,
                DATABASE_NAME,
            )
                .addMigrations(MIGRATION_1_2, MIGRATION_2_3)
                .build()
    }
}
