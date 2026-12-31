package com.cloudbasepredictor.web.preview

import kotlinx.coroutines.flow.emptyFlow
import com.cloudbasepredictor.data.launch.LaunchSiteBounds
import com.cloudbasepredictor.data.launch.LaunchSiteRepository
import com.cloudbasepredictor.data.launch.LaunchTextTranslationStore
import com.cloudbasepredictor.data.place.RecentPlacesStore
import com.cloudbasepredictor.data.storage.InMemoryKeyValueStorage
import com.cloudbasepredictor.model.ParaglidingLaunchSite
import com.cloudbasepredictor.model.PlaceLocation
import com.cloudbasepredictor.model.SavedPlace
import com.cloudbasepredictor.ui.preview.PlacesSheetPreviewData
import com.cloudbasepredictor.ui.screens.forecast.ForecastScreenActions
import com.cloudbasepredictor.web.WebDestination
import com.cloudbasepredictor.web.WebRouteState
import com.cloudbasepredictor.web.map.WebMapPlaces
import com.cloudbasepredictor.web.preferences.WebPreferencesState

object WebPreviewData {
    val launchSiteRepository: LaunchSiteRepository = object : LaunchSiteRepository {
        override fun translations(language: String) = emptyFlow<Nothing>()
        override suspend fun getLaunchSites(bounds: LaunchSiteBounds): List<ParaglidingLaunchSite> =
            emptyList()
    }

    val brauneck = PlaceLocation(
        latitude = 47.6636,
        longitude = 11.5269,
        name = "Brauneck",
    )
    val mapRoute = WebRouteState(
        destination = WebDestination.Map,
        location = brauneck,
    )
    val favoritePlaces = listOf(
        SavedPlace.fromCoordinates(brauneck.latitude, brauneck.longitude).copy(
            name = requireNotNull(brauneck.name),
            isFavorite = true,
        ),
    )
    val preferences = WebPreferencesState()

    /** Recent places in memory, at the time of the preview data of the sheets. */
    val mapPlaces = WebMapPlaces(
        recent = RecentPlacesStore(InMemoryKeyValueStorage()) { PlacesSheetPreviewData.NOW_MILLIS },
        timeFormat = PlacesSheetPreviewData.timeFormat,
        nowMillis = { PlacesSheetPreviewData.NOW_MILLIS },
        launchTextTranslations = LaunchTextTranslationStore(InMemoryKeyValueStorage()),
    )
    internal val forecastScreenActions = ForecastScreenActions(
        onDateSelected = {},
        onModeSelected = {},
        onVisibleTopAltitudeChanged = {},
        onStuveHourChanged = {},
        onSaveFavorite = {},
        onDeleteFavorite = {},
        onFavoriteSelected = {},
        onShareLink = {},
        onRefresh = {},
        onModelSelected = {},
        onOpenMap = null,
    )
}
