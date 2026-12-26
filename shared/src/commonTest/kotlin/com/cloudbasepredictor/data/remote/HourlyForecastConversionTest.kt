package com.cloudbasepredictor.data.remote

import com.cloudbasepredictor.model.ForecastModel
import kotlinx.serialization.json.Json
import kotlin.math.ln
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class HourlyForecastConversionTest {

    private val expectedPressureLevels = listOf(
        1000, 975, 950, 925, 900, 875, 850, 800, 750, 700,
        650, 600, 550, 500, 450, 400, 350, 300, 250,
    )

    @Test
    fun toHourlyForecastData_synthesizesMissingUpperPressureLevels() {
        val response = OpenMeteoHourlyForecastResponse(
            latitude = 47.66,
            longitude = 11.5,
            elevation = 1523.0,
            hourly = OpenMeteoHourlyResponse(
                time = listOf("2026-04-18T12:00"),
                temperature2m = listOf(10.8),
                dewPoint2m = listOf(1.8),
                surfacePressure = listOf(852.9),
                temperature1000hPa = listOf(18.8),
                temperature975hPa = listOf(17.4),
                temperature950hPa = listOf(15.9),
                temperature925hPa = listOf(14.1),
                temperature900hPa = listOf(12.4),
                temperature875hPa = listOf(10.6),
                temperature850hPa = listOf(8.8),
                temperature800hPa = listOf(4.4),
                temperature750hPa = listOf(0.0),
                temperature700hPa = listOf(-4.4),
                temperature650hPa = listOf(-6.9),
                temperature600hPa = listOf(-9.4),
                temperature550hPa = listOf(-14.2),
                temperature500hPa = listOf(-19.1),
                dewPoint1000hPa = listOf(9.3),
                dewPoint975hPa = listOf(8.0),
                dewPoint950hPa = listOf(6.6),
                dewPoint925hPa = listOf(5.5),
                dewPoint900hPa = listOf(3.8),
                dewPoint875hPa = listOf(2.4),
                dewPoint850hPa = listOf(1.0),
                dewPoint800hPa = listOf(0.0),
                dewPoint750hPa = listOf(-3.0),
                dewPoint700hPa = listOf(-6.1),
                dewPoint650hPa = listOf(-11.6),
                dewPoint600hPa = listOf(-17.0),
                dewPoint550hPa = listOf(-21.9),
                dewPoint500hPa = listOf(-26.7),
                windSpeed1000hPa = listOf(4.8),
                windSpeed975hPa = listOf(4.7),
                windSpeed950hPa = listOf(4.9),
                windSpeed925hPa = listOf(4.9),
                windSpeed900hPa = listOf(4.9),
                windSpeed875hPa = listOf(4.8),
                windSpeed850hPa = listOf(4.8),
                windSpeed800hPa = listOf(3.1),
                windSpeed750hPa = listOf(3.9),
                windSpeed700hPa = listOf(4.7),
                windSpeed650hPa = listOf(13.0),
                windSpeed600hPa = listOf(21.3),
                windSpeed550hPa = listOf(21.7),
                windSpeed500hPa = listOf(22.1),
                windDirection1000hPa = listOf(42.0),
                windDirection975hPa = listOf(45.0),
                windDirection950hPa = listOf(45.0),
                windDirection925hPa = listOf(44.0),
                windDirection900hPa = listOf(43.0),
                windDirection875hPa = listOf(42.0),
                windDirection850hPa = listOf(41.0),
                windDirection800hPa = listOf(13.0),
                windDirection750hPa = listOf(333.0),
                windDirection700hPa = listOf(293.0),
                windDirection650hPa = listOf(297.5),
                windDirection600hPa = listOf(302.0),
                windDirection550hPa = listOf(310.5),
                windDirection500hPa = listOf(319.0),
                geopotentialHeight1000hPa = listOf(176.0),
                geopotentialHeight975hPa = listOf(391.0),
                geopotentialHeight950hPa = listOf(610.0),
                geopotentialHeight925hPa = listOf(834.89),
                geopotentialHeight900hPa = listOf(1064.85),
                geopotentialHeight875hPa = listOf(1302.9),
                geopotentialHeight850hPa = listOf(1541.0),
                geopotentialHeight800hPa = listOf(2035.96),
                geopotentialHeight750hPa = listOf(2571.5),
                geopotentialHeight700hPa = listOf(3107.0),
                geopotentialHeight650hPa = listOf(3710.5),
                geopotentialHeight600hPa = listOf(4314.0),
                geopotentialHeight550hPa = listOf(5006.0),
                geopotentialHeight500hPa = listOf(5698.0),
            ),
        )

        val point = response.toHourlyForecastData().hourlyPoints.single()
        val pressureLevels = point.pressureLevels.map { it.pressureHpa }

        assertEquals(expectedPressureLevels, pressureLevels)

        val level450 = requireNotNull(point.pressureLevels.firstOrNull { it.pressureHpa == 450 })
        assertNotNull(level450)
        assertTrue(level450.temperatureC < -19.1)
        assertTrue(level450.dewPointC!! < level450.temperatureC)
        assertTrue(requireNotNull(level450.geopotentialHeightM) > 5698.0)
        val level250 = requireNotNull(point.pressureLevels.firstOrNull { it.pressureHpa == 250 })
        assertTrue(level250.temperatureC < level450.temperatureC)
        assertTrue(level250.dewPointC!! < level250.temperatureC)
        assertTrue(requireNotNull(level250.geopotentialHeightM) > requireNotNull(level450.geopotentialHeightM))
    }

    @Test
    fun aMissingLevelInWarmAirGetsTheTemperatureAndHeightOfItsPressure() {
        val filled = warmLevels(missing = setOf(750)).getValue(750)

        assertTrue(filled.isSynthetic)
        assertEquals(warmTemperatureC(750), filled.temperatureC, 0.01)
        assertEquals(warmTemperatureC(750) - WARM_DEW_POINT_SPREAD_C, filled.dewPointC!!, 0.01)
        assertEquals(warmHeightM(750), filled.geopotentialHeightM!!, 5.0)
    }

    @Test
    fun neighbouringMissingLevelsAreFilledFromTheRealLevelsAroundThem() {
        val missing = setOf(900, 875, 650, 600, 550)
        val levels = warmLevels(missing)

        assertEquals(expectedPressureLevels, levels.keys.toList())
        missing.forEach { pressure ->
            val filled = levels.getValue(pressure)
            assertEquals(warmTemperatureC(pressure), filled.temperatureC, 0.01, "$pressure hPa")
            assertEquals(warmHeightM(pressure), filled.geopotentialHeightM!!, 35.0, "$pressure hPa")
        }
    }

    @Test
    fun aDewPointMissingAtOneNeighbourIsTakenFromTheNextLevelThatHasOne() {
        val filled = warmLevels(missing = setOf(750), withoutDewPoint = setOf(800)).getValue(750)

        assertEquals(warmTemperatureC(750), filled.temperatureC, 0.01)
        assertEquals(warmTemperatureC(750) - WARM_DEW_POINT_SPREAD_C, filled.dewPointC!!, 0.01)
    }

    @Test
    fun windOfAMissingLevelTurnsTheShortWayAcrossNorth() {
        val filled = warmLevels(
            missing = setOf(750),
            windDirectionDeg = { pressure -> if (pressure >= 800) 350.0 else 20.0 },
            windSpeedKmh = { pressure -> if (pressure >= 800) 20.0 else 30.0 },
        ).getValue(750)
        val share = ln(800.0 / 750.0) / ln(800.0 / 700.0)

        assertEquals(350.0 + share * 30.0 - 360.0, filled.windDirectionDeg!!, 0.01)
        assertEquals(20.0 + share * 10.0, filled.windSpeedKmh!!, 0.01)
    }

    @Test
    fun aLevelBetweenSaturatedLevelsStaysSaturated() {
        val filled = warmLevels(missing = setOf(750), dewPointSpreadC = 0.0).getValue(750)

        assertEquals(filled.temperatureC, filled.dewPointC!!, 0.01)
    }

    @Test
    fun levelsAboveTheHighestRealOneFollowTheHeightsOfTheWarmAirBelowThem() {
        val levels = warmLevels(missing = setOf(300, 250))

        listOf(300, 250).forEach { pressure ->
            val filled = levels.getValue(pressure)
            assertEquals(warmHeightM(pressure), filled.geopotentialHeightM!!, 100.0, "$pressure hPa")
            assertEquals(warmTemperatureC(pressure), filled.temperatureC, 3.0, "$pressure hPa")
        }
    }

    @Test
    fun toHourlyForecastData_mapsNewThermalDiagnosticsAndPressureFields() {
        val response = OpenMeteoHourlyForecastResponse(
            latitude = 47.66,
            longitude = 11.5,
            elevation = 1523.0,
            hourly = OpenMeteoHourlyResponse(
                time = listOf("2026-04-18T12:00"),
                temperature2m = listOf(10.8),
                dewPoint2m = listOf(1.8),
                cape = listOf(350.0),
                liftedIndex = listOf(-2.5),
                convectiveInhibition = listOf(45.0),
                boundaryLayerHeight = listOf(1750.0),
                temperature850hPa = listOf(8.8),
                dewPoint850hPa = listOf(1.0),
                relativeHumidity850hPa = listOf(61.0),
                cloudCover850hPa = listOf(35.0),
                windSpeed850hPa = listOf(14.0),
                windDirection850hPa = listOf(260.0),
                geopotentialHeight850hPa = listOf(1541.0),
            ),
        )

        val point = response.toHourlyForecastData().hourlyPoints.single()
        val level850 = requireNotNull(point.pressureLevels.firstOrNull { it.pressureHpa == 850 })

        assertEquals(-2.5, point.liftedIndexC!!, 0.0001)
        assertEquals(45.0, point.convectiveInhibitionJKg!!, 0.0001)
        assertEquals(1750.0, point.boundaryLayerHeightM!!, 0.0001)
        assertEquals(61.0, level850.relativeHumidityPercent!!, 0.0001)
        assertEquals(35.0, level850.cloudCoverPercent!!, 0.0001)
        assertEquals(false, level850.isSynthetic)
    }

    @Test
    fun toHourlyForecastData_skipsMalformedTimestamps() {
        // A malformed hour must be dropped, not silently mapped to midnight (hour 0),
        // which would place bad data inside the daytime window filtering downstream.
        val response = OpenMeteoHourlyForecastResponse(
            latitude = 47.66,
            longitude = 11.5,
            elevation = 1523.0,
            hourly = OpenMeteoHourlyResponse(
                time = listOf("2026-04-18T12:00", "2026-04-18Txx:00"),
                temperature2m = listOf(10.8, 11.0),
                dewPoint2m = listOf(1.8, 2.0),
            ),
        )

        val points = response.toHourlyForecastData().hourlyPoints

        assertEquals(1, points.size, "Malformed timestamp should be skipped")
        assertEquals(12, points.single().hour)
        assertEquals("2026-04-18", points.single().date)
    }

    @Test
    fun toHourlyForecastData_preservesForecastTimezoneMetadata() {
        val response = OpenMeteoHourlyForecastResponse(
            latitude = 47.66,
            longitude = 11.5,
            elevation = 1523.0,
            utcOffsetSeconds = 7_200,
            timezone = "Europe/Berlin",
            hourly = OpenMeteoHourlyResponse(
                time = listOf("2026-04-18T12:00"),
                temperature2m = listOf(10.8),
                dewPoint2m = listOf(1.8),
            ),
        )

        val data = response.toHourlyForecastData()

        assertEquals(7_200, data.utcOffsetSeconds)
        assertEquals("Europe/Berlin", data.timezone)
    }

    @Test
    fun oldCachedHourlyForecastDataWithoutTimezoneMetadataStillDecodes() {
        val json = Json {
            ignoreUnknownKeys = true
            explicitNulls = false
        }

        val data = json.decodeFromString<HourlyForecastData>(
            """
            {
              "latitude": 47.66,
              "longitude": 11.5,
              "elevation": 1523.0,
              "hourlyPoints": [],
              "dailyForecasts": []
            }
            """.trimIndent(),
        )

        assertEquals(0, data.utcOffsetSeconds)
        assertNull(data.timezone)
    }

    @Test
    fun oldCachedJsonWithoutNewFieldsStillDecodes() {
        val json = Json {
            ignoreUnknownKeys = true
            explicitNulls = false
        }
        val response = json.decodeFromString<OpenMeteoHourlyForecastResponse>(
            """
            {
              "latitude": 47.66,
              "longitude": 11.5,
              "elevation": 1523.0,
              "hourly": {
                "time": ["2026-04-18T12:00"],
                "temperature_2m": [10.8],
                "dew_point_2m": [1.8],
                "temperature_850hPa": [8.8],
                "dew_point_850hPa": [1.0],
                "geopotential_height_850hPa": [1541.0]
              }
            }
            """.trimIndent(),
        )

        val point = response.toHourlyForecastData().hourlyPoints.single()
        val level850 = requireNotNull(point.pressureLevels.firstOrNull { it.pressureHpa == 850 })
        assertNull(point.liftedIndexC)
        assertNull(point.convectiveInhibitionJKg)
        assertNull(point.boundaryLayerHeightM)
        assertNull(level850.relativeHumidityPercent)
        assertNull(level850.cloudCoverPercent)
    }

    @Test
    fun gustsAreRequestedAndMappedPerHourWithGapsKept() {
        assertTrue("wind_gusts_10m" in forecastVariables(ForecastModel.ICON_SEAMLESS).hourly)
        val json = Json {
            ignoreUnknownKeys = true
            explicitNulls = false
        }
        val response = json.decodeFromString<OpenMeteoHourlyForecastResponse>(
            """
            {
              "latitude": 47.66,
              "longitude": 11.5,
              "hourly": {
                "time": ["2026-04-18T12:00", "2026-04-18T13:00", "2026-04-18T14:00"],
                "wind_speed_10m": [11.0, 12.0, 9.0],
                "wind_gusts_10m": [29.5, null, 33.1]
              }
            }
            """.trimIndent(),
        )

        val gusts = response.toHourlyForecastData().hourlyPoints.map { it.windGusts10mKmh }

        assertEquals(listOf(29.5, null, 33.1), gusts)
        val withoutGusts = response.copy(hourly = response.hourly.copy(windGusts10m = null))
        val missing = withoutGusts.toHourlyForecastData().hourlyPoints.map { it.windGusts10mKmh }
        assertEquals(listOf(null, null, null), missing)
    }

    @Test
    fun aForecastSavedBeforeGustsWereRequestedStillDecodesWithoutGusts() {
        val json = Json {
            ignoreUnknownKeys = true
            explicitNulls = false
        }
        val saved = json.decodeFromString<HourlyForecastData>(
            """
            {
              "latitude": 47.66,
              "longitude": 11.5,
              "elevation": 1523.0,
              "hourlyPoints": [
                {
                  "date": "2026-04-18",
                  "hour": 12,
                  "temperature2mC": 10.8,
                  "dewPoint2mC": 1.8,
                  "cloudCoverLowPercent": 0.0,
                  "cloudCoverMidPercent": 0.0,
                  "cloudCoverHighPercent": 0.0,
                  "precipitationMm": 0.0,
                  "precipitationProbabilityPercent": 0.0,
                  "windSpeed10mKmh": 11.0,
                  "windDirection10mDeg": 330.0,
                  "capeJKg": 0.0,
                  "freezingLevelHeightM": 2600.0,
                  "pressureLevels": []
                }
              ],
              "dailyForecasts": []
            }
            """.trimIndent(),
        )

        val point = saved.hourlyPoints.single()
        assertEquals(11.0, point.windSpeed10mKmh)
        assertNull(point.windGusts10mKmh)
    }

    /** Levels of one warm hour by pressure, highest pressure first; [missing] ones are not in the answer. */
    private fun warmLevels(
        missing: Set<Int>,
        withoutDewPoint: Set<Int> = emptySet(),
        dewPointSpreadC: Double = WARM_DEW_POINT_SPREAD_C,
        windDirectionDeg: (Int) -> Double = { 270.0 },
        windSpeedKmh: (Int) -> Double = { 20.0 },
    ): Map<Int, PressureLevelPoint> {
        val fields = (expectedPressureLevels - missing).flatMap { pressure ->
            listOf(
                "temperature_${pressure}hPa" to warmTemperatureC(pressure),
                "dew_point_${pressure}hPa" to
                    (warmTemperatureC(pressure) - dewPointSpreadC).takeIf { pressure !in withoutDewPoint },
                "geopotential_height_${pressure}hPa" to warmHeightM(pressure),
                "wind_speed_${pressure}hPa" to windSpeedKmh(pressure),
                "wind_direction_${pressure}hPa" to windDirectionDeg(pressure),
            )
        }.joinToString { (name, value) -> "\"$name\": [$value]" }
        val response = Json.decodeFromString<OpenMeteoHourlyForecastResponse>(
            """{"latitude": 40.0, "longitude": -105.0, "hourly": {"time": ["2026-07-18T14:00"], $fields}}""",
        )
        return response.toHourlyForecastData().hourlyPoints.single().pressureLevels.associateBy { it.pressureHpa }
    }

    /** Warm air: 32 °C at 1000 hPa, falling evenly with the logarithm of the pressure to about -10 °C at 500 hPa. */
    private fun warmTemperatureC(pressureHpa: Int): Double = 32.0 - 60.0 * ln(1000.0 / pressureHpa)

    /** Hypsometric height of the level in that air, 100 m at 1000 hPa. */
    private fun warmHeightM(pressureHpa: Int): Double {
        val meanTemperatureK = 273.15 + (32.0 + warmTemperatureC(pressureHpa)) / 2.0
        return 100.0 + 29.27 * meanTemperatureK * ln(1000.0 / pressureHpa)
    }

    private companion object {
        const val WARM_DEW_POINT_SPREAD_C = 12.0
    }
}
