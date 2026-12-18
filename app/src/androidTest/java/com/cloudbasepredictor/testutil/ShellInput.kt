package com.cloudbasepredictor.testutil

import android.app.Activity
import android.graphics.Bitmap
import android.os.ParcelFileDescriptor
import android.os.SystemClock
import android.util.Base64
import android.util.Log
import androidx.test.platform.app.InstrumentationRegistry
import java.io.ByteArrayOutputStream

/**
 * Shell-injected input (`input swipe`) goes to whatever window is on top when the system
 * dispatches it, not to the composable under test. These helpers wait until the activity
 * window can receive it, and log the device state when a gesture has no effect.
 */
object ShellInput {
    private const val TAG = "ShellInputDiagnostics"
    private const val FOCUS_TIMEOUT_MILLIS = 10_000L
    private const val FOCUS_POLL_MILLIS = 50L
    private const val SYSTEM_IDLE_MILLIS = 300L
    private const val SYSTEM_IDLE_TIMEOUT_MILLIS = 5_000L
    private const val SWIPE_DURATION_MILLIS = 500
    private const val LOG_CHUNK = 3_000
    private const val SCREENSHOT_SCALE = 4
    private val windowStateLine = Regex("mCurrentFocus|mFocusedApp|mFocusedWindow|mInputMethodTarget|Window #")

    /** Swipes once [activity]'s window has input focus and the system is idle. */
    fun swipe(activity: Activity, startX: Int, startY: Int, endX: Int, endY: Int) {
        awaitWindowReady(activity)
        shell("input swipe $startX $startY $endX $endY $SWIPE_DURATION_MILLIS")
    }

    /** Logs thread stacks, the focused windows and a small screenshot under [TAG]. */
    fun dumpDiagnostics(reason: String) {
        Log.e(TAG, "Diagnostics: $reason")
        Thread.getAllStackTraces().forEach { (thread, stack) ->
            Log.e(TAG, "Thread ${thread.name} (${thread.state}):\n" + stack.joinToString("\n") { "    at $it" })
        }
        shell("dumpsys window windows").lineSequence()
            .filter { windowStateLine.containsMatchIn(it) }
            .forEach { Log.e(TAG, "window: ${it.trim()}") }
        logScreenshot()
    }

    private fun awaitWindowReady(activity: Activity) {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val deadline = SystemClock.uptimeMillis() + FOCUS_TIMEOUT_MILLIS
        var focused = false
        while (!focused && SystemClock.uptimeMillis() < deadline) {
            instrumentation.runOnMainSync { focused = activity.hasWindowFocus() }
            if (!focused) SystemClock.sleep(FOCUS_POLL_MILLIS)
        }
        if (!focused) {
            dumpDiagnostics("activity window has no focus before shell input")
            error("Activity window did not get input focus within $FOCUS_TIMEOUT_MILLIS ms")
        }
        instrumentation.uiAutomation.waitForIdle(SYSTEM_IDLE_MILLIS, SYSTEM_IDLE_TIMEOUT_MILLIS)
        instrumentation.waitForIdleSync()
    }

    private fun shell(command: String): String {
        val output = InstrumentationRegistry.getInstrumentation().uiAutomation.executeShellCommand(command)
        return ParcelFileDescriptor.AutoCloseInputStream(output).bufferedReader().use { it.readText() }
    }

    private fun logScreenshot() {
        val screenshot = InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot() ?: return
        val small = Bitmap.createScaledBitmap(
            screenshot,
            screenshot.width / SCREENSHOT_SCALE,
            screenshot.height / SCREENSHOT_SCALE,
            true,
        )
        val png = ByteArrayOutputStream().also { small.compress(Bitmap.CompressFormat.PNG, 100, it) }
        val encoded = Base64.encodeToString(png.toByteArray(), Base64.NO_WRAP)
        // Rejoin the chunks in order and base64-decode them to get the PNG.
        encoded.chunked(LOG_CHUNK).forEachIndexed { index, chunk ->
            Log.e(TAG, "screenshot.png.base64 $index: $chunk")
        }
    }
}
