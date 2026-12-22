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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.cloudbasepredictor.R
import com.cloudbasepredictor.model.ForecastMode
import com.cloudbasepredictor.ui.screens.forecast.ForecastTestTags.CLOUD_MODE_TAB
import com.cloudbasepredictor.ui.screens.forecast.ForecastTestTags.STUVE_MODE_TAB
import com.cloudbasepredictor.ui.screens.forecast.ForecastTestTags.THERMIC_MODE_TAB
import com.cloudbasepredictor.ui.screens.forecast.ForecastTestTags.WIND_MODE_TAB
import com.cloudbasepredictor.ui.theme.CloudbasePredictorTheme

@Composable
internal fun ForecastModePicker(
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
            ForecastModePickerItem(
                icon = Icons.Outlined.WbSunny,
                contentDescription = stringResource(R.string.cd_mode_stuve),
                testTag = STUVE_MODE_TAB,
                selected = selectedMode == ForecastMode.STUVE,
                modifier = Modifier.weight(1f),
                onClick = { onModeSelected(ForecastMode.STUVE) },
            )
            ForecastModePickerItem(
                icon = Icons.Outlined.Air,
                contentDescription = stringResource(R.string.cd_mode_wind),
                testTag = WIND_MODE_TAB,
                selected = selectedMode == ForecastMode.WIND,
                modifier = Modifier.weight(1f),
                onClick = { onModeSelected(ForecastMode.WIND) },
            )
            ForecastModePickerItem(
                icon = Icons.Outlined.ArrowUpward,
                contentDescription = stringResource(R.string.cd_mode_thermic),
                testTag = THERMIC_MODE_TAB,
                selected = selectedMode == ForecastMode.THERMIC,
                modifier = Modifier.weight(1f),
                onClick = { onModeSelected(ForecastMode.THERMIC) },
            )
            ForecastModePickerItem(
                icon = Icons.Outlined.Cloud,
                contentDescription = stringResource(R.string.cd_mode_cloud),
                testTag = CLOUD_MODE_TAB,
                selected = selectedMode == ForecastMode.CLOUD,
                modifier = Modifier.weight(1f),
                onClick = { onModeSelected(ForecastMode.CLOUD) },
            )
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

@Preview(showBackground = true, widthDp = 192)
@Composable
@Suppress("FunctionNaming")
private fun ForecastModePickerPreview() {
    CloudbasePredictorTheme {
        ForecastModePicker(
            selectedMode = ForecastMode.CLOUD,
            onModeSelected = {},
        )
    }
}
