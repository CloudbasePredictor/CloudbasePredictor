# Google Play store listing

Listing texts and graphics for Google Play. Every image is produced by a
script; nothing is edited by hand.

| File | Play field | Limits | Produced by |
|---|---|---|---|
| `title.txt` | App name | 30 characters | written by hand |
| `short_description.txt` | Short description | 80 characters | written by hand |
| `full_description.txt` | Full description | 4000 characters | written by hand |
| `images/icon.png` | App icon | 512×512, 32-bit PNG | `scripts/store/render-launcher-icon.mjs` |
| `images/featureGraphic.png` | Feature graphic | 1024×500, PNG without alpha | `scripts/store/render-graphics.mjs` |
| `images/phoneScreenshots/*.png` | Phone screenshots | 2–8, 9:16, 24-bit PNG | `scripts/store/render-graphics.mjs` |

The texts are adapted from `fastlane/metadata/android/en-US/` and the README.
The data attributions follow the About screen
(`app/src/main/res/values/strings.xml`, `about_*` and `map_attribution_*`).

## Phone screenshots

1080×1920 (9:16), opaque 24-bit PNG: a caption and the app in a phone frame. The
app is captured from a release build on an emulator with a clean status bar
(System UI demo mode, clock 10:30).

| File | Shows |
|---|---|
| `01-map-launch-sites.png` | Map around Lake Lucerne with ParaglidingEarth launch sites and favourites |
| `02-launch-site-card.png` | Brauneck launch-site card |
| `03-thermic-forecast.png` | Thermic view: updraft, thermal top, cloud layer |
| `04-stuve-sounding.png` | Sounding (Skew-T log-P) view |
| `05-wind-forecast.png` | Wind view with freezing level and cumulus base |
| `06-cloud-forecast.png` | Cloud, sunshine, radiation and rain view |
| `07-favourites.png` | Favourites list |
| `08-stuve-sounding-dark.png` | Sounding view in the dark theme |

The same captures make two more sets:

- `fastlane/metadata/android/en-US/images/phoneScreenshots/` for F-Droid: thermic,
  wind, sounding and cloud views in the light and the dark theme, without a frame.
- `docs/screenshots/` for the README: the same views in a phone frame, a sounding
  with a point selected, and the web version in a browser window. The web pictures
  come from `build/store/raw/web-light.png` and `web-dark.png` (1200×750 browser
  captures made by hand) and are skipped when those are missing.

How the script works:

- It installs the APK on a clean state (uninstall, then `adb install -g`) and
  drives the app with uiautomator dumps and `adb shell input` events.
- Forecast views use the app's **Simulated** data source (Settings > Data
  source): five recorded Open-Meteo ICON Seamless days for Brauneck
  (`app/src/main/assets/simulated/`), whose dates the app moves to today. Each
  view is taken on the day that shows it best (`FORECAST_VIEWS`): thermic and
  the sounding on the thermals day, wind with the foehn strip on the foehn day,
  clouds on the thunderstorm day. While those views are
  captured, the device clock is set to 18 April 2026 10:30 Europe/Berlin, which
  fixes the day chips and the status bar; the clock and time zone are restored
  afterwards.
- The map and launch-site views use live map tiles (OpenFreeMap), so the
  device needs network access. Launch sites come from the snapshot bundled in
  the APK.
- The map camera is positioned with test location providers
  (`cmd location providers`) and the app's "Current location" button, then
  zoomed with mouse-wheel events.
- Favourites are added through "Add manually" in the list of places: first
  the showcase places of the Simulated data (Wallberg, Blomberg, Herzogstand,
  Nebelhorn, Bassano), each with a week of its own; Brauneck is saved with the
  forecast-screen star. The list of places (07) is taken on the simulated day
  with the device location in Lenggries, below the Brauneck, after a tap on
  "Load forecast" of each row that asks for it. The three Swiss summits of the
  map overview (01) are saved only after that.
- The dark views start from a second clean installation, so both themes show the
  same altitude range.
