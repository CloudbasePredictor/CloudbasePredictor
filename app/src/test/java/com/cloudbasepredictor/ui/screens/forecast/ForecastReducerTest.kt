package com.cloudbasepredictor.ui.screens.forecast

import com.cloudbasepredictor.R
import com.cloudbasepredictor.data.forecast.ForecastLoadError
import com.cloudbasepredictor.data.forecast.KeyModel
import com.cloudbasepredictor.data.forecast.ModelRun
import com.cloudbasepredictor.data.map.MapLayerPreference
import com.cloudbasepredictor.data.remote.HourlyForecastData
import com.cloudbasepredictor.data.remote.HourlyPoint
import com.cloudbasepredictor.data.remote.PressureLevelPoint
import com.cloudbasepredictor.data.units.UnitPreset
import com.cloudbasepredictor.data.units.resolveDisplayUnits
import com.cloudbasepredictor.model.DailyForecast
import com.cloudbasepredictor.model.ForecastMode
import com.cloudbasepredictor.model.ForecastModel
import com.cloudbasepredictor.model.ForecastSnapshot
import com.cloudbasepredictor.model.SavedPlace
import com.cloudbasepredictor.ui.text.AndroidForecastTexts
import com.cloudbasepredictor.ui.text.AppStringResources
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Fast JVM coverage for the extracted [reduceForecastUiState] reducer and the localized
 * [buildForecastSummary] summary. Neither touches Android/coroutine machinery, so the state
 * reduction can be exercised without constructing [ForecastViewModel].
 */
class ForecastReducerTest {

    private val summary = "SUMMARY"
    private val place = SavedPlace(
        id = "place:46.5582:7.8354",
        name = "Interlaken",
        latitude = 46.5582,
        longitude = 7.8354,
        isFavorite = false,
    )

    @Test
    fun readyStateHappyPath() {
        val state = reduce(
            inputs = inputs(
                place = place,
                snapshot = snapshot(hourly = forecastData()),
            ),
        )

        assertTrue(state is ForecastReadyUiState)
        state as ForecastReadyUiState
        assertEquals(place, state.selectedPlace)
        assertEquals(summary, state.forecastText)
        assertEquals(ForecastDayChipUiModel("today", "2026-07-11", "2026-07-11"), state.dayChips.first())
        assertEquals(ForecastDayChipUiModel("day", "2026-07-12", "2026-07-12"), state.dayChips[1])
        assertFalse(state.isStale)
        assertNull(state.refreshError)
    }

    @Test
    fun readyChartKeepsSnapshotRequestIdentityDuringModelSwitch() {
        val state = reduce(
            inputs = inputs(
                place = place,
                snapshot = snapshot(hourly = forecastData()).copy(resolvedModel = ForecastModel.ICON_EU),
            ).copy(chartRequestedModel = ForecastModel.ICON_D2),
        ) as ForecastReadyUiState

        assertEquals(ForecastModel.ICON_SEAMLESS, state.selectedModel)
        assertEquals(ForecastModel.ICON_EU, state.resolvedModel)
        assertEquals(ForecastModel.ICON_D2, state.chartRequestedModel)
    }

    @Test
    fun failedRefreshPreservesCachedForecast() {
        // A background refresh failed (error present) but a usable cached forecast still exists,
        // so the chart must stay up rather than being wiped by a full-screen error.
        val state = reduce(
            inputs = inputs(
                place = place,
                snapshot = snapshot(hourly = forecastData()),
                error = ForecastLoadError.Offline,
            ),
        )

        assertTrue("stale cache must survive a failed refresh", state is ForecastReadyUiState)
        assertEquals(ForecastLoadError.Offline, (state as ForecastReadyUiState).refreshError)
    }

    @Test
    fun errorWithNoCachedForecastShowsError() {
        val state = reduce(
            inputs = inputs(
                place = place,
                snapshot = null,
                error = ForecastLoadError.Timeout,
            ),
        )

        assertTrue(state is ForecastErrorUiState)
        assertEquals(ForecastLoadError.Timeout, (state as ForecastErrorUiState).error)
    }

