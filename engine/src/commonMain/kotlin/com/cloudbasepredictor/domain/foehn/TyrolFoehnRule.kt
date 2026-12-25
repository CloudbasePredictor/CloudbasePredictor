package com.cloudbasepredictor.domain.foehn

/** The fixed points of [FoehnSector.TYROL]. */
object TyrolFoehnPoints {
    val BOLZANO = FoehnPressurePoint("Bolzano", GeoCoordinate(latitude = 46.50, longitude = 11.35))
    val INNSBRUCK = FoehnPressurePoint("Innsbruck", GeoCoordinate(latitude = 47.26, longitude = 11.39))
    val BRENNER = FoehnPressurePoint("Brenner", GeoCoordinate(latitude = 47.00, longitude = 11.51))
    val PATSCHERKOFEL = FoehnPressurePoint("Patscherkofel", GeoCoordinate(latitude = 47.21, longitude = 11.46))
    val LANDECK = FoehnPressurePoint("Landeck", GeoCoordinate(latitude = 47.14, longitude = 10.57))
    val MERANO = FoehnPressurePoint("Merano", GeoCoordinate(latitude = 46.67, longitude = 11.16))
}

/**
 * The rules of Tyrol, calibrated on 2024 to 2026 and scored on 2022-11-13 to 2023-12-31. All terms hold at the same
 * hour. A pressure difference that is there with a further term missing gives the level the pressure alone proves;
 * [FoehnSignal.NO_DATA] only when the missing term decides between no foehn and a level.
 *
 * North of the ridge, south foehn by D = Bolzano - Innsbruck, in two steps: "possible" from D alone, "likely" only
 * when the cold air in the valley does not stand against it; every hour the first version showed keeps a level.
 * - 0 to 15 km: possible from 2 hPa, likely from 1 hPa with a gust of at least 20 km/h at the place.
 * - 15 to 65 km: possible from 2 hPa, likely from 2 hPa with theta(Brenner) - theta(Innsbruck) at most 3 K.
 * - Strong from 6 hPa as in the first version; beyond 65 km the first version's limits, [FoehnZone.NORTH_FAR].
 *
 * South of the ridge, north foehn, one step "likely", and "strong" from [SOUTH_STRONG_HPA] of the same pair:
 * - Valley, 0 to 15 km, October to March: Landeck - Merano at least 2.5 hPa and humidity at most 70 %.
 * - Valley, 15 to 40 km: Innsbruck - Bolzano at least 3.5 hPa with a gust of at least 15 km/h today and tomorrow;
 *   on the later days at least 3.5, November to February 4.5.
 * - Valley, beyond 40 km: Innsbruck - Bolzano at least 4 hPa with theta(Patscherkofel) - theta(Bolzano) at most
 *   1 K today and tomorrow; at least 4.5 on the later days.
 * - Puster valley: Innsbruck - Bolzano at least 3.5, November to February 4.5.
 * - From [LAUNCH_HEIGHT_MIN_M] up: a gust of at least 35 km/h (0 to 15 km) or 40 km/h (farther) with the model's
 *   10 m wind from 270 to 90 degrees; today and tomorrow only.
 * - Within 15 km of the ridge no level from April to September: no station gives truth there.
 * - Without the height of the place the rule cannot choose between a valley and a launch: [FoehnSignal.NO_DATA].
 */
object TyrolFoehnRule : FoehnRule {
    /**
     * Above this height the south side takes the rule of launches instead of the valleys, whatever the ground; also
     * for the few valley floors above it, which have no measurements. Open point, see the task.
     */
    const val LAUNCH_HEIGHT_MIN_M = 1_550.0

    /**
     * "Strong" north foehn south of the ridge: the likely rule holds and the pair of the place shows at least this
     * much. Not scored; about 4 % of the days of 2025 (7 % in winter) for Innsbruck - Bolzano. Open point.
     */
    const val SOUTH_STRONG_HPA = 8.0

    /** Within 15 km south of the ridge only these months have levels. */
    val SOUTH_RIDGE_MONTHS: Set<Int> = setOf(10, 11, 12, 1, 2, 3)

    private const val NORTH_POSSIBLE_HPA = 2.0
    private const val NORTH_STRONG_HPA = 6.0
    private const val NORTH_RIDGE_LIKELY_HPA = 1.0
    private const val NORTH_RIDGE_LIKELY_GUST_KMH = 20.0
    private const val NORTH_VALLEY_LIKELY_HPA = 2.0
    private const val NORTH_VALLEY_MAX_THETA_K = 3.0

