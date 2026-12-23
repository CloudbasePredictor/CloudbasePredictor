package com.cloudbasepredictor.web

import org.jetbrains.skia.FontMgr
import org.jetbrains.skia.FontStyle
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** The canvas never uses the fonts of the device, so a character missing here is drawn as an empty box. */
class CanvasFontTest {
    private val typeface = requireNotNull(FontMgr.default.legacyMakeTypeface("", FontStyle.NORMAL))

    @Test
    fun everyCharacterOfTheInterfaceHasAGlyph() {
        assertTrue('é' in canvasTextCharacters, "The translations are not among the collected characters")
        val missing = canvasTextCharacters.filterKeys { character ->
            scriptsOfHiddenLanguages.none { character in it } && !hasGlyph(character)
        }

        assertEquals(emptyMap(), missing)
    }

    @Test
    fun fontLookupTellsKnownFromMissingCharacters() {
        assertTrue("AЖé›°".all(::hasGlyph))
        assertTrue("→❄☀".none(::hasGlyph))
    }

    private fun hasGlyph(character: Char): Boolean = typeface.getUTF32Glyph(character.code).toInt() != 0
}

// Georgian, Thai and Chinese translations are kept, but not offered while the font lacks their scripts.
private val scriptsOfHiddenLanguages = listOf(
    '\u0E00'..'\u0E7F',
    '\u10A0'..'\u10FF',
    '\u3000'..'\u9FFF',
    '\uFF00'..'\uFFEF',
)
