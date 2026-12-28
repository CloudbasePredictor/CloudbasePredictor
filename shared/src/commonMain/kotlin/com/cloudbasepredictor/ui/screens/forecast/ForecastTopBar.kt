@file:Suppress("FunctionNaming", "LongParameterList", "TooManyFunctions")

package com.cloudbasepredictor.ui.screens.forecast

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Map
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.StarBorder
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.cloudbasepredictor.data.forecast.ForecastAge
import com.cloudbasepredictor.model.ForecastMode
import com.cloudbasepredictor.model.ForecastModel
import com.cloudbasepredictor.ui.preview.ForecastPreviewData
import com.cloudbasepredictor.ui.preview.PreviewForecastScreenStrings
import com.cloudbasepredictor.ui.theme.CloudbasePredictorTheme

/**
 * The header above the chart on every screen that has room for one: the place row (star, name, help,
 * refresh, map or Close) and the view row (the four views and the model button with the data source
 * under it). Where everything fits in one row it is one row. The arrangement follows the measured width,
 * never the kind of device: see [forecastHeaderArrangement]. [onHelpPlacementChanged] learns whether the
 * help button found room here; if not, the model list shows it.
 */
@Suppress("LongMethod")
@Composable
fun ForecastTopBar(
    strings: ForecastScreenStrings,
    placeName: String?,
    isFavorite: Boolean,
    selectedMode: ForecastMode,
    onModeSelected: (ForecastMode) -> Unit,
    onFavoriteClick: () -> Unit,
    selectedModel: ForecastModel,
    resolvedModel: ForecastModel?,
    age: ForecastAge?,
    isOutdated: Boolean,
    onModelClick: () -> Unit,
    isHelpEnabled: Boolean,
    onHelpClick: () -> Unit,
    isRefreshEnabled: Boolean,
    isRefreshing: Boolean,
    onRefresh: () -> Unit,
    onOpenMap: (() -> Unit)?,
    modifier: Modifier = Modifier,
    onClose: (() -> Unit)? = null,
    onHelpPlacementChanged: (isInHeader: Boolean) -> Unit = {},
    /** Opens the list of places; the star keeps the place dialog. */
    onPlaceNameClick: () -> Unit = onFavoriteClick,
) {
    val name = placeName ?: strings.title
    val rowNameStyle = MaterialTheme.typography.titleLarge

    Surface(
        modifier = modifier.fillMaxWidth(),
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = ForecastControlsElevation,
    ) {
        BoxWithConstraints(
            modifier = Modifier
                .windowInsetsPadding(WindowInsets.statusBars)
                .padding(horizontal = HORIZONTAL_PADDING),
        ) {
            val placeButtons = 1 + listOfNotNull(onOpenMap, onClose).size
            val widths = rememberForecastHeaderWidths(
                strings = strings,
                name = name,
                nameStyle = rowNameStyle,
                selectedModel = selectedModel,
                resolvedModel = resolvedModel,
                age = age,
                isOutdated = isOutdated,
                available = maxWidth,
                placeButtons = placeButtons,
            )
            val arrangement = forecastHeaderArrangement(widths)
            val currentOnHelpPlacementChanged by rememberUpdatedState(onHelpPlacementChanged)
            LaunchedEffect(arrangement.isHelpInHeader) { currentOnHelpPlacementChanged(arrangement.isHelpInHeader) }

            val star = @Composable {
                ForecastFavoriteButton(strings, isFavorite = isFavorite, onClick = onFavoriteClick)
            }
            val rowName = @Composable { nameModifier: Modifier ->
                ForecastPlaceName(
                    strings = strings,
                    name = name,
                    style = rowNameStyle,
                    onClick = onPlaceNameClick,
                    contentPadding = PaddingValues(start = NAME_START_PADDING, end = NAME_END_PADDING),
                    modifier = nameModifier.height(CONTROL_SIZE),
                )
            }
            val views = @Composable { viewsModifier: Modifier ->
                ForecastModePicker(
                    strings = strings,
                    selectedMode = selectedMode,
                    onModeSelected = onModeSelected,
                    labels = arrangement.viewLabels,
                    modifier = viewsModifier,
                )
            }
            val model = @Composable {
                ForecastModelBlock(
                    strings = strings,
                    selectedModel = selectedModel,
                    resolvedModel = resolvedModel,
                    label = arrangement.modelLabel,
                    showsBy = arrangement.showsBy,
                    age = age,
                    isOutdated = isOutdated,
                    onClick = onModelClick,
                    width = widths.blockWidth(arrangement).dp,
                    captionScales = arrangement.captionScales,
                    modifier = Modifier.padding(start = HEADER_GAP_DP.dp),
                )
            }
            val buttons = @Composable {
                if (arrangement.isHelpInHeader) {
                    ForecastHelpButton(strings = strings, onClick = onHelpClick, enabled = isHelpEnabled)
                }
                ForecastRefreshButton(strings, isRefreshEnabled, isRefreshing, onClick = onRefresh)
                if (onOpenMap != null) ForecastMapButton(strings, onClick = onOpenMap)
                if (onClose != null) ForecastCloseButton(strings.closeForecast, onClick = onClose)
            }

            if (arrangement.isOneRow) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(vertical = ONE_ROW_VERTICAL_PADDING),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    star()
                    rowName(Modifier.weight(1f))
                    val viewsWidth = widths.viewSegments.getValue(arrangement.viewLabels) * ForecastModeOrder.size
                    views(Modifier.width(viewsWidth.dp))
                    model()
                    buttons()
                }
            } else {
                Column {
                    if (arrangement.isNameOnOwnLine) {
                        ForecastPlaceName(
                            strings = strings,
                            name = name,
                            style = MaterialTheme.typography.titleMedium.copy(lineHeight = NAME_STRIP_LINE_HEIGHT),
                            onClick = onPlaceNameClick,
                            contentPadding = PaddingValues(horizontal = 12.dp),
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        star()
                        if (arrangement.isNameOnOwnLine) Spacer(Modifier.weight(1f)) else rowName(Modifier.weight(1f))
                        buttons()
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(bottom = VIEW_ROW_BOTTOM_PADDING),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        views(Modifier.weight(1f))
                        model()
                    }
                }
            }
        }
    }
}

