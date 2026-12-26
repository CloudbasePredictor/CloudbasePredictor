package com.cloudbasepredictor.data.search

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class SearchTextTest {
    @Test
    fun foldingIgnoresCaseAccentsAndPunctuation() {
        assertEquals("santis", "Säntis".foldForSearch())
        assertEquals("santis", "SANTIS".foldForSearch())
        assertEquals("col de la forclaz", "  Col-de-la-Forclaz! ".foldForSearch())
        assertEquals("strasse", "Straße".foldForSearch())
        assertEquals("lodz", "Łódź".foldForSearch())
        assertEquals("aero", "Ærø".foldForSearch())
        assertEquals("da lat", "Đà Lạt".foldForSearch())
        assertEquals("sinaia", "Şinaia".foldForSearch())
        assertEquals("istanbul", "İstanbul".foldForSearch())
        assertEquals("ηρακλειο", "Ηράκλειο".foldForSearch())
        assertEquals("елбрус", "Ёлбрус".foldForSearch())
    }

    @Test
    fun combiningMarksAreDroppedWithoutSplittingTheWord() {
        assertEquals("santis", "Sa\u0308ntis".foldForSearch())
    }

    @Test
    fun digitsStayAndNonLatinScriptsAreLowerCasedOnly() {
        assertEquals("monte 2000", "Monte 2000".foldForSearch())
        assertEquals("富士山", "富士山".foldForSearch())
        assertEquals(listOf("col", "du", "pre"), "Col du Pré".foldForSearch().searchWords())
        assertEquals(emptyList(), "!!".foldForSearch().searchWords())
    }

    @Test
    fun matchTiersOrderTheWayAPilotExpects() {
        fun tier(name: String, query: String) = SearchQueryKey(query).match(name)

        assertEquals(MatchTier.EXACT, tier("Fiesch", "fiesch"))
        assertEquals(MatchTier.PREFIX, tier("Fiesch Kühboden", "FIES"))
        assertEquals(MatchTier.PREFIX, tier("Monte Grappa", "monte gr"))
        assertEquals(MatchTier.WORD_PREFIX, tier("Monte Grappa", "grap"))
        assertEquals(MatchTier.WORD_PREFIX, tier("Col de la Forclaz", "la forc"))
        assertEquals(MatchTier.ALL_WORDS, tier("Grappa, Monte", "monte grap"))
        assertEquals(MatchTier.PREFIX, tier("Säntis", "Sant"))
        assertNull(tier("Brauneck", "rauneck"), "the middle of a word is no match")
        assertNull(tier("Brauneck", ""))
    }
}
