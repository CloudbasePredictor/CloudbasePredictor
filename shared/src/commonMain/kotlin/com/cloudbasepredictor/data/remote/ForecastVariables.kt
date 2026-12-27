package com.cloudbasepredictor.data.remote

import com.cloudbasepredictor.model.ForecastModel

/**
 * What a forecast request of [model] asks for: what the charts read and the model delivers. The service counts every
 * ten variables as a call, also the ones it answers with nothing but nulls.
 */
internal fun forecastVariables(model: ForecastModel): ForecastVariables {
    val missing = MISSING_VALUES[model]
    return ForecastVariables(
        hourly = SURFACE_VARIABLES - missing?.surface.orEmpty() +
            levelVariables(STANDARD_PRESSURE_LEVELS - missing?.levelsHpa.orEmpty()),
        daily = DAILY_VARIABLES,
        core = CORE_SURFACE_VARIABLES + levelVariables(CORE_LEVELS_HPA - missing?.levelsHpa.orEmpty()),
    )
}

/** The [hourly] and [daily] names of a request; [core] is what is left to ask for after a rejected name. */
internal class ForecastVariables(
    val hourly: List<String>,
    val daily: List<String>,
    private val core: List<String>?,
) {
    val isReduced: Boolean get() = core == null

    /** The requested variables that the error text of the service mentions. */
    fun namesIn(reason: String?): Set<String> {
        val words = reason.orEmpty().split(NOT_A_VARIABLE_NAME).toSet()
        return (hourly + daily).filterTo(mutableSetOf()) { it in words }
    }

    /** The hourly variables the charts cannot do without; missing levels are interpolated like any other gap. */
    fun reducedWithout(rejected: Set<String>) = ForecastVariables(
        hourly = core.orEmpty() - rejected,
        daily = daily - rejected,
        core = null,
    )
}

private val NOT_A_VARIABLE_NAME = Regex("[^A-Za-z0-9_]+")

/** Humidity on the levels follows from the dew point, and no chart shows the cloud cover on them. */
private val LEVEL_VARIABLES = listOf("temperature", "dew_point", "wind_speed", "wind_direction", "geopotential_height")

private fun levelVariables(levelsHpa: List<Int>): List<String> =
    LEVEL_VARIABLES.flatMap { variable -> levelsHpa.map { "${variable}_${it}hPa" } }

private val CORE_LEVELS_HPA = listOf(1000, 925, 850, 700, 600, 500, 400, 300)

private val CORE_SURFACE_VARIABLES = listOf(
    "temperature_2m", "dew_point_2m", "wind_speed_10m", "wind_direction_10m", "surface_pressure",
    "cloud_cover_low", "cloud_cover_mid", "cloud_cover_high", "precipitation", "shortwave_radiation",
)

private val SURFACE_VARIABLES = CORE_SURFACE_VARIABLES + listOf(
    "precipitation_probability", "wind_gusts_10m", "cape", "lifted_index", "convective_inhibition",
    "boundary_layer_height", "freezing_level_height", "sunshine_duration", "is_day",
)

private val DAILY_VARIABLES = listOf("temperature_2m_max", "temperature_2m_min", "weather_code")

private class MissingValues(val levelsHpa: Set<Int>, val surface: Set<String>)

private val ICON_MISSING_VALUES = MissingValues(
    levelsHpa = setOf(875, 750, 650, 550, 450, 350),
    surface = setOf("lifted_index", "boundary_layer_height"),
)

private val METEOFRANCE_MISSING_VALUES = MissingValues(
    levelsHpa = setOf(975, 875),
    surface = setOf(
        "precipitation_probability", "lifted_index", "convective_inhibition", "boundary_layer_height",
        "freezing_level_height",
    ),
)

/**
 * What a model never delivers, at any place and hour; checked on 2026-12-26. ICON Seamless has the convective
 * inhibition only where ICON D2 or ICON EU gives it, so it stays in the request.
 * `MissingForecastValuesLiveBackendTest` tells when a model delivers more.
 */
private val MISSING_VALUES = mapOf(
    ForecastModel.ICON_SEAMLESS to ICON_MISSING_VALUES,
    ForecastModel.ICON_D2 to ICON_MISSING_VALUES,
    ForecastModel.ICON_EU to ICON_MISSING_VALUES,
    ForecastModel.ICON_GLOBAL to MissingValues(
        levelsHpa = ICON_MISSING_VALUES.levelsHpa,
        surface = ICON_MISSING_VALUES.surface + "convective_inhibition",
    ),
    ForecastModel.METEOFRANCE_AROME to METEOFRANCE_MISSING_VALUES,
    ForecastModel.METEOFRANCE_ARPEGE to METEOFRANCE_MISSING_VALUES,
    ForecastModel.ECMWF_IFS to MissingValues(
        levelsHpa = setOf(975, 950, 900, 875, 800, 750, 650, 550, 450, 350),
        surface = setOf("lifted_index", "convective_inhibition", "boundary_layer_height", "freezing_level_height"),
    ),
)