    @Test
    fun incompleteSnapshotWithoutHourlyDataShowsIncompleteError() {
        val state = reduce(
            inputs = inputs(
                place = place,
                snapshot = snapshot(hourly = null),
            ),
        )

        assertTrue(state is ForecastErrorUiState)
        assertEquals(ForecastLoadError.InvalidData, (state as ForecastErrorUiState).error)
    }

    @Test
    fun loadingWhileSnapshotPresentKeepsForecastVisibleAndMarksItRefreshing() {
        val state = reduce(
            inputs = inputs(
                place = place,
                snapshot = snapshot(hourly = forecastData()),
                isLoading = true,
            ),
        )

        assertTrue(state is ForecastReadyUiState)
        assertTrue((state as ForecastReadyUiState).isRefreshing)
    }

    @Test
    fun chipsAreTheLoadedDaysAndADateAfterThemShowsTheLastOne() {
        val twoDays = forecastData().let { data ->
            val dates = FORECAST_DATES.take(2)
            data.copy(
                dailyForecasts = data.dailyForecasts.filter { it.date in dates },
                hourlyPoints = data.hourlyPoints.filter { it.date in dates },
            )
        }
        val snapshot = snapshot(hourly = twoDays)

        val state = reduce(inputs(place, snapshot, selectedDate = "2026-07-14")) as ForecastReadyUiState

        assertEquals(FORECAST_DATES.take(2), state.dayChips.map { it.date })
        assertEquals(1, state.selectedDayIndex)
    }

    @Test
    fun forecastFromYesterdayStartsWithTheCurrentDayAndIsStale() {
        val snapshot = snapshot(hourly = forecastData())

        val nextMorning = reduce(inputs(place, snapshot, nowMillis = NOW + DAY)) as ForecastReadyUiState

        assertEquals(ForecastDayChipUiModel("today", "2026-07-12", "2026-07-12"), nextMorning.dayChips.first())
        assertEquals("only the loaded days", "2026-07-17", nextMorning.dayChips.last().subtitle)
        assertEquals(1, nextMorning.dayChips.count { it.title == "today" })
        assertTrue(nextMorning.isStale)
        assertEquals(NOW, nextMorning.forecastUpdatedAtMillis)
    }

    @Test
    fun theModelRunMarksTodayAndTomorrowOutdatedBeforeTheLaterDays() {
        // ICON D2 10:00 UTC came at 11:30 and was downloaded at noon; 13:00 should be there by 15:00.
        val run = ModelRun(KeyModel.ICON_D2, NOW - 2 * HOUR, NOW - HOUR / 2, 3 * HOUR)
        val snapshot = snapshot(hourly = forecastData()).copy(modelRun = run)
        fun isStale(date: String, nowMillis: Long): Boolean {
            val state = reduce(inputs(place, snapshot, selectedDate = date, nowMillis = nowMillis))
            return (state as ForecastReadyUiState).isStale
        }

        val beforeNextRun = NOW + 3 * HOUR - 1
        assertFalse(FORECAST_DATES.any { isStale(it, beforeNextRun) })

        val afterNextRun = NOW + 3 * HOUR
        assertEquals(
            listOf(true, true, false, false),
            FORECAST_DATES.take(4).map { isStale(it, afterNextRun) },
        )
        val shown = reduce(inputs(place, snapshot, nowMillis = afterNextRun)) as ForecastReadyUiState
        assertEquals(run, shown.modelRun)

        // A day after the run, the days after tomorrow are outdated too.
        assertTrue(isStale("2026-07-14", run.initialisedAtMillis + DAY))
        assertFalse(isStale("2026-07-14", run.initialisedAtMillis + DAY - 1))
    }

