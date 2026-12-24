package com.cloudbasepredictor.data.launch

import com.cloudbasepredictor.data.preferences.UserPreferences
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import kotlinx.coroutines.flow.StateFlow

interface LaunchSiteDisplayRepository {
    val showLaunchSites: StateFlow<Boolean>

    fun setShowLaunchSites(showLaunchSites: Boolean)
}

@SingleIn(AppScope::class)
class SharedPrefsLaunchSiteDisplayRepository @Inject constructor(
    private val preferences: UserPreferences,
) : LaunchSiteDisplayRepository {
    override val showLaunchSites: StateFlow<Boolean> = preferences.showLaunchSites

    override fun setShowLaunchSites(showLaunchSites: Boolean) = preferences.setShowLaunchSites(showLaunchSites)
}
