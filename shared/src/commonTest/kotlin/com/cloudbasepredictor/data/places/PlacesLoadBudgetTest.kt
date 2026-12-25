package com.cloudbasepredictor.data.places

import com.cloudbasepredictor.model.ForecastModel
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class PlacesLoadBudgetTest {
    private val first = ForecastModel.ICON_SEAMLESS
    private val second = ForecastModel.entries.first { it != first }
    private val now = first.updateIntervalMillis * 1_000L + 60_000L

    @Test
    fun aSwitchToAnotherModelAndBackDoesNotGiveTheSixOfTheUpdateAgain() {
        val budget = PlacesLoadBudget()
        val places = (1..MAX_PLACES_LOADED_BY_THEMSELVES + 1).map { "place$it" }

        places.take(MAX_PLACES_LOADED_BY_THEMSELVES).forEach { assertTrue(budget.take(it, first, now)) }
        assertFalse(budget.take(places.last(), first, now))
        // The other model has six of its own.
        places.take(MAX_PLACES_LOADED_BY_THEMSELVES).forEach { assertTrue(budget.take(it, second, now)) }

        // Back on the first model in the same update: its six are still spent.
        assertTrue(budget.hasLoaded(places.first(), first, now))
        assertFalse(budget.take(places.first(), first, now + 1))
        assertFalse(budget.take(places.last(), first, now + 1))
        // The next update of the first model starts afresh.
        assertTrue(budget.take(places.last(), first, now + first.updateIntervalMillis))
    }
}
