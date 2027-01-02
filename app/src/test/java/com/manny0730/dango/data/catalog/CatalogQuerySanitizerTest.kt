package com.manny0730.dango.data.catalog

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CatalogQuerySanitizerTest {

    @Test
    fun sanitizeMalQuery_enforcesThreeCharLatinMinAndAllowsSingleCjk() {
        assertNull(CatalogQuerySanitizer.sanitizeMalQuery(""))
        assertNull(CatalogQuerySanitizer.sanitizeMalQuery("   "))
        assertNull(CatalogQuerySanitizer.sanitizeMalQuery("a"))
        assertNull(CatalogQuerySanitizer.sanitizeMalQuery("ab"))
        assertNull(CatalogQuerySanitizer.sanitizeMalQuery("86"))
        assertNull(CatalogQuerySanitizer.sanitizeMalQuery("a b"))
        assertNull(CatalogQuerySanitizer.sanitizeMalQuery("..."))

        assertEquals("Mob", CatalogQuerySanitizer.sanitizeMalQuery("  Mob  "))
        assertEquals("SAO", CatalogQuerySanitizer.sanitizeMalQuery("SAO"))
        assertEquals("Re:Zero", CatalogQuerySanitizer.sanitizeMalQuery("Re:Zero"))

        // Single CJK ideograph / kana / hangul passes without hitting the 3-Latin minimum.
        assertEquals("葬", CatalogQuerySanitizer.sanitizeMalQuery("葬"))
        assertEquals("鬼滅", CatalogQuerySanitizer.sanitizeMalQuery("  鬼滅 "))
        assertEquals("あ", CatalogQuerySanitizer.sanitizeMalQuery("あ"))
        assertEquals("한", CatalogQuerySanitizer.sanitizeMalQuery("한"))
    }

    @Test
    fun sanitizeMalQuery_truncatesLongLightNovelTitleOnWordBoundaryAtMost64Chars() {
        val longTitle =
            "That Time I Got Reincarnated as a Slime in Another World With My Smartphone and a Demon Lord Starter Shop"
        val sanitized = CatalogQuerySanitizer.sanitizeMalQuery(longTitle)!!

        assertTrue("Expected <= 64 chars, got ${sanitized.length}: $sanitized", sanitized.length <= 64)
        assertEquals(
            "That Time I Got Reincarnated as a Slime in Another World With My",
            sanitized,
        )

        // Exact 64-char boundary followed by a space keeps the full 64 characters cleanly.
        val exact64 = "a".repeat(30) + " " + "b".repeat(33) + " extra"
        assertEquals(64, CatalogQuerySanitizer.sanitizeMalQuery(exact64)!!.length)

        // Single unbroken >64 char token falls back safely to a hard 64-char slice.
        val unbroken = "x".repeat(80)
        assertEquals(64, CatalogQuerySanitizer.sanitizeMalQuery(unbroken)!!.length)
    }

    @Test
    fun stripSynopsisHtml_removesStrayTagsAndDecodesEntitiesCleanly() {
        val raw = "First line.<br><br><i>Second</i> <b>line</b> &amp; &quot;quotes&quot; &#039;single&#039; &#x2014; end.<p>Next paragraph&nbsp;here.</p>"
        val cleaned = CatalogQuerySanitizer.stripSynopsisHtml(raw)

        assertEquals(
            "First line.\n\nSecond line & \"quotes\" 'single' — end.\nNext paragraph here.",
            cleaned,
        )
        assertNull(CatalogQuerySanitizer.stripSynopsisHtml("   <br/>  "))
    }
}
