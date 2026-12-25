package com.cloudbasepredictor.data.forecast

import com.cloudbasepredictor.data.remote.HourlyForecastData
import com.cloudbasepredictor.data.remote.HourlyPoint
import com.cloudbasepredictor.model.DailyForecast
import com.cloudbasepredictor.model.ForecastModel
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertSame
import kotlin.test.assertTrue
import kotlinx.coroutines.test.runTest

class ForecastWindowRuleTest {
    @Test
    fun aGapInTheLastDayCostsOnlyThatDay() {
        val data = forecast(days = 14).withGap(dayIndex = 13, hour = 20)

        val accepted = data.acceptedForecastWindow(forecastDays = 14)

        assertEquals(DATES.take(13), accepted.dailyForecasts.map { it.date })
        assertTrue(accepted.hourlyPoints.none { it.date == DATES[13] })
        assertTrue(accepted.hasRequiredForecastWindow(forecastDays = 13))
    }

    @Test
    fun aGapInTheMiddleKeepsTheDaysBeforeIt() {
        val accepted = forecast(days = 5).withGap(dayIndex = 2, hour = 12).acceptedForecastWindow(forecastDays = 5)

        assertEquals(DATES.take(2), accepted.dailyForecasts.map { it.date })
    }

    @Test
    fun aGapInTheFirstDayRejectsTheDownload() {
        assertFailsWith<IncompleteForecastDataException> {
            forecast(days = 7).withGap(dayIndex = 0, hour = 6).acceptedForecastWindow(forecastDays = 7)
        }
        assertFailsWith<IncompleteForecastDataException> {
            forecast(days = 7).acceptedForecastWindow(forecastDays = 0)
        }
    }

    @Test
    fun aRefreshThatEndsBeforeTheShownForecastIsRejected() {
        val refreshed = forecast(days = 14).withGap(dayIndex = 12, hour = 18)

        assertFailsWith<IncompleteForecastDataException> {
            refreshed.acceptedForecastWindow(forecastDays = 14, shownDays = 13)
        }
        assertEquals(12, refreshed.acceptedForecastWindow(forecastDays = 14, shownDays = 12).dailyForecasts.size)
    }

    @Test
    fun aCompleteOrShorterAnswerIsKeptAsItIs() {
        val complete = forecast(days = 7)

        assertSame(complete, complete.acceptedForecastWindow(forecastDays = 7, shownDays = 7))
        // An answer with fewer days than asked is kept unless more days are shown.
        assertSame(complete, complete.acceptedForecastWindow(forecastDays = 14, shownDays = 7))
        assertFailsWith<IncompleteForecastDataException> {
            complete.acceptedForecastWindow(forecastDays = 14, shownDays = 8)
        }
        // Days after the requested ones are not checked.
        val longer = forecast(days = 3).withGap(dayIndex = 2, hour = 12)
        assertSame(longer, longer.acceptedForecastWindow(forecastDays = 2))
    }

    @Test
    fun theShownDaysAreReadOnlyForAnAnswerThatEndsEarly() = runTest {
        var reads = 0
        val shown: suspend () -> Int = { reads++; 10 }

        forecast(days = 7).acceptedForecastWindow(forecastDays = 7, shownDays = shown)
        assertEquals(0, reads)
        assertFailsWith<IncompleteForecastDataException> {
            forecast(days = 7).acceptedForecastWindow(forecastDays = 10, shownDays = shown)
        }
        assertEquals(1, reads)
    }

    @Test
    fun aForecastCutAtAGapIsCurrentForTheDaysItAskedFor() {
        val saved = SavedForecast(
            hourlyData = forecast(days = 14).withGap(dayIndex = 13, hour = 20).acceptedForecastWindow(14),
            resolvedModel = ForecastModel.GFS_SEAMLESS,
            fetchedAtMillis = NOW,
            forecastDays = 14,
            expiresAtMillis = NOW + 1_000,
        )

        assertTrue(saved.isCurrent(minimumForecastDays = 14, nowMillis = NOW))
        assertFalse(saved.copy(forecastDays = 6).isCurrent(minimumForecastDays = 14, nowMillis = NOW))
        // A day with a gap that an older version saved is not current.
        val gapSaved = saved.copy(hourlyData = forecast(days = 14).withGap(dayIndex = 13, hour = 20))
        assertFalse(gapSaved.isCurrent(minimumForecastDays = 14, nowMillis = NOW))
    }

    @Test
    fun aFallbackModelCoversTheRequestWithItsOwnHorizon() {
        assertTrue(coversForecastDays(7, ForecastModel.BEST_MATCH, minimumForecastDays = 10))
        assertTrue(coversForecastDays(5, ForecastModel.ICON_EU, minimumForecastDays = 2))
        assertFalse(coversForecastDays(6, ForecastModel.GFS_SEAMLESS, minimumForecastDays = 14))
        assertFalse(coversForecastDays(6, ForecastModel.BEST_MATCH, minimumForecastDays = 10))
    }

    private fun forecast(days: Int) = HourlyForecastData(
        latitude = 46.8,
        longitude = 12.8,
        elevation = 700.0,
        hourlyPoints = DATES.take(days).flatMap { date -> (0..23).map { hour -> point(date, hour) } },
        dailyForecasts = DATES.take(days).map { DailyForecast(it, 20.0, 8.0, 1) },
    )

    private fun HourlyForecastData.withGap(dayIndex: Int, hour: Int) = copy(
        hourlyPoints = hourlyPoints.map {
            if (it.date == DATES[dayIndex] && it.hour == hour) it.copy(temperature2mC = null) else it
        },
    )

    private fun point(date: String, hour: Int) = HourlyPoint(
        date = date,
        hour = hour,
        temperature2mC = 15.0,
        dewPoint2mC = 8.0,
        cloudCoverLowPercent = 20.0,
        cloudCoverMidPercent = 30.0,
        cloudCoverHighPercent = 10.0,
        precipitationMm = 0.0,
        precipitationProbabilityPercent = 5.0,
        windSpeed10mKmh = 12.0,
        windDirection10mDeg = 240.0,
        capeJKg = 0.0,
        freezingLevelHeightM = 3_000.0,
        pressureLevels = emptyList(),
    )

    private companion object {
        const val NOW = 1_783_771_200_000L
        val DATES = (1..14).map { "2099-01-${it.toString().padStart(2, '0')}" }
    }
}