/**
 * Measures what the header needs at [available] width, with the fonts of the screen. The name counts at
 * its smallest size; the rest at the size it is drawn.
 */
@Composable
internal fun rememberForecastHeaderWidths(
    strings: ForecastScreenStrings,
    name: String,
    nameStyle: TextStyle,
    selectedModel: ForecastModel,
    resolvedModel: ForecastModel?,
    age: ForecastAge?,
    isOutdated: Boolean,
    available: Dp,
    placeButtons: Int,
): ForecastHeaderWidths {
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    val labelStyle = viewLabelStyle(small = false)
    val smallLabelStyle = viewLabelStyle(small = true)
    val modelStyle = modelButtonTextStyle()
    val captionStyle = captionTextStyle(scales = true)
    val fixedCaptionStyle = captionTextStyle(scales = false)
    val labels = ForecastModeOrder.map(strings::modeLabel)
    val shownAge = age?.takeIf { isOutdated }?.let(strings::age)
    return remember(
        measurer, density, strings, labels, name, nameStyle, selectedModel, resolvedModel, shownAge, available,
        placeButtons, labelStyle, modelStyle, captionStyle,
    ) {
        fun width(text: String, style: TextStyle): Float = with(density) {
            measurer.measure(text, style, softWrap = false, maxLines = 1).size.width.toDp().value
        }
        fun widest(style: TextStyle): Float = labels.maxOf { width(it, style) }
        val boldAge = captionStyle.copy(fontWeight = FontWeight.Bold)
        ForecastHeaderWidths(
            available = available.value,
            placeButtons = placeButtons,
            // In the pixels the layout uses: the text and each padding are rounded on their own.
            nameMin = with(density) {
                val text = measurer.measure(
                    name,
                    nameStyle.copy(fontSize = MIN_NAME_FONT_SIZE),
                    softWrap = false,
                    maxLines = 1,
                ).size.width
                val paddings = NAME_START_PADDING.roundToPx() + NAME_END_PADDING.roundToPx()
                (text + paddings + LIST_HINT_WIDTH.roundToPx()).toDp().value
            },
            control = with(density) { CONTROL_SIZE.roundToPx().toDp().value },
            viewSegments = mapOf(
                ForecastViewLabels.BESIDE to viewSegmentWidth(ForecastViewLabels.BESIDE, widest(labelStyle)),
                ForecastViewLabels.UNDER to viewSegmentWidth(ForecastViewLabels.UNDER, widest(labelStyle)),
                ForecastViewLabels.UNDER_SMALL to
                    viewSegmentWidth(ForecastViewLabels.UNDER_SMALL, widest(smallLabelStyle)),
                ForecastViewLabels.NONE to viewSegmentWidth(ForecastViewLabels.NONE, 0f),
            ),
            modelButton = ForecastModelLabel.entries.associateWith { label ->
                val names = modelNames(selectedModel, resolvedModel, label)
                val style = if (names.size > 1) twoModelsTextStyle(label, modelStyle) else modelStyle
                val arrow = with(density) { style.fontSize.toDp().value }
                val slack = if (names.size > 1) 1f else 0f
                modelButtonWidth(label, modelNamesWidth(names, label, arrow) { width(it, style) } + slack)
            },
            caption = width(OPEN_METEO_SITE, captionStyle) + CAPTION_MARGIN_DP,
            captionWithBy = width(strings.dataAttribution, captionStyle) + CAPTION_MARGIN_DP,
            age = shownAge?.let { width(it, boldAge) + CAPTION_MARGIN_DP } ?: 0f,
            fixedCaption = width(OPEN_METEO_SITE, fixedCaptionStyle) + CAPTION_MARGIN_DP,
            fixedCaptionWithBy = width(strings.dataAttribution, fixedCaptionStyle) + CAPTION_MARGIN_DP,
        )
    }
}

