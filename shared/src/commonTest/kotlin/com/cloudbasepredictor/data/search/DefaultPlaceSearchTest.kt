package com.cloudbasepredictor.data.search

import com.cloudbasepredictor.data.launch.LaunchSiteName
import com.cloudbasepredictor.data.launch.LaunchSiteNameIndex
import com.cloudbasepredictor.data.launch.LaunchSiteSnapshotAttribution
import com.cloudbasepredictor.data.remote.GeocodedPlace
import com.cloudbasepredictor.data.remote.RemoteApiException
import com.cloudbasepredictor.data.remote.RemoteConnectionException
import com.cloudbasepredictor.model.SavedPlace
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.last
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class DefaultPlaceSearchTest {
    private val townRequests = mutableListOf<String>()

    @Test
    fun favoritesComeFirstThenLaunchSitesAndTownsByMatchAndDistance() = runTest {
        val search = placeSearch(
            favorites = listOf(SavedPlace("fav-1", "Monte Cucco home", 43.36, 12.75, isFavorite = true)),
            towns = { listOf(town("Monte Grappa", 45.87, 11.80), town("Montebelluna", 45.78, 12.05)) },
        )

        val state = search.results(flowOf(PlaceSearchQuery("monte", origin = BASSANO))).last()

        assertEquals(
            listOf(
                "FAVORITE Monte Cucco home",
                // The prefix matches, nearest first, launch sites and towns together; the launch site
                // Monte Cucco is the favourite's place, so the favourite stands for it.
                "LAUNCH_SITE Monte Grappa Nord",
                "TOWN Monte Grappa",
                "TOWN Montebelluna",
                "LAUNCH_SITE Monte Avena",
                // A later word starts with the query.
                "LAUNCH_SITE Col del Monte",
            ),
            state.results.map { "${it.kind} ${it.name}" },
        )
        assertEquals("Veneto, Italy", state.results[2].detail)
        assertEquals(SearchSourceStatus.READY, state.favorites)
        assertEquals(SearchSourceStatus.READY, state.launchSites)
        assertEquals(SearchSourceStatus.READY, state.towns)
        assertFalse(state.isLoading)
    }

    @Test
    fun aLaunchSiteAtAFavoriteIsLeftOut() = runTest {
        val search = placeSearch(
            favorites = listOf(SavedPlace("fav-1", "Monte Grappa", 45.8700, 11.8001, isFavorite = true)),
        )

        val results = search.results(flowOf(PlaceSearchQuery("grappa"))).last().results

        assertEquals(listOf(PlaceSearchResultKind.FAVORITE), results.map { it.kind })
    }

    @Test
    fun searchIgnoresCaseAndAccents() = runTest {
        val search = placeSearch()

        val results = search.results(flowOf(PlaceSearchQuery("SANTIS"))).last().results

        assertEquals(listOf("Säntis"), results.map { it.name })
        assertEquals("ch", results.single().detail)
        assertNull(results.single().distanceMeters, "no origin, no distance")
    }

    @Test
    fun localResultsArriveAtOnceAndTownsAfterThePauseInTyping() = runTest {
        val search = placeSearch(towns = { listOf(town("Bassano del Grappa", 45.77, 11.73)) })

        val states = search.results(flowOf(PlaceSearchQuery("grappa"))).toList()

        assertEquals(
            listOf(SearchSourceStatus.LOADING, SearchSourceStatus.READY, SearchSourceStatus.READY),
            states.map { it.launchSites },
            "the first search loads the index",
        )
        assertEquals(
            listOf(SearchSourceStatus.LOADING, SearchSourceStatus.LOADING, SearchSourceStatus.READY),
            states.map { it.towns },
        )
        assertEquals(listOf("Monte Grappa Nord"), states[1].results.map { it.name })
        assertEquals(listOf("Monte Grappa Nord", "Bassano del Grappa"), states[2].results.map { it.name })
        assertEquals(DefaultPlaceSearch.DEFAULT_TOWN_DEBOUNCE_MILLIS, currentTime)
        assertEquals(listOf("grappa"), townRequests)
    }

    @Test
    fun onlyTheTextAfterThePauseReachesTheGeocoder() = runTest {
        val search = placeSearch(towns = { emptyList() })
        val typing = flow {
            for (text in listOf("b", "br", "bra", "brau")) {
                emit(PlaceSearchQuery(text))
                delay(TYPING_INTERVAL_MILLIS)
            }
        }

        val last = search.results(typing).last()

        assertEquals(listOf("brau"), townRequests)
        assertEquals("brau", last.query.text)
        assertEquals(SearchSourceStatus.READY, last.towns)
    }

    @Test
    fun aNewQueryCancelsTheRequestOfTheOldOne() = runTest {
        var cancelledRequests = 0
        val search = placeSearch(
            towns = { query ->
                if (query == "lenggries") {
                    try {
                        awaitCancellation()
                    } finally {
                        cancelledRequests++
                    }
                }
                listOf(town("Lenggries", 47.68, 11.57))
            },
        )
        val typing = flow {
            emit(PlaceSearchQuery("lenggries"))
            delay(DefaultPlaceSearch.DEFAULT_TOWN_DEBOUNCE_MILLIS + SLOW_REQUEST_MILLIS)
            emit(PlaceSearchQuery("lenggries dorf"))
        }

        val states = search.results(typing).toList()

        assertEquals(listOf("lenggries", "lenggries dorf"), townRequests)
        assertEquals(1, cancelledRequests)
        assertTrue(states.none { it.query.text == "lenggries" && it.towns == SearchSourceStatus.READY })
        assertEquals("lenggries dorf", states.last().query.text)
    }

    @Test
    fun aSlowAnswerToAnOldQueryNeverReplacesTheNewerOne() = runTest {
        val search = placeSearch(
            towns = { query ->
                if (query == "bern") {
                    delay(SLOW_REQUEST_MILLIS)
                    listOf(town("Bern", 46.95, 7.45))
                } else {
                    listOf(town("Berneck", 47.42, 9.61))
                }
            },
        )
        val typing = flow {
            emit(PlaceSearchQuery("bern"))
            // The first request has started and is still waiting for its answer.
            delay(DefaultPlaceSearch.DEFAULT_TOWN_DEBOUNCE_MILLIS + REQUEST_IN_FLIGHT_MILLIS)
            emit(PlaceSearchQuery("berne"))
        }

        val states = search.results(typing).toList()

        assertEquals(listOf("bern", "berne"), townRequests)
        assertTrue(states.none { state -> state.results.any { it.name == "Bern" } }, "the slow answer is dropped")
        assertEquals(listOf("Berneck"), states.last().results.map { it.name })
        assertEquals("berne", states.last().query.text)
    }

    @Test
    fun typingDuringTheFirstIndexLoadWaitsForThatLoadInsteadOfRestartingIt() = runTest {
        var loads = 0
        val search = placeSearch(
            index = {
                loads++
                delay(SLOW_REQUEST_MILLIS)
                INDEX
            },
        )
        val typing = flow {
            for (text in listOf("gr", "gra", "grap", "grappa")) {
                emit(PlaceSearchQuery(text))
                delay(TYPING_INTERVAL_MILLIS)
            }
        }

        val last = search.results(typing).last()

        assertEquals(1, loads)
        assertEquals(SearchSourceStatus.READY, last.launchSites)
        assertEquals(listOf("Monte Grappa Nord"), last.results.map { it.name })
    }

    @Test
    fun aNewOriginWithTheSameTextRanksTheTownsAgainWithoutAskingAgain() = runTest {
        val search = placeSearch(towns = { listOf(town("Bern", 46.95, 7.45), town("Bern", 35.11, -77.04)) })
        val moving = flow {
            emit(PlaceSearchQuery("bern", origin = SearchOrigin(46.9, 7.4)))
            delay(DefaultPlaceSearch.DEFAULT_TOWN_DEBOUNCE_MILLIS + TYPING_INTERVAL_MILLIS)
            emit(PlaceSearchQuery("bern", origin = SearchOrigin(35.0, -77.0)))
        }

        val states = search.results(moving).toList()

        assertEquals(listOf("bern"), townRequests)
        assertEquals(46.95, states.first { it.towns == SearchSourceStatus.READY }.results.first().latitude)
        assertEquals(35.11, states.last().results.first().latitude, "nearest first for the new origin")
        assertEquals(SearchSourceStatus.READY, states.last().towns)
    }

    @Test
    fun aNewOriginDuringThePauseKeepsTheRequestAndItsTiming() = runTest {
        val search = placeSearch(towns = { listOf(town("Bern", 46.95, 7.45)) })
        val moving = flow {
            emit(PlaceSearchQuery("bern", origin = SearchOrigin(46.9, 7.4)))
            delay(TYPING_INTERVAL_MILLIS)
            emit(PlaceSearchQuery("bern", origin = SearchOrigin(47.0, 7.5)))
        }

        val last = search.results(moving).last()

        assertEquals(listOf("bern"), townRequests)
        assertEquals(DefaultPlaceSearch.DEFAULT_TOWN_DEBOUNCE_MILLIS, currentTime, "400 ms after the typed text")
        assertEquals(SearchSourceStatus.READY, last.towns)
    }

    @Test
    fun withoutNetworkTownsAreOfflineAndTheOfflineSourcesStillAnswer() = runTest {
        val search = placeSearch(towns = { throw RemoteConnectionException(IllegalStateException("no route")) })

        val state = search.results(flowOf(PlaceSearchQuery("grappa"))).last()

        assertEquals(SearchSourceStatus.OFFLINE, state.towns)
        assertEquals(SearchSourceStatus.READY, state.launchSites)
        assertEquals(listOf("Monte Grappa Nord"), state.results.map { it.name })
    }

    @Test
    fun anOfflineAnswerIsNotKeptAndTheSameTextAsksAgain() = runTest {
        var online = false
        val search = placeSearch(
            towns = {
                if (!online) throw RemoteConnectionException(IllegalStateException("no route"))
                listOf(town("Bern", 46.95, 7.45))
            },
        )
        val moving = flow {
            emit(PlaceSearchQuery("bern", origin = SearchOrigin(46.9, 7.4)))
            delay(DefaultPlaceSearch.DEFAULT_TOWN_DEBOUNCE_MILLIS + TYPING_INTERVAL_MILLIS)
            online = true
            emit(PlaceSearchQuery("bern", origin = SearchOrigin(47.0, 7.5)))
        }

        val states = search.results(moving).toList()

        assertEquals(listOf("bern", "bern"), townRequests)
        assertTrue(states.any { it.towns == SearchSourceStatus.OFFLINE })
        assertEquals(SearchSourceStatus.READY, states.last().towns)
        val towns = states.last().results.filter { it.kind == PlaceSearchResultKind.TOWN }
        assertEquals(listOf("Bern"), towns.map { it.name })
    }

    @Test
    fun aServerErrorIsAnErrorNotOffline() = runTest {
        val search = placeSearch(towns = { throw RemoteApiException(statusCode = 500, message = "down") })

        assertEquals(SearchSourceStatus.ERROR, search.results(flowOf(PlaceSearchQuery("grappa"))).last().towns)
    }

    @Test
    fun aOneCharacterQueryAsksOnlyTheFavorites() = runTest {
        val search = placeSearch(
            favorites = listOf(SavedPlace("fav-1", "Brauneck", 47.66, 11.52, isFavorite = true)),
            towns = { error("must not be asked") },
        )

        val state = search.results(flowOf(PlaceSearchQuery(" b "))).last()

        assertEquals(listOf("Brauneck"), state.results.map { it.name })
        assertEquals(SearchSourceStatus.IDLE, state.launchSites)
        assertEquals(SearchSourceStatus.IDLE, state.towns)
        assertTrue(townRequests.isEmpty())
    }

    @Test
    fun anEmptyQueryAsksNothing() = runTest {
        val search = placeSearch(towns = { error("must not be asked") })

        val state = search.results(flowOf(PlaceSearchQuery("  ?! "))).last()

        assertTrue(state.results.isEmpty())
        assertEquals(SearchSourceStatus.IDLE, state.favorites)
    }

    @Test
    fun switchedOffTownsAreNeverAsked() = runTest {
        val search = placeSearch(towns = { error("must not be asked") }, townsEnabled = false)

        val state = search.results(flowOf(PlaceSearchQuery("grappa"))).last()

        assertEquals(SearchSourceStatus.DISABLED, state.towns)
        assertEquals(listOf("Monte Grappa Nord"), state.results.map { it.name })
    }

    @Test
    fun anUnreadableIndexIsAnErrorAndIsTriedAgainOnTheNextQuery() = runTest {
        var available = false
        var loads = 0
        val search = placeSearch(
            index = {
                loads++
                if (available) INDEX else null
            },
        )

        val first = search.results(flowOf(PlaceSearchQuery("grappa"))).last()
        available = true
        val second = search.results(flowOf(PlaceSearchQuery("grappa"))).last()
        search.results(flowOf(PlaceSearchQuery("santis"))).last()

        assertEquals(SearchSourceStatus.ERROR, first.launchSites)
        assertEquals(SearchSourceStatus.READY, second.launchSites)
        assertEquals(listOf("Monte Grappa Nord"), second.results.map { it.name })
        assertEquals(2, loads, "a loaded index is kept")
    }

    @Test
    fun failingFavoritesDoNotStopTheOtherSources() = runTest {
        val search = placeSearch(favoritesLoader = { throw IllegalStateException("database closed") })

        val state = search.results(flowOf(PlaceSearchQuery("grappa"))).last()

        assertEquals(SearchSourceStatus.ERROR, state.favorites)
        assertEquals(listOf("Monte Grappa Nord"), state.results.map { it.name })
    }

    @Test
    fun theSameQueryTwiceInARowIsSearchedOnce() = runTest {
        val search = placeSearch(towns = { emptyList() })

        search.results(flowOf(PlaceSearchQuery("grappa"), PlaceSearchQuery("grappa"))).toList()

        assertEquals(listOf("grappa"), townRequests)
    }

    private fun TestScope.placeSearch(
        favorites: List<SavedPlace> = emptyList(),
        favoritesLoader: suspend () -> List<SavedPlace> = { favorites },
        index: suspend () -> LaunchSiteNameIndex? = { INDEX },
        towns: suspend (String) -> List<GeocodedPlace> = { emptyList() },
        townsEnabled: Boolean = true,
    ) = DefaultPlaceSearch(
        favorites = favoritesLoader,
        launchSiteNames = index,
        towns = { query, _ ->
            townRequests += query
            towns(query)
        },
        townsEnabled = { townsEnabled },
        dispatcher = StandardTestDispatcher(testScheduler),
    )

    private companion object {
        const val TYPING_INTERVAL_MILLIS = 120L
        const val SLOW_REQUEST_MILLIS = 5_000L
        const val REQUEST_IN_FLIGHT_MILLIS = 1_000L
        val BASSANO = SearchOrigin(45.77, 11.73)

        val INDEX = LaunchSiteNameIndex.of(
            sites = listOf(
                site("1", "Monte Cucco", 43.36, 12.75, "it"),
                site("2", "Monte Grappa Nord", 45.87, 11.80, "it"),
                site("3", "Col del Monte", 45.90, 11.90, "it"),
                site("4", "Monte Avena", 46.03, 11.83, "it"),
                site("5", "Säntis", 47.25, 9.34, "ch"),
                site("6", "Brauneck", 47.66, 11.52, "de"),
            ),
            attribution = LaunchSiteSnapshotAttribution("ParaglidingEarth", "CC BY-SA 3.0"),
        )

        fun site(id: String, name: String, latitude: Double, longitude: Double, country: String) =
            LaunchSiteName(id, name, latitude, longitude, country)

        fun town(name: String, latitude: Double, longitude: Double) =
            GeocodedPlace(name = name, region = "Veneto", country = "Italy", latitude = latitude, longitude = longitude)
    }
}
