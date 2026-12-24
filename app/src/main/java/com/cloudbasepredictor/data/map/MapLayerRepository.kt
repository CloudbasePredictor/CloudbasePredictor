package com.cloudbasepredictor.data.map

import com.cloudbasepredictor.data.preferences.UserPreferences
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import kotlinx.coroutines.flow.StateFlow

interface MapLayerRepository {
    val selectedLayer: StateFlow<MapLayerPreference>

    fun selectLayer(layer: MapLayerPreference)
}

@SingleIn(AppScope::class)
class SharedPrefsMapLayerRepository @Inject constructor(
    private val preferences: UserPreferences,
) : MapLayerRepository {
    override val selectedLayer: StateFlow<MapLayerPreference> = preferences.mapLayer

    override fun selectLayer(layer: MapLayerPreference) = preferences.selectMapLayer(layer)
}
