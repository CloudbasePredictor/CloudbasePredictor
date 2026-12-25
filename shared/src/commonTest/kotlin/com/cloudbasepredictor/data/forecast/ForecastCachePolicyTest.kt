package com.cloudbasepredictor.data.forecast

import com.cloudbasepredictor.data.remote.HourlyForecastData
import com.cloudbasepredictor.data.remote.HourlyPoint
import com.cloudbasepredictor.model.DailyForecast
import com.cloudbasepredictor.model.ForecastModel
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.serialization.json.Json

class ForecastCachePolicyTest {
    @Test
    fun nextModelUpdateIsExpectedAtTheEndOfTheUpdateInterval() {
        val fetched = utc("2026-06-04", 14, 30)

        assertEquals(utc("2026-06-04", 18), nextExpectedModelUpdateMillis(fetched, ForecastModel.ECMWF_IFS))
        assertEquals(utc("2026-06-04", 15), nextExpectedModelUpdateMillis(fetched, ForecastModel.ICON_D2))
        assertEquals(
            utc("2026-06-04", 15),
            nextExpectedModelUpdateMillis(utc("2026-06-04", 12), ForecastModel.ICON_D2),
        )
    }

    @Test
    fun forecastExpiresAtLocalMidnightWhenThatComesFirst() {
        val data = forecast("2026-06-04", days = 2, timezone = "Europe/Berlin", offsetSeconds = 7_200)
        val evening = utc("2026-06-04", 21, 30)

        assertEquals(utc("2026-06-04", 22), forecastExpiresAtMillis(data, evening, ForecastModel.ECMWF_IFS))
        assertEquals(
            utc("2026-06-04", 12),
            forecastExpiresAtMillis(data, utc("2026-06-04", 11, 55), ForecastModel.ICON_D2),
        )
    }

    @Test
    fun localDateFollowsTheLocationAcrossTheDateLine() {
        val now = utc("2026-06-04", 11, 30)

        assertEquals("2026-06-04", forecast("2026-06-04", timezone = "Europe/Berlin").localDateAt(now))
        assertEquals("2026-06-05", forecast("2026-06-04", timezone = "Pacific/Kiritimati").localDateAt(now))
        val samoa = forecast("2026-06-04", timezone = "Pacific/Pago_Pago")
        assertEquals("2026-06-03", samoa.localDateAt(utc("2026-06-04", 10)))
        // An unknown or missing zone falls back to the offset Open-Meteo sent.
        assertEquals("2026-06-05", forecast("2026-06-04", "Mars/Base", 50_400).localDateAt(now))
        assertEquals("2026-06-05", forecast("2026-06-04", null, 50_400).localDateAt(now))
    }

    @Test
    fun nextMidnightRespectsClockChanges() {
        val berlin = forecast("2026-10-25", timezone = "Europe/Berlin", offsetSeconds = 7_200)
        // The clocks go back during this day, so it lasts 25 hours.
        assertEquals(utc("2026-10-25", 23), berlin.nextLocalMidnightMillis(utc("2026-10-25", 0)))

        // Chile skips 00:00-01:00 on this day: it starts at 01:00 local time.
        val santiago = forecast("2026-09-05", timezone = "America/Santiago", offsetSeconds = -14_400)
        val midnight = santiago.nextLocalMidnightMillis(utc("2026-09-05", 12))
        assertEquals("2026-09-06", santiago.localDateAt(midnight))
        assertEquals("2026-09-05", santiago.localDateAt(midnight - 1))
    }

    @Test
    fun pastDaysAreDroppedOnlyWhenOverAtTheLocation() {
        val data = forecast("2026-06-04", days = 3, timezone = "Europe/Berlin", offsetSeconds = 7_200)

        assertEquals(data, data.withoutPastDays(utc("2026-06-04", 21, 59)))
        val nextDay = data.withoutPastDays(utc("2026-06-04", 22))
        assertEquals(listOf("2026-06-05", "2026-06-06"), nextDay.dailyForecasts.map { it.date })
        assertEquals(listOf("2026-06-05", "2026-06-06"), nextDay.hourlyPoints.map { it.date })
    }

