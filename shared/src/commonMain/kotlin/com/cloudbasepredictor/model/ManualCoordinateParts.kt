// Every kind of character before a number ends the search for its sign.
@file:Suppress("ReturnCount")

package com.cloudbasepredictor.model

internal sealed interface CoordinatePart {
    val start: Int
    val end: Int
}

internal class DirectionPart(override val start: Int, override val end: Int, val letter: Char) : CoordinatePart {
    val isLatitude: Boolean get() = letter == 'N' || letter == 'S'
    val isNegative: Boolean get() = letter == 'S' || letter == 'W'
}

internal class LabelPart(override val start: Int, override val end: Int, val isLatitude: Boolean) : CoordinatePart

/** Digits with the points and commas between them; one or more numbers. */
internal class DigitsPart(
    override val start: Int,
    override val end: Int,
    val digits: String,
    val sign: NumberSign,
) : CoordinatePart {
    private val marks = digits.filterNot(Char::isDigit)
    val hasPoint: Boolean get() = '.' in marks
    val isDecimalComma: Boolean get() = marks == ","

    /** The value of a single number, whose point or comma is its decimal sign. */
    val number: Double? get() = if (marks.length <= 1) signed(digits) else null

    /** All numbers: commas separate beside a point, and three commas are two decimal commas and a separator. */
    fun numbers(): List<Double>? {
        val texts = when {
            marks.length <= 1 -> listOf(digits)
            hasPoint -> digits.split(',')
            marks == ",,," -> digits.split(',').chunked(2) { it.joinToString(",") }
            else -> return null
        }
        val first = signed(texts.first()) ?: return null
        val others = texts.drop(1).map { it.toNumber() ?: return null }
        return listOf(first) + others
    }

    /** The first number where others follow behind commas: "6.1294,447", or "6,1294,447" with [decimalCommas]. */
    fun leadingNumber(decimalCommas: Boolean): Double? {
        val texts = digits.split(',')
        return when {
            marks.length <= 1 -> number
            '.' in texts.first() -> signed(texts.first())
            !hasPoint && decimalCommas -> signed(texts.take(2).joinToString(","))
            else -> null
        }
    }

    private fun signed(text: String): Double? = when (sign) {
        NumberSign.UNCLEAR, NumberSign.JOINED -> null
        NumberSign.MINUS -> text.toNumber()?.let { -it }
        NumberSign.NONE, NumberSign.PLUS -> text.toNumber()
    }

    private fun String.toNumber(): Double? = replace(',', '.').toDoubleOrNull()?.takeIf { it.isFinite() }
}

internal enum class NumberSign {
    NONE,
    PLUS,
    MINUS,

    /** A dash right between two numbers: a minus or a separator. */
    JOINED,

    /** A dash with a space behind it and no number before it, or a number without its first digit (".5"). */
    UNCLEAR,
}

internal fun coordinateParts(text: String): List<CoordinatePart> {
    val parts = mutableListOf<CoordinatePart>()
    PartRegex.findAll(text).forEach { match ->
        val start = match.range.first
        val end = match.range.last + 1
        val word = match.value.lowercase()
        when {
            word.first().isDigit() -> {
                val (sign, signStart) = signBefore(text, start, parts.lastOrNull())
                parts += DigitsPart(signStart, end, match.value, sign)
            }
            word in LatitudeLabels -> parts += LabelPart(start, end, isLatitude = true)
            word in LongitudeLabels -> parts += LabelPart(start, end, isLatitude = false)
            word in Directions && !text.isPartOfWord(start) ->
                parts += DirectionPart(start, end, word.first().uppercaseChar())
        }
    }
    return parts.continueSignedPair(text)
}

/** The "s" of "m/s" and of "Tom's". */
private fun String.isPartOfWord(start: Int): Boolean =
    getOrNull(start - 1).let { it == '/' || (it == '\'' || it == '\u2019') && getOrNull(start - 2)?.isLetter() == true }

/** The sign of the number at [start] and where it begins; [previous] is the part before the number. */
private fun signBefore(text: String, start: Int, previous: CoordinatePart?): Pair<NumberSign, Int> {
    val dash = text.substring(0, start).trimEnd().lastIndex
    return when {
        text.getOrNull(start - 1) == '+' -> NumberSign.PLUS to start - 1
        text.isFractionOnly(start) -> NumberSign.UNCLEAR to start
        text.getOrNull(dash)?.let { it in DASHES } != true -> NumberSign.NONE to start
        dash == start - 1 -> tightDashSign(text.getOrNull(dash - 1), previous) to dash
        else -> looseDashSign(text[dash], text.substring(0, dash).trimEnd().lastOrNull(), previous) to start
    }
}

/** The digits at [start] of ".5", but not of "...47" or "lat.47". */
private fun String.isFractionOnly(start: Int): Boolean {
    val beforePoint = getOrNull(start - 2)
    return getOrNull(start - 1) == '.' && (beforePoint == null || beforePoint != '.' && !beforePoint.isLetterOrDigit())
}

/** A dash right before the number and behind [before]. */
private fun tightDashSign(before: Char?, previous: CoordinatePart?): NumberSign = when {
    before == null -> NumberSign.MINUS
    before.isLetter() && previous is DirectionPart -> NumberSign.NONE
    before.closesNumber() -> NumberSign.JOINED
    else -> NumberSign.MINUS
}

/** A [dash] with a space behind it; [before] is the last character before it. */
private fun looseDashSign(dash: Char, before: Char?, previous: CoordinatePart?): NumberSign {
    val isAfterWord = before?.isLetter() == true
    val separates = when {
        isAfterWord && previous is DirectionPart -> true
        dash == MINUS_SIGN -> false
        isAfterWord -> previous !is LabelPart
        else -> before?.closesNumber() == true
    }
    return if (separates) NumberSign.NONE else NumberSign.UNCLEAR
}

private fun Char.closesNumber(): Boolean = isDigit() || this in NUMBER_ENDS

/**
 * "+47.5-11.5", as ISO 6709 writes a point: behind a signed number the same minus, or any behind a plus, is the sign
 * of the next one. A longer dash there ("-33.9\u201318.4") can separate them.
 */
private fun List<CoordinatePart>.continueSignedPair(text: String): List<CoordinatePart> {
    val first = firstOrNull() as? DigitsPart
    val second = getOrNull(1) as? DigitsPart
    if (size != 2 || first == null || second?.sign != NumberSign.JOINED) return this
    val dash = text[second.start]
    val isSign = (dash == '-' || dash == MINUS_SIGN) &&
        (first.sign == NumberSign.PLUS || (first.sign == NumberSign.MINUS && text[first.start] == dash))
    return if (isSign) listOf(first, DigitsPart(second.start, second.end, second.digits, NumberSign.MINUS)) else this
}

private val PartRegex = Regex("""[A-Za-z\u00C0-\u024F]+|\d+(?:[.,]\d+)*""")
private val LatitudeLabels = setOf("lat", "latitude")
private val LongitudeLabels = setOf("lon", "lng", "long", "longitude")
private val Directions = setOf("n", "s", "e", "w", "north", "south", "east", "west")

private const val MINUS_SIGN = '\u2212'

/** The hyphens, dashes and minus signs that keyboards and web pages put for a minus. */
private const val DASHES = "-\u2010\u2011\u2012\u2013\u2014\u2212\uFE63\uFF0D"


/** What closes a number: the signs of degrees, minutes and seconds, and brackets. */
private const val NUMBER_ENDS = "\u00B0\u00BA'\"\u2019\u201D\u2032\u2033)]"
