package com.cloudbasepredictor.data.forecast

import com.cloudbasepredictor.model.ForecastModel
import com.cloudbasepredictor.model.ForecastSnapshot
import com.cloudbasepredictor.model.SavedPlace
import com.cloudbasepredictor.model.forecastHorizonDays
import kotlin.time.TimeSource

/**
 * The [ForecastLoadController] for the forecast of [place] with [model]: all days of the model in one request
 * through [repository], the saved forecast while a download is slow or after it failed, and the copy still in
 * memory from the start. [accept] throws for a loaded forecast that the screen cannot show.
 *
 * Create it and call it on one thread, see [ForecastLoadController].
 */
@Suppress("LongParameterList")
fun forecastLoadController(
    repository: ForecastRepository,
    place: SavedPlace,
    model: ForecastModel,
    nowMillis: () -> Long,
    timeSource: TimeSource = TimeSource.Monotonic,
    accept: (ForecastSnapshot) -> Unit = {},
): ForecastLoadController<ForecastSnapshot> {
    val initial = repository.peek(place, model)
    // The fetch time of the last forecast the controller got; see [newerInMemory].
    var deliveredAtMillis = initial?.updatedAtUtcMillis ?: Long.MIN_VALUE
    return ForecastLoadController(
        fetch = { forceRefresh ->
            val inMemory = if (forceRefresh) {
                newerInMemory(repository, place, model, nowMillis(), deliveredAtMillis)
            } else {
                null
            }
            val snapshot = inMemory
                ?: repository.loadForecast(place, forceRefresh, model, forecastDays = model.forecastHorizonDays)
            // Before the check: a rejected forecast must not be taken from memory again.
            deliveredAtMillis = snapshot.updatedAtUtcMillis
            snapshot.also(accept)
        },
        refreshAtMillis = { snapshot, now -> snapshot.refreshAtMillis(model, now) },
        nowMillis = nowMillis,
        readSaved = { repository.savedForecast(place, model) },
        timeSource = timeSource,
        initial = initial,
    )
}

/**
 * A current forecast that a load cancelled after its commit left in memory, for example when the
 * screen was hidden: a forced refresh takes it instead of downloading the same forecast again.
 */
private fun newerInMemory(
    repository: ForecastRepository,
    place: SavedPlace,
    model: ForecastModel,
    now: Long,
    deliveredAtMillis: Long,
): ForecastSnapshot? = repository.peek(place, model)
    ?.takeIf { it.updatedAtUtcMillis > deliveredAtMillis && now < it.refreshAtMillis(model, now) }
