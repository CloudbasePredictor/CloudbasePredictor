package com.cloudbasepredictor.data.datasource

/** Where the forecasts come from; anything but [REAL] is made up and never saved. */
enum class DataSourcePreference {
    REAL,
    SIMULATED,
    FAKE,
}
