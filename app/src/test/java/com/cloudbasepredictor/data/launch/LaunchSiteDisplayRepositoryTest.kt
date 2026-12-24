package com.cloudbasepredictor.data.launch

import com.cloudbasepredictor.testing.FakeSharedPreferences
import com.cloudbasepredictor.testing.userPreferences
import org.junit.Assert.assertEquals
import org.junit.Test

class LaunchSiteDisplayRepositoryTest {
    @Test
    fun defaultShowsLaunchSites() {
        val repository = SharedPrefsLaunchSiteDisplayRepository(userPreferences(FakeSharedPreferences()))

        assertEquals(true, repository.showLaunchSites.value)
    }

    @Test
    fun setShowLaunchSites_persistsToPreferences() {
        val prefs = FakeSharedPreferences()
        val repository = SharedPrefsLaunchSiteDisplayRepository(userPreferences(prefs))

        repository.setShowLaunchSites(false)

        assertEquals(false, repository.showLaunchSites.value)
        assertEquals(false, prefs.getBoolean("show_launch_sites", true))
    }

    @Test
    fun persistedPreferenceRestores() {
        val prefs = FakeSharedPreferences().apply {
            edit().putBoolean("show_launch_sites", false).apply()
        }

        val repository = SharedPrefsLaunchSiteDisplayRepository(userPreferences(prefs))

        assertEquals(false, repository.showLaunchSites.value)
    }
}
