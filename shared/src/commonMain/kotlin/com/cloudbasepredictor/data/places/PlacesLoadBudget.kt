package com.cloudbasepredictor.data.places

import com.cloudbasepredictor.model.ForecastModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.getAndUpdate
import kotlinx.coroutines.flow.update

/**
 * The places that loaded by themselves in the current model update, and the wait of an answer 429, for the whole
 * app: one per process on Android and one per page in the browser, whichever forecast screen shows the list. A model
 * update is a window of [ForecastModel.updateIntervalMillis]; in one window at most [MAX_PLACES_LOADED_BY_THEMSELVES]
 * places load by themselves, each at most once. Safe from any thread.
 */
class PlacesLoadBudget {
    private val state = MutableStateFlow(Budget())

    /** True when [placeId] already loaded by itself in the model update of [nowMillis]. */
    fun hasLoaded(placeId: String, model: ForecastModel, nowMillis: Long): Boolean =
        placeId in state.value.inWindow(windowOf(model, nowMillis)).loaded

    /**
     * Counts a load of [placeId] by itself in the model update of [nowMillis]; false, and nothing counted, when the
     * place loaded already or the update has no load left.
     */
    fun take(placeId: String, model: ForecastModel, nowMillis: Long): Boolean {
        val window = windowOf(model, nowMillis)
        val before = state.getAndUpdate { budget ->
            val current = budget.inWindow(window)
            if (placeId in current.loaded || current.loaded.size >= MAX_PLACES_LOADED_BY_THEMSELVES) {
                current
            } else {
                current.copy(loaded = current.loaded + placeId)
            }
        }
        val current = before.inWindow(window)
        return placeId !in current.loaded && current.loaded.size < MAX_PLACES_LOADED_BY_THEMSELVES
    }

    /** Gives a load back that did not happen, such as one cancelled before its answer. */
    fun giveBack(placeId: String, model: ForecastModel, nowMillis: Long) {
        val window = windowOf(model, nowMillis)
        state.update { budget ->
            if (budget.window == window) budget.copy(loaded = budget.loaded - placeId) else budget
        }
    }

    /** True while the wait that the service asked for with an answer 429 lasts. */
    fun mustWait(nowMillis: Long): Boolean = nowMillis < state.value.rateLimitedUntilMillis

    /** Waits until [untilMillis]: no place loads before, neither by itself nor by a tap. */
    fun waitUntil(untilMillis: Long) {
        state.update { it.copy(rateLimitedUntilMillis = maxOf(it.rateLimitedUntilMillis, untilMillis)) }
    }

    private fun windowOf(model: ForecastModel, nowMillis: Long) =
        UpdateWindow(model, nowMillis.floorDiv(model.updateIntervalMillis))

    /** One model update of one model: the time between two runs, counted from the epoch. */
    private data class UpdateWindow(val model: ForecastModel, val index: Long)

    private data class Budget(
        val window: UpdateWindow? = null,
        val loaded: Set<String> = emptySet(),
        val rateLimitedUntilMillis: Long = Long.MIN_VALUE,
    ) {
        fun inWindow(now: UpdateWindow) = if (window == now) this else copy(window = now, loaded = emptySet())
    }
}
