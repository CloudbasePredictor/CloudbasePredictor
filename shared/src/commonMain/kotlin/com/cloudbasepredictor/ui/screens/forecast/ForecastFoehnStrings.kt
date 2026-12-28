package com.cloudbasepredictor.ui.screens.forecast

import com.cloudbasepredictor.data.units.DisplayUnits
import com.cloudbasepredictor.data.units.formatWindLimit
import com.cloudbasepredictor.domain.foehn.FoehnSignal
import com.cloudbasepredictor.domain.foehn.RidgeSide

/** Stand for the two pressure points in [ForecastFoehnStrings.helpRule]. */
const val FOEHN_SOUTH_POINT_PLACEHOLDER = "{south}"
const val FOEHN_NORTH_POINT_PLACEHOLDER = "{north}"

/** Stands for the number of days of 10 in the texts of the probability. */
const val FOEHN_TENTHS_PLACEHOLDER = "{n}"

/**
 * Stands in [ForecastFoehnStrings.helpRule] and in the lines of the dangerous foehn for its gusts, with their unit:
 * [FOEHN_DANGEROUS_GUST_KMH] in the unit of the user.
 */
const val FOEHN_GUST_PLACEHOLDER = "{gust}"

/** Foehn counts as dangerous from gusts of this speed at the valley stations. */
private const val FOEHN_DANGEROUS_GUST_KMH = 40

/** Texts of the foehn strip, the day marks, the sheet and the help, supplied by the platform's own localization. */
@Suppress("LongParameterList")
class ForecastFoehnStrings(
    /** Beside the strip and over the help: one short word. */
    val title: String,
    // The levels, in the strip where they fit and in the sheet; "strong" is the level of dangerous foehn.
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
    /** "x of 10", with [FOEHN_TENTHS_PLACEHOLDER] for the number: in the strip and the help, never a percent. */
    val tenths: String,
    /** The first bar of the sheet, with [FOEHN_TENTHS_PLACEHOLDER]. */
    val valleyLine: String,
    /** The second bar of the sheet, with [FOEHN_TENTHS_PLACEHOLDER] and [FOEHN_GUST_PLACEHOLDER]. */
    val dangerLine: String,
    /** The second bar at the top level, where the tables say about half, with [FOEHN_GUST_PLACEHOLDER]. */
    val dangerHalfLine: String,
    /** Under the bars: where the numbers were counted and what they do not say. */
    val smallPrint: String,
    /** In the help: the air aloft is worse than the numbers of the valley say. */
    val helpAloft: String,
) {
    /** "x of 10" for [tenths]. */
    fun tenthsText(tenths: Int): String = this.tenths.replacePlaceholder(tenths)

    /** The text of the valley bar for [tenths]. */
    fun valleyText(tenths: Int): String = valleyLine.replacePlaceholder(tenths)

    /** The text of the danger bar: [tenths] of 10, or about half. */
    fun dangerText(tenths: Int, aboutHalf: Boolean, units: DisplayUnits): String =
        (if (aboutHalf) dangerHalfLine else dangerLine.replacePlaceholder(tenths)).withDangerousGust(units)

    /** The rule of the help between the points [south] and [north]. */
    fun ruleText(south: String, north: String, units: DisplayUnits): String = helpRule
        .replace(FOEHN_SOUTH_POINT_PLACEHOLDER, south)
        .replace(FOEHN_NORTH_POINT_PLACEHOLDER, north)
        .withDangerousGust(units)

    private fun String.withDangerousGust(units: DisplayUnits): String =
        replace(FOEHN_GUST_PLACEHOLDER, formatWindLimit(FOEHN_DANGEROUS_GUST_KMH, units))

    private fun String.replacePlaceholder(tenths: Int): String = replace(FOEHN_TENTHS_PLACEHOLDER, tenths.toString())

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
     * foehn the place gets, "no foehn data" without a level but with missing values, else the foehn alone.
     */
    fun sheetTitle(side: RidgeSide, mark: FoehnSignal?): String {
        val north = side == RidgeSide.NORTH
        return when (mark) {
            FoehnSignal.POSSIBLE -> if (north) possibleSouthFoehn else possibleNorthFoehn
            FoehnSignal.LIKELY -> if (north) likelySouthFoehn else likelyNorthFoehn
            FoehnSignal.STRONG -> if (north) strongSouthFoehn else strongNorthFoehn
            FoehnSignal.NO_DATA -> noFoehnData
            FoehnSignal.NONE, null -> if (north) southFoehn else northFoehn
        }
    }

    /**
     * The label of a day: the name of its mark and, where the zone has a number, how many of 10 such days had foehn
     * in the valley, such as "Foehn likely · 6 of 10"; 0 of 10 is left out. Null for a day without a mark.
     */
    fun dayLabel(mark: FoehnSignal?, foehnTenths: Int?): String? {
        val name = dayMark(mark) ?: return null
        return if (foehnTenths == null || foehnTenths <= 0) name else "$name · ${tenthsText(foehnTenths)}"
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
