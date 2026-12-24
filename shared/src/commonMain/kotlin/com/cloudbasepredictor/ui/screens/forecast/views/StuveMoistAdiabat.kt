@file:Suppress("MagicNumber")

package com.cloudbasepredictor.ui.screens.forecast.views

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import com.cloudbasepredictor.domain.forecast.moistAdiabatTempFromPointC

/** Path of a parcel that is saturated at 1000 hPa and rises along the moist adiabat, as drawn in the grid. */
internal class StuveMoistAdiabat(val startTemperatureC: Float) {
    private val temperaturesC = FloatArray(MOIST_ADIABAT_PRESSURES.size).also { temperatures ->
        // From 1000 hPa up and down to the ends of the chart, each level from the one before it.
        val start = MOIST_ADIABAT_PRESSURES.indexOf(MOIST_ADIABAT_START_PRESSURE_HPA)
        temperatures[start] = startTemperatureC
        for (index in start + 1..temperatures.lastIndex) temperatures[index] = step(temperatures, index - 1, index)
        for (index in start - 1 downTo 0) temperatures[index] = step(temperatures, index + 1, index)
    }

    /** Linear between two of the calculated levels, which are too close for the difference to show. */
    fun temperatureAt(pressureHpa: Float): Float {
        val position = ((SKEWT_BOTTOM_PRESSURE - pressureHpa) / MOIST_ADIABAT_STEP_HPA)
            .coerceIn(0f, temperaturesC.lastIndex.toFloat())
        val lower = position.toInt().coerceAtMost(temperaturesC.lastIndex - 1)
        return temperaturesC[lower] + (temperaturesC[lower + 1] - temperaturesC[lower]) * (position - lower)
    }

    private fun step(temperatures: FloatArray, from: Int, to: Int): Float =
        moistAdiabatTempFromPointC(temperatures[from], MOIST_ADIABAT_PRESSURES[from], MOIST_ADIABAT_PRESSURES[to])
}

/** The moist adiabats of the grid. They are the same for every sounding, so they are calculated only once. */
internal val STUVE_MOIST_ADIABATS: List<StuveMoistAdiabat> by lazy {
    listOf(-20f, -10f, 0f, 5f, 10f, 15f, 20f, 25f, 30f, 35f, 40f).map(::StuveMoistAdiabat)
}

/** Pressures of the drawn points: both edges of the visible chart and the calculated levels between them. */
internal fun moistAdiabatPressures(bottomPressure: Float, topPressure: Float): List<Float> =
    listOf(bottomPressure) +
        MOIST_ADIABAT_PRESSURES.filter { it < bottomPressure && it > topPressure } +
        topPressure

/** One path instead of separate segments, so that dashes run on over points that are close together. */
internal fun DrawScope.drawDashedCurve(points: List<Offset>, color: Color, strokeWidth: Float, pathEffect: PathEffect) {
    val path = Path()
    points.forEachIndexed { index, point ->
        if (index == 0) path.moveTo(point.x, point.y) else path.lineTo(point.x, point.y)
    }
    drawPath(path = path, color = color, style = Stroke(width = strokeWidth, pathEffect = pathEffect))
}

private const val MOIST_ADIABAT_START_PRESSURE_HPA = 1000f
private const val MOIST_ADIABAT_STEP_HPA = 10f

private val MOIST_ADIABAT_PRESSURES: List<Float> =
    buildReferencePressures(SKEWT_BOTTOM_PRESSURE, SKEWT_MIN_TOP_PRESSURE, MOIST_ADIABAT_STEP_HPA)
