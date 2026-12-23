package com.cloudbasepredictor.ui.screens.forecast.views

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.isCtrlPressed
import androidx.compose.ui.input.pointer.pointerInput
import com.cloudbasepredictor.ui.screens.forecast.MIN_TOP_ALTITUDE_KM
import com.cloudbasepredictor.ui.screens.forecast.sanitizeTopAltitudeKm
import kotlin.math.abs
import kotlin.math.pow

/**
 * Zooms the altitude range with the mouse wheel, as maps do: wheel up zooms in (a lower top
 * altitude), wheel down zooms out. Apply it only around charts that have an altitude zoom and no
 * scrolling content. Ctrl + wheel is left to the browser's page zoom, and sideways scrolling is ignored.
 *
 * It is a modifier around the chart, not a part of it, so only a platform that wants wheel zoom gets it.
 */
@Composable
fun Modifier.forecastWheelZoom(
    currentTopAltitudeKm: () -> Float,
    onVisibleTopAltitudeChange: (Float) -> Unit,
): Modifier {
    val latestTopAltitudeKm by rememberUpdatedState(currentTopAltitudeKm)
    val latestOnChange by rememberUpdatedState(onVisibleTopAltitudeChange)
    return pointerInput(Unit) {
        awaitPointerEventScope {
            while (true) {
                val event = awaitPointerEvent()
                val changes = event.changes.filterNot { it.isConsumed }
                val scroll = changes.fold(Offset.Zero) { sum, change -> sum + change.scrollDelta }
                val isZoom = event.type == PointerEventType.Scroll &&
                    !event.keyboardModifiers.isCtrlPressed &&
                    abs(scroll.y) > abs(scroll.x)
                if (isZoom) {
                    latestOnChange(wheelZoomedTopAltitudeKm(latestTopAltitudeKm(), scroll.y))
                    changes.forEach { it.consume() }
                }
            }
        }
    }
}

/** One wheel notch changes the range by [WHEEL_NOTCH_ZOOM]; trackpads send fractions of a notch. */
internal fun wheelZoomedTopAltitudeKm(currentTopAltitudeKm: Float, scrollDeltaY: Float): Float {
    val notches = (scrollDeltaY / WHEEL_NOTCH_DELTA).coerceIn(-1f, 1f)
    return sanitizeTopAltitudeKm(
        topAltitudeKm = currentTopAltitudeKm * WHEEL_NOTCH_ZOOM.pow(notches),
        minTopAltitudeKm = MIN_TOP_ALTITUDE_KM,
    )
}

private const val WHEEL_NOTCH_DELTA = 100f
private const val WHEEL_NOTCH_ZOOM = 1.15f
