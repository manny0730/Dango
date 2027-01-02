package com.manny0730.dango.core.preferences

/**
 * Pure-Kotlin title resolver enforcing consistent language preference ordering across Watchlist,
 * Schedule, Discover, Media Overview, Quick Edit, Favorites, and Notifications without ever
 * returning a blank title when any candidate or fallback is available.
 */
object TitleResolver {

    fun resolve(
        titleEnglish: String?,
        titleRomaji: String?,
        titleNative: String?,
        preference: TitleLanguagePreference,
        fallback: String = "",
    ): String {
        val en = titleEnglish.cleanOrNull()
        val romaji = titleRomaji.cleanOrNull()
        val native = titleNative.cleanOrNull()
        val fb = fallback.cleanOrNull()

        return when (preference) {
            TitleLanguagePreference.ENGLISH -> en ?: romaji ?: native ?: fb.orEmpty()
            TitleLanguagePreference.ROMAJI -> romaji ?: en ?: native ?: fb.orEmpty()
            TitleLanguagePreference.NATIVE -> native ?: romaji ?: en ?: fb.orEmpty()
        }
    }

    /**
     * Resolves the best distinct secondary title beneath the resolved primary title, or `null`
     * when no alternative differs from [resolvedPrimary].
     */
    fun resolveAlternative(
        titleEnglish: String?,
        titleRomaji: String?,
        titleNative: String?,
        preference: TitleLanguagePreference,
        resolvedPrimary: String = resolve(
            titleEnglish = titleEnglish,
            titleRomaji = titleRomaji,
            titleNative = titleNative,
            preference = preference,
        ),
    ): String? {
        val primaryTrim = resolvedPrimary.trim()
        val candidates = when (preference) {
            TitleLanguagePreference.ENGLISH -> listOf(titleRomaji, titleNative, titleEnglish)
            TitleLanguagePreference.ROMAJI -> listOf(titleEnglish, titleNative, titleRomaji)
            TitleLanguagePreference.NATIVE -> listOf(titleRomaji, titleEnglish, titleNative)
        }
        return candidates
            .asSequence()
            .mapNotNull { it.cleanOrNull() }
            .firstOrNull { candidate -> !candidate.equals(primaryTrim, ignoreCase = true) }
    }

    private fun String?.cleanOrNull(): String? = this?.trim()?.takeIf { it.isNotEmpty() }
}
