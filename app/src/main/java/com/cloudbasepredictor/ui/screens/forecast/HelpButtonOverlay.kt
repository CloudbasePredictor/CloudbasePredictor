package com.cloudbasepredictor.ui.screens.forecast

import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.cloudbasepredictor.R
import com.cloudbasepredictor.model.ForecastMode
import com.cloudbasepredictor.ui.preview.PreviewData
import com.cloudbasepredictor.ui.screens.forecast.ForecastTestTags.HELP_BUTTON
import com.cloudbasepredictor.ui.theme.CloudbasePredictorTheme
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
internal fun HelpButtonOverlay(
    uiState: ForecastReadyUiState,
    modifier: Modifier = Modifier,
) {
    var isDialogVisible by rememberSaveable { mutableStateOf(false) }

    FloatingActionButton(
        onClick = { isDialogVisible = true },
        modifier = modifier
            .size(48.dp)
            .testTag(HELP_BUTTON),
        containerColor = MaterialTheme.colorScheme.secondaryContainer,
        contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
    ) {
        Icon(
            imageVector = Icons.Outlined.Info,
            contentDescription = stringResource(R.string.cd_open_forecast_help),
        )
    }

    if (isDialogVisible) {
        val helpStrings = forecastHelpStrings()
        AlertDialog(
            onDismissRequest = { isDialogVisible = false },
            title = {
                Text(text = forecastHelpTitle(uiState.selectedForecastMode, helpStrings))
            },
            text = {
                ForecastHelpContent(
                    uiState = uiState,
                    strings = helpStrings,
                    formatDateTime = ::formatHelpDateTime,
                )
            },
            confirmButton = {
                TextButton(onClick = { isDialogVisible = false }) {
                    Text(text = stringResource(R.string.action_close))
                }
            },
        )
    }
}

@Suppress("LongMethod")
@Composable
private fun forecastHelpStrings(): ForecastHelpStrings = ForecastHelpStrings(
    thermicTitle = stringResource(R.string.help_thermic_title),
    thermicSummary = stringResource(R.string.help_thermic_summary),
    thermicModelBlocksInfo = stringResource(R.string.help_thermic_model_blocks_info),
    thermicCursorInfo = stringResource(R.string.help_thermic_cursor_info),
    thermicDashedLinesTitle = stringResource(R.string.help_thermic_dashed_lines_title),
    thermicDryTopLine = stringResource(R.string.help_thermic_dry_top_line),
    thermicCloudBaseLine = stringResource(R.string.help_thermic_cloud_base_line),
    thermicMoistTopLine = stringResource(R.string.help_thermic_moist_top_line),
    thermicPressureLevelsLine = stringResource(R.string.help_thermic_pressure_levels_line),
    stuveTitle = stringResource(R.string.help_stuve_title),
    stuveSummary = stringResource(R.string.help_stuve_summary),
    stuveLinesTitle = stringResource(R.string.help_stuve_lines_title),
    stuveTemperatureLine = stringResource(R.string.help_stuve_temperature_line),
    stuveDewpointLine = stringResource(R.string.help_stuve_dewpoint_line),
    stuveParcelLine = stringResource(R.string.help_stuve_parcel_line),
    stuveActiveParcelLine = stringResource(R.string.help_stuve_active_parcel_line),
    stuveCclLine = stringResource(R.string.help_stuve_ccl_line),
    stuveReferenceGrid = stringResource(R.string.help_stuve_reference_grid),
    stuveControlsTitle = stringResource(R.string.help_stuve_controls_title),
    stuveControlHour = stringResource(R.string.help_stuve_control_hour),
    stuveControlCursor = stringResource(R.string.help_stuve_control_cursor),
    stuveControlHeatingZoom = stringResource(R.string.help_stuve_control_heating_zoom),
    windTitle = stringResource(R.string.help_wind_title),
    windSummary = stringResource(R.string.help_wind_summary),
    windModelLevelsInfo = stringResource(R.string.help_wind_model_levels_info),
    windMoistureTitle = stringResource(R.string.help_wind_moisture_title),
    windCclLine = stringResource(R.string.help_wind_ccl_line),
    cloudTitle = stringResource(R.string.help_cloud_title),
    cloudSummary = stringResource(R.string.help_cloud_summary),
    cloudLegendSun = stringResource(R.string.help_cloud_legend_sun),
    cloudLegendRadiation = stringResource(R.string.help_cloud_legend_radiation),
    cloudLegendLayers = stringResource(R.string.help_cloud_legend_layers),
    cloudLegendRain = stringResource(R.string.help_cloud_legend_rain),
    statusNoPlace = stringResource(R.string.help_status_no_place),
    modelLabel = stringResource(R.string.help_model_label),
    dataDownloadedLabel = stringResource(R.string.help_data_downloaded_label),
    modelGeneratedLabel = stringResource(R.string.help_model_generated_label),
    thermicScaleStart = "weak air lift",
    windScaleStart = "calm",
    scaleMaximum = "scale maximum",
)

private fun formatHelpDateTime(timestampMillis: Long): String {
    return SimpleDateFormat("dd.MM.yyyy h:mma", Locale.getDefault()).format(Date(timestampMillis))
}

@Preview(name = "Forecast Help Overlay", showBackground = true)
@Composable
private fun HelpButtonOverlayPreview() {
    CloudbasePredictorTheme {
        HelpButtonOverlay(
            uiState = PreviewData.forecastUiStateForMode(ForecastMode.THERMIC),
        )
    }
}
