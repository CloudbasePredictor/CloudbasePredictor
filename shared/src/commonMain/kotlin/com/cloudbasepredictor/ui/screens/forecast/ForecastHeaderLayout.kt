package com.cloudbasepredictor.ui.screens.forecast

/** How the views show their names: beside the icon, under it, smaller under it, or not at all. */
internal enum class ForecastViewLabels { BESIDE, UNDER, UNDER_SMALL, NONE }

/**
 * The model button names the model in full, or by its short code where the row is tight. A forecast of another
 * model than the chosen one names both by their codes: with the icon, without it, or [STACKED] in two lines.
 */
internal enum class ForecastModelLabel { FULL, SHORT, STACKED }

/**
 * Widths in dp that the header needs, measured with the fonts of the screen.
 *
 * [viewSegments] is the width of one view per [ForecastViewLabels], [modelButton] the width of the model
 * button per [ForecastModelLabel]. [caption] and [captionWithBy] are the source line under the button
 * without and with "by", [age] the line of an outdated forecast, or 0. [fixedCaption] and
 * [fixedCaptionWithBy] are the source line at the size it has without font scaling. [control] is a 48 dp
 * button as the screen's pixels round it; [nameMin] is rounded the same way, so a name that is counted as
 * fitting is never cut by a pixel.
 */
internal data class ForecastHeaderWidths(
    val available: Float,
    val placeButtons: Int,
    val nameMin: Float,
    val viewSegments: Map<ForecastViewLabels, Float>,
    val modelButton: Map<ForecastModelLabel, Float>,
    val caption: Float,
    val captionWithBy: Float,
    val age: Float,
    val fixedCaption: Float = caption,
    val fixedCaptionWithBy: Float = captionWithBy,
    val control: Float = HEADER_CONTROL_DP,
)

/**
 * Where the parts of the header stand. [isOneRow]: place, views and model share one row; otherwise the
 * views and the model stand in a row below the place. [isNameOnOwnLine]: the name does not fit beside
 * the buttons and gets a line above them. [isHelpInHeader]: the help button has room in the place row,
 * else it moves into the model list. [showsBy]: the source line starts with "by" (in the language of
 * the screen); it only takes width that nothing else needs. [captionScales]: the source line grows with
 * the font; on the narrowest screens with the largest fonts it keeps its plain size.
 */
internal data class ForecastHeaderArrangement(
    val isOneRow: Boolean,
    val isNameOnOwnLine: Boolean,
    val isHelpInHeader: Boolean,
    val modelLabel: ForecastModelLabel,
    val viewLabels: ForecastViewLabels,
    val showsBy: Boolean,
    val captionScales: Boolean = true,
)

/**
 * Chooses the arrangement for [widths]. The header gives way in this order: view names move under the
 * icons, the model gets its short code (the codes of two models stand in two lines), help moves into the
 * model list, the single row becomes two (and the first two steps start again for the second row, with
 * help back in the place row), view names get smaller, the views show icons only, the source line stops
 * growing with the font. In two rows the name gets its own line whenever it does not fit beside the
 * buttons at its smallest size. "by" is decided last, from the width left over, so it never causes any
 * of these steps.
 */
internal fun forecastHeaderArrangement(widths: ForecastHeaderWidths): ForecastHeaderArrangement = with(widths) {
    val nameInRow = maxOf(MIN_NAME_WIDTH_IN_ROW_DP, nameMin)
    val fixedRow = control * (1 + placeButtons)

    ONE_ROW_STEPS.firstNotNullOfOrNull { (labels, model, help) ->
        val helpWidth = if (help) control else 0f
        val used = fixedRow + helpWidth + nameInRow + views(labels) + HEADER_GAP_DP + block(model)
        if (used > available) {
            null
        } else {
            ForecastHeaderArrangement(
                isOneRow = true,
                isNameOnOwnLine = false,
                isHelpInHeader = help,
                modelLabel = model,
                viewLabels = labels,
                showsBy = available - used >= byWidth(model),
            )
        }
    } ?: twoRows()
}

private fun ForecastHeaderWidths.twoRows(): ForecastHeaderArrangement {
    // In two rows help always stays in the place row; a name without room beside it gets its own line.
    val nameRoom = available - control * (2 + placeButtons)
    val isNameOnOwnLine = nameRoom < nameMin
    val isHelpInHeader = true

    val step = TWO_ROW_STEPS.firstOrNull { (labels, model) ->
        views(labels) + HEADER_GAP_DP + block(model) <= available
    }
    if (step != null) {
        val (labels, model) = step
        val used = views(labels) + HEADER_GAP_DP + block(model)
        return ForecastHeaderArrangement(
            isOneRow = false,
            isNameOnOwnLine = isNameOnOwnLine,
            isHelpInHeader = isHelpInHeader,
            modelLabel = model,
            viewLabels = labels,
            showsBy = available - used >= byWidth(model),
        )
    }
    val labels = ForecastViewLabels.NONE
    val model = smallestModelLabel()
    val fixedBlock = maxOf(modelButton.getValue(model), fixedCaption, age)
    val leftover = available - views(labels) - HEADER_GAP_DP - fixedBlock
    return ForecastHeaderArrangement(
        isOneRow = false,
        isNameOnOwnLine = isNameOnOwnLine,
        isHelpInHeader = isHelpInHeader,
        modelLabel = model,
        viewLabels = labels,
        showsBy = leftover >= maxOf(modelButton.getValue(model), fixedCaptionWithBy, age) - fixedBlock,
        captionScales = false,
    )
}

