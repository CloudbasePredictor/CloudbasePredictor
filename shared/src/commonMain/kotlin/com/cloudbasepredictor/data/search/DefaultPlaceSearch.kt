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
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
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
 * - [favorites]: the saved favourites, matched by name from the first character; a failed read gives none;
 * - [launchSiteNames]: the snapshot's name index. It is loaded once, on the first text of two characters, in
 *   [loadScope], so later keystrokes wait for the same load instead of cancelling it; a failed load (null) is
 *   tried again by the next text;
 * - [towns]: the Open-Meteo geocoder, asked [townDebounceMillis] after the last change of the text, from
 *   [MINIMUM_GEOCODING_QUERY_LENGTH] characters, only while [townsEnabled] says so. Each text is searched in
 *   its own block of `collectLatest`, so a new text cancels the pause or the request of the old one and a stale
 *   answer never replaces a newer one. A connection failure is [TownSearchStatus.OFFLINE], any other failure
 *   [TownSearchStatus.ERROR]; the other sources keep their results either way.
 *
 * Favourites and launch sites are offline and answer at once, without the debounce.
 *
 * Ranking: matching favourites come first. Launch sites and towns follow together, by how well the name
 * matches ([MatchTier]: the whole name, its start, the start of a later word, every word), then by distance
 * from the origin, then launch sites before towns, then the shorter name. A launch site or town within
 * [DUPLICATE_RADIUS_METERS] of a listed favourite is left out: the favourite already stands for it.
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

    override fun results(queries: Flow<String>, origin: () -> SearchOrigin?): Flow<PlaceSearchState> = channelFlow {
        queries.distinctUntilChanged().collectLatest { text -> search(text, origin, ::send) }
    }.flowOn(dispatcher)

    private suspend fun search(
        text: String,
        origin: () -> SearchOrigin?,
        emit: suspend (PlaceSearchState) -> Unit,
    ) = coroutineScope {
        val key = SearchQueryKey(text)
        val townText = text.trim()
        val townsAsked = key.folded.isNotEmpty() &&
            townText.length >= MINIMUM_GEOCODING_QUERY_LENGTH &&
            townsEnabled()
        // The pause after the last typed character, then the request; a newer text cancels both with this block.
        val townAnswer = if (townsAsked) {
            async {
                delay(townDebounceMillis)
                fetchTowns(townText, key)
            }
        } else {
            null
        }
        val pending = TownAnswer(if (townsAsked) TownSearchStatus.LOADING else TownSearchStatus.OFF)
        val found = Found(text, origin, matchFavorites(key))
        if (key.folded.length >= MINIMUM_LOCAL_QUERY_LENGTH) {
            val index = launchSiteIndex.loaded() ?: run {
                emit(found.state(pending, loadingLaunchSites = true))
                launchSiteIndex.await()
            }
            found.launchSites = index?.search(key, origin(), MAX_LAUNCH_SITE_RESULTS).orEmpty()
        }
        emit(found.state(pending))
        townAnswer?.let { emit(found.state(it.await())) }
    }

    @Suppress("TooGenericExceptionCaught")
    private suspend fun matchFavorites(key: SearchQueryKey): List<Pair<SavedPlace, MatchTier>> {
        val places = try {
            favorites()
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (error: Throwable) {
            if (error.isFatalRuntimeError()) throw error
            return emptyList()
        }
        return places.mapNotNull { place -> key.match(place.name)?.let { place to it } }
    }

    @Suppress("TooGenericExceptionCaught")
    private suspend fun fetchTowns(text: String, key: SearchQueryKey): TownAnswer = try {
        TownAnswer(TownSearchStatus.READY, towns(text, MAX_TOWN_RESULTS).map { it.toRankedResult(key) })
    } catch (cancellation: CancellationException) {
        throw cancellation
    } catch (_: IOException) {
        TownAnswer(TownSearchStatus.OFFLINE)
    } catch (error: Throwable) {
        if (error.isFatalRuntimeError()) throw error
        TownAnswer(TownSearchStatus.ERROR)
    }

    /** What one text found so far; [state] ranks it from the origin as it is now. */
    private class Found(
        val text: String,
        val origin: () -> SearchOrigin?,
        val favorites: List<Pair<SavedPlace, MatchTier>>,
    ) {
        var launchSites: List<RankedResult> = emptyList()

        fun state(towns: TownAnswer, loadingLaunchSites: Boolean = false): PlaceSearchState {
            val here = origin()
            val listed = favorites
                .map { (place, tier) -> place to RankedResult(place.toResult(), tier).from(here) }
                .sortedWith(compareBy(RANKING) { it.second })
                .take(MAX_FAVORITE_RESULTS)
            val others = (launchSites + towns.results)
                .filterNot { (result) ->
                    listed.any { (place) -> place.isNearby(result.latitude, result.longitude, DUPLICATE_RADIUS_METERS) }
                }
                .map { it.from(here) }
                .sortedWith(RANKING)
            return PlaceSearchState(
                query = text,
                results = listed.map { it.second.result } + others.map(RankedResult::result),
                towns = towns.status,
                loadingLaunchSites = loadingLaunchSites,
            )
        }
    }

    private class TownAnswer(
        val status: TownSearchStatus,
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
 * One load of the index for every text: started by the first caller in [scope], so a cancelled search does not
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
internal data class RankedResult(
    val result: PlaceSearchResult,
    val tier: MatchTier,
) {
    /** The same result with its distance from [origin]. */
    fun from(origin: SearchOrigin?) =
        copy(result = result.copy(distanceMeters = origin?.distanceTo(result.latitude, result.longitude)))
}

internal val RANKING: Comparator<RankedResult> =
    compareBy<RankedResult> { it.tier.ordinal }
        .thenBy { it.result.distanceMeters ?: Double.MAX_VALUE }
        .thenBy { it.result.kind.ordinal }
        .thenBy { it.result.name.length }
        .thenBy { it.result.name }
        // Places of the same name and distance keep one order, and the top-20 cut-off drops the same ones.
        .thenBy { it.result.id }

private fun SavedPlace.toResult() = PlaceSearchResult(
    kind = PlaceSearchResultKind.FAVORITE,
    id = id,
    name = name,
    detail = null,
    latitude = latitude,
    longitude = longitude,
    distanceMeters = null,
)

private fun GeocodedPlace.toRankedResult(key: SearchQueryKey) = RankedResult(
    result = PlaceSearchResult(
        kind = PlaceSearchResultKind.TOWN,
        id = "town:$latitude,$longitude",
        name = name,
        detail = detail,
        latitude = latitude,
        longitude = longitude,
        distanceMeters = null,
    ),
    // The geocoder also finds a town under another name or spelling; it stays, after the name matches.
    tier = key.match(name) ?: MatchTier.OTHER,
)