- Raw captures go to `build/store/raw/`; the script converts them to opaque
  24-bit PNGs with ImageMagick. It also copies `Roboto-Regular.ttf` from the
  device to `build/store/fonts/` for the feature graphic.

The screenshots were captured at commit `f1385d8`, the first with the showcase
days of the Simulated data, on a 1080×1920 emulator at density 420; the map
(01), the launch-site card (02) and the list of places (07) again with the map
of search bar chips and sheets, from the release build of the branch that
brought them.

**Map rendering on the software-GL emulator.** Master patches the MapLibre
shaders (since `1a048a3`) so map symbols (launch-site flags, favourite markers,
place labels) draw on SwiftShader, so a release build from master renders them
on an emulator.

## Feature graphic and icon

- `images/icon.png`: the launcher icon source `scripts/store/launcher-icon.svg`
  drawn at 512×512 over the background colour from
  `app/src/main/res/drawable/ic_launcher_background.xml`; it shows the full
  108dp canvas. Saved as a 32-bit PNG (RGBA, fully opaque), and the same file as
  `fastlane/metadata/android/en-US/images/icon.png` for F-Droid.
- `images/featureGraphic.png`: an HTML template rendered with Playwright
  Chromium: brand colours from `ui/theme/Color.kt`, the icon above, and the
  screenshots `03-thermic-forecast.png` and `01-map-launch-sites.png` in phone
  frames. Saved as a 24-bit PNG without an alpha channel.

The web app's `favicon.ico`, `apple-touch-icon.png`, `icon-192.png` and
`icon-512.png` in `webApp/src/wasmJsMain/resources/` are drawn the same way.

After a change to `scripts/store/launcher-icon.svg`, render everything made from
it (ImageMagick 7 only):

```bash
node scripts/store/render-launcher-icon.mjs
node scripts/web/render-icons.mjs
```

The first script writes the adaptive icon layers (vector drawables, also the
one-colour layer for themed icons and the green debug version), the launcher
bitmaps for Android 7.1 and the store icon.

## Regenerate

Requirements: JDK and Android SDK for the build, Node.js with the repository's
`npm ci` (Playwright and its Chromium), ImageMagick 7 (`magick`), and a
1080×1920 emulator or device that `adb` can reach. If several devices are
connected, set `ANDROID_SERIAL`.

1. Build and sign a release APK from master. A throwaway signing key is enough:

   ```bash
   git fetch origin master
   git worktree add --detach ../wt-store-capture origin/master
   cd ../wt-store-capture
   mkdir -p build/store
   keytool -genkeypair -keystore build/store/capture.keystore -storepass capture -keypass capture \
     -alias capture -keyalg RSA -keysize 2048 -validity 30 -dname CN=capture
   KEYSTORE_PATH="$PWD/build/store/capture.keystore" KEYSTORE_PASSWORD=capture KEY_ALIAS=capture \
     ./gradlew :app:assembleRelease
   ```

   The APK for an x86_64 emulator is
   `app/build/outputs/apk/release/CloudbasePredictor_v1.10.2_x86_64.apk`
   (the version in the name follows `versionName`).

2. Capture the screenshots (about 15–20 minutes on a software-rendered
   emulator), from the repository that holds `docs/store/`:

   ```bash
   npm ci
   node scripts/store/capture-screenshots.mjs \
     --apk ../wt-store-capture/app/build/outputs/apk/release/CloudbasePredictor_v1.10.2_x86_64.apk
   ```

   The script uninstalls the app first, so its data on the device is lost.

3. Render the framed screenshots, the icon and the feature graphic:

   ```bash
   node scripts/store/render-graphics.mjs
   ```

4. Check sizes and channels:

   ```bash
   magick identify -format "%f %wx%h %[channels]\n" docs/store/images/*.png docs/store/images/phoneScreenshots/*.png
   ```

## Optional AI-generated assets

The pipeline does not depend on generated art. One image could gain from it,
as an option:

- **Feature graphic background:** a generated landscape (mountains, cumulus,
  a paraglider) could replace the gradient behind the phone frames. Commit the
  generated image and reference it from the template so the render stays
  reproducible.
