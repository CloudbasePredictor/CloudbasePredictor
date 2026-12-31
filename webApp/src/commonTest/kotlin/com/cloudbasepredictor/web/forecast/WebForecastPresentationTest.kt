package com.cloudbasepredictor.web.forecast

import com.cloudbasepredictor.data.forecast.firstShownDateAt
import com.cloudbasepredictor.web.WebRouteState
import com.cloudbasepredictor.web.withSelectedDate
import com.cloudbasepredictor.data.forecast.ForecastLoadError
import com.cloudbasepredictor.data.forecast.IncompleteForecastDataException
import com.cloudbasepredictor.data.map.MapLayerPreference
import com.cloudbasepredictor.data.remote.HourlyForecastData
import com.cloudbasepredictor.data.remote.HourlyPoint
import com.cloudbasepredictor.data.remote.PressureLevelPoint
import com.cloudbasepredictor.data.units.UnitPreset
import com.cloudbasepredictor.model.DailyForecast
import com.cloudbasepredictor.model.ForecastMode
import com.cloudbasepredictor.model.ForecastModel
import com.cloudbasepredictor.model.PlaceLocation
import com.cloudbasepredictor.model.SavedPlace
import com.cloudbasepredictor.ui.screens.forecast.ForecastChartCache
import com.cloudbasepredictor.web.i18n.englishWebForecastStrings
import com.cloudbasepredictor.web.i18n.russianWebForecastStrings
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotSame
import kotlin.test.assertSame
import kotlin.test.assertTrue

class WebForecastPresentationTest {
    @Test
    fun aPlaceWithItsOwnNameStaysSeparateFromANearbyFavorite() {
        val favorite = SavedPlace.fromCoordinates(47.6631, 11.5217).copy(name = "Brauneck", isFavorite = true)
        // 150 m north of the favorite.
        fun shownName(name: String?) =
            readyState(PlaceLocation(47.66445, 11.5217, name), listOf(favorite)).selectedPlace?.name

        assertEquals("Garland launch", shownName("Garland launch"))
        assertEquals("Brauneck", shownName("Brauneck"))
        assertEquals("Brauneck", shownName(null))
        assertEquals("Brauneck", shownName(" "))
    }

    @Test
    fun theFavoriteAtThePointWinsOverTheNameOfTheLocation() {
        val favorite = SavedPlace.fromCoordinates(47.6631, 11.5217).copy(name = "Brauneck", isFavorite = true)

        val state = readyState(PlaceLocation(47.6631, 11.5217, "Old link name"), listOf(favorite))

        assertEquals(favorite, state.selectedPlace)
    }

    private fun readyState(location: PlaceLocation, favorites: List<SavedPlace>) = buildWebForecastReadyState(
        WebForecastPresentationInput(
            location = location,
            requestedModel = ForecastModel.ICON_D2,
            result = WebForecastResult(
                hourlyData = sampleHourlyData(),
                resolvedModel = ForecastModel.ICON_EU,
                fetchedAtMillis = NOW_MILLIS,
            ),
            mode = ForecastMode.THERMIC,
            dayIndex = 0,
            hour = 12,
            visibleTopAltitudeKm = 6f,
            unitPreset = UnitPreset.METRIC_KMH,
            mapLayer = MapLayerPreference.OPENFREEMAP,
            favoritePlaces = favorites,
            forecastStrings = englishWebForecastStrings,
            nowMillis = NOW_MILLIS,
        ),
    )

    @Test
    fun createsAllFourSharedChartModelsWithSafeRouteBounds() {
        val state = buildWebForecastReadyState(
            WebForecastPresentationInput(
                location = PlaceLocation(47.67, 11.56, "Brauneck"),
                requestedModel = ForecastModel.ICON_D2,
                result = WebForecastResult(
                    hourlyData = sampleHourlyData(),
                    resolvedModel = ForecastModel.ICON_EU,
                    fetchedAtMillis = NOW_MILLIS,
                ),
                mode = ForecastMode.STUVE,
                dayIndex = 99,
                hour = 99,
                visibleTopAltitudeKm = 6f,
                unitPreset = UnitPreset.AVIATION,
                mapLayer = MapLayerPreference.OPENFREEMAP,
                favoritePlaces = emptyList(),
                forecastStrings = englishWebForecastStrings,
                nowMillis = NOW_MILLIS,
            ),
        )

        assertEquals(20, state.stuveChart.selectedHour)
        assertEquals(0, state.selectedDayIndex)
        assertEquals(ForecastMode.STUVE, state.selectedForecastMode)
        assertEquals(ForecastModel.ICON_EU, state.resolvedModel)
        assertEquals(UnitPreset.AVIATION, state.unitPreset)
        assertEquals(1, state.dayChips.size)
        assertTrue(state.thermicChart.timeSlots.isNotEmpty())
        assertTrue(state.windChart.hours.isNotEmpty())
        assertTrue(state.cloudChart.hours.isNotEmpty())
    }

