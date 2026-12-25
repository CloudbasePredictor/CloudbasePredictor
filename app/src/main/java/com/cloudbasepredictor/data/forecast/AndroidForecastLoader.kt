package com.cloudbasepredictor.data.forecast

import com.cloudbasepredictor.data.time.AppClock
import com.cloudbasepredictor.model.ForecastModel
import com.cloudbasepredictor.model.ForecastSnapshot
import com.cloudbasepredictor.model.SavedPlace
import com.cloudbasepredictor.model.forecastHorizonDays
import kotlinx.coroutines.CancellationException
import timber.log.Timber

/**
 * The shared [ForecastLoadController] for the forecast of [place] with [model] on Android: all days of
 * the model in one request through [repository] (memory, Room, network), the saved forecast while a
 * download is slow or after it failed, and the copy still in memory from the start.
 *
 * The controller is not thread-safe: create it and call it on the main thread only, as the view model
 * does; the repository moves its own work to the IO dispatcher.
 */
internal fun androidForecastLoadController(
    repository: ForecastRepository,
    clock: AppClock,
    place: SavedPlace,
    model: ForecastModel,
): ForecastLoadController<ForecastSnapshot> {
    val initial = repository.peek(place, model)
    // The fetch time of the last forecast the controller got; see [newerInMemory].
    var deliveredAtMillis = initial?.updatedAtUtcMillis ?: Long.MIN_VALUE
    return ForecastLoadController(
        fetch = { forceRefresh ->
            val inMemory = if (forceRefresh) newerInMemory(repository, place, model, clock, deliveredAtMillis) else null
            val snapshot = inMemory ?: loadLogged(repository, place, model, forceRefresh)
            snapshot.also { deliveredAtMillis = it.updatedAtUtcMillis }
        },
        refreshAtMillis = { snapshot, nowMillis -> snapshot.refreshAtMillis(model, nowMillis) },
        nowMillis = clock::nowMillis,
        readSaved = { repository.savedForecast(place, model) },
        timeSource = clock.timeSource,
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
    clock: AppClock,
    deliveredAtMillis: Long,
): ForecastSnapshot? {
    val now = clock.nowMillis()
    return repository.peek(place, model)
        ?.takeIf { it.updatedAtUtcMillis > deliveredAtMillis && now < it.refreshAtMillis(model, now) }
        ?.also { Timber.i("Forecast taken from memory: model=%s", model.apiName) }
}

// Every failure is only logged and thrown again.
@Suppress("TooGenericExceptionCaught")
private suspend fun loadLogged(
    repository: ForecastRepository,
    place: SavedPlace,
    model: ForecastModel,
    forceRefresh: Boolean,
): ForecastSnapshot {
    val days = model.forecastHorizonDays
    Timber.i("Loading forecast: model=%s days=%d forceRefresh=%b", model.apiName, days, forceRefresh)
    return try {
        repository.loadForecast(place = place, forceRefresh = forceRefresh, model = model, forecastDays = days)
            .also { Timber.i("Forecast load finished: model=%s days=%d", model.apiName, it.forecastDays) }
    } catch (exception: CancellationException) {
        Timber.i("Forecast load cancelled: model=%s", model.apiName)
        throw exception
    } catch (exception: Exception) {
        Timber.e(exception, "Forecast load failed: model=%s days=%d forceRefresh=%b", model.apiName, days, forceRefresh)
        throw exception
    }
}
