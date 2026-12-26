package com.cloudbasepredictor.data.search

import com.cloudbasepredictor.data.forecast.isFatalRuntimeError
import com.cloudbasepredictor.data.launch.LaunchSiteNameIndex
import com.cloudbasepredictor.data.remote.GeocodedPlace
import com.cloudbasepredictor.data.remote.MINIMUM_GEOCODING_QUERY_LENGTH
import com.cloudbasepredictor.model.SavedPlace
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.channels.ProducerScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.io.IOException

/**
 * [PlaceSearch] over three sources, each a plain function so both apps wire their own:
 *
 * - [favorites]: the saved favourites, matched by name from the first character;
 * - [launchSiteNames]: the snapshot's name index. It is loaded once, on the first query of two characters, in
 *   [loadScope], so later keystrokes wait for the same load instead of cancelling it; a failed load (null) is
 *   tried again by the next query;
 * - [towns]: the Open-Meteo geocoder, asked [townDebounceMillis] after the last change of the text, from
 *   [MINIMUM_GEOCODING_QUERY_LENGTH] characters, only while [townsEnabled] says so. A new text cancels the
 *   request of the old one, so a stale answer never replaces a newer one; a new origin with the same text keeps
 *   the request, or its READY answer, and only ranks it again; after an OFFLINE or ERROR answer it asks again. A connection failure is [SearchSourceStatus.OFFLINE],
 *   any other failure [SearchSourceStatus.ERROR]; the other sources keep their results either way.
 *
 * Favourites and launch sites are offline and answer at once, without the debounce.
 *
 * Ranking: matching favourites come first. Launch sites and towns follow together, by how well the name
 * matches ([MatchTier]: the whole name, its start, the start of a later word, every word), then by distance
 * from the query's origin, then launch sites before towns, then the shorter name. A launch site or town
 * within [DUPLICATE_RADIUS_METERS] of a listed favourite is left out: the favourite already stands for it.
 */
