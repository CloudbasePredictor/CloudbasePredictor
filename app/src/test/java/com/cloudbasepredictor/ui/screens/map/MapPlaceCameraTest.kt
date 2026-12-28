package com.cloudbasepredictor.ui.screens.map

import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import com.cloudbasepredictor.model.PlaceLocation
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.maplibre.compose.camera.CameraPosition
import org.maplibre.spatialk.geojson.Position

class MapPlaceCameraTest {
    @Test
    fun shows_endsAtTheEdgesOfTheWindow() {
        // At zoom 10 a degree of longitude is 1456 dp: half the width of the window is 0.124 degrees.
        val camera = camera(longitude = 11.5, latitude = 0.0)

        assertTrue(camera.shows(PlaceLocation(0.0, 11.62), PHONE))
        assertFalse(camera.shows(PlaceLocation(0.0, 11.63), PHONE))
        assertTrue(camera.shows(PlaceLocation(0.27, 11.5), PHONE))
        assertFalse(camera.shows(PlaceLocation(0.28, 11.5), PHONE))
    }

    @Test
    fun shows_stretchesWithTheLatitude() {
        val camera = camera(longitude = 11.5, latitude = 60.0)

        // The map is twice as large there, so half the height is only 0.137 degrees.
        assertTrue(camera.shows(PlaceLocation(60.13, 11.5), PHONE))
        assertFalse(camera.shows(PlaceLocation(60.15, 11.5), PHONE))
    }

    @Test
    fun shows_followsATurnedMap() {
        val camera = camera(longitude = 11.5, latitude = 0.0).copy(bearing = 90.0)

        assertTrue("east is up, where the window is long", camera.shows(PlaceLocation(0.0, 11.7), PHONE))
        assertFalse(camera.shows(PlaceLocation(0.2, 11.5), PHONE))
    }

    @Test
    fun shows_goesOnOverThe180thMeridian() {
        assertTrue(camera(longitude = 179.95, latitude = 0.0).shows(PlaceLocation(0.0, -179.95), PHONE))
    }

    @Test
    fun atPlace_zoomsInButNeverOut() {
        val place = PlaceLocation(47.6634, 11.5233)

        assertEquals(12.0, camera(longitude = 179.9, latitude = -16.8).atPlace(place).zoom, 0.0)
        assertEquals(14.0, camera(longitude = 179.9, latitude = -16.8).copy(zoom = 14.0).atPlace(place).zoom, 0.0)
    }

    private fun camera(longitude: Double, latitude: Double) =
        CameraPosition(target = Position(longitude = longitude, latitude = latitude), zoom = 10.0)

    private companion object {
        val PHONE = DpSize(360.dp, 800.dp)
    }
}
