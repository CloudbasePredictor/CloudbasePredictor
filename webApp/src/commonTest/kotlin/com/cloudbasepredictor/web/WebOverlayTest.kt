package com.cloudbasepredictor.web

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.PathOperation
import androidx.compose.ui.graphics.vector.PathParser
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

class WebOverlayTest {
    private val view = Rect(80f, 60f, 480f, 660f)

    @Test
    fun viewGivesWayToTheCardOnly() {
        val path = cutout(Rect(100f, 160f, 300f, 360f))

        for (x in listOf(130f, 200f, 270f)) {
            assertTrue(path.shows(x, 158f), "above the card at $x")
            assertFalse(path.shows(x, 162f), "top edge at $x")
            assertFalse(path.shows(x, 358f), "bottom edge at $x")
            assertTrue(path.shows(x, 362f), "below the card at $x")
        }
        for (y in listOf(190f, 260f, 330f)) {
            assertTrue(path.shows(98f, y), "left of the card at $y")
            assertFalse(path.shows(102f, y), "left edge at $y")
            assertFalse(path.shows(298f, y), "right edge at $y")
            assertTrue(path.shows(302f, y), "right of the card at $y")
        }
        // The corners are round: the view shows 4 px inside the rectangle, the card 10 px inside.
        for ((x, inX) in listOf(100f to 1f, 300f to -1f)) {
            for ((y, inY) in listOf(160f to 1f, 360f to -1f)) {
                assertTrue(path.shows(x + 4f * inX, y + 4f * inY), "outside the corner at $x, $y")
                assertFalse(path.shows(x + 10f * inX, y + 10f * inY), "inside the corner at $x, $y")
            }
        }
    }

    @Test
    fun viewGivesWayToEveryCardAlsoWhereOneLiesOnAnother() {
        val path = cutout(Rect(100f, 160f, 300f, 360f), Rect(140f, 200f, 340f, 260f))

        assertFalse(path.shows(120f, 300f), "only the lower card")
        assertFalse(path.shows(200f, 230f), "both cards")
        assertFalse(path.shows(320f, 230f), "only the upper card")
        assertTrue(path.shows(320f, 300f), "beside both cards")
    }

    @Test
    fun cardBesideTheViewCutsNothing() {
        val path = cutout(Rect(500f, 100f, 700f, 400f))

        assertTrue(path.shows(81f, 61f))
        assertTrue(path.shows(479f, 250f))
    }

    @Test
    fun viewBehindTheCardsCompletelyGetsAPathThatShowsNothing() {
        val halves = listOf(Rect(0f, 0f, 300f, 800f), Rect(200f, 0f, 600f, 800f))

        assertEquals("M0 0Z", htmlViewCutoutPath(view, halves, cornerRadius = 28f))
    }

    @Test
    fun everyOverlayDimsThePageBehindIt() {
        assertEquals(1f, brightnessBehindOverlays(0))
        assertEquals(0.5f, brightnessBehindOverlays(1))
        assertEquals(0.25f, brightnessBehindOverlays(2))
    }

    /** The visible part of [view] as a browser reads it. */
    private fun cutout(vararg cards: Rect): Path =
        PathParser().parsePathString(htmlViewCutoutPath(view, cards.toList(), cornerRadius = 28f))
            .toPath()
            .apply { fillType = PathFillType.EvenOdd }

    /** Whether the view is visible at this place of the page. */
    private fun Path.shows(x: Float, y: Float): Boolean {
        val place = Path().apply { addRect(Rect(Offset(x - view.left, y - view.top), radius = 0.5f)) }
        return !Path.combine(PathOperation.Intersect, this, place).isEmpty
    }

    @Test
    fun lastOpenedOverlayIsOnTopUntilItCloses() {
        val state = WebOverlayState()
        val first = WebOverlayEntry()
        val second = WebOverlayEntry()
        assertNull(state.top)

        state.open(first)
        state.open(second)
        assertSame(second, state.top)

        state.close(second)
        assertSame(first, state.top)
        state.close(first)
        assertNull(state.top)
    }
}
