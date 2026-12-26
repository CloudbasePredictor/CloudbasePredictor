package com.cloudbasepredictor.data.remote

import com.cloudbasepredictor.data.forecast.ForecastLoadController
import com.cloudbasepredictor.data.places.ForecastSummary
import com.cloudbasepredictor.data.places.PlaceForecastSummary
import com.cloudbasepredictor.data.places.PlacesLoadBudget
import com.cloudbasepredictor.data.places.PlacesOverviewController
import com.cloudbasepredictor.data.places.PlacesOverviewSource
import com.cloudbasepredictor.model.ForecastModel
import com.cloudbasepredictor.model.SavedPlace
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest

/** Which loads the call budget holds back first: the ones the user did not ask for. */
@OptIn(ExperimentalCoroutinesApi::class)
class UnaskedLoadTest {
    private val unasked = mutableListOf<Boolean>()

    private suspend fun record() {
        unasked += currentCoroutineContext()[UnaskedLoad] != null
    }

    @Test
    fun aForecastIsAskedForWhenItOpensOrIsRefreshedAndNotWhenItRefreshesByItself() = runTest {
        val controller = ForecastLoadController(
            fetch = { _: Boolean -> record() },
            refreshAtMillis = { _: Unit, now: Long -> now + 60_000 },
            nowMillis = { testScheduler.currentTime },
        )
        controller.load()
        controller.refresh()
        val refreshing = backgroundScope.launch { controller.runAutoRefresh() }
        testScheduler.advanceTimeBy(60_001)
        refreshing.cancel()

        assertEquals(listOf(false, false, true), unasked)
    }

    @Test
    fun aPlaceOfTheListIsAskedForByATapOnly() = runTest {
        val here = SavedPlace("here", "Here", latitude = 47.0, longitude = 11.0, isFavorite = false)
        val near = SavedPlace("near", "Near", latitude = 47.1, longitude = 11.0, isFavorite = true)
        val outdated = PlaceForecastSummary(
            fetchedAtMillis = 0,
            resolvedModel = ForecastModel.ICON_SEAMLESS,
            expiresAtMillis = 1,
            modelRun = null,
            summary = ForecastSummary(version = 1, terrainKnown = true, days = emptyList()),
        )
        val source = object : PlacesOverviewSource {
            override suspend fun saved(places: List<SavedPlace>, model: ForecastModel) = mapOf(near.id to outdated)

            override suspend fun load(place: SavedPlace, model: ForecastModel): PlaceForecastSummary {
                record()
                return outdated
            }

            override val loadBudget = PlacesLoadBudget()
        }
        val controller = PlacesOverviewController(source, nowMillis = { START })
        controller.show(here, listOf(near), ForecastModel.ICON_SEAMLESS)
        controller.load(near, ForecastModel.ICON_SEAMLESS)

        assertEquals(listOf(true, false), unasked)
    }

    private companion object {
        const val START = 1_780_000_000_000L
    }
}
