package com.cloudbasepredictor.di

import com.cloudbasepredictor.data.datasource.DataSourceRepository
import com.cloudbasepredictor.data.datasource.InMemoryDataSourceRepository
import com.cloudbasepredictor.data.datasource.RecordedFoehnPressure
import com.cloudbasepredictor.data.datasource.SimulatedFoehnPressure
import com.cloudbasepredictor.data.forecast.ForecastModeRepository
import com.cloudbasepredictor.data.forecast.ForecastViewportRepository
import com.cloudbasepredictor.data.forecast.InMemoryForecastModeRepository
import com.cloudbasepredictor.data.forecast.SharedPrefsForecastViewportRepository
import com.cloudbasepredictor.data.launch.DefaultLaunchSiteRepository
import com.cloudbasepredictor.data.launch.LaunchSiteRepository
import com.cloudbasepredictor.data.network.AndroidNetworkConnection
import com.cloudbasepredictor.data.network.NetworkConnection
import com.cloudbasepredictor.data.place.DefaultPlaceRepository
import com.cloudbasepredictor.data.place.PlaceRepository
import com.cloudbasepredictor.data.time.AppClock
import com.cloudbasepredictor.data.time.SystemAppClock
import com.cloudbasepredictor.ui.text.AndroidStringResources
import com.cloudbasepredictor.ui.text.AppStringResources
import com.cloudbasepredictor.data.places.AndroidPlacesOverviewSource
import com.cloudbasepredictor.data.places.PlacesOverviewSource
import dev.zacsweers.metro.Binds
import dev.zacsweers.metro.BindingContainer

@BindingContainer
abstract class RepositoryModule {
    @Binds
    abstract val DefaultPlaceRepository.bindPlaceRepository: PlaceRepository

    @Binds
    abstract val InMemoryForecastModeRepository.bindForecastModeRepository: ForecastModeRepository

    @Binds
    abstract val AndroidPlacesOverviewSource.bindPlacesOverviewSource: PlacesOverviewSource

    @Binds
    abstract val InMemoryDataSourceRepository.bindDataSourceRepository: DataSourceRepository

    @Binds
    abstract val RecordedFoehnPressure.bindSimulatedFoehnPressure: SimulatedFoehnPressure

    @Binds
    abstract val SharedPrefsForecastViewportRepository.bindForecastViewportRepository:
        ForecastViewportRepository

    @Binds
    abstract val DefaultLaunchSiteRepository.bindLaunchSiteRepository: LaunchSiteRepository

    @Binds
    abstract val SystemAppClock.bindAppClock: AppClock

    @Binds
    abstract val AndroidNetworkConnection.bindNetworkConnection: NetworkConnection

    @Binds
    abstract val AndroidStringResources.bindAppStringResources: AppStringResources
}
