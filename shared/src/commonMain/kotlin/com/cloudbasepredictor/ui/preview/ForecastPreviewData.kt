@file:Suppress("FunctionNaming", "MagicNumber", "MaxLineLength")

package com.cloudbasepredictor.ui.preview

import com.cloudbasepredictor.data.forecast.ForecastAge
import com.cloudbasepredictor.data.forecast.ForecastAgeUnit
import com.cloudbasepredictor.data.forecast.KeyModel
import com.cloudbasepredictor.data.forecast.ModelRun
import com.cloudbasepredictor.domain.forecast.ThermalLimitingReason
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import com.cloudbasepredictor.model.ForecastMode
import com.cloudbasepredictor.model.ForecastModel
import com.cloudbasepredictor.model.SavedPlace
import com.cloudbasepredictor.ui.panes.MainNavigationItem
import com.cloudbasepredictor.ui.screens.forecast.ForecastChartStrings
import com.cloudbasepredictor.ui.screens.forecast.ForecastChartViewport
import com.cloudbasepredictor.ui.screens.forecast.ForecastDayChipUiModel
import com.cloudbasepredictor.ui.screens.forecast.ForecastHelpStrings
import com.cloudbasepredictor.ui.screens.forecast.ForecastReadyUiState
import com.cloudbasepredictor.ui.screens.forecast.ThermicForecastCellUiModel
import com.cloudbasepredictor.ui.screens.forecast.ThermicForecastChartUiModel
import com.cloudbasepredictor.ui.screens.forecast.ThermicSlotDiagnostics
import com.cloudbasepredictor.ui.screens.forecast.buildPlaceholderCloudForecastChart
import com.cloudbasepredictor.ui.screens.forecast.buildPlaceholderStuveChart
import com.cloudbasepredictor.ui.screens.forecast.buildPlaceholderThermicForecastChart
import com.cloudbasepredictor.ui.screens.forecast.buildPlaceholderWindForecastChart
import androidx.compose.ui.tooling.preview.Preview
import com.cloudbasepredictor.ui.theme.CloudbasePredictorTheme

