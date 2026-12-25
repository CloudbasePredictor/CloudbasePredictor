package com.cloudbasepredictor.ui.screens.forecast

import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.createFontFamilyResolver
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.sp
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Needs the real font of the web, so it runs in the browser only. */
class PlaceNameFontSizeTest {
    private val measurer = TextMeasurer(createFontFamilyResolver(), Density(2f), LayoutDirection.Ltr)

    @Test
    fun aLongNameShrinksUntilItFitsWhole() {
        val room = width(LONG_NAME, FULL_SIZE.value) * 3 / 4

        val size = placeNameFontSize(measurer, LONG_NAME, STYLE, room)

        assertTrue(size < FULL_SIZE, "$size")
        assertTrue(width(LONG_NAME, size.value) <= room, "${width(LONG_NAME, size.value)} > $room")
    }

    @Test
    fun aNameThatFitsKeepsItsSize() {
        assertEquals(FULL_SIZE, placeNameFontSize(measurer, LONG_NAME, STYLE, width(LONG_NAME, FULL_SIZE.value)))
    }

    @Test
    fun aNameTooLongEvenAtTheSmallestSizeStaysThere() {
        assertEquals(12.sp, placeNameFontSize(measurer, LONG_NAME, STYLE, maxWidthPx = 40))
    }

    // Why the size is measured: on the web a cut line does not say it was ellipsized, which is all that
    // TextAutoSize asks of a one-line text with an ellipsis. When this starts to fail, TextAutoSize would do.
    @Test
    fun theWebDoesNotTellThatALineWasEllipsized() {
        val layout = measurer.measure(
            LONG_NAME,
            STYLE,
            overflow = TextOverflow.Ellipsis,
            maxLines = 1,
            constraints = Constraints(maxWidth = width(LONG_NAME, FULL_SIZE.value) / 2),
        )

        assertTrue(layout.hasVisualOverflow)
        assertTrue(!layout.isLineEllipsized(0))
    }

    private fun width(text: String, size: Float): Int =
        measurer.measure(text, STYLE.copy(fontSize = size.sp), softWrap = false, maxLines = 1).size.width

    private companion object {
        const val LONG_NAME = "Brauneck, Bavaria, Germany"
        val FULL_SIZE = 22.sp
        val STYLE = TextStyle(fontSize = FULL_SIZE)
    }
}
