package com.cloudbasepredictor.data.place

import com.cloudbasepredictor.model.PlaceLocation
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * The last position of the device that the map has seen, for the distances in the sheets. It stays in
 * memory only: without the map and the location permission it is unknown.
 */
@SingleIn(AppScope::class)
class DeviceLocationState @Inject constructor() {
    private val state = MutableStateFlow<PlaceLocation?>(null)

    val location: StateFlow<PlaceLocation?> = state.asStateFlow()

    fun update(location: PlaceLocation?) {
        state.value = location
    }
}
