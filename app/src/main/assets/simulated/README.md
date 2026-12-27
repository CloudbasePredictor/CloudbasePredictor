# Simulated Forecast Data

Recorded Open-Meteo answers that the "Simulated" data source shows: deterministic, network-free forecasts for
screenshots, store images and instrumentation tests. All come from the
[Open-Meteo historical forecast API](https://open-meteo.com/en/docs/historical-forecast-api) with the model
`icon_seamless` (DWD ICON), recorded once by `scripts/simulated/record-showcase.mjs`. Weather data by
[Open-Meteo.com](https://open-meteo.com/), licensed [CC BY 4.0](https://creativecommons.org/licenses/by/4.0/).

The answers keep the shape of the API, so the app reads them with its own decoder. Only `generationtime_ms` and the
relative humidity and cloud cover of the pressure levels (`relative_humidity_<level>hPa`, `cloud_cover_<level>hPa`),
which the recording asked for and the app does not read, are dropped, the UTC offset is that of the recorded days
(the archive gives the offset of the moment it is asked), and the dates are moved to 2026-07-01 and the days after
it. The app moves them to today again. Each file also has a top-level `meta` field with the source, the licence and
the recorded date of each shown day, so a copied file keeps its attribution; the app ignores it.
`showcase_places.json` holds `meta` and `places`, `showcase_foehn_points.json` holds `meta` and `points`.

## brauneck_showcase.json

Five past days at Brauneck Süd (47.66347, 11.52365; grid cell 1523 m ASL), each asked for with
everything the charts can show (`BRAUNECK_HOURLY`, `BRAUNECK_DAILY` of `scripts/simulated/record-showcase.mjs`) and
stitched into five consecutive days:

| Day | Shown as   | Recorded day | Shows                                                        |
|-----|------------|--------------|--------------------------------------------------------------|
| 0   | 2026-07-01 | 2025-07-01   | strong thermals with cumulus                                 |
| 1   | 2026-07-02 | 2025-07-19   | cumulus towers and thunderstorm threat, showers later        |
| 2   | 2026-07-03 | 2024-09-26   | south foehn: gusts, a jet to the top of the wind chart, rain |
| 3   | 2026-07-04 | 2025-06-22   | nearly blue: no cloud base, cumulus outlines in 2 hours      |
| 4   | 2026-07-05 | 2026-04-18   | spring cumulus (the day of the test fixture, asked in full)  |

The levels 875, 750, 650, 550, 450 and 350 hPa and `lifted_index`, `convective_inhibition` and
`boundary_layer_height` are null: ICON Seamless has none of them in the archive.

Source of each day:
`https://historical-forecast-api.open-meteo.com/v1/forecast?latitude=47.66347&longitude=11.52365&models=icon_seamless&timezone=auto&start_date=<day>&end_date=<day>&hourly=<BRAUNECK_HOURLY>&daily=<BRAUNECK_DAILY>`

## brauneck_terrain_heights.json

25 terrain heights in metres around the same place, recorded from the Open-Meteo elevation API: the place itself and
then 8 directions clockwise from north at 2, 5 and 10 km.

## showcase_places.json

A varied week for the list of places at more favourites, recorded from 2025-07-14 to 2025-07-27 (two weeks weigh as
much as one day) and shown from 2025-07-19 to 2025-07-23: full and short days, rain, wind, low and weak thermals
(Blomberg on the last day). Each entry holds the place as asked for, the answer of the API as `forecast` and, as
`terrainHeightsM`, the heights around the place from the Open-Meteo elevation API at the points the app asks for
with real data (as in `brauneck_terrain_heights.json`). To keep the request small it has only the variables of the
summary of the list: the core variables of the charts, the 10 m gusts and `is_day`; the
charts of these places therefore miss the extra levels, the rain probability, sunshine, CAPE and the freezing level.

| Place       | Asked for         |
|-------------|-------------------|
| Blomberg    | 47.74, 11.505     |
| Herzogstand | 47.608, 11.329    |
| Wallberg    | 47.6611, 11.7907  |
| Nebelhorn   | 47.421, 10.342    |
| Bassano     | 45.804, 11.766    |

A place within 2 km of one of them gets its days in the app, every other place the Brauneck days.

## showcase_foehn_points.json

The sea-level pressure (`pressure_msl`) and the relative humidity at 2 m (`relative_humidity_2m`) at the fixed
points of the foehn rule, Lugano (46.00, 8.96), Zurich-Kloten (47.48, 8.54), Bolzano (46.50, 11.35) and Innsbruck
(47.26, 11.39), for the same five days as `brauneck_showcase.json` and stitched the same way; each entry holds the
point as asked for and the answer of the API as `forecast`. The simulated foehn of the app comes from the pressure
of the foehn day (2024-09-26) at these points; on the other days the south point takes the pressure of the north
point, so that foehn shows on that day only (`app/.../data/datasource/SimulatedFoehnPressure.kt`). The other days
are calm in the recording too, but for a short jump of the pressure in a thunderstorm in the evening of day 0.
The humidity stays as recorded, for the dry-air step south of the ridge, and each day keeps the month and clock of
the date it was recorded on (`meta.days`), so the September foehn day shows its level and numbers in any month.
The recording has no 2 m temperature and no Brenner point, so the cold-air step north of the ridge in Tyrol does
not apply to it and those places take the pressure-only limits and numbers.

## Usage

When `DataSourcePreference.SIMULATED` is selected in settings, the app reads these files via the Android
AssetManager and converts them to `HourlyForecastData`, the same model the real API path produces. The tests that
pin numbers use the frozen day in `app/src/fixtures/simulated/` instead.
