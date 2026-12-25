package com.cloudbasepredictor.ui.screens.forecast

import com.cloudbasepredictor.domain.foehn.FoehnSignal
import com.cloudbasepredictor.domain.foehn.RidgeSide

/** Stand for the two pressure points in [ForecastFoehnStrings.helpRule]. */
const val FOEHN_SOUTH_POINT_PLACEHOLDER = "{south}"
const val FOEHN_NORTH_POINT_PLACEHOLDER = "{north}"

/** Texts of the foehn strip, the day marks, the sheet and the help, supplied by the platform's own localization. */
@Suppress("LongParameterList")
class ForecastFoehnStrings(
    /** Beside the strip and over the help: one short word. */
    val title: String,
    // The levels, in the strip where they fit and in the sheet.
    val possible: String,
    val likely: String,
    val strong: String,
    val noData: String,
    /** What a tap on the strip does. */
    val openDetails: String,
    // Names of the marks on the days for screen readers.
    val dayMarkPossible: String,
    val dayMarkLikely: String,
    val dayMarkStrong: String,
    val dayMarkNoData: String,
    // Title of the sheet: north of the ridge the app looks for south foehn, south of it for north foehn.
    val southFoehn: String,
    val northFoehn: String,
    // Titles of the sheet with the strongest level of the day.
    val possibleSouthFoehn: String,
    val likelySouthFoehn: String,
    val strongSouthFoehn: String,
    val possibleNorthFoehn: String,
    val likelyNorthFoehn: String,
    val strongNorthFoehn: String,
    /** Title of the sheet on a day without a level whose values are missing. */
    val noFoehnData: String,
    /** Under that title when the pressure could not be downloaded and nothing is saved. */
    val downloadFailed: String,
    /** Over the curve of the sheet. */
    val pressureDifference: String,
    val sideLabel: String,
    val sideNorth: String,
    val sideSouth: String,
    val distanceLabel: String,
    val sourceLabel: String,
    /** For places far north of the ridge. */
    val valleyNote: String,
    val notSafeNote: String,
    val staleNote: String,
    // The help of the thermic and the wind chart.
    val helpStrip: String,
    val helpThermals: String,
    val helpDays: String,
    /** With [FOEHN_SOUTH_POINT_PLACEHOLDER] and [FOEHN_NORTH_POINT_PLACEHOLDER]. */
    val helpRule: String,
    /** North Tyrol up to 65 km, in the sheet and the help: what "likely" needs besides the pressure. */
    val twoStepsNote: String,
    /** South of the ridge in Tyrol, in the sheet and the help: north foehn, its terms and the summer gap. */
    val southTyrolNote: String,
    /** South of the ridge in Tyrol from about 1,550 m: the level comes from the gust and wind at the place. */
    val launchHeightNote: String,
    /** South of the ridge in Tyrol when the forecast gives no height for the place. */
    val heightUnknownNote: String,
) {
    /** The text of [note], or null without one. */
    fun note(note: ForecastFoehnNote?): String? = when (note) {
        ForecastFoehnNote.TWO_STEPS -> twoStepsNote
        ForecastFoehnNote.SOUTH_TYROL -> southTyrolNote
        ForecastFoehnNote.LAUNCH_HEIGHT -> launchHeightNote
        ForecastFoehnNote.HEIGHT_UNKNOWN -> heightUnknownNote
        null -> null
    }

    /** The word of a level, or of missing data; empty for no foehn. */
    fun level(signal: FoehnSignal): String = when (signal) {
        FoehnSignal.POSSIBLE -> possible
        FoehnSignal.LIKELY -> likely
        FoehnSignal.STRONG -> strong
        FoehnSignal.NO_DATA -> noData
        FoehnSignal.NONE -> ""
    }

    /**
     * The title of the sheet for a place on [side] of the ridge on a day with [mark]: the strongest level with the
     * foehn the place gets, "no foehn data" without a level but with missing values, else the foehn alone. With
     * [note] [ForecastFoehnNote.LAUNCH_HEIGHT] the level comes from the wind at the place, not from the pressure, so
     * the title names no direction.
     */
    fun sheetTitle(side: RidgeSide, mark: FoehnSignal?, note: ForecastFoehnNote? = null): String {
        val north = side == RidgeSide.NORTH
        if (note == ForecastFoehnNote.LAUNCH_HEIGHT && mark != null && mark != FoehnSignal.NONE) {
            return dayMark(mark) ?: noFoehnData
        }
        return when (mark) {
            FoehnSignal.POSSIBLE -> if (north) possibleSouthFoehn else possibleNorthFoehn
            FoehnSignal.LIKELY -> if (north) likelySouthFoehn else likelyNorthFoehn
            FoehnSignal.STRONG -> if (north) strongSouthFoehn else strongNorthFoehn
            FoehnSignal.NO_DATA -> noFoehnData
            FoehnSignal.NONE, null -> if (north) southFoehn else northFoehn
        }
    }

    /** The name of the mark of a day, or null for a day without one. */
    fun dayMark(mark: FoehnSignal?): String? = when (mark) {
        FoehnSignal.POSSIBLE -> dayMarkPossible
        FoehnSignal.LIKELY -> dayMarkLikely
        FoehnSignal.STRONG -> dayMarkStrong
        FoehnSignal.NO_DATA -> dayMarkNoData
        FoehnSignal.NONE, null -> null
    }
}
