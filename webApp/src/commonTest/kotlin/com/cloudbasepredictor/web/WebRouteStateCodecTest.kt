package com.cloudbasepredictor.web

import com.cloudbasepredictor.model.ForecastMode
import com.cloudbasepredictor.model.ForecastModel
import com.cloudbasepredictor.model.PlaceLocation
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class WebRouteStateCodecTest {
    @Test
    fun stuveHourIsKeptWithinTheRenderedForecastWindow() {
        assertEquals(12, WebRouteStateCodec.decode("#/?lat=47&lon=11&hour=23").hour)
        val location = PlaceLocation(47.0, 11.0, "Test")
        val encoded = WebRouteStateCodec.encodeFragment(
            WebRouteState(location = location, hour = 2),
        )
        assertTrue(encoded.contains("hour=6"))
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
    fun invalidForecastQueryFallsBackToSafeDefaults() {
        assertEquals(
            WebRouteState(),
            WebRouteStateCodec.decode(
                "#/forecast?lat=999&lon=oops&model=missing&view=nope&day=-9&hour=99",
            ),
        )
    }
}