    @Test
    fun changingTheHourAfterMidnightOnlyRebuildsStuve() {
        val chartCache = ForecastChartCache()
        val input = presentationInput(twoDaysOfHourlyData())
        val today = buildWebForecastReadyState(input, chartCache)
        val afterMidnight = input.copy(nowMillis = NOW_MILLIS + 12 * 3_600_000L)
        val firstHour = buildWebForecastReadyState(afterMidnight, chartCache)
        val secondHour = buildWebForecastReadyState(afterMidnight.copy(hour = 16), chartCache)

        assertEquals("2026-07-12", firstHour.dayChips.single().date)
        assertEquals(16, secondHour.stuveChart.selectedHour)
        assertEquals(19f, firstHour.stuveChart.temperatureProfile.first().temperatureC)
        assertNotSame(today.thermicChart, firstHour.thermicChart)
        assertNotSame(today.stuveChart, firstHour.stuveChart)
        assertNotSame(today.windChart, firstHour.windChart)
        assertNotSame(today.cloudChart, firstHour.cloudChart)
        assertSame(firstHour.thermicChart, secondHour.thermicChart)
        assertNotSame(firstHour.stuveChart, secondHour.stuveChart)
        assertSame(firstHour.windChart, secondHour.windChart)
        assertSame(firstHour.cloudChart, secondHour.cloudChart)
    }

    @Test
    fun anotherDayAndAnotherForecastReplaceAllFourChartModels() {
        val chartCache = ForecastChartCache()
        val twoDays = twoDaysOfHourlyData()
        val input = presentationInput(twoDays)
        val first = buildWebForecastReadyState(input, chartCache)
        val secondDay = input.copy(dayIndex = 1)
        val second = buildWebForecastReadyState(secondDay, chartCache)
        val refreshedInput =
            secondDay.copy(result = input.result.copy(hourlyData = twoDays.copy(), fetchedAtMillis = NOW_MILLIS + 1))
        val refreshed = buildWebForecastReadyState(refreshedInput, chartCache)
        val localized = buildWebForecastReadyState(
            refreshedInput.copy(forecastStrings = russianWebForecastStrings, unitPreset = UnitPreset.IMPERIAL),
            chartCache,
        )

        assertEquals("2026-07-12", second.dayChips[second.selectedDayIndex].date)
        assertNotSame(first.thermicChart, second.thermicChart)
        assertNotSame(first.stuveChart, second.stuveChart)
        assertNotSame(first.windChart, second.windChart)
        assertNotSame(first.cloudChart, second.cloudChart)
        assertNotSame(second.thermicChart, refreshed.thermicChart)
        assertNotSame(second.stuveChart, refreshed.stuveChart)
        assertNotSame(second.windChart, refreshed.windChart)
        assertNotSame(second.cloudChart, refreshed.cloudChart)
        assertEquals(UnitPreset.IMPERIAL, localized.unitPreset)
        assertTrue(refreshed.forecastText != localized.forecastText)
        assertSame(refreshed.thermicChart, localized.thermicChart)
        assertSame(refreshed.stuveChart, localized.stuveChart)
        assertSame(refreshed.windChart, localized.windChart)
        assertSame(refreshed.cloudChart, localized.cloudChart)
    }

    @Test
    fun localizesDayChipWeatherAndSummaryForSelectedWebLanguage() {
        val state = buildWebForecastReadyState(
            WebForecastPresentationInput(
                location = PlaceLocation(47.67, 11.56, "Brauneck"),
                requestedModel = ForecastModel.ICON_D2,
                result = WebForecastResult(
                    hourlyData = sampleHourlyData(),
                    resolvedModel = ForecastModel.ICON_EU,
                    fetchedAtMillis = NOW_MILLIS,
                ),
                mode = ForecastMode.THERMIC,
                dayIndex = 0,
                hour = 12,
                visibleTopAltitudeKm = 6f,
                unitPreset = UnitPreset.METRIC_KMH,
                mapLayer = MapLayerPreference.OPENFREEMAP,
                favoritePlaces = emptyList(),
                forecastStrings = russianWebForecastStrings,
                nowMillis = NOW_MILLIS,
            ),
        )

        assertEquals("Сегодня", state.dayChips.single().title)
        assertTrue(state.forecastText.contains("Переменная облачность"))
        assertTrue(state.forecastText.contains("Brauneck"))
        assertFalse(state.forecastText.contains("Partly cloudy"))
        assertFalse(state.forecastText.contains("Today"))
    }

