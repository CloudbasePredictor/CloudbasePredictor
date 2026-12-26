package com.cloudbasepredictor.ui.screens.map

import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * How much of the chips the row shows: the most that fits whole in its width, so that no chip runs under the
 * buttons at its end. Where not even the plainest chips fit, as at a large font scale, the row scrolls and
 * fades at its end.
 */
internal enum class MapChipFit {
    /** Every chip with its icon and its name. */
    FULL,

    /** The star alone says Favorites. */
    STAR,

    /** The star alone, and the other chips without their icons. */
    TEXT,

    /** As [TEXT], in a row that scrolls. */
    SCROLL,
}

/** The fullest [MapChipFit] whose chips fit whole in [maxWidth], given the widths of their names, Favorites first. */
internal fun mapChipFit(maxWidth: Dp, labelWidths: List<Dp>): MapChipFit {
    val gaps = CHIP_GAP * (labelWidths.size - 1).coerceAtLeast(0)
    val withIcon = labelWidths.map { it + CHIP_START + ICON_SIZE + ICON_GAP + CHIP_END }
    val star = STAR_CHIP_WIDTH
    val others = labelWidths.drop(1)
    fun fits(widths: List<Dp>) = widths.fold(gaps) { sum, width -> sum + width } <= maxWidth
    return when {
        fits(withIcon) -> MapChipFit.FULL
        fits(listOf(star) + withIcon.drop(1)) -> MapChipFit.STAR
        fits(listOf(star) + others.map { it + TEXT_CHIP_PADDING * 2 }) -> MapChipFit.TEXT
        else -> MapChipFit.SCROLL
    }
}

internal val CHIP_GAP = 6.dp
internal val CHIP_START = 10.dp
internal val CHIP_END = 12.dp
internal val TEXT_CHIP_PADDING = 12.dp
internal val ICON_SIZE = 18.dp
internal val ICON_GAP = 6.dp

/** The star alone, as wide as the touch target that a clickable surface takes anyway. */
internal val STAR_CHIP_WIDTH = 48.dp
