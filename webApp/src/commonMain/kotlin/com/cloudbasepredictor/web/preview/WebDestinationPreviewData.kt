package com.cloudbasepredictor.web.preview

import com.cloudbasepredictor.data.map.MapLayerPreference
import com.cloudbasepredictor.data.theme.ThemePreference
import com.cloudbasepredictor.data.units.UnitPreset
import com.cloudbasepredictor.model.ForecastModel
import com.cloudbasepredictor.model.SavedPlace
import com.cloudbasepredictor.model.SharedFavorite
import com.cloudbasepredictor.model.SharedFavoritesSelection
import com.cloudbasepredictor.model.planFavoritesImport
import com.cloudbasepredictor.web.preferences.WebPreferencesState

object WebDestinationPreviewData {
    val favoritePlaces = listOf(
        SavedPlace(
            id = "place:47.6632:11.5564",
            name = "Brauneck",
            latitude = 47.6632,
            longitude = 11.5564,
            isFavorite = true,
        ),
        SavedPlace(
            id = "place:46.5580:10.0660",
            name = "Muottas Muragl",
            latitude = 46.558,
            longitude = 10.066,
            isFavorite = true,
        ),
        SavedPlace(
            id = "place:45.9237:6.8694",
            name = "Planpraz",
            latitude = 45.9237,
            longitude = 6.8694,
            isFavorite = true,
        ),
    )

    /** A link with Brauneck, saved here already, and two places that are new. */
    val sharedFavoritesImport = planFavoritesImport(
        saved = favoritePlaces,
        incoming = listOf(
            SharedFavorite("Brauneck", 47.6632, 11.5564),
            SharedFavorite("Pilatus Kulm", 46.9792, 8.2555),
            SharedFavorite("Monte Cucco", 43.3612, 12.7406),
        ),
    )

    /** Monte Cucco taken off, Pilatus Kulm still ticked. */
    val sharedFavoritesSelection = SharedFavoritesSelection().toggled(SharedFavorite("Monte Cucco", 43.3612, 12.7406))

    val preferences = WebPreferencesState(
        unitPreset = UnitPreset.AVIATION,
        themePreference = ThemePreference.AUTO,
        mapLayer = MapLayerPreference.OPENTOPOMAP,
        startWithFavorites = true,
        forecastModel = ForecastModel.ICON_SEAMLESS,
    )
}
