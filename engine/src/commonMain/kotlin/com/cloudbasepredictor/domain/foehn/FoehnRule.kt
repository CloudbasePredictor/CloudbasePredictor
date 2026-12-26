package com.cloudbasepredictor.domain.foehn

import kotlin.math.min

/**
 * What the app shows for one hour. [STRONG] is the top level, "dangerous foehn likely": dangerous foehn at the
 * landing on at least [FOEHN_DANGEROUS_FROM_TENTHS] of 10 such days. [NO_DATA] when the pressure is missing.
 */
enum class FoehnSignal { NONE, POSSIBLE, LIKELY, STRONG, NO_DATA }

/**
 * The dry-air step south of the ridge (owner, question 126): "likely" and the top level only on a day whose air at the
 * southern fixed point is dry, and the probabilities of such days. Off, the south side takes the pressure alone.
 */
const val FOEHN_DRY_AIR_STEP = true

/** The relative humidity at the southern fixed point at or below which an hour counts as dry, percent. */
const val FOEHN_DRY_MAX_HUMIDITY_PERCENT = 50.0

/**
 * The top level starts where dangerous foehn comes on this many of 10 such days (owner, question 127: 5). The study
 * also fitted the limits for 3.
 */
const val FOEHN_DANGEROUS_FROM_TENTHS = 5

/** The days with levels: today and the next 4. The fifth is less certain, but the same rule holds. */
const val FOEHN_FORECAST_DAYS = 5

/** North of the ridge these months take the winter table and show "possible" at most. */
val FOEHN_WINTER_MONTHS: Set<Int> = setOf(11, 12, 1, 2)

/** The largest number of tenths shown for foehn; above it the check could not separate the steps. */
const val FOEHN_MAX_SHOWN_TENTHS = 7

/** The largest number of tenths shown below the level that the number would suggest, so word and number agree. */
const val FOEHN_MAX_TENTHS_BELOW_LEVEL = 4

/** The hours of the day whose pressure decides the day's numbers, UTC, both included. */
val FOEHN_DAY_HOURS_UTC: IntRange = 6..18

/** One step of a probability table: from [fromHpa] towards the place on, [tenths] of 10 such days. */
data class FoehnStep(val fromHpa: Double, val tenths: Int)

/**
 * The dry-air tables of a zone south of the ridge: limits and steps for dry days, one number for the other days.
 * A null limit is a level that the zone does not reach.
 */
data class FoehnDryTable(
    val likelyHpa: Double?,
    val dangerousHpa: Double?,
    val dangerousFromThreeTenthsHpa: Double?,
    val foehn: List<FoehnStep>,
    val danger: List<FoehnStep>,
    val otherDaysFoehnTenths: Int,
    val otherDaysDangerTenths: Int,
)

/**
 * The limits and the probability steps of a zone, hPa towards the place. "foehn" counts foehn days at the valley
 * stations of the zone, "danger" dangerous-foehn days: at least 2 hours between 06 and 18 UTC with measured foehn and
 * gusts of 40 km/h or more. The winter steps are for the north side from November to February, [dry] for the south.
 */
data class FoehnZoneTable(
    val possibleHpa: Double,
    val likelyHpa: Double?,
    val dangerousHpa: Double?,
    val dangerousFromThreeTenthsHpa: Double?,
    val foehn: List<FoehnStep>,
    val danger: List<FoehnStep>,
    val winterFoehn: List<FoehnStep> = emptyList(),
    val winterDanger: List<FoehnStep> = emptyList(),
    val dry: FoehnDryTable? = null,
)

/** The limits from which the levels hold on a day, hPa towards the place; null for a level the day cannot reach. */
data class FoehnLimits(val possibleHpa: Double, val likelyHpa: Double?, val strongHpa: Double?)

/**
 * The values at the fixed points of a sector in one hour, by [FoehnPressurePoint.name]; a missing value has no entry.
 * A further term at a fixed point enters as one more map here and one more condition in [FoehnRule].
 *
 * @property pressureHpa sea-level pressure, hPa
 * @property humidityPercent relative humidity at 2 m, percent
 */
