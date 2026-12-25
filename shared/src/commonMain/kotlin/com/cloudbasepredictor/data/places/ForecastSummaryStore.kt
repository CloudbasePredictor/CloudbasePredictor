package com.cloudbasepredictor.data.places

import com.cloudbasepredictor.data.forecast.ForecastCacheStore
import com.cloudbasepredictor.data.forecast.ForecastSummaryRecord
import com.cloudbasepredictor.data.forecast.ModelRun
import com.cloudbasepredictor.data.forecast.isForecastOutdated
import com.cloudbasepredictor.data.forecast.nextExpectedRunMillis
import com.cloudbasepredictor.data.forecast.toSavedForecast
import com.cloudbasepredictor.data.remote.HourlyForecastData
import com.cloudbasepredictor.model.ForecastModel
import com.cloudbasepredictor.model.SavedPlace
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json

/** The forecast of one place as the list of places shows it: its days, and how old it is. */
data class PlaceForecastSummary(
    val fetchedAtMillis: Long,
    val resolvedModel: ForecastModel,
    /** When a newer forecast is due: a new model run, or the end of its first day at the place. */
    val expiresAtMillis: Long,
    val modelRun: ModelRun?,
    val summary: ForecastSummary,
) {
    /** True when a newer forecast is due at [nowMillis]; see [isForecastOutdated]. */
    fun isOutdated(nowMillis: Long): Boolean =
        isForecastOutdated(nowMillis, fetchedAtMillis, expiresAtMillis, modelRun, dayIndex = 0)
}

/** A forecast just downloaded or taken from memory, for [ForecastSummaryStore.summarize]. */
data class LoadedForecast(
    val hourlyData: HourlyForecastData,
    val resolvedModel: ForecastModel,
    val fetchedAtMillis: Long,
    val modelRun: ModelRun?,
)

/**
 * Keeps the summary of a saved forecast with it, so that the list of places reads only small records and the
 * hourly data is decoded once per download. A summary of an older calculation, or one made without the terrain
 * heights that are known now, is calculated again: the chart would draw it otherwise.
 */
class ForecastSummaryStore(
    private val store: ForecastCacheStore,
    private val json: Json,
    /** The terrain heights around a place that are known already; the thermic chart uses them. */
    private val terrainHeights: (latitude: Double, longitude: Double) -> List<Double>?,
) {
    /**
     * The saved forecast of each place of [places] that has one. [inMemory] can give a forecast that is decoded
     * already; it is used when it is the saved one.
     */
    suspend fun saved(
        places: List<SavedPlace>,
        model: ForecastModel,
        inMemory: (SavedPlace) -> LoadedForecast? = { null },
    ): Map<String, PlaceForecastSummary> {
        val records = store.readSummaries(places.map(SavedPlace::id).distinct(), model.apiName)
            .associateBy(ForecastSummaryRecord::placeId)
        return places.mapNotNull { place ->
            val record = records[place.id] ?: return@mapNotNull null
            savedSummary(place, model, record, inMemory)?.let { place.id to it }
        }.toMap()
    }

    /**
     * The summary of [forecast] of [place], with the terrain heights known now. With [keep] it is kept with the
     * saved forecast of the same download.
     */
    suspend fun summarize(
        place: SavedPlace,
        requestedModel: ForecastModel,
        forecast: LoadedForecast,
        keep: Boolean,
        nextExpectedUpdateMillis: Long = Long.MAX_VALUE,
    ): PlaceForecastSummary {
        val withTerrain = forecast.hourlyData.copy(terrainHeightsM = terrainHeights(place.latitude, place.longitude))
        val summary = withContext(Dispatchers.Default) { summarizeForecast(withTerrain) }
        if (keep) {
            store.writeSummary(
                placeId = place.id,
                requestedModelApiName = requestedModel.apiName,
                fetchedAtMillis = forecast.fetchedAtMillis,
                summaryJson = json.encodeToString(ForecastSummary.serializer(), summary),
            )
        }
        return forecast.toPlaceSummary(summary, nextExpectedUpdateMillis)
    }

    private suspend fun savedSummary(
        place: SavedPlace,
        model: ForecastModel,
        record: ForecastSummaryRecord,
        inMemory: (SavedPlace) -> LoadedForecast?,
    ): PlaceForecastSummary? {
        val resolvedModel = ForecastModel.fromApiName(record.resolvedModelApiName) ?: model
        val kept = record.summaryJson?.let(::decodeSummary)?.takeIf { it.isCurrentFor(place) }
        if (kept != null) {
            return LoadedForecastHeader(resolvedModel, record.fetchedAtMillis, record.modelRun)
                .toPlaceSummary(kept, record.nextExpectedUpdateMillis)
        }
        val forecast = inMemory(place)?.takeIf { it.fetchedAtMillis == record.fetchedAtMillis }
            ?: store.read(place.id, model.apiName)
                ?.takeIf { it.fetchedAtMillis == record.fetchedAtMillis }
                ?.toSavedForecast(json)
                ?.let { LoadedForecast(it.hourlyData, it.resolvedModel, it.fetchedAtMillis, it.modelRun) }
        return forecast?.let {
            summarize(place, model, it, keep = true, nextExpectedUpdateMillis = record.nextExpectedUpdateMillis)
        }
    }

    private fun ForecastSummary.isCurrentFor(place: SavedPlace): Boolean =
        version == PLACES_SUMMARY_VERSION && terrainKnown == (terrainHeights(place.latitude, place.longitude) != null)

    private fun decodeSummary(text: String): ForecastSummary? = try {
        json.decodeFromString(ForecastSummary.serializer(), text)
    } catch (_: SerializationException) {
        null
    } catch (_: IllegalArgumentException) {
        null
    }
}

