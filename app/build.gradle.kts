import com.android.build.api.artifact.SingleArtifact
import com.android.build.gradle.internal.tasks.FinalizeBundleTask
import com.cloudbasepredictor.buildlogic.DownloadLaunchSitesTask
import com.cloudbasepredictor.buildlogic.PatchMapLibreShadersTask
import com.cloudbasepredictor.buildlogic.VerifyMapLibreShadersTask
import org.gradle.api.artifacts.component.ModuleComponentIdentifier
import org.gradle.api.attributes.Attribute

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.androidx.baselineprofile)
    alias(libs.plugins.ksp)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.detekt)
    alias(libs.plugins.metro)
}

val requestedTasks = gradle.startParameter.taskNames
val releaseArchiveName = "CloudbasePredictor"
val buildAbiSplitApks = requestedTasks.none { it.contains("bundle", ignoreCase = true) }
val buildUniversalApk = buildAbiSplitApks && !providers.gradleProperty("ABI_FILTERS").isPresent
val abiVersionCodeOffsets = linkedMapOf(
    "armeabi-v7a" to 1,
    "arm64-v8a" to 2,
    "x86" to 3,
    "x86_64" to 4,
)
val requestedAbiFilters = providers.gradleProperty("ABI_FILTERS")
    .orNull
    ?.split(",")
    ?.map { it.trim() }
    ?.filter { it.isNotEmpty() }
    .orEmpty()
val activeAbiVersionCodeOffsets = if (requestedAbiFilters.isEmpty()) {
    abiVersionCodeOffsets
} else {
    linkedMapOf<String, Int>().apply {
        requestedAbiFilters.forEach { abi ->
            put(
                abi,
                requireNotNull(abiVersionCodeOffsets[abi]) {
                    "Unsupported ABI_FILTERS value: $abi"
                }
            )
        }
    }
}
val universalVersionCodeOffset = 0
fun releaseArtifactFileName(version: String, suffix: String = "", extension: String) =
    "${releaseArchiveName}_v$version$suffix.$extension"

