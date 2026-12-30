@file:Suppress("FunctionNaming")

package com.cloudbasepredictor.ui.screens.map

import android.content.Context
import android.text.format.DateFormat
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.tooling.preview.Preview
import com.cloudbasepredictor.R
import com.cloudbasepredictor.ui.places.LocalTimeFormat
import com.cloudbasepredictor.ui.places.MapSearchStrings
import com.cloudbasepredictor.ui.places.PlaceRowTexts
import com.cloudbasepredictor.ui.places.PlacesSheetStrings
import com.cloudbasepredictor.ui.preview.PreviewData
import com.cloudbasepredictor.ui.theme.CloudbasePredictorTheme
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/** The texts of the places sheets in the language of the app. */
@Composable
internal fun rememberPlacesSheetStrings(): PlacesSheetStrings {
    val context = LocalContext.current
    val configuration = LocalConfiguration.current
    return remember(context, configuration) { placesSheetStrings(context) }
}

/** The days and times of the recent list in the time zone and the language of the device. */
@Composable
internal fun rememberLocalTimeFormat(): LocalTimeFormat {
    val context = LocalContext.current
    val configuration = LocalConfiguration.current
    return remember(context, configuration) { AndroidLocalTimeFormat(context) }
}

internal fun placesSheetStrings(context: Context): PlacesSheetStrings {
    // The shared code puts the name where `%s` stands.
    fun named(id: Int) = context.getString(id, "%s")
    return PlacesSheetStrings(
        launchSites = context.getString(R.string.map_chip_launch_sites),
        recent = context.getString(R.string.map_chip_recent),
        favorites = context.getString(R.string.dialog_title_favorites),
        nearMapCenter = context.getString(R.string.places_near_map_center),
        nearYou = context.getString(R.string.places_near_you),
        mapArea = context.getString(R.string.places_map_area),
        nearMe = context.getString(R.string.places_near_me),
        launchSitesEmpty = context.getString(R.string.places_launch_sites_empty),
        launchSitesLoading = context.getString(R.string.places_launch_sites_loading),
        launchSitesFailed = context.getString(R.string.places_launch_sites_failed),
        retry = context.getString(R.string.action_retry),
        recentEmpty = context.getString(R.string.places_recent_empty),
        clear = context.getString(R.string.places_clear),
        addFavorite = named(R.string.places_add_favorite),
        isFavorite = named(R.string.places_is_favorite),
        rows = PlaceRowTexts(
            launchSite = context.getString(R.string.places_kind_launch_site),
            point = context.getString(R.string.places_kind_point),
            favorite = context.getString(R.string.places_kind_favorite),
            today = named(R.string.places_today),
            yesterday = named(R.string.places_yesterday),
            bestDirections = named(R.string.places_best_directions),
            town = context.getString(R.string.map_search_town),
            restricted = context.getString(R.string.map_launch_site_restricted),
            closed = context.getString(R.string.map_launch_site_closed),
        ),
        search = MapSearchStrings(
            placeholder = context.getString(R.string.map_search_placeholder),
            hint = context.getString(R.string.map_search_hint),
            searching = context.getString(R.string.map_search_searching),
            nothingFound = named(R.string.map_search_nothing_found),
            townsOffline = context.getString(R.string.map_search_towns_offline),
            townsFailed = context.getString(R.string.map_search_towns_failed),
            close = context.getString(R.string.cd_map_search_close),
            clear = context.getString(R.string.cd_map_search_clear),
        ),
    )
}

/** java.text rather than java.time, which needs API 26. */
private class AndroidLocalTimeFormat(context: Context) : LocalTimeFormat {
    private val zone = TimeZone.getDefault()
    private val locale: Locale = context.resources.configuration.locales[0]
    private val time = DateFormat.getTimeFormat(context)
    private val weekday = SimpleDateFormat("EEE", locale)
    private val date = SimpleDateFormat(DateFormat.getBestDateTimePattern(locale, "dMMM"), locale)

    override fun localDay(epochMillis: Long): Long =
        Math.floorDiv(epochMillis + zone.getOffset(epochMillis), DAY_MILLIS)

    override fun timeOfDay(epochMillis: Long): String = time.format(Date(epochMillis))

    override fun weekday(epochMillis: Long): String = weekday.format(Date(epochMillis))

    override fun date(epochMillis: Long): String = date.format(Date(epochMillis))
}

private const val DAY_MILLIS = 86_400_000L

@Preview(showBackground = true)
@Composable
private fun AndroidPlacesSheetStringsPreview() {
    CloudbasePredictorTheme {
        Text(rememberPlacesSheetStrings().addFavorite.replace("%s", PreviewData.savedPlace.name))
    }
}
