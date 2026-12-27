package com.cloudbasepredictor.testutil

import androidx.activity.BackEventCompat
import androidx.activity.ComponentActivity

/**
 * A predictive back gesture from the left edge, as the system reports it with `targetSdk` 36: it
 * starts, goes halfway and is then let go ([commit]) or taken back. Call it on the main thread.
 */
internal fun ComponentActivity.backGesture(commit: Boolean) {
    val dispatcher = onBackPressedDispatcher
    val y = window.decorView.height / 2f
    dispatcher.dispatchOnBackStarted(BackEventCompat(0f, y, 0f, BackEventCompat.EDGE_LEFT))
    dispatcher.dispatchOnBackProgressed(
        BackEventCompat(window.decorView.width / 4f, y, HALFWAY, BackEventCompat.EDGE_LEFT),
    )
    if (commit) dispatcher.onBackPressed() else dispatcher.dispatchOnBackCancelled()
}

private const val HALFWAY = 0.5f
