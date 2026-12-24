package com.cloudbasepredictor.testing

import android.content.SharedPreferences
import com.cloudbasepredictor.data.forecast.ForecastChartViewportStore
import com.cloudbasepredictor.data.preferences.UserPreferences
import com.cloudbasepredictor.data.preferences.UserPreferencesBackup
import com.cloudbasepredictor.data.storage.SharedPreferencesKeyValueStorage

/** The [UserPreferences] of the app on [prefs], the `cloudbase_prefs` file in production. */
fun userPreferences(prefs: SharedPreferences, backup: UserPreferencesBackup? = null): UserPreferences =
    UserPreferences(SharedPreferencesKeyValueStorage(prefs), backup)

fun forecastChartViewportStore(prefs: SharedPreferences): ForecastChartViewportStore =
    ForecastChartViewportStore(SharedPreferencesKeyValueStorage(prefs))
