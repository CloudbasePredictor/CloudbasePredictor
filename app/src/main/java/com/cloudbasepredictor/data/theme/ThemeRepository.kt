package com.cloudbasepredictor.data.theme

import com.cloudbasepredictor.data.preferences.UserPreferences
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import kotlinx.coroutines.flow.StateFlow

interface ThemeRepository {
    val preference: StateFlow<ThemePreference>
    fun setPreference(preference: ThemePreference)
}

@SingleIn(AppScope::class)
class SharedPrefsThemeRepository @Inject constructor(
    private val preferences: UserPreferences,
) : ThemeRepository {
    override val preference: StateFlow<ThemePreference> = preferences.themePreference

    override fun setPreference(preference: ThemePreference) = preferences.selectTheme(preference)
}
