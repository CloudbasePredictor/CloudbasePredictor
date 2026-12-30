@file:Suppress("FunctionNaming", "LongParameterList")

package com.cloudbasepredictor.ui.places

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.cloudbasepredictor.data.launch.LaunchSiteBounds
import com.cloudbasepredictor.data.remote.MINIMUM_GEOCODING_QUERY_LENGTH
import com.cloudbasepredictor.data.search.PlaceSearch
import com.cloudbasepredictor.data.search.PlaceSearchResult
import com.cloudbasepredictor.data.search.PlaceSearchResultKind
import com.cloudbasepredictor.data.search.PlaceSearchState
import com.cloudbasepredictor.data.search.SearchOrigin
import com.cloudbasepredictor.data.search.TownSearchStatus
import com.cloudbasepredictor.data.units.AltitudeUnit
import com.cloudbasepredictor.model.COLOCATED_MARKER_THRESHOLD_METERS
import com.cloudbasepredictor.model.ParaglidingLaunchSite
import com.cloudbasepredictor.model.PlaceLocation
import com.cloudbasepredictor.model.SavedPlace
import com.cloudbasepredictor.ui.preview.PlacesSheetPreviewData
import com.cloudbasepredictor.ui.theme.CloudbasePredictorTheme
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.dropWhile

/**
 * The texts of the search, from the resources on Android and from the web strings in the browser.
 * [nothingFound] carries one `%s`, the typed text.
 */
data class MapSearchStrings(
    /** In the empty field and on the bar of the map that opens the search. */
    val placeholder: String,
    /** Under the empty field: what the search looks through. */
    val hint: String,
    val searching: String,
    /** `%s` is the typed text. */
    val nothingFound: String,
    val townsOffline: String,
    val townsFailed: String,
    /** For screen readers: the button that closes the search. */
    val close: String,
    /** For screen readers: the button that empties the field. */
    val clear: String,
)

/** The typed text of the search and what the sources answered; the text is kept when the device turns. */
@Stable
class MapSearchState(text: String = "", val list: LazyListState = LazyListState()) {
    var text by mutableStateOf(text)

    /** The latest answer for [text]; null before the first. */
    var results by mutableStateOf<PlaceSearchState?>(null)

    /** Where the distances of [results] are measured from. */
    var resultsOrigin by mutableStateOf<SearchOrigin?>(null)

    /** The answer for the text now in the field; an answer for an earlier text is not shown. */
    val current: PlaceSearchState?
        get() = results?.takeIf { it.query == text }
}

/**
 * The text whose answer a search opened again keeps, such as by Back from a card: a complete answer, measured
 * from where the search measures now. Once the map has moved, such as to the place of the card, the distances
 * and the order are new, so the text is searched again.
 */
internal fun MapSearchState.keptAnswerText(origin: SearchOrigin?): String? =
    current?.takeIf { it.isComplete && resultsOrigin == origin }?.query

/** Nothing more will come for this text, and the towns, where they were asked, answered. */
internal val PlaceSearchState.isComplete: Boolean
    get() = !isLoading && towns != TownSearchStatus.OFFLINE && towns != TownSearchStatus.ERROR

/**
 * The rows of the results, in the order of the search: favorites, then launch sites and towns. A launch site
 * finds its site on the map when it is selected ([findSearchedLaunchSite]); a town is a point.
 */
fun searchSheetRows(
    results: List<PlaceSearchResult>,
    favorites: List<SavedPlace>,
    altitudeUnit: AltitudeUnit,
    texts: PlaceRowTexts,
): List<PlaceSheetRow> = results.map { result ->
    val location = result.toPlaceLocation()
    val distance = result.distanceMeters?.let { formatDistance(it, altitudeUnit) }
    when (result.kind) {
        PlaceSearchResultKind.FAVORITE -> {
            val favorite = favorites.firstOrNull { it.id == result.id }
            PlaceSheetRow(
                key = "search-favorite-${result.id}",
                title = result.name,
                detail = listOfNotNull(texts.favorite, distance).joinToString(SEARCH_DETAIL_SEPARATOR),
                kind = PlaceSheetRowKind.FAVORITE,
                location = location,
                isFavorite = true,
                favorite = favorite ?: location.toNewFavorite().copy(id = result.id),
            )
        }
        PlaceSearchResultKind.LAUNCH_SITE -> {
            val favorite = favorites.firstOrNull { place ->
                place.distanceMetersTo(result.latitude, result.longitude) <= COLOCATED_MARKER_THRESHOLD_METERS
            }
            PlaceSheetRow(
                key = "search-launch-${result.id}",
                title = result.name,
                detail = listOfNotNull(texts.launchSite, result.matchedName, result.detail?.uppercase(), distance)
                    .joinToString(SEARCH_DETAIL_SEPARATOR),
                kind = PlaceSheetRowKind.LAUNCH_SITE,
                location = location,
                isFavorite = favorite != null,
                favorite = favorite,
                searchedLaunchSiteId = result.id,
            )
        }
        PlaceSearchResultKind.TOWN -> PlaceSheetRow(
            key = "search-town-${result.id}",
            title = result.name,
            detail = listOfNotNull(texts.town, result.detail, distance).joinToString(SEARCH_DETAIL_SEPARATOR),
            kind = PlaceSheetRowKind.TOWN,
            location = location,
            isFavorite = false,
        )
    }
}

