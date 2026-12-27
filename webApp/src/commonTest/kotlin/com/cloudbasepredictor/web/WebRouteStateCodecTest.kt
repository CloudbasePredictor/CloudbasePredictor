package com.cloudbasepredictor.web

import com.cloudbasepredictor.model.ForecastLink
import com.cloudbasepredictor.model.ForecastMode
import com.cloudbasepredictor.model.ForecastModel
import com.cloudbasepredictor.model.PlaceLocation
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class WebRouteStateCodecTest {
    @Test
    fun stuveHourIsKeptWithinTheRenderedForecastWindow() {
        assertNull(WebRouteStateCodec.decode("#/?lat=47&lon=11&hour=23").hour)
        val location = PlaceLocation(47.0, 11.0, "Test")
        val encoded = WebRouteStateCodec.encodeFragment(
            WebRouteState(location = location, hour = 2),
        )
        assertTrue(encoded.contains("hour=6"))
    }

    @Test
    fun anAddressWithoutAnHourStaysWithoutOneAndDiffersFromAChosenNoon() {
        val open = WebRouteStateCodec.decode(PLACE)
        val noon = WebRouteStateCodec.decode("$PLACE&hour=12")

        assertNull(open.hour)
        assertFalse("hour=" in WebRouteStateCodec.encodeFragment(open))
        assertEquals(12, noon.hour)
        assertTrue("hour=12" in WebRouteStateCodec.encodeFragment(noon))
    }

    @Test
    fun theHourStaysAtItsPoint() {
        val opened = WebRouteStateCodec.decode("$PLACE&hour=15")

        assertEquals(15, opened.movedTo(PlaceLocation(47.0, 11.0, "Renamed")).hour)
        assertNull(opened.movedTo(PlaceLocation(48.0, 12.0)).hour)
    }

    @Test
    fun everyDestinationRoundTripsThroughFragment() {
        WebDestination.entries.forEach { destination ->
            val state = WebRouteState(destination)

            assertEquals(state, WebRouteStateCodec.decode(WebRouteStateCodec.encodeFragment(state)))
        }
    }

    @Test
    fun rootAndUnknownFragmentsFallBackToMap() {
        val map = WebRouteState(WebDestination.Map)

        assertEquals(map, WebRouteStateCodec.decode(null))
        assertEquals(map, WebRouteStateCodec.decode("#/"))
        assertEquals(map, WebRouteStateCodec.decode("#/not-a-route"))
    }

    @Test
    fun emptyFragmentOpensMapButLegacyLocationLinksOpenForecast() {
        assertEquals(WebDestination.Map, WebRouteStateCodec.decode("").destination)
        assertEquals(WebDestination.Map, WebRouteStateCodec.decode("#/").destination)

        val legacy = WebRouteStateCodec.decode("#/?lat=47.6631&lon=11.5217&name=Brauneck")
        assertEquals(WebDestination.Forecast, legacy.destination)
        assertEquals(PlaceLocation(47.6631, 11.5217, "Brauneck"), legacy.location)
    }

    @Test
    fun aLinkWithTheFormerNameOfAromeOpensArome() {
        val link = WebRouteStateCodec.decode("#/forecast?lat=45.9&lon=6.1&model=meteofrance_arome_france_hd")

        assertEquals(ForecastModel.METEOFRANCE_AROME, link.model)
    }

    @Test
    fun forecastAndMapEncodeToExplicitSlugs() {
        assertEquals("#/map", WebRouteStateCodec.encodeFragment(WebRouteState(WebDestination.Map)))
        assertEquals(
            "#/forecast",
            WebRouteStateCodec.encodeFragment(WebRouteState(WebDestination.Forecast)),
        )
    }

    @Test
    fun mapStateWithLocationRoundTripsWithoutBecomingForecast() {
        val state = WebRouteState(
            destination = WebDestination.Map,
            location = PlaceLocation(47.0, 11.0, "Test"),
        )

        assertEquals(state, WebRouteStateCodec.decode(WebRouteStateCodec.encodeFragment(state)))
    }

    @Test
    fun persistedModelBecomesTheDefaultWhenTheUrlDoesNotOverrideIt() {
        assertEquals(
            ForecastModel.ECMWF_IFS,
            WebRouteStateCodec.decode(
                fragment = "#/",
                defaultModel = ForecastModel.ECMWF_IFS,
            ).model,
        )
    }

    @Test
    fun legacyFavoritesRouteRedirectsToMapAcceptingQueriesAndTrailingSlashes() {
        assertEquals(
            WebRouteState(WebDestination.Map),
            WebRouteStateCodec.decode("#/favorites/?from=forecast"),
        )
    }

    @Test
    fun encodedPathIsScopedToGitHubPagesBasePath() {
        assertEquals(
            "/CloudbasePredictor/#/settings",
            WebRouteStateCodec.encodePath(WebRouteState(WebDestination.Settings)),
        )
        assertEquals(
            "/preview/#/map",
            WebRouteStateCodec.encodePath(
                state = WebRouteState(WebDestination.Map),
                basePath = "preview",
            ),
        )
    }

    @Test
    fun forecastStateRoundTripsThroughShareableHash() {
        val state = WebRouteState(
            destination = WebDestination.Forecast,
            location = PlaceLocation(47.6631, 11.5217, "Brauneck Süd"),
            model = ForecastModel.ICON_D2,
            mode = ForecastMode.STUVE,
            dayIndex = 2,
            hour = 15,
        )

        assertEquals(state, WebRouteStateCodec.decode(WebRouteStateCodec.encodeFragment(state)))
    }

    @Test
    fun destinationOrLocationChangesCountAsNavigation() {
        val base = WebRouteState(
            destination = WebDestination.Forecast,
            location = PlaceLocation(47.0, 11.0, "A"),
        )

        assertTrue(
            isRouteNavigation(base, base.copy(destination = WebDestination.Map)),
        )
        assertTrue(
            isRouteNavigation(base, base.copy(location = PlaceLocation(48.0, 12.0, "B"))),
        )
        assertTrue(
            isRouteNavigation(base, base.copy(location = null)),
        )
    }

    @Test
    fun modeModelDayAndHourChangesAreTransientNotNavigation() {
        val base = WebRouteState(
            destination = WebDestination.Forecast,
            location = PlaceLocation(47.0, 11.0, "A"),
        )

        assertFalse(isRouteNavigation(base, base.copy(mode = ForecastMode.STUVE)))
        assertFalse(isRouteNavigation(base, base.copy(model = ForecastModel.ICON_D2)))
        assertFalse(isRouteNavigation(base, base.copy(dayIndex = 3)))
        assertFalse(isRouteNavigation(base, base.copy(hour = 15)))
        assertFalse(isRouteNavigation(base, base))
    }

    @Test
    fun movesOfTheMapInARowShareOneHistoryEntry() {
        val base = WebRouteState(destination = WebDestination.Forecast, location = PlaceLocation(47.0, 11.0, "A"))
        val moved = base.copy(location = PlaceLocation(47.1, 11.1))

        assertTrue(addsHistoryEntry(base, moved, isMapMove = true, isMapMoveEntry = false), "the place before stays")
        assertFalse(addsHistoryEntry(base, moved, isMapMove = true, isMapMoveEntry = true))
        assertTrue(addsHistoryEntry(base, moved, isMapMove = false, isMapMoveEntry = true), "a tap after a move")
        assertFalse(addsHistoryEntry(base, base.copy(hour = 15), isMapMove = false, isMapMoveEntry = true))
    }

    @Test
    fun renamedFavoriteUpdatesTheLinkWithoutNavigation() {
        val base = WebRouteState(
            destination = WebDestination.Forecast,
            location = PlaceLocation(47.0, 11.0, "A"),
        )
        val renamed = base.copy(location = PlaceLocation(47.0, 11.0, "Start & Süd"))

        assertFalse(isRouteNavigation(base, renamed))
        val shared = WebRouteStateCodec.decode(WebRouteStateCodec.encodeFragment(renamed))
        assertEquals("Start & Süd", shared.location?.name)
    }

    @Test
    fun dayOfAnOpenedLinkStaysOnItsDateAfterMidnight() {
        val link = "#/forecast?lat=47.0&lon=11.0&model=icon_d2&view=thermic&day=1&hour=12"
        val friday = "2026-07-10"
        val opened = WebRouteStateCodec.decode(link).withSelectedDate(friday)

        assertEquals("2026-07-11" to 1, opened.selectedDate to opened.dayIndex)

        val saturday = opened.withSelectedDate(friday, firstDate = "2026-07-11")
        assertEquals(0, saturday.dayIndex, "Saturday is still selected, now as today")
        val sunday = opened.withSelectedDate(friday, firstDate = "2026-07-12")
        assertEquals(0, sunday.dayIndex, "Saturday is over")
        assertNull(sunday.selectedDate)

        val twoDaysAhead = opened.copy(selectedDate = "2026-07-12", dayIndex = 2)
        val dayLater = twoDaysAhead.withSelectedDate("2026-07-11")
        assertEquals("2026-07-12" to 1, dayLater.selectedDate to dayLater.dayIndex)
        assertTrue("date=2026-07-12" in WebRouteStateCodec.encodeFragment(dayLater))
        assertTrue("day=0" in WebRouteStateCodec.encodeFragment(sunday), "today is not dated")
        assertFalse(isRouteNavigation(twoDaysAhead, dayLater))
    }

    @Test
    fun linkWithADateOpensThatDay() {
        val link = WebRouteStateCodec.decode("$PLACE&date=2026-07-12")
        val opened = link.withSelectedDate(FRIDAY, lastDate = "2026-07-16")

        assertEquals("2026-07-12" to 2, opened.selectedDate to opened.dayIndex)
        listOf("2026-02-30", "tomorrow", "10000-01-01").forEach { date ->
            assertNull(WebRouteStateCodec.decode("$PLACE&date=$date").selectedDate, date)
        }
    }

    @Test
    fun dayThatTheForecastDoesNotHaveIsNamed() {
        val lastDate = "2026-07-16"
        val asked = listOf("date=2026-07-09", "date=2026-07-10", "date=2026-07-16", "date=2026-07-17", "day=6", "day=7")
            .associateWith { day ->
                val route = WebRouteStateCodec.decode("$PLACE&$day")
                route.unavailableDay(FRIDAY, lastDate) to route.withSelectedDate(FRIDAY, lastDate = lastDate).dayIndex
            }

        assertEquals(
            mapOf(
                "date=2026-07-09" to (UnavailableDay.Over("2026-07-09") to 0),
                "date=2026-07-10" to (null to 0),
                "date=2026-07-16" to (null to 6),
                "date=2026-07-17" to (UnavailableDay.TooFar("2026-07-17") to 6),
                "day=6" to (null to 6),
                "day=7" to (UnavailableDay.TooFar("2026-07-17") to 6),
            ),
            asked,
        )
    }

    @Test
    fun invalidForecastQueryFallsBackToSafeDefaults() {
        assertEquals(
            WebRouteState(),
            WebRouteStateCodec.decode(
                "#/forecast?lat=999&lon=oops&model=missing&view=nope&day=-9&hour=99",
            ),
        )
    }

    @Test
    fun goingBackFromTheSettingsKeepsTheModelChosenThere() {
        val location = PlaceLocation(latitude = 47.66, longitude = 11.52)
        val map = WebRouteState(WebDestination.Map, location, ForecastModel.GFS_SEAMLESS, dayIndex = 9)
        val settings = map.copy(destination = WebDestination.Settings)

        assertEquals(map, map.reenteredFrom(settings))
        assertEquals(
            map.copy(model = ForecastModel.ICON_D2, dayIndex = 0),
            map.reenteredFrom(settings.copy(model = ForecastModel.ICON_D2, dayIndex = 0)),
        )
    }

    @Test
    fun sharedLinkOpensTheSameForecast() {
        val link = ForecastLink(
            location = PlaceLocation(latitude = -33.8688, longitude = 151.2093, name = "Гора & Süd #1"),
            model = ForecastModel.ECMWF_IFS,
            mode = ForecastMode.STUVE,
            date = "2026-07-12",
            hour = 15,
        )

        val url = link.toUrl()

        assertTrue(url.startsWith("https://cloudbasepredictor.github.io${WebRouteStateCodec.PROJECT_BASE_PATH}#/"), url)
        assertEquals(
            WebRouteState(
                WebDestination.Forecast, link.location, link.model, link.mode,
                hour = link.hour, selectedDate = link.date,
            ),
            WebRouteStateCodec.decode(url),
        )
    }

    private companion object {
        const val PLACE = "#/forecast?lat=47.0&lon=11.0"
        const val FRIDAY = "2026-07-10"
    }
}