android {
    namespace = "com.cloudbasepredictor"
    compileSdk {
        version = release(37) { minorApiLevel = 2 }
    }

    defaultConfig {
        applicationId = "com.cloudbasepredictor"
        minSdk = 25
        targetSdk = 36
        versionCode = 26
        // A plain string: F-Droid finds new versions by reading this line, without running Gradle.
        versionName = "1.12.1"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"

        when {
            // An explicit `class` filter (-Pandroid.testInstrumentationRunnerArguments.class=...)
            // selects the tests by itself, so a single live backend or screenshot test can be run.
            providers.gradleProperty("android.testInstrumentationRunnerArguments.class").isPresent -> Unit

            requestedTasks.any { it.endsWith("connectedLiveBackendTest") } ->
                testInstrumentationRunnerArguments["class"] = listOf(
                    "com.cloudbasepredictor.livebackend.ForecastModelLiveBackendTest",
                    "com.cloudbasepredictor.livebackend.MissingForecastValuesLiveBackendTest",
                ).joinToString(",")

            requestedTasks.any { it.endsWith("connectedScreenshotTest") } ->
                testInstrumentationRunnerArguments["class"] = listOf(
                    "com.cloudbasepredictor.screenshot.ScreenshotCaptureTest",
                    "com.cloudbasepredictor.screenshot.LargeScreenScreenshotCaptureTest",
                ).joinToString(",")

            requestedTasks.any { it.endsWith("connectedDesignSystemScreenshotTest") } ->
                testInstrumentationRunnerArguments["class"] =
                    "com.cloudbasepredictor.screenshot.DesignSystemScreenshotCaptureTest"

            else ->
                testInstrumentationRunnerArguments["notClass"] = listOf(
                    "com.cloudbasepredictor.livebackend.ForecastModelLiveBackendTest",
                    "com.cloudbasepredictor.livebackend.MissingForecastValuesLiveBackendTest",
                    "com.cloudbasepredictor.screenshot.ScreenshotCaptureTest",
                    "com.cloudbasepredictor.screenshot.LargeScreenScreenshotCaptureTest",
                    "com.cloudbasepredictor.screenshot.DesignSystemScreenshotCaptureTest",
                ).joinToString(",")
        }
    }

    // Room's exported schemas, read by the MigrationTestHelper of Room.
    sourceSets.getByName("androidTest").assets.directories.add("$projectDir/schemas")
    // Screen tests that run both on the host (Robolectric) and on a device.
    listOf("test", "androidTest").forEach { name ->
        sourceSets.getByName(name).kotlin.directories.add("$projectDir/src/sharedTest/java")
        // The recorded day the tests pin their numbers to (src/fixtures/simulated/README.md), not shipped.
        sourceSets.getByName(name).resources.directories.add("$projectDir/src/fixtures")
        // Room's exported schemas, read by DatabaseMigrationTest.
        sourceSets.getByName(name).resources.directories.add("$projectDir/schemas")
    }
    // Unit-tests the MapLibre shader patch and the download of the launch sites that the build applies (buildSrc).
    listOf("maplibre", "launchsites").forEach { name ->
        sourceSets.getByName("test").kotlin.directories.add(
            "$rootDir/buildSrc/src/main/kotlin/com/cloudbasepredictor/buildlogic/$name"
        )
    }

    signingConfigs {
        create("release") {
            val keystorePath = System.getenv("KEYSTORE_PATH")
            if (keystorePath != null) {
                storeFile = file(keystorePath)
                storePassword = System.getenv("KEYSTORE_PASSWORD")
                keyAlias = System.getenv("KEY_ALIAS")
                // Optional: a PKCS12 keystore uses one password for the store and the key.
                keyPassword = System.getenv("KEY_PASSWORD")?.takeIf { it.isNotEmpty() } ?: storePassword
            }
        }
    }

    buildTypes {
        debug {
            applicationIdSuffix = ".debug"
            versionNameSuffix = "-debug"
        }

        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
            val releaseSigningConfig = signingConfigs.findByName("release")
            if (releaseSigningConfig?.storeFile != null) {
                signingConfig = releaseSigningConfig
            }
        }
    }

    buildFeatures {
        buildConfig = true
        compose = true
    }

    splits {
        abi {
            isEnable = buildAbiSplitApks
            reset()
            include(*activeAbiVersionCodeOffsets.keys.toTypedArray())
            isUniversalApk = buildUniversalApk
        }
    }

    // The app has a language setting of its own. Split by language, a Play install would have only the
    // languages of the device and show any other choice in English.
    bundle {
        language {
            enableSplit = false
        }
    }

    // The app uses only Bouncy Castle's lightweight Ed25519 API.
    packaging.resources.excludes += "org/bouncycastle/x509/CertPathReviewerMessages*.properties"

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    testOptions {
        unitTests.isIncludeAndroidResources = true
    }

    lint {
        baseline = file("lint-baseline.xml")
        // Notices of newer versions: Dependabot proposes the updates.
        disable += listOf("AndroidGradlePluginVersion", "GradleDependency", "NewerVersionAvailable")
        // Start lenient: block on errors only, keep warnings non-fatal so the
        // gate begins green. Tighten (warningsAsErrors = true) in a follow-up.
        warningsAsErrors = false
        abortOnError = true
        checkReleaseBuilds = true
    }
}

// The profile that :baselineprofile generates is committed in src/main/generated/baselineProfiles
// (docs/baseline-profile.md). Builds only read it, so F-Droid and release builds need no device.
baselineProfile {
    mergeIntoMain = true
    automaticGenerationDuringBuild = false
    // AndroidX and Compose ship their own profiles, which AGP merges; keeping only these packages
    // holds the committed file under the repository's 1.5 MiB file limit.
    filter {
        include("com.cloudbasepredictor.**")
        include("kotlinx.**")
    }
}

detekt {
    buildUponDefaultConfig = true
    config.setFrom(files("$rootDir/config/detekt/detekt.yml"))
    baseline = file("detekt-baseline.xml")
    // Analyze the Android main + test sources. The KMP engine configures its own sources.
    source.setFrom(files("src/main/java", "src/test/java", "src/androidTest/java", "src/sharedTest/java"))
}

