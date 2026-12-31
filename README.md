# [Cloudbase Predictor](https://cloudbasepredictor.github.io/landing/#install)

<p>
  <a href="https://f-droid.org/packages/com.cloudbasepredictor/">
    <img src="https://f-droid.org/badge/get-it-on.png" alt="Get it on F-Droid" height="80" />
  </a>
  <a href="https://github.com/CloudbasePredictor/CloudbasePredictor/releases/latest">
    <img src="https://raw.githubusercontent.com/Kunzisoft/Github-badge/main/get-it-on-github.png" alt="Get it on GitHub" height="80" />
  </a>
  <a href="https://play.google.com/store/apps/details?id=com.cloudbasepredictor">
    <img src="https://play.google.com/intl/en_us/badges/static/images/badges/en_badge_web_generic.png" alt="Get it on Google Play" height="80" />
  </a>
</p>

Weather forecast app for soaring and free-flight pilots (paragliding, hang-gliding, sailplanes).

Built with Jetpack Compose, it visualises atmospheric sounding data from [Open-Meteo](https://open-meteo.com/) so you can quickly assess thermic conditions, wind profiles, and cloud cover for your flying site.

Website: [cloudbasepredictor.github.io/landing/](https://cloudbasepredictor.github.io/landing/)

Web app: [cloudbasepredictor.github.io/CloudbasePredictor/](https://cloudbasepredictor.github.io/CloudbasePredictor/)

Privacy policy: [cloudbasepredictor.github.io/CloudbasePredictor/privacy/](https://cloudbasepredictor.github.io/CloudbasePredictor/privacy/)

How accurate the thermal, foehn, wind and rain forecasts are, and what was not checked: [Forecast accuracy](docs/forecast-accuracy.md)

Feedback and discussion on Telegram: [English](https://t.me/cloudbasepredictor_en) · [Русский](https://t.me/cloudbasepredictor_ru)

## Google Play testing

Google Play releases go to a closed test first. To join it:

1. Join the [Cloudbase Predictor testers group](https://groups.google.com/g/cloudbase-predictor-testers) with your Google account.
2. Open the [testing page](https://play.google.com/apps/testing/com.cloudbasepredictor) with the same account and tap "Become a tester".
3. Install [Cloudbase Predictor from Google Play](https://play.google.com/store/apps/details?id=com.cloudbasepredictor).

## Preview

<p align="center">
  <img src="docs/store/images/phoneScreenshots/01-map.png" width="180" alt="Launch sites and favorites on the map around Lake Lucerne" />
  <img src="docs/store/images/phoneScreenshots/02-favourites.png" width="180" alt="Favorite places side by side with the usable thermals of the coming days" />
  <img src="docs/store/images/phoneScreenshots/03-thermic.png" width="180" alt="Thermic forecast of a day with cumulus at Saint-André" />
  <img src="docs/store/images/phoneScreenshots/04-wind-foehn.png" width="180" alt="Wind by height at Gurschen with dangerous south foehn marked under the chart" />
</p>

<p align="center">
  <img src="docs/store/images/phoneScreenshots/05-foehn-sheet.png" width="180" alt="Foehn sheet with the likelihood in ten days like this and the pressure curve" />
  <img src="docs/store/images/phoneScreenshots/06-sounding.png" width="180" alt="Stüve diagram of the air over Saint-André at noon with the values at 2.1 km" />
  <img src="docs/store/images/phoneScreenshots/07-clouds.png" width="180" alt="Sunshine, radiation, cloud layers and rain at Brauneck" />
  <img src="docs/store/images/phoneScreenshots/08-dark.png" width="180" alt="Wind by height at Saint-André in the dark theme" />
</p>

<p align="center">
  <picture>
    <source media="(prefers-color-scheme: dark)" srcset="docs/screenshots/web-dark.png" />
    <img src="docs/screenshots/web-light.png" width="600" alt="Web version with the map beside the forecast" />
  </picture>
</p>

## Features

- **Thermic forecast** — thermal strength, thermal top, and cloudbase estimates across the day
- **Wind forecast** — wind speed and direction at every pressure level, colour-coded
- **Stüve diagram** — atmospheric sounding with temperature and dew-point profiles (strictly speaking a Skew-T log-P; many pilots call it Stüve)
- **Cloud forecast** — cloud cover at low, mid, and high levels
- **Multiple models** — ICON Seamless, ICON D2, GFS Seamless, and more via Open-Meteo
- **Favourite places** — save your flying sites, switch between them instantly, and choose whether Favorites opens on startup
- **Interactive map** — pick any location on an OpenStreetMap-based map to get a forecast
- **Launch sites** — browse launches with wind directions, descriptions and flying rules from ParaglidingEarth, FFVL and HPGT, also offline, and disable launch-site loading when you do not need it
- **Selectable map layers** — switch between OpenFreeMap, OpenTopoMap, NASA GIBS true-colour imagery (VIIRS NOAA-20), and Esri World Imagery
- **Pinch-to-zoom** — adjust the visible altitude range on all chart views
- **Dark theme** — full Material 3 dark-mode support

## Tech Stack

- Kotlin Multiplatform and Compose Multiplatform for shared Android and web forecast UI
- Material 3 for app theming and components
- MapLibre Compose on Android and DOM-hosted MapLibre GL JS on web
- Ktor and Kotlinx Serialization for forecast API access
- Room for local forecast and place storage

## Building

```bash
git clone https://github.com/CloudbasePredictor/CloudbasePredictor.git
cd CloudbasePredictor
./gradlew :app:assembleDebug

# Production Kotlin/Wasm site
BINARYEN_CORES=4 ./gradlew :webApp:wasmJsBrowserDistribution
```

### Launch sites in the APK

The build downloads the published [launch sites](https://github.com/open-paragliding/launch-sites) (about 11 MB,
less when compressed) and the English translations, then puts them into the APK for the first start without network. The addresses are in
`gradle.properties` (`launchSitesAddresses`); the second one is asked when the first has no usable set. The task
`:app:downloadLaunchSites` verifies the manifest's Ed25519 signature, then checks the downloaded files against
the sizes and SHA-256 values in the manifest and English translation index. Temporary failures get one retry per address.

- If the build can verify the launches but cannot load their English translations from either address, the APK
  ships the launches and the build warns. If the launches also fail, the app loads them from the network.
- A downloaded set is used again for a day, and with `--offline` for as long as it is there.
  `./gradlew :app:downloadLaunchSites --rerun` gets a new one.
- With `-PrequireLaunchSites=true` the build always downloads and requires the launch sites and any listed
  English translations. The release workflow builds this way.

## Testing

| Tests | Command | Runs in CI |
|---|---|---|
| Unit (JVM) | `./gradlew :app:testDebugUnitTest` | every pull request |
| Engine and shared (JVM, browser Wasm) | `./gradlew :engine:allTests :shared:allTests` | every pull request |
| Web browser | `./gradlew :webApp:wasmJsBrowserTest` | every pull request |
| Instrumentation (emulator, simulated data) | `./gradlew :app:connectedInstrumentationTest` | daily (periodic) |
| Screenshot capture (emulator, simulated data) | `./gradlew :app:connectedScreenshotTest` | daily (periodic), or manually |
| Live backend (emulator, real Open-Meteo API) | `./gradlew :app:connectedLiveBackendTest` | only on request: `gh workflow run periodic.yml -f checks=live-backend` |

Run live backend tests only for a targeted manual check, never in regular or scheduled runs:
Open-Meteo provides its API for free, and the tests should not add load to it. One forecast request a
day checks that its answers still fit the app ([Open-Meteo answers](docs/ci.md#open-meteo-answers-githubworkflowsopen-meteo-checkyml)).

Production bundle, Chromium parity, and mobile WebKit input checks are
documented in [Web release gates](docs/web-release-gates.md). The CI
workflows and their local equivalents are described in [CI](docs/ci.md).

The engine also checks [independent atmospheric references](docs/forecast-calculation-references.md),
with documented sources and numerical tolerances, alongside its golden regression fixtures.

## Data Sources and Maps

- Forecast data is provided by [Open-Meteo](https://open-meteo.com/), including pressure-level forecast profiles from models such as ICON and GFS.
- Terrain heights come from [Copernicus DEM GLO-90](https://dataspace.copernicus.eu/explore-data/data-collections/copernicus-contributing-missions/collections-description/COP-DEM). Both apps read them from the project's own [terrain-grid site](https://cloudbasepredictor.github.io/terrain-grid/).
- Paragliding launch site data combines [ParaglidingEarth](https://paragliding.earth/) (CC BY-SA 3.0), the [FFVL flying sites](https://www.data.gouv.fr/datasets/terrains-de-pratique-de-la-ffvl-federation-francaise-de-vol-libre) (Licence Ouverte 2.0) and [HPGT flysteder](https://flysteder.hpgt.com/) (CC BY 4.0) under Creative Commons Attribution-ShareAlike 4.0. The project builds it in the repository [launch-sites](https://github.com/open-paragliding/launch-sites), whose [NOTICE](https://open-paragliding.github.io/launch-sites/v2/combined-by-sa/NOTICE.txt) lists the sources and changes, and publishes it on GitHub Pages and openlaunches.org. Both apps use GitHub Pages first, with openlaunches.org as a fallback. The Android app also ships a copy for use without network. Launch-site loading can be disabled in Settings.
- Map layers include the [OpenFreeMap](https://openfreemap.org/) Liberty style, [OpenTopoMap](https://opentopomap.org/about), [NASA GIBS](https://www.earthdata.nasa.gov/engage/open-data-services-software/earthdata-developer-portal/gibs-api) true-colour imagery from the VIIRS NOAA-20 Corrected Reflectance product, and [Esri World Imagery](https://server.arcgisonline.com/ArcGIS/rest/services/World_Imagery/MapServer).
- OpenFreeMap uses [OpenMapTiles](https://openmaptiles.org/) and data from [OpenStreetMap contributors](https://www.openstreetmap.org/copyright). OpenTopoMap uses data from OpenStreetMap contributors and SRTM, with map style by OpenTopoMap (CC-BY-SA).
- Maps use [MapLibre Compose](https://maplibre.org/maplibre-compose/) and MapLibre for Android; the web app embeds MapLibre GL JS in a DOM host.

## License

This project is licensed under the [GNU General Public License v3.0 or later](LICENSE).

Google Play and the Google Play logo are trademarks of Google LLC.
