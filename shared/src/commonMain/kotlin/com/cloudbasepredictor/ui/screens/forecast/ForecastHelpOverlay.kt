@file:Suppress("FunctionNaming")

package com.cloudbasepredictor.ui.screens.forecast

import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.cloudbasepredictor.ui.preview.PreviewForecastScreenStrings
import com.cloudbasepredictor.ui.theme.CloudbasePredictorTheme

@Composable
internal fun ForecastHelpButton(
    strings: ForecastScreenStrings,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    FloatingActionButton(
        onClick = onClick,
        modifier = modifier
            .size(48.dp)
            .testTag(ForecastTestTags.HELP_BUTTON),
        containerColor = MaterialTheme.colorScheme.secondaryContainer,
        contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
    ) {
        Icon(
            imageVector = Icons.Outlined.Info,
            contentDescription = strings.openHelp,
        )
    }
}

/** Help for the selected chart. */
@Composable
internal fun ForecastHelpDialog(
    uiState: ForecastReadyUiState,
    strings: ForecastScreenStrings,
    platform: ForecastScreenPlatform,
    onDismiss: () -> Unit,
) {
    platform.Dialog(
        title = forecastHelpTitle(uiState.selectedForecastMode, strings.help),
        onDismiss = onDismiss,
        confirmActions = {
            TextButton(onClick = onDismiss) { Text(text = strings.close) }
        },
        dismissAction = null,
    ) {
        ForecastHelpContent(
            uiState = uiState,
            strings = strings.help,
            formatDateTime = platform::formatDateTime,
        )
    }
}

@Preview(name = "Forecast help button", showBackground = true)
@Composable
private fun ForecastHelpButtonPreview() {
    CloudbasePredictorTheme {
        ForecastHelpButton(strings = PreviewForecastScreenStrings, onClick = {})
    }
}
