@file:Suppress("FunctionNaming", "MagicNumber", "MaxLineLength")

package com.cloudbasepredictor.ui.preview

import com.cloudbasepredictor.data.forecast.ForecastAge
import com.cloudbasepredictor.data.forecast.ForecastAgeUnit
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import com.cloudbasepredictor.model.ForecastMode
import com.cloudbasepredictor.model.ForecastModel
import com.cloudbasepredictor.model.SavedPlace
import com.cloudbasepredictor.ui.screens.forecast.ForecastChartStrings
import com.cloudbasepredictor.ui.screens.forecast.ForecastChartViewport
import com.cloudbasepredictor.ui.screens.forecast.ForecastDayChipUiModel
import com.cloudbasepredictor.ui.screens.forecast.ForecastHelpStrings
import com.cloudbasepredictor.ui.screens.forecast.ForecastReadyUiState
import com.cloudbasepredictor.ui.screens.forecast.buildPlaceholderCloudForecastChart
import com.cloudbasepredictor.ui.screens.forecast.buildPlaceholderStuveChart
import com.cloudbasepredictor.ui.screens.forecast.buildPlaceholderThermicForecastChart
import com.cloudbasepredictor.ui.screens.forecast.buildPlaceholderWindForecastChart
import androidx.compose.ui.tooling.preview.Preview
import com.cloudbasepredictor.ui.theme.CloudbasePredictorTheme

/** Realistic, deterministic forecast fixtures shared by all forecast UI previews. */
object ForecastPreviewData {
    const val noThermalsMessage = "Unfortunately, no thermals are expected."

    val savedPlace = SavedPlace(
        id = "place:46.5582:7.8354",
        name = "Interlaken",
        latitude = 46.5582,
        longitude = 7.8354,
        isFavorite = true,
    )

    val favoritePlaces = listOf(
        savedPlace,
        SavedPlace(
            id = "place:47.3769:8.5417",
            name = "Zurich",
            latitude = 47.3769,
            longitude = 8.5417,
            isFavorite = true,
        ),
    )

    val dayChips = listOf(
        ForecastDayChipUiModel(title = "Today", subtitle = "11 Jul", date = "2026-07-11"),
        ForecastDayChipUiModel(title = "Sun", subtitle = "12 Jul", date = "2026-07-12"),
        ForecastDayChipUiModel(title = "Mon", subtitle = "13 Jul", date = "2026-07-13"),
        ForecastDayChipUiModel(title = "Tue", subtitle = "14 Jul", date = "2026-07-14"),
    )

    val readyState = ForecastReadyUiState(
        selectedPlace = savedPlace,
        selectedDayIndex = 2,
        thermicChart = buildPlaceholderThermicForecastChart(dayIndex = 2),
        stuveChart = buildPlaceholderStuveChart(hour = 12, dayIndex = 2),
        windChart = buildPlaceholderWindForecastChart(dayIndex = 2),
        cloudChart = buildPlaceholderCloudForecastChart(dayIndex = 2),
        dayChips = dayChips,
        forecastText = "Monday in Interlaken. Partly cloudy with usable afternoon lift.",
        selectedModel = ForecastModel.ICON_D2,
        resolvedModel = ForecastModel.ICON_D2,
        forecastUpdatedAtMillis = 1_752_220_800_000L,
        age = ForecastAge(1, ForecastAgeUnit.HOURS),
        elevationKm = 0.58f,
        favoritePlaces = favoritePlaces,
    )

    val outdatedState = readyState.copy(isStale = true, age = ForecastAge(12, ForecastAgeUnit.HOURS))

    val windWithoutLevelsState = readyState.copy(
        selectedForecastMode = ForecastMode.WIND,
        windChart = readyState.windChart.copy(
            altitudeBandsKm = emptyList(),
            altitudeBands = emptyList(),
            modelLevelAltitudesKm = emptyList(),
            cells = emptyList(),
            surfaceWind = emptyList(),
        ),
    )

