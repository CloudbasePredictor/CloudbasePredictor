# Baseline Profile

The app ships a Baseline Profile: the classes and methods that the start and the first forecast
run, compiled ahead of time after an install or update. Google Play compiles it on install;
elsewhere (F-Droid, an APK from the GitHub release) `androidx.profileinstaller` compiles it in the
background after the first starts.

- `app/src/main/generated/baselineProfiles/baseline-prof.txt` is the profile, kept in the
  repository. Builds only read it (`automaticGenerationDuringBuild = false` in
  `app/build.gradle.kts`), so the release, CI and F-Droid builds need no device and never run the
  generator.
- The profile keeps only the app's own classes and `kotlinx.*` (the `filter` in
  `app/build.gradle.kts`): AndroidX and Compose ship their own profiles, which AGP merges into the
  app's, and the filter holds the committed file under the repository's 1.5 MiB file limit.
- The text file is only the build's input. The APK ships `assets/dexopt/baseline.prof`, a compressed
  binary of class and method indices in the minified dex, a small fraction of the text file;
  ART uses it while it is under 1.5 MB.
- `baselineprofile/` is the generator: a `com.android.test` module with the
  `androidx.baselineprofile` plugin and one journey, `BaselineProfileGenerator`, that starts the
  app, switches to the bundled simulated forecast, opens the Launch sites and Recent sheets from
  the chips of the map and then a forecast from the map. It never
  calls Open-Meteo.

## Regenerate

After larger changes to the start, the map or the forecast screen, or after a Compose or other
large dependency update. It needs an emulator or device with API 33 or later and English as the
system language:

```sh
./gradlew :app:generateBaselineProfile
```

The plugin builds the `nonMinifiedRelease` variant, runs the generator and writes the result to
`app/src/main/generated/baselineProfiles/`. Commit the changed file; if the run found no device or
no test result, the plugin leaves the directory empty, so check that the file is still there.

Where Gradle cannot run instrumented tests on the device, run the generator by hand:

```sh
./gradlew :app:assembleNonMinifiedRelease :baselineprofile:assembleNonMinifiedRelease
adb install -r app/build/outputs/apk/nonMinifiedRelease/CloudbasePredictor_v<version>_<abi>_nonMinifiedRelease.apk
adb install -r -t baselineprofile/build/outputs/apk/nonMinifiedRelease/baselineprofile-nonMinifiedRelease.apk
adb shell am instrument -w \
    -e class com.cloudbasepredictor.baselineprofile.BaselineProfileGenerator \
    -e targetAppId com.cloudbasepredictor \
    -e androidx.benchmark.enabledRules BaselineProfile \
    com.cloudbasepredictor.baselineprofile/androidx.test.runner.AndroidJUnitRunner
mkdir -p build/baseline-profile
adb pull /sdcard/Android/media/com.cloudbasepredictor.baselineprofile/ build/baseline-profile/
```

and apply the same filter while copying the result, since by hand the plugin's filter does not run:

```sh
grep -E '^[HSP]*L(com/cloudbasepredictor|kotlinx)/' \
    build/baseline-profile/com.cloudbasepredictor.baselineprofile/BaselineProfileGenerator_startAndOpenForecast-baseline-prof.txt \
    > app/src/main/generated/baselineProfiles/baseline-prof.txt
```

To check the result, `unzip -l` on a release APK lists `assets/dexopt/baseline.prof`.
