package com.cloudbasepredictor.domain.foehn

/**
 * A fixed point whose sea-level pressure, humidity or temperature enter the foehn rule.
 *
 * @property elevationM the height of the point as the study took it from the model's answer, for the potential
 *   temperature; null where the rule needs no temperature there
 */
data class FoehnPressurePoint(val name: String, val coordinate: GeoCoordinate, val elevationM: Double? = null)

/**
 * A stretch of the Alps between two longitudes with its own pair of pressure points. The pressure difference is
 * [south] minus [north]; the answer is the same for every place of the sector, so it is asked for once, always from
 * `icon_seamless`.
 *
 * @property key stable name, used to save the answer
 * @property pass a point on the main ridge whose 2 m temperature against that of [north] tells whether cold air lies
 *   in the valley, for the cold-air step; null in a sector without it
 */
enum class FoehnSector(
    val key: String,
    val westLongitude: Double,
    val eastLongitude: Double,
    val south: FoehnPressurePoint,
    val north: FoehnPressurePoint,
    val pass: FoehnPressurePoint? = null,
) {
    /** Valais to the Grisons, Lugano - Zurich-Kloten. */
    SWISS(
        key = "lugano-zurich",
        westLongitude = 6.8,
        eastLongitude = 9.8,
        south = FoehnPressurePoint("Lugano", GeoCoordinate(latitude = 46.00, longitude = 8.96)),
        north = FoehnPressurePoint("Zurich-Kloten", GeoCoordinate(latitude = 47.48, longitude = 8.54)),
    ),

    /** Tyrol with the Bavarian mountains north of the ridge, and South Tyrol south of it, Bolzano - Innsbruck. */
    TYROL(
        key = "bolzano-innsbruck",
        westLongitude = 9.8,
        eastLongitude = 12.8,
        south = FoehnPressurePoint("Bolzano", GeoCoordinate(latitude = 46.50, longitude = 11.35)),
        north = FoehnPressurePoint("Innsbruck", GeoCoordinate(latitude = 47.26, longitude = 11.39), elevationM = 584.0),
        pass = FoehnPressurePoint("Brenner", GeoCoordinate(latitude = 47.00, longitude = 11.51), elevationM = 1598.0),
    ),
    ;

    /** The fixed points of the request, in its order. */
    val points: List<FoehnPressurePoint> get() = listOfNotNull(south, north, pass?.takeIf { needsTemperature })

    /** The request asks for the relative humidity at the points too, for the dry-air step. */
    val needsHumidity: Boolean get() = FOEHN_DRY_AIR_STEP

    /** The request asks for the 2 m temperature at the points too, for the cold-air step. */
    val needsTemperature: Boolean get() = FOEHN_COLD_AIR_STEP && pass != null
}

/**
 * The band of distance from the main ridge, with its limits and probability tables in [table]. North of the ridge
 * the rule looks for south foehn, south of it for north foehn. The north zones are the same in both sectors.
 *
 * @property hasNumber false where the data are too thin for a probability: only the level is shown
 */
enum class FoehnZone(val side: RidgeSide, val hasNumber: Boolean = true) {
    /** North of the ridge, under 15 km. */
    NORTH_RIDGE(RidgeSide.NORTH),

    /** North of the ridge, 15 km to under 65 km. */
    NORTH_VALLEY(RidgeSide.NORTH),

    /** North of the ridge, beyond 65 km: the Bavarian mountains and the Saentis. Four stations, no number. */
    NORTH_FAR(RidgeSide.NORTH, hasNumber = false),

    /** The west of the Swiss sector north of the ridge, [FoehnRegion.westernException], at any distance. No number. */
    NORTH_WEST(RidgeSide.NORTH, hasNumber = false),

    /** Swiss sector, south of the ridge, under 15 km. */
    SWISS_SOUTH_RIDGE(RidgeSide.SOUTH),

    /** Swiss sector, south of the ridge, 15 to 50 km. */
    SWISS_SOUTH_VALLEY(RidgeSide.SOUTH),

    /** Swiss sector, south of the ridge, beyond 50 km. */
    SWISS_SOUTH_FAR(RidgeSide.SOUTH),

    /** Tyrol sector, south of the ridge, under 15 km. */
    TYROL_SOUTH_RIDGE(RidgeSide.SOUTH),

    /** Tyrol sector, south of the ridge, 15 to 40 km, and the Puster valley at any distance. */
    TYROL_SOUTH_VALLEY(RidgeSide.SOUTH),

