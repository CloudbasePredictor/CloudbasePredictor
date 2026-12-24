package com.cloudbasepredictor.ui.screens.forecast

import com.cloudbasepredictor.data.units.DisplayUnits
import com.cloudbasepredictor.data.units.convertWindSpeedKmh
import com.cloudbasepredictor.data.units.formatWindSpeed
import com.cloudbasepredictor.util.toFixedDecimalString
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.roundToInt

/** Below this speed the 10 m row shows calm instead of an arrow: Beaufort force 0 is under 1 km/h. */
internal const val WIND_CALM_BELOW_KMH = 1f

/** Shown in the 10 m row and its tooltip for an hour without a 10 m value. */
internal const val WIND_SURFACE_NO_VALUE = "–"

private const val TENTHS = 10f

/** Keeps a value like 0.2 that a float holds as 0.19999 at 0.2 when cut to tenths. */
private const val FLOAT_SLACK = 1e-3f

/** Shown for calm where the calm word does not fit. */
internal const val WIND_SURFACE_CALM_NUMBER = "0"

/** Wind glyphs stand this far apart at least, as a share of their size; see [windHourClusterSize]. */
private const val WIND_GLYPH_SPACING = 1.1f

/** Hours that share one glyph column so that glyphs [glyphSize] wide do not crowd [columnWidth]-wide hours. */
internal fun windHourClusterSize(columnWidth: Float, glyphSize: Float): Int =
    max(1, ceil(glyphSize * WIND_GLYPH_SPACING / columnWidth).toInt())

/** What the 10 m row of the wind chart shows for one hour. */
internal data class WindSurfaceRowCell(
    /** The texts the row can show, the preferred first; later ones are shorter. */
    val texts: List<String>,
    /** Meteorological direction (FROM) of the arrow; null when the row shows no arrow: no value or calm. */
    val arrowDirectionDeg: Float?,
)

internal fun WindSurfaceSample?.isCalm(): Boolean {
    val speed = this?.speedKmh ?: return false
    return directionDeg != null && speed < WIND_CALM_BELOW_KMH
}

/**
 * The row cell of [sample]: the speed in [units] beside an arrow, a dash without a value, and for calm
 * [calmWord], or "0" where the word does not fit. A speed with a decimal (m/s) may fall back to whole units.
 */
internal fun windSurfaceRowCell(
    sample: WindSurfaceSample?,
    units: DisplayUnits,
    calmWord: String,
): WindSurfaceRowCell {
    val speed = sample?.speedKmh
    val direction = sample?.directionDeg
    return when {
        speed == null || direction == null -> WindSurfaceRowCell(listOf(WIND_SURFACE_NO_VALUE), null)
        sample.isCalm() -> WindSurfaceRowCell(listOf(calmWord, WIND_SURFACE_CALM_NUMBER).distinct(), null)
        else -> {
            val text = formatWindSpeed(speed, units, withUnit = false)
            // Rounded from the speed itself: from the one-decimal text 2.47 m/s would give "2.5" and then "3".
            val whole = convertWindSpeedKmh(speed, units.windSpeed).roundToInt().toString()
            WindSurfaceRowCell(listOf(text, whole).distinct(), arrowDirectionDeg = direction)
        }
    }
}

/**
 * The exact 10 m value of [sample] for the tooltip: speed with unit and direction, or a dash without a value.
 * Calm air shows its speed cut (not rounded) to one decimal in every unit, so it never reads as 1 km/h,
 * followed by [calmWord].
 */
internal fun windSurfaceTooltipValue(
    sample: WindSurfaceSample?,
    units: DisplayUnits,
    calmWord: String,
): String {
    val speed = sample?.speedKmh
    val direction = sample?.directionDeg
    return when {
        speed == null || direction == null -> WIND_SURFACE_NO_VALUE
        !sample.isCalm() -> "${formatWindSpeed(speed, units)}  ${direction.toInt()}°"
        else -> {
            val tenths = floor(convertWindSpeedKmh(speed, units.windSpeed) * TENTHS + FLOAT_SLACK) / TENTHS
            val calmSpeed = tenths.toDouble().toFixedDecimalString(1)
            "$calmSpeed ${units.windSpeed.label}  ${direction.toInt()}°  $calmWord"
        }
    }
}

/** True when a pointer at [y] reads the 10 m row: below the plot and above the bottom of the row. */
internal fun isInWindSurfaceRow(y: Float, plotBottom: Float, rowBottom: Float): Boolean =
    rowBottom > plotBottom && y > plotBottom && y <= rowBottom

/** One glyph column of the 10 m row before its text is placed. */
internal data class WindSurfaceRowSlot(
    /** X of the arrows above; the arrow of the row stands here too. */
    val centerX: Float,
    val texts: List<String>,
    val hasArrow: Boolean,
)