    @Test
    fun incompleteForecastsCannotBecomeReadyOnTheWeb() {
        val data = sampleHourlyData()
        val invalidData = listOf(
            data.copy(hourlyPoints = emptyList()),
            data.copy(dailyForecasts = emptyList()),
            data.copy(hourlyPoints = data.hourlyPoints.map { it.copy(date = "2026-07-12") }),
            data.copy(hourlyPoints = data.hourlyPoints.map { it.copy(temperature2mC = null) }),
            data.copy(hourlyPoints = data.hourlyPoints.map { it.copy(dewPoint2mC = null) }),
            data.copy(hourlyPoints = data.hourlyPoints.map {
                it.copy(windSpeed10mKmh = null, windDirection10mDeg = null, pressureLevels = emptyList())
            }),
        )

        invalidData.forEach { incomplete ->
            assertFailsWith<IncompleteForecastDataException> {
                buildWebForecastReadyState(presentationInput(incomplete))
            }
        }
    }

    @Test
    fun dailyDateWithoutHourlyDataCannotBecomeReadyOnTheWeb() {
        val data = sampleHourlyData()
        val secondDailyDay = data.copy(
            dailyForecasts = data.dailyForecasts + DailyForecast("2026-07-12", 25.0, 13.0, 2),
        )

        assertFailsWith<IncompleteForecastDataException> {
            buildWebForecastReadyState(presentationInput(secondDailyDay).copy(dayIndex = 1))
        }
    }

    @Test
    fun extraHourlyDateDoesNotExtendTheWebDaySelection() {
        val data = sampleHourlyData()
        val extraHourlyDay = data.copy(
            hourlyPoints = data.hourlyPoints + data.hourlyPoints.map { it.copy(date = "2026-07-12") },
        )

        val state = buildWebForecastReadyState(presentationInput(extraHourlyDay).copy(dayIndex = 99))

        assertEquals(0, state.selectedDayIndex)
        assertTrue(state.forecastText.contains("Today"))
    }

    @Test
    fun yesterdayIsDroppedAndOnlyTheCurrentDateIsCalledToday() {
        val data = sampleHourlyData()
        val threeDays = listOf("2026-07-10", "2026-07-11", "2026-07-12").let { dates ->
            data.copy(
                dailyForecasts = dates.map { data.dailyForecasts.single().copy(date = it) },
                hourlyPoints = dates.flatMap { date -> data.hourlyPoints.map { it.copy(date = date) } },
            )
        }

        val state = buildWebForecastReadyState(presentationInput(threeDays))

        assertEquals(listOf("Today", "Sun"), state.dayChips.map { it.title })
        assertEquals(listOf("11 Jul", "12 Jul"), state.dayChips.map { it.subtitle })
    }

    @Test
    fun savedForecastPastItsUpdateTimeIsMarkedStaleWithTheReason() {
        val input = presentationInput(sampleHourlyData())
        val expired = input.copy(
            result = input.result.copy(expiresAtMillis = NOW_MILLIS),
            refreshError = ForecastLoadError.Offline,
        )

        val state = buildWebForecastReadyState(expired)

        assertTrue(state.isStale)
        assertEquals(ForecastLoadError.Offline, state.refreshError)
        assertFalse(buildWebForecastReadyState(input).isStale)
    }

    @Test
    fun forecastHeldInMemoryIsShownForThreeDaysAtMost() {
        val data = sampleHourlyData()
        val nextWeek = data.copy(
            dailyForecasts = data.dailyForecasts.map { it.copy(date = "2026-07-18") },
            hourlyPoints = data.hourlyPoints.map { it.copy(date = "2026-07-18") },
        )
        val input = presentationInput(nextWeek)
        val limit = NOW_MILLIS + 72 * 3_600_000L

        assertEquals("18 Jul", buildWebForecastReadyState(input.copy(nowMillis = limit)).dayChips.single().subtitle)
        assertFailsWith<IncompleteForecastDataException> {
            buildWebForecastReadyState(input.copy(nowMillis = limit + 1))
        }
    }

