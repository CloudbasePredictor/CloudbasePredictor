package com.cloudbasepredictor.baselineprofile

import androidx.benchmark.macro.MacrobenchmarkScope
import androidx.benchmark.macro.junit4.BaselineProfileRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.BySelector
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.UiObject2
import androidx.test.uiautomator.Until
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.util.regex.Pattern

/**
 * Records the code that the start and the first forecast run, for
 * app/src/main/generated/baselineProfiles/baseline-prof.txt. Uses the simulated forecast that the
 * app bundles, so it never calls Open-Meteo. Needs API 33 or later and English as the system
 * language; see docs/baseline-profile.md.
 */
@RunWith(AndroidJUnit4::class)
class BaselineProfileGenerator {
    @get:Rule
    val rule = BaselineProfileRule()

    @Test
    fun startAndOpenForecast() = rule.collect(packageName = targetPackage) {
        pressHome()
        useSimulatedForecast()
        pressHome()
        startActivityAndWait()
        openPlaceSheets()
        openForecastFromMap()
    }
}

/** The app under test, from the `targetAppId` argument that build.gradle.kts passes. */
private val targetPackage: String =
    requireNotNull(InstrumentationRegistry.getArguments().getString("targetAppId")) {
        "targetAppId is missing: run the generator through Gradle or pass it to am instrument"
    }

/**
 * Switches the data source to Simulated. The choice lives only in memory, so the journey must not
 * kill the app process before the forecast opens, or the next start fetches real data.
 */
private fun MacrobenchmarkScope.useSimulatedForecast() {
    startActivityAndWait()
    device.waitFor(By.desc(SETTINGS)).click()
    device.waitFor(By.text(Pattern.compile("$DATA_SOURCE_REAL|$DATA_SOURCE_SIMULATED")))
    device.findObject(By.text(DATA_SOURCE_REAL))?.let { menu ->
        menu.click()
        device.waitFor(By.text(DATA_SOURCE_SIMULATED)).click()
        device.wait(Until.gone(By.text(DATA_SOURCE_REAL)), TIMEOUT_MILLIS)
    }
    device.pressBack()
}

/** Opens the Launch sites and the Recent sheets from the chips of the map and closes them again. */
private fun MacrobenchmarkScope.openPlaceSheets() {
    device.waitFor(By.text(LAUNCH_SITES)).click()
    device.waitFor(By.text(NEAR_MAP_CENTER))
    device.pressBack()
    device.wait(Until.gone(By.text(NEAR_MAP_CENTER)), TIMEOUT_MILLIS)
    device.waitFor(By.text(RECENT)).click()
    device.waitFor(By.text(Pattern.compile("$CLEAR|$RECENT_EMPTY")))
    device.pressBack()
    device.wait(Until.gone(By.text(Pattern.compile("$CLEAR|$RECENT_EMPTY"))), TIMEOUT_MILLIS)
}

/** Opens the forecast of the point in the middle of the map and waits until its chart shows. */
private fun MacrobenchmarkScope.openForecastFromMap() {
    device.waitFor(By.descStartsWith(MAP_DESCRIPTION)).click()
    // On a phone the tap selects the point; on a wide screen it opens the forecast beside the map.
    device.wait(Until.findObject(By.text(SHOW_FORECAST)), SHORT_WAIT_MILLIS)?.click()
    device.waitFor(By.desc(Pattern.compile(".* forecast chart renderer")))
}

private fun UiDevice.waitFor(selector: BySelector): UiObject2 =
    requireNotNull(wait(Until.findObject(selector), TIMEOUT_MILLIS)) { "$selector did not appear" }

// English labels: the generator runs with the device in English.
private const val SETTINGS = "Settings"
private const val DATA_SOURCE_REAL = "Real"
private const val DATA_SOURCE_SIMULATED = "Simulated"
// MapLibre's description of its map view.
private const val MAP_DESCRIPTION = "Showing a Map"
private const val SHOW_FORECAST = "Show forecast"
private const val LAUNCH_SITES = "Launch sites"
private const val NEAR_MAP_CENTER = "Near the map center"
private const val RECENT = "Recent"
private const val CLEAR = "Clear"
private const val RECENT_EMPTY = "The places whose forecast you open appear here."
private const val TIMEOUT_MILLIS = 10_000L
private const val SHORT_WAIT_MILLIS = 2_000L
