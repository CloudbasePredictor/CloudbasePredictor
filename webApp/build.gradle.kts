import java.util.Base64
import groovy.json.JsonSlurper
import org.jetbrains.kotlin.gradle.ExperimentalWasmDsl

plugins {
    alias(libs.plugins.kotlin.multiplatform)
    alias(libs.plugins.jetbrains.compose)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.detekt)
}

detekt {
    buildUponDefaultConfig = true
    config.setFrom(files("$rootDir/config/detekt/detekt.yml"))
    baseline = file("detekt-baseline.xml")
    source.setFrom(files("src"))
}

// npm libraries of the app stand in a package.json, because Dependabot cannot read them here.
val npmLibraries = (JsonSlurper().parse(file("npm/package.json")) as Map<*, *>)["dependencies"] as Map<*, *>

kotlin {
    @OptIn(ExperimentalWasmDsl::class)
    wasmJs {
        outputModuleName.set("cloudbase-predictor")
        browser {
            commonWebpackConfig {
                outputFileName = "cloudbase-predictor.js"
                sourceMaps = false
                cssSupport {
                    enabled.set(true)
                }
            }
            testTask {
                useKarma {
                    useChromeHeadless()
                }
            }
        }
        binaries.executable()
    }

    sourceSets {
        commonMain.dependencies {
            implementation(project(":shared"))

            implementation(compose.runtime)
            implementation(compose.foundation)
            implementation(compose.material3)
            implementation(compose.materialIconsExtended)
            implementation(compose.ui)
            implementation(libs.compose.ui.tooling.preview)
        }

        commonTest.dependencies {
            implementation(libs.kotlin.test)
        }

        wasmJsMain.dependencies {
            implementation(libs.kotlinx.browser)
            implementation(libs.kotlinx.coroutines.core)
            implementation(libs.kotlinx.serialization.json)
            npmLibraries.forEach { (name, version) -> implementation(npm(name.toString(), version.toString())) }
        }

        wasmJsTest.dependencies {
            implementation(libs.kotlinx.browser)
            implementation(libs.kotlinx.coroutines.test)
            implementation(libs.ktor.client.mock)
        }
    }
}

// Generate WebBuildConfig with the app version so the web About screen shows the
// build version instead of a duplicated hardcoded constant. Single source of
// truth is the `cloudbaseVersionName` Gradle property.
val generateWebBuildConfig by tasks.registering {
    val version = providers.gradleProperty("cloudbaseVersionName").getOrElse("dev")
    val outputDir = layout.buildDirectory.dir("generated/webBuildConfig/commonMain")
    inputs.property("version", version)
    outputs.dir(outputDir)
    doLast {
        val target = outputDir.get().asFile
            .resolve("com/cloudbasepredictor/web/WebBuildConfig.kt")
        target.parentFile.mkdirs()
        target.writeText(
            "package com.cloudbasepredictor.web\n\n" +
                "// Generated from the cloudbaseVersionName Gradle property. Do not edit.\n" +
                "internal object WebBuildConfig {\n" +
                "    const val VERSION: String = \"$version\"\n" +
                "}\n",
        )
    }
}

kotlin.sourceSets.named("commonMain") {
    kotlin.srcDir(generateWebBuildConfig)
}

// Publish the built version and commit as a static file in the distribution. WebBuildConfig is
// compiled into the wasm binary, so nothing outside the build can tell which commit GitHub Pages is
// actually serving — which is why a skipped deploy used to leave a stale site up with no signal
// anywhere. web-freshness.yml fetches this file and compares it against the default branch.
val generateWebBuildInfo by tasks.registering {
    val version = providers.gradleProperty("cloudbaseVersionName").getOrElse("dev")
    val commit = providers.environmentVariable("GITHUB_SHA")
        .orElse(providers.exec { commandLine("git", "rev-parse", "HEAD") }.standardOutput.asText)
        .map(String::trim)
        .getOrElse("unknown")
    val outputDir = layout.buildDirectory.dir("generated/webBuildInfo")
    inputs.property("version", version)
    inputs.property("commit", commit)
    outputs.dir(outputDir)
    doLast {
        val target = outputDir.get().asFile.resolve("build-info.json")
        target.parentFile.mkdirs()
        target.writeText(
            """
            {
              "schemaVersion": 1,
              "version": "$version",
              "commit": "$commit"
            }

            """.trimIndent(),
        )
    }
}

