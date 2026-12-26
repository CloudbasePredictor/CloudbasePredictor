package com.cloudbasepredictor.data.datasource

import android.content.Context
import com.cloudbasepredictor.data.forecast.epochDayOfIsoDate
import com.cloudbasepredictor.data.forecast.isoDateOfEpochDay
import com.cloudbasepredictor.data.forecast.localDateAt
import com.cloudbasepredictor.data.remote.HourlyForecastData
import com.cloudbasepredictor.data.remote.OpenMeteoElevationResponse
import com.cloudbasepredictor.data.remote.OpenMeteoHourlyForecastResponse
import com.cloudbasepredictor.data.remote.toHourlyForecastData
import com.cloudbasepredictor.model.SavedPlace
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * Provides [HourlyForecastData] from the showcase recordings in `assets/simulated/`: five past days at Brauneck Süd
 * (47.66347, 11.52365) and a varied week at a few more places for the list of places, all ICON Seamless from the
 * Open-Meteo historical forecast API. See `assets/simulated/README.md` and `scripts/simulated/record-showcase.mjs`.
 *
 * A place within [PLACE_REACH_M] of a recorded one gets that one's days, every other place the Brauneck days, so
 * that tests and screenshots are deterministic. Only the dates move: the first day is always today at the forecast
 * location, as in a real answer.
 */
@SingleIn(AppScope::class)
class SimulatedForecastDataSource @Inject constructor(
    private val context: Context,
    private val json: Json,
) {
    private val showcase by lazy { readShowcase() }

    fun loadForecastData(place: SavedPlace, nowMillis: Long): HourlyForecastData {
        val (brauneck, places) = showcase
        val snapshot = places.firstOrNull { it.place.isNearby(place.latitude, place.longitude, PLACE_REACH_M) }
            ?.forecast
            ?: brauneck
        return snapshot.startingOn(snapshot.localDateAt(nowMillis))
    }

    private fun readShowcase(): Showcase {
        val response = json.decodeFromString<OpenMeteoHourlyForecastResponse>(readAsset(ASSET_PATH))
        val terrain = json.decodeFromString<OpenMeteoElevationResponse>(readAsset(TERRAIN_ASSET_PATH))
        val places = json.decodeFromString<RecordedPlaces>(readAsset(PLACES_ASSET_PATH)).places.map { recorded ->
            ShowcasePlace(
                place = SavedPlace(recorded.name, recorded.name, recorded.latitude, recorded.longitude),
                forecast = recorded.toHourlyForecastData(),
            )
        }
        return Showcase(
            brauneck = response.toHourlyForecastData().copy(terrainHeightsM = terrain.elevation.filterNotNull()),
            places = places,
        )
    }

    private fun readAsset(path: String): String =
        context.assets.open(path).bufferedReader().use { it.readText() }

    private data class Showcase(val brauneck: HourlyForecastData, val places: List<ShowcasePlace>)

    private class ShowcasePlace(val place: SavedPlace, val forecast: HourlyForecastData)

    companion object {
        const val ASSET_PATH = "simulated/brauneck_showcase.json"
        const val PLACES_ASSET_PATH = "simulated/showcase_places.json"
        const val TERRAIN_ASSET_PATH = "simulated/brauneck_terrain_heights.json"

        /** Brauneck Süd launch site coordinates. */
        const val LATITUDE = 47.66347
        const val LONGITUDE = 11.52365
        const val PLACE_NAME = "Brauneck Süd"
        const val PLACE_ID = "simulated:brauneck"

        /** How far from a recorded place another one still gets its days, metres. */
        const val PLACE_REACH_M = 2_000.0
    }
}

/** [SimulatedForecastDataSource.PLACES_ASSET_PATH]; its `meta` names the source and the licence. */
@Serializable
internal class RecordedPlaces(val places: List<RecordedPlace>)

/**
 * One place of [SimulatedForecastDataSource.PLACES_ASSET_PATH]: where it was asked for, the answer of the API and the
 * heights around it at the points of `terrainSamplePoints`, as the app asks for them with real data.
 */
@Serializable
internal class RecordedPlace(
    val name: String,
    val latitude: Double,
    val longitude: Double,
    val forecast: OpenMeteoHourlyForecastResponse,
    val terrainHeightsM: List<Double>,
) {
    fun toHourlyForecastData(): HourlyForecastData =
        forecast.toHourlyForecastData().copy(terrainHeightsM = terrainHeightsM)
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
