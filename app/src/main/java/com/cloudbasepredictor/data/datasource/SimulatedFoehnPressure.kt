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
    private val points by lazy {
        val text = context.assets.open(FOEHN_POINTS_ASSET_PATH).bufferedReader().use { it.readText() }
        json.decodeFromString<RecordedFoehnPoints>(text).points
    }

    override fun series(sector: FoehnSector, nowMillis: Long): FoehnPressureSeries =
        recordedFoehnPressureSeries(points, sector, nowMillis)

    private companion object {
        const val FOEHN_POINTS_ASSET_PATH = "simulated/showcase_foehn_points.json"
    }
}

/** `simulated/showcase_foehn_points.json`; its `meta` names the source and the licence. */
@Serializable
internal class RecordedFoehnPoints(val points: List<RecordedFoehnPoint>)

/** One point of `simulated/showcase_foehn_points.json`: where it was asked for and the answer of the API. */
@Serializable
internal class RecordedFoehnPoint(
    val name: String,
    val latitude: Double,
    val longitude: Double,
    val forecast: OpenMeteoPressureResponse,
)

/**
 * The foehn of the showcase days: the recorded pressure at the two points of [sector] on the foehn day
 * ([SHOWCASE_FOEHN_DAY]), and no difference across the ridge on the other days, so that the engine shows foehn on
 * that day only. The other days are calm in the recording too, but for a short jump of the pressure in a
 * thunderstorm in the evening of the first day, which the rule would take for foehn. Dates move like those of the
 * forecast: the first recorded day is today in [FOEHN_TIME_ZONE].
 */
internal fun recordedFoehnPressureSeries(
    points: List<RecordedFoehnPoint>,
    sector: FoehnSector,
    nowMillis: Long,
): FoehnPressureSeries {
    val south = points.at(sector.south.coordinate).forecast.hourly
    val north = points.at(sector.north.coordinate).forecast.hourly
    require(south.time == north.time) { "The points of ${sector.key} have different hours" }
    val firstRecordedDay = requireNotNull(epochDayOfIsoDate(south.time.first().substringBefore('T')))
    val shift = foehnEpochDay(nowMillis) - firstRecordedDay
    val hours = south.time.indices.map { index ->
        val (date, clock) = south.time[index].split('T')
        val recordedDay = requireNotNull(epochDayOfIsoDate(date))
        val northHpa = north.pressureMsl[index]
        FoehnPressureHour(
            date = isoDateOfEpochDay(recordedDay + shift),
            hour = clock.substringBefore(':').toInt(),
            southHpa = if (recordedDay - firstRecordedDay == SHOWCASE_FOEHN_DAY.toLong()) {
                south.pressureMsl[index]
            } else {
                northHpa
            },
            northHpa = northHpa,
        )
    }
    return FoehnPressureSeries(sector.key, hours)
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
