package com.cloudbasepredictor.ui.screens.forecast

import com.cloudbasepredictor.data.foehn.FoehnLevelDay
import com.cloudbasepredictor.data.foehn.FoehnState
import com.cloudbasepredictor.domain.foehn.FOEHN_FORECAST_DAYS
import com.cloudbasepredictor.domain.foehn.FoehnDayInput
import com.cloudbasepredictor.domain.foehn.FoehnPlace
import com.cloudbasepredictor.domain.foehn.FoehnProbability
import com.cloudbasepredictor.domain.foehn.FoehnSignal
import com.cloudbasepredictor.domain.foehn.FoehnZone
import com.cloudbasepredictor.domain.foehn.RidgeSide
import com.cloudbasepredictor.domain.foehn.centralEuropeanUtcOffsetHours
import kotlin.math.roundToInt

/** The hours of the charts and the strip, 6:00 to 22:00. */
val FOEHN_SHOWN_HOURS: IntRange = 6..22

/**
 * What the forecast shows of foehn at a place of the region. Outside the region, while the setting is off and while
 * the pressure is still asked for, the forecast has none of it.
 *
 * @property southPointName the south point of the sector's pair, always the same pair for the curve and the levels
 * @property selectedDayHours the signal of every hour of [FOEHN_SHOWN_HOURS] on the selected day, or null when none
 *   of these hours has a level or a missing value: the charts then keep their height
 * @property selectedDayMark the level of the selected day, see [foehnDayMark]
 * @property selectedDayProbability the numbers of the selected day: on how many of 10 such days foehn came to the
 *   valley stations of the zone and dangerous foehn to the landing; null where no number is shown
 * @property hasNumber whether the zone has numbers at all; where its data are too thin only the word stands
 * @property selectedDayLevelHours the local hours of the selected day that its mark and numbers come from, 06 to
 *   18 UTC; the label of the strip stands only on a run of the day's level in these hours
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
    val selectedDayProbability: FoehnProbability? = null,
    val hasNumber: Boolean = true,
    val selectedDayLevelHours: IntRange? = null,
    val days: List<ForecastFoehnDay>,
    /** A newer download failed; the values are the last saved ones. */
    val isStale: Boolean,
    /** The download failed and nothing is saved: no values at all. */
    val isUnavailable: Boolean = false,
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

/** The label of the selected day for the strip, such as "Foehn likely · 6 of 10"; null without a level. */
fun ForecastFoehnUiModel.stripLabel(strings: ForecastFoehnStrings): String? =
    strings.dayLabel(selectedDayMark?.takeIf { it.isLevel }, selectedDayProbability?.labelTenths)

/**
 * The labels of the selected day for the strip, longest first: "Foehn likely · 6 of 10", "likely · 6/10", "6/10";
 * without a number the name of the mark and the word of the level. Empty without a level.
 */
fun ForecastFoehnUiModel.stripLabels(strings: ForecastFoehnStrings): List<String> {
    val mark = selectedDayMark?.takeIf { it.isLevel } ?: return emptyList()
    val tenths = selectedDayProbability?.labelTenths
    return listOfNotNull(
        strings.dayLabel(mark, tenths),
        tenths?.let { "${strings.level(mark)} · ${foehnTenthsShort(it)}" },
        tenths?.let(::foehnTenthsShort),
        strings.level(mark).takeIf { tenths == null },
    )
}

/**
 * The foehn number for the label of a day and its chip: none for 0, so that no day reads "Foehn possible · 0 of 10";
 * the word alone stands then, and the sheet still shows the bars.
 */
val FoehnProbability.labelTenths: Int? get() = foehnTenths.takeIf { it > 0 }

/** The short form of the number, "6/10": on the day chips and in a narrow strip. */
fun foehnTenthsShort(tenths: Int): String = "$tenths/10"

/** The day chips with the foehn mark of each day, and the foehn of the place; see [buildForecastFoehn]. */
data class ForecastFoehnPresentation(
    val dayChips: List<ForecastDayChipUiModel>,
    val foehn: ForecastFoehnUiModel,
)

/**
 * The foehn of [state] for the forecast, or null when nothing of it is shown: outside the region, with the setting
 * off ([state] null) and while the pressure loads. Days beyond the days with levels get no mark, and so do days the
 * rule of the place gives no level for. A chip with a mark also gets the day's number where the zone has one.
 */
