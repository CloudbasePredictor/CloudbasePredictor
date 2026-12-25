package com.cloudbasepredictor.domain.foehn

/** What the app shows for one hour. [NO_DATA] when a value the rule needs is missing. */
enum class FoehnSignal { NONE, POSSIBLE, LIKELY, STRONG, NO_DATA }

/**
 * Limits on the size of the pressure difference, hPa, from which a level holds. A null [possibleHpa] means the zone
 * has no step "possible". [likelyWinterHpa] replaces [likelyHpa] from November to February.
 */
data class FoehnLimits(
    val possibleHpa: Double?,
    val likelyHpa: Double,
    val likelyWinterHpa: Double,
    val strongHpa: Double,
)

/**
 * What the rule knows about one hour.
 *
 * @property pressureDifferenceHpa sea-level pressure at [FoehnSector.south] minus [FoehnSector.north], hPa
 * @property month month of the hour at the place, 1 to 12
 * @property dayIndex 0 for today, 1 for tomorrow and so on
 */
data class FoehnHourInput(
    val pressureDifferenceHpa: Double?,
    val month: Int,
    val dayIndex: Int,
)

/**
 * A foehn rule turns the inputs of one hour into a signal for a place. More terms than the pressure difference,
 * such as temperatures at fixed points or gust and humidity at the place, come in as further fields of
 * [FoehnHourInput] and as rules of their own.
 */
fun interface FoehnRule {
    fun signal(place: FoehnPlace, hour: FoehnHourInput): FoehnSignal
}

/** The days with levels: today and the next 4. Later days found too few foehn days. */
const val FOEHN_FORECAST_DAYS = 5

/**
 * The calibrated rule: the pressure difference across the ridge against the limits of the zone of the place.
 * North of the ridge a positive difference means south foehn; south of it a negative one means north foehn.
 */
object PressureDifferenceFoehnRule : FoehnRule {
    override fun signal(place: FoehnPlace, hour: FoehnHourInput): FoehnSignal {
        val difference = hour.pressureDifferenceHpa?.takeIf(Double::isFinite) ?: return FoehnSignal.NO_DATA
        val towardsPlace = if (place.zone.side == RidgeSide.NORTH) difference else -difference
        val limits = place.zone.limits
        val likely = if (hour.month in WINTER_MONTHS) limits.likelyWinterHpa else limits.likelyHpa
        val possible = limits.possibleHpa
        return when {
            towardsPlace >= limits.strongHpa -> FoehnSignal.STRONG
            towardsPlace >= likely -> FoehnSignal.LIKELY
            possible != null && towardsPlace >= possible -> FoehnSignal.POSSIBLE
            else -> FoehnSignal.NONE
        }
    }

    /** November to February. */
    val WINTER_MONTHS: Set<Int> = setOf(11, 12, 1, 2)
}
