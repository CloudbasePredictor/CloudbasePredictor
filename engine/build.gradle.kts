import com.cloudbasepredictor.buildlogic.registerEmbeddedJson
import org.jetbrains.kotlin.gradle.ExperimentalWasmDsl
import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.kotlin.multiplatform)
    alias(libs.plugins.android.kotlin.multiplatform.library)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.detekt)
}

detekt {
    buildUponDefaultConfig = true
    config.setFrom(files("$rootDir/config/detekt/detekt.yml"))
    baseline = file("detekt-baseline.xml")
    source.setFrom(files("src"))
}

kotlin {
    jvm {
        compilerOptions {
            jvmTarget.set(JvmTarget.JVM_17)
            // Compile against the JDK 17 API whatever JDK runs Gradle (F-Droid's is 21).
            freeCompilerArgs.add("-Xjdk-release=17")
        }
    }

    android {
        namespace = "com.cloudbasepredictor.engine"
        compileSdk = 36
        minSdk = 25
        withHostTest {}
        compilerOptions {
            jvmTarget.set(JvmTarget.JVM_17)
        }
    }

    @OptIn(ExperimentalWasmDsl::class)
    wasmJs {
        // Without an explicit name, artifacts inherit the root project name
        // ("Cloudbase predictor-engine.wasm", with a space).
        outputModuleName.set("engine")
        nodejs()
    }

    sourceSets {
        commonTest.dependencies {
            implementation(libs.kotlin.test)
            implementation(libs.kotlinx.serialization.json)
        }
    }
}

// The frozen foehn tables, the source of FoehnTables.kt (scripts/foehn/generate_foehn_tables.py).
val generateFoehnTablesSource = registerEmbeddedJson(
    taskName = "generateFoehnTablesSource",
    resource = "foehn_tables_2026-12-26.json",
    packageName = "com.cloudbasepredictor.domain.foehn",
    valName = "frozenFoehnTablesJson",
)

kotlin.sourceSets.commonTest {
    kotlin.srcDir(generateFoehnTablesSource)
}
