package com.cloudbasepredictor.model

import com.cloudbasepredictor.util.toFixedDecimalString
import kotlin.math.abs

/**
 * The point that [parseManualFavoriteInput] reads from [coordinates], e.g. "33.9200° N, 18.4200° E", or null while
 * it reads none. It does not wait for the name. The letters are the same in every language, as in the help texts.
 */
fun understoodCoordinatesText(coordinates: String): String? {
    val result = parseManualFavoriteInput(name = ANY_NAME, coordinates = coordinates)
    val input = (result as? ManualFavoriteInputResult.Valid)?.input ?: return null
    return "${hemisphereText(input.latitude, 'N', 'S')}, ${hemisphereText(input.longitude, 'E', 'W')}"
}

private fun hemisphereText(degrees: Double, positive: Char, negative: Char): String {
    val text = abs(degrees).toFixedDecimalString(DECIMAL_PLACES)
    // What rounds to zero lies on no side.
    val letter = if (degrees < 0 && text != ZERO_TEXT) negative else positive
    return "$text° $letter"
}

private const val ANY_NAME = "-"
private const val DECIMAL_PLACES = 4
private const val ZERO_TEXT = "0.0000"
