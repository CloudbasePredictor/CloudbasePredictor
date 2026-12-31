@file:Suppress("FunctionNaming", "LongParameterList")

package com.cloudbasepredictor.ui.screens.forecast

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ArrowDropDown
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import com.cloudbasepredictor.ui.preview.ForecastPreviewData
import com.cloudbasepredictor.ui.preview.PreviewForecastScreenStrings
import com.cloudbasepredictor.ui.preview.previewForecastScreenActions
import com.cloudbasepredictor.ui.theme.CloudbasePredictorTheme

/**
 * The place row of [ForecastTopBar] for a window too low for two rows: star, the name with the shown day,
 * the model button with the data source, refresh, the map and Close. The views stand in [ForecastSideViews] beside
 * the chart. The name with the day opens [ForecastDayList], which leads to the other days.
 */
@Composable
internal fun ForecastCompactBar(
    uiState: ForecastUiState,
    dayChips: List<ForecastDayChipUiModel>,
    strings: ForecastScreenStrings,
    actions: ForecastScreenActions,
    onOpenDays: () -> Unit,
    onOpenPlaceDialog: () -> Unit,
    onOpenModels: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val ready = uiState as? ForecastReadyUiState
    Surface(
        modifier = modifier.fillMaxWidth(),
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = ForecastControlsElevation,
    ) {
        BoxWithConstraints(
            modifier = Modifier
                .windowInsetsPadding(WindowInsets.statusBars)
                .padding(horizontal = 4.dp, vertical = 2.dp),
        ) {
            val buttons = 2 + listOfNotNull(actions.onOpenMap, actions.onClose).size
            val widths = rememberForecastHeaderWidths(
                strings = strings,
                name = uiState.selectedPlace?.name ?: strings.title,
                nameStyle = MaterialTheme.typography.titleSmall,
                selectedModel = uiState.selectedModel,
                resolvedModel = uiState.resolvedModel,
                age = ready?.age,
                isOutdated = ready?.isOutdated == true,
                available = maxWidth,
                placeButtons = buttons - 1,
            )
            // The smallest model block comes first; the name with the day takes what is left, up to its share.
            val beside = widths.available - HEADER_CONTROL_DP * buttons
            val smallestBlock = widths.blockWidth(widths.modelBlockArrangement(0f), beside)
            val room = beside - minOf(COMPACT_NAME_MIN_DP, maxOf(0f, beside - smallestBlock))
            val arrangement = widths.modelBlockArrangement(room)
            Row(verticalAlignment = Alignment.CenterVertically) {
                ForecastFavoriteButton(
                    strings = strings,
                    isFavorite = uiState.selectedPlace?.isFavorite == true,
                    onClick = onOpenPlaceDialog,
                )
                PlaceAndDay(
                    strings = strings,
                    name = uiState.selectedPlace?.name ?: strings.title,
                    day = dayChips.getOrNull(uiState.selectedDayIndex),
                    onClick = onOpenDays,
                    modifier = Modifier.weight(1f).heightIn(min = CONTROL_SIZE),
                )
                ForecastModelBlock(
                    strings = strings,
                    selectedModel = uiState.selectedModel,
                    resolvedModel = uiState.resolvedModel,
                    label = arrangement.modelLabel,
                    showsBy = arrangement.showsBy,
                    age = ready?.age,
                    isOutdated = ready?.isOutdated == true,
                    onClick = onOpenModels,
                    width = widths.blockWidth(arrangement, room).dp,
                    captionScales = arrangement.captionScales,
                )
                ForecastRefreshButton(strings, uiState.canRefresh, uiState.isRefreshing, onClick = actions.onRefresh)
                actions.onOpenMap?.let { ForecastMapButton(strings, onClick = it) }
                actions.onClose?.let { ForecastCloseButton(strings.closeForecast, onClick = it) }
            }
        }
    }
}

/**
 * The views and the help button in a strip left of the chart, below [ForecastCompactBar]. Where the strip
 * is too low for help below the views, [onHelpPlacementChanged] learns that it went to the model list.
 */
