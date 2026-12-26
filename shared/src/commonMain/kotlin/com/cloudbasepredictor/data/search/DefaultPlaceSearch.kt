package com.cloudbasepredictor.data.search

import com.cloudbasepredictor.data.forecast.isFatalRuntimeError
import com.cloudbasepredictor.data.launch.LaunchSiteNameIndex
import com.cloudbasepredictor.data.remote.GeocodedPlace
import com.cloudbasepredictor.data.remote.MINIMUM_GEOCODING_QUERY_LENGTH
import com.cloudbasepredictor.model.SavedPlace
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.FlowCollector
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.transformLatest
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.io.IOException

/**
 * [PlaceSearch] over three sources, each a plain function so both apps wire their own:
 *
 * - [favorites]: the saved favourites, matched by name from the first character;
 * - [launchSiteNames]: the snapshot's name index, loaded on the first query of two characters and kept;
 *   null while it cannot be read, and tried again on the next query;
 * - [towns]: the Open-Meteo geocoder, asked [townDebounceMillis] after the last change of a text of at least
 *   [MINIMUM_GEOCODING_QUERY_LENGTH] characters, only while [townsEnabled] says so. A connection failure is
 *   [SearchSourceStatus.OFFLINE], any other failure [SearchSourceStatus.ERROR]; the other sources keep their
 *   results either way.
 *
 * Ranking: matching favourites come first. Launch sites and towns follow together, by how well the name
 * matches ([MatchTier]: the whole name, its start, the start of a later word, every word), then by distance
 * from the query's origin, then launch sites before towns, then the shorter name. A launch site or town
 * within [DUPLICATE_RADIUS_METERS] of a listed favourite is left out: the favourite already stands for it.
 */
