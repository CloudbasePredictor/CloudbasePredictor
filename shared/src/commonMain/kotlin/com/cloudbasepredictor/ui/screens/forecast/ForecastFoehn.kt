package com.cloudbasepredictor.ui.screens.forecast

import com.cloudbasepredictor.data.foehn.FoehnState
import com.cloudbasepredictor.domain.foehn.FOEHN_FORECAST_DAYS
import com.cloudbasepredictor.domain.foehn.FoehnPlace
import com.cloudbasepredictor.domain.foehn.FoehnSignal
import com.cloudbasepredictor.domain.foehn.FoehnZone
import com.cloudbasepredictor.domain.foehn.PressureDifferenceFoehnRule
import com.cloudbasepredictor.domain.foehn.RidgeSide
import kotlin.math.roundToInt

/** The hours of the charts, 6:00 to 22:00; the marks of a day count only these. */
val FOEHN_SHOWN_HOURS: IntRange = 6..22

/**
 * What the forecast shows of foehn at a place of the region. Outside the region, while the setting is off and while
 * the pressure is still asked for, the forecast has none of it.
 *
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
    /** The limits of the place's zone, hPa towards the place; the likely limit is per day, see [ForecastFoehnDay]. */
    val possibleHpa: Double?,
    val strongHpa: Double,
    val selectedDayHours: Map<Int, FoehnSignal>?,
    val selectedDayMark: FoehnSignal?,
    val days: List<ForecastFoehnDay>,
    /** A newer download failed; the values are the last saved ones. */
    val isStale: Boolean,
    /** The download failed and nothing is saved: no values at all. */
    val isUnavailable: Boolean = false,
)

/**
 * One day of the curve: its date and name, the difference south minus north, hPa, by local hour, and the likely
 * limit of the place's zone in the month of that day, hPa towards the place.
 */
data class ForecastFoehnDay(
    val date: String,
    val label: String,
    val differencesHpa: Map<Int, Double?>,
    val likelyHpa: Double,
)

/** The day chips with the foehn mark of each day, and the foehn of the place; see [buildForecastFoehn]. */
data class ForecastFoehnPresentation(
    val dayChips: List<ForecastDayChipUiModel>,
    val foehn: ForecastFoehnUiModel,
)

/**
 * The foehn of [state] for the forecast, or null when nothing of it is shown: outside the region, with the setting
 * off ([state] null) and while the pressure loads. Days beyond the days with levels get no mark.
 */
fun buildForecastFoehn(
    state: FoehnState?,
    dayChips: List<ForecastDayChipUiModel>,
    selectedDayIndex: Int,
): ForecastFoehnPresentation? {
    val signalsOfDay: (index: Int, date: String) -> Map<Int, FoehnSignal>? = when (state) {
        null, is FoehnState.Loading -> return null
        is FoehnState.Unavailable -> { index, _ ->
            if (index < FOEHN_FORECAST_DAYS) FOEHN_SHOWN_HOURS.associateWith { FoehnSignal.NO_DATA } else null
        }
        is FoehnState.Ready -> { _, date ->
            if (state.days.none { it.date == date }) {
                null
            } else {
                FOEHN_SHOWN_HOURS.associateWith { hour -> state.signalAt(date, hour) ?: FoehnSignal.NO_DATA }
            }
        }
    }
    val signalsByDay = dayChips.mapIndexed { index, chip -> signalsOfDay(index, chip.date) }
    val marks = signalsByDay.map { it?.values?.let(::foehnDayMark) }
    val selectedHours = signalsByDay.getOrNull(selectedDayIndex)
    val selectedMark = marks.getOrNull(selectedDayIndex)
    val chipTitles = dayChips.associate { it.date to it.title }
    val limits = state.place.zone.limits
    fun curveDay(date: String, differences: Map<Int, Double?>) = ForecastFoehnDay(
        date = date,
        // A day after the last day of the forecast has no chip: its day of the month stands for it.
        label = chipTitles[date] ?: date.dayOfMonthLabel(),
        differencesHpa = differences,
        likelyHpa = if (date.monthOfIsoDate() in PressureDifferenceFoehnRule.WINTER_MONTHS) {
            limits.likelyWinterHpa
        } else {
            limits.likelyHpa
        },
    )
    val days = when (state) {
        is FoehnState.Ready -> state.days.map { day ->
            curveDay(day.date, day.hours.associate { it.hour to it.pressureDifferenceHpa })
        }
        // The days of the levels stand without values, so the sheet shows them as missing.
        is FoehnState.Unavailable -> dayChips.take(FOEHN_FORECAST_DAYS).map { curveDay(it.date, emptyMap()) }
    }
    return ForecastFoehnPresentation(
        dayChips = dayChips.mapIndexed { index, chip -> chip.copy(foehnMark = marks[index]) },
        foehn = state.place.toUiModel(
            selectedDayHours = selectedHours.takeIf { selectedMark != null },
            selectedDayMark = selectedMark,
            days = days,
            isStale = (state as? FoehnState.Ready)?.isStale == true,
            isUnavailable = state is FoehnState.Unavailable,
        ),
    )
}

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

private fun FoehnPlace.toUiModel(
    selectedDayHours: Map<Int, FoehnSignal>?,
    selectedDayMark: FoehnSignal?,
    days: List<ForecastFoehnDay>,
    isStale: Boolean,
    isUnavailable: Boolean,
): ForecastFoehnUiModel {
    val limits = zone.limits
    return ForecastFoehnUiModel(
        side = ridge.side,
        distanceKm = ridge.distanceKm.roundToInt(),
        oftenMissesValley = zone == FoehnZone.NORTH_FAR,
        southPointName = sector.south.name,
        northPointName = sector.north.name,
        possibleHpa = limits.possibleHpa,
        strongHpa = limits.strongHpa,
        selectedDayHours = selectedDayHours,
        selectedDayMark = selectedDayMark,
        days = days,
        isStale = isStale,
        isUnavailable = isUnavailable,
    )
}

private fun String.dayOfMonthLabel(): String =
    takeIf { length >= DAY_END }?.substring(DAY_START, DAY_END)?.trimStart('0') ?: this

private fun String.monthOfIsoDate(): Int? =
    takeIf { length >= MONTH_END }?.substring(MONTH_START, MONTH_END)?.toIntOrNull()

private const val DAY_START = 8
private const val DAY_END = 10
private const val MONTH_START = 5
private const val MONTH_END = 7
