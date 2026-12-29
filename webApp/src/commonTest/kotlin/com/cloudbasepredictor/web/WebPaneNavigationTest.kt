package com.cloudbasepredictor.web

import com.cloudbasepredictor.data.storage.InMemoryKeyValueStorage
import com.cloudbasepredictor.model.PlaceLocation
import com.cloudbasepredictor.ui.panes.MainNavigationItem
import com.cloudbasepredictor.ui.panes.PanePreferences
import com.cloudbasepredictor.ui.panes.VisiblePanes
import com.cloudbasepredictor.ui.panes.WindowLayout
import com.cloudbasepredictor.ui.panes.windowLayout
import kotlin.test.Test
import kotlin.test.assertEquals

class WebPaneNavigationTest {
    private val panes = PanePreferences(InMemoryKeyValueStorage())
    private val place = PlaceLocation(latitude = 47.0, longitude = 11.0, name = "Brauneck")
    private var route = WebRouteState(destination = WebDestination.Forecast, location = place)

    private val desktop = windowLayout(1280f, 800f)
    private val phone = windowLayout(740f, 360f)
    private val portrait = windowLayout(360f, 740f)

    private fun navigation(layout: WindowLayout = desktop) =
        WebPaneNavigation(layout, panes, route, { route = it }, onMapMove = { route = it }) { openings++ }

    private var openings = 0

    @Test
    fun aPlaceOpenedAgainIsToldWithoutANavigation() {
        val before = route
        navigation().openForecast(place)
        assertEquals(1, openings)
        assertEquals(before, route)

        navigation().openForecast()
        navigation().followMap(place.copy(latitude = 48.0))
        assertEquals(1, openings, "the rail and the map open no place")
    }

    @Test
    fun theHourOfALinkLastsUntilAPlaceIsOpenedAgain() {
        route = route.copy(hour = 15)
        navigation().openForecast(place, WebForecastDay(2, "2026-07-12"))
        assertEquals(15, route.hour, "the forecast was open")

        navigation().closeForecast()
        navigation().openForecast()
        assertEquals(15, route.hour, "the rail returns to the forecast of the link")

        navigation().closeForecast()
        navigation().openForecast(place)
        assertEquals(null, route.hour)

        route = route.copy(hour = 15)
        navigation().followMap(place.copy(latitude = 48.0))
        assertEquals(null, route.hour)
    }

    @Test
    fun closedPanesComeBackFromTheRail() {
        assertEquals(VisiblePanes(forecast = true, map = true), navigation().visiblePanes)

        navigation().closeMap()
        assertEquals(VisiblePanes(forecast = true, map = false), navigation().visiblePanes)
        navigation().openMap()
        assertEquals(VisiblePanes(forecast = true, map = true), navigation().visiblePanes)

        navigation().closeForecast()
        assertEquals(WebDestination.Map, route.destination)
        assertEquals(VisiblePanes(forecast = false, map = true), navigation().visiblePanes)
        navigation().openForecast()
        assertEquals(VisiblePanes(forecast = true, map = true), navigation().visiblePanes)
    }

    /**
     * Beside the map the forecast is the page: the rail highlights it alone. Both close, the forecast too, unlike
     * on Android: a browser window has no other way to the map alone.
     */
    @Test
    fun forecastIsThePageBesideTheMap() {
        assertEquals(setOf(MainNavigationItem.FORECAST), navigation().selectedItems)
        assertEquals(true, navigation().canClose(MainNavigationItem.MAP))
        assertEquals(true, navigation().canClose(MainNavigationItem.FORECAST))

        // The map is there already, so the rail leaves it as it is.
        navigation().openMap()
        assertEquals(WebDestination.Forecast, route.destination)
        assertEquals(VisiblePanes(forecast = true, map = true), navigation().visiblePanes)

        navigation().closeMap()
        assertEquals(setOf(MainNavigationItem.FORECAST), navigation().selectedItems)
        assertEquals(false, navigation().canClose(MainNavigationItem.FORECAST))
    }

    /** A forecast that still waits for a place is a prompt beside the map, which is the page then. */
    @Test
    fun mapIsThePageBesideAForecastWithoutPlace() {
        route = route.copy(location = null)
        assertEquals(VisiblePanes(forecast = true, map = true), navigation().visiblePanes)
        assertEquals(setOf(MainNavigationItem.MAP), navigation().selectedItems)
        assertEquals(true, navigation().canClose(MainNavigationItem.FORECAST))
        assertEquals(false, navigation().canClose(MainNavigationItem.MAP))
    }

