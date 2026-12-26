@file:Suppress("FunctionNaming", "LongParameterList")

package com.cloudbasepredictor.ui.screens.forecast

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Air
import androidx.compose.material.icons.outlined.ArrowUpward
import androidx.compose.material.icons.outlined.Cloud
import androidx.compose.material.icons.outlined.WbSunny
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.cloudbasepredictor.model.ForecastMode
import com.cloudbasepredictor.ui.preview.PreviewForecastScreenStrings
import com.cloudbasepredictor.ui.screens.forecast.ForecastTestTags.CLOUD_MODE_TAB
import com.cloudbasepredictor.ui.screens.forecast.ForecastTestTags.STUVE_MODE_TAB
import com.cloudbasepredictor.ui.screens.forecast.ForecastTestTags.THERMIC_MODE_TAB
import com.cloudbasepredictor.ui.screens.forecast.ForecastTestTags.WIND_MODE_TAB
import com.cloudbasepredictor.ui.theme.CloudbasePredictorTheme

/**
 * The four views side by side, or in rows of [columns]; they share the width they get and name themselves
 * as [labels] says. [rowHeight] is the least height of a row: names under the icons get 56 dp by default,
 * where 48 dp holds them just as well and the height is short.
 */
@Composable
internal fun ForecastModePicker(
    strings: ForecastScreenStrings,
    selectedMode: ForecastMode,
    onModeSelected: (ForecastMode) -> Unit,
    modifier: Modifier = Modifier,
    labels: ForecastViewLabels = ForecastViewLabels.NONE,
    columns: Int = ForecastModeOrder.size,
    rowHeight: Dp = labels.minRowHeight,
) {
    // The band behind is a little lower than the items, so each keeps its whole touch height.
    Box(modifier = modifier.heightIn(min = rowHeight)) {
        Box(
            modifier = Modifier
                .matchParentSize()
                .padding(vertical = 2.dp)
                .background(MaterialTheme.colorScheme.surfaceContainerHigh, ModeBandShape),
        )
        Column {
            ForecastModeOrder.chunked(columns).forEach { row ->
                Row {
                    row.forEach { mode ->
                        ForecastModePickerItem(
                            strings = strings,
                            mode = mode,
                            selected = mode == selectedMode,
                            labels = labels,
                            onClick = { onModeSelected(mode) },
                            modifier = Modifier.weight(1f).heightIn(min = rowHeight),
                        )
                    }
                }
            }
        }
    }
}

/** The four views one above the other, each with its name under the icon, for the strip beside a chart. */
@Composable
internal fun ForecastModeColumn(
    strings: ForecastScreenStrings,
    selectedMode: ForecastMode,
    onModeSelected: (ForecastMode) -> Unit,
    modifier: Modifier = Modifier,
    labels: ForecastViewLabels = ForecastViewLabels.UNDER,
) {
    Column(
        modifier = modifier
            .padding(horizontal = 2.dp)
            .background(MaterialTheme.colorScheme.surfaceContainerHigh, ModeBandShape),
    ) {
        ForecastModeOrder.forEach { mode ->
            ForecastModePickerItem(
                strings = strings,
                mode = mode,
                selected = mode == selectedMode,
                labels = labels,
                onClick = { onModeSelected(mode) },
                modifier = Modifier.fillMaxWidth().heightIn(min = labels.minRowHeight),
            )
        }
    }
}

private val ModeBandShape = RoundedCornerShape(16.dp)

@Composable
private fun ForecastModePickerItem(
    strings: ForecastScreenStrings,
    mode: ForecastMode,
    selected: Boolean,
    labels: ForecastViewLabels,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val backgroundColor = if (selected) MaterialTheme.colorScheme.secondaryContainer else Color.Transparent
    val tintColor = if (selected) {
        MaterialTheme.colorScheme.onSecondaryContainer
    } else {
        MaterialTheme.colorScheme.onSurfaceVariant
    }
    val shape = RoundedCornerShape(14.dp)

    Box(
        modifier = modifier
            .testTag(mode.testTag)
            .keepsFocus(mode)
            .clip(shape)
            .clickable(onClick = onClick)
            .semantics {
                this.role = Role.RadioButton
                this.selected = selected
            }
            .padding(horizontal = 2.dp, vertical = 4.dp)
            .background(backgroundColor, shape)
            .padding(horizontal = 2.dp),
        contentAlignment = Alignment.Center,
    ) {
        val icon = @Composable {
            Icon(imageVector = mode.icon, contentDescription = strings.modeName(mode, selected), tint = tintColor)
        }
        // The icon carries the name for screen readers; the label only shows it.
        val label = @Composable { style: TextStyle ->
            Text(
                text = strings.modeLabel(mode),
                style = style,
                color = tintColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center,
                modifier = Modifier.clearAndSetSemantics {},
            )
        }
        when (labels) {
            ForecastViewLabels.NONE -> icon()
            ForecastViewLabels.BESIDE -> Row(verticalAlignment = Alignment.CenterVertically) {
                icon()
                Spacer(modifier = Modifier.width(VIEW_ICON_LABEL_GAP))
                label(viewLabelStyle(small = false))
            }
            ForecastViewLabels.UNDER, ForecastViewLabels.UNDER_SMALL -> Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                icon()
                label(viewLabelStyle(small = labels == ForecastViewLabels.UNDER_SMALL))
            }
        }
    }
}

