package com.cloudbasepredictor.ui.screens.forecast

import com.cloudbasepredictor.data.foehn.FoehnLevelDay
import com.cloudbasepredictor.data.foehn.FoehnPlaceWeather
import com.cloudbasepredictor.data.foehn.FoehnState
import com.cloudbasepredictor.data.remote.HourlyForecastData
import com.cloudbasepredictor.domain.foehn.FOEHN_FORECAST_DAYS
import com.cloudbasepredictor.domain.foehn.FoehnDayInput
import com.cloudbasepredictor.domain.foehn.FoehnPlace
import com.cloudbasepredictor.domain.foehn.FoehnPlaceHour
import com.cloudbasepredictor.domain.foehn.FoehnSector
import com.cloudbasepredictor.domain.foehn.FoehnSignal
import com.cloudbasepredictor.domain.foehn.FoehnZone
import com.cloudbasepredictor.domain.foehn.RidgeSide
import com.cloudbasepredictor.domain.foehn.TyrolFoehnRule
import kotlin.math.exp
import kotlin.math.roundToInt

/** The hours of the charts, 6:00 to 22:00; the marks of a day count only these. */
val FOEHN_SHOWN_HOURS: IntRange = 6..22

/** A text of the sheet and the help for places whose rule has more terms than the pressure. */
enum class ForecastFoehnNote {
    /** North Tyrol up to 65 km: "possible" from the pressure, "likely" with a term at the place. */
    TWO_STEPS,

    /** South of the ridge in the Tyrol sector: north foehn by its own rules. */
    SOUTH_TYROL,

    /** South of the ridge in Tyrol from the launch height up: the level comes from the gust and wind at the place. */
    LAUNCH_HEIGHT,

    /** South of the ridge in Tyrol without the height of the place: no rule can be chosen, so no levels. */
    HEIGHT_UNKNOWN,
}

/**
 * What the forecast shows of foehn at a place of the region. Outside the region, while the setting is off and while
 * the pressure is still asked for, the forecast has none of it.
 *
 * @property southPointName the south point of the pair of the curve; south of the ridge in Tyrol near the ridge
 *   Merano, and its north point Landeck
 * @property selectedDayHours the signal of every hour of [FOEHN_SHOWN_HOURS] on the selected day, or null when that
 *   day has neither a level nor a missing value: the charts then keep their height
 * @property selectedDayMark the strongest level of the selected day, [FoehnSignal.NO_DATA] without one but with a
 *   missing value, or null
 * @property days the pressure difference of the days with levels, for the curve of the sheet; after a failed
 *   download with nothing saved, the days of the levels without values
 */
data class ForecastFoehnUiModel(
    val side: RidgeSide,
    val distanceKm: Int,
    /** Far north of the ridge the foehn often blows over the mountains without reaching the valley. */
    val oftenMissesValley: Boolean,
    val southPointName: String,
    val northPointName: String,
    val selectedDayHours: Map<Int, FoehnSignal>?,
    val selectedDayMark: FoehnSignal?,
    val days: List<ForecastFoehnDay>,
    /** A newer download failed; the values are the last saved ones. */
    val isStale: Boolean,
    /** The download failed and nothing is saved: no values at all. */
    val isUnavailable: Boolean = false,
    val note: ForecastFoehnNote? = null,
)

/**
 * One day of the curve: its date and name, the difference of the pair south minus north, hPa, by local hour, and
 * the limits of the place on that day, hPa towards the place; a null limit has no band.
 */
data class ForecastFoehnDay(
    val date: String,
    val label: String,
    val differencesHpa: Map<Int, Double?>,
    val possibleHpa: Double?,
    val likelyHpa: Double?,
    val strongHpa: Double?,
)

/** The day chips with the foehn mark of each day, and the foehn of the place; see [buildForecastFoehn]. */
data class ForecastFoehnPresentation(
    val dayChips: List<ForecastDayChipUiModel>,
    val foehn: ForecastFoehnUiModel,
)

/**
 * The foehn of [state] for the forecast, or null when nothing of it is shown: outside the region, with the setting
 * off ([state] null) and while the pressure loads. Days beyond the days with levels get no mark, and so do days the
 * rule of the place gives no level for. [weather] is the place's own forecast, for rules that need it.
 */
