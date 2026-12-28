@file:Suppress("FunctionNaming", "LongMethod", "MagicNumber", "TooManyFunctions")

package com.cloudbasepredictor.ui.screens.forecast

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.cloudbasepredictor.data.forecast.ModelRun
import com.cloudbasepredictor.data.forecast.componentNameFor
import com.cloudbasepredictor.data.units.AltitudeUnit
import com.cloudbasepredictor.data.units.DisplayUnits
import com.cloudbasepredictor.data.units.formatVerticalSpeed
import com.cloudbasepredictor.data.units.formatWindSpeed
import com.cloudbasepredictor.model.ForecastMode
import com.cloudbasepredictor.model.ForecastModel
import com.cloudbasepredictor.ui.preview.ForecastFoehnPreviewData
import com.cloudbasepredictor.ui.preview.ForecastPreviewData
import com.cloudbasepredictor.ui.screens.forecast.views.ThermicCloudKind
import com.cloudbasepredictor.ui.screens.forecast.views.THERMAL_TOP_COLOR
import com.cloudbasepredictor.ui.screens.forecast.views.ThermicCloudLegendIcon
import com.cloudbasepredictor.ui.screens.forecast.views.drawThermalTopRange
import com.cloudbasepredictor.ui.theme.CloudbasePredictorTheme

/** Title of the help dialog for the selected chart. */
fun forecastHelpTitle(mode: ForecastMode, strings: ForecastHelpStrings): String = when (mode) {
    ForecastMode.THERMIC -> strings.thermicTitle
    ForecastMode.STUVE -> strings.stuveTitle
    ForecastMode.WIND -> strings.windTitle
    ForecastMode.CLOUD -> strings.cloudTitle
}

/**
 * Scrollable body of the chart help dialog, shared by Android and web: model information, then the
 * explanation and legends of the selected chart. Each platform supplies the dialog around it.
 */
