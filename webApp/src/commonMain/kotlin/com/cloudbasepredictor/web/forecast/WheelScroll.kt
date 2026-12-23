package com.cloudbasepredictor.web.forecast

import androidx.compose.foundation.ScrollState
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.isCtrlPressed
import androidx.compose.ui.input.pointer.pointerInput
import kotlin.math.abs

/**
 * Lets a wheel that turns up and down scroll a row sideways: most mice have no other way to scroll it.
 * Sideways scrolling is left to the row, and Ctrl + wheel to the page zoom of the browser.
 */
internal fun Modifier.wheelScrollsSideways(rowState: ScrollState): Modifier = pointerInput(rowState) {
    awaitPointerEventScope {
        while (true) {
            val event = awaitPointerEvent()
            val changes = event.changes.filterNot { it.isConsumed }
            val scroll = changes.fold(Offset.Zero) { sum, change -> sum + change.scrollDelta }
            val isVertical = event.type == PointerEventType.Scroll &&
                !event.keyboardModifiers.isCtrlPressed &&
                abs(scroll.y) > abs(scroll.x)
            if (isVertical) {
                // The browser reports CSS pixels.
                rowState.dispatchRawDelta(scroll.y * density)
                changes.forEach { it.consume() }
            }
        }
    }
}
