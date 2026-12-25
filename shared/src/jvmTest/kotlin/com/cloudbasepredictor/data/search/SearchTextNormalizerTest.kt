package com.cloudbasepredictor.data.search

import java.text.Normalizer
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** The fold table of [foldForSearch] against the JDK's Unicode decomposition, which wasm does not have. */
class SearchTextNormalizerTest {
    @Test
    fun latinLettersFoldToTheBaseLetterOfTheirDecomposition() {
        val latinRanges = listOf(0x00C0..0x024F, 0x1E00..0x1EFF)
        var checked = 0
        for (code in latinRanges.flatMap { it.toList() }) {
            val char = code.toChar()
            val base = Normalizer.normalize(char.toString(), Normalizer.Form.NFD).replace(MARKS, "")
            if (base.length != 1 || base == char.toString() || !base[0].isAsciiLetter()) continue
            assertEquals(base.lowercase(), char.toString().foldForSearch(), "U+%04X %s".format(code, char))
            checked++
        }
        assertTrue(checked > MINIMUM_CHECKED, "checked $checked letters")
    }

    private fun Char.isAsciiLetter() = this in 'a'..'z' || this in 'A'..'Z'

    private companion object {
        val MARKS = Regex("\\p{M}+")
        const val MINIMUM_CHECKED = 450
    }
}