fun buildForecastFoehn(
    state: FoehnState?,
    dayChips: List<ForecastDayChipUiModel>,
    selectedDayIndex: Int,
): ForecastFoehnPresentation? {
    val levelDays = state?.levelDays(dayChips) ?: return null
    val place = state.place
    val levelsByDate = levelDays.associateBy { it.date }
    val signalsByDay = dayChips.map { chip ->
        levelsByDate[chip.date]?.let { day ->
            val byHour = day.hours.associate { it.hour to it.signal }
            FOEHN_SHOWN_HOURS.associateWith { hour -> byHour[hour] ?: FoehnSignal.NO_DATA }
        }
    }
    val marks = dayChips.map { chip -> levelsByDate[chip.date]?.let(::foehnDayMark) }
    val probabilities = dayChips.map { chip -> levelsByDate[chip.date]?.probability }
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
    val chart = levelDays.firstOrNull()?.chart ?: place.chart(dayChips.firstOrNull()?.date.dayInput(0))
    return ForecastFoehnPresentation(
        dayChips = dayChips.mapIndexed { index, chip ->
            val mark = marks[index]
            val tenths = probabilities[index]?.labelTenths?.takeIf { mark?.isLevel == true }
            chip.copy(foehnMark = mark, foehnTenths = tenths)
        },
        foehn = ForecastFoehnUiModel(
            side = place.ridge.side,
            distanceKm = place.ridge.distanceKm.roundToInt(),
            oftenMissesValley = place.zone == FoehnZone.NORTH_FAR || place.zone == FoehnZone.NORTH_WEST,
            southPointName = chart.south.name,
            northPointName = chart.north.name,
            selectedDayHours = selectedHours?.takeIf { hours ->
                selectedMark != null || foehnStrongestSignal(hours.values) != null
            },
            selectedDayMark = selectedMark,
            selectedDayProbability = probabilities.getOrNull(selectedDayIndex)
                ?.takeIf { selectedMark?.isLevel == true },
            hasNumber = place.zone.hasNumber,
            selectedDayLevelHours = dayChips.getOrNull(selectedDayIndex)?.let { levelsByDate[it.date]?.levelHours }
                ?: dayChips.getOrNull(selectedDayIndex)?.date.dayInput(selectedDayIndex).localDayHours,
            days = days,
            isStale = (state as? FoehnState.Ready)?.isStale == true,
            isUnavailable = state is FoehnState.Unavailable,
        ),
    )
}

/** The days with levels; null while the pressure loads. After a failed download they stand without values. */
private fun FoehnState.levelDays(dayChips: List<ForecastDayChipUiModel>): List<FoehnLevelDay>? = when (this) {
    is FoehnState.Loading -> null
    is FoehnState.Ready -> levelDays()
    is FoehnState.Unavailable -> dayChips.take(FOEHN_FORECAST_DAYS).mapIndexedNotNull { index, chip ->
        val day = chip.date.dayInput(index)
        if (place.hasLevels(day)) FoehnLevelDay(chip.date, index, place.chart(day), emptyList()) else null
    }
}

/** The rule's input for the day of this ISO date, [index] days after the first day. */
private fun String?.dayInput(index: Int): FoehnDayInput = FoehnDayInput(
    month = this?.monthOfIsoDate() ?: 1,
    dayIndex = index,
    utcOffsetHours = this?.let(::centralEuropeanUtcOffsetHours) ?: 1,
)

/**
 * The mark of [day], for its chip, the label of the strip and the sheet: the level of the day from the hours between
 * 06 and 18 UTC, the same hours its numbers come from, so the word and the numbers never disagree; an hour of the strip
 * outside them may show more. [FoehnSignal.NO_DATA] without a value in those hours, null without foehn.
 */
fun foehnDayMark(day: FoehnLevelDay): FoehnSignal? = day.daySignal.takeIf { it != FoehnSignal.NONE }

/**
 * The strongest of [signals]: its highest level; [FoehnSignal.NO_DATA] when there is none but a value is missing;
 * null when every hour has no foehn.
 */
fun foehnStrongestSignal(signals: Collection<FoehnSignal>): FoehnSignal? =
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