    val helpStrings = ForecastHelpStrings(
        thermicTitle = "Thermic forecast help",
        thermicSummary = "Color shows estimated air updraft in {unit}, not glider net climb. The scale runs from pale blue through green to red.",
        thermicModelBlocksInfo = "Colored squares are time-altitude bins; red solid colors mark the top edge of the updraft scale.",
        thermicCursorInfo = "Tap a cell for time, altitude, lift range, cloud layer, confidence, and model diagnostics.",
        thermicTypicalDeviation = "Compared with soundings and flights, the thermal top is typically off by {typical}. Over summits it is mostly {summit} too high. Over valley floors it can be off either way. On flat land in November and December it is mostly {winter} too low.",
        thermicDashedLinesTitle = "Lines, bands and diagnostics:",
        thermicDryTopLine = "Orange hatch - thermal-top uncertainty",
        thermicCloudBaseLine = "Blue translucent area - possible cloud layer, not dry lift",
        thermicMoistTopLine = "Purple - moist/cloud top",
        thermicPressureLevelsLine = "Grey dashed - raw pressure levels",
        stuveTitle = "Skew-T log-P diagram",
        stuveSummary = "Vertical sounding for one forecast hour. Higher altitude is upward; pressure decreases upward.",
        stuveLinesTitle = "Lines:",
        stuveTemperatureLine = "Red - air temperature",
        stuveDewpointLine = "Blue - dew point",
        stuveParcelLine = "Grey dashed - default parcel path",
        stuveActiveParcelLine = "Green - parcel path from your tap or heating change",
        stuveCclLine = "Brown dashed - estimated cumulus base (CCL)",
        stuveReferenceGrid = "Pale green, teal, and blue grid lines are dry adiabats, moist adiabats, and mixing-ratio lines. The right strip marks humid layers.",
        stuveControlsTitle = "Controls:",
        stuveControlHour = "Time slider - switch forecast hour.",
        stuveControlCursor = "Tap or drag the chart - read temperature, dew point, parcel, wind, pressure, and altitude at a level.",
        stuveControlHeatingZoom = "Drag the green bottom handle to change parcel start temperature. Pinch to zoom altitude.",
        windTitle = "Wind forecast help",
        windSummary = "Wind speed colors run from blue through green to red; red marks the scale maximum ({unit}):",
        windModelLevelsInfo = "Right-edge markers show heights with direct model wind data. Values between them are interpolated for the selected hour.",
        windSurfaceRowInfo = "The “10 m” row shows the forecast wind 10 m above the ground on the same color scale. A dash means no data; calm or 0 means no wind. Tap the row for the exact value of the hour.",
        windMoistureTitle = "Moisture cues:",
        windCclLine = "Orange CCL line - estimated cumulus base when heating is sufficient.",
        cloudTitle = "Cloud forecast help",
        cloudSummary = "Cloud coverage and solar energy at the ground.",
        cloudLegendSun = "Sun h - direct sunshine reaching the ground.",
        cloudLegendRadiation = "W/m² - solar energy at the ground; the main thermal trigger.",
        cloudLegendLayers = "High / Mid / Low - sky coverage by layer, not cloud thickness.",
        cloudLegendRain = "Rain - probability and amount.",
        statusNoPlace = "No place is selected yet. Open a point from the map to load forecast context for this screen.",
        modelLabel = "Weather model",
        dataDownloadedLabel = "Data downloaded",
        thermicScaleStart = "weak air lift",
        windScaleStart = "calm",
        scaleMaximum = "scale maximum",
    )

    val chartStrings = ForecastChartStrings(
        cloudHigh = "High",
        cloudMid = "Mid",
        cloudLow = "Low",
        rain = "Rain",
        windNoData = "No wind data at these heights.",
        windCalm = "calm",
        parcel = "Parcel",
        altitude = "Alt",
        airLift = "Air lift",
        top = "Top",
        rawRange = "raw range",
        rawLevels = "Raw levels",
        confidence = "Conf",
        confidenceHigh = "HIGH",
        confidenceMedium = "MED",
        confidenceLow = "LOW",
        limit = "limit",
        limitHeating = "heating",
        limitInversion = "inversion",
        limitCloudBase = "cloud base",
        limitProfileTop = "profile top",
        limitRain = "rain",
        limitWeakSun = "weak sun",
        limitWindShear = "wind shear",
        limitMissingData = "missing data",
        heatTrigger = "Heat trigger",
        heatDry = "dry",
        cloudLayer = "Cloud layer",
        cloudBase = "Cloud base",
        diagnostics = "Diag",
    )

    fun stateForMode(
        mode: ForecastMode,
        topAltitudeKm: Float = ForecastChartViewport().visibleTopAltitudeKm,
    ): ForecastReadyUiState = readyState.copy(
        selectedForecastMode = mode,
        chartViewport = ForecastChartViewport(visibleTopAltitudeKm = topAltitudeKm),
        forecastText = "$mode layered forecast preview for Interlaken.",
    )
}

@Preview(showBackground = true)
@Composable
private fun ForecastPreviewDataPreview() {
    CloudbasePredictorTheme {
        Text(text = ForecastPreviewData.readyState.forecastText)
    }
}
