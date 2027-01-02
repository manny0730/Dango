package com.manny0730.dango.core.preferences

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class TitleResolverTest {

    @Test
    fun resolve_respectsEnglishRomajiAndNativePriorityOrder() {
        val en = "Frieren: Beyond Journey's End"
        val romaji = "Sousou no Frieren"
        val native = "葬送のフリーレン"

        assertEquals(
            en,
            TitleResolver.resolve(en, romaji, native, TitleLanguagePreference.ENGLISH),
        )
        assertEquals(
            romaji,
            TitleResolver.resolve(en, romaji, native, TitleLanguagePreference.ROMAJI),
        )
        assertEquals(
            native,
            TitleResolver.resolve(en, romaji, native, TitleLanguagePreference.NATIVE),
        )
    }

    @Test
    fun resolve_fallsBackCleanlyWhenPreferredOrIntermediateTitlesAreNullOrBlank() {
        // ENGLISH -> Romaji -> Native
        assertEquals(
            "Sousou no Frieren",
            TitleResolver.resolve("   ", "Sousou no Frieren", "葬送のフリーレン", TitleLanguagePreference.ENGLISH),
        )
        assertEquals(
            "葬送のフリーレン",
            TitleResolver.resolve(null, " ", "葬送のフリーレン", TitleLanguagePreference.ENGLISH),
        )

        // ROMAJI -> English -> Native
        assertEquals(
            "Frieren",
            TitleResolver.resolve("Frieren", "", "葬送のフリーレン", TitleLanguagePreference.ROMAJI),
        )
        assertEquals(
            "葬送のフリーレン",
            TitleResolver.resolve(null, null, "葬送のフリーレン", TitleLanguagePreference.ROMAJI),
        )

        // NATIVE -> Romaji -> English (also covers Room rows with null titleNative)
        assertEquals(
            "Sousou no Frieren",
            TitleResolver.resolve("Frieren", "Sousou no Frieren", null, TitleLanguagePreference.NATIVE),
        )
        assertEquals(
            "Frieren",
            TitleResolver.resolve("Frieren", "  ", " ", TitleLanguagePreference.NATIVE),
        )

        // Never returns blank when fallback is provided.
        assertEquals(
            "#52991",
            TitleResolver.resolve(null, "   ", null, TitleLanguagePreference.NATIVE, fallback = "#52991"),
        )
    }

    @Test
    fun resolveAlternative_returnsDistinctSecondaryTitleOrNull() {
        assertEquals(
            "Sousou no Frieren",
            TitleResolver.resolveAlternative(
                titleEnglish = "Frieren",
                titleRomaji = "Sousou no Frieren",
                titleNative = "葬送のフリーレン",
                preference = TitleLanguagePreference.ENGLISH,
            ),
        )
        assertEquals(
            "Frieren",
            TitleResolver.resolveAlternative(
                titleEnglish = "Frieren",
                titleRomaji = "Sousou no Frieren",
                titleNative = "葬送のフリーレン",
                preference = TitleLanguagePreference.ROMAJI,
            ),
        )
        assertEquals(
            "Sousou no Frieren",
            TitleResolver.resolveAlternative(
                titleEnglish = "Frieren",
                titleRomaji = "Sousou no Frieren",
                titleNative = "葬送のフリーレン",
                preference = TitleLanguagePreference.NATIVE,
            ),
        )
        assertNull(
            TitleResolver.resolveAlternative(
                titleEnglish = "Dandadan",
                titleRomaji = "dandadan",
                titleNative = null,
                preference = TitleLanguagePreference.ENGLISH,
            ),
        )
    }
}
