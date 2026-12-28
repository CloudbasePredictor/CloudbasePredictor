// Every way in which a text names no point ends its function.
@file:Suppress("ReturnCount")

package com.cloudbasepredictor.model

import kotlin.math.abs

internal data class ManualCoordinates(val latitude: Double, val longitude: Double)

/**
 * The point that a typed or pasted [text] names, by its directions ("47,5 N 11,5 E"), its labels ("lat 47.5 lon 11.5")
 * or as two numbers. Only the coordinates count, not an altitude or a date behind them. Null for a text that names no
 * point or can be read in two ways: an error is better than a wrong place.
 */
internal fun parseManualCoordinates(text: String): ManualCoordinates? {
    val parts = coordinateParts(text)
    return parts.byDirections() ?: (parts.byLabels(text) ?: parts.asTwoNumbers())?.takeIf(parts::agreeWith)
}

private fun List<CoordinatePart>.byDirections(): ManualCoordinates? {
    val parts = filter { it !is LabelPart }
    val directions = parts.filterIsInstance<DirectionPart>()
    if (directions.size != 2 || directions[0].isLatitude == directions[1].isLatitude) return null
    val first = parts.indexOf(directions[0])
    val second = parts.indexOf(directions[1])

    val behindNumbers = degreesOf(parts.subList(0, first), directions[0]) to
        degreesOf(parts.subList(first + 1, second), directions[1])
    val firstNumbers = parts.subList(first + 1, second)
    val lastNumbers = parts.subList(second + 1, parts.size)
    // A number too many behind the last letter can be an altitude: "N 47.5 E 11, 30 m".
    val beforeNumbers = if (firstNumbers.size != lastNumbers.size || isUnclearMix(firstNumbers, lastNumbers)) {
        null to null
    } else {
        degreesOf(firstNumbers, directions[0]) to degreesOf(lastNumbers, directions[1])
    }

    return listOf(behindNumbers, beforeNumbers).firstNotNullOfOrNull { (one, other) ->
        if (one == null || other == null) null else coordinates(one, other, directions[0].isLatitude)
    }
}

/** Degrees, minutes and seconds; only the last of them has decimals. */
private fun degreesOf(parts: List<CoordinatePart>, direction: DirectionPart): Double? {
    val numbers = parts.map { (it as? DigitsPart)?.number ?: return null }
    if (numbers.isEmpty() || numbers.size > MAX_ANGLE_NUMBERS) return null
    val isWhole = numbers.dropLast(1).all { it % 1.0 == 0.0 }
    val isInRange = numbers.drop(1).all { it >= 0.0 && it < MINUTES_PER_DEGREE }
    val contradicts = (parts.first() as DigitsPart).sign == NumberSign.MINUS && !direction.isNegative
    if (!isWhole || !isInRange || contradicts) return null

    val degrees = abs(numbers[0]) + numbers.getOrElse(1) { 0.0 } / MINUTES_PER_DEGREE +
        numbers.getOrElse(2) { 0.0 } / SECONDS_PER_DEGREE
    return if (direction.isNegative) -degrees else degrees
}

private fun List<CoordinatePart>.byLabels(text: String): ManualCoordinates? {
    val labelled = zipWithNext { label, digits ->
        if (label is LabelPart && digits is DigitsPart &&
            LabelGapRegex.matches(text.substring(label.end, digits.start))
        ) {
            label to digits
        } else {
            null
        }
    }.filterNotNull()
    val latitude = labelled.firstOrNull { (label, _) -> label.isLatitude }?.second ?: return null
    val longitude = labelled.firstOrNull { (label, _) -> !label.isLatitude }?.second ?: return null
    val (first, last) = listOf(latitude, longitude).sortedBy { it.start }

    if (isUnclearMix(listOf(first), listOf(last)) || hasMinutes(text, latitude) || hasMinutes(text, longitude)) {
        return null
    }
    return coordinates(
        first = first.leadingNumber(decimalCommas = false) ?: return null,
        second = last.leadingNumber(decimalCommas = first.isDecimalComma) ?: return null,
        isLatitudeFirst = first === latitude,
    )
}

/** Whether whole [degrees] go on with minutes, which labels do not read: "lat 47 30". */
private fun List<CoordinatePart>.hasMinutes(text: String, degrees: DigitsPart): Boolean {
    val next = getOrNull(indexOf(degrees) + 1) as? DigitsPart ?: return false
    val value = next.number ?: return false
    return degrees.digits.all(Char::isDigit) && value < MINUTES_PER_DEGREE &&
        MinutesGapRegex.matches(text.substring(degrees.end, next.start))
}

private fun List<CoordinatePart>.asTwoNumbers(): ManualCoordinates? {
    val digits = filterIsInstance<DigitsPart>()
    val isLongitudeFirst = filterIsInstance<LabelPart>().firstOrNull()?.isLatitude == false &&
        any { it is LabelPart && it.isLatitude }
    // Beside a direction "47,8.5" is not surely two numbers.
    val isUnclearList = any { it is DirectionPart } &&
        digits.any { it.hasPoint && ',' in it.digits && '.' !in it.digits.substringBefore(',') }
    if (isLongitudeFirst || isUnclearList) return null
    // "47,8 1.850" can be 47.8 and 1.85, or 47 and 8 with an altitude.
    if (digits.any { it.hasPoint } && digits.any { it.isDecimalComma }) return null

    val numbers = digits.flatMap { it.numbers() ?: return null }
    return if (numbers.size == 2) ManualCoordinates(numbers[0], numbers[1]) else null
}

/** "47.5 11,447": behind a number with a point the last comma can also stand before an altitude. */
private fun isUnclearMix(first: List<CoordinatePart>, last: List<CoordinatePart>): Boolean =
    first.any { it is DigitsPart && it.hasPoint } && last.any { it is DigitsPart && it.isDecimalComma }

/** Whether no direction of the text says another half of the globe than [point]. */
private fun List<CoordinatePart>.agreeWith(point: ManualCoordinates): Boolean =
    filterIsInstance<DirectionPart>().all { direction ->
        val value = if (direction.isLatitude) point.latitude else point.longitude
        if (direction.isNegative) value <= 0.0 else value >= 0.0
    }

private fun coordinates(first: Double, second: Double, isLatitudeFirst: Boolean): ManualCoordinates =
    if (isLatitudeFirst) ManualCoordinates(first, second) else ManualCoordinates(second, first)

private val LabelGapRegex = Regex("""\s*[:=]?\s*""")
private val MinutesGapRegex = Regex("""[\s\u00B0]*""")

private const val MAX_ANGLE_NUMBERS = 3
private const val MINUTES_PER_DEGREE = 60.0
private const val SECONDS_PER_DEGREE = 3600.0
