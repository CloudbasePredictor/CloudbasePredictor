pluginManagement {
    repositories {
        // The kotlin-dsl plugin (marker and implementation) is published only to the Gradle Plugin
        // Portal, so it is resolved from there alone: Maven Central is never asked for it, and a
        // rate-limited Maven Central (HTTP 429) cannot fail its resolution. Its Kotlin dependencies
        // come from Maven Central, as in the main build; in GitHub Actions the Maven Central mirror
        // comes first, as in the main build.
        exclusiveContent {
            forRepository { gradlePluginPortal() }
            filter {
                includeGroup("org.gradle.kotlin")
                includeGroup("org.gradle.kotlin.kotlin-dsl")
            }
        }
        if (providers.environmentVariable("GITHUB_ACTIONS").orNull == "true") {
            mavenCentral {
                name = "MavenCentralMirror"
                url = uri("https://maven-central.storage-download.googleapis.com/maven2/")
            }
        }
        mavenCentral()
    }
}

dependencyResolutionManagement {
    repositories {
        if (providers.environmentVariable("GITHUB_ACTIONS").orNull == "true") {
            mavenCentral {
                name = "MavenCentralMirror"
                url = uri("https://maven-central.storage-download.googleapis.com/maven2/")
            }
        }
        mavenCentral()
    }
    versionCatalogs {
        create("libs") { from(files("../gradle/libs.versions.toml")) }
    }
}