    private const val SOUTH_RIDGE_LIKELY_HPA = 2.5
    private const val SOUTH_RIDGE_MAX_HUMIDITY_PERCENT = 70.0
    private const val SOUTH_VALLEY_LIKELY_HPA = 3.5
    private const val SOUTH_VALLEY_LATER_WINTER_HPA = 4.5
    private const val SOUTH_VALLEY_MIN_GUST_KMH = 15.0
    private const val SOUTH_FAR_LIKELY_HPA = 4.0
    private const val SOUTH_FAR_LATER_HPA = 4.5
    private const val SOUTH_FAR_MAX_THETA_K = 1.0
    private const val PUSTER_LIKELY_HPA = 3.5
    private const val PUSTER_WINTER_HPA = 4.5
    private const val LAUNCH_RIDGE_GUST_KMH = 35.0
    private const val LAUNCH_GUST_KMH = 40.0
    private const val LAUNCH_WIND_FROM_DEG = 270.0
    private const val LAUNCH_WIND_TO_DEG = 90.0

    /** Today and tomorrow; the later days have rules of their own, at launch height none. */
    private const val NEAR_DAYS = 2

    override fun hasLevels(place: FoehnPlace, day: FoehnDayInput): Boolean = when {
        day.dayIndex >= FOEHN_FORECAST_DAYS -> false
        place.zone == FoehnZone.TYROL_SOUTH_RIDGE && day.month !in SOUTH_RIDGE_MONTHS -> false
        place.zone.side == RidgeSide.SOUTH && day.atLaunchHeight -> day.dayIndex < NEAR_DAYS
        else -> true
    }

    override fun signal(place: FoehnPlace, hour: FoehnHourInput): FoehnSignal = when (place.zone) {
        FoehnZone.TYROL_NORTH_RIDGE, FoehnZone.TYROL_NORTH_VALLEY -> north(place.zone, hour)
        FoehnZone.NORTH_FAR -> PressureDifferenceFoehnRule.signal(place, hour)
        else -> when {
            hour.placeElevationM == null -> FoehnSignal.NO_DATA
            hour.day.atLaunchHeight -> launch(place.zone, hour)
            else -> southValley(place.zone, hour)
        }
    }

    override fun chart(place: FoehnPlace, day: FoehnDayInput): FoehnChart {
        val zone = place.zone
        return when {
            zone == FoehnZone.NORTH_FAR -> PressureDifferenceFoehnRule.chart(place, day)
            zone.side == RidgeSide.NORTH -> FoehnChart(
                south = TyrolFoehnPoints.BOLZANO,
                north = TyrolFoehnPoints.INNSBRUCK,
                possibleHpa = NORTH_POSSIBLE_HPA,
                // "Likely" needs a term at the place as well, so the sheet draws no band for it.
                likelyHpa = null,
                strongHpa = NORTH_STRONG_HPA,
            )
            day.atLaunchHeight -> FoehnChart(
                south = TyrolFoehnPoints.BOLZANO,
                north = TyrolFoehnPoints.INNSBRUCK,
                possibleHpa = null,
                likelyHpa = null,
                strongHpa = SOUTH_STRONG_HPA,
            )
            else -> {
                val (south, north) = southPair(zone)
                FoehnChart(south, north, null, southLikelyHpa(zone, day), SOUTH_STRONG_HPA)
            }
        }
    }

    /** Whether a place of [elevationM] south of the ridge takes the launch rule; false without a height. */
    fun isLaunchHeight(elevationM: Double?): Boolean = elevationM?.let { it >= LAUNCH_HEIGHT_MIN_M } == true

    private val FoehnDayInput.atLaunchHeight: Boolean
        get() = isLaunchHeight(placeElevationM)

    private fun north(zone: FoehnZone, hour: FoehnHourInput): FoehnSignal {
        val d = hour.pressureDifferenceHpa?.takeIf(Double::isFinite) ?: return FoehnSignal.NO_DATA
        val pressureAlone = if (d >= NORTH_POSSIBLE_HPA) FoehnSignal.POSSIBLE else FoehnSignal.NONE
        return when {
            d >= NORTH_STRONG_HPA -> FoehnSignal.STRONG
            else -> when (northLikely(zone, d, hour)) {
                true -> FoehnSignal.LIKELY
                false -> pressureAlone
                null -> if (pressureAlone == FoehnSignal.NONE) FoehnSignal.NO_DATA else pressureAlone
            }
        }
    }

    /** Whether "likely" holds north of the ridge, null when the term at the place or the points is missing. */
    private fun northLikely(zone: FoehnZone, d: Double, hour: FoehnHourInput): Boolean? = when {
        zone == FoehnZone.TYROL_NORTH_RIDGE && d < NORTH_RIDGE_LIKELY_HPA -> false
        zone == FoehnZone.TYROL_NORTH_RIDGE -> hour.placeHour?.gustKmh?.let { it >= NORTH_RIDGE_LIKELY_GUST_KMH }
        d < NORTH_VALLEY_LIKELY_HPA -> false
        else -> hour.points.potentialTemperatureDifferenceK(TyrolFoehnPoints.BRENNER, TyrolFoehnPoints.INNSBRUCK)
            ?.let { it <= NORTH_VALLEY_MAX_THETA_K }
    }

