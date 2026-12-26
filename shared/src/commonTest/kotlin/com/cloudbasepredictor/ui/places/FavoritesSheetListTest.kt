package com.cloudbasepredictor.ui.places

import com.cloudbasepredictor.data.units.AltitudeUnit
import com.cloudbasepredictor.model.PlaceLocation
import com.cloudbasepredictor.model.SavedPlace
import com.cloudbasepredictor.ui.preview.PlacesSheetPreviewData
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class FavoritesSheetListTest {
    private val strings = PlacesSheetPreviewData.strings
    private val here = PlaceLocation(47.0, 11.0)
    private val far = SavedPlace("far", "Far hill", 48.0, 11.0, isFavorite = true)
    private val near = SavedPlace("near", "Near hill", 47.01, 11.0, isFavorite = true)

    private fun list(reference: DistanceReference?, nearestFirst: Boolean = false, onChange: (Boolean) -> Unit = {}) =
        favoritesSheetList(listOf(far, near), reference, AltitudeUnit.METERS, nearestFirst, onChange, strings)

    @Test
    fun withoutAReference_thereAreNoDistancesAndNoOrderChoice() {
        val list = list(reference = null)
        assertNull(list.subtitle)
        assertTrue(list.choices.isEmpty())
        assertEquals(listOf("Far hill", "Near hill"), list.rows.map { it.title })
    }

    @Test
    fun fromTheMapCenter_distancesShowButTheOrderStays() {
        val list = list(DistanceReference(here, isDevice = false), nearestFirst = true)
        assertEquals(strings.distancesFromMapCenter, list.subtitle)
        assertTrue(list.choices.isEmpty())
        assertEquals(listOf("Far hill", "Near hill"), list.rows.map { it.title })
    }

    @Test
    fun fromTheDevice_nearestFirstIsAnOption() {
        var chosen: Boolean? = null
        val saved = list(DistanceReference(here, isDevice = true), onChange = { chosen = it })
        assertEquals(strings.distancesFromYou, saved.subtitle)
        assertEquals(listOf(strings.savedOrder, strings.nearestFirst), saved.choices.map { it.label })
        assertEquals(listOf(true, false), saved.choices.map { it.isSelected })
        saved.choices[1].onClick()
        assertEquals(true, chosen)

        val nearest = list(DistanceReference(here, isDevice = true), nearestFirst = true)
        assertEquals(listOf("Near hill", "Far hill"), nearest.rows.map { it.title })
    }

    @Test
    fun oneFavorite_hasNoOrderChoice() {
        val list = favoritesSheetList(
            listOf(near), DistanceReference(here, isDevice = true), AltitudeUnit.METERS, false, {}, strings,
        )
        assertTrue(list.choices.isEmpty())
    }
}