data class FoehnPointValues(
    val pressureHpa: Map<String, Double> = emptyMap(),
    val humidityPercent: Map<String, Double> = emptyMap(),
) {
    /** Pressure at [first] minus pressure at [second], or null when one is missing. */
    fun pressureDifferenceHpa(first: FoehnPressurePoint, second: FoehnPressurePoint): Double? {
        val a = pressureHpa[first.name]
        val b = pressureHpa[second.name]
        return if (a != null && b != null) a - b else null
    }
}

/** The fixed points in one local hour of the day, 0 to 23. */
data class FoehnRuleHour(val hour: Int, val points: FoehnPointValues)

/**
 * The day the rule looks at.
 *
 * @property month month of the day at the place, 1 to 12
 * @property dayIndex 0 for today, 1 for tomorrow and so on
 * @property utcOffsetHours local time minus UTC on that day, see [centralEuropeanUtcOffsetHours]
 */
data class FoehnDayInput(val month: Int, val dayIndex: Int, val utcOffsetHours: Int = 1) {
    /** [FOEHN_DAY_HOURS_UTC] in local hours of the day: the hours of the day's level and numbers. */
    val localDayHours: IntRange
        get() = (FOEHN_DAY_HOURS_UTC.first + utcOffsetHours)..(FOEHN_DAY_HOURS_UTC.last + utcOffsetHours)
}

/**
 * The pressure curve of the sheet for a place on a day: [south] minus [north], with the limits of the levels in hPa
 * towards the place. A null limit is a level that this place cannot reach that day, so it gets no band.
 */
data class FoehnChart(
    val south: FoehnPressurePoint,
    val north: FoehnPressurePoint,
    val possibleHpa: Double?,
    val likelyHpa: Double?,
    val strongHpa: Double?,
)

/**
 * The numbers of a day, from its largest pressure difference towards the place between 06 and 18 UTC: foehn at the
 * valley stations of the zone on [foehnTenths] of 10 such days, dangerous foehn at the landing on [dangerTenths].
 * [dangerAboutHalf]: the day reaches the top level, and the check could not tell its steps apart, so the app says
 * "about half" there. The numbers are capped so that they never disagree with the level of the day.
 */
data class FoehnProbability(val foehnTenths: Int, val dangerTenths: Int, val dangerAboutHalf: Boolean)

/**
 * What the rule gives for one day at a place.
 *
 * @property signals the level of every local hour that has values, [FoehnSignal.NO_DATA] where the pressure is missing
 * @property daySignal the level of the day, from the same largest difference between 06 and 18 UTC as [probability],
 *   so that the word of the day and its numbers always agree; [FoehnSignal.NO_DATA] when those hours have no level
 *   and one of them has no value.
 *   An hour outside them may show a higher level in [signals] than the day.
 * @property probability the numbers of the day, null without a level that day, without values between 06 and
 *   18 UTC, or in a zone whose data are too thin for a number
 * @property dry whether the air at the southern point was dry on the day, south of the ridge; null when it does not
 *   count or is not known
 */
data class FoehnDayLevels(
    val signals: Map<Int, FoehnSignal>,
    val daySignal: FoehnSignal,
    val probability: FoehnProbability?,
    val chart: FoehnChart,
    val dry: Boolean?,
)

/**
 * The rule of the whole region, the same for every month and all five days: the pressure difference across the
 * ridge from `icon_seamless`, against the limits of the zone of the place. North of the ridge winter takes its own
 * table and "possible" at most; south of it the dry-air step decides "likely" and the top level.
 */
object FoehnRule {
    /** False for a day the rule gives no level for: that day has no strip and no mark. */
    fun hasLevels(day: FoehnDayInput): Boolean = day.dayIndex < FOEHN_FORECAST_DAYS

