# Recorded test days

## brauneck_icon_seamless_20260418.json

The answer of the Open-Meteo forecast API for one run, ICON Seamless, Brauneck Süd (47.66347, 11.52365; grid cell
1523 m ASL), 18 April 2026. The simulated data source showed it before the showcase days
(`app/src/main/assets/simulated/`); it stays frozen here so that the tests that pin numbers to it (the engine golden
fixture, the Stüve parcel, the list of places, the forecast cache and the web release gates) keep them. It is not
part of the app: Gradle adds this folder to the Java resources of the unit tests and of the instrumentation test APK
(`RecordedDayFixture`), and some JVM tests and the web gates read the file directly.

| Block         | Entries | Interval | Description                                      |
|---------------|---------|----------|--------------------------------------------------|
| `hourly`      | 24      | 1 h      | Full surface + 14 pressure levels (1000–500 hPa) |
| `minutely_15` | 96      | 15 min   | Surface T, Td, precip, wind, radiation, is_day   |
| `daily`       | 1       | —        | Tmax, Tmin, weather_code, sunrise, sunset        |

The hourly `wind_gusts_10m` values were added later from the Open-Meteo historical forecast API for the same day and
model (`icon_seamless`), since the snapshot predates the gust request. Weather data by
[Open-Meteo.com](https://open-meteo.com/), licensed [CC BY 4.0](https://creativecommons.org/licenses/by/4.0/).

The terrain heights of the place are in `app/src/main/assets/simulated/brauneck_terrain_heights.json`.

## chamonix_arome_seamless_20261227.json

One winter day without thermals, 27 December 2026, from the answer for AROME Seamless (`meteofrance_arome_seamless`),
Chamonix (45.92, 6.87), downloaded on 26 December 2026. It has 24 hours with 17 pressure levels; the values that the
model never delivers are left out. `UnknownThermalsTest` takes values away from it. Same source and license as above.
