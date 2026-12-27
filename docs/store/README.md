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

One set of eight pictures for Google Play, F-Droid (the same files in
`fastlane/metadata/android/en-US/images/phoneScreenshots/`) and the README, which
shows the files of this directory. 1080×1920 (9:16), opaque 24-bit PNG: a caption
and the app in a phone frame, captured from the published 1.11.0.

| File | Shows | Data |
|---|---|---|
| `01-map.png` | Launch sites and favourites around Lake Lucerne | live map tiles, launch sites of the APK |
| `02-favourites.png` | Favourites with the coming days, nearest first | Simulated source |
| `03-thermic.png` | Thermic view, Saint-André, 17 June 2025 | recorded day |
| `04-wind-foehn.png` | Wind with the foehn strip, Gurschen, 23 October 2025 | recorded day |
| `05-foehn-sheet.png` | Foehn sheet of the same day | recorded day |
| `06-sounding.png` | Sounding (Skew-T log-P) with the values at a tapped point, Saint-André, 17 June 2025 | recorded day |
| `07-clouds.png` | Clouds, sun and rain, Brauneck | Simulated source |
| `08-dark.png` | Wind in the dark theme, Saint-André, 17 June 2025 | recorded day |

How the captures are made:

- `scripts/store/capture-pictures.sh` starts a local stand-in for Open-Meteo on the
  emulator, as the update check of the CI does (`scripts/ci/stand-in-device.sh`).
  It answers with the days in `scripts/store/recorded-days/`, unchanged, while the
  device clock is set to their first day. Forecasts do not come from the real service.
- The Simulated source (Settings > Data source) shows the recorded days that ship
  with the app (`app/src/main/assets/simulated/`).
- `scripts/store/capture-screenshots.mjs` drives the app with uiautomator dumps and
  `adb shell input` events, with a clean status bar (System UI demo mode, 10:30). It
  captures every view in the light and the dark theme at 1080×2400 to
  `build/store/raw/`; the landing page uses the same captures.
- Clock, time zone, screen size, proxy and trust store are restored at the end, and
  the app is uninstalled. If the script says that something was not undone, reboot
  the emulator.
- The web pictures of the README (`docs/screenshots/`) come from
  `scripts/store/capture-web.mjs`: the published site with the thermic view of the
  same recorded day at Saint-André, 17 June 2025. They are kept as they are when
  those captures are missing.

## Feature graphic and icon

- `images/icon.png`: the launcher icon source `scripts/store/launcher-icon.svg`
  drawn at 512×512 over the background colour from
  `app/src/main/res/drawable/ic_launcher_background.xml`; it shows the full
  108dp canvas. Saved as a 32-bit PNG (RGBA, fully opaque), and the same file as
  `fastlane/metadata/android/en-US/images/icon.png` for F-Droid.
- `images/featureGraphic.png`: an HTML template rendered with Playwright
  Chromium: brand colours from `ui/theme/Color.kt`, the icon above, and the
  captures of the thermic view and the map in phone frames. Saved as a 24-bit PNG
  without an alpha channel.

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

Requirements: Node.js with the repository's `npm ci` (Playwright and its Chromium),
ImageMagick 7 (`magick`), OpenSSL 3.4 or later, and an x86_64 emulator with root
(a "Google APIs" or AOSP image), 1080 pixels wide at density 420, that `adb` can
reach. If several devices are connected, set `ANDROID_SERIAL`.

1. Download the published APK:

   ```bash
   mkdir -p build/store
   gh release download --repo CloudbasePredictor/CloudbasePredictor --pattern '*_x86_64.apk' --dir build/store
   ```

2. Capture the app (about 25 minutes on a software-rendered emulator) and the web
   version for the README (about half a minute):

   ```bash
   npm ci
   bash scripts/store/capture-pictures.sh build/store/CloudbasePredictor_v1.11.0_x86_64.apk
   node scripts/store/capture-web.mjs
   ```

3. Render the picture set, the icon and the feature graphic:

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
