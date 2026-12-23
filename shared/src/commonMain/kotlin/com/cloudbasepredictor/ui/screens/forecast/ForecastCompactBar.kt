@file:Suppress("FunctionNaming", "LongParameterList")

package com.cloudbasepredictor.ui.screens.forecast

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ArrowDropDown
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.cloudbasepredictor.ui.preview.ForecastPreviewData
import com.cloudbasepredictor.ui.preview.PreviewForecastScreenStrings
import com.cloudbasepredictor.ui.preview.previewForecastScreenActions
import com.cloudbasepredictor.ui.theme.CloudbasePredictorTheme

/**
 * The controls of [ForecastTopBar] and [ForecastDatePicker] in one low row. The name with the shown day
 * opens [ForecastDayList], which leads to the other days and to the dialog of the place.
 */
@Composable
internal fun ForecastCompactBar(
    uiState: ForecastUiState,
    dayChips: List<ForecastDayChipUiModel>,
    strings: ForecastScreenStrings,
    actions: ForecastScreenActions,
    onOpenDays: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = ForecastControlsElevation,
    ) {
        Row(
            modifier = Modifier
                .windowInsetsPadding(WindowInsets.statusBars)
                .padding(horizontal = 4.dp, vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            ForecastModePicker(
                strings = strings,
                selectedMode = uiState.selectedForecastMode,
                onModeSelected = actions.onModeSelected,
                modifier = Modifier.width(MODE_PICKER_WIDTH),
            )
            PlaceAndDay(
                strings = strings,
                name = uiState.selectedPlace?.name ?: strings.title,
                day = dayChips.getOrNull(uiState.selectedDayIndex),
                onClick = onOpenDays,
                modifier = Modifier.weight(1f).height(CONTROL_SIZE),
            )
            ForecastRefreshButton(strings, uiState.canRefresh, uiState.isRefreshing, onClick = actions.onRefresh)
            actions.onClose?.let { ForecastCloseButton(strings.closeForecast, onClick = it) }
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
    Column(
        modifier = modifier
            .testTag(ForecastTestTags.DAY_BUTTON)
            .clickable(onClickLabel = strings.chooseDay, role = Role.Button, onClick = onClick)
            .semantics { contentDescription = listOfNotNull(strings.chooseDay, name, dayText).joinToString() }
            .padding(start = 8.dp),
        verticalArrangement = Arrangement.Center,
    ) {
        Text(
            text = name,
            style = MaterialTheme.typography.titleSmall,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = dayText.orEmpty(),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.labelMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false),
            )
            Icon(
                imageVector = Icons.Outlined.ArrowDropDown,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(16.dp),
            )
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
                onClick = onOpenPlaceDialog,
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

private val CONTROL_SIZE = 48.dp

/** Four views as narrow as on the narrowest phone, so that the name keeps some room. */
private val MODE_PICKER_WIDTH = 168.dp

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
            onDateSelected = {},
        )
    }
}
