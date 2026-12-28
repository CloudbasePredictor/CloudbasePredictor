@file:Suppress("FunctionNaming", "LongMethod", "MagicNumber")

package com.cloudbasepredictor.ui.screens.forecast.views

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.cloudbasepredictor.model.ForecastMode
import com.cloudbasepredictor.ui.preview.ForecastPreviewData
import com.cloudbasepredictor.ui.theme.CloudbasePredictorTheme
import com.cloudbasepredictor.ui.screens.forecast.StuveAltitudeZoom
import com.cloudbasepredictor.ui.screens.forecast.stuveChartKey
import com.cloudbasepredictor.ui.screens.forecast.ForecastChartStrings
import com.cloudbasepredictor.ui.screens.forecast.ForecastReadyUiState
import com.cloudbasepredictor.ui.screens.forecast.ForecastTestTags.STUVE_RENDERER_DESCRIPTION
import com.cloudbasepredictor.ui.screens.forecast.ForecastTestTags.STUVE_SELECTED_HOUR
import com.cloudbasepredictor.ui.screens.forecast.ForecastTestTags.STUVE_TIME_SLIDER
import com.cloudbasepredictor.ui.screens.forecast.ForecastTestTags.STUVE_VIEW
import androidx.compose.ui.tooling.preview.Preview

@Composable
fun StuveForecastView(
    uiState: ForecastReadyUiState,
    strings: ForecastChartStrings,
    modifier: Modifier = Modifier,
    description: String = STUVE_RENDERER_DESCRIPTION,
    zoom: StuveAltitudeZoom = remember { StuveAltitudeZoom(uiState.chartViewport.visibleTopAltitudeKm) },
    onStuveHourChanged: (Int) -> Unit = {},
    overlayBackHandler: ForecastOverlayBackHandler = ignoreForecastOverlayBack,
    /** Leaves out the wind barbs that would overlap, for a low screen. */
    spacesWindBarbs: Boolean = false,
) {
    val stuveChart = uiState.stuveChart
    val chartSessionKey = uiState.stuveChartKey()
    val autoFitTopAltitudeKm = remember(stuveChart.temperatureProfile, stuveChart.windBarbs) {
        recommendedStuveTopAltitudeKm(stuveChart)
    }
    // Every opening fits the diagram. The zoom is written after the composition, so the first frame computes the fit.
    var isFitted by remember(zoom, chartSessionKey, autoFitTopAltitudeKm) { mutableStateOf(false) }
    LaunchedEffect(zoom, chartSessionKey, autoFitTopAltitudeKm) {
        zoom.fit(chartSessionKey, autoFitTopAltitudeKm)
        isFitted = true
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.surface)
            .testTag(STUVE_VIEW),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
        ) {
            StuveDiagramCanvas(
                chart = stuveChart,
                strings = strings,
                visibleTopAltitudeKm = if (isFitted) {
                    zoom.topAltitudeKm
                } else {
                    zoom.fittedTopAltitudeKm(chartSessionKey, autoFitTopAltitudeKm)
                },
                displayUnits = uiState.displayUnits,
                onVisibleTopAltitudeChange = zoom::zoomByHand,
                overlayBackHandler = overlayBackHandler,
                description = description,
                spacesWindBarbs = spacesWindBarbs,
                modifier = Modifier.fillMaxSize(),
            )
            if (stuveChart.isDataMissing) {
                ForecastInformationView(
                    message = strings.dataMissing,
                    // Beside the heights and the wind, over the plot.
                    modifier = Modifier.padding(end = 48.dp),
                    isOnHatching = true,
                )
            }
        }

        StuveTimeSlider(
            selectedHour = stuveChart.selectedHour,
            onHourChanged = onStuveHourChanged,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 4.dp),
        )
    }
}

@Composable
private fun StuveTimeSlider(
    selectedHour: Int,
    onHourChanged: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    var sliderValue by remember(selectedHour) {
        mutableFloatStateOf(selectedHour.toFloat())
    }

    Column(modifier = modifier) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .testTag(STUVE_TIME_SLIDER),
        ) {
            Text(
                text = "06",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Slider(
                value = sliderValue,
                onValueChange = {
                    sliderValue = it
                    onHourChanged(it.toInt())
                },
                valueRange = 6f..22f,
                steps = 15,
                colors = SliderDefaults.colors(
                    thumbColor = MaterialTheme.colorScheme.primary,
                    activeTrackColor = MaterialTheme.colorScheme.primary,
                ),
                modifier = Modifier.weight(1f),
            )
            Text(
                text = "22",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Text(
            text = "${formatPaddedInt(sliderValue.toInt(), minimumDigits = 2)}:00",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier
                .align(Alignment.CenterHorizontally)
                .testTag(STUVE_SELECTED_HOUR),
        )
    }
}

@Preview(name = "Stuve Default", showBackground = true, widthDp = 420, heightDp = 720)
@Composable
private fun SkewTForecastViewPreview() {
    CloudbasePredictorTheme {
        StuveForecastView(
            strings = ForecastPreviewData.chartStrings,
            uiState = ForecastPreviewData.stateForMode(ForecastMode.STUVE),
        )
    }
}

@Preview(
    name = "Stuve Dark",
    showBackground = true,
    widthDp = 420,
    heightDp = 720,
)
@Composable
private fun SkewTForecastViewDarkPreview() {
    CloudbasePredictorTheme(darkTheme = true) {
        StuveForecastView(
            strings = ForecastPreviewData.chartStrings,
            uiState = ForecastPreviewData.stateForMode(ForecastMode.STUVE),
        )
    }
}

@Preview(name = "Stuve missing data", showBackground = true, widthDp = 420, heightDp = 720)
@Composable
private fun StuveForecastViewMissingDataPreview() {
    CloudbasePredictorTheme {
        StuveForecastView(
            strings = ForecastPreviewData.chartStrings,
            uiState = ForecastPreviewData.missingDataState,
        )
    }
}
