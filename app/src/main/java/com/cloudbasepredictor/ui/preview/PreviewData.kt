package com.cloudbasepredictor.ui.preview

import com.cloudbasepredictor.model.ForecastMode
import com.cloudbasepredictor.model.ForecastModel
import com.cloudbasepredictor.model.LaunchSiteOrientation
import com.cloudbasepredictor.model.ParaglidingLaunchSite
import com.cloudbasepredictor.model.SavedPlace
import com.cloudbasepredictor.model.SharedFavorite
import com.cloudbasepredictor.model.SharedFavoritesSelection
import com.cloudbasepredictor.model.planFavoritesImport
import com.cloudbasepredictor.data.forecast.ForecastAge
import com.cloudbasepredictor.data.forecast.ForecastAgeUnit
import com.cloudbasepredictor.data.forecast.ForecastLoadError
import com.cloudbasepredictor.data.datasource.DataSourcePreference
import com.cloudbasepredictor.data.theme.ThemePreference
import com.cloudbasepredictor.data.units.UnitPreset
import com.cloudbasepredictor.ui.panes.ForecastMapTimer
import com.cloudbasepredictor.ui.screens.forecast.ForecastChartViewport
import com.cloudbasepredictor.ui.screens.forecast.ForecastDayChipUiModel
import com.cloudbasepredictor.ui.screens.forecast.ForecastErrorUiState
import com.cloudbasepredictor.ui.screens.forecast.ForecastLoadingUiState
import com.cloudbasepredictor.ui.screens.forecast.ForecastReadyUiState
import com.cloudbasepredictor.ui.screens.forecast.buildPlaceholderCloudForecastChart
import com.cloudbasepredictor.ui.screens.forecast.buildPlaceholderStuveChart
import com.cloudbasepredictor.ui.screens.forecast.buildPlaceholderThermicForecastChart
import com.cloudbasepredictor.ui.screens.forecast.buildPlaceholderWindForecastChart
import com.cloudbasepredictor.ui.screens.map.MapUiState
import com.cloudbasepredictor.ui.screens.map.MapZoomControls
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale

object PreviewData {
    /** In the middle of the pause of ten seconds. */
    val forecastMapTimer = ForecastMapTimer.Waiting(endMs = 5_700, totalMs = 10_000, firstSeconds = 10)

    val settingsFakeDataSource = DataSourcePreference.FAKE
    val settingsRealDataSource = DataSourcePreference.REAL
    val settingsAutoTheme = ThemePreference.AUTO
    val settingsDarkTheme = ThemePreference.DARK
    val settingsMetricMpsUnits = UnitPreset.METRIC_MPS
    val settingsImperialUnits = UnitPreset.IMPERIAL
    val settingsAviationUnits = UnitPreset.AVIATION
    val settingsShowLaunchSites = true
    const val settingsShowFoehn = true
    val settingsStartWithFavorites = true