    @Test
    fun placeTappedOnTheMapAloneOpensTheForecastBesideIt() {
        route = route.copy(destination = WebDestination.Map)
        panes.setMapOpen(phone, false)
        val tapped = PlaceLocation(latitude = 46.0, longitude = 10.0)

        navigation(phone).openForecast(tapped)

        assertEquals(tapped, route.location)
        assertEquals(VisiblePanes(forecast = true, map = true), navigation(phone).visiblePanes)
    }

    @Test
    fun aDayOfTheListOpensTheForecastOnThatDay() {
        route = route.copy(destination = WebDestination.Map, dayIndex = 1, selectedDate = "2026-12-27")
        val place = PlaceLocation(latitude = 46.0, longitude = 10.0)

        navigation().openForecast(place, WebForecastDay(index = 3, date = "2026-12-29"))
        assertEquals(3, route.dayIndex)
        assertEquals("2026-12-29", route.selectedDate)

        // The address does not name today, once the forecast tells that this is the first day.
        navigation().openForecast(place, WebForecastDay(index = 0, date = "2026-12-26"))
        assertEquals(route.copy(dayIndex = 0, selectedDate = null), route.withSelectedDate("2026-12-26"))

        // Where it is still yesterday, the today of the list is the second day.
        val dated = route.withSelectedDate(firstDateWhenOpened = "2026-12-25")
        assertEquals(1, dated.dayIndex)
        assertEquals("2026-12-26", dated.selectedDate)
    }

    @Test
    fun settingsLeadBackToThePanesThatWereOpen() {
        route = route.copy(destination = WebDestination.Settings)
        navigation().openMap()
        assertEquals(WebDestination.Forecast, route.destination)

        panes.isForecastOpen = false
        route = route.copy(destination = WebDestination.Settings)
        navigation().openMap()
        assertEquals(WebDestination.Map, route.destination)
    }

    /** The app remembers on every page what the address opened; here a link or the browser's Back leads to it. */
    @Test
    fun mapOpenedByItsAddressIsStillAloneAfterTheSettings() {
        panes.isForecastOpen = true
        route = route.copy(destination = WebDestination.Map)
        navigation().rememberForecastPane()
        route = route.copy(destination = WebDestination.Settings)
        navigation().rememberForecastPane()

        navigation().openMap()

        assertEquals(WebDestination.Map, route.destination)
        assertEquals(VisiblePanes(forecast = false, map = true), navigation().visiblePanes)
    }

    @Test
    fun startInAShortWindowDoesNotCloseTheForecastOfALargeOne() {
        val start = WebRouteState(destination = WebDestination.Map)
        route = startRoute(start, "", phone, panes)
        assertEquals(WebDestination.Map, route.destination)
        navigation(phone).rememberForecastPane()

        assertEquals(WebDestination.Forecast, startRoute(start, "", desktop, panes).destination)

        // The settings still lead back to the map that was there.
        route = route.copy(destination = WebDestination.Settings)
        navigation(phone).openMap()
        assertEquals(WebDestination.Map, route.destination)

        // With a place there is a forecast that the user can close.
        route = WebRouteState(destination = WebDestination.Forecast, location = place)
        navigation(phone).closeForecast()
        navigation(phone).rememberForecastPane()
        assertEquals(WebDestination.Map, startRoute(start, "", desktop, panes).destination)
    }

    @Test
    fun phoneInPortraitShowsWhatTheAddressNames() {
        assertEquals(VisiblePanes(forecast = true, map = false), navigation(portrait).visiblePanes)
        navigation(portrait).openMap()
        assertEquals(WebDestination.Map, route.destination)
        assertEquals(VisiblePanes(forecast = false, map = true), navigation(portrait).visiblePanes)
        navigation(portrait).openForecast()
        assertEquals(true, panes.isForecastOpen)
        assertEquals(VisiblePanes(forecast = true, map = false), navigation(portrait).visiblePanes)
    }

    @Test
    fun phoneInLandscapeStartsWithTheMapUntilThereIsAPlace() {
        assertEquals(VisiblePanes(forecast = true, map = false), navigation(phone).visiblePanes)
        route = route.copy(location = null)
        assertEquals(VisiblePanes(forecast = false, map = true), navigation(phone).visiblePanes)
        assertEquals(VisiblePanes(forecast = true, map = true), navigation(desktop).visiblePanes)
    }

    @Test
    fun bareAddressOpensBothPanesWhereTheyFit() {
        val map = WebRouteState(destination = WebDestination.Map)
        val both = map.copy(destination = WebDestination.Forecast)

        listOf("", "#", "#/").forEach { assertEquals(both, startRoute(map, it, desktop, panes), it) }
        assertEquals(map, startRoute(map, "#/map", desktop, panes))
        assertEquals(map, startRoute(map, "", phone, panes))
        assertEquals(map, startRoute(map, "", portrait, panes))
        panes.isForecastOpen = false
        assertEquals(map, startRoute(map, "", desktop, panes))
    }
}