    /** The levels and the numbers of [day] at [place] from its [hours]. */
    fun day(place: FoehnPlace, day: FoehnDayInput, hours: List<FoehnRuleHour>): FoehnDayLevels {
        val table = place.zone.table
        val towards = hours.associate { it.hour to place.towardsPlace(it.points) }
        val window = day.localDayHours
        val dayHours = hours.filter { it.hour in window }
        val dry = place.dryDay(dayHours, table)
        val limits = place.limitsOf(day, dry)
        val signals = towards.mapValues { (_, d) -> d?.let { limits.levelOf(it) } ?: FoehnSignal.NO_DATA }
        val largest = dayHours.mapNotNull { towards[it.hour] }.maxOrNull()
        val missing = window.any { towards[it] == null }
        val level = largest?.let { limits.levelOf(it) } ?: FoehnSignal.NONE
        val daySignal = if (level == FoehnSignal.NONE && missing) FoehnSignal.NO_DATA else level
        val probability = largest?.let { place.probability(it, day, dry, limits) }
        val chart = place.chartOf(limits)
        return FoehnDayLevels(signals, daySignal, probability, chart, dry)
    }

    /** The limits the sheet draws on a day without values, as on a day whose air is dry. */
    fun chart(place: FoehnPlace, day: FoehnDayInput): FoehnChart {
        val limits = place.limitsOf(day, dry = true.takeIf { place.usesDryAir })
        return place.chartOf(limits)
    }

    private fun FoehnPlace.chartOf(limits: FoehnLimits) = FoehnChart(
        south = sector.south,
        north = sector.north,
        possibleHpa = limits.possibleHpa,
        likelyHpa = limits.likelyHpa,
        strongHpa = limits.strongHpa,
    )

    private val FoehnPlace.usesDryAir: Boolean get() = FOEHN_DRY_AIR_STEP && zone.table.dry != null

    private fun FoehnPlace.towardsPlace(points: FoehnPointValues): Double? {
        val difference = points.pressureDifferenceHpa(sector.south, sector.north)?.takeIf(Double::isFinite)
        return difference?.let { if (zone.side == RidgeSide.NORTH) it else -it }
    }

    /**
     * True when some hour of the day has the pressure for a level and dry air at the southern point, false when the
     * hours with that pressure all have moist air or there are none, null when it does not count or a humidity is
     * missing.
     */
    private fun FoehnPlace.dryDay(dayHours: List<FoehnRuleHour>, table: FoehnZoneTable): Boolean? {
        if (!usesDryAir) return null
        val candidates = dayHours.filter { hour -> towardsPlace(hour.points)?.let { it >= table.possibleHpa } == true }
        val humidities = candidates.map { it.points.humidityPercent[sector.south.name] }
        return when {
            humidities.any { it != null && it <= FOEHN_DRY_MAX_HUMIDITY_PERCENT } -> true
            humidities.any { it == null } -> null
            else -> false
        }
    }

    private fun FoehnPlace.limitsOf(day: FoehnDayInput, dry: Boolean?): FoehnLimits {
        val table = zone.table
        val dryTable = table.dry.takeIf { usesDryAir }
        return when {
            zone.side == RidgeSide.NORTH && day.month in FOEHN_WINTER_MONTHS ->
                FoehnLimits(table.possibleHpa, likelyHpa = null, strongHpa = null)
            dryTable != null && dry == true -> FoehnLimits(
                table.possibleHpa,
                dryTable.likelyHpa,
                dangerousLimit(dryTable.dangerousHpa, dryTable.dangerousFromThreeTenthsHpa, dryTable.likelyHpa),
            )
            dryTable != null && dry == false -> FoehnLimits(table.possibleHpa, null, null)
            else -> FoehnLimits(
                table.possibleHpa,
                table.likelyHpa,
                dangerousLimit(table.dangerousHpa, table.dangerousFromThreeTenthsHpa, table.likelyHpa),
            )
        }
    }

    /** The top level never starts below "likely", and not without it. */
    private fun dangerousLimit(fromFiveTenths: Double?, fromThreeTenths: Double?, likely: Double?): Double? {
        val limit = if (FOEHN_DANGEROUS_FROM_TENTHS == DANGEROUS_FROM_THREE) fromThreeTenths else fromFiveTenths
        return if (limit == null || likely == null) null else maxOf(limit, likely)
    }

