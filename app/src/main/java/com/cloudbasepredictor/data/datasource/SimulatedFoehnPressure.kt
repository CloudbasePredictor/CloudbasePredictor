package com.cloudbasepredictor.data.datasource

import android.content.Context
import com.cloudbasepredictor.data.forecast.epochDayOfIsoDate
import com.cloudbasepredictor.data.forecast.isoDateOfEpochDay
import com.cloudbasepredictor.data.foehn.FOEHN_TIME_ZONE
import com.cloudbasepredictor.data.foehn.FoehnPressureHour
import com.cloudbasepredictor.data.foehn.FoehnPressureSeries
import com.cloudbasepredictor.data.remote.OpenMeteoPressureResponse
import com.cloudbasepredictor.domain.foehn.FoehnSector
import com.cloudbasepredictor.domain.foehn.GeoCoordinate
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import java.util.TimeZone
import kotlin.math.abs
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** The sea-level pressure at the fixed points of the foehn rule for Simulated and Fake data. */
fun interface SimulatedFoehnPressure {
    fun series(sector: FoehnSector, nowMillis: Long): FoehnPressureSeries
}

/** [SimulatedFoehnPressure] from `simulated/showcase_foehn_points.json`, see [recordedFoehnPressureSeries]. */
@SingleIn(AppScope::class)
class RecordedFoehnPressure @Inject constructor(
    private val context: Context,
    private val json: Json,
) : SimulatedFoehnPressure {
    private val recording by lazy {
        val text = context.assets.open(FOEHN_POINTS_ASSET_PATH).bufferedReader().use { it.readText() }
        json.decodeFromString<RecordedFoehnPoints>(text)
    }

    override fun series(sector: FoehnSector, nowMillis: Long): FoehnPressureSeries =
        recordedFoehnPressureSeries(recording.points, sector, nowMillis, recording.meta?.days.orEmpty())

    private companion object {
        const val FOEHN_POINTS_ASSET_PATH = "simulated/showcase_foehn_points.json"
    }
}

/** `simulated/showcase_foehn_points.json`; its `meta` names the source and the licence, and the recorded dates. */
@Serializable
internal class RecordedFoehnPoints(val points: List<RecordedFoehnPoint>, val meta: RecordedFoehnMeta? = null)

/** The part of the `meta` of `simulated/showcase_foehn_points.json` that the app reads: the days. */
@Serializable
internal class RecordedFoehnMeta(val days: List<RecordedFoehnDay> = emptyList())

/** A showcase day: the date it stands at in the file and the date it was recorded on. */
@Serializable
internal class RecordedFoehnDay(val shown: String, val recorded: String)

/** One point of `simulated/showcase_foehn_points.json`: where it was asked for and the answer of the API. */
@Serializable
internal class RecordedFoehnPoint(
    val name: String,
    val latitude: Double,
    val longitude: Double,
    val forecast: OpenMeteoPressureResponse,
)

/**
 * The foehn of the showcase days: the recorded pressure and humidity at the points of [sector] on the foehn day
 * ([SHOWCASE_FOEHN_DAY]), and no difference across the ridge on the other days, so that the engine shows foehn on
 * that day only. The other days are calm in the recording too, but for a short jump of the pressure in a
 * thunderstorm in the evening of the first day, which the rule would take for foehn. Dates move like those of the
 * forecast: the first recorded day is today in [FOEHN_TIME_ZONE]. Each day keeps the month and clock of the day it
 * was recorded on ([days]), so the foehn day of September shows its level and numbers of September in any month.
 * The recording has no 2 m temperature and no pass point: their values stay missing, so the cold-air step does not
 * apply and the rule takes its tables without it.
 */
internal fun recordedFoehnPressureSeries(
    points: List<RecordedFoehnPoint>,
    sector: FoehnSector,
    nowMillis: Long,
    days: List<RecordedFoehnDay> = emptyList(),
): FoehnPressureSeries {
    val recorded = sector.points.map { point ->
        if (point == sector.pass) null else points.at(point.coordinate).forecast.hourly
    }
    val north = requireNotNull(recorded[sector.points.indexOf(sector.north)])
    require(recorded.all { it == null || it.time == north.time }) { "The points of ${sector.key} have different hours" }
    val firstRecordedDay = requireNotNull(epochDayOfIsoDate(north.time.first().substringBefore('T')))
    val shift = foehnEpochDay(nowMillis) - firstRecordedDay
    // A bad date would only fail later, when the rule reads its month; refuse the recording here instead.
    days.forEach { day ->
        require(epochDayOfIsoDate(day.recorded) != null) { "Recorded date ${day.recorded} is not yyyy-MM-dd" }
    }
    val recordedOn = days.associate { it.shown to it.recorded }
    val ruleDates = mutableMapOf<String, String>()
    val hours = north.time.indices.map { index ->
        val (date, clock) = north.time[index].split('T')
        val recordedDay = requireNotNull(epochDayOfIsoDate(date))
        val shownDate = isoDateOfEpochDay(recordedDay + shift)
        recordedOn[date]?.let { ruleDates[shownDate] = it }
        val foehnDay = recordedDay - firstRecordedDay == SHOWCASE_FOEHN_DAY.toLong()
        FoehnPressureHour(
            date = shownDate,
            hour = clock.substringBefore(':').toInt(),
            // Off the foehn day the south point takes the pressure of the north point: no difference.
            pressureHpa = recorded.mapIndexed { point, hourly ->
                val calmSouth = !foehnDay && sector.points[point] == sector.south
                if (calmSouth) north.pressureMsl[index] else hourly?.pressureMsl?.get(index)
            },
            humidityPercent = if (sector.needsHumidity) {
                recorded.map { it?.relativeHumidity2m?.getOrNull(index) }
            } else {
                emptyList()
            },
            temperatureC = if (sector.needsTemperature) sector.points.map { null } else emptyList(),
        )
    }
    return FoehnPressureSeries(
        sectorKey = sector.key,
        points = sector.points.map { it.name },
        withHumidity = sector.needsHumidity,
        withTemperature = sector.needsTemperature,
        hours = hours,
        ruleDates = ruleDates,
    )
}

/** The index of the foehn day among the showcase days, see `assets/simulated/README.md`. */
internal const val SHOWCASE_FOEHN_DAY = 2

private fun List<RecordedFoehnPoint>.at(coordinate: GeoCoordinate): RecordedFoehnPoint =
    first {
        abs(it.latitude - coordinate.latitude) < SAME_POINT_DEGREES &&
            abs(it.longitude - coordinate.longitude) < SAME_POINT_DEGREES
    }

private fun foehnEpochDay(nowMillis: Long): Long =
    Math.floorDiv(nowMillis + TimeZone.getTimeZone(FOEHN_TIME_ZONE).getOffset(nowMillis), DAY_MILLIS)

private const val SAME_POINT_DEGREES = 0.05
private const val DAY_MILLIS = 86_400_000L
