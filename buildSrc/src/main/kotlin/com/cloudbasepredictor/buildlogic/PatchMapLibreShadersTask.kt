package com.cloudbasepredictor.buildlogic

import com.cloudbasepredictor.buildlogic.maplibre.MAPLIBRE_PATCH_ISSUES
import com.cloudbasepredictor.buildlogic.maplibre.PATCHED_MAPLIBRE_VERSION
import com.cloudbasepredictor.buildlogic.maplibre.patchMapLibreShaders
import org.gradle.api.DefaultTask
import org.gradle.api.file.ConfigurableFileCollection
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.provider.Property
import org.gradle.api.tasks.CacheableTask
import org.gradle.api.tasks.Input
import org.gradle.api.tasks.InputFiles
import org.gradle.api.tasks.OutputDirectory
import org.gradle.api.tasks.PathSensitive
import org.gradle.api.tasks.PathSensitivity
import org.gradle.api.tasks.TaskAction

/**
 * Writes `<abi>/libmaplibre.so` with the SwiftShader shader patch (see MapLibreShaderPatch.kt)
 * for every ABI of the MapLibre Android SDK. The output is added to the variant's jniLibs, so
 * the app's copy replaces the dependency's in the merged native libraries.
 */
@CacheableTask
abstract class PatchMapLibreShadersTask : DefaultTask() {
    /** The android-jni directories of org.maplibre.gl:android-sdk. */
    @get:InputFiles
    @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val mapLibreNativeLibs: ConfigurableFileCollection

    /** Resolved org.maplibre.gl:android-sdk version. */
    @get:Input
    abstract val mapLibreVersion: Property<String>

    @get:OutputDirectory
    abstract val outputDirectory: DirectoryProperty

    @TaskAction
    fun patch() {
        val version = mapLibreVersion.get()
        check(version == PATCHED_MAPLIBRE_VERSION) {
            "The SwiftShader shader patch matches MapLibre Android $PATCHED_MAPLIBRE_VERSION, " +
                "but $version is resolved. Check whether it fixes $MAPLIBRE_PATCH_ISSUES; then " +
                "drop or update the patch (buildSrc, com.cloudbasepredictor.buildlogic.maplibre)."
        }
        val output = outputDirectory.get().asFile
        output.deleteRecursively()
        var patched = 0
        mapLibreNativeLibs.asFileTree.matching { include("*/libmaplibre.so") }.visit {
            if (!isDirectory) {
                val target = relativePath.getFile(output)
                target.parentFile.mkdirs()
                target.writeBytes(patchMapLibreShaders(file.readBytes()))
                patched++
            }
        }
        check(patched > 0) { "No libmaplibre.so found in the MapLibre Android SDK $version" }
    }
}
