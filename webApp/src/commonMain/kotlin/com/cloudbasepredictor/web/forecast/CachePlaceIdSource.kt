package com.cloudbasepredictor.web.forecast

import com.cloudbasepredictor.data.places.PlaceForecastSummary
import com.cloudbasepredictor.data.places.PlacesOverviewSource
import com.cloudbasepredictor.model.ForecastModel
import com.cloudbasepredictor.model.SavedPlace

/** The forecasts are saved by their point; a favorite keeps the id it was saved with. */
class CachePlaceIdSource(private val source: PlacesOverviewSource) : PlacesOverviewSource {
    override suspend fun saved(places: List<SavedPlace>, model: ForecastModel): Map<String, PlaceForecastSummary> {
        val byPoint = places.map { it to it.copy(id = it.pointId()) }
        val saved = source.saved(byPoint.map { it.second }, model)
        return byPoint.mapNotNull { (place, point) -> saved[point.id]?.let { place.id to it } }.toMap()
    }

    override suspend fun load(place: SavedPlace, model: ForecastModel): PlaceForecastSummary =
        source.load(place.copy(id = place.pointId()), model)

    override fun mayLoadByItself(): Boolean = source.mayLoadByItself()

    override val loadBudget get() = source.loadBudget
}

private fun SavedPlace.pointId(): String = SavedPlace.fromCoordinates(latitude, longitude).id
