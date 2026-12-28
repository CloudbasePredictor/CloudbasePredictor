package com.cloudbasepredictor.ui.screens.map

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.cloudbasepredictor.data.forecast.ForecastModeRepository
import com.cloudbasepredictor.data.places.PlacesOverviewSource
import com.cloudbasepredictor.data.preferences.UserPreferences
import com.cloudbasepredictor.data.time.AppClock
import com.cloudbasepredictor.model.ForecastLink
import com.cloudbasepredictor.model.ForecastModel
import com.cloudbasepredictor.model.SavedPlace
import com.cloudbasepredictor.ui.places.FavoritesPlacesState
import com.cloudbasepredictor.ui.places.LocalTimeFormat
import com.cloudbasepredictor.ui.places.placesSheetDays
import com.cloudbasepredictor.ui.screens.forecast.ForecastDayChipUiModel
import com.cloudbasepredictor.ui.screens.forecast.toForecastLink
import com.cloudbasepredictor.ui.text.AndroidForecastTexts
import com.cloudbasepredictor.ui.text.AppStringResources
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesIntoMap
import dev.zacsweers.metro.Inject
import dev.zacsweers.metrox.viewmodel.ViewModelKey
import kotlinx.coroutines.flow.StateFlow

/** The favorites of the map and the rail: the shared list of places, with the forecasts the app saved. */
@ContributesIntoMap(AppScope::class)
@ViewModelKey
class FavoritesPlacesViewModel @Inject constructor(
    placesOverviewSource: PlacesOverviewSource,
    private val clock: AppClock,
    userPreferences: UserPreferences,
    private val forecastModeRepository: ForecastModeRepository,
    stringResources: AppStringResources,
) : ViewModel() {
    val places = FavoritesPlacesState(placesOverviewSource, clock::nowMillis)
    val model: StateFlow<ForecastModel> = userPreferences.forecastModel
    private val forecastTexts = AndroidForecastTexts(stringResources)

    fun nowMillis(): Long = clock.nowMillis()

    fun days(timeFormat: LocalTimeFormat): List<ForecastDayChipUiModel> =
        placesSheetDays(clock.nowMillis(), timeFormat, forecastTexts)

    fun load(place: SavedPlace) = places.load(viewModelScope, place, model.value)

    /** The same link as from the list of places of the forecast. */
    internal fun linkTo(place: SavedPlace): ForecastLink =
        place.toForecastLink(model.value, forecastModeRepository.selectedMode.value)
}
