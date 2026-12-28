package com.cloudbasepredictor.ui.screens.forecast

import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.util.Calendar

/** The times of the help follow the clock setting of the device, as the times in the lists of places do. */
@RunWith(AndroidJUnit4::class)
class ForecastHelpTimeTest {
    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun aDeviceWithA24HourClockHasNoAmOrPm() = assertTime(clock = "24", expected = "28.12.2026 14:05")

    @Test
    fun aDeviceWithA12HourClockHasThem() = assertTime(clock = "12", expected = "28.12.2026 2:05 PM")

    private fun assertTime(clock: String, expected: String) {
        Settings.System.putString(composeRule.activity.contentResolver, Settings.System.TIME_12_24, clock)
        val moment = Calendar.getInstance().apply { clear(); set(2026, Calendar.DECEMBER, 28, 14, 5) }.timeInMillis
        var text = ""

        composeRule.setContent { text = AndroidForecastScreenPlatform.rememberDateTimeFormat()(moment) }
        composeRule.waitForIdle()

        // The space before PM may be a narrow one.
        assertEquals(expected, text.replace('\u202F', ' '))
    }
}
