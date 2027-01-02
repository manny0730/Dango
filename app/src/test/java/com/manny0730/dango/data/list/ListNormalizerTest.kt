package com.manny0730.dango.data.list

import com.manny0730.dango.core.database.MediaTypeKind
import com.manny0730.dango.core.database.UnifiedWatchStatus
import com.manny0730.dango.core.network.NetworkFactory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ListNormalizerTest {

    @Test
    fun malAnimeListJson_deserializesNumEpisodesWatchedNonZero() {
        val rawJson = """
            {
              "data": [
                {
                  "node": {
                    "id": 52991,
                    "title": "Sousou no Frieren",
                    "main_picture": {
                      "medium": "https://cdn.myanimelist.net/images/anime/1015/138006.jpg",
                      "large": "https://cdn.myanimelist.net/images/anime/1015/138006l.jpg"
                    },
                    "alternative_titles": {
                      "en": "Frieren: Beyond Journey's End",
                      "ja": "葬送のフリーレン"
                    },
                    "num_episodes": 28,
                    "mean": 9.31,
                    "media_type": "tv",
                    "status": "finished_airing"
                  },
                  "list_status": {
                    "status": "watching",
                    "score": 9,
                    "num_episodes_watched": 12,
                    "is_rewatching": false,
                    "updated_at": "2026-12-01T10:15:30+00:00"
                  }
                }
              ],
              "paging": {
                "next": "https://api.myanimelist.net/v2/users/@me/animelist?offset=100"
              }
            }
        """.trimIndent()

        val response = NetworkFactory.sharedJson.decodeFromString(
            MalAnimeListResponseDto.serializer(),
            rawJson,
        )

        assertEquals(1, response.data.size)
        val item = response.data.single()
        assertEquals(12, item.listStatus.numEpisodesWatched)
        assertEquals("watching", item.listStatus.status)
        assertEquals(9, item.listStatus.score)
        assertFalse(item.listStatus.isRewatching)
        assertEquals(28, item.node.numEpisodes)

        val entity = ListNormalizer.normalizeMalEntry(item)
        assertEquals(MediaTypeKind.ANIME, entity.mediaTypeKind)
        assertEquals(12, entity.progress)
        assertEquals(28, entity.totalEpisodes)
        assertEquals(9.0, entity.scoreNormalized10, 0.001)
        assertEquals(UnifiedWatchStatus.WATCHING, entity.userStatus)
        assertEquals("Frieren: Beyond Journey's End", entity.preferredTitle)
        assertEquals(1796120130L, entity.updatedAtEpochSec)
    }

    @Test
    fun malMangaListJson_deserializesChaptersVolumesAndIsRereading() {
        val rawJson = """
            {
              "data": [
                {
                  "node": {
                    "id": 2,
                    "title": "Berserk",
                    "main_picture": {
                      "medium": "https://cdn.myanimelist.net/images/manga/1/157897.jpg",
                      "large": "https://cdn.myanimelist.net/images/manga/1/157897l.jpg"
                    },
                    "alternative_titles": {
                      "en": "Berserk",
                      "ja": "ベルセルク"
                    },
                    "num_chapters": 376,
                    "num_volumes": 42,
                    "mean": 9.47,
                    "media_type": "manga",
                    "status": "currently_publishing"
                  },
                  "list_status": {
                    "status": "reading",
                    "score": 10,
                    "num_volumes_read": 18,
                    "num_chapters_read": 145,
                    "is_rereading": true,
                    "updated_at": "2026-12-10T08:00:00+00:00"
                  }
                }
              ],
              "paging": {
                "next": "https://api.myanimelist.net/v2/users/@me/mangalist?offset=100"
              }
            }
        """.trimIndent()

        val response = NetworkFactory.sharedJson.decodeFromString(
            MalMangaListResponseDto.serializer(),
            rawJson,
        )

        val item = response.data.single()
        assertEquals(145, item.listStatus.numChaptersRead)
        assertEquals(18, item.listStatus.numVolumesRead)
        assertTrue(item.listStatus.isRereading)

        val entity = ListNormalizer.normalizeMalMangaEntry(item)
        assertEquals(MediaTypeKind.MANGA, entity.mediaTypeKind)
        assertEquals(2L, entity.providerMediaId)
        assertEquals(145, entity.progress)
        assertEquals(376, entity.totalEpisodes)
        assertEquals(18, entity.progressVolumes)
        assertEquals(42, entity.totalVolumes)
        assertEquals(UnifiedWatchStatus.WATCHING, entity.userStatus)
        assertTrue(entity.isRewatching)
        assertEquals(10.0, entity.scoreNormalized10, 0.001)
    }

    @Test
    fun aniListJson_deserializesAnimeNextAiringAndMangaChaptersVolumes() {
        val animeJson = """
            {
              "data": {
                "MediaListCollection": {
                  "user": { "mediaListOptions": { "scoreFormat": "POINT_10_DECIMAL" } },
                  "lists": [
                    {
                      "name": "Watching",
                      "status": "CURRENT",
                      "isCustomList": false,
                      "entries": [
                        {
                          "id": 9001,
                          "status": "CURRENT",
                          "score": 8.5,
                          "progress": 9,
                          "updatedAt": 1796120000,
                          "media": {
                            "id": 154587,
                            "idMal": 52991,
                            "title": { "romaji": "Devils Crest", "english": "Devils' Crest" },
                            "episodes": 24,
                            "format": "ONA",
                            "status": "RELEASING",
                            "averageScore": 82,
                            "nextAiringEpisode": {
                              "episode": 11,
                              "airingAt": 1800000000,
                              "timeUntilAiring": 570000
                            }
                          }
                        }
                      ]
                    }
                  ]
                }
              }
            }
        """.trimIndent()

        val animeResp = NetworkFactory.sharedJson.decodeFromString(
            AniListMediaListCollectionResponseDto.serializer(),
            animeJson,
        )
        val animeEntity = ListNormalizer.normalizeAniListCollection(
            collection = animeResp.data!!.mediaListCollection!!,
            scoreFormat = AniListScoreFormat.POINT_10_DECIMAL,
            mediaTypeKind = MediaTypeKind.ANIME,
        ).single()

        assertEquals(MediaTypeKind.ANIME, animeEntity.mediaTypeKind)
        assertEquals(11, animeEntity.nextAiringEpisode)
        assertEquals(1800000000L, animeEntity.nextAiringAtEpochSec)
        assertNull(animeEntity.totalVolumes)
        assertEquals(0, animeEntity.progressVolumes)

        val mangaJson = """
            {
              "data": {
                "MediaListCollection": {
                  "lists": [
                    {
                      "name": "Reading",
                      "status": "CURRENT",
                      "isCustomList": false,
                      "entries": [
                        {
                          "id": 9002,
                          "status": "REPEATING",
                          "score": 9.5,
                          "progress": 42,
                          "progressVolumes": 5,
                          "updatedAt": 1796120100,
                          "media": {
                            "id": 30002,
                            "idMal": 2,
                            "title": { "romaji": "Berserk" },
                            "chapters": 376,
                            "volumes": 42,
                            "format": "MANGA",
                            "status": "RELEASING"
                          }
                        }
                      ]
                    }
                  ]
                }
              }
            }
        """.trimIndent()

        val mangaResp = NetworkFactory.sharedJson.decodeFromString(
            AniListMediaListCollectionResponseDto.serializer(),
            mangaJson,
        )
        val mangaEntity = ListNormalizer.normalizeAniListCollection(
            collection = mangaResp.data!!.mediaListCollection!!,
            scoreFormat = AniListScoreFormat.POINT_10_DECIMAL,
            mediaTypeKind = MediaTypeKind.MANGA,
        ).single()

        assertEquals(MediaTypeKind.MANGA, mangaEntity.mediaTypeKind)
        assertEquals(42, mangaEntity.progress)
        assertEquals(376, mangaEntity.totalEpisodes)
        assertEquals(5, mangaEntity.progressVolumes)
        assertEquals(42, mangaEntity.totalVolumes)
        assertTrue(mangaEntity.isRewatching)
        assertNull(mangaEntity.nextAiringEpisode)
    }

    @Test
    fun statusMapping_bidirectionalAcrossMalAndAniListForAnimeAndManga() {
        // Anime Watching / Plan to Watch / Rewatching
        assertEquals(
            NormalizedStatus(UnifiedWatchStatus.WATCHING, isRewatching = false),
            ListNormalizer.fromMalStatus("watching", isRewatching = false, MediaTypeKind.ANIME),
        )
        assertEquals(
            MalStatusPair("watching", isRewatching = false),
            ListNormalizer.toMalStatus(UnifiedWatchStatus.WATCHING, isRewatching = false, MediaTypeKind.ANIME),
        )
        assertEquals(
            MalStatusPair("plan_to_watch", isRewatching = false),
            ListNormalizer.toMalStatus(UnifiedWatchStatus.PLAN_TO_WATCH, isRewatching = false, MediaTypeKind.ANIME),
        )

        // Manga Reading <-> CURRENT, Plan to Read <-> PLANNING, is_rereading <-> REPEATING
        assertEquals(
            NormalizedStatus(UnifiedWatchStatus.WATCHING, isRewatching = false),
            ListNormalizer.fromMalStatus("reading", isRewatching = false, MediaTypeKind.MANGA),
        )
        assertEquals(
            NormalizedStatus(UnifiedWatchStatus.WATCHING, isRewatching = false),
            ListNormalizer.fromAniListStatus("CURRENT"),
        )
        assertEquals(
            MalStatusPair("reading", isRewatching = false),
            ListNormalizer.toMalStatus(UnifiedWatchStatus.WATCHING, isRewatching = false, MediaTypeKind.MANGA),
        )
        assertEquals(
            "CURRENT",
            ListNormalizer.toAniListStatus(UnifiedWatchStatus.WATCHING, isRewatching = false),
        )

        assertEquals(
            NormalizedStatus(UnifiedWatchStatus.WATCHING, isRewatching = true),
            ListNormalizer.fromMalStatus("reading", isRewatching = true, MediaTypeKind.MANGA),
        )
        assertEquals(
            NormalizedStatus(UnifiedWatchStatus.WATCHING, isRewatching = true),
            ListNormalizer.fromMalStatus("completed", isRewatching = true, MediaTypeKind.MANGA),
        )
        assertEquals(
            NormalizedStatus(UnifiedWatchStatus.WATCHING, isRewatching = true),
            ListNormalizer.fromAniListStatus("REPEATING"),
        )
        assertEquals(
            MalStatusPair("reading", isRewatching = true),
            ListNormalizer.toMalStatus(UnifiedWatchStatus.WATCHING, isRewatching = true, MediaTypeKind.MANGA),
        )
        assertEquals(
            "REPEATING",
            ListNormalizer.toAniListStatus(UnifiedWatchStatus.WATCHING, isRewatching = true),
        )

        assertEquals(
            UnifiedWatchStatus.PLAN_TO_WATCH,
            ListNormalizer.fromMalStatus("plan_to_read", false, MediaTypeKind.MANGA).status,
        )
        assertEquals(
            UnifiedWatchStatus.PLAN_TO_WATCH,
            ListNormalizer.fromAniListStatus("PLANNING").status,
        )
        assertEquals(
            "plan_to_read",
            ListNormalizer.toMalStatus(UnifiedWatchStatus.PLAN_TO_WATCH, false, MediaTypeKind.MANGA).status,
        )
        assertEquals(
            "PLANNING",
            ListNormalizer.toAniListStatus(UnifiedWatchStatus.PLAN_TO_WATCH, false),
        )

        // Shared Completed / On Hold / Dropped
        assertEquals(UnifiedWatchStatus.COMPLETED, ListNormalizer.fromMalStatus("completed", false, MediaTypeKind.MANGA).status)
        assertEquals("completed", ListNormalizer.toMalStatus(UnifiedWatchStatus.COMPLETED, false, MediaTypeKind.MANGA).status)
        assertEquals("COMPLETED", ListNormalizer.toAniListStatus(UnifiedWatchStatus.COMPLETED, false))

        assertEquals(UnifiedWatchStatus.ON_HOLD, ListNormalizer.fromMalStatus("on_hold", false, MediaTypeKind.MANGA).status)
        assertEquals(UnifiedWatchStatus.ON_HOLD, ListNormalizer.fromAniListStatus("PAUSED").status)
        assertEquals("on_hold", ListNormalizer.toMalStatus(UnifiedWatchStatus.ON_HOLD, false, MediaTypeKind.MANGA).status)
        assertEquals("PAUSED", ListNormalizer.toAniListStatus(UnifiedWatchStatus.ON_HOLD, false))

        assertEquals(UnifiedWatchStatus.DROPPED, ListNormalizer.fromMalStatus("dropped", false, MediaTypeKind.MANGA).status)
        assertEquals("dropped", ListNormalizer.toMalStatus(UnifiedWatchStatus.DROPPED, false, MediaTypeKind.MANGA).status)
        assertEquals("DROPPED", ListNormalizer.toAniListStatus(UnifiedWatchStatus.DROPPED, false))
    }

    @Test
    fun scoreFormat_conversionsAcrossAllAniListFormats() {
        assertEquals(8.5, ListNormalizer.aniListRawToNormalized10(85.0, AniListScoreFormat.POINT_100), 0.001)
        assertEquals(9, ListNormalizer.aniListRawToMalInt(85.0, AniListScoreFormat.POINT_100))
        assertEquals(1, ListNormalizer.aniListRawToMalInt(3.0, AniListScoreFormat.POINT_100))
        assertEquals(80.0, ListNormalizer.malIntToAniListRaw(8, AniListScoreFormat.POINT_100), 0.001)

        assertEquals(7.5, ListNormalizer.aniListRawToNormalized10(7.5, AniListScoreFormat.POINT_10_DECIMAL), 0.001)
        assertEquals(8.5, ListNormalizer.normalized10ToAniListRaw(8.5, AniListScoreFormat.POINT_10_DECIMAL), 0.001)

        assertEquals(AniListScoreFormat.POINT_10, AniListScoreFormat.fromRaw(null))
        assertEquals(7.0, ListNormalizer.aniListRawToNormalized10(7.0, AniListScoreFormat.POINT_10), 0.001)

        assertEquals(8.0, ListNormalizer.aniListRawToNormalized10(4.0, AniListScoreFormat.POINT_5), 0.001)
        assertEquals(4.0, ListNormalizer.malIntToAniListRaw(8, AniListScoreFormat.POINT_5), 0.001)

        assertEquals(3.5, ListNormalizer.aniListRawToNormalized10(1.0, AniListScoreFormat.POINT_3), 0.001)
        assertEquals(3.0, ListNormalizer.malIntToAniListRaw(9, AniListScoreFormat.POINT_3), 0.001)
    }

    @Test
    fun normalizeAniListCollection_prefersStandardListAndValidatesMalNextUrls() {
        val media = AniListMediaDto(
            id = 154587L,
            idMal = 52991L,
            title = AniListTitleDto(romaji = "Sousou no Frieren"),
            episodes = 28,
        )
        val collection = AniListMediaListCollectionDto(
            lists = listOf(
                AniListMediaListGroupDto(
                    name = "Favorites Custom",
                    isCustomList = true,
                    entries = listOf(
                        AniListMediaListEntryDto(
                            id = 900L,
                            status = "CURRENT",
                            score = 9.0,
                            progress = 20,
                            updatedAt = 2000L,
                            media = media,
                        ),
                    ),
                ),
                AniListMediaListGroupDto(
                    name = "Watching",
                    status = "CURRENT",
                    isCustomList = false,
                    entries = listOf(
                        AniListMediaListEntryDto(
                            id = 901L,
                            status = "CURRENT",
                            score = 9.5,
                            progress = 14,
                            updatedAt = 1000L,
                            media = media,
                        ),
                    ),
                ),
            ),
        )

        val entries = ListNormalizer.normalizeAniListCollection(
            collection = collection,
            scoreFormat = AniListScoreFormat.POINT_10_DECIMAL,
        )

        assertEquals(1, entries.size)
        assertEquals(901L, entries.first().providerListEntryId)
        assertEquals(14, entries.first().progress)
        assertTrue(MalListApi.isAllowedNextPageUrl("https://api.myanimelist.net/v2/users/@me/animelist?offset=100"))
        assertTrue(MalListApi.isAllowedNextPageUrl("https://api.myanimelist.net/v2/users/@me/mangalist?offset=100"))
        assertFalse(MalListApi.isAllowedNextPageUrl("http://api.myanimelist.net/v2/users/@me/mangalist?offset=100"))
        assertFalse(MalListApi.isAllowedNextPageUrl("https://evil.example/v2/users/@me/mangalist"))
    }

    @Test
    fun malAndAniListNormalization_parsesStartAndFinishDatesAndIgnoresPartialDates() {
        val malJson = """
            {
              "data": [
                {
                  "node": { "id": 52991, "title": "Frieren", "num_episodes": 28 },
                  "list_status": {
                    "status": "completed",
                    "score": 9,
                    "num_episodes_watched": 28,
                    "start_date": "2026-01-10",
                    "finish_date": "2026-03"
                  }
                }
              ]
            }
        """.trimIndent()
        val malResp = NetworkFactory.sharedJson.decodeFromString(MalAnimeListResponseDto.serializer(), malJson)
        val malEntity = ListNormalizer.normalizeMalEntry(malResp.data.single())
        assertEquals("2026-01-10", malEntity.startedAtIso)
        assertNull(malEntity.completedAtIso)

        val alJson = """
            {
              "data": {
                "MediaListCollection": {
                  "lists": [
                    {
                      "name": "Completed",
                      "status": "COMPLETED",
                      "isCustomList": false,
                      "entries": [
                        {
                          "id": 905,
                          "status": "COMPLETED",
                          "score": 9.0,
                          "progress": 28,
                          "startedAt": { "year": 2026, "month": 1, "day": 10 },
                          "completedAt": { "year": 2026, "month": 3, "day": 22 },
                          "media": {
                            "id": 154587,
                            "idMal": 52991,
                            "title": { "romaji": "Sousou no Frieren" },
                            "episodes": 28
                          }
                        }
                      ]
                    }
                  ]
                }
              }
            }
        """.trimIndent()
        val alResp = NetworkFactory.sharedJson.decodeFromString(
            AniListMediaListCollectionResponseDto.serializer(),
            alJson,
        )
        val alEntity = ListNormalizer.normalizeAniListCollection(
            collection = alResp.data!!.mediaListCollection!!,
            scoreFormat = AniListScoreFormat.POINT_10_DECIMAL,
        ).single()
        assertEquals("2026-01-10", alEntity.startedAtIso)
        assertEquals("2026-03-22", alEntity.completedAtIso)
    }
}
