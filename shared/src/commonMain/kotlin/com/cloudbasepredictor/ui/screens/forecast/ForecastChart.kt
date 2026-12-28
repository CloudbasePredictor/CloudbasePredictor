@file:Suppress("FunctionNaming", "LongParameterList", "MagicNumber")

package com.cloudbasepredictor.ui.screens.forecast

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableFloatState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import com.cloudbasepredictor.data.forecast.DEFAULT_TOP_ALTITUDE_KM
import com.cloudbasepredictor.model.ForecastMode
import com.cloudbasepredictor.ui.preview.ForecastPreviewData
import com.cloudbasepredictor.ui.preview.PreviewForecastScreenStrings
import com.cloudbasepredictor.ui.screens.forecast.views.CloudForecastView
import com.cloudbasepredictor.ui.screens.forecast.views.ForecastOverlayBackHandler
import com.cloudbasepredictor.ui.screens.forecast.views.StuveForecastView
import com.cloudbasepredictor.ui.screens.forecast.views.ThermicForecastView
import com.cloudbasepredictor.ui.screens.forecast.views.WindForecastView
import com.cloudbasepredictor.ui.screens.forecast.views.ignoreForecastOverlayBack
import com.cloudbasepredictor.ui.preview.previewForecastScreenActions
import com.cloudbasepredictor.ui.theme.CloudbasePredictorTheme

/** The chart of the selected mode; another one slides in. */
@Composable
internal fun ForecastChart(
    uiState: ForecastReadyUiState,
    description: String?,
    strings: ForecastScreenStrings,
    overlayBackHandler: ForecastOverlayBackHandler,
    actions: ForecastScreenActions,
    altitudeChartModifier: Modifier = Modifier,
    stuveTopAltitudeKm: MutableFloatState = rememberStuveTopAltitudeKm(),
    onOpenFoehn: () -> Unit = {},
    onOpenHelp: () -> Unit = {},
) {
    AnimatedContent(
        targetState = uiState.selectedForecastMode,
        transitionSpec = { modeTransition() },
        label = "forecast_mode_transition",
    ) { mode ->
        val altitudeModifier = altitudeChartModifier.fillMaxSize()
        // The chart that fades out keeps its text: the new one describes the chart that replaces it.
        var ownDescription by remember { mutableStateOf(description) }
        if (mode == uiState.selectedForecastMode) ownDescription = description
        when (mode) {
            ForecastMode.THERMIC -> {
                val chartRequestedModel = uiState.chartRequestedModel
                ThermicForecastView(
                    uiState = uiState,
                    description = ownDescription ?: ForecastTestTags.THERMIC_RENDERER_DESCRIPTION,
                    onVisibleTopAltitudeChange = actions.onVisibleTopAltitudeChanged,
                    strings = strings.chart,
                    noThermalsMessage = strings.noThermals,
                    overlayBackHandler = overlayBackHandler,
                    foehnStrings = strings.foehn,
                    onOpenFoehn = onOpenFoehn,
                    openHelp = strings.openHelp,
                    onOpenHelp = onOpenHelp,
                    modifier = altitudeModifier.semantics {
                        chartRequestedModel?.let { this[ChartRequestedModelKey] = it }
                    },
                )
            }
            ForecastMode.STUVE -> StuveForecastView(
                uiState = uiState.copy(chartViewport = ForecastChartViewport(stuveTopAltitudeKm.floatValue)),
                strings = strings.chart,
                description = ownDescription ?: ForecastTestTags.STUVE_RENDERER_DESCRIPTION,
                onVisibleTopAltitudeChange = { stuveTopAltitudeKm.floatValue = it },
                onStuveHourChanged = actions.onStuveHourChanged,
                overlayBackHandler = overlayBackHandler,
                modifier = altitudeModifier,
            )
            ForecastMode.WIND -> WindForecastView(
                uiState = uiState,
                strings = strings.chart,
                description = ownDescription ?: ForecastTestTags.WIND_RENDERER_DESCRIPTION,
                onVisibleTopAltitudeChange = actions.onVisibleTopAltitudeChanged,
                overlayBackHandler = overlayBackHandler,
                foehnStrings = strings.foehn,
                onOpenFoehn = onOpenFoehn,
                modifier = altitudeModifier,
            )
            ForecastMode.CLOUD -> CloudForecastView(
                uiState = uiState,
                strings = strings.chart,
                description = ownDescription ?: ForecastTestTags.CLOUD_RENDERER_DESCRIPTION,
                onVisibleTopAltitudeChange = actions.onVisibleTopAltitudeChanged,
                modifier = Modifier.fillMaxSize(),
            )
        }
    }
}

/**
 * The altitude zoom of the Stüve diagram, its own: it counts from the sea level and starts fitted to the sounding,
 * while the other charts share a zoom that counts from the ground at the place.
 */
@Composable
fun rememberStuveTopAltitudeKm(): MutableFloatState =
    rememberSaveable { mutableFloatStateOf(DEFAULT_TOP_ALTITUDE_KM) }

private fun AnimatedContentTransitionScope<ForecastMode>.modeTransition(): ContentTransform {
    val direction = if (targetState.ordinal > initialState.ordinal) 1 else -1
    val enter = slideInHorizontally(
        animationSpec = tween(MODE_TRANSITION_MILLIS),
        initialOffsetX = { fullWidth -> direction * fullWidth / 4 },
    ) + fadeIn(animationSpec = tween(MODE_TRANSITION_MILLIS))
    val exit = slideOutHorizontally(
        animationSpec = tween(MODE_TRANSITION_MILLIS),
        targetOffsetX = { fullWidth -> -direction * fullWidth / 4 },
    ) + fadeOut(animationSpec = tween(MODE_TRANSITION_MILLIS))
    return enter togetherWith exit
}

private const val MODE_TRANSITION_MILLIS = 300

@Preview(showBackground = true, widthDp = 360, heightDp = 560)
@Composable
private fun ForecastChartPreview() {
    CloudbasePredictorTheme {
        ForecastChart(
            description = null,
            uiState = ForecastPreviewData.stateForMode(ForecastMode.CLOUD),
            strings = PreviewForecastScreenStrings,
            overlayBackHandler = ignoreForecastOverlayBack,
            actions = previewForecastScreenActions,
        )
    }
}