fun buildForecastFoehn(
    state: FoehnState?,
    dayChips: List<ForecastDayChipUiModel>,
    selectedDayIndex: Int,
    weather: FoehnPlaceWeather = FoehnPlaceWeather.NONE,
): ForecastFoehnPresentation? {
    val levelDays = state?.levelDays(dayChips, weather) ?: return null
    val place = state.place
    val levelsByDate = levelDays.associateBy { it.date }
    val signalsByDay = dayChips.map { chip ->
        levelsByDate[chip.date]?.let { day ->
            val byHour = day.hours.associate { it.hour to it.signal }
            FOEHN_SHOWN_HOURS.associateWith { hour -> byHour[hour] ?: FoehnSignal.NO_DATA }
        }
    }
    val marks = signalsByDay.map { it?.values?.let(::foehnDayMark) }
    val selectedHours = signalsByDay.getOrNull(selectedDayIndex)
    val selectedMark = marks.getOrNull(selectedDayIndex)
    val chipTitles = dayChips.associate { it.date to it.title }
    val days = levelDays.map { day ->
        ForecastFoehnDay(
            date = day.date,
            // A day after the last day of the forecast has no chip: its day of the month stands for it.
            label = chipTitles[day.date] ?: day.date.dayOfMonthLabel(),
            differencesHpa = day.hours.associate { it.hour to it.pressureDifferenceHpa },
            possibleHpa = day.chart.possibleHpa,
            likelyHpa = day.chart.likelyHpa,
            strongHpa = day.chart.strongHpa,
        )
    }
    val chart = levelDays.firstOrNull()?.chart
        ?: place.chart(FoehnDayInput(dayChips.firstOrNull()?.date?.monthOfIsoDate() ?: 1, 0, weather.elevationM))
    return ForecastFoehnPresentation(
        dayChips = dayChips.mapIndexed { index, chip -> chip.copy(foehnMark = marks[index]) },
        foehn = ForecastFoehnUiModel(
            side = place.ridge.side,
            distanceKm = place.ridge.distanceKm.roundToInt(),
            oftenMissesValley = place.zone == FoehnZone.NORTH_FAR,
            southPointName = chart.south.name,
            northPointName = chart.north.name,
            selectedDayHours = selectedHours.takeIf { selectedMark != null },
            selectedDayMark = selectedMark,
            days = days,
            isStale = (state as? FoehnState.Ready)?.isStale == true,
            isUnavailable = state is FoehnState.Unavailable,
            note = place.note(weather.elevationM),
        ),
    )
}

/** The days with levels; null while the pressure loads. After a failed download they stand without values. */
private fun FoehnState.levelDays(
    dayChips: List<ForecastDayChipUiModel>,
    weather: FoehnPlaceWeather,
): List<FoehnLevelDay>? = when (this) {
    is FoehnState.Loading -> null
    is FoehnState.Ready -> levelDays(weather)
    is FoehnState.Unavailable -> dayChips.take(FOEHN_FORECAST_DAYS).mapIndexedNotNull { index, chip ->
        val day = FoehnDayInput(chip.date.monthOfIsoDate() ?: 1, index, weather.elevationM)
        if (place.hasLevels(day)) FoehnLevelDay(chip.date, index, place.chart(day), emptyList()) else null
    }
}

private fun FoehnPlace.note(elevationM: Double?): ForecastFoehnNote? = when {
    sector != FoehnSector.TYROL || ridge.side != RidgeSide.SOUTH -> northNote
    elevationM == null -> ForecastFoehnNote.HEIGHT_UNKNOWN
    TyrolFoehnRule.isLaunchHeight(elevationM) -> ForecastFoehnNote.LAUNCH_HEIGHT
    else -> ForecastFoehnNote.SOUTH_TYROL
}

private val FoehnPlace.northNote: ForecastFoehnNote?
    get() = ForecastFoehnNote.TWO_STEPS.takeIf {
        zone == FoehnZone.TYROL_NORTH_RIDGE || zone == FoehnZone.TYROL_NORTH_VALLEY
    }

/**
 * The weather of the place's own forecast that the foehn rules of Tyrol need: its height, and per hour the gust, the
 * wind direction at 10 m and the relative humidity at 2 m from the temperature and the dew point.
 */
fun HourlyForecastData.toFoehnPlaceWeather(): FoehnPlaceWeather = FoehnPlaceWeather(
    elevationM = elevation,
    hours = hourlyPoints.groupBy { it.date }.mapValues { (_, points) ->
        points.associate { point ->
            point.hour to FoehnPlaceHour(
                gustKmh = point.windGusts10mKmh,
                relativeHumidityPercent = relativeHumidityPercent(point.temperature2mC, point.dewPoint2mC),
                windDirectionDeg = point.windDirection10mDeg,
            )
        }
    },
)

/** Relative humidity, percent, by the Magnus formula over water; null without both values. */
internal fun relativeHumidityPercent(temperatureC: Double?, dewPointC: Double?): Double? {
    if (temperatureC == null || dewPointC == null) return null
    fun saturation(celsius: Double) = exp(MAGNUS_A * celsius / (MAGNUS_B + celsius))
    return (PERCENT * saturation(dewPointC) / saturation(temperatureC)).coerceIn(0.0, PERCENT)
}

private const val MAGNUS_A = 17.625
private const val MAGNUS_B = 243.04
private const val PERCENT = 100.0

/**
 * The mark of a day with [signals]: its strongest level; [FoehnSignal.NO_DATA] when there is none but a value is
 * missing; null when every hour has no foehn.
 */
fun foehnDayMark(signals: Collection<FoehnSignal>): FoehnSignal? =
    signals.filter { it.isLevel }.maxByOrNull { it.ordinal }
        ?: FoehnSignal.NO_DATA.takeIf { it in signals }

/** POSSIBLE, LIKELY or STRONG. */
val FoehnSignal.isLevel: Boolean
    get() = this == FoehnSignal.POSSIBLE || this == FoehnSignal.LIKELY || this == FoehnSignal.STRONG

private fun String.dayOfMonthLabel(): String =
    takeIf { length >= DAY_END }?.substring(DAY_START, DAY_END)?.trimStart('0') ?: this

private fun String.monthOfIsoDate(): Int? =
    takeIf { length >= MONTH_END }?.substring(MONTH_START, MONTH_END)?.toIntOrNull()

private const val DAY_START = 8
private const val DAY_END = 10
private const val MONTH_START = 5
private const val MONTH_END = 7
