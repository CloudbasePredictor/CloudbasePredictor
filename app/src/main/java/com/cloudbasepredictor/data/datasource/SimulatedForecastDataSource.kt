package com.cloudbasepredictor.data.datasource

import android.content.Context
import com.cloudbasepredictor.data.forecast.epochDayOfIsoDate
import com.cloudbasepredictor.data.forecast.isoDateOfEpochDay
import com.cloudbasepredictor.data.forecast.localDateAt
import com.cloudbasepredictor.data.remote.HourlyForecastData
import com.cloudbasepredictor.data.remote.OpenMeteoElevationResponse
import com.cloudbasepredictor.data.remote.OpenMeteoHourlyForecastResponse
import com.cloudbasepredictor.data.remote.toHourlyForecastData
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import kotlinx.serialization.json.Json

/**
 * Provides [HourlyForecastData] from a bundled JSON snapshot in `assets/simulated/`.
 *
 * The snapshot was downloaded from the Open-Meteo API for Brauneck Süd (47.66347, 11.52365)
 * using the ICON-Seamless model. See `assets/simulated/README.md` for details.
 *
 * This data source ignores location/model parameters and always returns the same snapshot,
 * making it suitable for deterministic tests and screenshots. Only its dates move: the first day is
 * always today at the forecast location, as in a real answer.
 */
@SingleIn(AppScope::class)
class SimulatedForecastDataSource @Inject constructor(
    private val context: Context,
    private val json: Json,
) {
    private var cached: HourlyForecastData? = null

    fun loadForecastData(nowMillis: Long): HourlyForecastData {
        val snapshot = cached ?: readSnapshot()
        return snapshot.startingOn(snapshot.localDateAt(nowMillis))
    }

    private fun readSnapshot(): HourlyForecastData {
        val response = json.decodeFromString<OpenMeteoHourlyForecastResponse>(readAsset(ASSET_PATH))
        val terrain = json.decodeFromString<OpenMeteoElevationResponse>(readAsset(TERRAIN_ASSET_PATH))
        val data = response.toHourlyForecastData().copy(terrainHeightsM = terrain.elevation.filterNotNull())
        cached = data
        return data
    }

    private fun readAsset(path: String): String =
        context.assets.open(path).bufferedReader().use { it.readText() }

    companion object {
        const val ASSET_PATH = "simulated/brauneck_icon_seamless_20260418.json"
        const val TERRAIN_ASSET_PATH = "simulated/brauneck_terrain_heights.json"

        /** Brauneck Süd launch site coordinates. */
        const val LATITUDE = 47.66347
        const val LONGITUDE = 11.52365
        const val PLACE_NAME = "Brauneck Süd"
        const val PLACE_ID = "simulated:brauneck"
    }
}

private fun HourlyForecastData.startingOn(firstDate: String): HourlyForecastData {
    val recordedFirstDay = requireNotNull(epochDayOfIsoDate(dailyForecasts.first().date))
    val shiftDays = requireNotNull(epochDayOfIsoDate(firstDate)) - recordedFirstDay
    fun shifted(date: String) = isoDateOfEpochDay(requireNotNull(epochDayOfIsoDate(date)) + shiftDays)
    return copy(
        dailyForecasts = dailyForecasts.map { it.copy(date = shifted(it.date)) },
        hourlyPoints = hourlyPoints.map { it.copy(date = shifted(it.date)) },
    )
}
