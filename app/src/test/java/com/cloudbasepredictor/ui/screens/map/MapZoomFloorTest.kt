package com.cloudbasepredictor.ui.screens.map

import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Test

/** The least zoom of a map is where the world, 512 dp high at zoom 0, is as high as the map. */
class MapZoomFloorTest {
    @Test
    fun aMapLowerThanTheWorld_zoomsOutToTheLibraryLimit() {
        assertEquals(0.0, mapZoomLimits(400.dp).min, 0.0)
        assertEquals(0.0, mapZoomLimits(0.dp).min, 0.0)
    }

    @Test
    fun aTallerMap_stopsWhereTheWorldFillsIt() {
        assertEquals(1.0, mapZoomLimits(1024.dp).min, 1e-9)
        assertEquals(20.0, mapZoomLimits(1024.dp).max, 0.0)
    }
}