androidComponents {
    onVariants { variant ->
        variant.outputs.forEach { output ->
            val version = requireNotNull(output.versionName.orNull) {
                "versionName must be set to name APK outputs"
            }
            val baseVersionCode = requireNotNull(output.versionCode.orNull) {
                "versionCode must be set to assign APK output version codes"
            }
            val buildTypeName = requireNotNull(variant.buildType) {
                "buildType must be set to name APK outputs"
            }
            val buildTypeSuffix = if (buildTypeName == "release") "" else "_$buildTypeName"
            val abi = output.filters
                .find {
                    it.filterType == com.android.build.api.variant.FilterConfiguration.FilterType.ABI
                }
                ?.identifier
            val outputSuffix = abi?.let { "_$it" } ?: "_universal"

            val versionCodeOffset = if (abi != null) {
                requireNotNull(abiVersionCodeOffsets[abi]) {
                    "Unsupported ABI split output: $abi"
                }
            } else {
                universalVersionCodeOffset
            }
            output.versionCode.set(baseVersionCode * 10 + versionCodeOffset)

            (output as com.android.build.api.variant.impl.VariantOutputImpl).outputFileName.set(
                releaseArtifactFileName(
                    version = version,
                    suffix = "$outputSuffix$buildTypeSuffix",
                    extension = "apk"
                )
            )
        }
    }
}

// MapLibre symbol layers draw nothing on SwiftShader GLES (Android emulator, GPU-less devices).
// Each variant packages a copy of libmaplibre.so with patched shaders. AGP keeps the app's copy
// over the dependency's and logs "2 files found for path 'lib/<abi>/libmaplibre.so'" per ABI.
// verify<Variant>MapLibreShaders fails the build if the merged libraries hold an unpatched copy.
// Details and the upstream issues: buildSrc/.../maplibre/MapLibreShaderPatch.kt.
androidComponents {
    onVariants { variant ->
        val mapLibreJni = variant.runtimeConfiguration.incoming.artifactView {
            attributes { attribute(Attribute.of("artifactType", String::class.java), "android-jni") }
            componentFilter {
                it is ModuleComponentIdentifier && it.group == "org.maplibre.gl" && it.module == "android-sdk"
            }
        }
        val patchTask = tasks.register<PatchMapLibreShadersTask>(
            "patch${variant.name.replaceFirstChar { it.uppercase() }}MapLibreShaders"
        ) {
            mapLibreNativeLibs.from(mapLibreJni.files)
            mapLibreVersion.set(
                mapLibreJni.artifacts.resolvedArtifacts.map { artifacts ->
                    artifacts.map { (it.id.componentIdentifier as ModuleComponentIdentifier).version }
                        .distinct()
                        .joinToString()
                }
            )
        }
        variant.sources.jniLibs?.addGeneratedSourceDirectory(
            patchTask,
            PatchMapLibreShadersTask::outputDirectory,
        )

        val variantName = variant.name.replaceFirstChar { it.uppercase() }
        val verifyTask = tasks.register<VerifyMapLibreShadersTask>("verify${variantName}MapLibreShaders") {
            mergedNativeLibs.set(variant.artifacts.get(SingleArtifact.MERGED_NATIVE_LIBS))
            report.set(layout.buildDirectory.file("intermediates/maplibreShaderCheck/${variant.name}.txt"))
        }
        // Runs with every native library merge, and before the variant's APK or bundle is done.
        tasks.matching {
            it.name in setOf("merge${variantName}NativeLibs", "assemble$variantName", "bundle$variantName")
        }.configureEach {
            if (name.startsWith("merge")) finalizedBy(verifyTask) else dependsOn(verifyTask)
        }
    }
}

// One download for all variants and ABIs. -PrequireLaunchSites=true, set by release.yml, fails without the launch sites.
val downloadLaunchSites = tasks.register<DownloadLaunchSitesTask>("downloadLaunchSites") {
    description = "Downloads the launch sites that ship in the APK"
    addresses.set(providers.gradleProperty("launchSitesAddresses").map { list -> list.split(",").map(String::trim) })
    required.set(providers.gradleProperty("requireLaunchSites").map(String::toBooleanStrict).orElse(false))
    offline.set(gradle.startParameter.isOffline)
}
androidComponents {
    onVariants { variant ->
        variant.sources.assets?.addGeneratedSourceDirectory(
            downloadLaunchSites,
            DownloadLaunchSitesTask::outputDirectory,
        )
    }
}

