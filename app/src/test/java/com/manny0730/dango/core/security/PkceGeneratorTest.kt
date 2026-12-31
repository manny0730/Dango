package com.manny0730.dango.core.security

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PkceGeneratorTest {

    private val unreservedCharsetRegex = Regex("^[A-Za-z0-9\\-._~]+$")

    @Test
    fun generateMalPkce_usesPlainMethodAndValidVerifierLength() {
        val pair = PkceGenerator.generateMalPkce()

        assertEquals(PkcePair.METHOD_PLAIN, pair.challengeMethod)
        assertEquals(pair.codeVerifier, pair.codeChallenge)
        assertTrue(pair.codeVerifier.length in 43..128)
        assertTrue(unreservedCharsetRegex.matches(pair.codeVerifier))
    }

    @Test
    fun generateMalPkce_andState_produceDistinctValues() {
        val firstPkce = PkceGenerator.generateMalPkce()
        val secondPkce = PkceGenerator.generateMalPkce()
        val firstState = PkceGenerator.generateState()
        val secondState = PkceGenerator.generateState()

        assertNotEquals(firstPkce.codeVerifier, secondPkce.codeVerifier)
        assertNotEquals(firstState, secondState)
        assertTrue(firstState.length >= 32)
        assertTrue(unreservedCharsetRegex.matches(firstState))
    }

    @Test
    fun constantTimeEquals_matchesOnlyIdenticalNonEmptyStrings() {
        assertTrue(PkceGenerator.constantTimeEquals("abc-123_XYZ", "abc-123_XYZ"))
        assertFalse(PkceGenerator.constantTimeEquals("abc-123_XYZ", "abc-123_XYz"))
        assertFalse(PkceGenerator.constantTimeEquals("abc", "abcd"))
        assertFalse(PkceGenerator.constantTimeEquals("", ""))
        assertFalse(PkceGenerator.constantTimeEquals(null, "abc"))
        assertFalse(PkceGenerator.constantTimeEquals("abc", null))
    }
}
