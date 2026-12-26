package com.cloudbasepredictor.ui.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import kotlin.math.max
import kotlin.math.min

/**
 * The WCAG contrast ratio of two colours, from 1 to 21; a translucent [foreground] counts as laid over
 * [background].
 */
fun contrastRatio(foreground: Color, background: Color): Float {
    val front = foreground.compositeOver(background).luminance()
    val back = background.luminance()
    return (max(front, back) + RELATIVE_LUMINANCE_OFFSET) / (min(front, back) + RELATIVE_LUMINANCE_OFFSET)
}

/**
 * This colour for text on [background]: as it is where it has [minimumRatio] of contrast there, otherwise
 * darkened, or on a dark background lightened, just enough to have it. Lines keep their colour; the text
 * that names them stays readable in both themes.
 */
fun Color.readableOn(background: Color, minimumRatio: Float = WCAG_AA_TEXT_CONTRAST): Color {
    if (contrastRatio(this, background) >= minimumRatio) return this
    val target = if (background.luminance() > DARK_BACKGROUND_LUMINANCE) Color.Black else Color.White
    var low = 0f
    var high = 1f
    repeat(SEARCH_STEPS) {
        val middle = (low + high) / 2f
        if (contrastRatio(lerp(this, target, middle), background) >= minimumRatio) high = middle else low = middle
    }
    return lerp(this, target, high)
}

/** WCAG 2 level AA for text below 18 pt, or 14 pt bold. */
const val WCAG_AA_TEXT_CONTRAST = 4.5f

private const val RELATIVE_LUMINANCE_OFFSET = 0.05f

// Black and white contrast equally with a background of this relative luminance.
private const val DARK_BACKGROUND_LUMINANCE = 0.179f
private const val SEARCH_STEPS = 12
