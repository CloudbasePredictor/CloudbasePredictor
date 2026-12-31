package com.cloudbasepredictor.data.forecast

import com.cloudbasepredictor.data.preferences.FakeUserPreferencesBackup
import com.cloudbasepredictor.data.storage.InMemoryKeyValueStorage
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull

class ForecastChartViewportStoreTest {
    @Test
    fun readReturnsNullWhenNothingIsStored() {
        assertNull(ForecastChartViewportStore(InMemoryKeyValueStorage()).readTopAltitudeKm())
    }

    @Test
    fun topAltitudeRoundTripsUnderTheAndroidKey() {
        val storage = InMemoryKeyValueStorage()
        ForecastChartViewportStore(storage).writeTopAltitudeKm(2.5f)

        assertEquals(2.5f, ForecastChartViewportStore(storage).readTopAltitudeKm())
        assertEquals(2.5f, storage.getFloat("forecast_visible_top_altitude_km"))
    }

    @Test
    fun heightSavedByTheReleasedAndroidAppIsRead() {
        val storage = InMemoryKeyValueStorage().apply { putFloat("forecast_visible_top_altitude_km", 6.2f) }

        assertEquals(6.2f, ForecastChartViewportStore(storage).readTopAltitudeKm())
    }

    @Test
    fun heightSavedByTheReleasedWebAppIsReadAndMovedToTheSharedKey() {
        val storage = InMemoryKeyValueStorage().apply { putFloat("chart_top_altitude_km", 7f) }
        val store = ForecastChartViewportStore(storage)

        assertEquals(7f, store.readTopAltitudeKm())

        store.writeTopAltitudeKm(5f)
        assertEquals(5f, storage.getFloat("forecast_visible_top_altitude_km"))
        assertFalse(storage.contains("chart_top_altitude_km"))
        assertEquals(5f, store.readTopAltitudeKm())
    }

    @Test
    fun heightSavedAsAStringByAnOlderWebAppIsRead() {
        val storage = InMemoryKeyValueStorage().apply { putString("chart_top_altitude_km", "4.5") }

        assertEquals(4.5f, ForecastChartViewportStore(storage).readTopAltitudeKm())
    }

    @Test
    fun storedHeightsOutsideTheRangeAreBroughtIntoIt() {
        val high = InMemoryKeyValueStorage().apply { putFloat("forecast_visible_top_altitude_km", 20f) }
        val low = InMemoryKeyValueStorage().apply { putFloat("chart_top_altitude_km", 0.5f) }
        val legacyHigh = InMemoryKeyValueStorage().apply { putString("chart_top_altitude_km", "25") }

        assertEquals(MAX_TOP_ALTITUDE_KM, ForecastChartViewportStore(high).readTopAltitudeKm())
        assertEquals(MIN_TOP_ALTITUDE_KM, ForecastChartViewportStore(low).readTopAltitudeKm())
        assertEquals(MAX_TOP_ALTITUDE_KM, ForecastChartViewportStore(legacyHigh).readTopAltitudeKm())
    }

    @Test
    fun writtenHeightsAreBroughtIntoTheRange() {
        val storage = InMemoryKeyValueStorage()
        val store = ForecastChartViewportStore(storage)

        store.writeTopAltitudeKm(1000f)
        assertEquals(MAX_TOP_ALTITUDE_KM, store.readTopAltitudeKm())

        store.writeTopAltitudeKm(0f)
        assertEquals(MIN_TOP_ALTITUDE_KM, store.readTopAltitudeKm())
    }

    @Test
    fun valuesThatAreNotHeightsAreIgnored() {
        val storage = InMemoryKeyValueStorage().apply {
            putFloat("forecast_visible_top_altitude_km", Float.NaN)
            putString("chart_top_altitude_km", "high")
        }
        val store = ForecastChartViewportStore(storage)

        assertNull(store.readTopAltitudeKm())
        store.writeTopAltitudeKm(Float.POSITIVE_INFINITY)
        assertNull(store.readTopAltitudeKm())
    }

    @Test
    fun chartHeightsRoundTripThroughTheBackupIntoEmptyStorage() {
        val backup = FakeUserPreferencesBackup()
        ForecastChartViewportStore(InMemoryKeyValueStorage(), backup).apply {
            writeTopAltitudeKm(3f)
            writeStuveTopAltitudeKm(8f)
            writeStuveTopAltitudeKm(Float.NaN)
        }

        val restoredStorage = InMemoryKeyValueStorage()
        ForecastChartViewportStore(restoredStorage, backup)
        val restored = ForecastChartViewportStore(restoredStorage)

        assertEquals(3f, restored.readTopAltitudeKm())
        assertEquals(8f, restored.readStuveTopAltitudeKm())
    }

    @Test
    fun startupBacksUpBothExistingHeightsWhenMissingFromTheBackup() {
        val storage = InMemoryKeyValueStorage().apply {
            putFloat("forecast_visible_top_altitude_km", 6f)
            putFloat("forecast_stuve_top_altitude_km", 20f)
        }
        val backup = FakeUserPreferencesBackup()

        ForecastChartViewportStore(storage, backup)

        assertEquals(6f, backup.topAltitudeKm)
        assertEquals(MAX_TOP_ALTITUDE_KM, backup.stuveTopAltitudeKm)
    }

    @Test
    fun startupKeepsBothLocalHeightsWhenTheBackupAlreadyHasThem() {
        val storage = InMemoryKeyValueStorage().apply {
            putFloat("forecast_visible_top_altitude_km", 6f)
            putFloat("forecast_stuve_top_altitude_km", 9f)
        }
        val backup = FakeUserPreferencesBackup().apply {
            topAltitudeKm = 3f
            stuveTopAltitudeKm = 7f
        }

        val charts = ForecastChartViewportStore(storage, backup)

        assertEquals(6f, charts.readTopAltitudeKm())
        assertEquals(9f, charts.readStuveTopAltitudeKm())
        assertEquals(3f, backup.topAltitudeKm)
        assertEquals(7f, backup.stuveTopAltitudeKm)
    }
}
