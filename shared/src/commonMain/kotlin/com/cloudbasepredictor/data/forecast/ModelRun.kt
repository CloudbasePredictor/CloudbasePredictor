package com.cloudbasepredictor.data.forecast

import com.cloudbasepredictor.model.ForecastModel

/**
 * The model whose run is taken for a forecast: the finest one that feeds today and tomorrow at the
 * place. [metaPath] names its metadata file at Open-Meteo, which differs from the forecast model
 * names; the DWD paths answer with a redirect.
 */
enum class KeyModel(val metaPath: String, val displayName: String) {
    ICON_D2("dwd_icon_d2", "ICON D2"),
    ICON_EU("dwd_icon_eu", "ICON EU"),
    ICON_GLOBAL("dwd_icon", "ICON Global"),
    ECMWF_IFS("ecmwf_ifs025", "ECMWF IFS"),
    GFS("ncep_gfs025", "GFS"),
    AROME_HD("meteofrance_arome_france_hd", "AROME HD"),
    ARPEGE_EUROPE("meteofrance_arpege_europe", "ARPEGE EU"),
    ;

    companion object {
        fun fromMetaPath(metaPath: String): KeyModel? = entries.firstOrNull { it.metaPath == metaPath }
    }
}

/** The latest run of [keyModel] as Open-Meteo reported it. */
data class ModelRun(
    val keyModel: KeyModel,
    /** The time the run starts from (UTC millis). */
    val initialisedAtMillis: Long,
    /** When the run was available at Open-Meteo. */
    val availableAtMillis: Long,
    val updateIntervalMillis: Long,
) {
    /**
     * When the next run should be available: one interval after this one, as late as this one
     * came, and [MODEL_RUN_MARGIN_MILLIS] more. A run that is late already is waited for another
     * margin after [fetchedAtMillis], so a fresh download is never outdated at once.
     */
    fun nextRunExpectedAtMillis(fetchedAtMillis: Long): Long = maxOf(
        initialisedAtMillis + updateIntervalMillis + (availableAtMillis - initialisedAtMillis).coerceAtLeast(0) +
            MODEL_RUN_MARGIN_MILLIS,
        fetchedAtMillis + MODEL_RUN_MARGIN_MILLIS,
    )

    /** From when this run is too old for the days after tomorrow. */
    val laterDaysOutdatedAtMillis: Long get() = initialisedAtMillis + LATER_DAYS_MAX_RUN_AGE_MILLIS

    /**
     * True when a download at [fetchedAtMillis] fits this run: not before the run was available and
     * not later than one missed run after it. Otherwise the device clock is off, or the model has
     * stalled, and the run cannot tell when the forecast is outdated: the download time does.
     */
    fun fitsDownloadAt(fetchedAtMillis: Long): Boolean {
        val delay = (availableAtMillis - initialisedAtMillis).coerceAtLeast(0)
        val latest = initialisedAtMillis + 2 * updateIntervalMillis + delay + MODEL_RUN_MARGIN_MILLIS
        return fetchedAtMillis in (availableAtMillis - RUN_CLOCK_TOLERANCE_MILLIS)..latest
    }
}

/** The run when it can tell how old a download at [fetchedAtMillis] is, see [ModelRun.fitsDownloadAt]. */
fun ModelRun?.usableFor(fetchedAtMillis: Long): ModelRun? = this?.takeIf { it.fitsDownloadAt(fetchedAtMillis) }

/**
 * The model whose run stands for [model] at the place. Blends take their finest member there, from
 * rough boxes around the regional domains; best match elsewhere takes the ICON Global run as an
 * estimate, and GFS Seamless the GFS run, which carries the pressure levels.
 */
fun keyModelFor(model: ForecastModel, latitude: Double, longitude: Double): KeyModel = when (model) {
    // As Open-Meteo picks: Central Europe without France first, then France and Western Europe.
    ForecastModel.BEST_MATCH -> when {
        CENTRAL_EUROPE_BOXES.any { it.contains(latitude, longitude) } -> KeyModel.ICON_D2
        FRANCE_BOX.contains(latitude, longitude) -> KeyModel.AROME_HD
        else -> iconKeyModelAt(latitude, longitude)
    }
    ForecastModel.ICON_SEAMLESS -> iconKeyModelAt(latitude, longitude)
    ForecastModel.ECMWF_IFS -> KeyModel.ECMWF_IFS
    ForecastModel.GFS_SEAMLESS -> KeyModel.GFS
    ForecastModel.METEOFRANCE_AROME -> KeyModel.AROME_HD
    ForecastModel.METEOFRANCE_ARPEGE -> KeyModel.ARPEGE_EUROPE
    ForecastModel.ICON_D2 -> KeyModel.ICON_D2
    ForecastModel.ICON_EU -> KeyModel.ICON_EU
    ForecastModel.ICON_GLOBAL -> KeyModel.ICON_GLOBAL
}

/** The run's model in brackets after the run time when it is not the shown model itself, else null. */
fun ModelRun.componentNameFor(shownModel: ForecastModel): String? =
    keyModel.displayName.takeIf { it != shownModel.displayName }

private fun iconKeyModelAt(latitude: Double, longitude: Double): KeyModel = when {
    ICON_D2_BOX.contains(latitude, longitude) -> KeyModel.ICON_D2
    ICON_EU_BOX.contains(latitude, longitude) -> KeyModel.ICON_EU
    else -> KeyModel.ICON_GLOBAL
}

private class LatLonBox(val south: Double, val north: Double, val west: Double, val east: Double) {
    fun contains(latitude: Double, longitude: Double): Boolean =
        latitude in south..north && longitude in west..east
}

/** The regular grid DWD publishes for ICON-D2: 43.18–58.08 N, 3.94 W–20.34 E. */
private val ICON_D2_BOX = LatLonBox(south = 43.18, north = 58.08, west = -3.94, east = 20.34)

/** The regular grid DWD publishes for ICON-EU: 29.5–70.5 N, 23.5 W–62.5 E. */
private val ICON_EU_BOX = LatLonBox(south = 29.5, north = 70.5, west = -23.5, east = 62.5)

/**
 * Central Europe without France, roughly, where best match takes ICON D2: the Alps and east of
 * them from 7 E, and Benelux with the Rhineland north of France.
 */
private val CENTRAL_EUROPE_BOXES = listOf(
    LatLonBox(south = 45.8, north = 55.1, west = 7.0, east = 17.2),
    LatLonBox(south = 49.4, north = 55.1, west = 2.5, east = 7.0),
)

/** France and Corsica, roughly; best match takes AROME HD there outside [CENTRAL_EUROPE_BOXES]. */
private val FRANCE_BOX = LatLonBox(south = 41.3, north = 51.1, west = -5.2, east = 9.6)

/** A device clock this much behind still counts a download after the run as fitting. */
private const val RUN_CLOCK_TOLERANCE_MILLIS = 30L * 60L * 1000L

/** Time added to the expected next run, so a run that comes a little later is not missed. */
const val MODEL_RUN_MARGIN_MILLIS = 30L * 60L * 1000L

/** Days after tomorrow are outdated only when the run is older than this. */
const val LATER_DAYS_MAX_RUN_AGE_MILLIS = 24L * 60L * 60L * 1000L

/** The first day, counted from today, that the loose rule of [LATER_DAYS_MAX_RUN_AGE_MILLIS] covers. */
const val FIRST_LATER_DAY_INDEX = 2
