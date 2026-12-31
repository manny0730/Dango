package com.manny0730.dango.data.auth

import com.manny0730.dango.core.security.AuthProvider
import com.manny0730.dango.core.security.PkcePair
import java.net.URI
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class OAuthUriCodecTest {

    @Test
    fun buildMalAuthorizeUrl_enforcesPlainPkceAndExpectedRedirectUri() {
        val pkce = PkcePair(
            codeVerifier = "a".repeat(64),
            codeChallenge = "a".repeat(64),
        )
        val url = OAuthUriCodec.buildMalAuthorizeUrl(
            clientId = "mal_client_123",
            pkce = pkce,
            state = "state_token_xyz",
        )

        val uri = URI(url)
        assertEquals("https", uri.scheme)
        assertEquals("myanimelist.net", uri.host)
        assertEquals("/v1/oauth2/authorize", uri.path)
        assertTrue(uri.rawQuery.contains("response_type=code"))
        assertTrue(uri.rawQuery.contains("client_id=mal_client_123"))
        assertTrue(uri.rawQuery.contains("code_challenge_method=plain"))
        assertTrue(uri.rawQuery.contains("code_challenge=${pkce.codeVerifier}"))
        assertTrue(uri.rawQuery.contains("redirect_uri=dango%3A%2F%2Fauth%2Fmal"))
        assertTrue(uri.rawQuery.contains("state=state_token_xyz"))
    }

    @Test
    fun buildAniListAuthorizeUrl_usesImplicitTokenGrant() {
        val url = OAuthUriCodec.buildAniListAuthorizeUrl(
            clientId = "9876",
            state = "al_state_1",
        )

        val uri = URI(url)
        assertEquals("https", uri.scheme)
        assertEquals("anilist.co", uri.host)
        assertEquals("/api/v2/oauth/authorize", uri.path)
        assertTrue(uri.rawQuery.contains("client_id=9876"))
        assertTrue(uri.rawQuery.contains("response_type=token"))
        assertTrue(uri.rawQuery.contains("state=al_state_1"))
    }

    @Test
    fun parseCallback_parsesMalQueryCodeAndState() {
        val parsed = OAuthUriCodec.parseCallback(
            "dango://auth/mal?code=auth_code_99&state=csrf_state_1",
        )

        assertEquals(
            ParsedOAuthCallback.MalSuccess(code = "auth_code_99", state = "csrf_state_1"),
            parsed,
        )
    }

    @Test
    fun parseCallback_parsesAniListTokenFromFragmentOnly() {
        val parsed = OAuthUriCodec.parseCallback(
            "dango://auth/anilist#access_token=jwt.token.value&token_type=Bearer&expires_in=31536000&state=s1",
        )

        assertEquals(
            ParsedOAuthCallback.AniListSuccess(
                accessToken = "jwt.token.value",
                expiresInSeconds = 31_536_000L,
                state = "s1",
            ),
            parsed,
        )
    }

    @Test
    fun parseCallback_rejectsAniListTokenInQueryParameters() {
        val parsed = OAuthUriCodec.parseCallback(
            "dango://auth/anilist?access_token=injected_query_token&expires_in=3600",
        )

        assertTrue(parsed is ParsedOAuthCallback.Invalid)
        assertEquals(AuthProvider.ANILIST, parsed.provider)
    }

    @Test
    fun parseCallback_recognizesProviderDeniedErrorInQueryAndFragment() {
        val malError = OAuthUriCodec.parseCallback(
            "dango://auth/mal?error=access_denied&error_description=User+denied",
        )
        val aniListError = OAuthUriCodec.parseCallback(
            "dango://auth/anilist#error=access_denied",
        )

        assertEquals(
            ParsedOAuthCallback.ProviderError(AuthProvider.MAL, "access_denied", "User denied"),
            malError,
        )
        assertEquals(
            ParsedOAuthCallback.ProviderError(AuthProvider.ANILIST, "access_denied", null),
            aniListError,
        )
    }

    @Test
    fun isAuthCallbackUri_acceptsOnlyExactAuthPaths() {
        assertTrue(OAuthUriCodec.isAuthCallbackUri("dango://auth/mal?code=1"))
        assertTrue(OAuthUriCodec.isAuthCallbackUri("dango://auth/anilist#access_token=1"))
        assertFalse(OAuthUriCodec.isAuthCallbackUri("dango://auth/other"))
        assertFalse(OAuthUriCodec.isAuthCallbackUri("https://auth/mal"))
        assertFalse(OAuthUriCodec.isAuthCallbackUri(null))
    }
}