@Composable
internal fun ForecastFavoriteButton(
    strings: ForecastScreenStrings,
    isFavorite: Boolean,
    onClick: () -> Unit,
) {
    IconButton(onClick = onClick, modifier = Modifier.keepsFocus(FocusKey.FAVORITE)) {
        Icon(
            imageVector = if (isFavorite) Icons.Filled.Star else Icons.Outlined.StarBorder,
            contentDescription = strings.favoriteButtonName(isFavorite),
        )
    }
}

/** The name on one line: a long one shrinks to [MIN_NAME_FONT_SIZE] and then ends in an ellipsis. */
@Composable
internal fun ForecastPlaceName(
    strings: ForecastScreenStrings,
    name: String,
    style: TextStyle,
    onClick: () -> Unit,
    contentPadding: PaddingValues,
    modifier: Modifier = Modifier,
) {
    val screenReaderName = strings.placeName(name)
    Box(
        modifier = modifier.semantics { if (HEADING_HIDES_BUTTON) heading() },
        propagateMinConstraints = true,
    ) {
        Box(
            modifier = Modifier
                .testTag(ForecastTestTags.PLACE_NAME_BUTTON)
                .keepsFocus(FocusKey.PLACE_NAME)
                .clickable(
                    onClickLabel = strings.places.openList,
                    role = Role.Button,
                    onClick = onClick,
                )
                .semantics {
                    if (!HEADING_HIDES_BUTTON) heading()
                    screenReaderName?.let { contentDescription = it }
                }
                .padding(contentPadding),
            contentAlignment = Alignment.CenterStart,
        ) {
            // Measured here rather than by TextAutoSize: with an ellipsis that asks the line whether it was
            // ellipsized, and on the web the line never says so, so a long name stayed at full size.
            BoxWithConstraints(contentAlignment = Alignment.CenterStart) {
                val measurer = rememberTextMeasurer()
                val hintPx = with(LocalDensity.current) { LIST_HINT_WIDTH.roundToPx() }
                val room = (constraints.maxWidth - hintPx).coerceAtLeast(0)
                val fontSize = remember(measurer, name, style, room) { placeNameFontSize(measurer, name, style, room) }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = name,
                        style = style.copy(fontSize = fontSize),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    // The name opens the list of places; the button says so to screen readers. The icon is
                    // mostly empty around its ▾: it takes only the room of the ▾, so that the header keeps
                    // its controls at the widths it had before.
                    Icon(
                        imageVector = Icons.Filled.ArrowDropDown,
                        contentDescription = null,
                        modifier = Modifier
                            .width(LIST_HINT_WIDTH)
                            .wrapContentWidth(unbounded = true)
                            .size(LIST_HINT_SIZE)
                            .testTag(ForecastTestTags.PLACE_NAME_LIST_HINT),
                    )
                }
            }
        }
    }
}

/**
 * The largest size, in [NAME_FONT_SIZE_STEP] steps down to [MIN_NAME_FONT_SIZE], at which [name] fits in
 * [maxWidthPx] on one line; past that the name ends in an ellipsis.
 */
internal fun placeNameFontSize(measurer: TextMeasurer, name: String, style: TextStyle, maxWidthPx: Int): TextUnit =
    fittingFontSize(
        maxSize = style.fontSize.value,
        minSize = MIN_NAME_FONT_SIZE.value,
        step = NAME_FONT_SIZE_STEP.value,
    ) { size ->
        measurer.measure(name, style.copy(fontSize = size.sp), softWrap = false, maxLines = 1).size.width <= maxWidthPx
    }.sp

/** In a browser an element has one role, so there the heading has to be an element around the button. */
internal expect val HEADING_HIDES_BUTTON: Boolean