/** The style of the view names; [small] for the narrowest rows. */
@Composable
internal fun viewLabelStyle(small: Boolean): TextStyle = MaterialTheme.typography.labelMedium.let {
    if (small) it.copy(fontSize = SMALL_LABEL_SIZE, lineHeight = SMALL_LABEL_LINE_HEIGHT) else it
}

/**
 * The first of [choices] for which a view [segmentWidth] dp wide has room for the longest name; none where
 * no choice has. By default names under the icons, else smaller.
 */
@Composable
internal fun fittingViewLabels(
    strings: ForecastScreenStrings,
    segmentWidth: Float,
    choices: List<ForecastViewLabels> = listOf(ForecastViewLabels.UNDER, ForecastViewLabels.UNDER_SMALL),
): ForecastViewLabels {
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    val styles = choices.map { it to viewLabelStyle(small = it == ForecastViewLabels.UNDER_SMALL) }
    return styles.firstOrNull { (labels, style) ->
        val widest = ForecastModeOrder.maxOf { mode ->
            with(density) { measurer.measure(strings.modeLabel(mode), style, maxLines = 1).size.width.toDp().value }
        }
        viewSegmentWidth(labels, widest) <= segmentWidth
    }?.first ?: ForecastViewLabels.NONE
}

/** The width one view needs to show its icon and [labelWidth] of name as [labels] says, in dp. */
internal fun viewSegmentWidth(labels: ForecastViewLabels, labelWidth: Float): Float = maxOf(
    HEADER_CONTROL_DP,
    when (labels) {
        ForecastViewLabels.NONE -> 0f
        ForecastViewLabels.BESIDE -> VIEW_ICON_DP + VIEW_ICON_LABEL_GAP.value + labelWidth + VIEW_BESIDE_PADDING_DP
        ForecastViewLabels.UNDER, ForecastViewLabels.UNDER_SMALL -> labelWidth + VIEW_UNDER_PADDING_DP
    },
)

private val ForecastViewLabels.minRowHeight: Dp
    get() = when (this) {
        ForecastViewLabels.UNDER, ForecastViewLabels.UNDER_SMALL -> 56.dp
        ForecastViewLabels.BESIDE, ForecastViewLabels.NONE -> 48.dp
    }

internal val ForecastModeOrder =
    listOf(ForecastMode.STUVE, ForecastMode.WIND, ForecastMode.THERMIC, ForecastMode.CLOUD)

private val ForecastMode.icon: ImageVector
    get() = when (this) {
        ForecastMode.STUVE -> Icons.Outlined.WbSunny
        ForecastMode.WIND -> Icons.Outlined.Air
        ForecastMode.THERMIC -> Icons.Outlined.ArrowUpward
        ForecastMode.CLOUD -> Icons.Outlined.Cloud
    }

private val ForecastMode.testTag: String
    get() = when (this) {
        ForecastMode.STUVE -> STUVE_MODE_TAB
        ForecastMode.WIND -> WIND_MODE_TAB
        ForecastMode.THERMIC -> THERMIC_MODE_TAB
        ForecastMode.CLOUD -> CLOUD_MODE_TAB
    }

private const val VIEW_ICON_DP = 24f
private val VIEW_ICON_LABEL_GAP = 6.dp

// The item, its selection background and the band each keep a few dp on both sides.
private const val VIEW_UNDER_PADDING_DP = 12f
private const val VIEW_BESIDE_PADDING_DP = 28f

private val SMALL_LABEL_SIZE = 10.5.sp
private val SMALL_LABEL_LINE_HEIGHT = 14.sp

@Preview(showBackground = true, widthDp = 192)
@Composable
private fun ForecastModePickerPreview() {
    CloudbasePredictorTheme {
        ForecastModePicker(
            strings = PreviewForecastScreenStrings,
            selectedMode = ForecastMode.CLOUD,
            onModeSelected = {},
        )
    }
}

@Preview(showBackground = true, widthDp = 260)
@Composable
private fun ForecastModePickerLabelsUnderPreview() {
    CloudbasePredictorTheme {
        ForecastModePicker(
            strings = PreviewForecastScreenStrings,
            selectedMode = ForecastMode.WIND,
            onModeSelected = {},
            labels = ForecastViewLabels.UNDER,
        )
    }
}

@Preview(showBackground = true, widthDp = 420)
@Composable
private fun ForecastModePickerLabelsBesidePreview() {
    CloudbasePredictorTheme {
        ForecastModePicker(
            strings = PreviewForecastScreenStrings,
            selectedMode = ForecastMode.THERMIC,
            onModeSelected = {},
            labels = ForecastViewLabels.BESIDE,
        )
    }
}

@Preview(showBackground = true, widthDp = 72, heightDp = 300)
@Composable
private fun ForecastModeColumnPreview() {
    CloudbasePredictorTheme {
        ForecastModeColumn(
            strings = PreviewForecastScreenStrings,
            selectedMode = ForecastMode.STUVE,
            onModeSelected = {},
        )
    }
}
