package com.cloudbasepredictor.data.places

import com.cloudbasepredictor.model.SavedPlace
import com.cloudbasepredictor.ui.places.buildPlacesOverviewRows
import com.cloudbasepredictor.ui.preview.PlacesOverviewPreviewData
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class PlacesOverviewRowsTest {
    private val current = place("Brauneck", 47.6635, 11.5237)
    private val wallberg = place("Wallberg", 47.6650, 11.7920)
    private val blomberg = place("Blomberg", 47.7400, 11.5050)
    private val annecy = place("Annecy", 45.8130, 6.2470)
    private val bassano = place("Bassano", 45.8040, 11.7660)

    @Test
    fun theNearPlacesComeFirstByDistanceWithThePlaceOnScreenAtTheirTop() {
        val favorites = listOf(annecy, wallberg, current, bassano, blomberg)
        val rows = buildPlacesOverviewRows(current, favorites, PlacesOverviewState.EMPTY)

        assertEquals(listOf("Brauneck", "Blomberg", "Wallberg"), rows.near.map { it.place.name })
        assertTrue(rows.near.first().isCurrent)
        assertEquals(listOf("Bassano", "Annecy"), rows.farther.map { it.place.name })
    }

    @Test
    fun withoutAPlaceOnScreenEveryFavoriteIsAFartherOneByName() {
        val rows = buildPlacesOverviewRows(null, listOf(wallberg, annecy, blomberg), PlacesOverviewState.EMPTY)

        assertEquals(emptyList(), rows.near)
        assertEquals(listOf("Annecy", "Blomberg", "Wallberg"), rows.farther.map { it.place.name })
    }

    @Test
    fun thePreviewWeekHasAnEntryForEveryFavorite() {
        val data = PlacesOverviewPreviewData
        val rows = buildPlacesOverviewRows(data.brauneck, data.favoritePlaces, data.state)

        assertEquals(data.favoritePlaces.size, rows.near.size + rows.farther.size)
        assertTrue(data.state.entries.values.mapNotNull { it.forecast }.all { it.summary.days.isNotEmpty() })
    }

    private fun place(name: String, latitude: Double, longitude: Double) =
        SavedPlace.fromCoordinates(latitude, longitude).copy(name = name, isFavorite = true)
}
