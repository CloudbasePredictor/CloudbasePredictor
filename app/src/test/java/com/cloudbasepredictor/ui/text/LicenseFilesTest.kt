package com.cloudbasepredictor.ui.text

import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Each app names the libraries it ships, and no others. */
class LicenseFilesTest {
    @Test
    fun androidNamesItsLibraries() {
        val text = notices("androidMain")
        listOf("MapLibre Native", "MapLibre Compose", "SLF4J", "OkHttp", "Bouncy Castle").forEach {
            assertTrue(it, it in text)
        }
        listOf("metal-cpp", "MapLibre GL JS", "Skia", "Emscripten").forEach { assertFalse(it, it in text) }
    }

    @Test
    fun bothNameTheQrCodeLibrary() {
        listOf("androidMain", "wasmJsMain").forEach { assertTrue(it, "QRose" in notices(it)) }
    }

    /** The last six are compiled into other packages, so no dependency of the bundle names them. */
    @Test
    fun webNamesItsLibraries() {
        val text = notices("wasmJsMain")
        val sections = SECTION.findAll(text).map { it.groupValues[1] }.toSet()
        listOf(
            "MapLibre GL JS", "js-joda", "Skia", "Emscripten",
            "quickselect", "cheap-ruler", "grid-index", "buffer", "node-buffer-more-ints", "wreck",
        ).forEach { assertTrue(it, it in sections) }
        listOf("metal-cpp", "MapLibre Native", "OkHttp", "Bouncy Castle").forEach { assertFalse(it, it in text) }
    }

    private fun notices(sourceSet: String): String = listOf(
        "commonMain/composeResources/files/third_party_licenses.txt",
        "$sourceSet/composeResources/files/third_party_licenses_platform.txt",
    ).joinToString("") { File("../shared/src/$it").readText() }

    private companion object {
        val SECTION = Regex("={24}\n(.+)\n={24}\n")
    }
}
