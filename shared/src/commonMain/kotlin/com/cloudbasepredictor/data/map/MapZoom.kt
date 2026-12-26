package com.cloudbasepredictor.data.map

import kotlin.math.ceil
import kotlin.math.floor

/**
 * The zoom of the map, the same on Android and the web: its limits, which pinch, wheel and keys keep
 * too, and the steps of the + and − buttons, from one whole zoom level to the next.
 */
object MapZoom {
    /** About the width of a continent on a phone; further out the world repeats beside itself. */
    const val MIN = 2.0

    /** A launch site and the ground around it; the satellite layers have no closer images in most places. */
    const val MAX = 19.0

    /** How long a step of the buttons takes, as a step of the keys on the web. */
    const val STEP_MILLIS = 300

    /** A pinch rarely stops right at a whole level or a limit: this close counts as there. */
    private const val SLACK = 0.01

    fun canZoomIn(zoom: Double): Boolean = zoom < MAX - SLACK

    fun canZoomOut(zoom: Double): Boolean = zoom > MIN + SLACK

    /** The next whole level from [zoom], in or out, within the limits. */
    fun step(zoom: Double, zoomIn: Boolean): Double {
        val next = if (zoomIn) floor(zoom + SLACK) + 1 else ceil(zoom - SLACK) - 1
        return next.coerceIn(MIN, MAX)
    }
}

/**
 * Steps of the + and − buttons. A tap while the map still moves to the level of the last one goes on from
 * that level, not from where the animation happens to be, so quick taps add up to whole levels.
 */
class MapZoomSteps {
    private var target: Double? = null

    /**
     * The level to animate to after a tap at [zoom]; [isAnimating] while the animation of the last tap still
     * runs, which a finger on the map or another move of the camera ends.
     */
    fun next(zoom: Double, isAnimating: Boolean, zoomIn: Boolean): Double {
        val from = target?.takeIf { isAnimating } ?: zoom
        return MapZoom.step(from, zoomIn).also { target = it }
    }
}
