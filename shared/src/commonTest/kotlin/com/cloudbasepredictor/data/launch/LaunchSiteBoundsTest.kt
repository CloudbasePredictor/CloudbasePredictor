package com.cloudbasepredictor.data.launch

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class LaunchSiteBoundsTest {
    @Test
    fun normalizedForMap_roundsVisibleBoundsToStableGrid() {
        val bounds = LaunchSiteBounds.normalizedForMap(
            north = 45.307,
            south = 45.021,
            west = 5.881,
            east = 6.112,
            zoom = 10.0,
        )

        requireNotNull(bounds)
        assertEquals(45.50, bounds.north, 0.0)
        assertEquals(45.00, bounds.south, 0.0)
        assertEquals(5.75, bounds.west, 0.0)
        assertEquals(6.25, bounds.east, 0.0)
    }

    @Test
    fun key_isPlatformIndependentGridIndexKey() {
        val bounds = LaunchSiteBounds(north = 45.50, south = 45.00, west = 5.75, east = 6.25)

        // south:west:north:east grid indices at the 0.25 degree grid size.
        assertEquals("180:23:182:25", bounds.key)
    }

    @Test
    fun normalizedForMap_skipsLowZoomQueries() {
        val bounds = LaunchSiteBounds.normalizedForMap(
            north = 45.307,
            south = 45.021,
            west = 5.881,
            east = 6.112,
            zoom = 6.0,
        )

        assertNull(bounds)
    }

    @Test
    fun normalizedForMap_skipsQueriesWiderThanMaxSpan() {
        val bounds = LaunchSiteBounds.normalizedForMap(
            north = 50.0,
            south = 45.0,
            west = 5.0,
            east = 6.0,
            zoom = 10.0,
        )

        assertNull(bounds)
    }

    @Test
    fun normalizedForMap_rejectsInvalidCoordinates() {
        val bounds = LaunchSiteBounds.normalizedForMap(
            north = Double.NaN,
            south = 45.0,
            west = 5.0,
            east = 6.0,
            zoom = 10.0,
        )

        assertNull(bounds)
    }

    @Test
    fun normalizedForMap_overThe180thMeridian_holdsBothSides() {
        // Both ways to count: from the west over 180, and from the east over -180.
        for ((west, east) in listOf(179.6 to 180.6, -180.4 to -179.4)) {
            val bounds = LaunchSiteBounds.normalizedForMap(
                north = -16.6,
                south = -17.1,
                west = west,
                east = east,
                zoom = 10.0,
            )

            requireNotNull(bounds)
            assertTrue(bounds.contains(latitude = -17.0, longitude = 179.9), "west of the line")
            assertTrue(bounds.contains(latitude = -17.0, longitude = -179.9), "east of the line")
            assertFalse(bounds.contains(latitude = -17.0, longitude = -179.0))
            assertTrue(bounds.intersects(LaunchSiteBounds(north = -16.0, south = -18.0, west = 178.0, east = 180.0)))
            assertTrue(bounds.intersects(LaunchSiteBounds(north = -16.0, south = -18.0, west = -180.0, east = -178.0)))
            assertFalse(bounds.intersects(LaunchSiteBounds(north = -16.0, south = -18.0, west = -178.0, east = -176.0)))
        }
    }

    @Test
    fun contains_reflectsPointMembership() {
        val bounds = LaunchSiteBounds(north = 47.0, south = 46.0, west = 7.0, east = 8.0)

        assertTrue(bounds.contains(latitude = 46.5, longitude = 7.5))
        assertFalse(bounds.contains(latitude = 45.9, longitude = 7.5))
        assertFalse(bounds.contains(latitude = 46.5, longitude = 8.1))
    }

    @Test
    fun intersects_detectsOverlapAndDisjointBoxes() {
        val viewport = LaunchSiteBounds(north = 47.0, south = 46.0, west = 7.0, east = 8.0)
        val overlappingTile = LaunchSiteBounds(north = 48.0, south = 46.0, west = 8.0, east = 10.0)
        val disjointTile = LaunchSiteBounds(north = 54.0, south = 52.0, west = 12.0, east = 14.0)

        assertTrue(viewport.intersects(overlappingTile))
        assertTrue(overlappingTile.intersects(viewport))
        assertFalse(viewport.intersects(disjointTile))
    }
}
