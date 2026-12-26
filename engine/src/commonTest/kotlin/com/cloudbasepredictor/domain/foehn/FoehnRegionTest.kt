package com.cloudbasepredictor.domain.foehn

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Coordinates of places are those of the town centre or the summit, rounded to about 100 m, as listed by Wikipedia
 * (consulted 2026-12-24).
 */
class FoehnRegionTest {

    @Test
    fun distancesMatchTheCalibration() {
        // Distances to the main ridge the limits were scored with.
        listOf(
            Place("Brauneck", 47.6656, 11.5214) to 72.0,
            Place("Kampenwand", 47.7548, 12.3536) to 75.0,
            Place("Hochfelln", 47.7622, 12.5578) to 76.0,
            Place("Saentis", 47.2494, 9.3433) to 82.0,
            Place("Munich", 48.1372, 11.5755) to 123.0,
            Place("Kempten", 47.7267, 10.3139) to 101.0,
            Place("Zurich", 47.3769, 8.5417) to 91.0,
        ).forEach { (place, km) ->
            val position = AlpineMainRidge.position(place.latitude, place.longitude)
            assertEquals(RidgeSide.NORTH, position.side, place.name)
            assertEquals(km, position.distanceKm, 1.0, place.name)
        }
    }

    @Test
    fun sideFollowsTheNearestSegment() {
        assertEquals(RidgeSide.SOUTH, AlpineMainRidge.position(46.1670, 8.7943).side, "Locarno")
        assertEquals(RidgeSide.SOUTH, AlpineMainRidge.position(46.4983, 11.3548).side, "Bolzano")
        assertEquals(RidgeSide.NORTH, AlpineMainRidge.position(47.2692, 11.4041).side, "Innsbruck")
        assertEquals(RidgeSide.NORTH, AlpineMainRidge.position(46.8804, 8.6444).side, "Altdorf")
    }

    @Test
    fun placesOutsideTheRegionGetNothing() {
        listOf(
            Place("Roldanillo, Colombia", 4.4125, -76.1547),
            Place("Munich", 48.1372, 11.5755),
            Place("Chamonix", 45.9237, 6.8694),
            Place("Kempten", 47.7267, 10.3139),
            Place("Zurich", 47.3769, 8.5417),
            Place("Geneva", 46.2044, 6.1432),
            Place("Salzburg, east of 12.8 E", 47.8095, 13.0550),
            Place("Trento, beyond 85 km south of the ridge", 46.0667, 11.1167),
        ).forEach { place -> assertNull(FoehnRegion.locate(place.latitude, place.longitude), place.name) }
    }

    @Test
    fun placesInTheRegionGetTheirSectorAndZone() {
        listOf(
            Expected(Place("Brauneck", 47.6656, 11.5214), FoehnSector.TYROL, FoehnZone.NORTH_FAR),
            Expected(Place("Innsbruck", 47.2692, 11.4041), FoehnSector.TYROL, FoehnZone.NORTH_VALLEY),
            Expected(Place("Mayrhofen", 47.1667, 11.8667), FoehnSector.TYROL, FoehnZone.NORTH_RIDGE),
            Expected(Place("Sterzing", 46.8967, 11.4306), FoehnSector.TYROL, FoehnZone.TYROL_SOUTH_RIDGE),
            Expected(Place("Merano", 46.6713, 11.1525), FoehnSector.TYROL, FoehnZone.TYROL_SOUTH_VALLEY),
            Expected(Place("Schlanders", 46.6276, 10.7739), FoehnSector.TYROL, FoehnZone.TYROL_SOUTH_VALLEY),
            Expected(Place("Brixen", 46.7176, 11.6572), FoehnSector.TYROL, FoehnZone.TYROL_SOUTH_VALLEY),
            Expected(Place("Lienz", 46.8297, 12.7697), FoehnSector.TYROL, FoehnZone.TYROL_SOUTH_VALLEY),
            Expected(Place("Bolzano", 46.4983, 11.3548), FoehnSector.TYROL, FoehnZone.TYROL_SOUTH_FAR),
            Expected(Place("Mühlbach", 46.7969, 11.6669), FoehnSector.TYROL, FoehnZone.TYROL_SOUTH_VALLEY),
            Expected(Place("Bruneck", 46.7966, 11.9375), FoehnSector.TYROL, FoehnZone.TYROL_SOUTH_VALLEY),
            Expected(Place("Innichen", 46.7331, 12.2811), FoehnSector.TYROL, FoehnZone.TYROL_SOUTH_VALLEY),
            Expected(Place("Altdorf", 46.8804, 8.6444), FoehnSector.SWISS, FoehnZone.NORTH_VALLEY),
            Expected(Place("Locarno", 46.1670, 8.7943), FoehnSector.SWISS, FoehnZone.SWISS_SOUTH_VALLEY),
            Expected(Place("Lugano", 46.0037, 8.9511), FoehnSector.SWISS, FoehnZone.SWISS_SOUTH_FAR),
            Expected(Place("Fiesch", 46.4000, 8.1350), FoehnSector.SWISS, FoehnZone.NORTH_RIDGE),
            Expected(Place("Saentis", 47.2494, 9.3433), FoehnSector.SWISS, FoehnZone.NORTH_FAR),
            Expected(Place("Aosta", 45.7370, 7.3201), FoehnSector.SWISS, FoehnZone.SWISS_SOUTH_VALLEY),
        ).forEach { expected ->
            val place = assertNotNull(FoehnRegion.locate(expected.place.latitude, expected.place.longitude))
            assertEquals(expected.sector, place.sector, expected.place.name)
            assertEquals(expected.zone, place.zone, expected.place.name)
        }
    }

