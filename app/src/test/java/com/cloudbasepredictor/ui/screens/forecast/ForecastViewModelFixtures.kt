package com.cloudbasepredictor.ui.screens.forecast

import androidx.lifecycle.SavedStateHandle
import com.cloudbasepredictor.data.foehn.FoehnStateSource
import com.cloudbasepredictor.data.forecast.ForecastModelRepository
import com.cloudbasepredictor.data.forecast.ForecastRepository
import com.cloudbasepredictor.data.forecast.ForecastViewportRepository
import com.cloudbasepredictor.data.forecast.InMemoryForecastModeRepository
import com.cloudbasepredictor.data.forecast.StuveHourStore
import com.cloudbasepredictor.data.map.MapLayerPreference
import com.cloudbasepredictor.data.map.MapLayerRepository
import com.cloudbasepredictor.data.place.DeviceLocationState
import com.cloudbasepredictor.data.place.PlaceRepository
import com.cloudbasepredictor.data.places.NoPlacesOverviewSource
import com.cloudbasepredictor.data.places.PlacesOverviewSource
import com.cloudbasepredictor.data.remote.HourlyForecastData
import com.cloudbasepredictor.data.remote.HourlyPoint
import com.cloudbasepredictor.data.remote.PressureLevelPoint
import com.cloudbasepredictor.data.storage.InMemoryKeyValueStorage
import com.cloudbasepredictor.data.time.AppClock
import com.cloudbasepredictor.data.units.UnitPreset
import com.cloudbasepredictor.data.units.UnitSettingsRepository
import com.cloudbasepredictor.data.units.resolveDisplayUnits
import com.cloudbasepredictor.model.DailyForecast
import com.cloudbasepredictor.model.ForecastModel
import com.cloudbasepredictor.model.ForecastSnapshot
import com.cloudbasepredictor.model.PlaceLocation
import com.cloudbasepredictor.model.SavedPlace
import com.cloudbasepredictor.ui.text.AppStringResources
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.testTimeSource
import java.time.LocalDate

/** Shared parts of the forecast view model tests on the JVM. */
internal object ForecastViewModelFixtures {
    const val HOUR = 3_600_000L

    /** 2026-07-11 12:00 UTC. */
    const val NOW = 1_783_771_200_000L
    val MODEL = ForecastModel.ICON_SEAMLESS
    val LOCATION = PlaceLocation(46.5582, 7.8354, "Interlaken")

    /** A wall clock that can be set while the time since the start goes on evenly. */
    class MovedClock(private val scope: TestScope, var movedMillis: Long = 0) : AppClock {
        override fun nowMillis() = NOW + scope.testScheduler.currentTime + movedMillis
        override val timeSource get() = scope.testTimeSource
    }

    class SelectedModel(model: ForecastModel) : ForecastModelRepository {
        override val selectedModel = MutableStateFlow(model)
        override fun selectModel(model: ForecastModel) {
            selectedModel.value = model
        }
    }

    @Suppress("LongParameterList")
    fun forecastViewModel(
        repository: ForecastRepository,
        clock: AppClock,
        savedState: SavedStateHandle = SavedStateHandle(),
        models: ForecastModelRepository = SelectedModel(MODEL),
        favoriteWritesSucceed: Boolean = true,
        favorites: List<SavedPlace> = emptyList(),
        placesOverviewSource: PlacesOverviewSource = NoPlacesOverviewSource,
        deviceLocationState: DeviceLocationState = DeviceLocationState(),
        stuveHours: StuveHourStore = StuveHourStore(InMemoryKeyValueStorage()),
    ): ForecastViewModel = ForecastViewModel(
        forecastRepository = repository,
        placeRepository = object : PlaceRepository {
            override fun observeFavoritePlaces() = flowOf(favorites)
            override suspend fun saveFavoritePlace(place: SavedPlace) = favoriteWritesSucceed
            override suspend fun deleteFavorite(placeId: String) = favoriteWritesSucceed
        },
        forecastModeRepository = InMemoryForecastModeRepository(),
        forecastModelRepository = models,
        forecastViewportRepository = object : ForecastViewportRepository {
            override val visibleTopAltitudeKm = MutableStateFlow(4f)
            override fun setVisibleTopAltitudeKm(value: Float) {
                visibleTopAltitudeKm.value = value
            }
        },
        stuveHours = stuveHours,
        mapLayerRepository = object : MapLayerRepository {
            override val selectedLayer = MutableStateFlow(MapLayerPreference.OPENFREEMAP)
            override fun selectLayer(layer: MapLayerPreference) {
                selectedLayer.value = layer
            }
        },
        unitSettingsRepository = object : UnitSettingsRepository {
            override val unitPreset = MutableStateFlow(UnitPreset.METRIC_KMH)
            override val displayUnits = MutableStateFlow(UnitPreset.METRIC_KMH.resolveDisplayUnits())
            override fun setUnitPreset(unitPreset: UnitPreset) {
                this.unitPreset.value = unitPreset
                displayUnits.value = unitPreset.resolveDisplayUnits()
            }
        },
        foehnStates = FoehnStateSource { _, _ -> flowOf(null) },
        stringResources = object : AppStringResources {
            override fun getString(resId: Int) = "res:$resId"
            override fun getString(resId: Int, vararg formatArgs: Any) = "res:$resId ${formatArgs.joinToString()}"
            override fun formatWeekday(date: ForecastDate) = "weekday:${date.toIsoString()}"
            override fun formatDayMonth(date: ForecastDate) = "date:${date.toIsoString()}"
        },
        clock = clock,
        savedState = savedState,
        placesOverviewSource = placesOverviewSource,
        deviceLocationState = deviceLocationState,
        terrainMessages = TerrainMessages(),
    )

    /** A forecast of [days] days from [firstDate] at [LOCATION], fetched at [now]. */
    fun snapshot(
        firstDate: LocalDate,
        now: Long,
        model: ForecastModel = MODEL,
        days: Int = 6,
        location: PlaceLocation = LOCATION,
    ): ForecastSnapshot {
        val dailyForecasts = (0L until days).map { offset ->
            DailyForecast(firstDate.plusDays(offset).toString(), 22.0, 11.0, 1)
        }
        val data = HourlyForecastData(
            latitude = location.latitude,
            longitude = location.longitude,
            elevation = 580.0,
            timezone = "UTC",
            dailyForecasts = dailyForecasts,
            hourlyPoints = dailyForecasts.map { day -> noonPoint(day.date) },
        )
        return ForecastSnapshot(now, data, model, forecastDays = days)
    }

    private fun noonPoint(date: String) = HourlyPoint(
        date = date,
        hour = 12,
        temperature2mC = 22.0,
        dewPoint2mC = 11.0,
        surfacePressureHpa = 950.0,
        windSpeed10mKmh = 12.0,
        windDirection10mDeg = 240.0,
        cloudCoverLowPercent = 20.0,
        cloudCoverMidPercent = 30.0,
        cloudCoverHighPercent = 10.0,
        precipitationMm = 0.0,
        precipitationProbabilityPercent = 5.0,
        capeJKg = 250.0,
        freezingLevelHeightM = 2_800.0,
        shortwaveRadiationWm2 = 550.0,
        isDay = 1.0,
        pressureLevels = listOf(
            PressureLevelPoint(
                pressureHpa = 850,
                temperatureC = 9.0,
                dewPointC = 4.0,
                geopotentialHeightM = 1_450.0,
                windSpeedKmh = 20.0,
                windDirectionDeg = 250.0,
            ),
        ),
    )
}
