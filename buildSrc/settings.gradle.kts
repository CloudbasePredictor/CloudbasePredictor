pluginManagement {
    repositories {
        // Kotlin artifacts come from Maven Central, as in the main build, so CI reuses its cache;
        // only the kotlin-dsl plugin itself is fetched from the Gradle Plugin Portal.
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
        mavenCentral()
    }
}