    /** Tyrol sector, south of the ridge, beyond 40 km. */
    TYROL_SOUTH_FAR(RidgeSide.SOUTH),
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
    /** The levels and numbers of a day at this place, see [FoehnRule.day]. */
    fun day(day: FoehnDayInput, hours: List<FoehnRuleHour>): FoehnDayLevels = FoehnRule.day(this, day, hours)

    /** Whether the day has levels at this place. */
    fun hasLevels(day: FoehnDayInput): Boolean = FoehnRule.hasLevels(day)

    /** The curve and the limits of the sheet on a day without values. */
    fun chart(day: FoehnDayInput): FoehnChart = FoehnRule.chart(this, day)
}

/**
 * Where the app shows foehn. Outside this region nothing about foehn is asked for or shown.
 *
 * - Between [FoehnSector.SWISS] west and [FoehnSector.TYROL] east, within [MAX_DISTANCE_KM] of the main ridge, on
 *   both sides.
 * - West of [CHAMONIX_CUT_LONGITUDE] only north of [CHAMONIX_CUT_LATITUDE]: the rule does not work around Mont Blanc.
 */
object FoehnRegion {
    /** Holds the Bavarian mountains and the Saentis, and leaves Munich, Kempten and Zurich out. */
    const val MAX_DISTANCE_KM = 85.0

    /** The zone next to the ridge, on both sides and in both sectors. */
    const val RIDGE_LIMIT_KM = 15.0
    const val NORTH_NEAR_LIMIT_KM = 65.0
    const val SOUTH_MIDDLE_LIMIT_KM = 50.0
    const val TYROL_SOUTH_MIDDLE_LIMIT_KM = 40.0

    /**
     * The floor of the Italian Puster valley, from Mühlbach to the Austrian border at Winnebach; beyond 15 km it takes
     * [FoehnZone.TYROL_SOUTH_VALLEY], whose stations it shares. Brixen at 11.657 E lies just west of it, the Ahrn
     * valley north of Sand in Taufers north of it. East Tyrol and Lienz are outside and take the zones by distance.
     */
    val PUSTER_VALLEY = CoordinateBox(south = 46.70, north = 46.86, west = 11.66, east = 12.37)

    const val CHAMONIX_CUT_LONGITUDE = 7.0
    const val CHAMONIX_CUT_LATITUDE = 46.15

    /**
     * The west of the Swiss sector, where foehn rarely reaches the valleys: north of the ridge it takes
     * [FoehnZone.NORTH_WEST] at any distance. Two boxes:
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

    internal fun tyrolZoneOf(ridge: RidgePosition, inPusterValley: Boolean): FoehnZone = when {
        ridge.side == RidgeSide.NORTH -> northZoneOf(ridge, inException = false)
        ridge.distanceKm < RIDGE_LIMIT_KM -> FoehnZone.TYROL_SOUTH_RIDGE
        inPusterValley || ridge.distanceKm < TYROL_SOUTH_MIDDLE_LIMIT_KM -> FoehnZone.TYROL_SOUTH_VALLEY
        else -> FoehnZone.TYROL_SOUTH_FAR
    }

    internal fun zoneOf(ridge: RidgePosition, inException: Boolean): FoehnZone = when {
        ridge.side == RidgeSide.NORTH -> northZoneOf(ridge, inException)
        ridge.distanceKm < RIDGE_LIMIT_KM -> FoehnZone.SWISS_SOUTH_RIDGE
        ridge.distanceKm < SOUTH_MIDDLE_LIMIT_KM -> FoehnZone.SWISS_SOUTH_VALLEY
        else -> FoehnZone.SWISS_SOUTH_FAR
    }

    private fun northZoneOf(ridge: RidgePosition, inException: Boolean): FoehnZone = when {
        inException -> FoehnZone.NORTH_WEST
        ridge.distanceKm < RIDGE_LIMIT_KM -> FoehnZone.NORTH_RIDGE
        ridge.distanceKm < NORTH_NEAR_LIMIT_KM -> FoehnZone.NORTH_VALLEY
        else -> FoehnZone.NORTH_FAR
    }
}

/** A box between two latitudes and two longitudes, degrees; the south and west edges belong to it. */
data class CoordinateBox(val south: Double, val north: Double, val west: Double, val east: Double) {
    fun contains(latitude: Double, longitude: Double): Boolean =
        latitude >= south && latitude < north && longitude >= west && longitude < east
}
