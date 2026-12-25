package com.cloudbasepredictor.domain.forecast

/**
 * How a place lies in the terrain around it. On flat land both numbers are near 0 and change nothing.
 *
 * @property valleyDepthM how far the slopes around rise above the place, metres
 * @property crestHeightM how far the place stands above the terrain within 5 km, metres; negative in a valley
 */
data class ThermalTerrain(val valleyDepthM: Float, val crestHeightM: Float) {
    /** 0 where the place is no valley floor, 1 at the floor of a deep valley. */
    val valleyWeight: Float = share(valleyDepthM, VALLEY_START_M, VALLEY_FULL_M)

    /** 0 where the place is no crest, 1 on a crest well above its surroundings. */
    val crestWeight: Float = share(crestHeightM, CREST_START_M, CREST_FULL_M)

    /**
     * Depth of the air a thermal mixes, metres, when its top is [topAglM] above the place. On a crest it counts from
     * the terrain around, because the air that feeds the thermal comes from there.
     */
    fun thermalDepthM(topAglM: Float): Float =
        if (topAglM > 0f && crestWeight > 0f) topAglM + crestHeightM else topAglM

    companion object {
        /** The place itself, then 8 directions at 2 km, 8 at 5 km and 8 at 10 km. */
        const val HEIGHT_COUNT = 25

        /**
         * [pointHeightM] is the height the forecast is computed for. [heightsM] holds the terrain heights in the
         * order of [HEIGHT_COUNT]; null when some are missing.
         */
        fun fromHeights(pointHeightM: Float, heightsM: List<Float>): ThermalTerrain? {
            if (heightsM.size != HEIGHT_COUNT) return null
            val around = heightsM.drop(1)
            return ThermalTerrain(
                valleyDepthM = (percentile(around, SLOPE_HEIGHT_PERCENTILE) - pointHeightM).coerceAtLeast(0f),
                crestHeightM = pointHeightM - around.take(HEIGHTS_WITHIN_5_KM).average().toFloat(),
            )
        }

        private fun share(value: Float, start: Float, full: Float): Float =
            ((value - start) / (full - start)).coerceIn(0f, 1f)

        private fun percentile(values: List<Float>, share: Float): Float {
            val sorted = values.sorted()
            val position = sorted.lastIndex * share
            val lower = position.toInt()
            val upper = minOf(lower + 1, sorted.lastIndex)
            return sorted[lower] + (sorted[upper] - sorted[lower]) * (position - lower)
        }

        private const val HEIGHTS_WITHIN_5_KM = 16

        /** The slopes around count as high as this share of the surrounding heights, to leave single peaks out. */
        private const val SLOPE_HEIGHT_PERCENTILE = 0.9f

        /** Valley depth where a place starts to count as a valley floor and where it counts fully, metres. */
        private const val VALLEY_START_M = 500f
        private const val VALLEY_FULL_M = 800f

        /** Crest height where a place starts to count as a crest and where it counts fully, metres. */
        private const val CREST_START_M = 150f
        private const val CREST_FULL_M = 450f
    }
}
