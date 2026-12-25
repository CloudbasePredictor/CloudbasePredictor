pluginManagement {
    resolutionStrategy {
        eachPlugin {
            // Use the published implementation modules to avoid intermittent marker POM lookups.
            val module = when (requested.id.id) {
                "org.jetbrains.compose" -> "org.jetbrains.compose:compose-gradle-plugin"
                "com.google.devtools.ksp" -> "com.google.devtools.ksp:symbol-processing-gradle-plugin"
                else -> return@eachPlugin
            }
            requested.version?.let { useModule("$module:$it") }
        }
    }
    repositories {
        google {
            content {
                includeGroupByRegex("com\\.android.*")
                includeGroupByRegex("com\\.google.*")
                includeGroupByRegex("androidx.*")
            }
        }
        // In GitHub Actions, Google's Maven Central mirror comes first: Maven Central answers bursts
        // of CI requests with HTTP 429. Maven Central stays next for anything the mirror lacks.
        if (providers.environmentVariable("GITHUB_ACTIONS").orNull == "true") {
            mavenCentral {
                name = "MavenCentralMirror"
                url = uri("https://maven-central.storage-download.googleapis.com/maven2/")
            }
        }
        mavenCentral()
        gradlePluginPortal()
    }
}
dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        if (providers.environmentVariable("GITHUB_ACTIONS").orNull == "true") {
            mavenCentral {
                name = "MavenCentralMirror"
                url = uri("https://maven-central.storage-download.googleapis.com/maven2/")
            }
        }
        mavenCentral()
        // Kotlin/Wasm toolchain distributions, declared centrally so the
        // Kotlin plugin does not need project-level repositories (their
        // registration is suppressed in the root build.gradle.kts).
        exclusiveContent {
            forRepository {
                ivy {
                    name = "Node.js Distributions"
                    url = uri("https://nodejs.org/dist")
                    patternLayout { artifact("v[revision]/[artifact](-v[revision]-[classifier]).[ext]") }
                    metadataSources { artifact() }
                }
            }
            filter { includeModule("org.nodejs", "node") }
        }
        exclusiveContent {
            forRepository {
                ivy {
                    name = "Yarn Distributions"
                    url = uri("https://github.com/yarnpkg/yarn/releases/download")
                    patternLayout { artifact("v[revision]/[artifact](-v[revision]).[ext]") }
                    metadataSources { artifact() }
                }
            }
            filter { includeModule("com.yarnpkg", "yarn") }
        }
        exclusiveContent {
            forRepository {
                ivy {
                    name = "Binaryen Distributions"
                    url = uri("https://github.com/WebAssembly/binaryen/releases/download")
                    patternLayout { artifact("version_[revision]/[artifact]-version_[revision]-[classifier].[ext]") }
                    metadataSources { artifact() }
                }
            }
            filter { includeModule("com.github.webassembly", "binaryen") }
        }
    }
}

rootProject.name = "Cloudbase predictor"
include(":app")
include(":baselineprofile")
include(":engine")
include(":shared")
include(":webApp")
