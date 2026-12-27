package com.cloudbasepredictor.ui.screens.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.cloudbasepredictor.data.datasource.DataSourcePreference
import com.cloudbasepredictor.data.datasource.DataSourceRepository
import com.cloudbasepredictor.data.forecast.ForecastRepository
import com.cloudbasepredictor.data.preferences.UserPreferences
import com.cloudbasepredictor.data.theme.ThemePreference
import com.cloudbasepredictor.data.units.UnitPreset
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesIntoMap
import dev.zacsweers.metro.Inject
import dev.zacsweers.metrox.viewmodel.ViewModelKey
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

@ContributesIntoMap(AppScope::class)
@ViewModelKey
class SettingsViewModel @Inject constructor(
    private val dataSourceRepository: DataSourceRepository,
    private val userPreferences: UserPreferences,
    private val forecastRepository: ForecastRepository,
) : ViewModel() {
    val dataSourcePreference: StateFlow<DataSourcePreference> = dataSourceRepository.preference
    val themePreference: StateFlow<ThemePreference> = userPreferences.themePreference
    val unitPreset: StateFlow<UnitPreset> = userPreferences.unitPreset
    val showLaunchSites: StateFlow<Boolean> = userPreferences.showLaunchSites
    val startWithFavorites: StateFlow<Boolean> = userPreferences.startWithFavorites
    val showFoehn: StateFlow<Boolean> = userPreferences.showFoehn

    fun setDataSource(preference: DataSourcePreference) {
        val previousPreference = dataSourceRepository.preference.value
        dataSourceRepository.setPreference(preference)
        if (previousPreference != preference) {
            viewModelScope.launch {
                forecastRepository.clearAllCaches()
            }
        }
    }

    fun setTheme(preference: ThemePreference) {
        userPreferences.selectTheme(preference)
    }

    fun setUnitPreset(unitPreset: UnitPreset) {
        userPreferences.selectUnitPreset(unitPreset)
    }

    fun setShowLaunchSites(showLaunchSites: Boolean) {
        userPreferences.setShowLaunchSites(showLaunchSites)
    }

    fun setStartWithFavorites(startWithFavorites: Boolean) {
        userPreferences.setStartWithFavorites(startWithFavorites)
    }

    fun setShowFoehn(showFoehn: Boolean) {
        userPreferences.setShowFoehn(showFoehn)
    }
}