@Composable
fun ForecastHelpContent(
    uiState: ForecastReadyUiState,
    strings: ForecastHelpStrings,
    formatDateTime: (Long) -> String,
    modifier: Modifier = Modifier,
    foehnStrings: ForecastFoehnStrings? = null,
) {
    Column(
        modifier = modifier.verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        ForecastHelpModelInfo(uiState = uiState, strings = strings, formatDateTime = formatDateTime)

        HorizontalDivider()

        Text(
            text = forecastHelpSummary(uiState, strings),
            style = MaterialTheme.typography.bodyMedium,
        )
        when (uiState.selectedForecastMode) {
            ForecastMode.THERMIC -> {
                ThermicStrengthLegend(strings = strings, displayUnits = uiState.displayUnits)
                ThermicDiagnosticLineLegend(strings)
                Text(
                    text = strings.thermicModelBlocksInfo,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    text = strings.thermicCursorInfo,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    text = thermicTypicalDeviation(uiState.displayUnits, strings),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            ForecastMode.STUVE -> {
                StuveDiagramLegend(strings)
                StuveControlsHelp(strings)
            }
            ForecastMode.WIND -> {
                WindSpeedLegend(strings = strings, displayUnits = uiState.displayUnits)
                WindModelLevelLegendRow(strings)
                Text(
                    text = strings.windSurfaceRowInfo,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    text = strings.windGustsInfo,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(modifier = Modifier.height(4.dp))
                WindMoistureLegend(strings)
            }
            ForecastMode.CLOUD -> CloudForecastLegend(strings)
        }

        // Only where the place has foehn and the chart its strip.
        val foehn = uiState.foehn
        val hasFoehnStrip = uiState.selectedForecastMode == ForecastMode.THERMIC ||
            uiState.selectedForecastMode == ForecastMode.WIND
        if (foehn != null && foehnStrings != null && hasFoehnStrip) {
            HorizontalDivider()
            ForecastFoehnHelp(foehn = foehn, displayUnits = uiState.displayUnits, strings = foehnStrings)
        }

        if (uiState.selectedPlace == null) {
            Text(
                text = strings.statusNoPlace,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/** Names the units selected in Settings. */
fun forecastHelpSummary(uiState: ForecastReadyUiState, strings: ForecastHelpStrings): String =
    when (uiState.selectedForecastMode) {
        ForecastMode.THERMIC ->
            strings.thermicSummary.replace(HELP_UNIT_PLACEHOLDER, uiState.displayUnits.verticalSpeed.label)
        ForecastMode.STUVE -> strings.stuveSummary
        ForecastMode.WIND ->
            strings.windSummary.replace(HELP_UNIT_PLACEHOLDER, uiState.displayUnits.windSpeed.label)
        ForecastMode.CLOUD -> strings.cloudSummary
    }

/** How the thermal top differs from measurements, in the altitude unit selected in Settings. */
fun thermicTypicalDeviation(displayUnits: DisplayUnits, strings: ForecastHelpStrings): String {
    val (typical, summit, winter) = when (displayUnits.altitude) {
        AltitudeUnit.METERS -> listOf("300–400", "200–300", "150–200")
        AltitudeUnit.FEET -> listOf("1000–1300", "650–1000", "500–650")
    }.map { range -> "$range ${displayUnits.altitude.shortLabel}" }
    return strings.thermicTypicalDeviation
        .replace(HELP_TYPICAL_ERROR_PLACEHOLDER, typical)
        .replace(HELP_SUMMIT_ERROR_PLACEHOLDER, summit)
        .replace(HELP_WINTER_ERROR_PLACEHOLDER, winter)
}

@Composable
private fun ForecastHelpModelInfo(
    uiState: ForecastReadyUiState,
    strings: ForecastHelpStrings,
    formatDateTime: (Long) -> String,
) {
    val actualResolvedModel = uiState.resolvedModel
    val resolvedModel = actualResolvedModel ?: uiState.selectedModel
    val modelText = if (actualResolvedModel != null && uiState.selectedModel != actualResolvedModel) {
        "${uiState.selectedModel.displayName} -> ${actualResolvedModel.displayName}"
    } else {
        resolvedModel.displayName
    }

    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        ForecastHelpInfoRow(
            label = strings.modelLabel,
            value = modelText,
        )
        uiState.modelRun?.let { run ->
            ForecastHelpInfoRow(
                label = strings.modelRunLabel,
                value = forecastHelpModelRunText(run, resolvedModel, formatDateTime),
            )
        }
        uiState.forecastUpdatedAtMillis?.let { downloadedAtMillis ->
            ForecastHelpInfoRow(
                label = strings.dataDownloadedLabel,
                value = formatDateTime(downloadedAtMillis),
            )
        }
        if (uiState.selectedForecastMode == ForecastMode.THERMIC && uiState.lacksTerrainInThermals) {
            ForecastHelpInfoRow(
                label = strings.terrainLabel,
                value = strings.terrainNotLoaded,
                color = MaterialTheme.colorScheme.error,
            )
        }
    }
}

/** The run time, with the component model in brackets when the shown model is a blend. */
fun forecastHelpModelRunText(run: ModelRun, shownModel: ForecastModel, formatDateTime: (Long) -> String): String {
    val time = formatDateTime(run.initialisedAtMillis)
    return run.componentNameFor(shownModel)?.let { "$time ($it)" } ?: time
}

@Composable
private fun ForecastHelpInfoRow(
    label: String,
    value: String,
    color: Color = Color.Unspecified,
) {
    Text(
        text = "$label - $value",
        color = color,
        style = MaterialTheme.typography.bodySmall,
        fontWeight = FontWeight.Medium,
    )
}

@Composable
private fun CloudForecastLegend(strings: ForecastHelpStrings) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            text = strings.cloudLegendSun,
            style = MaterialTheme.typography.bodyMedium,
        )
        Text(
            text = strings.cloudLegendRadiation,
            style = MaterialTheme.typography.bodyMedium,
        )
        Text(
            text = strings.cloudLegendLayers,
            style = MaterialTheme.typography.bodyMedium,
        )
        Text(
            text = strings.cloudLegendRain,
            style = MaterialTheme.typography.bodyMedium,
        )
    }
}

@Composable
private fun StuveDiagramLegend(strings: ForecastHelpStrings) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            text = strings.stuveLinesTitle,
            style = MaterialTheme.typography.bodySmall,
            fontWeight = FontWeight.SemiBold,
        )
        ForecastLineLegendRow(
            color = Color(0xFFD83A3A),
            dashOnDp = 0f,
            dashOffDp = 0f,
            label = strings.stuveTemperatureLine,
        )
        ForecastLineLegendRow(
            color = Color(0xFF2E6FB5),
            dashOnDp = 0f,
            dashOffDp = 0f,
            label = strings.stuveDewpointLine,
        )
        ForecastLineLegendRow(
            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.58f),
            dashOnDp = 8f,
            dashOffDp = 5f,
            label = strings.stuveParcelLine,
        )
        ForecastLineLegendRow(
            color = Color(0xFF59A36A),
            dashOnDp = 10f,
            dashOffDp = 5f,
            label = strings.stuveActiveParcelLine,
        )
        ForecastLineLegendRow(
            color = Color(0xFFB36A27),
            dashOnDp = 7f,
            dashOffDp = 4f,
            label = strings.stuveCclLine,
        )
        Text(
            text = strings.stuveReferenceGrid,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun StuveControlsHelp(strings: ForecastHelpStrings) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            text = strings.stuveControlsTitle,
            style = MaterialTheme.typography.bodySmall,
            fontWeight = FontWeight.SemiBold,
        )
        Text(
            text = strings.stuveControlHour,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            text = strings.stuveControlCursor,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            text = strings.stuveControlHeatingZoom,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

// ── Thermic strength legend (0 → 5+ m/s) ────────────────────────────────

@Composable
private fun ThermicDiagnosticLineLegend(strings: ForecastHelpStrings) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            text = strings.thermicDashedLinesTitle,
            style = MaterialTheme.typography.bodySmall,
            fontWeight = FontWeight.SemiBold,
        )
        ForecastLineLegendRow(
            color = THERMAL_TOP_COLOR,
            dashOnDp = 0f,
            dashOffDp = 0f,
            label = strings.thermicDryTopLine,
        )
        ThermicTopUncertaintyLegendRow(strings.thermicTopUncertainty)
        ThermicCloudLegendRow(kind = ThermicCloudKind.CUMULUS, label = strings.thermicCumulusLegend)
        ThermicCloudLegendRow(kind = ThermicCloudKind.POSSIBLE, label = strings.thermicCumulusPossibleLegend)
        ForecastLineLegendRow(
            color = MaterialTheme.colorScheme.outline,
            dashOnDp = 2f,
            dashOffDp = 6f,
            label = strings.thermicPressureLevelsLine,
        )
    }
}

