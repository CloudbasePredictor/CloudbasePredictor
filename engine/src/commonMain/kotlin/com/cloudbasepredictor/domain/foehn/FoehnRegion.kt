package com.cloudbasepredictor.domain.foehn

/** A fixed point whose sea-level pressure, and for some rules temperature, enters the foehn rule. */
data class FoehnPressurePoint(val name: String, val coordinate: GeoCoordinate)

/**
 * A stretch of the Alps between two longitudes with its own pair of pressure points. The pressure difference is
 * [south] minus [north]; the answer is the same for every place of the sector, so it is asked for once.
 *
 * @property key stable name, used to save the answer
 * @property shownSides the sides of the main ridge that get levels
 * @property rule turns the hours into signals for the places of the sector
 * @property otherPoints fixed points beyond the pair that the [rule] needs, asked for in the same request
 * @property needsTemperature the request asks for the 2 m temperature at the points too
 */
enum class FoehnSector(
    val key: String,
    val westLongitude: Double,
    val eastLongitude: Double,
    val south: FoehnPressurePoint,
    val north: FoehnPressurePoint,
    val shownSides: Set<RidgeSide>,
    val rule: FoehnRule = PressureDifferenceFoehnRule,
    val otherPoints: List<FoehnPressurePoint> = emptyList(),
    val needsTemperature: Boolean = false,
) {
    /** Valais to the Grisons, Lugano - Zurich-Kloten, both sides of the ridge. */
    SWISS(
        key = "lugano-zurich",
        westLongitude = 6.8,
        eastLongitude = 9.8,
        south = FoehnPressurePoint("Lugano", GeoCoordinate(latitude = 46.00, longitude = 8.96)),
        north = FoehnPressurePoint("Zurich-Kloten", GeoCoordinate(latitude = 47.48, longitude = 8.54)),
        shownSides = setOf(RidgeSide.NORTH, RidgeSide.SOUTH),
    ),

    /**
     * Tyrol with the Bavarian mountains north of the ridge, and South Tyrol south of it, by [TyrolFoehnRule]:
     * Bolzano - Innsbruck, with Landeck, Merano, Brenner and Patscherkofel and the temperatures of the points.
     */
    TYROL(
        key = "bolzano-innsbruck",
        westLongitude = 9.8,
        eastLongitude = 12.8,
        south = TyrolFoehnPoints.BOLZANO,
        north = TyrolFoehnPoints.INNSBRUCK,
        shownSides = setOf(RidgeSide.NORTH, RidgeSide.SOUTH),
        rule = TyrolFoehnRule,
        otherPoints = listOf(
            TyrolFoehnPoints.BRENNER,
            TyrolFoehnPoints.PATSCHERKOFEL,
            TyrolFoehnPoints.LANDECK,
            TyrolFoehnPoints.MERANO,
        ),
        needsTemperature = true,
    ),
    ;

    /** All fixed points of the request, in its order: [south], [north], then [otherPoints]. */
    val points: List<FoehnPressurePoint> get() = listOf(south, north) + otherPoints
}

/**
 * The band of distance from the main ridge that decides the limits. North of the ridge the rule looks for south
 * foehn, south of it for north foehn. The zones named TYROL_ have no [limits]: [TyrolFoehnRule] keeps its own.
 */
enum class FoehnZone(val side: RidgeSide, val limits: FoehnLimits?) {
    /** North of the ridge, up to 65 km. */
    NORTH_NEAR(
        RidgeSide.NORTH,
        FoehnLimits(possibleHpa = null, likelyHpa = 2.0, likelyWinterHpa = 2.0, strongHpa = 6.0),
    ),

    /** North of the ridge, beyond 65 km, and the west of the Swiss sector at any distance. */
    NORTH_FAR(
        RidgeSide.NORTH,
        FoehnLimits(possibleHpa = 2.0, likelyHpa = 4.0, likelyWinterHpa = 4.0, strongHpa = 8.0),
    ),

    /** South of the ridge, up to 15 km. */
    SOUTH_NEAR(
        RidgeSide.SOUTH,
        FoehnLimits(possibleHpa = 2.0, likelyHpa = 3.0, likelyWinterHpa = 3.5, strongHpa = 6.0),
    ),

