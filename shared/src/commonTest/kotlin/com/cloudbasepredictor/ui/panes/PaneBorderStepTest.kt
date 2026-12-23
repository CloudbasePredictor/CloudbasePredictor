package com.cloudbasepredictor.ui.panes

import androidx.compose.ui.input.key.Key
import kotlin.test.Test
import kotlin.test.assertEquals

class PaneBorderStepTest {
    @Test
    fun arrowsMoveTheBorderTheWayTheyPoint() {
        assertEquals(1, paneBorderStep(Key.DirectionRight, isSideBySide = true, isMirrored = false))
        assertEquals(-1, paneBorderStep(Key.DirectionLeft, isSideBySide = true, isMirrored = false))
        assertEquals(1, paneBorderStep(Key.DirectionDown, isSideBySide = false, isMirrored = false))
        assertEquals(-1, paneBorderStep(Key.DirectionUp, isSideBySide = false, isMirrored = false))
    }

    @Test
    fun mirroredPanesSwapLeftAndRight() {
        assertEquals(-1, paneBorderStep(Key.DirectionRight, isSideBySide = true, isMirrored = true))
        assertEquals(1, paneBorderStep(Key.DirectionLeft, isSideBySide = true, isMirrored = true))
    }

    @Test
    fun otherKeysLeaveTheBorder() {
        assertEquals(0, paneBorderStep(Key.DirectionUp, isSideBySide = true, isMirrored = false))
        assertEquals(0, paneBorderStep(Key.Tab, isSideBySide = true, isMirrored = false))
    }
}
