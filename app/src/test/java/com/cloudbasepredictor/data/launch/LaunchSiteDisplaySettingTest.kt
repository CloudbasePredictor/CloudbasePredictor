package com.cloudbasepredictor.data.launch

import com.cloudbasepredictor.testing.FakeSharedPreferences
import com.cloudbasepredictor.testing.userPreferences
import org.junit.Assert.assertEquals
import org.junit.Test

class LaunchSiteDisplaySettingTest {
    @Test
    fun defaultShowsLaunchSites() {
        val preferences = userPreferences(FakeSharedPreferences())

        assertEquals(true, preferences.showLaunchSites.value)
    }

    @Test
    fun setShowLaunchSites_persistsToPreferences() {
        val prefs = FakeSharedPreferences()
        val preferences = userPreferences(prefs)

        preferences.setShowLaunchSites(false)

        assertEquals(false, preferences.showLaunchSites.value)
        assertEquals(false, prefs.getBoolean("show_launch_sites", true))
    }

    @Test
    fun persistedPreferenceRestores() {
        val prefs = FakeSharedPreferences().apply {
            edit().putBoolean("show_launch_sites", false).apply()
        }

        val preferences = userPreferences(prefs)

        assertEquals(false, preferences.showLaunchSites.value)
    }
}
