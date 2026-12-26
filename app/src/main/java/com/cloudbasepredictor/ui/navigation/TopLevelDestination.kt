package com.cloudbasepredictor.ui.navigation

import com.cloudbasepredictor.model.PlaceLocation
import java.net.URLEncoder
import java.nio.charset.StandardCharsets

private const val FORECAST_ROUTE_BASE_VALUE = "forecast"
private const val FORECAST_PLACE_LOCATION_ARGUMENT_VALUE = "placeLocation"
private const val FORECAST_PLACE_NAME_ARGUMENT_VALUE = "placeName"
private const val FORECAST_DATE_ARGUMENT_VALUE = "date"

enum class TopLevelDestination(
    val route: String,
) {
    Map(
        route = "map",
    ),
    Forecast(
        route = "$FORECAST_ROUTE_BASE_VALUE/{$FORECAST_PLACE_LOCATION_ARGUMENT_VALUE}" +
            "?$FORECAST_PLACE_NAME_ARGUMENT_VALUE={$FORECAST_PLACE_NAME_ARGUMENT_VALUE}" +
            "&$FORECAST_DATE_ARGUMENT_VALUE={$FORECAST_DATE_ARGUMENT_VALUE}",
    ),
    Settings(
        route = "settings",
    ),
    About(
        route = "about",
    ),
    ;

    companion object {
        const val FORECAST_ROUTE_BASE = "forecast"
        const val FORECAST_PLACE_LOCATION_ARGUMENT = "placeLocation"
        const val FORECAST_PLACE_NAME_ARGUMENT = "placeName"

        /** The day (yyyy-MM-dd) that the forecast opens on, or none for the day it shows. */
        const val FORECAST_DATE_ARGUMENT = "date"
        const val LEGACY_FORECAST_ROUTE = FORECAST_ROUTE_BASE

        fun forecastRoute(placeLocation: PlaceLocation, date: String? = null): String {
            val baseRoute = "$FORECAST_ROUTE_BASE/${placeLocation.toRouteValue()}"
            val placeName = placeLocation.name?.trim()?.takeIf { it.isNotEmpty() }
            val query = listOfNotNull(
                placeName?.let { "$FORECAST_PLACE_NAME_ARGUMENT=${it.encodeRouteQueryValue()}" },
                date?.let { "$FORECAST_DATE_ARGUMENT=${it.encodeRouteQueryValue()}" },
            )
            return if (query.isEmpty()) baseRoute else query.joinToString("&", prefix = "$baseRoute?")
        }
    }
}

private fun String.encodeRouteQueryValue(): String {
    return URLEncoder.encode(this, StandardCharsets.UTF_8.toString())
        .replace("+", "%20")
}
