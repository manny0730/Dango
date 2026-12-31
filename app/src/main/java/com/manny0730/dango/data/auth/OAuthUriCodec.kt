package com.manny0730.dango.data.auth

import com.manny0730.dango.core.security.AuthProvider
import com.manny0730.dango.core.security.PkcePair
import java.net.URI
import java.net.URLDecoder
import java.net.URLEncoder

sealed interface ParsedOAuthCallback {
    val provider: AuthProvider?

    data class MalSuccess(
        val code: String,
        val state: String?,
    ) : ParsedOAuthCallback {
        override val provider: AuthProvider = AuthProvider.MAL
    }

    data class AniListSuccess(
        val accessToken: String,
        val expiresInSeconds: Long,
        val state: String?,
    ) : ParsedOAuthCallback {
        override val provider: AuthProvider = AuthProvider.ANILIST
    }

    data class ProviderError(
        override val provider: AuthProvider,
        val error: String,
        val description: String?,
    ) : ParsedOAuthCallback

    data class Invalid(
        override val provider: AuthProvider?,
        val reason: String,
    ) : ParsedOAuthCallback
}

object OAuthUriCodec {
    const val SCHEME = "dango"
    const val AUTH_HOST = "auth"
    const val MAL_PATH = "/mal"
    const val ANILIST_PATH = "/anilist"

    const val MAL_REDIRECT_URI = "$SCHEME://$AUTH_HOST$MAL_PATH"
    const val ANILIST_REDIRECT_URI = "$SCHEME://$AUTH_HOST$ANILIST_PATH"

    private const val MAL_AUTHORIZE_BASE = "https://myanimelist.net/v1/oauth2/authorize"
    private const val ANILIST_AUTHORIZE_BASE = "https://anilist.co/api/v2/oauth/authorize"
    private const val DEFAULT_ANILIST_EXPIRES_IN_SECONDS = 31_536_000L

    fun buildMalAuthorizeUrl(
        clientId: String,
        pkce: PkcePair,
        state: String,
    ): String {
        val params = listOf(
            "response_type" to "code",
            "client_id" to clientId,
            "code_challenge" to pkce.codeChallenge,
            "code_challenge_method" to PkcePair.METHOD_PLAIN,
            "redirect_uri" to MAL_REDIRECT_URI,
            "state" to state,
        )
        return "$MAL_AUTHORIZE_BASE?${encodeParams(params)}"
    }

    fun buildAniListAuthorizeUrl(
        clientId: String,
        state: String,
    ): String {
        val params = listOf(
            "client_id" to clientId,
            "response_type" to "token",
            "state" to state,
        )
        return "$ANILIST_AUTHORIZE_BASE?${encodeParams(params)}"
    }

    fun isAuthCallbackUri(uriString: String?): Boolean {
        if (uriString.isNullOrBlank()) return false
        val uri = runCatching { URI(uriString) }.getOrNull() ?: return false
        return uri.scheme == SCHEME &&
            uri.host == AUTH_HOST &&
            (uri.path == MAL_PATH || uri.path == ANILIST_PATH)
    }

    fun parseCallback(uriString: String): ParsedOAuthCallback {
        val uri = runCatching { URI(uriString) }.getOrNull()
            ?: return ParsedOAuthCallback.Invalid(null, "Malformed callback URI.")

        if (uri.scheme != SCHEME || uri.host != AUTH_HOST) {
            return ParsedOAuthCallback.Invalid(null, "Unexpected callback host or scheme.")
        }

        return when (uri.path) {
            MAL_PATH -> parseMalCallback(uri)
            ANILIST_PATH -> parseAniListCallback(uri)
            else -> ParsedOAuthCallback.Invalid(null, "Unsupported auth callback path.")
        }
    }

    private fun parseMalCallback(uri: URI): ParsedOAuthCallback {
        val query = parseKeyValuePairs(uri.rawQuery)
        val error = query["error"]
        if (!error.isNullOrBlank()) {
            return ParsedOAuthCallback.ProviderError(
                provider = AuthProvider.MAL,
                error = error,
                description = query["error_description"] ?: query["message"],
            )
        }

        val code = query["code"]
        if (code.isNullOrBlank()) {
            return ParsedOAuthCallback.Invalid(
                provider = AuthProvider.MAL,
                reason = "Missing authorization code in MyAnimeList callback.",
            )
        }

        return ParsedOAuthCallback.MalSuccess(
            code = code,
            state = query["state"],
        )
    }

    private fun parseAniListCallback(uri: URI): ParsedOAuthCallback {
        // AniList Implicit Grant returns access_token and expires_in in the URL fragment ONLY.
        val fragment = parseKeyValuePairs(uri.rawFragment)
        val query = parseKeyValuePairs(uri.rawQuery)

        val error = fragment["error"] ?: query["error"]
        if (!error.isNullOrBlank()) {
            return ParsedOAuthCallback.ProviderError(
                provider = AuthProvider.ANILIST,
                error = error,
                description = fragment["error_description"]
                    ?: query["error_description"]
                    ?: fragment["message"]
                    ?: query["message"],
            )
        }

        val accessToken = fragment["access_token"]
        if (accessToken.isNullOrBlank()) {
            return ParsedOAuthCallback.Invalid(
                provider = AuthProvider.ANILIST,
                reason = "Missing access_token in AniList URL fragment.",
            )
        }

        val expiresIn = fragment["expires_in"]
            ?.toLongOrNull()
            ?.takeIf { it > 0L }
            ?: DEFAULT_ANILIST_EXPIRES_IN_SECONDS

        return ParsedOAuthCallback.AniListSuccess(
            accessToken = accessToken,
            expiresInSeconds = expiresIn,
            state = fragment["state"],
        )
    }

    private fun encodeParams(params: List<Pair<String, String>>): String =
        params.joinToString("&") { (key, value) ->
            "${urlEncode(key)}=${urlEncode(value)}"
        }

    private fun urlEncode(value: String): String =
        URLEncoder.encode(value, Charsets.UTF_8.name())

    private fun parseKeyValuePairs(raw: String?): Map<String, String> {
        if (raw.isNullOrBlank()) return emptyMap()
        val result = LinkedHashMap<String, String>()
        for (pair in raw.split('&')) {
            if (pair.isEmpty()) continue
            val separatorIndex = pair.indexOf('=')
            if (separatorIndex <= 0) continue
            val rawKey = pair.substring(0, separatorIndex)
            val rawValue = pair.substring(separatorIndex + 1)
            val key = decodeComponent(rawKey)
            val value = decodeComponent(rawValue)
            result[key] = value
        }
        return result
    }

    private fun decodeComponent(value: String): String =
        runCatching { URLDecoder.decode(value, Charsets.UTF_8.name()) }.getOrDefault(value)
}
