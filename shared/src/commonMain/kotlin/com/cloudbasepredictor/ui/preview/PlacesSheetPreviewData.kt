@file:Suppress("FunctionNaming", "MagicNumber")

package com.cloudbasepredictor.ui.preview

import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.tooling.preview.Preview
import com.cloudbasepredictor.data.place.RecentPlace
import com.cloudbasepredictor.data.place.RecentPlaceKind
import com.cloudbasepredictor.data.units.AltitudeUnit
import com.cloudbasepredictor.model.LaunchSiteStatus
import com.cloudbasepredictor.model.LaunchSiteWind
import com.cloudbasepredictor.model.ParaglidingLaunchSite
import com.cloudbasepredictor.model.PlaceLocation
import com.cloudbasepredictor.data.search.PlaceSearchResult
import com.cloudbasepredictor.data.search.PlaceSearchResultKind
import com.cloudbasepredictor.data.search.PlaceSearchState
import com.cloudbasepredictor.data.search.TownSearchStatus
import com.cloudbasepredictor.ui.places.LocalTimeFormat
import com.cloudbasepredictor.ui.places.MapPlacesInputs
import com.cloudbasepredictor.ui.places.MapPlacesSheetsState
import com.cloudbasepredictor.ui.places.MapSearchStrings
import com.cloudbasepredictor.ui.places.PlaceRowTexts
import com.cloudbasepredictor.ui.places.PlacesSheetStrings
import com.cloudbasepredictor.ui.places.launchSiteSheetRows
import com.cloudbasepredictor.ui.places.recentSheetRows
import com.cloudbasepredictor.ui.theme.CloudbasePredictorTheme

/** Launch sites around the Brauneck and the places a pilot opened there, for the previews of the sheets. */
object PlacesSheetPreviewData {
    val rowTexts = PlaceRowTexts(
        launchSite = "Launch site",
        point = "Point",
        favorite = "Favorite",
        today = "today, %s",
        yesterday = "yesterday, %s",
        bestDirections = "best %s",
        town = "Town",
        restricted = "Restricted",
        closed = "Closed",
    )

    val strings = PlacesSheetStrings(
        launchSites = "Launch sites",
        recent = "Recent",
        favorites = "Favorites",
        nearMapCenter = "Near the map center",
        nearYou = "Near you",
        mapArea = "Map area",
        nearMe = "Near me",
        launchSitesEmpty = "No launch sites near here. Move the map to another area.",
        launchSitesLoading = "Loading launch sites…",
        launchSitesFailed = "The launch sites did not load.",
        retry = "Retry",
        recentEmpty = "The places whose forecast you open appear here.",
        clear = "Clear",
        addFavorite = "Add %s to favorites",
        isFavorite = "%s is a favorite",
        rows = rowTexts,
        search = MapSearchStrings(
            placeholder = "Search places",
            hint = "Favorites, launch sites and towns. Town names are looked up at Open-Meteo.",
            searching = "Searching…",
            nothingFound = "Nothing found for “%s”",
            townsOffline = "No connection: favorites and launch sites only",
            townsFailed = "Towns could not be searched right now",
            close = "Close search",
            clear = "Clear search",
        ),
    )

    val mapCenter = PlaceLocation(latitude = 47.6650, longitude = 11.5300)

    val launchSites = listOf(
        site("brauneck-sw", "Brauneck SW", 47.6650, 11.5180, 1520, listOf("S", "SW"), listOf("W")),
        site(
            "brauneck-n", "Brauneck Nord", 47.6680, 11.5230, 1500,
            listOf("N"), listOf("NE"), LaunchSiteStatus.RESTRICTED,
        ),
        site("blomberg", "Blomberg", 47.7330, 11.4930, 1200, listOf("NE"), listOf("E")),
        site("wallberg", "Wallberg", 47.6640, 11.7920, 1620, listOf("SE", "S")),
        site("jochberg", "Jochberg", 47.6200, 11.3830, 1565, listOf("W"), status = LaunchSiteStatus.CLOSED),
    )

    val launchSiteRows = launchSiteSheetRows(
        sites = launchSites,
        reference = mapCenter,
        favorites = ForecastPreviewData.favoritePlaces,
        altitudeUnit = AltitudeUnit.METERS,
        texts = rowTexts,
    )

    /** Tuesday, 16 December 2025, 18:00 UTC. */
    const val NOW_MILLIS = 1_765_908_000_000L

