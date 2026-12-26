package com.cloudbasepredictor.data.map

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class MapLayerPreferenceTest {
    @Test
    fun layerOrderAndAttributionStayStableAcrossPlatforms() {
        assertEquals(
            listOf(
                MapLayerPreference.OPENFREEMAP,
                MapLayerPreference.OPENTOPOMAP,
                MapLayerPreference.NASA_GIBS,
                MapLayerPreference.ESRI_WORLD_IMAGERY,
            ),
            MapLayerPreference.entries,
        )
        MapLayerPreference.entries.forEach { layer ->
            assertTrue(layer.attributionCompact.isNotBlank())
            assertTrue(layer.attributionFull.isNotBlank())
        }
    }

    /** Closer than level 18 Esri shows its placeholder at most flying sites; the map stretches 18 instead. */
    @Test
    fun esriImageryStopsAtLevel18() {
        assertEquals(18, ESRI_WORLD_IMAGERY_MAX_NATIVE_ZOOM)
    }
}