@Composable
internal fun ForecastSideViews(
    uiState: ForecastUiState,
    strings: ForecastScreenStrings,
    actions: ForecastScreenActions,
    onOpenHelp: () -> Unit,
    modifier: Modifier = Modifier,
    onHelpPlacementChanged: (Boolean) -> Unit = {},
) {
    var stripHeight by remember { mutableIntStateOf(0) }
    var viewsHeight by remember { mutableIntStateOf(0) }
    // The views do not change with help, so the choice cannot flip back and forth.
    val helpHeight = with(LocalDensity.current) {
        (CONTROL_SIZE + SIDE_HELP_GAP + SIDE_VIEWS_PADDING * 2).roundToPx()
    }
    val isHelpHere = stripHeight == 0 || stripHeight - viewsHeight >= helpHeight
    val onPlacement by rememberUpdatedState(onHelpPlacementChanged)
    LaunchedEffect(isHelpHere) { onPlacement(isHelpHere) }
    Surface(
        modifier = modifier.fillMaxHeight().onSizeChanged { stripHeight = it.height },
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = ForecastControlsElevation,
    ) {
        Column(
            modifier = Modifier
                .width(SIDE_VIEWS_WIDTH)
                .verticalScroll(rememberScrollState())
                .padding(vertical = SIDE_VIEWS_PADDING),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            ForecastModeColumn(
                strings = strings,
                selectedMode = uiState.selectedForecastMode,
                onModeSelected = actions.onModeSelected,
                labels = fittingViewLabels(strings, SIDE_VIEWS_WIDTH.value - SIDE_VIEWS_BAND_PADDING_DP),
                modifier = Modifier
                    .fillMaxWidth()
                    .onSizeChanged { viewsHeight = it.height },
            )
            if (isHelpHere) {
                ForecastHelpButton(
                    strings = strings,
                    onClick = onOpenHelp,
                    enabled = uiState is ForecastReadyUiState,
                    modifier = Modifier.padding(top = SIDE_HELP_GAP),
                )
            }
        }
    }
}