    @Test
    fun westernExceptionTakesTheFarLimitsInLowerValaisChablaisAndTheBerneseLowland() {
        listOf(
            Place("Sion", 46.2311, 7.3589),
            Place("Evionnaz", 46.1817, 7.0228),
            Place("Aigle", 46.3181, 6.9706),
            Place("Interlaken", 46.6863, 7.8632),
        ).forEach { place ->
            val located = assertNotNull(FoehnRegion.locate(place.latitude, place.longitude), place.name)
            assertTrue(located.inWesternException, place.name)
            assertTrue(located.ridge.distanceKm < FoehnRegion.NORTH_NEAR_LIMIT_KM, place.name)
            assertEquals(FoehnZone.NORTH_WEST, located.zone, place.name)
        }
    }

    @Test
    fun westernExceptionLeavesTheValleysWithFoehnToTheNormalRule() {
        listOf(
            Place("Visp", 46.2934, 7.8815),
            Place("Crans-Montana", 46.3130, 7.4880),
            Place("Adelboden", 46.4920, 7.5600),
            Place("Grindelwald", 46.6242, 8.0414),
            Place("Meiringen", 46.7272, 8.1872),
        ).forEach { place ->
            val located = assertNotNull(FoehnRegion.locate(place.latitude, place.longitude), place.name)
            assertFalse(located.inWesternException, place.name)
            assertTrue(located.zone == FoehnZone.NORTH_RIDGE || located.zone == FoehnZone.NORTH_VALLEY, place.name)
        }
    }

    @Test
    fun westernExceptionIsForTheNorthSideOnly() {
        // Aosta lies inside the first box, but south of the ridge.
        val aosta = assertNotNull(FoehnRegion.locate(45.7370, 7.3201))
        assertFalse(aosta.inWesternException)
    }

    @Test
    fun zonesChangeAtTheirLimits() {
        // As in the study: a place exactly at a limit belongs to the zone beyond it.
        fun zone(side: RidgeSide, km: Double) = FoehnRegion.zoneOf(RidgePosition(side, km), inException = false)

        assertEquals(FoehnZone.NORTH_RIDGE, zone(RidgeSide.NORTH, 0.0))
        assertEquals(FoehnZone.NORTH_RIDGE, zone(RidgeSide.NORTH, 14.99))
        assertEquals(FoehnZone.NORTH_VALLEY, zone(RidgeSide.NORTH, 15.0))
        assertEquals(FoehnZone.NORTH_VALLEY, zone(RidgeSide.NORTH, 64.99))
        assertEquals(FoehnZone.NORTH_FAR, zone(RidgeSide.NORTH, 65.0))
        assertEquals(FoehnZone.SWISS_SOUTH_RIDGE, zone(RidgeSide.SOUTH, 0.0))
        assertEquals(FoehnZone.SWISS_SOUTH_RIDGE, zone(RidgeSide.SOUTH, 14.99))
        assertEquals(FoehnZone.SWISS_SOUTH_VALLEY, zone(RidgeSide.SOUTH, 15.0))
        assertEquals(FoehnZone.SWISS_SOUTH_VALLEY, zone(RidgeSide.SOUTH, 49.99))
        assertEquals(FoehnZone.SWISS_SOUTH_FAR, zone(RidgeSide.SOUTH, 50.0))
        assertEquals(FoehnZone.NORTH_WEST, FoehnRegion.zoneOf(RidgePosition(RidgeSide.NORTH, 10.0), inException = true))
    }

