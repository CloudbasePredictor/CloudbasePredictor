package com.cloudbasepredictor.ui.navigation

import com.cloudbasepredictor.model.PlaceLocation
import org.junit.Assert.assertEquals
import org.junit.Test

class TopLevelDestinationTest {
    @Test
    fun forecastRoute_usesPlaceLocationPathArgument() {
        assertEquals(
            "forecast/{placeLocation}?placeName={placeName}&date={date}",
            TopLevelDestination.Forecast.route,
        )
    }

    @Test
    fun forecastRoute_buildsConcreteRouteForLocation() {
        val route = TopLevelDestination.forecastRoute(
            PlaceLocation(
                latitude = 46.55823456,
                longitude = 7.83537654,
            ),
        )

        assertEquals("forecast/46.558235,7.835377", route)
    }

    @Test
    fun forecastRoute_addsOptionalEncodedPlaceName() {
        val route = TopLevelDestination.forecastRoute(
            PlaceLocation(
                latitude = 45.3069,
                longitude = 5.88806,
                name = "Saint Hilaire du Touvet",
            ),
        )

        assertEquals(
            "forecast/45.306900,5.888060?placeName=Saint%20Hilaire%20du%20Touvet",
            route,
        )
    }

    @Test
    fun forecastRoute_addsTheOptionalDay() {
        val location = PlaceLocation(latitude = 45.3069, longitude = 5.88806)

        assertEquals(
            "forecast/45.306900,5.888060?date=2026-12-28",
            TopLevelDestination.forecastRoute(location, date = "2026-12-28"),
        )
        assertEquals(
            "forecast/45.306900,5.888060?placeName=Mont%20Blanc&date=2026-12-28",
            TopLevelDestination.forecastRoute(location.copy(name = "Mont Blanc"), date = "2026-12-28"),
        )
    }
}
