package com.manny0730.dango.core.security

import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64

data class PkcePair(
    val codeVerifier: String,
    val codeChallenge: String,
    val challengeMethod: String = METHOD_PLAIN,
) {
    companion object {
        const val METHOD_PLAIN = "plain"
    }
}

interface OAuthRandomGenerator {
    fun generateMalPkce(): PkcePair
    fun generateState(): String
}

object PkceGenerator : OAuthRandomGenerator {
    // 64 random bytes -> 86 Base64URL chars (strictly within RFC 7636 43..128 bounds)
    private const val PKCE_BYTE_LENGTH = 64
    // 32 random bytes -> 43 Base64URL chars (256 bits of CSRF entropy)
    private const val STATE_BYTE_LENGTH = 32

    private val secureRandom = SecureRandom()
    private val base64UrlEncoder = Base64.getUrlEncoder().withoutPadding()

    override fun generateMalPkce(): PkcePair {
        val bytes = ByteArray(PKCE_BYTE_LENGTH)
        secureRandom.nextBytes(bytes)
        val verifier = base64UrlEncoder.encodeToString(bytes)
        // MyAnimeList OAuth2 only accepts code_challenge_method=plain (challenge == verifier).
        return PkcePair(
            codeVerifier = verifier,
            codeChallenge = verifier,
            challengeMethod = PkcePair.METHOD_PLAIN,
        )
    }

    override fun generateState(): String {
        val bytes = ByteArray(STATE_BYTE_LENGTH)
        secureRandom.nextBytes(bytes)
        return base64UrlEncoder.encodeToString(bytes)
    }

    fun constantTimeEquals(expected: String?, actual: String?): Boolean {
        if (expected.isNullOrEmpty() || actual.isNullOrEmpty()) return false
        return MessageDigest.isEqual(
            expected.toByteArray(Charsets.UTF_8),
            actual.toByteArray(Charsets.UTF_8),
        )
    }
}
