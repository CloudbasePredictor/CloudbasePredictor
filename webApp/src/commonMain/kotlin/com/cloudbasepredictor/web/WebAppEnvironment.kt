package com.cloudbasepredictor.web

import com.cloudbasepredictor.data.launch.LaunchSiteRepository
import com.cloudbasepredictor.data.map.MapCameraStore
import com.cloudbasepredictor.ui.panes.PanePreferences
import com.cloudbasepredictor.data.place.FavoritePlaceStore
import com.cloudbasepredictor.web.forecast.WebChartViewportStore
import com.cloudbasepredictor.web.forecast.WebForecastRepository
import com.cloudbasepredictor.web.preferences.WebPreferences

@Suppress("LongParameterList")
class WebAppEnvironment(
    val forecastRepository: WebForecastRepository,
    val preferences: WebPreferences,
    val favoritePlaceStore: FavoritePlaceStore,
    val mapCameraStore: MapCameraStore,
    val launchSiteRepository: LaunchSiteRepository,
    val chartViewportStore: WebChartViewportStore,
    val panePreferences: PanePreferences,
    val systemLanguageTag: String? = null,
    private val closeAction: () -> Unit = {},
) {
    fun close() = closeAction()
}

expect fun createWebAppEnvironment(): WebAppEnvironment