/**
 * The model block alone in a row that leaves it [room] dp, beside a strip of views or a short name: in full
 * where it fits, with "by" where that fits too. The source line grows with the font only where it stays whole.
 */
internal fun ForecastHeaderWidths.modelBlockArrangement(room: Float): ForecastHeaderArrangement {
    if (maxOf(caption, age) > room) {
        val label = smallestModelLabel()
        return ForecastHeaderArrangement(
            isOneRow = true,
            isNameOnOwnLine = false,
            isHelpInHeader = false,
            modelLabel = label,
            viewLabels = ForecastViewLabels.UNDER,
            showsBy = maxOf(modelButton.getValue(label), fixedCaptionWithBy, age) <= room,
            captionScales = false,
        )
    }
    val label = listOf(ForecastModelLabel.FULL, ForecastModelLabel.SHORT).firstOrNull { block(it) <= room }
        ?: smallestModelLabel()
    return ForecastHeaderArrangement(
        isOneRow = true,
        isNameOnOwnLine = false,
        isHelpInHeader = false,
        modelLabel = label,
        viewLabels = ForecastViewLabels.UNDER,
        showsBy = block(label) + byWidth(label) <= room,
    )
}

/**
 * The width of the model block in [arrangement]: as wide as the button or the lines under it, whichever is
 * wider, and never wider than [room], by default what the views leave in its row.
 */
internal fun ForecastHeaderWidths.blockWidth(
    arrangement: ForecastHeaderArrangement,
    room: Float = available - views(ForecastViewLabels.NONE) - HEADER_GAP_DP,
): Float {
    val caption = when {
        arrangement.captionScales && arrangement.showsBy -> captionWithBy
        arrangement.captionScales -> caption
        arrangement.showsBy -> fixedCaptionWithBy
        else -> fixedCaption
    }
    return minOf(maxOf(modelButton.getValue(arrangement.modelLabel), caption, age), room)
}

/**
 * The model button with the lines under it; the button is as wide as the widest of them. The age of an
 * outdated forecast is one of those lines and has to stand whole, so a long one takes the same steps as a
 * long source line would.
 */
private fun ForecastHeaderWidths.block(model: ForecastModelLabel): Float =
    maxOf(modelButton.getValue(model), caption, age)

/** Two lines save width only where two models are named. */
private fun ForecastHeaderWidths.smallestModelLabel(): ForecastModelLabel =
    listOf(ForecastModelLabel.SHORT, ForecastModelLabel.STACKED).minBy(modelButton::getValue)

/** What "by" adds to the width of the model block. */
private fun ForecastHeaderWidths.byWidth(model: ForecastModelLabel): Float =
    maxOf(modelButton.getValue(model), captionWithBy, age) - block(model)

private fun ForecastHeaderWidths.views(labels: ForecastViewLabels): Float =
    viewSegments.getValue(labels) * ForecastModeOrder.size

private data class OneRowStep(val labels: ForecastViewLabels, val model: ForecastModelLabel, val help: Boolean)

private val ONE_ROW_STEPS = listOf(
    OneRowStep(ForecastViewLabels.BESIDE, ForecastModelLabel.FULL, help = true),
    OneRowStep(ForecastViewLabels.UNDER, ForecastModelLabel.FULL, help = true),
    OneRowStep(ForecastViewLabels.UNDER, ForecastModelLabel.SHORT, help = true),
    OneRowStep(ForecastViewLabels.UNDER, ForecastModelLabel.STACKED, help = true),
    OneRowStep(ForecastViewLabels.UNDER, ForecastModelLabel.SHORT, help = false),
    OneRowStep(ForecastViewLabels.UNDER, ForecastModelLabel.STACKED, help = false),
)

private val TWO_ROW_STEPS = listOf(
    ForecastViewLabels.BESIDE to ForecastModelLabel.FULL,
    ForecastViewLabels.UNDER to ForecastModelLabel.FULL,
    ForecastViewLabels.UNDER to ForecastModelLabel.SHORT,
    ForecastViewLabels.UNDER to ForecastModelLabel.STACKED,
    ForecastViewLabels.UNDER_SMALL to ForecastModelLabel.SHORT,
    ForecastViewLabels.UNDER_SMALL to ForecastModelLabel.STACKED,
    ForecastViewLabels.NONE to ForecastModelLabel.SHORT,
    ForecastViewLabels.NONE to ForecastModelLabel.STACKED,
)

/** A button of the header, and the width under which a view shows its icon only. */
internal const val HEADER_CONTROL_DP = 48f

/** Between the views and the model button. */
internal const val HEADER_GAP_DP = 4f

/** Below this width a name in the row would shrink to the smallest size too soon. */
internal const val MIN_NAME_WIDTH_IN_ROW_DP = 160f

/**
 * The largest size from [maxSize] down to [minSize], in steps of [step], at which a text [fits]; [minSize]
 * where none does, and the text then ends in an ellipsis.
 */
internal fun fittingFontSize(maxSize: Float, minSize: Float, step: Float, fits: (Float) -> Boolean): Float {
    var size = maxSize
    while (size > minSize) {
        if (fits(size)) return size
        size -= step
    }
    return minSize
}
