package com.cloudbasepredictor.ui.screens.forecast

import com.cloudbasepredictor.data.forecast.DEFAULT_TOP_ALTITUDE_KM
import com.cloudbasepredictor.data.forecast.ForecastModeRepository
import com.cloudbasepredictor.data.forecast.ForecastViewportRepository
import com.cloudbasepredictor.data.place.PlaceRepository
import com.cloudbasepredictor.model.ForecastMode
import com.cloudbasepredictor.model.SavedPlace
import com.cloudbasepredictor.ui.text.AppStringResources
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

internal class FakePlaceRepository : PlaceRepository {
    private val mutableFavoritePlaces = MutableStateFlow<List<SavedPlace>>(emptyList())

    override fun observeFavoritePlaces(): Flow<List<SavedPlace>> = mutableFavoritePlaces.asStateFlow()

    override suspend fun saveFavoritePlace(place: SavedPlace): Boolean {
        mutableFavoritePlaces.value = listOf(place)
        return true
    }

    override suspend fun deleteFavorite(placeId: String) = true
}

internal class FakeForecastModeRepository : ForecastModeRepository {
    private val mutableSelectedMode = MutableStateFlow(ForecastMode.THERMIC)

    override val selectedMode: StateFlow<ForecastMode> = mutableSelectedMode.asStateFlow()

    override fun selectMode(mode: ForecastMode) {
        mutableSelectedMode.value = mode
    }
}

internal class FakeForecastViewportRepository : ForecastViewportRepository {
    private val mutableVisibleTopAltitudeKm = MutableStateFlow(DEFAULT_TOP_ALTITUDE_KM)

    override val visibleTopAltitudeKm: StateFlow<Float> = mutableVisibleTopAltitudeKm.asStateFlow()

    override fun setVisibleTopAltitudeKm(value: Float) {
        mutableVisibleTopAltitudeKm.value = value
    }

    override fun readStuveTopAltitudeKm(): Float? = null

    override fun saveStuveTopAltitudeKm(value: Float) = Unit
}

internal class FakeAppStringResources : AppStringResources {
    override fun getString(resId: Int): String = "res:$resId"

    override fun getString(resId: Int, vararg formatArgs: Any): String =
        "res:$resId${formatArgs.joinToString(prefix = "(", postfix = ")")}"

    override fun formatWeekday(date: ForecastDate): String = "weekday:${date.toIsoString()}"

    override fun formatDayMonth(date: ForecastDate): String = "date:${date.toIsoString()}"
}