    @Test
    fun selectedDateStaysSelectedAfterMidnightUntilItIsOver() {
        val snapshot = snapshot(hourly = forecastData())

        val selected = (0..2).map { days ->
            val inputs = inputs(place, snapshot, selectedDate = "2026-07-12", nowMillis = NOW + days * DAY)
            (reduce(inputs) as ForecastReadyUiState).let { it.dayChips[it.selectedDayIndex].date }
        }

        assertEquals(listOf("2026-07-12", "2026-07-12", "2026-07-13"), selected)
    }

    @Test
    fun forecastWithoutARemainingDayIsNotShown() {
        val snapshot = snapshot(hourly = forecastData())
        val inputs = inputs(place, snapshot, nowMillis = NOW + 7 * DAY)

        assertTrue(reduce(inputs.copy(isLoading = true)) is ForecastLoadingUiState)
        assertTrue(reduce(inputs) is ForecastErrorUiState)
    }

    @Test
    fun noPlaceKeepsTodaySelected() {
        val state = reduce(inputs(place = null, snapshot = null, selectedDate = "2026-07-14"))

        assertTrue(state is ForecastNoPlaceUiState)
        assertEquals(0, state.selectedDayIndex)
    }

    @Test
    fun readyStateKeepsASelectedDateBeyondTheModelHorizonInRange() {
        val state = reduce(
            inputs = inputs(
                place = place,
                snapshot = snapshot(hourly = forecastData()),
                selectedDate = "2026-12-31",
            ),
        )

        assertTrue(state is ForecastReadyUiState)
        state as ForecastReadyUiState
        assertTrue(state.selectedDayIndex >= 0)
        assertTrue(state.selectedDayIndex <= state.dayChips.lastIndex)
    }

    @Test
    fun summaryUsesDistinctLocalizedStringsPerModeAndCarriesPlaceAndTemperature() {
        val resources = FakeStringResources()
        val days = dailyForecasts()
        val today = FORECAST_DATES[0]

        val thermic = buildForecastSummary(AndroidForecastTexts(resources), ForecastMode.THERMIC, place, days, 0, today)
        val stuve = buildForecastSummary(AndroidForecastTexts(resources), ForecastMode.STUVE, place, days, 0, today)

        // Each mode resolves a different string resource rather than a hardcoded English literal.
        assertNotEquals(thermic, stuve)
        assertTrue(thermic.contains(place.name))
        // Thermic summary formats the daily high/low from the snapshot.
        assertTrue(thermic.contains("22.0"))
        assertTrue(thermic.contains("11.0"))
        assertTrue(thermic.contains("res:${R.string.weather_partly_cloudy}"))
        assertFalse(thermic.contains("Partly cloudy"))
    }

    @Test
    fun summaryFallsBackToPendingStringWhenDayMissing() {
        val resources = FakeStringResources()
        val texts = AndroidForecastTexts(resources)
        val text = buildForecastSummary(texts, ForecastMode.WIND, place, emptyList(), 0, FORECAST_DATES[0])

        assertTrue(text.contains(place.name))
    }

    private fun reduce(inputs: ForecastUiInputs): ForecastUiState =
        reduceForecastUiState(
            inputs = inputs,
            selectedModel = ForecastModel.ICON_SEAMLESS,
            favoritePlaces = emptyList(),
            preferences = MapAndUnitPreferences(
                mapLayer = MapLayerPreference.OPENFREEMAP,
                unitPreset = UnitPreset.METRIC_KMH,
                displayUnits = UnitPreset.METRIC_KMH.resolveDisplayUnits(),
            ),
            buildDayChip = { date, isToday -> ForecastDayChipUiModel(if (isToday) "today" else "day", date, date) },
            buildSummary = { _, _, _, _, _ -> summary },
        )

    private fun inputs(
        place: SavedPlace?,
        snapshot: ForecastSnapshot?,
        isLoading: Boolean = false,
        error: ForecastLoadError? = null,
        selectedDate: String? = null,
        nowMillis: Long = NOW,
    ): ForecastUiInputs = ForecastUiInputs(
        place = place,
        snapshot = snapshot,
        chartContext = ForecastChartContext(
            selectedForecastMode = ForecastMode.THERMIC,
            selectedDate = selectedDate,
            chartViewport = ForecastChartViewport(),
            stuveHour = 12,
        ),
        isLoading = isLoading,
        error = error,
        nowMillis = nowMillis,
    )