class DefaultPlaceSearch(
    private val favorites: suspend () -> List<SavedPlace>,
    private val launchSiteNames: suspend () -> LaunchSiteNameIndex?,
    private val towns: suspend (query: String, count: Int) -> List<GeocodedPlace>,
    private val townsEnabled: () -> Boolean = { true },
    private val townDebounceMillis: Long = DEFAULT_TOWN_DEBOUNCE_MILLIS,
    private val dispatcher: CoroutineDispatcher = Dispatchers.Default,
) : PlaceSearch {
    private val launchSiteSearch = LaunchSiteNameSearch(launchSiteNames)

    @OptIn(ExperimentalCoroutinesApi::class)
    override fun results(queries: Flow<PlaceSearchQuery>): Flow<PlaceSearchState> =
        queries
            .distinctUntilChanged()
            .transformLatest { query -> search(query) }
            .flowOn(dispatcher)

    private suspend fun FlowCollector<PlaceSearchState>.search(query: PlaceSearchQuery) {
        val key = SearchQueryKey(query.text)
        if (key.folded.isEmpty()) {
            emit(PlaceSearchState(query, emptyList(), IDLE, IDLE, IDLE))
            return
        }
        val favoriteResults = matchFavorites(key, query.origin)
        val townsPending = SourceResults(
            status = when {
                query.text.trim().length < MINIMUM_GEOCODING_QUERY_LENGTH -> IDLE
                !townsEnabled() -> SearchSourceStatus.DISABLED
                else -> SearchSourceStatus.LOADING
            },
        )

        var launchSiteResults = SourceResults(IDLE)
        if (key.folded.length >= MINIMUM_LOCAL_QUERY_LENGTH) {
            if (!launchSiteSearch.isLoaded()) {
                emit(state(query, favoriteResults, SourceResults(SearchSourceStatus.LOADING), townsPending))
            }
            launchSiteResults = launchSiteSearch.search(key, query.origin)
                ?.let { SourceResults(SearchSourceStatus.READY, it) }
                ?: SourceResults(SearchSourceStatus.ERROR)
        }
        emit(state(query, favoriteResults, launchSiteResults, townsPending))
        if (townsPending.status != SearchSourceStatus.LOADING) return

        // A newer query cancels this one here, before its text is sent, or during the request.
        delay(townDebounceMillis)
        emit(state(query, favoriteResults, launchSiteResults, searchTowns(query, key)))
    }

    @Suppress("TooGenericExceptionCaught")
    private suspend fun matchFavorites(key: SearchQueryKey, origin: SearchOrigin?): SourceResults {
        val places = try {
            favorites()
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (error: Throwable) {
            if (error.isFatalRuntimeError()) throw error
            return SourceResults(SearchSourceStatus.ERROR)
        }
        val ranked = places.mapNotNull { place ->
            SearchNameKey(place.name).match(key)?.let { tier ->
                RankedResult(
                    result = PlaceSearchResult(
                        kind = PlaceSearchResultKind.FAVORITE,
                        id = place.id,
                        name = place.name,
                        detail = null,
                        latitude = place.latitude,
                        longitude = place.longitude,
                        distanceMeters = origin?.distanceTo(place.latitude, place.longitude),
                    ),
                    tier = tier,
                )
            }
        }
        return SourceResults(SearchSourceStatus.READY, ranked.sortedWith(RANKING).take(MAX_FAVORITE_RESULTS))
    }

    @Suppress("TooGenericExceptionCaught")
    private suspend fun searchTowns(query: PlaceSearchQuery, key: SearchQueryKey): SourceResults = try {
        val places = towns(query.text.trim(), MAX_TOWN_RESULTS)
        SourceResults(SearchSourceStatus.READY, places.map { place -> place.toRankedResult(key, query.origin) })
    } catch (cancellation: CancellationException) {
        throw cancellation
    } catch (_: IOException) {
        SourceResults(SearchSourceStatus.OFFLINE)
    } catch (error: Throwable) {
        if (error.isFatalRuntimeError()) throw error
        SourceResults(SearchSourceStatus.ERROR)
    }

    private fun state(
        query: PlaceSearchQuery,
        favorites: SourceResults,
        launchSites: SourceResults,
        towns: SourceResults,
    ): PlaceSearchState {
        val favoritePlaces = favorites.results.map(RankedResult::result)
        val others = (launchSites.results + towns.results)
            .filterNot { candidate -> favoritePlaces.any { it.isNear(candidate.result) } }
            .sortedWith(RANKING)
            .map(RankedResult::result)
        return PlaceSearchState(
            query = query,
            results = favoritePlaces + others,
            favorites = favorites.status,
            launchSites = launchSites.status,
            towns = towns.status,
        )
    }

    private class SourceResults(
        val status: SearchSourceStatus,
        val results: List<RankedResult> = emptyList(),
    )

    companion object {
        /** The pause after the last typed character before the geocoder is asked (owner rule: 400 ms). */
        const val DEFAULT_TOWN_DEBOUNCE_MILLIS = 400L

        /** Launch sites need two characters: one matches thousands of names. */
        const val MINIMUM_LOCAL_QUERY_LENGTH = 2
        const val MAX_FAVORITE_RESULTS = 20
        const val MAX_LAUNCH_SITE_RESULTS = 20
        const val MAX_TOWN_RESULTS = 10
        const val DUPLICATE_RADIUS_METERS = 200.0
    }
}

/** A result with the tier it matched at, for [RANKING]. */
internal class RankedResult(
    val result: PlaceSearchResult,
    val tier: MatchTier,
)

internal val RANKING: Comparator<RankedResult> =
    compareBy<RankedResult> { it.tier.ordinal }
        .thenBy { it.result.distanceMeters ?: Double.MAX_VALUE }
        .thenBy { it.result.kind.ordinal }
        .thenBy { it.result.name.length }
        .thenBy { it.result.name }

private fun GeocodedPlace.toRankedResult(key: SearchQueryKey, origin: SearchOrigin?) = RankedResult(
    result = PlaceSearchResult(
        kind = PlaceSearchResultKind.TOWN,
        id = "town:$latitude,$longitude",
        name = name,
        detail = detail,
        latitude = latitude,
        longitude = longitude,
        distanceMeters = origin?.distanceTo(latitude, longitude),
    ),
    // The geocoder also finds a town under another name or spelling; it stays, after the name matches.
    tier = SearchNameKey(name).match(key) ?: MatchTier.OTHER,
)

private fun PlaceSearchResult.isNear(other: PlaceSearchResult): Boolean =
    distanceMeters(latitude, longitude, other.latitude, other.longitude) <= DefaultPlaceSearch.DUPLICATE_RADIUS_METERS

private val IDLE = SearchSourceStatus.IDLE

/**
 * Launch-site matching over the name index, which it folds once per loaded index. The index is loaded on the
 * first search; a failed load is not kept, so the next search tries again.
 */
internal class LaunchSiteNameSearch(
    private val loadIndex: suspend () -> LaunchSiteNameIndex?,
) {
    private val mutex = Mutex()
    private var prepared: PreparedIndex? = null

    fun isLoaded(): Boolean = prepared != null

    /** The best matches, or null when the index cannot be read. */
    suspend fun search(key: SearchQueryKey, origin: SearchOrigin?): List<RankedResult>? {
        val index = prepare() ?: return null
        val matches = ArrayList<RankedResult>()
        index.names.forEachIndexed { position, nameKey ->
            val tier = nameKey.match(key) ?: return@forEachIndexed
            val site = index.source.entries[position]
            matches += RankedResult(
                result = PlaceSearchResult(
                    kind = PlaceSearchResultKind.LAUNCH_SITE,
                    id = site.id,
                    name = site.name,
                    detail = site.countryCode,
                    latitude = site.latitude,
                    longitude = site.longitude,
                    distanceMeters = origin?.distanceTo(site.latitude, site.longitude),
                ),
                tier = tier,
            )
        }
        return matches.sortedWith(RANKING).take(DefaultPlaceSearch.MAX_LAUNCH_SITE_RESULTS)
    }

    private suspend fun prepare(): PreparedIndex? {
        prepared?.let { return it }
        return mutex.withLock {
            prepared ?: loadIndex()?.let { index ->
                PreparedIndex(index, index.entries.map { SearchNameKey(it.name) })
            }?.also { prepared = it }
        }
    }

    private class PreparedIndex(
        val source: LaunchSiteNameIndex,
        val names: List<SearchNameKey>,
    )
}