kotlin.sourceSets.named("wasmJsMain") {
    resources.srcDir(generateWebBuildInfo)
}

// The canvas draws a character missing from its only font as an empty box. Collect every non-ASCII
// character of the text in the shared and web sources, so a browser test can look each one up in the font.
val generateCanvasTextCharacters by tasks.registering {
    val sources = files("src/commonMain/kotlin", "$rootDir/shared/src/commonMain/kotlin").asFileTree.matching {
        include("**/*.kt")
    }
    val outputDir = layout.buildDirectory.dir("generated/canvasTextCharacters/wasmJsTest")
    inputs.files(sources).withPathSensitivity(PathSensitivity.NAME_ONLY)
    outputs.dir(outputDir)
    doLast {
        val stringLiteral = Regex(""""((?:[^"\\]|\\.)*)"""")
        val unicodeEscape = Regex("""\\u([0-9a-fA-F]{4})""")
        val comment = Regex("""^\s*(?://|/?\*)""")
        val filesByCharacter = sortedMapOf<Char, MutableSet<String>>()
        sources.forEach { source ->
            source.readLines().filterNot(comment::containsMatchIn).flatMap(stringLiteral::findAll).forEach { literal ->
                unicodeEscape.replace(literal.groupValues[1]) { it.groupValues[1].toInt(16).toChar().toString() }
                    .filter { it.code > 0x7F }
                    .forEach { filesByCharacter.getOrPut(it) { sortedSetOf() } += source.name }
            }
        }
        val entries = filesByCharacter.entries.joinToString("\n") { (character, names) ->
            "    '\\u%04X' to \"%s\",".format(character.code, names.joinToString())
        }
        val target = outputDir.get().asFile.resolve("com/cloudbasepredictor/web/CanvasTextCharacters.kt")
        target.parentFile.mkdirs()
        target.writeText(
            "package com.cloudbasepredictor.web\n\n" +
                "// Generated from the text in the shared and web sources. Do not edit.\n" +
                "internal val canvasTextCharacters: Map<Char, String> = mapOf(\n$entries\n)\n",
        )
    }
}

// Use the very same signed fixture in the JVM and browser tests.
val generateLaunchSiteSignatureFixture by tasks.registering {
    val fixtures = rootProject.layout.projectDirectory.dir("app/src/test/resources/launch-sites")
    val index = fixtures.file("index.json")
    val signature = fixtures.file("index.json.sig")
    val outputDir = layout.buildDirectory.dir("generated/launchSiteSignatureFixture/wasmJsTest")
    inputs.files(index, signature).withPathSensitivity(PathSensitivity.NAME_ONLY)
    outputs.dir(outputDir)
    doLast {
        val target = outputDir.get().asFile.resolve("com/cloudbasepredictor/web/launch/LaunchSiteSignatureFixture.kt")
        val encoder = Base64.getEncoder()
        target.parentFile.mkdirs()
        target.writeText(
            "package com.cloudbasepredictor.web.launch\n\n" +
                "internal const val SIGNED_INDEX = \"${encoder.encodeToString(index.asFile.readBytes())}\"\n" +
                "internal const val INDEX_SIGNATURE = \"${encoder.encodeToString(signature.asFile.readBytes())}\"\n",
        )
    }
}

kotlin.sourceSets.named("wasmJsTest") {
    kotlin.srcDir(generateCanvasTextCharacters)
    kotlin.srcDir(generateLaunchSiteSignatureFixture)
}
