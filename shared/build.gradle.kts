import com.cloudbasepredictor.buildlogic.registerEmbeddedJson
import groovy.json.JsonSlurper
import org.jetbrains.kotlin.gradle.ExperimentalWasmDsl
import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.kotlin.multiplatform)
    alias(libs.plugins.android.kotlin.multiplatform.library)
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

compose.resources {
    packageOfResClass = "com.cloudbasepredictor.shared.generated.resources"
}

kotlin {
    android {
        namespace = "com.cloudbasepredictor.shared"
        compileSdk = 37
        minSdk = 25
        androidResources.enable = true
        withHostTest {}
        compilerOptions {
            jvmTarget.set(JvmTarget.JVM_17)
        }
    }

    jvm {
        compilerOptions {
            jvmTarget.set(JvmTarget.JVM_17)
            // Compile against the JDK 17 API whatever JDK runs Gradle (F-Droid's is 21).
            freeCompilerArgs.add("-Xjdk-release=17")
        }
    }

    @OptIn(ExperimentalWasmDsl::class)
    wasmJs {
        outputModuleName.set("cloudbase-shared")
        browser()
        binaries.executable()
    }

    sourceSets {
        commonMain.dependencies {
            api(project(":engine"))

            implementation(compose.runtime)
            implementation(compose.foundation)
            implementation(compose.material3)
            implementation(compose.materialIconsExtended)
            implementation(compose.components.resources)
            implementation(libs.compose.ui.tooling.preview)
            implementation(libs.qrose)

            implementation(libs.kotlinx.coroutines.core)
            implementation(libs.kotlinx.serialization.json)
            api(libs.ktor.client.core)
            implementation(libs.ktor.client.content.negotiation)
            implementation(libs.ktor.serialization.kotlinx.json)
        }

        androidMain.dependencies {
            implementation(libs.ktor.client.okhttp)
        }

        jvmMain.dependencies {
            implementation(libs.ktor.client.okhttp)
        }

        wasmJsMain.dependencies {
            implementation(libs.ktor.client.js)
        }

        commonTest.dependencies {
            implementation(libs.kotlin.test)
            implementation(libs.kotlinx.coroutines.core)
            implementation(libs.kotlinx.coroutines.test)
            implementation(libs.ktor.client.core)
            implementation(libs.ktor.client.mock)
        }
    }
}

// The index of the terrain grid, the published file of its version, goes into the code: the apps read it without a
// request and without waiting.
val generateTerrainGridIndex = tasks.register("generateTerrainGridIndex") {
    val index = layout.projectDirectory.file("terrain-grid/index.json").asFile
    val outputDir = layout.buildDirectory.dir("generated/terrainGridIndex/commonMain")
    inputs.file(index).withPathSensitivity(PathSensitivity.NONE)
    outputs.dir(outputDir)
    doLast {
        val cells = (JsonSlurper().parse(index) as Map<*, *>)["cells"].toString()
        val target = outputDir.get().asFile.resolve("com/cloudbasepredictor/data/terrain/TerrainGridIndex.kt")
        target.parentFile.mkdirs()
        target.writeText(
            "package com.cloudbasepredictor.data.terrain\n\n" +
                "// Generated from shared/terrain-grid/index.json. Do not edit.\n" +
                "/** One character per cell, 360 from 180 W in each row, the rows from 90 S. */\n" +
                "internal const val TERRAIN_GRID_CELLS: String =\n" +
                cells.chunked(360).joinToString(" +\n") { "    \"$it\"" } + "\n",
        )
    }
}

kotlin.sourceSets.named("commonMain") {
    kotlin.srcDir(generateTerrainGridIndex)
}

// The recorded day and the engine results for it, for GoldenFixtureTest.
val generateGoldenFixtureSource = registerEmbeddedJson(
    taskName = "generateGoldenFixtureSource",
    resource = "brauneck_icon_seamless.json",
    packageName = "com.cloudbasepredictor.data.forecast",
    valName = "goldenFixtureJson",
)

kotlin.sourceSets.commonTest {
    kotlin.srcDir(generateGoldenFixtureSource)
}

// The common tests also run on the Android host, against the code of androidMain. Three of them hold what the browser
// does: a failed fetch there is an Error, which Android reports as a defect (FatalErrors.android.kt).
tasks.withType<Test>().named { it == "testAndroidHostTest" }.configureEach {
    filter {
        excludeTestsMatching("*.ForecastLoadControllerTest.fetchFailingWithAnErrorEndsInARetryableLoadError")
        excludeTestsMatching("*.KtorRemoteApiTest.lostConnectionIsOfflineEvenWhenTheEngineThrowsAPlainError")
        excludeTestsMatching("*.ThirdPartyLicensesTest.aFailedFileIsAResultAndNotAnException")
    }
}

// Sends one real request to Open-Meteo, so no other task may depend on it (docs/ci.md, "Open-Meteo answers").
tasks.register<JavaExec>("openMeteoCheck") {
    description = "Asks Open-Meteo for one forecast and checks that the answer fits the app (--args=<request id>)."
    group = "verification"
    val tests = kotlin.jvm().compilations.getByName("test")
    classpath(tests.output.allOutputs, tests.runtimeDependencyFiles)
    mainClass = "com.cloudbasepredictor.data.remote.OpenMeteoCheckMainKt"
}

// Samples the live launch-site publications, so no test task depends on this check.
tasks.register<JavaExec>("launchSitesCheck") {
    description = "Checks the signed launch-site data and English translations at both published addresses."
    group = "verification"
    val tests = kotlin.jvm().compilations.getByName("test")
    classpath(tests.output.allOutputs, tests.runtimeDependencyFiles)
    mainClass = "com.cloudbasepredictor.data.launch.LaunchSitesCheckMainKt"
}
