@file:Suppress("FunctionNaming")

package com.cloudbasepredictor.ui.screens.forecast

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.cloudbasepredictor.ui.preview.ForecastPreviewData
import com.cloudbasepredictor.ui.preview.PreviewForecastScreenStrings
import com.cloudbasepredictor.ui.preview.previewForecastScreenActions
import com.cloudbasepredictor.ui.theme.CloudbasePredictorTheme

/** The controls of [ForecastTopBar] and [ForecastDatePicker] in a column beside the chart. */
@Suppress("LongMethod")
@Composable
internal fun ForecastSideControls(
    uiState: ForecastUiState,
    dayChips: List<ForecastDayChipUiModel>,
    strings: ForecastScreenStrings,
    actions: ForecastScreenActions,
    onOpenPlaceDialog: () -> Unit,
    onOpenPlaces: () -> Unit,
    onOpenModels: () -> Unit,
    onOpenHelp: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val ready = uiState as? ForecastReadyUiState
    Surface(
        modifier = modifier.width(SIDE_CONTROLS_WIDTH).fillMaxHeight(),
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = ForecastControlsElevation,
    ) {
        Column(
            modifier = Modifier
                .windowInsetsPadding(WindowInsets.statusBars)
                .verticalScroll(rememberScrollState())
                .padding(COLUMN_PADDING),
        ) {
            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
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
                    modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                )
                ForecastRefreshButton(
                    strings = strings,
                    enabled = uiState.canRefresh,
                    isRefreshing = uiState.isRefreshing,
                    onClick = actions.onRefresh,
                )
            }
            val innerWidth = SIDE_CONTROLS_WIDTH - COLUMN_PADDING * 2
            // Four in a row of this column would have no room for their names, so two rows of two do, each
            // only as high as a touch target, to leave the height to the days.
            ForecastModePicker(
                strings = strings,
                selectedMode = uiState.selectedForecastMode,
                onModeSelected = actions.onModeSelected,
                labels = fittingViewLabels(strings, innerWidth.value / GRID_COLUMNS, GRID_LABELS),
                columns = GRID_COLUMNS,
                rowHeight = HEADER_CONTROL_DP.dp,
                modifier = Modifier.fillMaxWidth(),
            )
            val widths = rememberForecastHeaderWidths(
                strings = strings,
                name = uiState.selectedPlace?.name ?: strings.title,
                nameStyle = MaterialTheme.typography.titleMedium,
                selectedModel = uiState.selectedModel,
                resolvedModel = uiState.resolvedModel,
                age = ready?.age,
                isOutdated = ready?.isOutdated == true,
                available = innerWidth,
                placeButtons = 1,
            )
            val room = widths.available - HEADER_CONTROL_DP - HEADER_GAP_DP
            val arrangement = widths.modelBlockArrangement(room)
            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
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
                Spacer(modifier = Modifier.weight(1f))
                ForecastHelpButton(strings = strings, onClick = onOpenHelp, enabled = ready != null)
            }
            // Compact days fit three to a row here; the chosen one is scrolled into sight when the column
            // opens, for example after the phone was turned, and whenever another one is chosen.
            // Foehn marks reach above their chips: room for them under the model credit and between rows.
            val markRoom = if (dayChips.any { it.foehnMark != null }) FOEHN_DAY_MARK_OVERHANG else 0.dp
            FlowRow(
                modifier = Modifier.padding(start = 4.dp, end = 4.dp, top = markRoom),
                horizontalArrangement = Arrangement.spacedBy(DAY_CHIP_GAP),
                verticalArrangement = Arrangement.spacedBy(markRoom),
            ) {
                dayChips.forEachIndexed { index, dayChip ->
                    val isSelected = index == uiState.selectedDayIndex
                    val requester = remember { BringIntoViewRequester() }
                    LaunchedEffect(isSelected) { if (isSelected) requester.bringIntoView() }
                    ForecastDayChip(
                        dayChip = dayChip,
                        index = index,
                        selected = isSelected,
                        onDateSelected = actions.onDateSelected,
                        modifier = Modifier.bringIntoViewRequester(requester),
                        compact = true,
                    )
                }
            }
        }
    }
}

private val SIDE_CONTROLS_WIDTH = 216.dp
private val COLUMN_PADDING = 4.dp
private val DAY_CHIP_GAP = 6.dp
private const val GRID_COLUMNS = 2
private val GRID_LABELS = listOf(ForecastViewLabels.BESIDE, ForecastViewLabels.UNDER, ForecastViewLabels.UNDER_SMALL)

@Preview(showBackground = true, heightDp = 360)
@Composable
private fun ForecastSideControlsPreview() {
    CloudbasePredictorTheme {
        ForecastSideControls(
            uiState = ForecastPreviewData.readyState,
            dayChips = ForecastPreviewData.dayChips,
            strings = PreviewForecastScreenStrings,
            actions = previewForecastScreenActions,
            onOpenPlaceDialog = {},
            onOpenPlaces = {},
            onOpenModels = {},
            onOpenHelp = {},
        )
    }
}
