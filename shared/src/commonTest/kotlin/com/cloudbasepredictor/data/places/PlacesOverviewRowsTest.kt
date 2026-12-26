package com.cloudbasepredictor.data.places

import com.cloudbasepredictor.model.PlaceLocation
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

    /** In Verona, south of the Alps. */
    private val device = PlaceLocation(latitude = 45.4384, longitude = 10.9916)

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
    fun withAKnownDevice_theMapListKeepsItsOrder_andMeasuresFromTheDevice() {
        val rows = buildPlacesOverviewRows(null, listOf(wallberg, annecy, blomberg), PlacesOverviewState.EMPTY, device)

        assertEquals(listOf("Annecy", "Blomberg", "Wallberg"), rows.farther.map { it.place.name })
        assertTrue(rows.isFromDevice)
        assertEquals(blomberg.distanceMetersTo(device.latitude, device.longitude), rows.farther[1].distanceMeters)
    }

    @Test
    fun byDistanceFromTheDevice_theNearestComeFirst_belowThePlaceOnScreen() {
        val favorites = listOf(annecy, wallberg, current, bassano, blomberg)

        val rows = buildPlacesOverviewRows(current, favorites, PlacesOverviewState.EMPTY, device, true)

        assertEquals(listOf("Brauneck"), rows.near.map { it.place.name })
        assertEquals(listOf("Bassano", "Wallberg", "Blomberg", "Annecy"), rows.farther.map { it.place.name })
        assertTrue(rows.isByDistanceFromDevice)
        // Without a device the choice changes nothing.
        assertEquals(
            buildPlacesOverviewRows(current, favorites, PlacesOverviewState.EMPTY),
            buildPlacesOverviewRows(current, favorites, PlacesOverviewState.EMPTY, null, true),
        )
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