@Suppress("LongParameterList")
class DefaultPlaceSearch(
    private val favorites: suspend () -> List<SavedPlace>,
    launchSiteNames: suspend () -> LaunchSiteNameIndex?,
    private val towns: suspend (query: String, count: Int) -> List<GeocodedPlace>,
    private val townsEnabled: () -> Boolean = { true },
    private val townDebounceMillis: Long = DEFAULT_TOWN_DEBOUNCE_MILLIS,
    private val dispatcher: CoroutineDispatcher = Dispatchers.Default,
    loadScope: CoroutineScope = CoroutineScope(SupervisorJob() + dispatcher),
) : PlaceSearch {
    private val launchSiteIndex = SharedIndexLoad(loadScope, launchSiteNames)

    override fun results(queries: Flow<PlaceSearchQuery>): Flow<PlaceSearchState> = channelFlow {
        val townRequests = TownRequests(this)
        queries.distinctUntilChanged().collectLatest { query -> search(query, townRequests) }
    }.flowOn(dispatcher)

    private suspend fun ProducerScope<PlaceSearchState>.search(query: PlaceSearchQuery, townRequests: TownRequests) {
        val key = SearchQueryKey(query.text)
        if (key.folded.isEmpty()) {
            townRequests.clear()
            send(PlaceSearchState(query, emptyList(), IDLE, IDLE, IDLE))
            return
        }
        val favoriteResults = matchFavorites(key, query.origin)
        val (townRequest, townsPending) = townRequestFor(query, townRequests)
        val launchSiteResults = matchLaunchSites(key, query.origin) { loading ->
            send(state(query, favoriteResults, loading, townsPending))
        }
        if (townRequest?.isCompleted != true) {
            send(state(query, favoriteResults, launchSiteResults, townsPending))
        }
        townRequest ?: return
        send(state(query, favoriteResults, launchSiteResults, townRequest.await().rank(key, query.origin)))
    }

    /** The geocoder request for the query's text, if it is asked at all, and the status until it answers. */
    private fun townRequestFor(
        query: PlaceSearchQuery,
        townRequests: TownRequests,
    ): Pair<Deferred<TownAnswer>?, SourceResults> {
        val text = query.text.trim()
        val status = when {
            text.length < MINIMUM_GEOCODING_QUERY_LENGTH -> IDLE
            !townsEnabled() -> SearchSourceStatus.DISABLED
            else -> SearchSourceStatus.LOADING
        }
        if (status != SearchSourceStatus.LOADING) {
            townRequests.clear()
            return null to SourceResults(status)
        }
        return townRequests.forText(text) to SourceResults(status)
    }

    /** Launch sites from two characters; [onLoading] shows the wait for the first load of the index. */
    private suspend fun matchLaunchSites(
        key: SearchQueryKey,
        origin: SearchOrigin?,
        onLoading: suspend (SourceResults) -> Unit,
    ): SourceResults {
        if (key.folded.length < MINIMUM_LOCAL_QUERY_LENGTH) return SourceResults(IDLE)
        val index = launchSiteIndex.loaded() ?: run {
            onLoading(SourceResults(SearchSourceStatus.LOADING))
            launchSiteIndex.await()
        }
        return index?.let { SourceResults(SearchSourceStatus.READY, it.search(key, origin, MAX_LAUNCH_SITE_RESULTS)) }
            ?: SourceResults(SearchSourceStatus.ERROR)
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

    /**
     * The geocoder request of one collection of [results]: one at a time, for the latest text. It runs in the
     * collection's scope, not in the block of one query, so a query that only moves the origin keeps it.
     */
    private inner class TownRequests(private val scope: CoroutineScope) {
        private var text: String? = null
        private var request: Deferred<TownAnswer>? = null

        @OptIn(ExperimentalCoroutinesApi::class)
        private fun Deferred<TownAnswer>.isReadyAnswer() =
            !isCancelled && getCompleted().status == SearchSourceStatus.READY

        /** The request for [newText]: the running one or its answer when that is READY, else a new one. */
        fun forText(newText: String): Deferred<TownAnswer> {
            request
                ?.takeIf { text == newText }
                // An OFFLINE or ERROR answer is not kept: the next query with this text asks again.
                ?.takeIf { !it.isCompleted || it.isReadyAnswer() }
                ?.let { return it }
            clear()
            text = newText
            return scope.async {
                // The pause after the last typed character; a newer text cancels this one here or in flight.
                delay(townDebounceMillis)
                fetchTowns(newText)
            }.also { request = it }
        }

        fun clear() {
            request?.cancel()
            request = null
            text = null
        }
    }

    @Suppress("TooGenericExceptionCaught")
    private suspend fun fetchTowns(text: String): TownAnswer = try {
        TownAnswer(SearchSourceStatus.READY, towns(text, MAX_TOWN_RESULTS))
    } catch (cancellation: CancellationException) {
        throw cancellation
    } catch (_: IOException) {
        TownAnswer(SearchSourceStatus.OFFLINE)
    } catch (error: Throwable) {
        if (error.isFatalRuntimeError()) throw error
        TownAnswer(SearchSourceStatus.ERROR)
    }

    /** The geocoder's answer for one text, ranked again for each query that shares the text. */
    private class TownAnswer(
        val status: SearchSourceStatus,
        val places: List<GeocodedPlace> = emptyList(),
    ) {
        fun rank(key: SearchQueryKey, origin: SearchOrigin?) =
            SourceResults(status, places.map { place -> place.toRankedResult(key, origin) })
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

/**
 * One load of the index for every query: started by the first caller in [scope], so a cancelled query does not
 * cancel it, and kept once it succeeded. A load that gave no index is forgotten, so the next caller tries again.
 */
private class SharedIndexLoad(
    private val scope: CoroutineScope,
    private val load: suspend () -> LaunchSiteNameIndex?,
) {
    private val mutex = Mutex()
    private var pending: Deferred<LaunchSiteNameIndex?>? = null
    private var index: LaunchSiteNameIndex? = null

    fun loaded(): LaunchSiteNameIndex? = index

    suspend fun await(): LaunchSiteNameIndex? {
        index?.let { return it }
        val deferred = mutex.withLock {
            pending ?: scope.async { load() }.also { pending = it }
        }
        val result = deferred.await()
        mutex.withLock {
            if (pending === deferred) {
                pending = null
                index = result
            }
        }
        return result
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
