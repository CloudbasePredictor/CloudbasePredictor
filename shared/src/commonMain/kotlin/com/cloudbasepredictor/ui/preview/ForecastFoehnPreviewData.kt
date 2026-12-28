@file:Suppress("FunctionNaming", "MagicNumber")

package com.cloudbasepredictor.ui.preview

import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.tooling.preview.Preview
import com.cloudbasepredictor.data.foehn.FoehnDay
import com.cloudbasepredictor.data.foehn.FoehnPointHour
import com.cloudbasepredictor.data.foehn.FoehnState
import com.cloudbasepredictor.data.foehn.simulatedFoehnPressureSeries
import com.cloudbasepredictor.data.forecast.epochDayOfIsoDate
import com.cloudbasepredictor.data.units.UnitPreset
import com.cloudbasepredictor.data.units.resolveDisplayUnits
import com.cloudbasepredictor.domain.foehn.FoehnPlace
import com.cloudbasepredictor.domain.foehn.FoehnPointValues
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
 * nothing to dangerous foehn on the first day, falling the day after, and missing values on the last day. Bolzano,
 * south of the ridge in Tyrol, gets dry north foehn on the fourth day. Brauneck, far north of the ridge in Bavaria,
 * gets the levels without numbers: its data are too thin for them.
 */
object ForecastFoehnPreviewData {
    val displayUnits = UnitPreset.METRIC_KMH.resolveDisplayUnits()
    val aviationUnits = UnitPreset.AVIATION.resolveDisplayUnits()

    private val place = requireNotNull(
        FoehnRegion.locate(ForecastPreviewData.savedPlace.latitude, ForecastPreviewData.savedPlace.longitude),
    )

    private val bolzano = requireNotNull(FoehnRegion.locate(46.4983, 11.3548))

    private val brauneck = requireNotNull(FoehnRegion.locate(47.6635, 11.5237))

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

    /**
     * One day at [at] on [date] whose pressure difference south minus north is [difference] hPa in each local hour,
     * with the dry air south of the ridge in every hour and, where the rule takes the 2 m temperature, the air north of
     * the ridge mixed through to the pass: no cold air in the valley. With [coldAirInTheValley] the pass is as warm as
     * the valley, 1 km higher: cold air lies in the valley.
     */
    fun pressureDayState(
        at: FoehnPlace,
        date: String,
        coldAirInTheValley: Boolean = false,
        difference: (hour: Int) -> Double,
    ): FoehnState.Ready {
        val hours = (0 until 24).map { hour ->
            FoehnPointHour(
                hour,
                FoehnPointValues(
                    pressureHpa = mapOf(
                        at.sector.south.name to 1010.0 + difference(hour),
                        at.sector.north.name to 1010.0,
                    ),
                    humidityPercent = mapOf(at.sector.south.name to 35.0, at.sector.north.name to 70.0),
                    temperatureC = buildMap {
                        put(at.sector.south.name, 20.0)
                        put(at.sector.north.name, 15.0)
                        at.sector.pass?.let { put(it.name, if (coldAirInTheValley) 15.0 else 5.0) }
                    },
                ),
            )
        }
        return FoehnState.Ready(at, listOf(FoehnDay(date, 0, hours)), fetchedAtMillis = 0L, isStale = false)
    }

    /** Innsbruck, north of the ridge in Tyrol. */
    val innsbruck: FoehnPlace = requireNotNull(FoehnRegion.locate(47.2692, 11.4041))

    /**
     * Innsbruck on a summer day of 3 hPa with foehn setting in at 21:00: possible by day, with its number, and
     * dangerous in the evening hours of the strip, after 18 UTC.
     */
    val eveningFoehnState: FoehnState.Ready by lazy {
        pressureDayState(innsbruck, dayChipsWithoutMarks.first().date) { hour -> if (hour >= 21) 9.0 else 3.0 }
    }

    /** The first day of [eveningFoehnState]. */
    val eveningFoehnPresentation by lazy {
        requireNotNull(buildForecastFoehn(eveningFoehnState, dayChipsWithoutMarks, 0))
    }

    /** The forecast of [eveningFoehnState] in [mode]. */
    fun eveningFoehnReadyState(mode: ForecastMode): ForecastReadyUiState =
        ForecastPreviewData.stateForMode(mode).copy(
            selectedDayIndex = 0,
            dayChips = eveningFoehnPresentation.dayChips,
            foehn = eveningFoehnPresentation.foehn,
        )

    fun presentation(selectedDayIndex: Int) =
        requireNotNull(buildForecastFoehn(state, dayChipsWithoutMarks, selectedDayIndex))

    /** Bolzano on the day of north foehn. */
    fun southTyrolPresentation(selectedDayIndex: Int = NORTH_FOEHN_DAY) =
        requireNotNull(buildForecastFoehn(southTyrolState, dayChipsWithoutMarks, selectedDayIndex))

    /** Brauneck on the first day: the levels, but no numbers. */
    val farNorthFoehn: ForecastFoehnUiModel by lazy {
        requireNotNull(buildForecastFoehn(simulatedState(brauneck), dayChipsWithoutMarks, 0)).foehn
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
        Text(
            text = ForecastFoehnPreviewData.dayChips.joinToString {
                "${it.title}: ${it.foehnMark} ${it.foehnTenths?.let { tenths -> "$tenths/10" }.orEmpty()}"
            },
        )
    }
}