    const val ABOUT_FEEDBACK_CHAT_URL_ENGLISH = "https://t.me/cloudbasepredictor_en"
    const val ABOUT_FEEDBACK_CHAT_URL_RUSSIAN = "https://t.me/cloudbasepredictor_ru"
    const val ABOUT_WEBSITE_URL_ENGLISH = "https://cloudbasepredictor.github.io/landing/?lang=en"
    const val ABOUT_WEBSITE_URL_RUSSIAN = "https://cloudbasepredictor.github.io/landing/?lang=ru"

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
        SavedPlace(
            id = "place:46.9480:7.4474",
            name = "Bern",
            latitude = 46.9480,
            longitude = 7.4474,
            isFavorite = true,
        ),
    )

    /** A link with Interlaken, saved here already, and two places that are new. */
    val sharedFavoritesImport = planFavoritesImport(
        saved = favoritePlaces,
        incoming = listOf(
            SharedFavorite("Interlaken", 46.5582, 7.8354),
            SharedFavorite("Pilatus Kulm", 46.9792, 8.2555),
            SharedFavorite("Brauneck", 47.6634, 11.5233),
        ),
    )

    /** Pilatus Kulm taken off, Brauneck still ticked. */
    val sharedFavoritesSelection = SharedFavoritesSelection().toggled(SharedFavorite("Pilatus Kulm", 46.9792, 8.2555))

    val manualFavoriteName = "Brauneck South"
    val manualFavoriteCoordinates = "47.6468, 11.5216"

    // Short sample label for the map favorite/launch-site label pill preview.
    const val launchSiteLabel = "Brauneck launch"

    val paraglidingLaunchSite = ParaglidingLaunchSite(
        id = "6176",
        name = "Saint Hilaire du Touvet",
        latitude = 45.3069,
        longitude = 5.88806,
        altitudeMeters = 906,
        countryCode = "fr",
        description = "Large grassy launch near the village and funicular station.",
        weather = "Be careful with strong south wind.",
        lastEdit = "2021-04-15",
        link = "https://www.paraglidingearth.com/?site=6176",
        orientations = listOf(
            LaunchSiteOrientation(direction = "N", rating = 1),
            LaunchSiteOrientation(direction = "E", rating = 2),
            LaunchSiteOrientation(direction = "S", rating = 1),
        ),
        activities = listOf("Paragliding", "Hang gliding", "Thermals", "XC"),
        landingName = "Lumbin",
        landingLatitude = 45.302,
        landingLongitude = 5.90612,
    )

    fun forecastDayChips(days: Int = 7): List<ForecastDayChipUiModel> {
        return List(days) { index ->
            ForecastDayChipUiModel(
                title = if (index == 0) "Today" else formatDate(dateOffsetByDays(index), "EEE"),
                subtitle = formatDate(dateOffsetByDays(index), "d MMM"),
                date = formatDate(dateOffsetByDays(index), "yyyy-MM-dd"),
            )
        }
    }

    val forecastReadyUiState = ForecastReadyUiState(
        selectedPlace = savedPlace,
        selectedDayIndex = 2,
        thermicChart = buildPlaceholderThermicForecastChart(dayIndex = 2),
        stuveChart = buildPlaceholderStuveChart(hour = 12, dayIndex = 2),
        windChart = buildPlaceholderWindForecastChart(dayIndex = 2),
        cloudChart = buildPlaceholderCloudForecastChart(dayIndex = 2),
        dayChips = forecastDayChips(7),
        forecastText = "Sat in Interlaken. Partly cloudy. High 20.0°C, low 10.2°C.",
        selectedModel = ForecastModel.ICON_D2,
        resolvedModel = ForecastModel.ICON_D2,
        forecastUpdatedAtMillis = 1_715_777_600_000L,
        age = ForecastAge(1, ForecastAgeUnit.HOURS),
        elevationKm = 0.58f, // Interlaken ~580m ASL
        favoritePlaces = favoritePlaces,
    )

    val forecastOutdatedUiState = forecastReadyUiState.copy(
        isStale = true,
        refreshError = ForecastLoadError.Offline,
        age = ForecastAge(12, ForecastAgeUnit.HOURS),
    )

    val forecastLoadingUiState = ForecastLoadingUiState(
        selectedPlace = savedPlace,
        selectedDayIndex = 0,
    )

    val forecastErrorUiState = ForecastErrorUiState(
        selectedPlace = savedPlace,
        selectedDayIndex = 1,
        error = ForecastLoadError.Offline,
        selectedModel = ForecastModel.ICON_D2,
        resolvedModel = ForecastModel.ICON_D2,
    )

    fun forecastUiStateForMode(
        mode: ForecastMode,
        topAltitudeKm: Float = ForecastChartViewport().visibleTopAltitudeKm,
    ): ForecastReadyUiState {
        val modeLabel = when (mode) {
            ForecastMode.THERMIC -> "Thermic"
            ForecastMode.STUVE -> "Stuve"
            ForecastMode.WIND -> "Wind"
            ForecastMode.CLOUD -> "Cloud"
        }

        return forecastReadyUiState.copy(
            selectedForecastMode = mode,
            chartViewport = ForecastChartViewport(visibleTopAltitudeKm = topAltitudeKm),
            thermicChart = buildPlaceholderThermicForecastChart(dayIndex = forecastReadyUiState.selectedDayIndex),
            stuveChart = buildPlaceholderStuveChart(hour = 12, dayIndex = forecastReadyUiState.selectedDayIndex),
            windChart = buildPlaceholderWindForecastChart(dayIndex = forecastReadyUiState.selectedDayIndex),
            cloudChart = buildPlaceholderCloudForecastChart(dayIndex = forecastReadyUiState.selectedDayIndex),
            forecastText = "$modeLabel layered forecast preview for Interlaken.",
        )
    }

    val mapUiState = MapUiState(
        selectedPlace = savedPlace,
        favoritePlaces = favoritePlaces,
        launchSites = listOf(paraglidingLaunchSite),
    )

    /** The center of the map of the previews, between the Brauneck and the Blomberg. */
    val mapCenter = PlacesSheetPreviewData.mapCenter

    /** The launch sites of the Launch sites sheet, numbered nearest first. */
    val launchSiteRows = PlacesSheetPreviewData.launchSiteRows

    /** The rows of the Recent sheet. */
    val recentRows = PlacesSheetPreviewData.recentRows

    /** A bare point tapped on the map, named by its coordinates. */
    val tappedPoint = SavedPlace.fromCoordinates(latitude = 47.6598, longitude = 11.5761)

    /** The map as close as it goes: + is off, − on. */
    internal val mapZoomAtClosest = MapZoomControls(canZoomIn = false, canZoomOut = true, onZoomIn = {}, onZoomOut = {})

    const val mapAttributionText = "© OpenMapTiles · © OpenStreetMap · © ParaglidingEarth CC BY-SA"
    const val mapAttributionDetailText = "Map service: OpenFreeMap\nVector tiles: © OpenMapTiles"

    private fun dateOffsetByDays(days: Int): String {
        val calendar = Calendar.getInstance(Locale.US).apply {
            add(Calendar.DAY_OF_YEAR, days)
        }
        return SimpleDateFormat("yyyy-MM-dd", Locale.US).format(calendar.time)
    }

    private fun formatDate(
        date: String,
        format: String,
    ): String {
        val parsedDate = SimpleDateFormat("yyyy-MM-dd", Locale.US).parse(date)
            ?: return date
        return SimpleDateFormat(format, Locale.US).format(parsedDate)
    }
}