@Composable
private fun ThermicTopUncertaintyLegendRow(label: String) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Canvas(modifier = Modifier.width(36.dp).height(16.dp)) {
            drawThermalTopRange(left = 0f, top = 0f, right = size.width, bottom = size.height)
        }
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun ThermicCloudLegendRow(kind: ThermicCloudKind, label: String) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        ThermicCloudLegendIcon(kind = kind)
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun ForecastLineLegendRow(
    color: Color,
    dashOnDp: Float,
    dashOffDp: Float,
    label: String,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Canvas(
            modifier = Modifier
                .width(36.dp)
                .height(12.dp),
        ) {
            drawLine(
                color = color,
                start = Offset(0f, size.height / 2f),
                end = Offset(size.width, size.height / 2f),
                strokeWidth = 2.dp.toPx(),
                cap = StrokeCap.Round,
                pathEffect = if (dashOnDp > 0f && dashOffDp > 0f) {
                    PathEffect.dashPathEffect(
                        floatArrayOf(dashOnDp.dp.toPx(), dashOffDp.dp.toPx()),
                    )
                } else {
                    null
                },
            )
        }
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun ThermicStrengthLegend(strings: ForecastHelpStrings, displayUnits: DisplayUnits) {
    val steps = listOf(0f, 1f, 2f, 3f, 4f, 5f).map { speedMps ->
        val label = formatVerticalSpeed(speedMps, displayUnits, withUnit = false)
        if (speedMps >= THERMIC_STRENGTH_COLOR_SCALE_MAX_MPS) "$label+" else label
    }
    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            steps.forEach { value ->
                Text(
                    text = value,
                    style = MaterialTheme.typography.labelSmall,
                )
            }
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(16.dp)
                .clip(RoundedCornerShape(4.dp)),
        ) {
            // Draw gradient bar using thermic color scale
            val colorCount = 40
            repeat(colorCount) { i ->
                val strength = i.toFloat() / (colorCount - 1) * THERMIC_STRENGTH_COLOR_SCALE_MAX_MPS
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(16.dp)
                        .background(thermicStrengthColor(strength)),
                )
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(text = strings.thermicScaleStart, style = MaterialTheme.typography.labelSmall)
            Text(text = strings.scaleMaximum, style = MaterialTheme.typography.labelSmall)
        }
    }
}

