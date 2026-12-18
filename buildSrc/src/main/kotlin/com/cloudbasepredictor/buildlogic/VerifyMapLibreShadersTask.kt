package com.cloudbasepredictor.buildlogic

import com.cloudbasepredictor.buildlogic.maplibre.isPatchedMapLibreLibrary
import org.gradle.api.DefaultTask
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.file.RegularFileProperty
import org.gradle.api.tasks.CacheableTask
import org.gradle.api.tasks.InputDirectory
import org.gradle.api.tasks.OutputFile
import org.gradle.api.tasks.PathSensitive
import org.gradle.api.tasks.PathSensitivity
import org.gradle.api.tasks.TaskAction

/**
 * Fails the build when a variant's merged native libraries hold an unpatched libmaplibre.so,
 * for example if AGP stops preferring the app's jniLibs copy over the dependency's.
 */
@CacheableTask
abstract class VerifyMapLibreShadersTask : DefaultTask() {
    @get:InputDirectory
    @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val mergedNativeLibs: DirectoryProperty

    @get:OutputFile
    abstract val report: RegularFileProperty

    @TaskAction
    fun verify() {
        val libraries = mergedNativeLibs.get().asFile.walk()
            .filter { it.isFile && it.name == "libmaplibre.so" }
            .toList()
        check(libraries.isNotEmpty()) { "No libmaplibre.so in ${mergedNativeLibs.get().asFile}" }
        val unpatched = libraries.filterNot { isPatchedMapLibreLibrary(it.readBytes()) }
        check(unpatched.isEmpty()) {
            "Unpatched MapLibre shaders would be packaged: ${unpatched.joinToString()}. The app's " +
                "patched copy from PatchMapLibreShadersTask no longer replaces the dependency's."
        }
        report.get().asFile.writeText(libraries.joinToString("\n") { it.relativeTo(mergedNativeLibs.get().asFile).path })
    }
}
