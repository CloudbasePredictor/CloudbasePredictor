@file:Suppress("FunctionNaming", "MagicNumber")

package com.cloudbasepredictor.ui.preview

import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.tooling.preview.Preview
import com.cloudbasepredictor.data.foehn.FoehnDay
import com.cloudbasepredictor.data.foehn.FoehnPlaceWeather
import com.cloudbasepredictor.data.foehn.FoehnPointHour
import com.cloudbasepredictor.data.foehn.FoehnState
import com.cloudbasepredictor.data.foehn.simulatedFoehnPressureSeries
import com.cloudbasepredictor.data.forecast.epochDayOfIsoDate
import com.cloudbasepredictor.domain.foehn.FoehnPlace
import com.cloudbasepredictor.domain.foehn.FoehnPlaceHour
import com.cloudbasepredictor.domain.foehn.FoehnRegion
import com.cloudbasepredictor.domain.foehn.FoehnSignal
import com.cloudbasepredictor.model.ForecastMode
import com.cloudbasepredictor.ui.screens.forecast.ForecastDayChipUiModel
import com.cloudbasepredictor.ui.screens.forecast.ForecastFoehnUiModel
import com.cloudbasepredictor.ui.screens.forecast.ForecastReadyUiState
import com.cloudbasepredictor.ui.screens.forecast.buildForecastFoehn
import com.cloudbasepredictor.ui.theme.CloudbasePredictorTheme

/**
 * Foehn at the preview place, Interlaken, north of the ridge: the invented pressure of the simulated source, from
 * nothing to strong foehn on the first day, falling the day after, and missing values on the last day. Bolzano,
 * south of the ridge in Tyrol, gets north foehn on the fourth day.
 */
object ForecastFoehnPreviewData {
    private val place = requireNotNull(
        FoehnRegion.locate(ForecastPreviewData.savedPlace.latitude, ForecastPreviewData.savedPlace.longitude),
    )

    private val bolzano = requireNotNull(FoehnRegion.locate(46.4983, 11.3548))

    /** The day of north foehn for the south side. */
    const val NORTH_FOEHN_DAY = 3

    val dayChipsWithoutMarks: List<ForecastDayChipUiModel> = listOf(
        ForecastDayChipUiModel(title = "Today", subtitle = "11 Jul", date = "2026-07-11"),
        ForecastDayChipUiModel(title = "Sun", subtitle = "12 Jul", date = "2026-07-12"),
        ForecastDayChipUiModel(title = "Mon", subtitle = "13 Jul", date = "2026-07-13"),
        ForecastDayChipUiModel(title = "Tue", subtitle = "14 Jul", date = "2026-07-14"),
        ForecastDayChipUiModel(title = "Wed", subtitle = "15 Jul", date = "2026-07-15"),
        ForecastDayChipUiModel(title = "Thu", subtitle = "16 Jul", date = "2026-07-16"),
    )

    /** The pressure of the simulated source with the dates of the preview days. */
    val state: FoehnState.Ready by lazy { simulatedState(place) }

    /** The same days for Bolzano. */
    val southTyrolState: FoehnState.Ready by lazy { simulatedState(bolzano) }

    private fun simulatedState(at: FoehnPlace): FoehnState.Ready {
        val firstDay = requireNotNull(epochDayOfIsoDate(dayChipsWithoutMarks.first().date))
        // Noon of the first day in Central Europe.
        val series = simulatedFoehnPressureSeries(at.sector, nowMillis = firstDay * 86_400_000L + 10 * 3_600_000L)
        val days = series.hours.groupBy { it.date }.entries.mapIndexed { dayIndex, (date, hours) ->
            FoehnDay(date, dayIndex, hours.map { hour -> FoehnPointHour(hour.hour, series.valuesAt(hour)) })
        }
        return FoehnState.Ready(at, days, fetchedAtMillis = 0L, isStale = false)
    }

    fun presentation(selectedDayIndex: Int) =
        requireNotNull(buildForecastFoehn(state, dayChipsWithoutMarks, selectedDayIndex))

    /** The height of Bolzano in its forecast; the rules south of the ridge need it. */
    private const val BOLZANO_ELEVATION_M = 262.0

    /** Bolzano on the day of north foehn. */
    fun southTyrolPresentation(selectedDayIndex: Int = NORTH_FOEHN_DAY) = requireNotNull(
        buildForecastFoehn(
            southTyrolState,
            dayChipsWithoutMarks,
            selectedDayIndex,
            FoehnPlaceWeather(BOLZANO_ELEVATION_M, emptyMap()),
        ),
    )

    /**
     * A launch at 2,000 m above Bolzano today: gusts of 45 km/h from the north from 10 to 17, so the level comes from
     * the wind at the place.
     */
    val southTyrolLaunchFoehn: ForecastFoehnUiModel by lazy {
        val today = dayChipsWithoutMarks.first().date
        val hours = (0..23).associateWith { hour ->
            FoehnPlaceHour(gustKmh = if (hour in 10..17) 45.0 else 15.0, windDirectionDeg = 0.0)
        }
        val weather = FoehnPlaceWeather(elevationM = 2_000.0, hours = mapOf(today to hours))
        requireNotNull(buildForecastFoehn(southTyrolState, dayChipsWithoutMarks, 0, weather)).foehn
    }

    /** Bolzano on the day of north foehn: likely through the day. */
    val southTyrolFoehn: ForecastFoehnUiModel by lazy { southTyrolPresentation().foehn }

    val dayChips: List<ForecastDayChipUiModel> by lazy { presentation(0).dayChips }

    /** The first day: none, possible, likely and strong. */
    val foehn: ForecastFoehnUiModel by lazy { presentation(0).foehn }

    val risingDayHours: Map<Int, FoehnSignal> by lazy { requireNotNull(foehn.selectedDayHours) }

    /** The last day: no foehn in the morning, no values in the afternoon. */
    val missingDayHours: Map<Int, FoehnSignal> by lazy { requireNotNull(presentation(4).foehn.selectedDayHours) }

    /** A failed download with nothing saved: the days of the levels without values. */
    val unavailable: ForecastFoehnUiModel by lazy {
        requireNotNull(buildForecastFoehn(FoehnState.Unavailable(place), dayChipsWithoutMarks, 0)).foehn
    }

    /** The first day after a failed download with nothing saved, in [mode]. */
    fun unavailableState(mode: ForecastMode): ForecastReadyUiState {
        val shown = requireNotNull(buildForecastFoehn(FoehnState.Unavailable(place), dayChipsWithoutMarks, 0))
        return ForecastPreviewData.stateForMode(mode).copy(
            selectedDayIndex = 0,
            dayChips = shown.dayChips,
            foehn = shown.foehn,
        )
    }

    /** The forecast of the first day with its foehn in [mode]. */
    fun readyState(mode: ForecastMode, selectedDayIndex: Int = 0): ForecastReadyUiState {
        val shown = presentation(selectedDayIndex)
        return ForecastPreviewData.stateForMode(mode).copy(
            selectedDayIndex = selectedDayIndex,
            dayChips = shown.dayChips,
            foehn = shown.foehn,
        )
    }
}

@Preview(showBackground = true)
@Composable
private fun ForecastFoehnPreviewDataPreview() {
    CloudbasePredictorTheme {
        Text(text = ForecastFoehnPreviewData.dayChips.joinToString { "${it.title}: ${it.foehnMark}" })
    }
}
