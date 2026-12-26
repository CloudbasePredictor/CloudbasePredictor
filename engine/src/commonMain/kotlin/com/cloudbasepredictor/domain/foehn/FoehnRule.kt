package com.cloudbasepredictor.domain.foehn

import kotlin.math.min
import kotlin.math.pow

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
 * The cold-air step north of the ridge in the Tyrol sector, up to 65 km (owner, question 131): "likely" and the top
 * level only on a day without cold air in the Inn valley, and the numbers of such days. Off, the decided tables hold.
 */
const val FOEHN_COLD_AIR_STEP = true

/**
 * An hour has no cold air in the valley when the potential temperature at 2 m at the pass point is at most this much
 * above that at the north point, K.
 */
const val FOEHN_COLD_AIR_MAX_KELVIN = 2.0

/** The hours between 06 and 18 UTC with values that the cold-air step needs, as in the study. */
const val FOEHN_COLD_AIR_MIN_HOURS = 10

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

/** Limits and steps of one kind of day; a null limit is a level that such a day does not reach. */
data class FoehnSplitTable(
    val likelyHpa: Double?,
    val dangerousHpa: Double?,
    val foehn: List<FoehnStep>,
    val danger: List<FoehnStep>,
)

/**
 * The cold-air tables of a zone north of the ridge: for days without cold air in the valley and for days with it,
 * from March to October and from November to February. In winter the level stays at "possible" all the same; only
 * the numbers follow these tables.
 */
data class FoehnColdAirTables(
    val withoutColdAir: FoehnSplitTable,
    val withColdAir: FoehnSplitTable,
    val winterWithoutColdAir: FoehnSplitTable,
    val winterWithColdAir: FoehnSplitTable,
)

/**
 * The limits and the probability steps of a zone, hPa towards the place. "foehn" counts foehn days at the valley
 * stations of the zone, "danger" dangerous-foehn days: at least 2 hours between 06 and 18 UTC with measured foehn and
 * gusts of 40 km/h or more. The winter steps are for the north side from November to February, [dry] for the south,
 * [coldAir] for the north side where the sector has a pass point.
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
    val coldAir: FoehnColdAirTables? = null,
)

/** The limits from which the levels hold on a day, hPa towards the place; null for a level the day cannot reach. */
data class FoehnLimits(val possibleHpa: Double, val likelyHpa: Double?, val strongHpa: Double?)

/**
 * The values at the fixed points of a sector in one hour, by [FoehnPressurePoint.name]; a missing value has no entry.
 * A further term at a fixed point enters as one more map here and one more condition in [FoehnRule].
 *
 * @property pressureHpa sea-level pressure, hPa
 * @property humidityPercent relative humidity at 2 m, percent
 * @property temperatureC temperature at 2 m, degrees Celsius
 */