    @Test
    fun tyrolZonesChangeAtTheirLimits() {
        // A place exactly at a limit belongs to the zone beyond it.
        fun zone(side: RidgeSide, km: Double, puster: Boolean = false) =
            FoehnRegion.tyrolZoneOf(RidgePosition(side, km), inPusterValley = puster)

        assertEquals(FoehnZone.NORTH_RIDGE, zone(RidgeSide.NORTH, 14.99))
        assertEquals(FoehnZone.NORTH_VALLEY, zone(RidgeSide.NORTH, 15.0))
        assertEquals(FoehnZone.NORTH_VALLEY, zone(RidgeSide.NORTH, 64.99))
        assertEquals(FoehnZone.NORTH_FAR, zone(RidgeSide.NORTH, 65.0), "the Bavarian mountains")
        assertEquals(FoehnZone.TYROL_SOUTH_RIDGE, zone(RidgeSide.SOUTH, 14.99))
        assertEquals(FoehnZone.TYROL_SOUTH_VALLEY, zone(RidgeSide.SOUTH, 15.0))
        assertEquals(FoehnZone.TYROL_SOUTH_VALLEY, zone(RidgeSide.SOUTH, 39.99))
        assertEquals(FoehnZone.TYROL_SOUTH_FAR, zone(RidgeSide.SOUTH, 40.0))
        assertEquals(FoehnZone.TYROL_SOUTH_FAR, zone(RidgeSide.SOUTH, 85.0))
        assertEquals(FoehnZone.TYROL_SOUTH_VALLEY, zone(RidgeSide.SOUTH, 45.0, puster = true), "the Puster valley")
        assertEquals(FoehnZone.TYROL_SOUTH_RIDGE, zone(RidgeSide.SOUTH, 10.0, puster = true), "the ridge zone first")
    }

    @Test
    fun southTyrolEndsAt85Km() {
        // Due south of the segment from 47.00 11.51 to 47.08 12.19 the distance is nearly the latitude difference.
        assertNotNull(FoehnRegion.locate(46.30, 11.9), "Feltre side, about 80 km")
        assertNull(FoehnRegion.locate(46.15, 11.9), "about 97 km")
    }

    @Test
    fun regionEndsAt85Km() {
        // Due north of the segment along 46.56 N between 8.56 and 8.80 E, so the distance is exact.
        val kmPerDegree = AlpineMainRidge.KM_PER_DEGREE
        val inside = assertNotNull(FoehnRegion.locate(46.56 + 84.9 / kmPerDegree, 8.68))
        assertEquals(84.9, inside.ridge.distanceKm, 0.01)
        assertEquals(FoehnZone.NORTH_FAR, inside.zone)
        assertNull(FoehnRegion.locate(46.56 + 85.1 / kmPerDegree, 8.68))
    }

    @Test
    fun regionEndsAtItsLongitudes() {
        assertNull(FoehnRegion.locate(46.40, 6.79), "west of 6.8 E")
        assertEquals(FoehnSector.SWISS, FoehnRegion.locate(46.40, 6.81)?.sector, "east of 6.8 E")
        assertNull(FoehnRegion.locate(47.60, 12.81), "east of 12.8 E")
        assertEquals(FoehnSector.TYROL, FoehnRegion.locate(47.60, 12.79)?.sector, "west of 12.8 E")
        assertEquals(FoehnSector.SWISS, FoehnRegion.locate(46.80, 9.79)?.sector, "west of 9.8 E")
        assertEquals(FoehnSector.TYROL, FoehnRegion.locate(46.80, 9.81)?.sector, "east of 9.8 E")
    }

    @Test
    fun westOf7EOnlyNorthOf46Point15N() {
        assertNull(FoehnRegion.locate(46.14, 6.95), "Mont Blanc side")
        assertNotNull(FoehnRegion.locate(46.16, 6.95), "Champery side")
        assertNotNull(FoehnRegion.locate(46.14, 7.01), "Martigny side")
    }

    private data class Place(val name: String, val latitude: Double, val longitude: Double)

    private data class Expected(val place: Place, val sector: FoehnSector, val zone: FoehnZone)
}
