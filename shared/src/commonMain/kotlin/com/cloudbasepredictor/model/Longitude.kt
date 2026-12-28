package com.cloudbasepredictor.model

/**
 * The same meridian from -180 to 180. A map that goes on over the 180th meridian counts further there (180.2 for
 * -179.8), which neither a forecast nor a link accepts. A longitude in the range stays exactly as it is.
 */
fun normalizedLongitude(longitude: Double): Double =
    if (longitude in -HALF_TURN_DEGREES..HALF_TURN_DEGREES) {
        longitude
    } else {
        (longitude + HALF_TURN_DEGREES).mod(FULL_TURN_DEGREES) - HALF_TURN_DEGREES
    }

private const val HALF_TURN_DEGREES = 180.0
private const val FULL_TURN_DEGREES = 360.0
