@file:Suppress("FunctionNaming")

package com.cloudbasepredictor.web.forecast

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LocalMinimumInteractiveComponentSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.cloudbasepredictor.model.ForecastMode
import com.cloudbasepredictor.ui.preview.ForecastPreviewData
import com.cloudbasepredictor.ui.theme.CloudbasePredictorTheme
import com.cloudbasepredictor.ui.screens.forecast.ForecastHelpContent
import com.cloudbasepredictor.ui.screens.forecast.ForecastReadyUiState
import com.cloudbasepredictor.ui.screens.forecast.forecastHelpTitle
import com.cloudbasepredictor.web.WebOverlay
import com.cloudbasepredictor.web.i18n.LocalWebStrings

/** Opens the chart help. As tall as the mode picker beside it, so the chart keeps its height. */
@Composable
internal fun WebForecastHelpButton(onClick: () -> Unit, modifier: Modifier = Modifier) {
    CompositionLocalProvider(LocalMinimumInteractiveComponentSize provides Dp.Unspecified) {
        IconButton(
            onClick = onClick,
            modifier = modifier.size(HelpButtonSize),
            colors = IconButtonDefaults.iconButtonColors(
                containerColor = MaterialTheme.colorScheme.secondaryContainer,
                contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
            ),
        ) {
            Icon(
                imageVector = Icons.Outlined.Info,
                contentDescription = LocalWebStrings.current.openForecastHelp,
            )
        }
    }
}

/** Help for the selected chart: the content is shared with Android's help dialog. */
@Composable
internal fun WebForecastHelpDialog(
    uiState: ForecastReadyUiState,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val strings = LocalWebStrings.current
    WebOverlay(onDismiss = onDismiss, modifier = modifier) {
        Text(
            text = forecastHelpTitle(uiState.selectedForecastMode, strings.forecastHelp),
            modifier = Modifier.semantics { heading() },
            style = MaterialTheme.typography.headlineSmall,
        )
        ForecastHelpContent(
            uiState = uiState,
            strings = strings.forecastHelp,
            formatDateTime = ::formatLocalDateTime,
            modifier = Modifier.weight(1f, fill = false).fillMaxWidth(),
        )
        TextButton(onClick = onDismiss, modifier = Modifier.align(Alignment.End)) {
            Text(strings.actionClose)
        }
    }
}

/** Date and time in the browser's time zone, in the format of Android's help dialog. */
internal expect fun formatLocalDateTime(timestampMillis: Long): String

private val HelpButtonSize = 44.dp

@Preview(name = "Web forecast help button", showBackground = true)
@Composable
private fun WebForecastHelpButtonPreview() {
    CloudbasePredictorTheme {
        WebForecastHelpButton(onClick = {})
    }
}

@Preview(name = "Web forecast help", showBackground = true, widthDp = 360, heightDp = 600)
@Composable
private fun WebForecastHelpDialogPreview() {
    CloudbasePredictorTheme {
        WebForecastHelpDialog(
            uiState = ForecastPreviewData.stateForMode(ForecastMode.STUVE),
            onDismiss = {},
        )
    }
}
