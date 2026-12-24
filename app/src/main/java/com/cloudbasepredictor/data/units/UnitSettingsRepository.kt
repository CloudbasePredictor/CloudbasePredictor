package com.cloudbasepredictor.data.units

import com.cloudbasepredictor.data.preferences.UserPreferences
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import kotlinx.coroutines.flow.StateFlow

interface UnitSettingsRepository {
    val unitPreset: StateFlow<UnitPreset>
    val displayUnits: StateFlow<DisplayUnits>

    fun setUnitPreset(unitPreset: UnitPreset)
}

@SingleIn(AppScope::class)
class SharedPrefsUnitSettingsRepository @Inject constructor(
    private val preferences: UserPreferences,
) : UnitSettingsRepository {
    override val unitPreset: StateFlow<UnitPreset> = preferences.unitPreset
    override val displayUnits: StateFlow<DisplayUnits> = preferences.displayUnits

    override fun setUnitPreset(unitPreset: UnitPreset) = preferences.selectUnitPreset(unitPreset)
}
