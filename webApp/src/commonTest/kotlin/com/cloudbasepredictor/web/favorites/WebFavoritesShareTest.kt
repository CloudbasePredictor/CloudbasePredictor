package com.cloudbasepredictor.web.favorites

import com.cloudbasepredictor.model.FavoritesShareLink
import com.cloudbasepredictor.model.ForecastModel
import com.cloudbasepredictor.model.PlaceLocation
import com.cloudbasepredictor.model.SharedFavorite
import com.cloudbasepredictor.web.SharedFavoritesRoute
import com.cloudbasepredictor.web.WebDestination
import com.cloudbasepredictor.web.WebRouteState
import com.cloudbasepredictor.web.WebRouteStateCodec
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class WebFavoritesShareTest {
    private val places = listOf(
        SharedFavorite("Pilatus Kulm", 46.9792, 8.2555),
        SharedFavorite("Grüne Wiese+", 47.1, 8.2),
    )

    @Test
    fun theForwardedLinkOpensTheMapWithItsPlaces() {
        val payload = FavoritesShareLink.encodePayload(places.map(SharedFavorite::toSavedPlace))
        // What resources/favorites/index.html makes of the part after # with encodeURIComponent.
        val fragment = "#/map?favorites=" + payload.encodeLikeEncodeUriComponent()

        assertEquals(places, SharedFavoritesRoute.decode(fragment))
        assertTrue(SharedFavoritesRoute.isIn(fragment))
        assertEquals(WebDestination.Map, WebRouteStateCodec.decode(fragment).destination)
    }

    @Test
    fun anAddressWithoutGoodPlacesHasNone() {
        assertNull(SharedFavoritesRoute.decode("#/map?lat=47&lon=8"))
        assertFalse(SharedFavoritesRoute.isIn("#/map?lat=47&lon=8"))
        assertNull(SharedFavoritesRoute.decode("#/map?favorites=2~1%2C2%2CA~n1"))
        assertTrue(SharedFavoritesRoute.isIn("#/map?favorites=2~1%2C2%2CA~n1"))
    }

    @Test
    fun theAndroidAppGetsThePlacesInTheQuery() {
        val url = androidAppIntentUrl(places)

        assertEquals(
            "intent://cloudbasepredictor.github.io/CloudbasePredictor/favorites/" +
                "?p=1~46.9792,8.2555,Pilatus+Kulm~47.1,8.2,Grüne+Wiese%2B~n2" +
                "#Intent;scheme=https;package=com.cloudbasepredictor;" +
                "S.browser_fallback_url=https%3A%2F%2Fcloudbasepredictor.github.io%2Flanding%2F%23install;end",
            url,
        )
        // The app reads the address that Chrome makes of it.
        val opened = "https://" + url.removePrefix("intent://").substringBefore("#Intent")
        assertEquals(places, FavoritesShareLink.decode(opened))
    }

    @Test
    fun onlyAndroidPhonesAreOfferedTheApp() {
        assertTrue(isAndroidDevice("Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 Chrome/131.0 Mobile"))
        assertFalse(isAndroidDevice("Mozilla/5.0 (iPhone; CPU iPhone OS 18_1 like Mac OS X) AppleWebKit/605.1.15"))
        assertFalse(isAndroidDevice("Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 Chrome/131.0"))
    }

    private fun String.encodeLikeEncodeUriComponent(): String = buildString {
        this@encodeLikeEncodeUriComponent.forEach { char ->
            // The payload is ASCII already: its other characters are percent-encoded.
            if (char.isLetterOrDigit() || char in "-_.!~*'()") {
                append(char)
            } else {
                append('%').append(char.code.toString(HEX_RADIX).uppercase().padStart(2, '0'))
            }
        }
    }

    private companion object {
        const val HEX_RADIX = 16
    }
}

class IncomingFavoritesStateTest {
    private val pilatus = SharedFavorite("Pilatus Kulm", 46.9792, 8.2555)
    private val rigi = SharedFavorite("Rigi Kulm", 47.0549, 8.4862)
    private val map = WebRouteState(destination = WebDestination.Map)
    private val pilatusForecast = map.copy(destination = WebDestination.Forecast, location = pilatus.toPlaceLocation())

    @Test
    fun theListWaitsWhileAPlaceShowsItsForecastAndComesBackWithItsTicks() {
        val state = IncomingFavoritesState(listOf(pilatus, rigi))
        state.selection = state.selection.toggled(rigi)

        state.openPlace(map)
        state.onRoute(pilatusForecast)
        assertFalse(state.isAsking)
        // Another day, and the forecast that follows the map beside it, are still that forecast.
        state.onRoute(pilatusForecast.copy(dayIndex = 2))
        state.onRoute(pilatusForecast.copy(location = PlaceLocation(46.99, 8.26)))
        assertFalse(state.isAsking)

        state.onRoute(map)
        assertTrue(state.isAsking)
        assertFalse(state.selection.isTicked(rigi))
        assertTrue(state.selection.isTicked(pilatus))
    }

    @Test
    fun theListComesBackOnThePageItWasOpenedFrom() {
        val state = IncomingFavoritesState(listOf(pilatus))
        val open = WebRouteState(destination = WebDestination.Forecast, location = PlaceLocation(47.0, 11.0, "Other"))

        state.openPlace(open)
        state.onRoute(pilatusForecast)
        state.onRoute(WebRouteState(destination = WebDestination.Settings, location = pilatus.toPlaceLocation()))
        assertFalse(state.isAsking)
        state.onRoute(open.copy(model = ForecastModel.ICON_D2))
        assertTrue(state.isAsking)
    }

    @Test
    fun aClosedListStaysClosed() {
        val state = IncomingFavoritesState(listOf(pilatus))

        state.openPlace(map)
        state.close()
        state.onRoute(map)

        assertFalse(state.isAsking)
        assertNull(state.places)
    }
}
