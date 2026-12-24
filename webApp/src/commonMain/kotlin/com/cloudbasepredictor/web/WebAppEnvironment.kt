package com.cloudbasepredictor.web

import com.cloudbasepredictor.data.forecast.ForecastChartViewportStore
import com.cloudbasepredictor.data.launch.LaunchSiteRepository
import com.cloudbasepredictor.data.map.MapCameraStore
import com.cloudbasepredictor.data.preferences.UserPreferences
import com.cloudbasepredictor.data.terrain.TerrainHeightsRepository
import com.cloudbasepredictor.ui.panes.PanePreferences
import com.cloudbasepredictor.web.favorites.FavoritesStorageNotice
import com.cloudbasepredictor.web.favorites.WebFavoritePlaceStore
import com.cloudbasepredictor.web.forecast.WebForecastRepository

@Suppress("LongParameterList")
class WebAppEnvironment(
    val forecastRepository: WebForecastRepository,
    val terrainHeightsRepository: TerrainHeightsRepository,
    val preferences: UserPreferences,
    val favoritePlaceStore: WebFavoritePlaceStore,
    val favoritesStorageNotice: FavoritesStorageNotice,
    val mapCameraStore: MapCameraStore,
    val launchSiteRepository: LaunchSiteRepository,
    val chartViewportStore: ForecastChartViewportStore,
    val panePreferences: PanePreferences,
    val systemLanguageTag: String? = null,
    private val closeAction: () -> Unit = {},
) {
    fun close() = closeAction()
}

expect fun createWebAppEnvironment(): WebAppEnvironment
