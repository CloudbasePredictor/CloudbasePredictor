package com.cloudbasepredictor.ui.screens.forecast

import com.cloudbasepredictor.data.forecast.DEFAULT_TOP_ALTITUDE_KM
import com.cloudbasepredictor.data.forecast.ForecastChartViewportStore
import com.cloudbasepredictor.data.storage.InMemoryKeyValueStorage
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class StuveAltitudeZoomTest {
    private val store = ForecastChartViewportStore(InMemoryKeyValueStorage())

    private fun open() = StuveAltitudeZoom(store.readStuveTopAltitudeKm(), store::writeStuveTopAltitudeKm)

    @Test
    fun aZoomByHandIsSavedAndStartsTheNextSession() {
        val zoom = open()
        zoom.fit("Brauneck", 7f)
        zoom.zoomByHand(9f)
        assertEquals(9f, zoom.topAltitudeKmOf("Brauneck"))
        assertEquals(9f, zoom.topAltitudeKmOf("Algodonales"))

        assertEquals(9f, open().topAltitudeKmOf("Brauneck"))
        assertNull(store.readTopAltitudeKm())
    }

    @Test
    fun theFitIsNotSavedAndDoesNotStayForTheNextPlace() {
        val zoom = open()
        zoom.fit("Brauneck", 10f)
        assertEquals(10f, zoom.topAltitudeKm)
        assertEquals(DEFAULT_TOP_ALTITUDE_KM, zoom.topAltitudeKmOf("Algodonales"))
        assertNull(store.readStuveTopAltitudeKm())
    }

    @Test
    fun theFitOverAZoomByHandKeepsWhatIsSaved() {
        store.writeStuveTopAltitudeKm(3f)
        val zoom = open()
        zoom.fit("Brauneck", 7f)
        assertEquals(3f, zoom.topAltitudeKmOf("Algodonales"))
        assertEquals(3f, store.readStuveTopAltitudeKm())
    }
}