    private fun FoehnLimits.levelOf(towardsPlace: Double): FoehnSignal = when {
        strongHpa != null && towardsPlace >= strongHpa -> FoehnSignal.STRONG
        likelyHpa != null && towardsPlace >= likelyHpa -> FoehnSignal.LIKELY
        towardsPlace >= possibleHpa -> FoehnSignal.POSSIBLE
        else -> FoehnSignal.NONE
    }

    private fun FoehnPlace.probability(
        largest: Double,
        day: FoehnDayInput,
        dry: Boolean?,
        limits: FoehnLimits,
    ): FoehnProbability? {
        val table = zone.table
        val level = limits.levelOf(largest)
        if (!zone.hasNumber || level == FoehnSignal.NONE) return null
        val dryTable = table.dry.takeIf { usesDryAir }
        val (foehn, danger) = when {
            zone.side == RidgeSide.NORTH && day.month in FOEHN_WINTER_MONTHS ->
                table.winterFoehn.at(largest) to table.winterDanger.at(largest)
            dryTable != null && dry == true -> dryTable.foehn.at(largest) to dryTable.danger.at(largest)
            dryTable != null && dry == false -> dryTable.otherDaysFoehnTenths to dryTable.otherDaysDangerTenths
            else -> table.foehn.at(largest) to table.danger.at(largest)
        }
        val foehnCap = if (level < FoehnSignal.LIKELY) FOEHN_MAX_TENTHS_BELOW_LEVEL else FOEHN_MAX_SHOWN_TENTHS
        val dangerCap = if (level < FoehnSignal.STRONG) FOEHN_MAX_TENTHS_BELOW_LEVEL else danger
        return FoehnProbability(
            foehnTenths = min(foehn, foehnCap),
            dangerTenths = min(danger, dangerCap),
            dangerAboutHalf = level == FoehnSignal.STRONG,
        )
    }

    private fun List<FoehnStep>.at(towardsPlace: Double): Int = lastOrNull { towardsPlace >= it.fromHpa }?.tenths ?: 0

    private const val DANGEROUS_FROM_THREE = 3
}

/** The limits and steps of the zone. */
val FoehnZone.table: FoehnZoneTable get() = requireNotNull(FOEHN_ZONE_TABLES[this]) { "$name has no table" }

/**
 * Local time minus UTC in Central Europe on [isoDate] (yyyy-MM-dd): 2 from the last Sunday of March to the day
 * before the last Sunday of October, else 1. The hour of the change itself is not resolved.
 */
fun centralEuropeanUtcOffsetHours(isoDate: String): Int {
    val parts = isoDate.split('-').mapNotNull { it.toIntOrNull() }
    if (parts.size != DATE_PARTS) return STANDARD_OFFSET_HOURS
    val (year, month, day) = parts
    val summerStart = lastSundayOf(year, MARCH)
    val summerEnd = lastSundayOf(year, OCTOBER)
    val summer = when (month) {
        in (MARCH + 1) until OCTOBER -> true
        MARCH -> day >= summerStart
        OCTOBER -> day < summerEnd
        else -> false
    }
    return if (summer) STANDARD_OFFSET_HOURS + 1 else STANDARD_OFFSET_HOURS
}

/** The day of the month of the last Sunday of a month with 31 days. */
private fun lastSundayOf(year: Int, month: Int): Int {
    // Zeller-like day of the week of the 31st, 0 = Sunday (Sakamoto's method).
    val offsets = intArrayOf(0, 3, 2, 5, 0, 3, 5, 1, 4, 6, 2, 4)
    val y = if (month < MARCH) year - 1 else year
    val weekday = (y + y / 4 - y / 100 + y / 400 + offsets[month - 1] + LAST_DAY) % DAYS_IN_WEEK
    return LAST_DAY - weekday
}

private const val DATE_PARTS = 3
private const val STANDARD_OFFSET_HOURS = 1
private const val MARCH = 3
private const val OCTOBER = 10
private const val LAST_DAY = 31
private const val DAYS_IN_WEEK = 7