    /** South of the ridge, 15 to 50 km. */
    SOUTH_MIDDLE(
        RidgeSide.SOUTH,
        FoehnLimits(possibleHpa = 3.0, likelyHpa = 4.0, likelyWinterHpa = 7.0, strongHpa = 10.0),
    ),

    /** South of the ridge, beyond 50 km. */
    SOUTH_FAR(
        RidgeSide.SOUTH,
        FoehnLimits(possibleHpa = 4.0, likelyHpa = 5.0, likelyWinterHpa = 6.0, strongHpa = 12.0),
    ),

    /** Tyrol, north of the ridge, up to 15 km. */
    TYROL_NORTH_RIDGE(RidgeSide.NORTH, limits = null),

    /** Tyrol, north of the ridge, 15 to 65 km. Beyond 65 km Tyrol takes [NORTH_FAR]. */
    TYROL_NORTH_VALLEY(RidgeSide.NORTH, limits = null),

    /** South of the ridge in the Tyrol sector, up to 15 km. */
    TYROL_SOUTH_RIDGE(RidgeSide.SOUTH, limits = null),

    /** South of the ridge in the Tyrol sector, 15 to 40 km. */
    TYROL_SOUTH_VALLEY(RidgeSide.SOUTH, limits = null),

    /** South of the ridge in the Tyrol sector, beyond 40 km. */
    TYROL_SOUTH_FAR(RidgeSide.SOUTH, limits = null),

    /** The Puster valley, [FoehnRegion.PUSTER_VALLEY], at any distance. */
    TYROL_PUSTER(RidgeSide.SOUTH, limits = null),
}

/**
 * A place for which the app shows foehn: its sector, where it lies from the ridge and the zone of its limits.
 *
 * @property inWesternException the place lies in the west of the Swiss sector, see [FoehnRegion.westernException]
 */
data class FoehnPlace(
    val sector: FoehnSector,
    val ridge: RidgePosition,
    val zone: FoehnZone,
    val inWesternException: Boolean,
) {
    /** The signal of one hour at this place, by the rule of its sector. */
    fun signal(hour: FoehnHourInput): FoehnSignal = sector.rule.signal(this, hour)

    /** Whether the day has levels at this place, by the rule of its sector. */
    fun hasLevels(day: FoehnDayInput): Boolean = sector.rule.hasLevels(this, day)

    /** The curve and the limits of the sheet on a day, by the rule of its sector. */
    fun chart(day: FoehnDayInput): FoehnChart = sector.rule.chart(this, day)
}

/**
 * Where the app shows foehn. Outside this region nothing about foehn is asked for or shown.
 *
 * - Between [FoehnSector.SWISS] west and [FoehnSector.TYROL] east, within [MAX_DISTANCE_KM] of the main ridge, on
 *   the [FoehnSector.shownSides] of the sector.
 * - West of [CHAMONIX_CUT_LONGITUDE] only north of [CHAMONIX_CUT_LATITUDE]: the rule does not work around Mont Blanc.
 */
object FoehnRegion {
    /** Holds the Bavarian mountains and the Saentis, and leaves Munich, Kempten and Zurich out. */
    const val MAX_DISTANCE_KM = 85.0

    const val NORTH_NEAR_LIMIT_KM = 65.0
    const val SOUTH_NEAR_LIMIT_KM = 15.0
    const val SOUTH_MIDDLE_LIMIT_KM = 50.0

    /** Tyrol: the zone next to the ridge on both sides, and the end of the middle zone south of it. */
    const val TYROL_RIDGE_LIMIT_KM = 15.0
    const val TYROL_SOUTH_MIDDLE_LIMIT_KM = 40.0

    /**
     * The floor of the Italian Puster valley, from Mühlbach to the Austrian border at Winnebach; it takes
     * [FoehnZone.TYROL_PUSTER]. Brixen at 11.657 E lies just west of it, the Ahrn valley north of Sand in Taufers
     * north of it. East Tyrol and Lienz are outside and take the zones by distance.
     */
    val PUSTER_VALLEY = CoordinateBox(south = 46.70, north = 46.86, west = 11.66, east = 12.37)