val releaseVersionName = requireNotNull(android.defaultConfig.versionName) {
    "versionName must be set to name release bundle outputs"
}
val renamedReleaseBundleFileName = releaseArtifactFileName(
    version = releaseVersionName,
    extension = "aab"
)

afterEvaluate {
    tasks.named<FinalizeBundleTask>("signReleaseBundle") {
        finalBundleFile.set(
            layout.buildDirectory.file("outputs/bundle/release/$renamedReleaseBundleFileName")
        )
    }
}

// Robolectric would download its Android itself while the tests run; Gradle caches it and retries.
val robolectricAndroid = configurations.create("robolectricAndroid") { isTransitive = false }

tasks.withType<Test>().configureEach {
    // Some unit tests read the translations themselves.
    inputs.dir("src/main/res").withPathSensitivity(PathSensitivity.RELATIVE)
    val androidJar: FileCollection = files(robolectricAndroid)
    inputs.files(androidJar).withNormalizer(ClasspathNormalizer::class)
    jvmArgumentProviders.add {
        listOf(
            "-Drobolectric.offline=true",
            "-Drobolectric.dependency.dir=${androidJar.singleFile.parent}",
        )
    }
}

ksp {
    arg("room.generateKotlin", "true")
    arg("room.schemaLocation", "$projectDir/schemas")
}

dependencies {
    implementation(project(":shared"))

    implementation(platform(libs.androidx.compose.bom))
    androidTestImplementation(platform(libs.androidx.compose.bom))

    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.navigation.compose)
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.material.icons.extended)
    implementation(libs.material)
    implementation(libs.androidx.appcompat)
    implementation(libs.maplibre.compose)

    implementation(libs.androidx.room.runtime)
    implementation(libs.androidx.room.ktx)
    ksp(libs.androidx.room.compiler)

    implementation(libs.androidx.sqlite)
    implementation(libs.metrox.viewmodel.compose)

    implementation(libs.kotlinx.serialization.json)
    implementation(libs.okhttp)
    implementation(libs.bouncycastle)
    implementation(libs.timber)
    // Compiles the Baseline Profile on installs that do not come from Google Play (F-Droid, APKs).
    implementation(libs.androidx.profileinstaller)
    baselineProfile(project(":baselineprofile"))

    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.ktor.client.mock)
    testImplementation(platform(libs.androidx.compose.bom))
    testImplementation(libs.androidx.junit)
    testImplementation(libs.androidx.test.runner)
    testImplementation(libs.androidx.compose.ui.test.junit4)
    testImplementation(libs.robolectric)
    robolectricAndroid(libs.robolectric.android)

    androidTestImplementation(libs.kotlinx.coroutines.test)
    androidTestImplementation(libs.ktor.client.mock)
    androidTestImplementation(libs.androidx.junit)
    androidTestImplementation(libs.androidx.test.runner)
    androidTestImplementation(libs.androidx.uiautomator)
    androidTestImplementation(libs.androidx.compose.ui.test.junit4)
    androidTestImplementation(libs.androidx.room.testing)

    debugImplementation(libs.androidx.compose.ui.tooling)
    debugImplementation(libs.androidx.compose.ui.test.manifest)
}

tasks.register("connectedInstrumentationTest") {
    description = "Run instrumentation tests (excluding live backend and screenshot)"
    group = "verification"
    dependsOn("connectedDebugAndroidTest")
}

tasks.register("connectedLiveBackendTest") {
    description = "Run live backend tests against the real Open-Meteo API (requires emulator/device and network)"
    group = "verification"
    dependsOn("connectedDebugAndroidTest")
}

tasks.register("connectedScreenshotTest") {
    description = "Run screenshot capture tests (requires emulator/device)"
    group = "verification"
    dependsOn("connectedDebugAndroidTest")
}

tasks.register("connectedDesignSystemScreenshotTest") {
    description = "Run broad design-system screenshot capture tests (requires emulator/device)"
    group = "verification"
    dependsOn("connectedDebugAndroidTest")
}