// ── Wind speed legend (0 → 60 km/h) ────────────────────────────────

@Composable
private fun WindModelLevelLegendRow(strings: ForecastHelpStrings) {
    val markerFillColor = MaterialTheme.colorScheme.surface
    val markerOutlineColor = MaterialTheme.colorScheme.onSurface
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Canvas(
            modifier = Modifier
                .width(36.dp)
                .height(16.dp),
        ) {
            val rightEdgeX = size.width - 2.dp.toPx()
            val centerY = size.height / 2f
            val markerWidth = 8.dp.toPx()
            val markerHalfHeight = 4.dp.toPx()
            val marker = Path().apply {
                moveTo(rightEdgeX - markerWidth, centerY)
                lineTo(rightEdgeX, centerY - markerHalfHeight)
                lineTo(rightEdgeX, centerY + markerHalfHeight)
                close()
            }
            drawPath(path = marker, color = markerFillColor)
            drawPath(
                path = marker,
                color = markerOutlineColor.copy(alpha = 0.9f),
                style = Stroke(width = 1.25.dp.toPx()),
            )
        }
        Text(
            text = strings.windModelLevelsInfo,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun WindMoistureLegend(strings: ForecastHelpStrings) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            text = strings.windMoistureTitle,
            style = MaterialTheme.typography.bodySmall,
            fontWeight = FontWeight.SemiBold,
        )
        WindCclLegendRow(strings)
    }
}

@Composable
private fun WindCclLegendRow(strings: ForecastHelpStrings) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Canvas(
            modifier = Modifier
                .width(36.dp)
                .height(12.dp),
        ) {
            drawLine(
                color = Color(0xFFFF8C00),
                start = Offset(0f, size.height / 2f),
                end = Offset(size.width, size.height / 2f),
                strokeWidth = 2.5.dp.toPx(),
                cap = StrokeCap.Round,
            )
        }
        Text(
            text = strings.windCclLine,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun WindSpeedLegend(strings: ForecastHelpStrings, displayUnits: DisplayUnits) {
    val steps = listOf(0, 5, 10, 15, 20, 30, 40, 50, 60)
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            steps.forEach { value ->
                Text(
                    text = formatWindSpeed(value.toFloat(), displayUnits, withUnit = false),
                    style = MaterialTheme.typography.labelSmall,
                )
            }
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(16.dp)
                .clip(RoundedCornerShape(4.dp)),
        ) {
            val colorCount = 40
            repeat(colorCount) { i ->
                val speedKmh = i.toFloat() / (colorCount - 1) * WIND_SPEED_COLOR_SCALE_MAX_KMH
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(16.dp)
                        .background(windSpeedColor(speedKmh)),
                )
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(text = strings.windScaleStart, style = MaterialTheme.typography.labelSmall)
            Text(text = strings.scaleMaximum, style = MaterialTheme.typography.labelSmall)
        }
    }
}

@Preview(name = "Forecast help content", showBackground = true, widthDp = 360, heightDp = 640)
@Composable
private fun ForecastHelpContentPreview() {
    CloudbasePredictorTheme {
        ForecastHelpContent(
            uiState = ForecastPreviewData.stateForMode(ForecastMode.THERMIC),
            strings = ForecastPreviewData.helpStrings,
            formatDateTime = { "12.07.2025 09:00" },
        )
    }
}

@Preview(name = "Forecast help content without terrain", showBackground = true, widthDp = 360, heightDp = 240)
@Composable
private fun ForecastHelpContentWithoutTerrainPreview() {
    CloudbasePredictorTheme {
        ForecastHelpContent(
            uiState = ForecastPreviewData.stateForMode(ForecastMode.THERMIC).copy(isTerrainMissing = true),
            strings = ForecastPreviewData.helpStrings,
            formatDateTime = { "12.07.2025 09:00" },
        )
    }
}

@Preview(name = "Forecast help content with foehn", showBackground = true, widthDp = 360, heightDp = 900)
@Composable
private fun ForecastHelpContentFoehnPreview() {
    CloudbasePredictorTheme {
        ForecastHelpContent(
            uiState = ForecastFoehnPreviewData.readyState(ForecastMode.WIND),
            strings = ForecastPreviewData.helpStrings,
            formatDateTime = { "12.07.2025 09:00" },
            foehnStrings = englishForecastFoehnStrings,
        )
    }
}
