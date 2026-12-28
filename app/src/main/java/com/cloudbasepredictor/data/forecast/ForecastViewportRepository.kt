package com.cloudbasepredictor.data.forecast

import com.cloudbasepredictor.data.storage.KeyValueStorage
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

interface ForecastViewportRepository {
    val visibleTopAltitudeKm: StateFlow<Float>
    fun setVisibleTopAltitudeKm(value: Float)

    /** The last zoom by hand in the Stüve diagram, which has its own, or null. */
    fun readStuveTopAltitudeKm(): Float?
    fun saveStuveTopAltitudeKm(value: Float)
}

@SingleIn(AppScope::class)
class SharedPrefsForecastViewportRepository @Inject constructor(
    storage: KeyValueStorage,
) : ForecastViewportRepository {
    private val store = ForecastChartViewportStore(storage)
    private val mutableAltitude = MutableStateFlow(store.readTopAltitudeKm() ?: DEFAULT_TOP_ALTITUDE_KM)

    override val visibleTopAltitudeKm: StateFlow<Float> = mutableAltitude.asStateFlow()

    override fun setVisibleTopAltitudeKm(value: Float) {
        // A value that is not a height stands for the default height.
        val height = if (value.isFinite()) {
            value.coerceIn(MIN_TOP_ALTITUDE_KM, MAX_TOP_ALTITUDE_KM)
        } else {
            DEFAULT_TOP_ALTITUDE_KM
        }
        mutableAltitude.value = height
        store.writeTopAltitudeKm(height)
    }

    override fun readStuveTopAltitudeKm(): Float? = store.readStuveTopAltitudeKm()

    override fun saveStuveTopAltitudeKm(value: Float) = store.writeStuveTopAltitudeKm(value)
}
