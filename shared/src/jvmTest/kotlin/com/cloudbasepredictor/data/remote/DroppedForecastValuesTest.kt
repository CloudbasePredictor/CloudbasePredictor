package com.cloudbasepredictor.data.remote

import com.cloudbasepredictor.data.units.UnitPreset
import com.cloudbasepredictor.data.units.resolveDisplayUnits
import com.cloudbasepredictor.model.ForecastMode
import com.cloudbasepredictor.model.ForecastModel
import com.cloudbasepredictor.model.SavedPlace
import com.cloudbasepredictor.ui.screens.forecast.ForecastChartViewport
import com.cloudbasepredictor.ui.screens.forecast.ForecastRenderInput
import com.cloudbasepredictor.ui.screens.forecast.buildForecastReadyUiState
import java.io.File
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** The values a forecast is no longer asked for change no chart, over the five recorded days of the showcase. */
class DroppedForecastValuesTest {
    private val json = Json { ignoreUnknownKeys = true }
    private val recorded = json.parseToJsonElement(
        File("../app/src/main/assets/simulated/brauneck_showcase.json").readText(),
    ).jsonObject

    @Test
    fun theRecordedDaysHaveEveryVariableTheAppAsksFor() {
        val asked = forecastVariables(ForecastModel.BEST_MATCH)
        val hourly = recorded.getValue("hourly").jsonObject
        val daily = recorded.getValue("daily").jsonObject

        for (name in asked.hourly) {
            assertEquals(5 * 24, (hourly[name] as? JsonArray)?.size, name)
        }
        for (name in asked.daily) {
            assertEquals(5, (daily[name] as? JsonArray)?.size, name)
        }
    }

    @Test
    fun theChartsOfTheShorterAnswerAreTheSame() {
        for (model in listOf(ForecastModel.BEST_MATCH, ForecastModel.ICON_SEAMLESS, ForecastModel.ECMWF_IFS)) {
            val asked = forecastVariables(model).hourly.toSet()
            val everMissing = forecastVariables(ForecastModel.BEST_MATCH).hourly - asked
            // The answer to the longer request: with humidity and cloud cover on the levels, and nulls for the rest.
            val longer = answer { name, values ->
                val level = name.substringAfterLast('_')
                val isMissing = name in everMissing || "temperature_$level" in everMissing
                if (isMissing) JsonArray(values.map { JsonNull }) else values
            }
            val shorter = answer { name, values -> values.takeIf { name == "time" || name in asked } }
            assertTrue(longer.hasLevelHumidity() && !shorter.hasLevelHumidity())

            for (day in shorter.dailyForecasts.indices) {
                for (hour in HOURS) {
                    val expected = charts(longer, model, day, hour)
                    assertEquals(expected, charts(shorter, model, day, hour), "$model $day $hour")
                }
            }
        }
    }

    private fun charts(data: HourlyForecastData, model: ForecastModel, day: Int, hour: Int): List<Any> {
        val state = buildForecastReadyUiState(
            ForecastRenderInput(
                hourlyData = data,
                place = SavedPlace.fromCoordinates(data.latitude, data.longitude),
                requestedModel = model,
                resolvedModel = model,
                selectedForecastMode = ForecastMode.THERMIC,
                selectedDayIndex = day,
                stuveHour = hour,
                chartViewport = ForecastChartViewport(visibleTopAltitudeKm = 5.5f),
                unitPreset = UnitPreset.METRIC_KMH,
                displayUnits = UnitPreset.METRIC_KMH.resolveDisplayUnits(),
                fetchedAtMillis = 0,
                today = data.dailyForecasts.first().date,
            ),
        )
        return listOf(state.thermicChart, state.windChart, state.cloudChart, state.stuveChart)
    }

    private fun answer(change: (String, JsonArray) -> JsonArray?): HourlyForecastData {
        val hourly = recorded.getValue("hourly").jsonObject.mapNotNull { (name, values) ->
            change(name, values as JsonArray)?.let { name to it }
        }.toMap()
        return json.decodeFromJsonElement(
            OpenMeteoHourlyForecastResponse.serializer(),
            JsonObject(recorded + ("hourly" to JsonObject(hourly))),
        ).toHourlyForecastData()
    }

    private fun HourlyForecastData.hasLevelHumidity() = hourlyPoints.any { point ->
        point.pressureLevels.any { it.relativeHumidityPercent != null || it.cloudCoverPercent != null }
    }

    private companion object {
        val HOURS = listOf(6, 12, 15)
    }
}