    @Test
    fun tappedDayIsSelectedWhileTheDeviceClockIsBehindTheForecast() {
        val data = sampleHourlyData()
        val days = listOf("2026-07-12", "2026-07-13", "2026-07-14")
        val nextDays = data.copy(
            dailyForecasts = days.map { data.dailyForecasts.single().copy(date = it) },
            hourlyPoints = days.flatMap { date -> data.hourlyPoints.map { it.copy(date = date) } },
        )
        val chips = buildWebForecastReadyState(presentationInput(nextDays)).dayChips
        assertEquals(days, chips.map { it.date })

        val firstDate = nextDays.firstShownDateAt(NOW_MILLIS)
        val shown = chips.indices.map { index ->
            val tapped = WebRouteState(dayIndex = index, selectedDate = chips[index].date.takeIf { index > 0 })
            chips[tapped.withSelectedDate(firstDate).dayIndex].date
        }
        assertEquals(days, shown)
    }

    @Test
    fun forecastFromAClockThatWasAheadIsStale() {
        val input = presentationInput(sampleHourlyData())
        fun isStale(aheadMillis: Long) = buildWebForecastReadyState(
            input.copy(result = input.result.copy(fetchedAtMillis = NOW_MILLIS + aheadMillis)),
        ).isStale

        assertFalse(isStale(aheadMillis = 5 * 60_000L))
        assertTrue(isStale(aheadMillis = 3_600_000L))
    }

    private fun presentationInput(data: HourlyForecastData) = WebForecastPresentationInput(
        location = PlaceLocation(47.67, 11.56, "Brauneck"),
        requestedModel = ForecastModel.ICON_D2,
        result = WebForecastResult(data, ForecastModel.ICON_EU, NOW_MILLIS),
        mode = ForecastMode.THERMIC,
        dayIndex = 0,
        hour = 12,
        visibleTopAltitudeKm = 6f,
        unitPreset = UnitPreset.METRIC_KMH,
        mapLayer = MapLayerPreference.OPENFREEMAP,
        favoritePlaces = emptyList(),
        forecastStrings = englishWebForecastStrings,
        nowMillis = NOW_MILLIS,
    )

    private fun twoDaysOfHourlyData(): HourlyForecastData {
        val data = sampleHourlyData()
        val tomorrow = "2026-07-12"
        val tomorrowPoints = data.hourlyPoints.map { it.copy(date = tomorrow, temperature2mC = 19.0) }
        return data.copy(
            dailyForecasts = data.dailyForecasts + data.dailyForecasts.single().copy(date = tomorrow),
            hourlyPoints = data.hourlyPoints + tomorrowPoints,
        )
    }

    private fun sampleHourlyData(): HourlyForecastData {
        val pressureLevels = listOf(
            PressureLevelPoint(
                pressureHpa = 1000,
                temperatureC = 16.0,
                dewPointC = 10.0,
                windSpeedKmh = 12.0,
                windDirectionDeg = 220.0,
                geopotentialHeightM = 100.0,
            ),
            PressureLevelPoint(
                pressureHpa = 850,
                temperatureC = 7.0,
                dewPointC = 2.0,
                windSpeedKmh = 24.0,
                windDirectionDeg = 240.0,
                geopotentialHeightM = 1500.0,
            ),
        )
        return HourlyForecastData(
            latitude = 47.67,
            longitude = 11.56,
            elevation = 890.0,
            hourlyPoints = (6..20).map { hour ->
                HourlyPoint(
                    date = "2026-07-11",
                    hour = hour,
                    temperature2mC = 16.0,
                    dewPoint2mC = 10.0,
                    cloudCoverLowPercent = 20.0,
                    cloudCoverMidPercent = 10.0,
                    cloudCoverHighPercent = 5.0,
                    precipitationMm = 0.0,
                    precipitationProbabilityPercent = 5.0,
                    windSpeed10mKmh = 12.0,
                    windDirection10mDeg = 220.0,
                    capeJKg = 450.0,
                    freezingLevelHeightM = 3300.0,
                    pressureLevels = pressureLevels,
                )
            },
            dailyForecasts = listOf(
                DailyForecast("2026-07-11", 24.0, 12.0, 1),
            ),
        )
    }

    private companion object {
        /** 2026-07-11 12:00 UTC, the day of the sample data. */
        const val NOW_MILLIS = 1_783_771_200_000L
    }
}
