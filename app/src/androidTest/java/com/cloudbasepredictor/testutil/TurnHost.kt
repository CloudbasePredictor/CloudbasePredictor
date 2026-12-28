package com.cloudbasepredictor.testutil

import android.content.pm.ActivityInfo
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.AndroidComposeTestRule

/** Turns the device and waits for the activity to follow. The tests on the host have a [turnHost] of their own. */
internal fun AndroidComposeTestRule<*, ComponentActivity>.turnHost(isLandscape: Boolean) {
    runOnUiThread {
        activity.requestedOrientation = if (isLandscape) {
            ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE
        } else {
            ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
        }
    }
    waitUntil(TURN_TIMEOUT_MILLIS) {
        activity.resources.configuration.run { (screenWidthDp > screenHeightDp) == isLandscape }
    }
}

private const val TURN_TIMEOUT_MILLIS = 10_000L
