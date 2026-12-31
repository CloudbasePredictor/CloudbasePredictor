package com.cloudbasepredictor.testutil

import android.os.ParcelFileDescriptor
import androidx.test.platform.app.InstrumentationRegistry

/** Runs [command] as the shell user, waits until it has ended and returns what it printed, without errors. */
internal fun shell(command: String): String {
    val output = InstrumentationRegistry.getInstrumentation().uiAutomation.executeShellCommand(command)
    return ParcelFileDescriptor.AutoCloseInputStream(output).bufferedReader().use { it.readText() }
}

/**
 * Copies a file of the app to a shared directory; throws when it does not arrive. The shell does it, for the app
 * itself may not replace a picture there that an earlier installation of it left.
 */
internal fun copyAsShell(from: String, toDirectory: String) {
    shell("mkdir -p $toDirectory")
    shell("cp $from $toDirectory/")
    val copy = "$toDirectory/${from.substringAfterLast('/')}"
    check(shell("ls $copy").isNotBlank()) { "$copy was not written" }
}
