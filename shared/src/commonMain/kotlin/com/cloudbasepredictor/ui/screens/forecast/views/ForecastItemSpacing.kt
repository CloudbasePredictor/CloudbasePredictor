package com.cloudbasepredictor.ui.screens.forecast.views

/**
 * Leaves out those of [items], drawn in one column, that would come closer than [gap] to one below them. They come
 * from the lowest up, so that the one nearest to the ground stays. In a low chart heights lie closer together than
 * their labels and wind barbs are high. In a row the same goes for items from the right to the left.
 */
internal fun <T> itemsWithoutOverlap(
    items: List<T>,
    gap: Float = 0f,
    span: (T) -> ClosedFloatingPointRange<Float>,
): List<T> {
    var freeBelow = Float.POSITIVE_INFINITY
    return items.filter { item ->
        val itemSpan = span(item)
        (itemSpan.endInclusive <= freeBelow).also { isClear -> if (isClear) freeBelow = itemSpan.start - gap }
    }
}
