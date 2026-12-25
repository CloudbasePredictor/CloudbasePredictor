package com.cloudbasepredictor.web.preferences

import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import com.cloudbasepredictor.data.language.AppLanguage
import com.cloudbasepredictor.data.map.MapLayerPreference
import com.cloudbasepredictor.data.preferences.UserPreferences
import com.cloudbasepredictor.data.theme.ThemePreference
import com.cloudbasepredictor.data.units.UnitPreset
import com.cloudbasepredictor.model.ForecastModel

/** The settings of [UserPreferences] at one moment, as the web screens read them. */
data class WebPreferencesState(
    val unitPreset: UnitPreset = UnitPreset.METRIC_KMH,
    val themePreference: ThemePreference = ThemePreference.AUTO,
    val mapLayer: MapLayerPreference = MapLayerPreference.OPENFREEMAP,
    val startWithFavorites: Boolean = true,
    val forecastModel: ForecastModel = ForecastModel.ICON_SEAMLESS,
    val showLaunchSites: Boolean = true,
    val showFoehn: Boolean = true,
    val language: AppLanguage = AppLanguage.SYSTEM,
)

/** The current settings, read again whenever one of them changes. */
@Composable
fun UserPreferences.collectAsWebState(): WebPreferencesState {
    val unitPreset by unitPreset.collectAsState()
    val themePreference by themePreference.collectAsState()
    val mapLayer by mapLayer.collectAsState()
    val startWithFavorites by startWithFavorites.collectAsState()
    val forecastModel by forecastModel.collectAsState()
    val showLaunchSites by showLaunchSites.collectAsState()
    val showFoehn by showFoehn.collectAsState()
    val language by language.collectAsState()
    return WebPreferencesState(
        unitPreset = unitPreset,
        themePreference = themePreference,
        mapLayer = mapLayer,
        startWithFavorites = startWithFavorites,
        forecastModel = forecastModel,
        showLaunchSites = showLaunchSites,
        showFoehn = showFoehn,
        language = language,
    )
}
