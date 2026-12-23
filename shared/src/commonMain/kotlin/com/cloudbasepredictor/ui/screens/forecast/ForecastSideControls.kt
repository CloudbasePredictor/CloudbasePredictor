@file:Suppress("FunctionNaming")

package com.cloudbasepredictor.ui.screens.forecast

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.cloudbasepredictor.ui.preview.ForecastPreviewData
import com.cloudbasepredictor.ui.preview.PreviewForecastScreenStrings
import com.cloudbasepredictor.ui.preview.previewForecastScreenActions
import com.cloudbasepredictor.ui.theme.CloudbasePredictorTheme

/** The controls of [ForecastTopBar] and [ForecastDatePicker] in a column beside the chart. */
@Composable
internal fun ForecastSideControls(
    uiState: ForecastUiState,
    dayChips: List<ForecastDayChipUiModel>,
    strings: ForecastScreenStrings,
    actions: ForecastScreenActions,
    onOpenPlaceDialog: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier.width(SIDE_CONTROLS_WIDTH).fillMaxHeight(),
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = ForecastControlsElevation,
    ) {
        Column(
            modifier = Modifier
                .windowInsetsPadding(WindowInsets.statusBars)
                .verticalScroll(rememberScrollState())
                .padding(4.dp),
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
                    onClick = onOpenPlaceDialog,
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
            ForecastModePicker(
                strings = strings,
                selectedMode = uiState.selectedForecastMode,
                onModeSelected = actions.onModeSelected,
                modifier = Modifier.fillMaxWidth(),
            )
            FlowRow(
                modifier = Modifier.padding(horizontal = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                dayChips.forEachIndexed { index, dayChip ->
                    ForecastDayChip(dayChip, index, index == uiState.selectedDayIndex, actions.onDateSelected)
                }
            }
        }
    }
}

private val SIDE_CONTROLS_WIDTH = 216.dp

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
        )
    }
}