    private fun southValley(zone: FoehnZone, hour: FoehnHourInput): FoehnSignal {
        val (south, north) = southPair(zone)
        val towardsPlace = hour.points.pressureDifferenceHpa(north, south)?.takeIf(Double::isFinite)
        return when {
            towardsPlace == null -> FoehnSignal.NO_DATA
            towardsPlace < southLikelyHpa(zone, hour.day) -> FoehnSignal.NONE
            else -> when (southOtherTerm(zone, hour)) {
                null -> FoehnSignal.NO_DATA
                false -> FoehnSignal.NONE
                true -> if (towardsPlace >= SOUTH_STRONG_HPA) FoehnSignal.STRONG else FoehnSignal.LIKELY
            }
        }
    }

    /** The term beside the pressure in a valley zone south of the ridge; null when it is missing. */
    private fun southOtherTerm(zone: FoehnZone, hour: FoehnHourInput): Boolean? {
        val nearDay = hour.dayIndex < NEAR_DAYS
        return when {
            zone == FoehnZone.TYROL_SOUTH_RIDGE ->
                hour.placeHour?.relativeHumidityPercent?.let { it <= SOUTH_RIDGE_MAX_HUMIDITY_PERCENT }
            zone == FoehnZone.TYROL_SOUTH_VALLEY && nearDay ->
                hour.placeHour?.gustKmh?.let { it >= SOUTH_VALLEY_MIN_GUST_KMH }
            zone == FoehnZone.TYROL_SOUTH_FAR && nearDay ->
                hour.points.potentialTemperatureDifferenceK(TyrolFoehnPoints.PATSCHERKOFEL, TyrolFoehnPoints.BOLZANO)
                    ?.let { it <= SOUTH_FAR_MAX_THETA_K }
            else -> true
        }
    }

    private fun launch(zone: FoehnZone, hour: FoehnHourInput): FoehnSignal {
        val gustLimit = if (zone == FoehnZone.TYROL_SOUTH_RIDGE) LAUNCH_RIDGE_GUST_KMH else LAUNCH_GUST_KMH
        val gust = hour.placeHour?.gustKmh
        val direction = hour.placeHour?.windDirectionDeg
        val acrossRidge = hour.pressureDifferenceHpa?.let { -it }
        return when {
            gust == null -> FoehnSignal.NO_DATA
            gust < gustLimit -> FoehnSignal.NONE
            direction == null -> FoehnSignal.NO_DATA
            direction < LAUNCH_WIND_FROM_DEG && direction > LAUNCH_WIND_TO_DEG -> FoehnSignal.NONE
            acrossRidge != null && acrossRidge >= SOUTH_STRONG_HPA -> FoehnSignal.STRONG
            else -> FoehnSignal.LIKELY
        }
    }

    /** The pair of a valley zone south of the ridge, south point first. */
    private fun southPair(zone: FoehnZone): Pair<FoehnPressurePoint, FoehnPressurePoint> =
        if (zone == FoehnZone.TYROL_SOUTH_RIDGE) {
            TyrolFoehnPoints.MERANO to TyrolFoehnPoints.LANDECK
        } else {
            TyrolFoehnPoints.BOLZANO to TyrolFoehnPoints.INNSBRUCK
        }

    /** The pressure limit of "likely" in a valley zone south of the ridge, hPa towards the place. */
    private fun southLikelyHpa(zone: FoehnZone, day: FoehnDayInput): Double {
        val winter = day.month in FOEHN_WINTER_MONTHS
        val nearDay = day.dayIndex < NEAR_DAYS
        return when (zone) {
            FoehnZone.TYROL_SOUTH_RIDGE -> SOUTH_RIDGE_LIKELY_HPA
            FoehnZone.TYROL_SOUTH_VALLEY ->
                if (!nearDay && winter) SOUTH_VALLEY_LATER_WINTER_HPA else SOUTH_VALLEY_LIKELY_HPA
            FoehnZone.TYROL_SOUTH_FAR -> if (nearDay) SOUTH_FAR_LIKELY_HPA else SOUTH_FAR_LATER_HPA
            FoehnZone.TYROL_PUSTER -> if (winter) PUSTER_WINTER_HPA else PUSTER_LIKELY_HPA
            else -> error("$zone is not a valley zone south of the ridge in Tyrol")
        }
    }
}
