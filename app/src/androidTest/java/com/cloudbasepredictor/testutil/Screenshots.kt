package com.cloudbasepredictor.testutil

import android.graphics.Bitmap
import android.os.Environment
import androidx.compose.ui.graphics.ImageBitmap
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File

/**
 * Saves [image] as `<name>.png` where the screenshot lane pulls it from: the shared pictures directory
 * `CloudbaseScreenshots` (a copy of the app's own, which the shell may write to).
 */
internal fun saveScreenshot(name: String, image: ImageBitmap) {
    val instrumentation = InstrumentationRegistry.getInstrumentation()
    val context = instrumentation.targetContext
    val bitmap = Bitmap.createBitmap(image.width, image.height, Bitmap.Config.ARGB_8888)
    val buffer = IntArray(image.width * image.height)
    image.readPixels(buffer)
    bitmap.setPixels(buffer, 0, image.width, 0, 0, image.width, image.height)

    val dir = File(
        requireNotNull(context.getExternalFilesDir(Environment.DIRECTORY_PICTURES)),
        SCREENSHOT_DIRECTORY,
    )
    dir.mkdirs()
    val file = File(dir, "$name.png")
    file.outputStream().use { out -> bitmap.compress(Bitmap.CompressFormat.PNG, 100, out) }

    val pictures = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_PICTURES)
    val sharedDir = File(pictures, SCREENSHOT_DIRECTORY)
    val sharedFile = File(sharedDir, "$name.png")
    instrumentation.uiAutomation.executeShellCommand("mkdir -p ${sharedDir.absolutePath}").close()
    instrumentation.uiAutomation.executeShellCommand("cp ${file.absolutePath} ${sharedFile.absolutePath}").close()
}

private const val SCREENSHOT_DIRECTORY = "CloudbaseScreenshots"