@Composable
private fun PlaceAndDay(
    strings: ForecastScreenStrings,
    name: String,
    day: ForecastDayChipUiModel?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val dayText = day?.let { "${it.title} ${it.subtitle}" }
    val nameStyle = MaterialTheme.typography.titleSmall
    val dayStyle = MaterialTheme.typography.labelMedium
    // Two lines of a large font are higher than the buttons beside them: set tight, they take less from the chart.
    val isTight = with(LocalDensity.current) { nameStyle.lineHeight.toDp() + dayStyle.lineHeight.toDp() } > CONTROL_SIZE
    fun TextStyle.fitted() = if (isTight) copy(lineHeight = TextUnit.Unspecified) else this
    Column(
        modifier = modifier
            .testTag(ForecastTestTags.DAY_BUTTON)
            .clickable(onClickLabel = strings.chooseDay, role = Role.Button, onClick = onClick)
            .semantics { contentDescription = listOfNotNull(strings.chooseDay, name, dayText).joinToString() }
            .padding(start = 8.dp),
        verticalArrangement = Arrangement.Center,
    ) {
        // Like the name in the header: smaller before it is cut.
        BoxWithConstraints {
            val measurer = rememberTextMeasurer()
            val style = nameStyle.fitted()
            val room = constraints.maxWidth
            val fontSize = remember(measurer, name, style, room) { placeNameFontSize(measurer, name, style, room) }
            Text(
                text = name,
                style = style.copy(fontSize = fontSize),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        DayLine(day, dayStyle.fitted())
    }
}

/**
 * The chosen day: its title ("Today", "Sat") always whole, the date after it only where it fits whole,
 * then the arrow that opens the list.
 */
@Composable
private fun DayLine(day: ForecastDayChipUiModel?, style: TextStyle) {
    val color = MaterialTheme.colorScheme.onSurfaceVariant
    Layout(
        content = {
            Text(text = day?.title.orEmpty(), color = color, style = style, maxLines = 1, softWrap = false)
            Text(text = " ${day?.subtitle.orEmpty()}", color = color, style = style, maxLines = 1, softWrap = false)
            Icon(
                imageVector = Icons.Outlined.ArrowDropDown,
                contentDescription = null,
                tint = color,
                modifier = Modifier.size(16.dp),
            )
        },
    ) { measurables, constraints ->
        val loose = constraints.copy(minWidth = 0)
        val title = measurables[0].measure(loose)
        val (date, arrow) = measurables.drop(1).map { it.measure(loose.copy(maxWidth = Constraints.Infinity)) }
        val showsDate = title.width + date.width + arrow.width <= constraints.maxWidth
        val shown = listOfNotNull(title, date.takeIf { showsDate }, arrow)
        val height = shown.maxOf { it.height }
        layout(shown.sumOf { it.width }.coerceAtMost(constraints.maxWidth), height) {
            var x = 0
            shown.forEach { placeable ->
                placeable.placeRelative(x, (height - placeable.height) / 2)
                x += placeable.width
            }
        }
    }
}

/** What [ForecastCompactBar] has no room for. */
@Composable
internal fun ForecastDayList(
    uiState: ForecastUiState,
    dayChips: List<ForecastDayChipUiModel>,
    strings: ForecastScreenStrings,
    onOpenPlaceDialog: () -> Unit,
    onOpenPlaces: () -> Unit,
    onDateSelected: (String) -> Unit,
) {
    Column(modifier = Modifier.padding(start = 12.dp, end = 12.dp, bottom = 12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            ForecastFavoriteButton(
                strings = strings,
                isFavorite = uiState.selectedPlace?.isFavorite == true,
                onClick = onOpenPlaceDialog,
            )
            ForecastPlaceName(
                strings = strings,
                name = uiState.selectedPlace?.name ?: strings.title,
                style = MaterialTheme.typography.titleMedium,
                onClick = onOpenPlaces,
                contentPadding = PaddingValues(horizontal = 4.dp),
                modifier = Modifier.weight(1f).heightIn(min = CONTROL_SIZE),
            )
        }
        FlowRow(
            modifier = Modifier.padding(horizontal = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            dayChips.forEachIndexed { index, dayChip ->
                ForecastDayChip(dayChip, index, index == uiState.selectedDayIndex, onDateSelected)
            }
        }
    }
}

private val CONTROL_SIZE = HEADER_CONTROL_DP.dp

/** The name with the day keeps this much before the model button gives up its full name and "by". */
private const val COMPACT_NAME_MIN_DP = 120f

/** Wide enough for the view names of most languages under their icons. */
private val SIDE_VIEWS_WIDTH = 72.dp
private const val SIDE_VIEWS_BAND_PADDING_DP = 4f
private val SIDE_VIEWS_PADDING = 4.dp
private val SIDE_HELP_GAP = 4.dp

@Preview(showBackground = true, widthDp = 320)
@Preview(showBackground = true, widthDp = 430)
@Composable
private fun ForecastCompactBarPreview() {
    CloudbasePredictorTheme {
        ForecastCompactBar(
            uiState = ForecastPreviewData.readyState,
            dayChips = ForecastPreviewData.dayChips,
            strings = PreviewForecastScreenStrings,
            actions = previewForecastScreenActions,
            onOpenDays = {},
            onOpenPlaceDialog = {},
            onOpenModels = {},
        )
    }
}

@Preview(showBackground = true, heightDp = 340)
@Composable
private fun ForecastSideViewsPreview() {
    CloudbasePredictorTheme {
        ForecastSideViews(
            uiState = ForecastPreviewData.readyState,
            strings = PreviewForecastScreenStrings,
            actions = previewForecastScreenActions,
            onOpenHelp = {},
        )
    }
}

@Preview(showBackground = true, widthDp = 430)
@Composable
private fun ForecastDayListPreview() {
    CloudbasePredictorTheme {
        ForecastDayList(
            uiState = ForecastPreviewData.readyState,
            dayChips = ForecastPreviewData.dayChips,
            strings = PreviewForecastScreenStrings,
            onOpenPlaceDialog = {},
            onOpenPlaces = {},
            onDateSelected = {},
        )
    }
}
