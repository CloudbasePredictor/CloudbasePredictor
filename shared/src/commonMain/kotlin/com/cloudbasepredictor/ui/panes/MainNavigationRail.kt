@file:Suppress("FunctionNaming")

package com.cloudbasepredictor.ui.panes

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.cloudbasepredictor.ui.preview.ForecastPreviewData
import com.cloudbasepredictor.ui.screens.forecast.fittingFontSize
import com.cloudbasepredictor.ui.theme.CloudbasePredictorTheme

/**
 * The icons on the left of a wide window. [selected] holds the page alone (see [page]): beside the map
 * the forecast is the page and the map only a panel. The rail keeps [NAVIGATION_RAIL_WIDTH_DP] in every
 * language and at every font size, so the panes beside it get the room that [windowLayout] gives them;
 * a label too long for it shrinks. Every item is a selectable tab; where assistive technology does not
 * hear of that state, as on the web, [accessibleName] names the item with its state instead.
 */
@Composable
fun MainNavigationRail(
    label: (MainNavigationItem) -> String,
    selected: Set<MainNavigationItem>,
    onClick: (MainNavigationItem) -> Unit,
    modifier: Modifier = Modifier,
    accessibleName: ((label: String, selected: Boolean) -> String)? = null,
) {
    NavigationRail(
        modifier = modifier.fillMaxHeight().width(NAVIGATION_RAIL_WIDTH_DP.dp),
        containerColor = MaterialTheme.colorScheme.surfaceContainer,
    ) {
        // With the browser's own bars a phone can be too short even for this, so the rail scrolls.
        Column(
            modifier = Modifier.verticalScroll(rememberScrollState()),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            MainNavigationItem.entries.forEach { item ->
                val isSelected = item in selected
                val name = accessibleName?.invoke(label(item), isSelected)
                NavigationRailItem(
                    selected = isSelected,
                    onClick = { onClick(item) },
                    icon = { Icon(imageVector = item.icon, contentDescription = null) },
                    // The item hears only of its label, so a name of its own replaces the label's text.
                    label = {
                        RailLabel(
                            text = label(item),
                            modifier = if (name == null) {
                                Modifier
                            } else {
                                Modifier.clearAndSetSemantics { contentDescription = name }
                            },
                        )
                    },
                    modifier = Modifier.testTag(item.testTag),
                    colors = NavigationRailItemDefaults.colors(
                        selectedTextColor = MaterialTheme.colorScheme.onSurface,
                    ),
                    alwaysShowLabel = true,
                )
            }
        }
    }
}

/**
 * One line, at most [LABEL_MAX_WIDTH] wide: the largest size that fits, measured here because a line can
 * report itself wider than the box that TextAutoSize found for it. The smallest size is the same at every
 * font scale, so a long word at a large font stays whole.
 */
@Composable
private fun RailLabel(text: String, modifier: Modifier = Modifier) {
    val style = MaterialTheme.typography.labelMedium
    val density = LocalDensity.current
    val measurer = rememberTextMeasurer()
    val fontSize = remember(text, style, density, measurer) {
        val maxWidth = with(density) { LABEL_MAX_WIDTH.toPx() }
        fittingFontSize(
            maxSize = style.fontSize.value,
            minSize = MIN_LABEL_TEXT_SIZE_DP / density.fontScale,
            step = LABEL_FONT_SIZE_STEP,
        ) { size ->
            val line = measurer.measure(text, style.copy(fontSize = size.sp), softWrap = false, maxLines = 1)
            maxOf(line.size.width.toFloat(), line.getLineRight(0)) <= maxWidth
        }.sp
    }
    Text(text = text, style = style.copy(fontSize = fontSize), maxLines = 1, softWrap = false, modifier = modifier)
}

// The rail less the margins of an item.
private val LABEL_MAX_WIDTH = 72.dp
private const val MIN_LABEL_TEXT_SIZE_DP = 9f
private const val LABEL_FONT_SIZE_STEP = 0.25f

@Preview(showBackground = true, heightDp = 360)
@Composable
private fun MainNavigationRailPreview() {
    CloudbasePredictorTheme {
        MainNavigationRail(
            label = { it.name.lowercase() },
            selected = setOf(MainNavigationItem.FORECAST),
            onClick = {},
        )
    }
}

@Preview(name = "German at font 1.3", showBackground = true, heightDp = 420, fontScale = 1.3f)
@Composable
private fun MainNavigationRailGermanPreview() {
    CloudbasePredictorTheme {
        MainNavigationRail(
            label = { ForecastPreviewData.germanNavigationLabels.getValue(it) },
            selected = setOf(MainNavigationItem.FORECAST),
            onClick = {},
        )
    }
}
