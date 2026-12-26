package com.cloudbasepredictor.data.places

import com.cloudbasepredictor.model.ForecastModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.getAndUpdate
import kotlinx.coroutines.flow.update

/**
 * The places that loaded by themselves in the current update of each model, for the whole app: one per process on
 * Android and one per page in the browser, whichever forecast screen shows the list. A model update is a window of
 * [ForecastModel.updateIntervalMillis]; in one window of one model at most [MAX_PLACES_LOADED_BY_THEMSELVES] places
 * load by themselves, each at most once, also when the list switches to another model and back. Safe from any thread.
 */
class PlacesLoadBudget {
    private val state = MutableStateFlow(Budget())

    /** True when [placeId] already loaded by itself in the update of [model] at [nowMillis]. */
    fun hasLoaded(placeId: String, model: ForecastModel, nowMillis: Long): Boolean =
        placeId in state.value.loadedIn(windowOf(model, nowMillis))

    /**
     * Counts a load of [placeId] by itself in the update of [model] at [nowMillis]; false, and nothing counted, when
     * the place loaded already or the update has no load left.
     */
    fun take(placeId: String, model: ForecastModel, nowMillis: Long): Boolean {
        val window = windowOf(model, nowMillis)
        fun mayTake(loaded: Set<String>) = placeId !in loaded && loaded.size < MAX_PLACES_LOADED_BY_THEMSELVES
        val before = state.getAndUpdate { budget ->
            val loaded = budget.loadedIn(window)
            if (mayTake(loaded)) budget.withLoaded(window, loaded + placeId) else budget
        }
        return mayTake(before.loadedIn(window))
    }

    /** Gives a load back that did not happen, such as one refused or cancelled before its answer. */
    fun giveBack(placeId: String, model: ForecastModel, nowMillis: Long) {
        val window = windowOf(model, nowMillis)
        state.update { budget -> budget.withLoaded(window, budget.loadedIn(window) - placeId) }
    }

    private fun windowOf(model: ForecastModel, nowMillis: Long) =
        UpdateWindow(model, nowMillis.floorDiv(model.updateIntervalMillis))

    /** One model update of one model: the time between two runs, counted from the epoch. */
    private data class UpdateWindow(val model: ForecastModel, val index: Long)

    /** The places loaded in the current window of each model: at most one entry per model. */
    private data class Loaded(val index: Long, val places: Set<String>)

    private data class Budget(val byModel: Map<ForecastModel, Loaded> = emptyMap()) {
        fun loadedIn(window: UpdateWindow): Set<String> =
            byModel[window.model]?.takeIf { it.index == window.index }?.places.orEmpty()

        fun withLoaded(window: UpdateWindow, places: Set<String>) =
            copy(byModel = byModel + (window.model to Loaded(window.index, places)))
    }
}
