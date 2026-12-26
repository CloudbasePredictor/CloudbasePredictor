package com.cloudbasepredictor.data.map

import kotlin.math.ceil
import kotlin.math.floor

/**
 * The zoom limits that a map really has, those of its map library, and the steps of the + and − buttons
 * within them, from one whole zoom level to the next. Each platform reads its own limits.
 */
data class MapZoomLimits(val min: Double, val max: Double) {
    fun canZoomIn(zoom: Double): Boolean = zoom < max - SLACK

    fun canZoomOut(zoom: Double): Boolean = zoom > min + SLACK

    /** The next whole level from [zoom], in or out, within the limits. */
    fun step(zoom: Double, zoomIn: Boolean): Double {
        val next = if (zoomIn) floor(zoom + SLACK) + 1 else ceil(zoom - SLACK) - 1
        return next.coerceIn(min, max)
    }

    companion object {
        /** How long a step of the buttons takes, as a step of the keys on the web. */
        const val STEP_MILLIS = 300

        /** A pinch rarely stops right at a whole level or a limit: this close counts as there. */
        const val SLACK = 0.01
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
    fun next(limits: MapZoomLimits, zoom: Double, isAnimating: Boolean, zoomIn: Boolean): Double {
        val from = target?.takeIf { isAnimating } ?: zoom
        return limits.step(from, zoomIn).also { target = it }
    }
}