@Composable
internal fun ForecastRefreshButton(
    strings: ForecastScreenStrings,
    enabled: Boolean,
    isRefreshing: Boolean,
    onClick: () -> Unit,
) {
    val refreshDescription = strings.refresh
    val refreshingState = strings.loading(placeName = null)
    val runningName = strings.refreshRunning
    // A running refresh ignores the press but keeps the button enabled: a disabled button would lose the
    // keyboard focus. A screen reader hears that it runs: as its state, or in a browser by its name.
    IconButton(
        onClick = { if (!isRefreshing) onClick() },
        enabled = enabled,
        modifier = Modifier.keepsFocus(FocusKey.REFRESH).semantics {
            contentDescription = if (isRefreshing && runningName != null) runningName else refreshDescription
            if (isRefreshing && runningName == null) stateDescription = refreshingState
        },
    ) {
        if (isRefreshing) {
            CircularProgressIndicator(
                modifier = Modifier.size(20.dp),
                strokeWidth = 2.dp,
            )
        } else {
            Icon(
                imageVector = Icons.Outlined.Refresh,
                contentDescription = null,
            )
        }
    }
}

@Composable
internal fun ForecastMapButton(strings: ForecastScreenStrings, onClick: () -> Unit) {
    IconButton(onClick = onClick, modifier = Modifier.keepsFocus(FocusKey.MAP)) {
        Icon(imageVector = Icons.Outlined.Map, contentDescription = strings.openMap)
    }
}

/** Leaves only the map on the screen. */
@Composable
fun ForecastCloseButton(label: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    IconButton(
        onClick = onClick,
        modifier = modifier.testTag(ForecastTestTags.CLOSE_BUTTON).keepsFocus(FocusKey.CLOSE),
    ) {
        Icon(imageVector = Icons.Outlined.Close, contentDescription = label)
    }
}

/** Marks the header, or the column beside the chart, off from the chart. */
internal val ForecastControlsElevation = 2.dp

private val CONTROL_SIZE = HEADER_CONTROL_DP.dp
private val HORIZONTAL_PADDING = 4.dp
private val NAME_START_PADDING = 4.dp
private val NAME_END_PADDING = 12.dp
private val LIST_HINT_SIZE = 20.dp

/** The ▾ of a [LIST_HINT_SIZE] icon is 10/24 of it wide. */
private val LIST_HINT_WIDTH = 10.dp
private val ONE_ROW_VERTICAL_PADDING = 4.dp
private val VIEW_ROW_BOTTOM_PADDING = 4.dp
// Text measured in whole pixels may need a little more to stay on one line.
private const val CAPTION_MARGIN_DP = 2f

private val NAME_STRIP_LINE_HEIGHT = 22.sp
private val MIN_NAME_FONT_SIZE = 12.sp
private val NAME_FONT_SIZE_STEP = 0.5.sp

@Composable
private fun PreviewTopBar(
    placeName: String,
    state: ForecastReadyUiState = ForecastPreviewData.readyState,
    onClose: (() -> Unit)? = null,
) {
    CloudbasePredictorTheme {
        ForecastTopBar(
            strings = PreviewForecastScreenStrings,
            placeName = placeName,
            isFavorite = state.selectedPlace?.isFavorite == true,
            selectedMode = state.selectedForecastMode,
            onModeSelected = {},
            onFavoriteClick = {},
            selectedModel = state.selectedModel,
            resolvedModel = state.resolvedModel,
            age = state.age,
            isOutdated = state.isOutdated,
            onModelClick = {},
            isHelpEnabled = true,
            onHelpClick = {},
            isRefreshEnabled = true,
            isRefreshing = false,
            onRefresh = {},
            onOpenMap = if (onClose == null) ({}) else null,
            onClose = onClose,
        )
    }
}

@Preview(name = "Narrow phone, coordinates", showBackground = true, widthDp = 320)
@Composable
private fun ForecastTopBarCoordinatesPreview() {
    PreviewTopBar(placeName = ForecastPreviewData.coordinatesName)
}

@Preview(name = "Phone", showBackground = true, widthDp = 360)
@Preview(name = "Foldable pane", showBackground = true, widthDp = 442)
@Composable
private fun ForecastTopBarPhonePreview() {
    PreviewTopBar(placeName = ForecastPreviewData.savedPlace.name)
}

@Preview(name = "Phone, outdated", showBackground = true, widthDp = 360)
@Composable
private fun ForecastTopBarOutdatedPreview() {
    PreviewTopBar(placeName = ForecastPreviewData.savedPlace.name, state = ForecastPreviewData.outdatedState)
}

@Preview(name = "Tablet pane beside the map", showBackground = true, widthDp = 706)
@Preview(name = "Desktop", showBackground = true, widthDp = 1000)
@Composable
private fun ForecastTopBarWidePreview() {
    PreviewTopBar(placeName = ForecastPreviewData.savedPlace.name, onClose = {})
}
