@file:Suppress("FunctionNaming")

package com.cloudbasepredictor.ui.screens.forecast

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ProvideTextStyle
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.boundsInParent
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.cloudbasepredictor.ui.preview.ForecastPreviewData
import com.cloudbasepredictor.ui.theme.CloudbasePredictorTheme
import kotlin.math.roundToInt
import kotlinx.coroutines.flow.first

/** The days in one row, which scrolls to a newly selected day. */
@Composable
internal fun ForecastDatePicker(
    dayChips: List<ForecastDayChipUiModel>,
    selectedDayIndex: Int,
    onDateSelected: (String) -> Unit,
    modifier: Modifier = Modifier,
    scrollState: ScrollState = rememberScrollState(),
) {
    var selectedChipBounds by remember { mutableStateOf<Pair<Int, Rect>?>(null) }
    val edgePx = with(LocalDensity.current) { ROW_EDGE.toPx() }
    LaunchedEffect(selectedDayIndex, selectedDayIndex in dayChips.indices) {
        if (selectedDayIndex !in dayChips.indices) return@LaunchedEffect
        val (_, chip) = snapshotFlow { selectedChipBounds.takeIf { scrollState.viewportSize > 0 } }
            .first { it?.first == selectedDayIndex } ?: return@LaunchedEffect
        // The bounds start after the edge of the row; the chip keeps the same distance from both ends.
        val lowest = (edgePx + chip.right + edgePx).roundToInt() - scrollState.viewportSize
        val highest = chip.left.roundToInt()
        val target = scrollState.value.coerceAtLeast(lowest).coerceAtMost(highest)
        if (target != scrollState.value) scrollState.animateScrollTo(target)
    }

    Surface(
        modifier = modifier,
        tonalElevation = 3.dp,
        shadowElevation = 3.dp,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(scrollState)
                .padding(horizontal = ROW_EDGE, vertical = 7.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            dayChips.forEachIndexed { index, dayChip ->
                val isSelected = index == selectedDayIndex
                ForecastDayChip(
                    dayChip = dayChip,
                    index = index,
                    selected = isSelected,
                    onDateSelected = onDateSelected,
                    modifier = if (isSelected) {
                        Modifier.onPlaced { selectedChipBounds = index to it.boundsInParent() }
                    } else {
                        Modifier
                    },
                )
            }
        }
    }
}

/**
 * One day. [compact] keeps half the side padding of a filter chip, so three days fit in a row of the
 * column beside the chart.
 */
@Composable
internal fun ForecastDayChip(
    dayChip: ForecastDayChipUiModel,
    index: Int,
    selected: Boolean,
    onDateSelected: (String) -> Unit,
    modifier: Modifier = Modifier,
    compact: Boolean = false,
) {
    val label = @Composable {
        Column {
            Text(text = dayChip.title, maxLines = 1, softWrap = false)
            Text(
                text = dayChip.subtitle,
                style = MaterialTheme.typography.labelSmall,
                maxLines = 1,
                softWrap = false,
            )
        }
    }
    val chipModifier = Modifier.testTag("${ForecastTestTags.DAY_CHIP_PREFIX}$index").keepsFocus(dayChip.date)
    ForecastFoehnMarkedChip(
        mark = dayChip.foehnMark,
        index = index,
        modifier = modifier,
        compact = compact,
        tenths = dayChip.foehnTenths,
    ) {
        if (!compact) {
            FilterChip(
                selected = selected,
                onClick = { onDateSelected(dayChip.date) },
                modifier = chipModifier,
                label = label,
            )
        } else {
            val colors = MaterialTheme.colorScheme
            Surface(
                selected = selected,
                onClick = { onDateSelected(dayChip.date) },
                modifier = chipModifier.semantics { role = Role.Checkbox },
                shape = FilterChipDefaults.shape,
                color = if (selected) colors.secondaryContainer else Color.Transparent,
                contentColor = if (selected) colors.onSecondaryContainer else colors.onSurfaceVariant,
                border = if (selected) null else BorderStroke(1.dp, colors.outlineVariant),
            ) {
                ProvideTextStyle(MaterialTheme.typography.labelLarge) {
                    Box(
                        modifier = Modifier
                            .defaultMinSize(minHeight = FilterChipDefaults.Height)
                            .padding(horizontal = 8.dp),
                        contentAlignment = Alignment.CenterStart,
                    ) { label() }
                }
            }
        }
    }
}

private val ROW_EDGE = 16.dp

@Preview(showBackground = true, widthDp = 420)
@Composable
private fun ForecastDatePickerPreview() {
    CloudbasePredictorTheme {
        ForecastDatePicker(
            dayChips = ForecastPreviewData.dayChips,
            selectedDayIndex = 2,
            onDateSelected = {},
        )
    }
}