/** Gusts of the partly gusty preview where the placeholder chart has none, as a multiple of the mean wind. */
private const val GUST_FACTOR = 1.6f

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
        modelRun = ModelRun(
            keyModel = KeyModel.ICON_D2,
            initialisedAtMillis = 1_752_202_800_000L,
            availableAtMillis = 1_752_209_280_000L,
            updateIntervalMillis = 3 * 3_600_000L,
        ),
        age = ForecastAge(1, ForecastAgeUnit.HOURS),
        elevationKm = 0.58f,
        favoritePlaces = favoritePlaces,
    )

    /** Outside the area of ICON D2: ICON EU answered in its place. */
    val fallbackState = readyState.copy(resolvedModel = ForecastModel.ICON_EU)

    val outdatedState = readyState.copy(isStale = true, age = ForecastAge(12, ForecastAgeUnit.HOURS))

    /** The English names of the views, as they stand under the icons. */
    val modeLabels = mapOf(
        ForecastMode.STUVE to "Stüve",
        ForecastMode.WIND to "Wind",
        ForecastMode.THERMIC to "Thermic",
        ForecastMode.CLOUD to "Clouds",
    )

    /** The German names in the navigation rail, the longest of the translations. */
    val germanNavigationLabels = mapOf(
        MainNavigationItem.FAVORITES to "Favoriten",
        MainNavigationItem.MAP to "Karte",
        MainNavigationItem.FORECAST to "Vorhersage",
        MainNavigationItem.SETTINGS to "Einstellungen",
    )

    /** A place without a name: its coordinates stand in the header, the longest usual name. */
    val coordinatesName = "${savedPlace.latitude}, ${savedPlace.longitude}"

    /**
     * A forecast saved before gusts were requested: no hour has a gust, so the chart draws no gust strip and
     * keeps its old height.
     */
    val windWithoutGustsState = readyState.copy(
        selectedForecastMode = ForecastMode.WIND,
        windChart = readyState.windChart.copy(
            surfaceWind = readyState.windChart.surfaceWind.map { it.copy(gustKmh = null) },
        ),
    )

    /** A forecast where every third hour has no gust: the gust strip hatches those hours in grey. */
    val windPartlyGustyState = readyState.copy(
        selectedForecastMode = ForecastMode.WIND,
        windChart = readyState.windChart.copy(
            surfaceWind = readyState.windChart.surfaceWind.mapIndexed { index, sample ->
                val gustKmh = sample.gustKmh ?: (sample.speedKmh ?: 0f) * GUST_FACTOR
                sample.copy(gustKmh = if (index % 3 == 2) null else gustKmh)
            },
        ),
    )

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

    /** A model that gives only values near the ground: every view says what it lacks. */
    val missingDataState: ForecastReadyUiState = readyState.copy(
        thermicChart = ThermicForecastChartUiModel(
            timeSlots = readyState.thermicChart.timeSlots,
            cells = emptyList(),
            cloudMarkers = emptyList(),
            missingTimeSlots = readyState.thermicChart.timeSlots,
        ),
        stuveChart = readyState.stuveChart.copy(
            temperatureProfile = readyState.stuveChart.temperatureProfile.take(1),
            dewpointProfile = readyState.stuveChart.dewpointProfile.take(1),
            parcelAscentPath = emptyList(),
            windBarbs = emptyList(),
        ),
        windChart = windWithoutLevelsState.windChart.copy(
            surfaceWind = readyState.windChart.surfaceWind,
            missingHours = readyState.windChart.hours,
        ),
        cloudChart = readyState.cloudChart.copy(
            radiation = readyState.cloudChart.radiation.map { it.copy(radiationWm2 = null) },
            sunshine = readyState.cloudChart.sunshine.map { it.copy(durationS = null) },
        ),
    )

    val helpStrings = ForecastHelpStrings(
        thermicTitle = "Thermic forecast help",
        thermicSummary = "Color shows estimated air updraft in {unit}, not glider net climb. The scale runs from pale blue through green to red.",
        thermicModelBlocksInfo = "Colored squares are time-altitude bins; red solid colors mark the top edge of the updraft scale.",
        thermicCursorInfo = "Tap a cell for time, altitude, lift range, cloud layer, confidence, and model diagnostics.",
        thermicTypicalDeviation = "Compared with soundings and flights, the thermal top is typically off by {typical}. Over summits it is mostly {summit} too high. Over valley floors it can be off either way. On flat land in November and December it is mostly {winter} too low.",
        thermicDashedLinesTitle = "Lines, bands and diagnostics:",
        thermicDryTopLine = "Orange line - expected thermal top",
        thermicTopUncertainty = "Orange hatch - thermal-top uncertainty",
        thermicCumulusLegend = "Grey cloud - cumulus from the cloud base to the cloud top, by the app's thermal calculation",
        thermicCumulusPossibleLegend = "Dashed cloud - cumulus possible from this height; the base is not certain and the drawn height is not a forecast",
        thermicPressureLevelsLine = "Grey dashed - raw pressure levels",
        stuveTitle = "Stüve diagram (Skew-T log-P)",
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
        windGustsInfo = "The thin strip under the “10 m” row shows the forecast gusts 10 m above the ground on the same color scale; grey hatching means the model gives no gust for that hour. Tap the row or the strip for the exact gust.",
        windMoistureTitle = "Moisture cues:",
        windCclLine = "Orange CCL line - estimated cumulus base when heating is sufficient.",
        cloudTitle = "Cloud forecast help",
        cloudSummary = "Cloud coverage and solar energy at the ground.",
        cloudLegendSun = "Sun h - direct sunshine reaching the ground.",
        cloudLegendRadiation = "W/m² - solar energy at the ground; the main thermal trigger.",
        cloudLegendLayers = "High / Mid / Low - sky coverage by layer, not cloud thickness.",
        cloudLegendRain = "Rain - probability (%) and amount (mm).",
        statusNoPlace = "No place is selected yet. Open a point from the map to load forecast context for this screen.",
        modelLabel = "Weather model",
        dataDownloadedLabel = "Data downloaded",
        modelRunLabel = "Model run",
        terrainLabel = "Surrounding terrain",
        terrainNotLoaded = "not loaded yet",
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
        dataMissing = "Data for this chart is missing.",
        windCalm = "calm",
        windGusts = "gusts",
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
        cumulusPossibleFrom = "Cumulus possible from",
        diagnostics = "Diag",
        withoutTerrain = "without terrain",
        calculatedWithoutTerrain = "Thermals calculated without surrounding terrain",
    )

    /**
     * Thermic chart with the cases of the cloud drawing side by side: the mark "cumulus possible" above and inside
     * the cells, a cumulus of a single hour, a very thin cloud, a base that jumps between hours and a very deep cloud
     * cut by the chart top.
     */
    val thermicCloudEdgeCasesState: ForecastReadyUiState by lazy {
        readyState.copy(
            selectedForecastMode = ForecastMode.THERMIC,
            thermicChart = thermicCloudEdgeCasesChart(elevationKm = readyState.elevationKm),
            forecastText = "Cumulus cases of the thermic chart.",
        )
    }

    private fun thermicCloudEdgeCasesChart(elevationKm: Float): ThermicForecastChartUiModel {
        // Hour, thermal top, cloud base, cloud top and the height of the mark "cumulus possible", km ASL.
        data class Hour(val hour: Int, val topKm: Float, val baseKm: Float?, val cloudTopKm: Float?, val markKm: Float?)
        val hours = listOf(
            Hour(7, 0.9f, null, null, null),
            Hour(8, 1.1f, null, null, 1.3f),
            Hour(9, 1.7f, null, null, 1.2f),
            Hour(10, 2.0f, 1.85f, 2.6f, null),
            Hour(11, 2.1f, null, null, null),
            Hour(12, 2.3f, 2.2f, 2.25f, null),
            Hour(13, 2.35f, 2.25f, 2.3f, null),
            Hour(14, 2.4f, 2.0f, 3.0f, null),
            Hour(15, 2.8f, 2.6f, 3.4f, null),
            Hour(16, 2.6f, 2.4f, 6.5f, null),
            Hour(17, 2.5f, 2.3f, 6.0f, null),
            Hour(18, 1.6f, null, null, 1.1f),
            Hour(19, 1.0f, null, null, null),
        )
        val cells = hours.flatMap { hour ->
            val visibleTopKm = hour.baseKm?.let { minOf(hour.topKm, it) } ?: hour.topKm
            val bandCount = ((visibleTopKm - elevationKm) / 0.2f).toInt().coerceAtLeast(1)
            val bandDepthKm = (visibleTopKm - elevationKm) / bandCount
            List(bandCount) { band ->
                val strength = (2.6f - 1.4f * band / bandCount) * (hour.topKm - elevationKm) / 2f
                ThermicForecastCellUiModel(
                    startMinuteOfDayLocal = hour.hour * 60,
                    startAltitudeKm = elevationKm + band * bandDepthKm,
                    endAltitudeKm = elevationKm + (band + 1) * bandDepthKm,
                    strengthMps = (strength * 10f).toInt() / 10f,
                )
            }
        }
        val diagnostics = hours.map { hour ->
            ThermicSlotDiagnostics(
                startMinuteOfDayLocal = hour.hour * 60,
                topLowKm = hour.topKm - 0.2f,
                topNominalKm = hour.topKm,
                topHighKm = hour.topKm + 0.25f,
                limitingReason = if (hour.baseKm != null) {
                    ThermalLimitingReason.CLOUD_BASE
                } else {
                    ThermalLimitingReason.INVERSION
                },
                cloudBaseKm = hour.baseKm,
                moistEquilibriumTopKm = hour.cloudTopKm,
                cumulusPossibleKm = hour.markKm,
                modelCapeJKg = 300f,
                computedCinJKg = 10f,
                lclKm = hour.baseKm ?: hour.markKm ?: (hour.topKm + 0.5f),
                cclKm = hour.baseKm,
            )
        }
        return ThermicForecastChartUiModel(
            timeSlots = hours.map { it.hour * 60 },
            cells = cells,
            cloudMarkers = emptyList(),
            slotDiagnostics = diagnostics,
            pressureLevelAltitudesKm = listOf(0.75f, 1.45f, 3.0f, 4.2f),
        )
    }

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