data class FoehnPointValues(
    val pressureHpa: Map<String, Double> = emptyMap(),
    val humidityPercent: Map<String, Double> = emptyMap(),
    val temperatureC: Map<String, Double> = emptyMap(),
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
 * @property coldAir whether cold air lay in the valley on the day, north of the ridge where the sector has a pass
 *   point; null when it does not count or is not known
 */
data class FoehnDayLevels(
    val signals: Map<Int, FoehnSignal>,
    val daySignal: FoehnSignal,
    val probability: FoehnProbability?,
    val chart: FoehnChart,
    val dry: Boolean?,
    val coldAir: Boolean? = null,
)

/**
 * The rule of the whole region, the same for every month and all five days: the pressure difference across the
 * ridge from `icon_seamless`, against the limits of the zone of the place. North of the ridge winter takes its own
 * table and "possible" at most, and in the Tyrol sector the cold-air step decides "likely" and the top level; south
 * of it the dry-air step does.
 */
object FoehnRule {
    /** False for a day the rule gives no level for: that day has no strip and no mark. */
    fun hasLevels(day: FoehnDayInput): Boolean = day.dayIndex < FOEHN_FORECAST_DAYS

    /** The levels and the numbers of [day] at [place] from its [hours]. */
    fun day(place: FoehnPlace, day: FoehnDayInput, hours: List<FoehnRuleHour>): FoehnDayLevels {
        val towards = hours.associate { it.hour to place.towardsPlace(it.points) }
        val window = day.localDayHours
        val dayHours = hours.filter { it.hour in window }
        val dry = place.dryDay(dayHours)
        val coldAir = place.coldAirDay(dayHours)
        val branch = place.branchOf(day, dry, coldAir)
        val limits = place.limitsOf(branch)
        val signals = towards.mapValues { (_, d) -> d?.let { limits.levelOf(it) } ?: FoehnSignal.NO_DATA }
        val largest = dayHours.mapNotNull { towards[it.hour] }.maxOrNull()
        val missing = window.any { towards[it] == null }
        val level = largest?.let { limits.levelOf(it) } ?: FoehnSignal.NONE
        val daySignal = if (level == FoehnSignal.NONE && missing) FoehnSignal.NO_DATA else level
        val probability = largest?.let { place.probability(it, branch, limits) }
        return FoehnDayLevels(signals, daySignal, probability, place.chartOf(limits), dry, coldAir)
    }

    /** The limits the sheet draws on a day without values: as on a day with dry air and no cold air in the valley. */
    fun chart(place: FoehnPlace, day: FoehnDayInput): FoehnChart {
        val branch = place.branchOf(
            day,
            dry = true.takeIf { place.usesDryAir },
            coldAir = false.takeIf { place.usesColdAir },
        )
        return place.chartOf(place.limitsOf(branch))
    }

    private fun FoehnPlace.chartOf(limits: FoehnLimits) = FoehnChart(
        south = sector.south,
        north = sector.north,
        possibleHpa = limits.possibleHpa,
        likelyHpa = limits.likelyHpa,
        strongHpa = limits.strongHpa,
    )

    /** The limits and numbers that hold on [day] at the place, by its season, dry air and cold air. */
    private fun FoehnPlace.branchOf(day: FoehnDayInput, dry: Boolean?, coldAir: Boolean?): Branch {
        val table = zone.table
        val dryTable = table.dry.takeIf { usesDryAir }
        val coldTables = table.coldAir.takeIf { usesColdAir && coldAir != null }
        val winter = zone.side == RidgeSide.NORTH && day.month in FOEHN_WINTER_MONTHS
        return when {
            winter && coldTables != null ->
                Branch.of(if (coldAir == true) coldTables.winterWithColdAir else coldTables.winterWithoutColdAir)
                    .copy(likelyHpa = null, dangerousHpa = null)
            winter -> Branch(null, null, null, table.winterFoehn::at, table.winterDanger::at)
            coldTables != null ->
                Branch.of(if (coldAir == true) coldTables.withColdAir else coldTables.withoutColdAir)
            dryTable != null && dry == true -> Branch(
                dryTable.likelyHpa,
                dryTable.dangerousHpa,
                dryTable.dangerousFromThreeTenthsHpa,
                dryTable.foehn::at,
                dryTable.danger::at,
            )
            dryTable != null && dry == false ->
                Branch(null, null, null, { dryTable.otherDaysFoehnTenths }, { dryTable.otherDaysDangerTenths })
            else -> Branch(
                table.likelyHpa,
                table.dangerousHpa,
                table.dangerousFromThreeTenthsHpa,
                table.foehn::at,
                table.danger::at,
            )
        }
    }

    private fun FoehnPlace.limitsOf(branch: Branch): FoehnLimits = FoehnLimits(
        zone.table.possibleHpa,
        branch.likelyHpa,
        dangerousLimit(branch.dangerousHpa, branch.dangerousFromThreeTenthsHpa, branch.likelyHpa),
    )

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

    private fun FoehnPlace.probability(largest: Double, branch: Branch, limits: FoehnLimits): FoehnProbability? {
        val level = limits.levelOf(largest)
        if (!zone.hasNumber || level == FoehnSignal.NONE) return null
        val foehn = branch.foehn(largest)
        val danger = branch.danger(largest)
        val foehnCap = if (level < FoehnSignal.LIKELY) FOEHN_MAX_TENTHS_BELOW_LEVEL else FOEHN_MAX_SHOWN_TENTHS
        val dangerCap = if (level < FoehnSignal.STRONG) FOEHN_MAX_TENTHS_BELOW_LEVEL else danger
        return FoehnProbability(
            foehnTenths = min(foehn, foehnCap),
            dangerTenths = min(danger, dangerCap),
            dangerAboutHalf = level == FoehnSignal.STRONG,
        )
    }

    /** The limits and the numbers of one kind of day; a null limit is a level it does not reach. */
    private data class Branch(
        val likelyHpa: Double?,
        val dangerousHpa: Double?,
        val dangerousFromThreeTenthsHpa: Double?,
        val foehn: (Double) -> Int,
        val danger: (Double) -> Int,
    ) {
        companion object {
            fun of(table: FoehnSplitTable) =
                Branch(table.likelyHpa, table.dangerousHpa, null, table.foehn::at, table.danger::at)
        }
    }

    private const val DANGEROUS_FROM_THREE = 3
}

private val FoehnPlace.usesDryAir: Boolean get() = FOEHN_DRY_AIR_STEP && zone.table.dry != null

private val FoehnPlace.usesColdAir: Boolean
    get() = sector.needsTemperature && zone.side == RidgeSide.NORTH && zone.table.coldAir != null

private fun FoehnPlace.towardsPlace(points: FoehnPointValues): Double? {
    val difference = points.pressureDifferenceHpa(sector.south, sector.north)?.takeIf(Double::isFinite)
    return difference?.let { if (zone.side == RidgeSide.NORTH) it else -it }
}

/** The hours whose pressure reaches the lowest limit: the hours the dry-air and cold-air steps look at. */
private fun FoehnPlace.candidateHours(dayHours: List<FoehnRuleHour>): List<FoehnRuleHour> =
    dayHours.filter { hour -> towardsPlace(hour.points)?.let { it >= zone.table.possibleHpa } == true }

/**
 * True when some hour of the day has the pressure for a level and dry air at the southern point, false when the
 * hours with that pressure all have moist air or there are none, null when it does not count or a humidity is
 * missing.
 */
private fun FoehnPlace.dryDay(dayHours: List<FoehnRuleHour>): Boolean? {
    if (!usesDryAir) return null
    val humidities = candidateHours(dayHours).map { it.points.humidityPercent[sector.south.name] }
    return when {
        humidities.any { it != null && it <= FOEHN_DRY_MAX_HUMIDITY_PERCENT } -> true
        humidities.any { it == null } -> null
        else -> false
    }
}

/**
 * Whether the day has cold air in the valley, read as the study reads it, hour by hour between 06 and 18 UTC. An hour
 * with the pressure for a level is "on" when the potential temperature at the pass point is at most
 * [FOEHN_COLD_AIR_MAX_KELVIN] above that at the north point, "off" when it is more; an hour below the lowest limit is
 * "off" as well, and an hour without the pressure or, at that pressure, without the temperatures does not count.
 *
 * False (no cold air) when some hour is on, true when none is. Null, so that the pressure-only tables hold, when the
 * step does not apply or the day has fewer than [FOEHN_COLD_AIR_MIN_HOURS] counted hours or hours with the
 * temperatures. A day without the pressure for a level has no level either way; it counts as without cold air, so that
 * its sheet draws the limits of the season.
 */
private fun FoehnPlace.coldAirDay(dayHours: List<FoehnRuleHour>): Boolean? {
    val pass = sector.pass
    if (!usesColdAir || pass == null) return null
    val excess = dayHours.map { it.points.potentialTemperatureExcessK(pass, sector.north) }
    val flags = dayHours.mapIndexed { index, hour ->
        val towards = towardsPlace(hour.points)
        when {
            towards == null -> null
            towards < zone.table.possibleHpa -> false
            else -> excess[index]?.let { it <= FOEHN_COLD_AIR_MAX_KELVIN }
        }
    }
    val enough = flags.count { it != null } >= FOEHN_COLD_AIR_MIN_HOURS &&
        excess.count { it != null } >= FOEHN_COLD_AIR_MIN_HOURS
    return when {
        !enough -> null
        flags.any { it == true } -> false
        candidateHours(dayHours).isEmpty() -> false
        else -> true
    }
}

/** The tenths of the step that [towardsPlace] hPa reaches, 0 below the first. */
internal fun List<FoehnStep>.at(towardsPlace: Double): Int = lastOrNull { towardsPlace >= it.fromHpa }?.tenths ?: 0

/**
 * The potential temperature at 2 m at [upper] minus that at [lower], K, from their temperatures and heights with the
 * pressure of the standard atmosphere, as the study took it; null when a value or a height is missing.
 */
fun FoehnPointValues.potentialTemperatureExcessK(upper: FoehnPressurePoint, lower: FoehnPressurePoint): Double? {
    val upperTheta = potentialTemperatureAt(upper)
    val lowerTheta = potentialTemperatureAt(lower)
    return if (upperTheta != null && lowerTheta != null) upperTheta - lowerTheta else null
}

private fun FoehnPointValues.potentialTemperatureAt(point: FoehnPressurePoint): Double? {
    val celsius = temperatureC[point.name]?.takeIf(Double::isFinite)
    val elevation = point.elevationM
    if (celsius == null || elevation == null) return null
    val pressure = STANDARD_SEA_LEVEL_HPA * (1.0 - STANDARD_LAPSE_PER_M * elevation).pow(STANDARD_EXPONENT)
    return (celsius + KELVIN_OFFSET) * (REFERENCE_HPA / pressure).pow(POISSON_EXPONENT)
}

private const val STANDARD_SEA_LEVEL_HPA = 1013.25
private const val STANDARD_LAPSE_PER_M = 2.25577e-5
private const val STANDARD_EXPONENT = 5.25588
private const val KELVIN_OFFSET = 273.15
private const val REFERENCE_HPA = 1000.0
private const val POISSON_EXPONENT = 0.2857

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
