package com.cloudbasepredictor.data.forecast

import com.cloudbasepredictor.data.preferences.UserPreferencesBackup
import com.cloudbasepredictor.data.preferences.restoreOrBackUp
import com.cloudbasepredictor.data.storage.KeyValueStorage

const val DEFAULT_TOP_ALTITUDE_KM = 4.5f
const val MIN_TOP_ALTITUDE_KM = 1.5f
const val MAX_TOP_ALTITUDE_KM = 12.5f

fun clampTopAltitudeKm(value: Float): Float? =
    value.takeIf(Float::isFinite)?.coerceIn(MIN_TOP_ALTITUDE_KM, MAX_TOP_ALTITUDE_KM)

/**
 * Keeps the top altitude of the forecast charts between starts, on Android and in the browser. Heights
 * are kept within the range that the zoom gestures reach, [MIN_TOP_ALTITUDE_KM] to [MAX_TOP_ALTITUDE_KM];
 * a stored height outside it is brought into it.
 */
class ForecastChartViewportStore(
    private val storage: KeyValueStorage,
    private val backup: UserPreferencesBackup? = null,
) {
    init {
        if (backup != null) {
            backup.restoreOrBackUp(
                readTopAltitudeKm(),
                UserPreferencesBackup::readTopAltitudeKm,
                UserPreferencesBackup::saveTopAltitudeKm,
            ) { storage.putFloat(TOP_ALTITUDE_KEY, it) }
            backup.restoreOrBackUp(
                readStuveTopAltitudeKm(),
                UserPreferencesBackup::readStuveTopAltitudeKm,
                UserPreferencesBackup::saveStuveTopAltitudeKm,
            ) { storage.putFloat(STUVE_TOP_ALTITUDE_KEY, it) }
        }
    }

    /** The stored top altitude in km, brought into the range, or `null` when no height is stored. */
    fun readTopAltitudeKm(): Float? {
        val stored = storage.getFloat(TOP_ALTITUDE_KEY)
            // The browser kept the height under another key, first as a string and then as a float.
            ?: storage.getFloat(LEGACY_WEB_TOP_ALTITUDE_KEY)
            ?: storage.getString(LEGACY_WEB_TOP_ALTITUDE_KEY)?.toFloatOrNull()
        return stored?.let(::clampTopAltitudeKm)
    }

    /** Stores [value] brought into the range; a value that is not a height is ignored. */
    fun writeTopAltitudeKm(value: Float) {
        val height = clampTopAltitudeKm(value) ?: return
        storage.putFloat(TOP_ALTITUDE_KEY, height)
        if (storage.contains(LEGACY_WEB_TOP_ALTITUDE_KEY)) storage.remove(LEGACY_WEB_TOP_ALTITUDE_KEY)
        backup?.saveTopAltitudeKm(height)
    }

    /** The last zoom by hand in the Stüve diagram, km above sea level, or `null`; the other charts do not use it. */
    fun readStuveTopAltitudeKm(): Float? = storage.getFloat(STUVE_TOP_ALTITUDE_KEY)
        ?.let(::clampTopAltitudeKm)

    fun writeStuveTopAltitudeKm(value: Float) {
        val height = clampTopAltitudeKm(value) ?: return
        storage.putFloat(STUVE_TOP_ALTITUDE_KEY, height)
        backup?.saveStuveTopAltitudeKm(height)
    }

    private companion object {
        const val STUVE_TOP_ALTITUDE_KEY = "forecast_stuve_top_altitude_km"
        const val TOP_ALTITUDE_KEY = "forecast_visible_top_altitude_km"
        const val LEGACY_WEB_TOP_ALTITUDE_KEY = "chart_top_altitude_km"
    }
}
