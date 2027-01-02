package com.manny0730.dango.data.profile

import com.manny0730.dango.core.database.MediaTypeKind
import com.manny0730.dango.core.network.NetworkFactory
import com.manny0730.dango.core.security.AuthProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class ProfileDtosTest {

    @Test
    fun malUserProfileJson_parsesAnimeStatisticsAndHandlesNullablePictureAndLocation() {
        val fullJson = """
            {
              "id": 4242,
              "name": "manny0730",
              "picture": "https://cdn.myanimelist.net/images/userimages/4242.jpg",
              "location": "Texas",
              "joined_at": "2020-05-14T18:30:00+00:00",
              "anime_statistics": {
                "num_items_watching": 9,
                "num_items_completed": 115,
                "num_items_on_hold": 4,
                "num_items_dropped": 3,
                "num_items_plan_to_watch": 31,
                "num_items": 162,
                "num_days_watched": 48.6,
                "num_days_watching": 2.4,
                "num_days_completed": 44.1,
                "num_days_on_hold": 1.2,
                "num_days_dropped": 0.9,
                "num_days": 48.6,
                "num_episodes": 2910,
                "num_times_rewatched": 5,
                "mean_score": 8.12
              }
            }
        """.trimIndent()

        val dto = NetworkFactory.sharedJson.decodeFromString(MalUserProfileDto.serializer(), fullJson)
        val mapped = ProfileDtoMapper.fromMalUserProfile(dto)

        assertEquals(AuthProvider.MAL, mapped.provider)
        assertEquals(4242L, mapped.userId)
        assertEquals("manny0730", mapped.username)
        assertEquals("https://cdn.myanimelist.net/images/userimages/4242.jpg", mapped.avatarUrl)
        assertEquals("Texas", mapped.location)
        assertNotNull(mapped.joinedEpochSec)

        val anime = mapped.animeStats!!
        assertEquals(162, anime.totalCount)
        assertEquals(9, anime.statusDistribution.watching)
        assertEquals(115, anime.statusDistribution.completed)
        assertEquals(4, anime.statusDistribution.onHold)
        assertEquals(3, anime.statusDistribution.dropped)
        assertEquals(31, anime.statusDistribution.planToWatch)
        assertEquals(48.6, anime.daysWatched!!, 0.001)
        assertEquals(2910, anime.unitsCompleted)
        assertEquals(5, anime.rewatchedCount)
        assertEquals(8.12, anime.meanScore10, 0.001)
        assertNull(mapped.mangaStats)

        // Minimal payload omitting nullable picture & location
        val minimalJson = """
            {
              "id": 99,
              "name": "NoPicUser",
              "picture": null,
              "anime_statistics": {
                "num_items_watching": 2,
                "num_items_completed": 10,
                "num_items": 12,
                "num_days_watched": 3.5,
                "num_episodes": 210,
                "mean_score": 7.5
              }
            }
        """.trimIndent()

        val minimal = ProfileDtoMapper.fromMalUserProfile(
            NetworkFactory.sharedJson.decodeFromString(MalUserProfileDto.serializer(), minimalJson),
        )
        assertNull(minimal.avatarUrl)
        assertNull(minimal.location)
        assertNull(minimal.joinedEpochSec)
        assertEquals(12, minimal.animeStats!!.totalCount)
    }

    @Test
    fun aniListFullViewerJson_parsesStatisticsRepeatingFoldGenresAndFavouritesWithIdMal() {
        val json = """
            {
              "data": {
                "Viewer": {
                  "id": 8888,
                  "name": "MannyAL",
                  "avatar": { "large": "https://s4.anilist.co/file/avatar.png" },
                  "bannerImage": "https://s4.anilist.co/file/banner.jpg",
                  "createdAt": 1609459200,
                  "mediaListOptions": { "scoreFormat": "POINT_10_DECIMAL" },
                  "statistics": {
                    "anime": {
                      "count": 140,
                      "meanScore": 82.5,
                      "minutesWatched": 57600,
                      "episodesWatched": 2400,
                      "statuses": [
                        { "status": "CURRENT", "count": 8 },
                        { "status": "REPEATING", "count": 2 },
                        { "status": "COMPLETED", "count": 100 },
                        { "status": "PAUSED", "count": 5 },
                        { "status": "PLANNING", "count": 20 },
                        { "status": "DROPPED", "count": 5 }
                      ],
                      "genres": [
                        { "genre": "Action", "count": 52 },
                        { "genre": "Fantasy", "count": 41 }
                      ]
                    },
                    "manga": {
                      "count": 25,
                      "meanScore": 84.0,
                      "chaptersRead": 1450,
                      "volumesRead": 92,
                      "statuses": [
                        { "status": "CURRENT", "count": 5 },
                        { "status": "COMPLETED", "count": 12 },
                        { "status": "PLANNING", "count": 8 }
                      ],
                      "genres": [
                        { "genre": "Adventure", "count": 14 }
                      ]
                    }
                  },
                  "favourites": {
                    "anime": {
                      "nodes": [
                        {
                          "id": 154587,
                          "idMal": 52991,
                          "title": {
                            "romaji": "Sousou no Frieren",
                            "english": "Frieren: Beyond Journey's End",
                            "native": "葬送のフリーレン"
                          },
                          "coverImage": { "large": "https://s4.anilist.co/cover/frieren.jpg" },
                          "format": "TV",
                          "episodes": 28,
                          "averageScore": 91,
                          "status": "FINISHED"
                        }
                      ]
                    },
                    "manga": {
                      "nodes": [
                        {
                          "id": 30002,
                          "idMal": 2,
                          "title": {
                            "romaji": "Berserk",
                            "english": "Berserk",
                            "native": "ベルセルク"
                          },
                          "coverImage": { "large": "https://s4.anilist.co/cover/berserk.jpg" },
                          "format": "MANGA",
                          "chapters": 380,
                          "volumes": 42,
                          "averageScore": 94,
                          "status": "RELEASING"
                        }
                      ]
                    }
                  }
                }
              }
            }
        """.trimIndent()

        val resp = NetworkFactory.sharedJson.decodeFromString(
            AniListFullViewerResponseDto.serializer(),
            json,
        )
        val mapped = ProfileDtoMapper.fromAniListFullViewer(resp.data!!.viewer!!)

        assertEquals(AuthProvider.ANILIST, mapped.provider)
        assertEquals("MannyAL", mapped.username)
        assertEquals("https://s4.anilist.co/file/banner.jpg", mapped.bannerUrl)
        assertEquals(1609459200L, mapped.joinedEpochSec)

        val anime = mapped.animeStats!!
        assertEquals(140, anime.totalCount)
        assertEquals(10, anime.statusDistribution.watching) // 8 CURRENT + 2 REPEATING
        assertEquals(100, anime.statusDistribution.completed)
        assertEquals(5, anime.statusDistribution.onHold)
        assertEquals(20, anime.statusDistribution.planToWatch)
        assertEquals(5, anime.statusDistribution.dropped)
        assertEquals(40.0, anime.daysWatched!!, 0.001) // 57600 / 1440
        assertEquals(8.25, anime.meanScore10, 0.001)
        assertEquals(listOf(GenreStat("Action", 52), GenreStat("Fantasy", 41)), anime.topGenres)

        val manga = mapped.mangaStats!!
        assertEquals(25, manga.totalCount)
        assertEquals(1450, manga.unitsCompleted)
        assertEquals(92, manga.volumesRead)
        assertEquals(8.4, manga.meanScore10, 0.001)

        assertEquals(1, mapped.favouriteAnime.size)
        val favAnime = mapped.favouriteAnime.single()
        assertEquals(MediaTypeKind.ANIME, favAnime.mediaTypeKind)
        assertEquals(154587L, favAnime.providerMediaId)
        assertEquals(52991L, favAnime.idMal)
        assertEquals("葬送のフリーレン", favAnime.titleNative)
        assertEquals(9.1, favAnime.meanScore10!!, 0.001)

        assertEquals(1, mapped.favouriteManga.size)
        val favManga = mapped.favouriteManga.single()
        assertEquals(MediaTypeKind.MANGA, favManga.mediaTypeKind)
        assertEquals(2L, favManga.idMal)
        assertEquals(42, favManga.totalVolumes)
    }
}