    const val CHAMONIX_CUT_LONGITUDE = 7.0
    const val CHAMONIX_CUT_LATITUDE = 46.15

    /**
     * The west of the Swiss sector, where foehn rarely reaches the valleys: north of the ridge it takes the limits of
     * [FoehnZone.NORTH_FAR] at any distance. Two boxes:
     * - Lower Valais from Sion down and the Chablais: west of 7.42 E, south of 46.45 N. Sion lies inside, Crans-Montana
     *   on the slope above it and Visp outside.
     * - The lowland valleys of the Bernese Oberland, the lakes of Thun and Brienz: west of 8.10 E, north of 46.65 N.
     *   Interlaken lies inside, Adelboden, Lauterbrunnen, Grindelwald and Meiringen outside.
     */
    val westernException: List<CoordinateBox> = listOf(
        CoordinateBox(south = 45.0, north = 46.45, west = 6.8, east = 7.42),
        CoordinateBox(south = 46.65, north = 47.5, west = 6.8, east = 8.10),
    )

    /** The place as the rule sees it, or null outside the region. */
    fun locate(latitude: Double, longitude: Double): FoehnPlace? {
        val sector = FoehnSector.entries.firstOrNull { longitude >= it.westLongitude && longitude < it.eastLongitude }
            ?: FoehnSector.TYROL.takeIf { longitude == it.eastLongitude }
        val ridge = AlpineMainRidge.position(latitude, longitude)
        val outside = sector == null ||
            ridge.distanceKm > MAX_DISTANCE_KM ||
            ridge.side !in sector.shownSides ||
            (longitude < CHAMONIX_CUT_LONGITUDE && latitude <= CHAMONIX_CUT_LATITUDE)
        if (outside) return null
        val inException = sector == FoehnSector.SWISS &&
            ridge.side == RidgeSide.NORTH &&
            westernException.any { it.contains(latitude, longitude) }
        val zone = if (sector == FoehnSector.TYROL) {
            tyrolZoneOf(ridge, inPusterValley = PUSTER_VALLEY.contains(latitude, longitude))
        } else {
            zoneOf(ridge, inException)
        }
        return FoehnPlace(requireNotNull(sector), ridge, zone, inException)
    }

    internal fun tyrolZoneOf(ridge: RidgePosition, inPusterValley: Boolean): FoehnZone = when (ridge.side) {
        RidgeSide.NORTH -> when {
            ridge.distanceKm <= TYROL_RIDGE_LIMIT_KM -> FoehnZone.TYROL_NORTH_RIDGE
            ridge.distanceKm <= NORTH_NEAR_LIMIT_KM -> FoehnZone.TYROL_NORTH_VALLEY
            else -> FoehnZone.NORTH_FAR
        }
        RidgeSide.SOUTH -> when {
            ridge.distanceKm <= TYROL_RIDGE_LIMIT_KM -> FoehnZone.TYROL_SOUTH_RIDGE
            inPusterValley -> FoehnZone.TYROL_PUSTER
            ridge.distanceKm <= TYROL_SOUTH_MIDDLE_LIMIT_KM -> FoehnZone.TYROL_SOUTH_VALLEY
            else -> FoehnZone.TYROL_SOUTH_FAR
        }
    }

    internal fun zoneOf(ridge: RidgePosition, inException: Boolean): FoehnZone = when (ridge.side) {
        RidgeSide.NORTH ->
            if (inException || ridge.distanceKm > NORTH_NEAR_LIMIT_KM) FoehnZone.NORTH_FAR else FoehnZone.NORTH_NEAR
        RidgeSide.SOUTH -> when {
            ridge.distanceKm <= SOUTH_NEAR_LIMIT_KM -> FoehnZone.SOUTH_NEAR
            ridge.distanceKm <= SOUTH_MIDDLE_LIMIT_KM -> FoehnZone.SOUTH_MIDDLE
            else -> FoehnZone.SOUTH_FAR
        }
    }
}

/** A box between two latitudes and two longitudes, degrees; the south and west edges belong to it. */
data class CoordinateBox(val south: Double, val north: Double, val west: Double, val east: Double) {
    fun contains(latitude: Double, longitude: Double): Boolean =
        latitude >= south && latitude < north && longitude >= west && longitude < east
}
