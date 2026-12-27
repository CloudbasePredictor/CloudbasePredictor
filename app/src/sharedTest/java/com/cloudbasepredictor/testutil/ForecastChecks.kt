package com.cloudbasepredictor.testutil

import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.font.createFontFamilyResolver
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.sp
import androidx.test.platform.app.InstrumentationRegistry
import com.cloudbasepredictor.ui.screens.forecast.ForecastTestTags

/**
 * The place name is on one line inside [container], at [fullSize] or at the largest size that fits. It is
 * cut only where [mayBeCut] and it does not fit even at the smallest size.
 */
internal fun LayoutCheck.checkName(name: String, container: Rect, fullSize: TextUnit, mayBeCut: Boolean) {
    val nameNode = node(hasText(name), useUnmergedTree = true)
    val layout = nameNode.textLayout()
    require(layout.lineCount == 1) { "name takes ${layout.lineCount} lines" }
    val room = layout.layoutInput.constraints.maxWidth
    fun widthAt(size: Float) = nameMeasurer.measure(
        text = name,
        style = layout.layoutInput.style.copy(fontSize = size.sp),
        softWrap = false,
        maxLines = 1,
        density = layout.layoutInput.density,
    ).size.width

    val size = layout.layoutInput.style.fontSize
    require(size.value in MIN_NAME_FONT_SIZE.value..fullSize.value) { "name is drawn at $size" }
    if (size < fullSize) {
        require(widthAt(size.value + NAME_FONT_SIZE_STEP) > room) { "name at $size would fit larger" }
    }

    val bounds = nameNode.boundsDp()
    require(container.inflate(1f).contains(bounds.topLeft)) { "name starts outside its place: $bounds in $container" }
    require(container.inflate(1f).contains(bounds.bottomRight)) { "name ends outside its place: $bounds in $container" }

    // API 34 reports an ellipsized line wider than it is drawn, so its width is not compared.
    val isWhole = layout.getLineRight(0) <= layout.size.width + 1 && !layout.isLineEllipsized(0)
    val isTooLongEverywhere = size == MIN_NAME_FONT_SIZE && widthAt(MIN_NAME_FONT_SIZE.value) > room
    require(isWhole || mayBeCut && isTooLongEverywhere) { "name is cut at $size" }
}

/** The source line stands whole under the model button, is never wider than it and stays in [container]. */
internal fun LayoutCheck.checkCaption(container: Rect = screen) {
    val button = node(hasTestTag(ForecastTestTags.MODEL_SELECTOR_BUTTON)).boundsDp()
    val caption = node(hasTestTag(ForecastTestTags.FORECAST_CAPTION), useUnmergedTree = true)
    val bounds = caption.boundsDp()
    require(bounds.left >= button.left - 1 && bounds.right <= button.right + 1) {
        "caption $bounds is wider than the model button $button"
    }
    require(bounds.top >= button.top - 1 && bounds.bottom <= button.bottom + 1) { "caption leaves the button" }
    val layout = caption.textLayout()
    require((0 until layout.lineCount).none(layout::isLineEllipsized)) { "caption is cut" }
    require(bounds.right <= container.right + 1) { "caption leaves its pane" }
}

/** Help, the model button and its caption lie off the chart. */
internal fun LayoutCheck.checkNothingOnThePlot() {
    val chart = node(hasTestTag(ForecastTestTags.FORECAST_CHART_AREA)).boundsDp()
    listOf(ForecastTestTags.HELP_BUTTON, ForecastTestTags.MODEL_SELECTOR_BUTTON, ForecastTestTags.FORECAST_CAPTION)
        .flatMap { tag -> nodes(hasTestTag(tag), useUnmergedTree = true).map { tag to it.boundsDp() } }
        .forEach { (tag, bounds) ->
            val shared = bounds.intersect(chart)
            require(shared.width <= 1 || shared.height <= 1) { "$tag lies on the chart: $bounds over $chart" }
        }
}

/**
 * The most that the header above the chart may take: the place row and the views, or both in one row,
 * with the name on a line of its own above where it has no room beside the buttons.
 */
internal fun headerMaxHeight(fontScale: Float, isOneRow: Boolean, isNameOnOwnLine: Boolean): Float {
    val textGrowth = (fontScale - 1f) * TEXT_GROWTH_PER_FONT_SCALE_DP
    return (if (isNameOnOwnLine) NAME_STRIP_HEIGHT_DP * fontScale else 0f) +
        (if (isOneRow) ONE_ROW_HEIGHT_DP else PLACE_ROW_HEIGHT_DP + VIEW_ROW_HEIGHT_DP) + textGrowth
}

private val nameMeasurer by lazy {
    val context = InstrumentationRegistry.getInstrumentation().targetContext
    TextMeasurer(
        defaultFontFamilyResolver = createFontFamilyResolver(context),
        defaultDensity = Density(context),
        defaultLayoutDirection = LayoutDirection.Ltr,
    )
}

// The title styles of the place row, of the name on its own line or beside the chart, and of the one row
// beside the map, and the steps between.
internal val ROW_NAME_FONT_SIZE = 22.sp
internal val OWN_LINE_NAME_FONT_SIZE = 16.sp
internal val COMPACT_NAME_FONT_SIZE = 14.sp
internal val MIN_NAME_FONT_SIZE = 12.sp
private const val NAME_FONT_SIZE_STEP = 0.5f

// The chart needs the height: the place row, the views with their names and the model with its caption;
// the name strip and the text grow only with the font.
internal const val NAME_STRIP_HEIGHT_DP = 22f
internal const val PLACE_ROW_HEIGHT_DP = 48f
private const val VIEW_ROW_HEIGHT_DP = 60f
private const val ONE_ROW_HEIGHT_DP = 64f
private const val TEXT_GROWTH_PER_FONT_SCALE_DP = 24f