/**
 * Asks [placeSearch] while the search is open: for every new text, measured from [origin], the device where it
 * is known or the middle of the map. The favorites and launch sites answer at once, the towns after a pause in
 * typing.
 */
@Composable
fun MapSearchEffects(
    state: MapPlacesSheetsState,
    placeSearch: PlaceSearch,
    origin: () -> PlaceLocation?,
) {
    if (state.openSheet != MapPlacesSheet.SEARCH) return
    val currentOrigin by rememberUpdatedState(origin)
    LaunchedEffect(state, placeSearch) {
        var measuredFrom: SearchOrigin? = null
        val origin = {
            (state.deviceLocation ?: currentOrigin())?.let { SearchOrigin(it.latitude, it.longitude) }
                .also { measuredFrom = it }
        }
        // Opened again where its complete answer was measured: that answer stays and the towns are not asked for
        // again until the text changes.
        val kept = state.search.keptAnswerText(origin())
        val texts = snapshotFlow { state.search.text }.dropWhile { it == kept }
        placeSearch.results(texts, origin).collect { answer ->
            state.search.results = answer
            state.search.resultsOrigin = measuredFrom
        }
    }
}

/**
 * The search: the platform's [field] at the top, under it what the search says and then the results. A tap
 * on a row closes the search and shows the place with its card, as a row of a sheet does; Back from that card
 * opens the search again with its text.
 */
@Composable
fun MapSearchBody(
    state: MapPlacesSheetsState,
    strings: PlacesSheetStrings,
    field: @Composable () -> Unit,
    onRowClick: (PlaceSheetRow) -> Unit,
    onStarClick: (PlaceSheetRow) -> Unit,
    modifier: Modifier = Modifier,
    /** Runs a tap that closes the search; the browser runs it a frame later, outside the click. */
    deferClose: (() -> Unit) -> Unit = { it() },
) {
    val search = state.search
    val rows = state.searchRows
    val texts = strings.search
    PlacesSheetContent(
        title = texts.placeholder,
        rows = rows,
        emptyText = search.emptyText(texts),
        strings = strings,
        onRowClick = { row ->
            deferClose {
                state.showRow(row)
                onRowClick(row)
            }
        },
        onStarClick = onStarClick,
        listState = search.list,
        header = {
            Column(modifier = Modifier.fillMaxWidth()) {
                field()
                search.townsNotice(texts)?.let { notice ->
                    Text(
                        text = notice,
                        modifier = Modifier
                            .padding(horizontal = 16.dp, vertical = 4.dp)
                            .testTag(MapSearchTestTags.TOWNS_NOTICE),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            }
        },
        wait = PlacesSheetWait.Loading(texts.searching).takeIf { search.isSearching },
        modifier = modifier.testTag(MapSearchTestTags.SEARCH),
    )
}

/**
 * The launch site of a search row with its details, from the sites that [loadLaunchSites] finds around its
 * point; null for another row, or when the site is not there or did not load. The index of the names can be older
 * than the sites, so a launch that was joined into another one since is found by its former id.
 */
suspend fun PlaceSheetRow.findSearchedLaunchSite(
    loadLaunchSites: suspend (LaunchSiteBounds) -> List<ParaglidingLaunchSite>,
): ParaglidingLaunchSite? {
    val id = searchedLaunchSiteId ?: return null
    val sites = try {
        loadLaunchSites(launchSiteSheetBounds(location))
    } catch (cancellation: CancellationException) {
        throw cancellation
    } catch (@Suppress("TooGenericExceptionCaught") ignored: Exception) {
        // The platform logs its own failures; the row then shows its point.
        emptyList()
    }
    return sites.firstOrNull { it.id == id } ?: sites.firstOrNull { it.hasRecord(id) }
}

/** What the search says about the towns when they could not be asked; null while they answer. */
fun MapSearchState.townsNotice(texts: MapSearchStrings): String? = when (current?.towns) {
    TownSearchStatus.OFFLINE -> texts.townsOffline
    TownSearchStatus.ERROR -> texts.townsFailed
    else -> null
}

/** True while more results may come for the typed text. */
val MapSearchState.isSearching: Boolean
    get() = text.isNotBlank() && current.let { it == null || it.isLoading }

/** What the search says while it has no rows: what it looks through, or that nothing was found. */
fun MapSearchState.emptyText(texts: MapSearchStrings): String =
    // Below two characters only the favorites are searched: what the search looks through, rather than nothing.
    if (text.trim().length < MINIMUM_GEOCODING_QUERY_LENGTH) {
        texts.hint
    } else {
        texts.nothingFound.replace("%s", text.trim())
    }

/** The test tags of the search, the same on Android and in the browser. */
object MapSearchTestTags {
    const val SEARCH = "map_search"
    const val BAR = "map_search_bar"
    const val BAR_CLEAR = "map_search_bar_clear"
    const val FIELD = "map_search_field"
    const val TOWNS_NOTICE = "map_search_towns_notice"
}

private const val SEARCH_DETAIL_SEPARATOR = " · "

@Preview(name = "Search results", showBackground = true, heightDp = 480)
@Composable
private fun MapSearchBodyPreview() {
    CloudbasePredictorTheme {
        Surface {
            MapSearchBody(
                state = remember { PlacesSheetPreviewData.searchState() },
                strings = PlacesSheetPreviewData.strings,
                field = { Text(PlacesSheetPreviewData.searchText, modifier = Modifier.padding(16.dp)) },
                onRowClick = {},
                onStarClick = {},
            )
        }
    }
}
