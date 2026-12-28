package com.cloudbasepredictor.ui.screens.forecast

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.cloudbasepredictor.data.forecast.DEFAULT_TOP_ALTITUDE_KM

/**
 * The altitude zoom of the Stüve diagram, its own: it counts from the sea level, while the other charts share a zoom
 * that counts from the ground at the place. Only a zoom made by hand is kept, in [savedTopAltitudeKm] and by [onSave];
 * the automatic fit belongs to its chart, the place, day and model that it was made for.
 */
class StuveAltitudeZoom(
    private var savedTopAltitudeKm: Float? = null,
    private val onSave: (Float) -> Unit = {},
) {
    private var shown by mutableStateOf<Shown?>(null)

    /** The top of the chart on screen. */
    val topAltitudeKm: Float get() = shown?.topAltitudeKm ?: startTopAltitudeKm

    private val startTopAltitudeKm: Float get() = savedTopAltitudeKm ?: DEFAULT_TOP_ALTITUDE_KM

    /** The top of [chart]: the one it has, or the last zoom by hand when it was not on screen just now. */
    fun topAltitudeKmOf(chart: Any): Float =
        shown?.takeIf { it.chart == chart }?.topAltitudeKm ?: startTopAltitudeKm

    /** The top that [chart] opens with: at least [fitTopAltitudeKm], which shows its whole sounding. */
    fun fittedTopAltitudeKm(chart: Any, fitTopAltitudeKm: Float): Float =
        maxOf(topAltitudeKmOf(chart), fitTopAltitudeKm)

    fun fit(chart: Any, fitTopAltitudeKm: Float) {
        shown = Shown(chart, fittedTopAltitudeKm(chart, fitTopAltitudeKm))
    }

    fun zoomByHand(topAltitudeKm: Float) {
        savedTopAltitudeKm = topAltitudeKm
        shown = Shown(shown?.chart, topAltitudeKm)
        onSave(topAltitudeKm)
    }

    private data class Shown(val chart: Any?, val topAltitudeKm: Float)
}

/** Starts from the zoom that [readSaved] gives. */
@Composable
fun rememberStuveAltitudeZoom(
    readSaved: () -> Float? = { null },
    onSave: (Float) -> Unit = {},
): StuveAltitudeZoom = remember { StuveAltitudeZoom(readSaved(), onSave) }

/** The chart that the Stüve diagram fits itself to: another place, day or model makes another one. */
internal fun ForecastReadyUiState.stuveChartKey(): Any =
    Triple(selectedPlace?.id, selectedDayIndex, resolvedModel ?: selectedModel)