/** Where the text of a slot goes; [text] null when no text fits beside the arrow. */
internal data class WindSurfaceRowText(val text: String?, val left: Float)

/** Costs of a text placement in [placeWindSurfaceRowTexts]: a shorter text, left of its arrow, left out. */
private const val SHORTER_TEXT_COST = 1
private const val LEFT_OF_ARROW_COST = 2
private const val NO_TEXT_COST = 100

/**
 * Places the texts of the row without overlaps. Each arrow stays under its hour; its text goes right of it,
 * shortened if needed, and only where that does not fit (the plot edge, a neighbor) left of it. Text
 * without an arrow (dash, calm) is centered on its column, moved only as far as the neighboring arrows
 * allow. A text stays [gap] from its own arrow and twice that from the arrows and texts of other hours, so
 * each number reads as the one of its arrow. Of all placements the one of least cost is taken (per slot:
 * shorter text 1, left of the arrow 2, left out 100), so one text at the edge going left does not move the
 * others. Each text stays between the arrows of its neighbors, so only neighboring texts can meet and the
 * search runs slot by slot.
 */
internal fun placeWindSurfaceRowTexts(
    slots: List<WindSurfaceRowSlot>,
    textWidth: (String) -> Float,
    arrowLength: Float,
    gap: Float,
    plotLeft: Float,
    plotRight: Float,
): List<WindSurfaceRowText> {
    if (slots.isEmpty()) return emptyList()
    val separation = gap * 2f
    val options = slots.mapIndexed { index, slot ->
        val minLeft = slots.getOrNull(index - 1)?.let { it.arrowRight(arrowLength) + separation } ?: (plotLeft + gap)
        val maxRight = slots.getOrNull(index + 1)?.let { it.arrowLeft(arrowLength) - separation } ?: (plotRight - gap)
        slot.textOptions(textWidth, arrowLength, gap, minLeft, maxRight)
    }
    // best[i][j]: least cost of slots 0..i with option j at slot i; from[i][j]: the option of slot i - 1.
    val best = options.map { IntArray(it.size) }
    val from = options.map { IntArray(it.size) }
    options.forEachIndexed { index, slotOptions ->
        slotOptions.forEachIndexed { optionIndex, option ->
            if (index == 0) {
                best[0][optionIndex] = option.cost
                return@forEachIndexed
            }
            var bestCost = Int.MAX_VALUE
            options[index - 1].forEachIndexed { previousIndex, previous ->
                val fits = previous.right + separation <= option.text.left || option.text.text == null ||
                    previous.text.text == null
                val cost = best[index - 1][previousIndex]
                if (fits && cost < bestCost) {
                    bestCost = cost
                    from[index][optionIndex] = previousIndex
                }
            }
            best[index][optionIndex] = bestCost + option.cost
        }
    }
    var choice = best.last().indices.minBy { best.last()[it] }
    return options.indices.reversed().map { index ->
        options[index][choice].text.also { choice = from[index][choice] }
    }.reversed()
}

private class WindSurfaceRowTextOption(val text: WindSurfaceRowText, val right: Float, val cost: Int)

private fun WindSurfaceRowSlot.arrowLeft(arrowLength: Float) = if (hasArrow) centerX - arrowLength / 2f else centerX

private fun WindSurfaceRowSlot.arrowRight(arrowLength: Float) = if (hasArrow) centerX + arrowLength / 2f else centerX

/** The placements of the texts of this slot that fit between [minLeft] and [maxRight], and leaving it out. */
private fun WindSurfaceRowSlot.textOptions(
    textWidth: (String) -> Float,
    arrowLength: Float,
    gap: Float,
    minLeft: Float,
    maxRight: Float,
): List<WindSurfaceRowTextOption> = buildList {
    texts.forEachIndexed { textIndex, text ->
        val width = textWidth(text)
        val textCost = if (textIndex == 0) 0 else SHORTER_TEXT_COST
        val lefts = if (hasArrow) {
            listOf(
                centerX + arrowLength / 2f + gap to textCost,
                centerX - arrowLength / 2f - gap - width to textCost + LEFT_OF_ARROW_COST,
            )
        } else {
            listOf((centerX - width / 2f).coerceIn(minLeft, max(minLeft, maxRight - width)) to textCost)
        }
        lefts.filter { (left, _) -> left >= minLeft && left + width <= maxRight }.forEach { (left, cost) ->
            add(WindSurfaceRowTextOption(WindSurfaceRowText(text, left), left + width, cost))
        }
    }
    add(WindSurfaceRowTextOption(WindSurfaceRowText(null, centerX), Float.NEGATIVE_INFINITY, NO_TEXT_COST))
}
