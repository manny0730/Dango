package com.manny0730.dango.data.catalog

object CatalogQuerySanitizer {

    const val MAL_MIN_LATIN_CHARS = 3
    const val MAL_MAX_QUERY_LENGTH = 64
    private const val ANILIST_MAX_QUERY_LENGTH = 128

    private val WHITESPACE_REGEX = Regex("\\s+")
    private val BR_TAG_REGEX = Regex("(?i)<br\\s*/?>")
    private val PARAGRAPH_BREAK_REGEX = Regex("(?i)</p\\s*>\\s*<p[^>]*>")
    private val PARAGRAPH_TAG_REGEX = Regex("(?i)</?p[^>]*>")
    private val HTML_TAG_REGEX = Regex("<[^>]+>")
    private val HTML_ENTITY_REGEX = Regex("&(#x[0-9a-fA-F]+|#[0-9]+|[a-zA-Z]+);")
    private val EXCESS_NEWLINES_REGEX = Regex("\n{3,}")

    /**
     * Normalizes and validates a query for MyAnimeList `GET /v2/anime` and `GET /v2/manga`.
     *
     * MAL rejects Latin queries shorter than 3 characters and queries longer than 64 characters
     * with HTTP 400. Queries containing 1+ CJK characters (Han/Hiragana/Katakana/Hangul) pass
     * even at length 1. Long titles are truncated cleanly on a word boundary to `<= 64` chars.
     */
    fun sanitizeMalQuery(raw: String): String? {
        val collapsed = raw.trim().replace(WHITESPACE_REGEX, " ")
        if (collapsed.isEmpty()) return null
        if (!meetsMalMinLength(collapsed)) return null
        if (collapsed.length <= MAL_MAX_QUERY_LENGTH) return collapsed

        val window = collapsed.substring(0, MAL_MAX_QUERY_LENGTH)
        val truncated = if (collapsed[MAL_MAX_QUERY_LENGTH] == ' ') {
            window.trimEnd()
        } else {
            val lastSpace = window.lastIndexOf(' ')
            val wordBoundaryCandidate = if (lastSpace > 0) {
                window.substring(0, lastSpace).trimEnd()
            } else {
                ""
            }
            if (wordBoundaryCandidate.isNotEmpty() && meetsMalMinLength(wordBoundaryCandidate)) {
                wordBoundaryCandidate
            } else {
                window.trimEnd()
            }
        }
        return truncated.takeIf { it.isNotEmpty() && meetsMalMinLength(it) }
    }

    fun sanitizeAniListQuery(raw: String): String? {
        val collapsed = raw.trim().replace(WHITESPACE_REGEX, " ")
        if (collapsed.isEmpty()) return null
        return if (collapsed.length <= ANILIST_MAX_QUERY_LENGTH) {
            collapsed
        } else {
            val window = collapsed.substring(0, ANILIST_MAX_QUERY_LENGTH)
            val lastSpace = window.lastIndexOf(' ')
            if (lastSpace > 0) window.substring(0, lastSpace).trimEnd() else window.trimEnd()
        }
    }

    /**
     * Strips residual HTML tags and decodes common HTML entities from AniList/MAL synopses
     * without requiring Android framework classes, keeping JVM unit testing direct.
     */
    fun stripSynopsisHtml(raw: String?): String? {
        if (raw.isNullOrBlank()) return null

        val normalized = raw
            .replace("\r\n", "\n")
            .replace('\r', '\n')
            .replace(BR_TAG_REGEX, "\n")
            .replace(PARAGRAPH_BREAK_REGEX, "\n\n")
            .replace(PARAGRAPH_TAG_REGEX, "\n")
            .replace(HTML_TAG_REGEX, "")

        val decoded = HTML_ENTITY_REGEX.replace(normalized) { match ->
            decodeHtmlEntity(match.groupValues[1]) ?: match.value
        }

        val cleaned = decoded
            .lines()
            .joinToString("\n") { it.trimEnd() }
            .replace(EXCESS_NEWLINES_REGEX, "\n\n")
            .trim()

        return cleaned.takeIf { it.isNotBlank() }
    }

    private fun meetsMalMinLength(text: String): Boolean {
        if (containsCjk(text)) return text.isNotEmpty()
        var latinOrDigitCount = 0
        for (ch in text) {
            if (ch.isLetterOrDigit()) {
                latinOrDigitCount++
                if (latinOrDigitCount >= MAL_MIN_LATIN_CHARS) return true
            }
        }
        return false
    }

    internal fun containsCjk(text: String): Boolean {
        var index = 0
        while (index < text.length) {
            val codePoint = Character.codePointAt(text, index)
            val script = Character.UnicodeScript.of(codePoint)
            if (
                script == Character.UnicodeScript.HAN ||
                script == Character.UnicodeScript.HIRAGANA ||
                script == Character.UnicodeScript.KATAKANA ||
                script == Character.UnicodeScript.HANGUL
            ) {
                return true
            }
            index += Character.charCount(codePoint)
        }
        return false
    }

    private fun decodeHtmlEntity(entity: String): String? = when {
        entity.startsWith("#x", ignoreCase = true) -> {
            val codePoint = entity.substring(2).toIntOrNull(16)
            codePointToString(codePoint)
        }

        entity.startsWith("#") -> {
            val codePoint = entity.substring(1).toIntOrNull(10)
            codePointToString(codePoint)
        }

        else -> when (entity.lowercase()) {
            "amp" -> "&"
            "quot" -> "\""
            "apos" -> "'"
            "lt" -> "<"
            "gt" -> ">"
            "nbsp" -> " "
            "mdash" -> "—"
            "ndash" -> "–"
            "hellip" -> "…"
            "rsquo" -> "’"
            "lsquo" -> "‘"
            "rdquo" -> "”"
            "ldquo" -> "“"
            else -> null
        }
    }

    private fun codePointToString(codePoint: Int?): String? {
        if (codePoint == null || codePoint <= 0 || !Character.isValidCodePoint(codePoint)) {
            return null
        }
        return String(Character.toChars(codePoint))
    }
}
