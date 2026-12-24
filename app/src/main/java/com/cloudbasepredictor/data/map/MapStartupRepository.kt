package com.cloudbasepredictor.data.map

import com.cloudbasepredictor.data.preferences.UserPreferences
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import kotlinx.coroutines.flow.StateFlow

interface MapStartupRepository {
    val startWithFavorites: StateFlow<Boolean>

    fun setStartWithFavorites(startWithFavorites: Boolean)
}

@SingleIn(AppScope::class)
class SharedPrefsMapStartupRepository @Inject constructor(
    private val preferences: UserPreferences,
) : MapStartupRepository {
    override val startWithFavorites: StateFlow<Boolean> = preferences.startWithFavorites

    override fun setStartWithFavorites(startWithFavorites: Boolean) =
        preferences.setStartWithFavorites(startWithFavorites)
}
