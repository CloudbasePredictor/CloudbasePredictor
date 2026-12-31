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

/**
 * The labels of a row, from the right to the left, at least [gap] apart: each a center and its item, [width] wide.
 * One without that room is left out. Where only one of two would then stay, which gives an axis no scale, both stay
 * and move apart by what is missing, each by half of it.
 */
internal fun <T> labelsWithRoom(
    labels: List<Pair<Float, T>>,
    gap: Float,
    width: (T) -> Int,
): List<Pair<Float, T>> {
    fun apart(gap: Float) = itemsWithoutOverlap(labels, gap) { (x, item) -> x - width(item) / 2f..x + width(item) / 2f }
    val spaced = apart(gap)
    val lastTwo = if (spaced.size > 1) null else apart(gap = 0f).takeIf { it.size > 1 }
    if (lastTwo == null) return spaced
    val (right, left) = lastTwo
    val missing = gap - (right.first - left.first - (width(right.second) + width(left.second)) / 2f)
    return listOf(right.first + missing / 2f to right.second, left.first - missing / 2f to left.second)
}
