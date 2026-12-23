package com.cloudbasepredictor.web

import androidx.compose.ui.geometry.Rect
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertSame

class WebOverlayTest {
    @Test
    fun cutoutLeavesTheCardOpenInCoordinatesOfTheView() {
        val path = htmlViewCutoutPath(
            view = Rect(80f, 60f, 480f, 660f),
            card = Rect(100f, 160f, 300f, 360f),
            cornerRadius = 28f,
        ).replace(".0", "")

        assertEquals(
            "M0 0H400V600H0Z" +
                "M48 100H192A28 28 0 0 1 220 128V272A28 28 0 0 1 192 300H48A28 28 0 0 1 20 272V128A28 28 0 0 1 48 100Z",
            path,
        )
    }

    @Test
    fun cardBesideTheViewCutsNothing() {
        val path = htmlViewCutoutPath(
            view = Rect(0f, 500f, 400f, 600f),
            card = Rect(20f, 100f, 380f, 400f),
            cornerRadius = 28f,
        ).replace(".0", "")

        assertEquals("M0 0H400V100H0Z", path)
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
