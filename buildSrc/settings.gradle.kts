pluginManagement {
    repositories {
        // Kotlin artifacts come from Maven Central, as in the main build, so CI reuses its cache;
        // only the kotlin-dsl plugin itself is fetched from the Gradle Plugin Portal. In GitHub
        // Actions the Maven Central mirror comes first, as in the main build.
        if (providers.environmentVariable("GITHUB_ACTIONS").orNull == "true") {
            mavenCentral {
                name = "MavenCentralMirror"
                url = uri("https://maven-central.storage-download.googleapis.com/maven2/")
            }
        }
        mavenCentral()
        gradlePluginPortal {
            content {
                includeGroup("org.gradle.kotlin")
                includeGroup("org.gradle.kotlin.kotlin-dsl")
            }
        }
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
}
