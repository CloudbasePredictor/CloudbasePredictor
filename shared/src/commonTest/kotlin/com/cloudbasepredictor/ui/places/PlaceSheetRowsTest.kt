package com.cloudbasepredictor.ui.places

import com.cloudbasepredictor.data.place.RecentPlace
import com.cloudbasepredictor.data.place.RecentPlaceKind
import com.cloudbasepredictor.data.units.AltitudeUnit
import com.cloudbasepredictor.model.LaunchSiteStatus
import com.cloudbasepredictor.model.LaunchSiteWind
import com.cloudbasepredictor.model.ParaglidingLaunchSite
import com.cloudbasepredictor.model.PlaceLocation
import com.cloudbasepredictor.model.SavedPlace
import com.cloudbasepredictor.ui.preview.PlacesSheetPreviewData
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class PlaceSheetRowsTest {
    private val texts = PlacesSheetPreviewData.rowTexts
    private val center = PlaceLocation(latitude = 47.0, longitude = 11.0)

    @Test
    fun launchSites_areNumberedNearestFirst() {
        val far = site("far", 47.2, 11.0)
        val near = site("near", 47.001, 11.0)
        val middle = site("middle", 47.05, 11.0)

        val rows = launchSiteSheetRows(listOf(far, near, middle), center, emptyList(), AltitudeUnit.METERS, texts)

        assertEquals(listOf("near", "middle", "far"), rows.map { it.launchSite?.id })
        assertEquals(listOf(1, 2, 3), rows.map { it.number })
    }

    @Test
    fun launchSites_keepOnlyTheLimit() {
        val sites = (1..30).map { site("s$it", 47.0 + it * 0.001, 11.0) }

        val rows = launchSiteSheetRows(sites, center, emptyList(), AltitudeUnit.METERS, texts, limit = 20)

        assertEquals(20, rows.size)
        assertEquals("s1", rows.first().launchSite?.id)
    }

    @Test
    fun launchSiteDetail_showsAltitudeBestDirectionsAndDistance() {
        val site = site("brauneck", 47.0036, 11.0, altitude = 1520, "S" to 2, "SW" to 2, "W" to 1)

        val row = launchSiteSheetRows(listOf(site), center, emptyList(), AltitudeUnit.METERS, texts).single()

        assertEquals("1520 m · best S, SW · 0.4 km", row.detail)
    }

    @Test
    fun launchSite_onAFavorite_isStarred() {
        val site = site("brauneck", 47.01, 11.0)
        val favorite = SavedPlace("fav", "Brauneck", 47.0101, 11.0, isFavorite = true)

        val row = launchSiteSheetRows(listOf(site), center, listOf(favorite), AltitudeUnit.METERS, texts).single()

        assertTrue(row.isFavorite)
        assertEquals(favorite, row.favorite)
    }

    @Test
    fun recent_describesKindAndTime() {
        val now = PlacesSheetPreviewData.NOW_MILLIS
        val rows = recentSheetRows(
            recent = listOf(
                RecentPlace(null, 47.6803, 11.5741, RecentPlaceKind.POINT, now - HOUR * 30),
                RecentPlace("Brauneck SW", 47.665, 11.518, RecentPlaceKind.LAUNCH_SITE, now - HOUR * 9),
            ),
            favorites = emptyList(),
            nowMillis = now,
            timeFormat = PlacesSheetPreviewData.timeFormat,
            texts = texts,
        )

        assertEquals(listOf("Brauneck SW", "47.6803, 11.5741"), rows.map { it.title })
        assertEquals("Launch site · today, 09:00", rows[0].detail)
        assertEquals("Point 47.6803, 11.5741 · yesterday, 12:00", rows[1].detail)
        assertFalse(rows[0].isFavorite)
    }

    @Test
    fun recent_listsAFavoriteOnceWithItsNewestTime() {
        val now = PlacesSheetPreviewData.NOW_MILLIS
        val favorite = SavedPlace("fav", "Brauneck, Bavaria", 47.6631, 11.5217, isFavorite = true)
        // About 100 m from the site, on its other side.
        val neighbour = SavedPlace("next", "Brauneck east", 47.6637, 11.5245, isFavorite = true)
        val recent = listOf(
            RecentPlace("Brauneck, Bavaria", 47.6631, 11.5217, RecentPlaceKind.FAVORITE, now - HOUR * 2),
            // The launch site 124 m from the favorite.
            RecentPlace("Brauneck", 47.6634, 11.5233, RecentPlaceKind.FAVORITE, now - HOUR),
        )
        fun rows(favorites: List<SavedPlace>) =
            recentSheetRows(recent, favorites, now, PlacesSheetPreviewData.timeFormat, texts)

        val row = rows(listOf(favorite)).single()
        assertEquals("Brauneck, Bavaria", row.title)
        assertEquals("Favorite · today, 17:00", row.detail)
        assertEquals(favorite, row.favorite)
        // Without the favorite they are two places again, and so they are with a favorite of their own each.
        assertEquals(listOf("Brauneck", "Brauneck, Bavaria"), rows(emptyList()).map { it.title })
        // Neither is called a favorite any more.
        assertEquals("Point 47.6631, 11.5217 · today, 16:00", rows(emptyList()).last().detail)
        assertEquals(listOf(neighbour, favorite), rows(listOf(favorite, neighbour)).map { it.favorite })
    }

    @Test
    fun recentLaunchSite_isAFavoriteOnlyWhileOneIsSavedThere() {
        val now = PlacesSheetPreviewData.NOW_MILLIS
        val recent = listOf(RecentPlace("Brauneck", 47.6634, 11.5233, RecentPlaceKind.LAUNCH_SITE, now - HOUR))
        val favorite = SavedPlace("fav", "Home", 47.6631, 11.5217, isFavorite = true)
        fun row(favorites: List<SavedPlace>) =
            recentSheetRows(recent, favorites, now, PlacesSheetPreviewData.timeFormat, texts).single()

        assertEquals("Home" to "Favorite · today, 17:00", row(listOf(favorite)).let { it.title to it.detail })
        assertEquals("Brauneck" to "Launch site · today, 17:00", row(emptyList()).let { it.title to it.detail })
    }

    @Test
    fun openedAt_namesTheWeekdayWithinAWeekAndTheDateBefore() {
        val now = PlacesSheetPreviewData.NOW_MILLIS
        val format = PlacesSheetPreviewData.timeFormat

        assertEquals("Fri", openedAtLabel(now - DAY * 4, now, format, texts))
        assertEquals(format.date(now - DAY * 8), openedAtLabel(now - DAY * 8, now, format, texts))
    }

    @Test
    fun bestDirections_fallBackToThePossibleOnes() {
        assertEquals("N, NE", bestDirectionsLabel(site("a", 47.0, 11.0, 0, "N" to 1, "NE" to 1), texts))
        assertNull(bestDirectionsLabel(site("b", 47.0, 11.0), texts))
    }

    @Test
    fun aRestrictedOrClosedLaunchSite_isLabelled() {
        val sites = listOf(null, LaunchSiteStatus.OPEN, LaunchSiteStatus.RESTRICTED, LaunchSiteStatus.CLOSED)
            .mapIndexed { index, status -> site("$index", 47.0 + index * 0.01, 11.0).copy(status = status) }

        val labels = launchSiteSheetRows(sites, center, emptyList(), AltitudeUnit.METERS, texts).map { it.status }

        assertEquals(
            listOf(null, null, LaunchSiteStatusLabel("Restricted", false), LaunchSiteStatusLabel("Closed", true)),
            labels,
        )
    }

    @Test
    fun distance_isFormattedInTheUnitsOfTheHeights() {
        assertEquals("0.1 km", formatDistance(20.0, AltitudeUnit.METERS))
        assertEquals("9.5 km", formatDistance(9_500.0, AltitudeUnit.METERS))
        assertEquals("38 km", formatDistance(38_200.0, AltitudeUnit.METERS))
        assertEquals("24 mi", formatDistance(38_200.0, AltitudeUnit.FEET))
        assertEquals("4987 ft", formatSiteAltitude(1520, AltitudeUnit.FEET))
    }

    @Test
    fun sheetBounds_surroundTheReference() {
        val bounds = launchSiteSheetBounds(center)

        assertTrue(bounds.isValid())
        assertTrue(bounds.contains(47.2, 11.3))
        assertFalse(bounds.contains(47.3, 11.0))
    }

    @Test
    fun sheetBounds_goOnOverThe180thMeridian() {
        val bounds = launchSiteSheetBounds(PlaceLocation(latitude = -16.8, longitude = 179.9))

        assertTrue(bounds.isValid())
        assertTrue(bounds.contains(-16.8, 179.8))
        assertTrue(bounds.contains(-16.8, -179.9))
    }

    private fun site(
        id: String,
        latitude: Double,
        longitude: Double,
        altitude: Int? = null,
        vararg orientations: Pair<String, Int>,
    ) = ParaglidingLaunchSite(
        id = id,
        name = id,
        latitude = latitude,
        longitude = longitude,
        altitudeMeters = altitude?.takeIf { it > 0 },
        wind = LaunchSiteWind(
            good = orientations.filter { it.second == 2 }.map { it.first },
            possible = orientations.filter { it.second == 1 }.map { it.first },
        ),
    )

    private companion object {
        const val HOUR = 3_600_000L
        const val DAY = 86_400_000L
    }
}
