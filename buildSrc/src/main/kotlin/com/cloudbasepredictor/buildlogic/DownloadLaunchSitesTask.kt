package com.cloudbasepredictor.buildlogic

import com.cloudbasepredictor.buildlogic.launchsites.LaunchSitesDownload
import com.cloudbasepredictor.buildlogic.launchsites.LaunchSitesUnavailableException
import com.cloudbasepredictor.buildlogic.launchsites.PublishedLaunchSites
import java.util.concurrent.TimeUnit
import org.gradle.api.DefaultTask
import org.gradle.api.GradleException
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.provider.ListProperty
import org.gradle.api.provider.Property
import org.gradle.api.tasks.Input
import org.gradle.api.tasks.Internal
import org.gradle.api.tasks.OutputDirectory
import org.gradle.api.tasks.TaskAction
import org.gradle.work.DisableCachingByDefault

/**
 * Writes the published launch sites to `launch-sites/` of the app's assets, for the first start without network.
 * Without a complete and correct set the assets have none of them and the build goes on with a warning; the app then
 * loads them from the network only. With [required] such a build fails.
 *
 * A set that this task has written is used again for a day, and with `--offline` for as long as it is there. A build
 * with [required] always downloads.
 */
@DisableCachingByDefault(because = "The published launch sites change")
abstract class DownloadLaunchSitesTask : DefaultTask() {
    /** Where the set is published, in the order in which they are asked. */
    @get:Input
    abstract val addresses: ListProperty<String>

    @get:Internal
    abstract val required: Property<Boolean>

    @get:Internal
    abstract val offline: Property<Boolean>

    @get:OutputDirectory
    abstract val outputDirectory: DirectoryProperty

    init {
        // Gradle asks only when the files are still those that the last successful run has written.
        outputs.upToDateWhen { (it as DownloadLaunchSitesTask).hasUsableSet() }
    }

    private fun hasUsableSet(): Boolean {
        val manifest = outputDirectory.file("$ASSET_DIRECTORY/${PublishedLaunchSites.MANIFEST_PATH}").get().asFile
        if (required.get() || !manifest.isFile) return false
        return offline.get() || System.currentTimeMillis() - manifest.lastModified() in 0..MAX_AGE_MILLIS
    }

    @TaskAction
    fun download() {
        val output = outputDirectory.get().asFile
        check(output.deleteRecursively() && output.mkdirs()) { "Cannot empty $output" }
        val launchSites = try {
            if (offline.get()) throw LaunchSitesUnavailableException("Gradle runs with --offline")
            LaunchSitesDownload(addresses.get()).load(required.get(), logger::warn)
        } catch (error: LaunchSitesUnavailableException) {
            if (required.get()) {
                val message = "No launch sites for the APK, and this build requires them. ${error.message}"
                throw GradleException(message, error)
            }
            logger.warn(
                "WARNING: The APK gets no launch sites; the app will load them from the network. ${error.message}",
            )
            return
        }
        launchSites.files.forEach { (path, content) ->
            val file = output.resolve(ASSET_DIRECTORY).resolve(path)
            file.parentFile.mkdirs()
            file.writeBytes(content)
        }
        logger.lifecycle("The APK gets the launch sites in ${launchSites.files.size} files")
        if (launchSites.differentTiles > 0) {
            logger.lifecycle(
                "${launchSites.differentTiles} tiles of launch sites have another hash than the published ones",
            )
        }
    }

    private companion object {
        /** `CachingLaunchSiteSnapshotSource.BUNDLED_ASSET_DIRECTORY` of the app. */
        const val ASSET_DIRECTORY = "launch-sites"
        val MAX_AGE_MILLIS = TimeUnit.DAYS.toMillis(1)
    }
}
