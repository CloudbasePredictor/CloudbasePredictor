@file:Suppress("FunctionNaming", "LongParameterList")

package com.cloudbasepredictor.ui.screens.forecast

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Air
import androidx.compose.material.icons.outlined.ArrowUpward
import androidx.compose.material.icons.outlined.Cloud
import androidx.compose.material.icons.outlined.WbSunny
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.cloudbasepredictor.model.ForecastMode
import com.cloudbasepredictor.ui.screens.forecast.ForecastTestTags.CLOUD_MODE_TAB
import com.cloudbasepredictor.ui.screens.forecast.ForecastTestTags.STUVE_MODE_TAB
import com.cloudbasepredictor.ui.screens.forecast.ForecastTestTags.THERMIC_MODE_TAB
import com.cloudbasepredictor.ui.screens.forecast.ForecastTestTags.WIND_MODE_TAB
import com.cloudbasepredictor.ui.preview.PreviewForecastScreenStrings
import com.cloudbasepredictor.ui.theme.CloudbasePredictorTheme

@Composable
internal fun ForecastModePicker(
    strings: ForecastScreenStrings,
    selectedMode: ForecastMode,
    onModeSelected: (ForecastMode) -> Unit,
    modifier: Modifier = Modifier,
) {
    // The items are taller than the bar behind them, so each keeps a 48 dp touch height.
    Box(modifier = modifier.height(48.dp)) {
        Surface(
            modifier = Modifier
                .matchParentSize()
                .padding(vertical = 2.dp),
            shape = RoundedCornerShape(16.dp),
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
        ) {}
        Row {
            ForecastModeOrder.forEach { mode ->
                val selected = mode == selectedMode
                ForecastModePickerItem(
                    icon = mode.icon,
                    contentDescription = strings.modeName(mode, selected),
                    testTag = mode.testTag,
                    selected = selected,
                    modifier = Modifier.weight(1f),
                    onClick = { onModeSelected(mode) },
                )
            }
        }
    }
}

@Composable
private fun ForecastModePickerItem(
    icon: ImageVector,
    contentDescription: String,
    testTag: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val backgroundColor = if (selected) {
        MaterialTheme.colorScheme.secondaryContainer
    } else {
        Color.Transparent
    }
    val tintColor = if (selected) {
        MaterialTheme.colorScheme.onSecondaryContainer
    } else {
        MaterialTheme.colorScheme.onSurfaceVariant
    }

    Box(
        modifier = modifier
            .testTag(testTag)
            .fillMaxHeight()
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .semantics {
                this.role = Role.RadioButton
                this.selected = selected
            }
            .padding(horizontal = 2.dp, vertical = 4.dp)
            .background(backgroundColor, RoundedCornerShape(14.dp)),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = tintColor,
        )
    }
}

private val ForecastModeOrder =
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
