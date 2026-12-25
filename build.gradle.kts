// Top-level build file where you can add configuration options common to all sub-projects/modules.
@file:OptIn(org.jetbrains.kotlin.gradle.ExperimentalWasmDsl::class)

plugins {
    alias(libs.plugins.android.application) apply false
    alias(libs.plugins.android.test) apply false
    alias(libs.plugins.androidx.baselineprofile) apply false
    alias(libs.plugins.android.kotlin.multiplatform.library) apply false
    alias(libs.plugins.jetbrains.compose) apply false
    alias(libs.plugins.ksp) apply false
    alias(libs.plugins.kotlin.compose) apply false
    alias(libs.plugins.kotlin.multiplatform) apply false
    alias(libs.plugins.kotlin.serialization) apply false
    alias(libs.plugins.metro) apply false
}

// Kotlin 2.4.21's bundled Webpack leaves bare import.meta aliases in browser bundles.
// Use a fixed version so the kotlinx-io imports can load in Karma and the web app.
plugins.withType<org.jetbrains.kotlin.gradle.targets.wasm.nodejs.WasmNodeJsRootPlugin> {
    the<org.jetbrains.kotlin.gradle.targets.wasm.nodejs.WasmNodeJsRootExtension>()
        .versions.webpack.version = "5.113.0"
}

// The generated npm root package.json inherits the Gradle root project name
// ("Cloudbase predictor"), which is not a legal npm/yarn package name. The
// file is a private yarn-workspaces aggregator, so rewrite the name to a
// sanitized slug before the package manager consumes it.
tasks.withType<org.jetbrains.kotlin.gradle.targets.js.npm.tasks.RootPackageJsonTask>().configureEach {
    val illegalName = "\"name\": \"${project.name}\""
    val sanitizedName = "\"name\": \"${project.name.lowercase().replace(Regex("[^a-z0-9-]+"), "-")}\""
    doLast {
        val packageJsonFile = rootPackageJsonFile.get().asFile
        val original = packageJsonFile.readText()
        val sanitized = original.replaceFirst(illegalName, sanitizedName)
        if (sanitized != original) {
            packageJsonFile.writeText(sanitized)
        }
    }
}

// The Kotlin/Wasm toolchain (Node.js, Yarn, Binaryen) normally registers ivy
// download repositories on the root and target projects, which
// settings.gradle.kts forbids via FAIL_ON_PROJECT_REPOS. Clearing
// downloadBaseUrl suppresses those registrations; the same distribution
// repositories are declared centrally in settings.gradle.kts, so the
// downloads keep working.
allprojects {
    fun org.gradle.api.provider.Property<String>.clear() {
        convention(null as String?)
        set(null as String?)
    }
    plugins.withType<org.jetbrains.kotlin.gradle.targets.wasm.nodejs.WasmNodeJsPlugin> {
        the<org.jetbrains.kotlin.gradle.targets.wasm.nodejs.WasmNodeJsEnvSpec>().downloadBaseUrl.clear()
    }
    plugins.withType<org.jetbrains.kotlin.gradle.targets.wasm.yarn.WasmYarnPlugin> {
        the<org.jetbrains.kotlin.gradle.targets.wasm.yarn.WasmYarnRootEnvSpec>().downloadBaseUrl.clear()
    }
    plugins.withType<org.jetbrains.kotlin.gradle.targets.wasm.binaryen.BinaryenPlugin> {
        the<org.jetbrains.kotlin.gradle.targets.wasm.binaryen.BinaryenEnvSpec>().downloadBaseUrl.clear()
        // Pin Binaryen to a single core. wasm-opt parallelizes optimization passes across
        // every available core, and on the large Kotlin/Wasm module a worker thread's small
        // (RLIMIT_STACK-independent) stack overflows deep in --gufa/-Oz, crashing the whole
        // process with SIGSEGV. The more cores, the likelier a deep function lands on a worker,
        // so many-core dev machines fail while few-core CI runners happen to survive. Running
        // single-threaded keeps every pass on the main thread (ample stack) at the cost of a
        // slower optimize step.
        tasks.withType<org.jetbrains.kotlin.gradle.targets.wasm.binaryen.BinaryenExec>()
            .configureEach { environment("BINARYEN_CORES", "1") }
    }
}