private class LoadedForecastHeader(
    val resolvedModel: ForecastModel,
    val fetchedAtMillis: Long,
    val modelRun: ModelRun?,
) {
    fun toPlaceSummary(summary: ForecastSummary, nextExpectedUpdateMillis: Long) = PlaceForecastSummary(
        fetchedAtMillis = fetchedAtMillis,
        resolvedModel = resolvedModel,
        expiresAtMillis = minOf(
            nextExpectedUpdateMillis,
            nextExpectedRunMillis(fetchedAtMillis, resolvedModel, modelRun),
            summary.firstDayEndsAtMillis ?: Long.MAX_VALUE,
        ),
        modelRun = modelRun,
        summary = summary,
    )
}

private fun LoadedForecast.toPlaceSummary(summary: ForecastSummary, nextExpectedUpdateMillis: Long) =
    LoadedForecastHeader(resolvedModel, fetchedAtMillis, modelRun).toPlaceSummary(summary, nextExpectedUpdateMillis)

/**
 * The [PlacesOverviewSource] of saved forecasts: their summaries come from [summaries], a download from
 * [download], which saves it like the forecast screen does. A place loaded from the list asks for its terrain
 * heights too, as the screen would, so that its summary matches the chart.
 */
class SavedPlacesOverviewSource(
    private val summaries: ForecastSummaryStore,
    private val download: suspend (SavedPlace, ForecastModel) -> LoadedForecast,
    private val awaitTerrain: suspend (SavedPlace, fetchedAtMillis: Long) -> Unit = { _, _ -> },
    private val inMemory: (SavedPlace, ForecastModel) -> LoadedForecast? = { _, _ -> null },
    private val mayLoad: () -> Boolean = { true },
) : PlacesOverviewSource {
    override suspend fun saved(places: List<SavedPlace>, model: ForecastModel): Map<String, PlaceForecastSummary> =
        summaries.saved(places, model) { inMemory(it, model) }

    override suspend fun load(place: SavedPlace, model: ForecastModel): PlaceForecastSummary {
        val forecast = download(place, model)
        awaitTerrain(place, forecast.fetchedAtMillis)
        return summaries.summarize(place, model, forecast, keep = true)
    }

    override fun mayLoadByItself(): Boolean = mayLoad()
}