    private fun snapshot(hourly: HourlyForecastData?): ForecastSnapshot = ForecastSnapshot(
        updatedAtUtcMillis = NOW,
        hourlyData = hourly,
        resolvedModel = ForecastModel.ICON_SEAMLESS,
    )

    private fun dailyForecasts(): List<DailyForecast> = FORECAST_DATES.mapIndexed { index, date ->
        DailyForecast(
            date = date,
            maxTemperatureCelsius = 22.0 + index,
            minTemperatureCelsius = 11.0 + index,
            weatherCode = if (index == 0) 1 else 2,
        )
    }

    private fun forecastData(): HourlyForecastData = HourlyForecastData(
        latitude = 46.5582,
        longitude = 7.8354,
        elevation = 580.0,
        hourlyPoints = FORECAST_DATES.flatMap { date ->
            (FIRST_HOUR..LAST_HOUR).map { hour -> forecastPoint(date, hour) }
        },
        dailyForecasts = dailyForecasts(),
    )

    private fun forecastPoint(date: String, hour: Int): HourlyPoint = HourlyPoint(
        date = date,
        hour = hour,
        temperature2mC = 12.0 + (hour - FIRST_HOUR) * 0.6,
        dewPoint2mC = 8.0,
        cloudCoverLowPercent = 20.0,
        cloudCoverMidPercent = 30.0,
        cloudCoverHighPercent = 10.0,
        precipitationMm = 0.0,
        precipitationProbabilityPercent = 5.0,
        windSpeed10mKmh = 12.0,
        windDirection10mDeg = 240.0,
        capeJKg = 250.0,
        freezingLevelHeightM = 2_800.0,
        surfacePressureHpa = 950.0,
        shortwaveRadiationWm2 = 550.0,
        sunshineDurationS = 2_700.0,
        isDay = 1.0,
        pressureLevels = listOf(
            pressureLevel(950, 500.0, 15.0, 10.0),
            pressureLevel(850, 1_450.0, 9.0, 4.0),
            pressureLevel(700, 3_010.0, 1.0, -5.0),
            pressureLevel(500, 5_570.0, -12.0, -22.0),
        ),
    )

    private fun pressureLevel(
        pressureHpa: Int,
        heightMeters: Double,
        temperatureC: Double,
        dewPointC: Double,
    ): PressureLevelPoint = PressureLevelPoint(
        pressureHpa = pressureHpa,
        temperatureC = temperatureC,
        dewPointC = dewPointC,
        windSpeedKmh = 20.0,
        windDirectionDeg = 250.0,
        geopotentialHeightM = heightMeters,
        relativeHumidityPercent = 60.0,
        cloudCoverPercent = 20.0,
    )

    private companion object {
        val FORECAST_DATES = listOf(
            "2026-07-11",
            "2026-07-12",
            "2026-07-13",
            "2026-07-14",
            "2026-07-15",
            "2026-07-16",
            "2026-07-17",
        )
        const val HOUR = 3_600_000L
        const val DAY = 24 * HOUR

        /** Noon UTC on the first forecast date. */
        const val NOW = 1_783_771_200_000L
        const val FIRST_HOUR = 6
        const val LAST_HOUR = 22
    }
}

/** Deterministic string resolver: encodes the resource id and args so tests can assert on them. */
private class FakeStringResources : AppStringResources {
    override fun getString(resId: Int): String = "res:$resId"

    override fun getString(resId: Int, vararg formatArgs: Any): String =
        "res:$resId${formatArgs.joinToString(prefix = "(", postfix = ")")}"

    override fun formatWeekday(date: ForecastDate): String = "weekday:${date.toIsoString()}"

    override fun formatDayMonth(date: ForecastDate): String = "date:${date.toIsoString()}"
}