    val recentPlaces = listOf(
        RecentPlace("Brauneck SW", 47.6650, 11.5180, RecentPlaceKind.LAUNCH_SITE, NOW_MILLIS - 3_600_000L * 9),
        RecentPlace(null, 47.6803, 11.5741, RecentPlaceKind.POINT, NOW_MILLIS - 3_600_000L * 30),
        RecentPlace("Wallberg", 47.6640, 11.7920, RecentPlaceKind.LAUNCH_SITE, NOW_MILLIS - 3_600_000L * 24 * 4),
    )

    private val WEEKDAYS = listOf("Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun")

    /** Days and times in UTC, so that the previews look the same everywhere. */
    val timeFormat = object : LocalTimeFormat {
        override fun localDay(epochMillis: Long): Long = epochMillis / DAY_MILLIS
        override fun timeOfDay(epochMillis: Long): String {
            val minutes = (epochMillis % DAY_MILLIS) / 60_000L
            return "${(minutes / 60).toString().padStart(2, '0')}:${(minutes % 60).toString().padStart(2, '0')}"
        }
        override fun weekday(epochMillis: Long): String = WEEKDAYS[((epochMillis / DAY_MILLIS + 3) % 7).toInt()]
        override fun date(epochMillis: Long): String = "${(epochMillis / DAY_MILLIS)}"
    }

    val recentRows = recentSheetRows(
        recent = recentPlaces,
        favorites = ForecastPreviewData.favoritePlaces,
        nowMillis = NOW_MILLIS,
        timeFormat = timeFormat,
        texts = rowTexts,
    )

    /** What the sheets of the map are built from in the previews. */
    val inputs = MapPlacesInputs(
        favorites = ForecastPreviewData.favoritePlaces,
        recent = recentPlaces,
        altitudeUnit = AltitudeUnit.METERS,
        texts = rowTexts,
        timeFormat = timeFormat,
        nowMillis = { NOW_MILLIS },
    )

    /** The Launch sites sheet open around [mapCenter] with its sites loaded. */
    fun launchSitesState() = MapPlacesSheetsState().apply {
        inputs = this@PlacesSheetPreviewData.inputs
        openLaunchSites(mapCenter)
        sitesLoaded(mapCenter, launchSites)
    }

    /** The Launch sites sheet while its sites load. */
    fun loadingLaunchSitesState() = MapPlacesSheetsState().apply {
        inputs = this@PlacesSheetPreviewData.inputs
        openLaunchSites(mapCenter)
    }

    /** The Launch sites sheet after its sites failed to load. */
    fun failedLaunchSitesState() = loadingLaunchSitesState().apply { sitesLoaded(mapCenter, null) }

    /** What a pilot typed into the search in the previews. */
    const val searchText = "brau"

    /** The search for [searchText] from the middle of the map: a favorite, two launch sites and a town. */
    val searchResults = PlaceSearchState(
        query = searchText,
        results = listOf(
            PlaceSearchResult(PlaceSearchResultKind.FAVORITE, "brauneck", "Brauneck", null, 47.6634, 11.5233, 160.0),
            PlaceSearchResult(
                PlaceSearchResultKind.LAUNCH_SITE, "brauneck-sw", "Brauneck SW",
                "de", 47.6650, 11.5180, 900.0,
            ),
            PlaceSearchResult(
                PlaceSearchResultKind.LAUNCH_SITE, "brauneck-n", "Brauneck Nord",
                "de", 47.6680, 11.5230, 350.0,
            ),
            PlaceSearchResult(
                PlaceSearchResultKind.TOWN, "town:48.27,10.62", "Braunsried",
                "Bavaria, Germany", 48.27, 10.62, 101_000.0,
            ),
        ),
        towns = TownSearchStatus.READY,
    )

    /** The search open with the results for [searchText]. */
    fun searchState() = MapPlacesSheetsState().apply {
        inputs = this@PlacesSheetPreviewData.inputs
        openSearch()
        search.text = searchText
        search.results = searchResults
    }

    /** The Recent sheet open. */
    fun recentState() = MapPlacesSheetsState().apply {
        inputs = this@PlacesSheetPreviewData.inputs
        openRecent()
    }

    private fun site(
        id: String,
        name: String,
        latitude: Double,
        longitude: Double,
        altitudeMeters: Int,
        good: List<String>,
        possible: List<String> = emptyList(),
        status: LaunchSiteStatus? = null,
    ) = ParaglidingLaunchSite(
        id = id,
        name = name,
        latitude = latitude,
        longitude = longitude,
        altitudeMeters = altitudeMeters,
        status = status,
        wind = LaunchSiteWind(good, possible),
    )

    private const val DAY_MILLIS = 86_400_000L
}

@Preview
@Composable
private fun PlacesSheetPreviewDataPreview() {
    CloudbasePredictorTheme { Text(PlacesSheetPreviewData.launchSiteRows.first().detail) }
}
