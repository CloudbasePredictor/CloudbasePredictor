@file:Suppress("FunctionNaming")

package com.cloudbasepredictor.ui.screens.forecast

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.tooling.preview.Preview
import com.cloudbasepredictor.ui.preview.PreviewForecastScreenStrings
import com.cloudbasepredictor.ui.theme.CloudbasePredictorTheme

/** Opens the help of the shown chart; it waits, disabled, while there is no chart, so the header keeps still. */
@Composable
internal fun ForecastHelpButton(
    strings: ForecastScreenStrings,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    IconButton(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier.testTag(ForecastTestTags.HELP_BUTTON).keepsFocus(FocusKey.HELP),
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
            formatDateTime = platform.rememberDateTimeFormat(),
            foehnStrings = strings.foehn,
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