    @Test
    fun savedForecastServesAsFallbackForThreeDaysWhileADayIsLeft() {
        val fetched = utc("2026-06-04", 8, 50)
        val saved = assertNotNull(record(forecast("2026-06-04", days = 7), fetched).toSavedForecast(Json))

        assertTrue(saved.isCurrent(minimumForecastDays = 7, nowMillis = utc("2026-06-04", 8, 59)))
        assertFalse(saved.isCurrent(minimumForecastDays = 7, nowMillis = utc("2026-06-04", 9)))
        // Asked for one day only, it does not serve a request for the two days of ICON D2.
        assertFalse(saved.copy(forecastDays = 1).isCurrent(minimumForecastDays = 2, nowMillis = fetched))
        assertFalse(saved.isCurrent(minimumForecastDays = 1, nowMillis = utc("2026-06-04", 7)))
        assertTrue(saved.isUsableOffline(utc("2026-06-07", 8, 50)))
        assertFalse(saved.isUsableOffline(utc("2026-06-07", 8, 51)))

        val shortForecast = assertNotNull(record(forecast("2026-06-04", days = 2), fetched).toSavedForecast(Json))
        assertTrue(shortForecast.isUsableOffline(utc("2026-06-05", 23)))
        assertFalse(shortForecast.isUsableOffline(utc("2026-06-06", 0)))
    }

    @Test
    fun unreadableRecordIsIgnored() {
        assertNull(record(forecast("2026-06-04"), 0).copy(hourlyDataJson = "{not json").toSavedForecast(Json))
    }

    @Test
    fun isoDatesConvertBothWays() {
        assertEquals("1970-01-01", isoDateOfEpochDay(0))
        assertEquals("2028-02-29", isoDateOfEpochDay(assertNotNull(epochDayOfIsoDate("2028-02-28")) + 1))
        assertEquals("2027-01-01", isoDateOfEpochDay(assertNotNull(epochDayOfIsoDate("2026-12-31")) + 1))
        listOf("2026-02-29", "2026-13-01", "2026-06", "today", "").forEach { assertNull(epochDayOfIsoDate(it), it) }
    }

    private fun record(data: HourlyForecastData, fetchedAtMillis: Long) = ForecastCacheRecord(
        placeId = "place",
        requestedModelApiName = ForecastModel.ICON_D2.apiName,
        resolvedModelApiName = ForecastModel.ICON_D2.apiName,
        forecastDays = data.dailyForecasts.size,
        hourlyDataJson = Json.encodeToString(HourlyForecastData.serializer(), data),
        fetchedAtMillis = fetchedAtMillis,
        nextExpectedUpdateMillis = Long.MAX_VALUE,
    )

    private fun forecast(
        firstDate: String,
        timezone: String? = "UTC",
        offsetSeconds: Int = 0,
        days: Int = 1,
    ): HourlyForecastData {
        val firstDay = assertNotNull(epochDayOfIsoDate(firstDate))
        val dates = List(days) { isoDateOfEpochDay(firstDay + it) }
        return HourlyForecastData(
            latitude = 47.0,
            longitude = 11.0,
            elevation = 500.0,
            hourlyPoints = dates.map { date ->
                HourlyPoint(
                    date = date,
                    hour = 12,
                    temperature2mC = 20.0,
                    dewPoint2mC = 10.0,
                    cloudCoverLowPercent = null,
                    cloudCoverMidPercent = null,
                    cloudCoverHighPercent = null,
                    precipitationMm = null,
                    precipitationProbabilityPercent = null,
                    windSpeed10mKmh = 10.0,
                    windDirection10mDeg = 180.0,
                    capeJKg = null,
                    freezingLevelHeightM = null,
                    pressureLevels = emptyList(),
                )
            },
            dailyForecasts = dates.map { DailyForecast(it, 20.0, 10.0, 1) },
            utcOffsetSeconds = offsetSeconds,
            timezone = timezone,
        )
    }

    private fun utc(date: String, hour: Int, minute: Int = 0): Long =
        assertNotNull(epochDayOfIsoDate(date)) * 86_400_000L + (hour * 60L + minute) * 60_000L
}
