package com.cloudbasepredictor.testutil

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.AndroidComposeTestRule
import org.robolectric.RuntimeEnvironment

/** Turns the screen of Robolectric, which ignores `requestedOrientation`, and starts the activity again on it. */
internal fun AndroidComposeTestRule<*, ComponentActivity>.turnHost(isLandscape: Boolean) {
    runOnUiThread {
        RuntimeEnvironment.setQualifiers(if (isLandscape) "+land" else "+port")
        activity.recreate()
    }
    waitForIdle()
    check(activity.resources.configuration.run { (screenWidthDp > screenHeightDp) == isLandscape }) {
        "the host did not turn"
    }
}
