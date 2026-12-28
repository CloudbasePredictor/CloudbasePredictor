# Recorded days of the picture set

Answers of the [Open-Meteo historical forecast API](https://open-meteo.com/en/docs/historical-forecast-api) with the
model `icon_seamless` (DWD ICON), which the store pictures show (`docs/store/README.md`). Weather data by
[Open-Meteo.com](https://open-meteo.com/), licensed [CC BY 4.0](https://creativecommons.org/licenses/by/4.0/).

| File | Place asked for | Days | Shown |
|---|---|---|---|
| `saint-andre-2025-06-17.json` | Saint-André-les-Alpes, 43.975, 6.52 | 17–23 June 2025 | thermic, wind and sounding of 17 June; thermic in the web picture |
| `gurschen-2025-10-21.json` | Gurschen, 46.6169, 8.59688 | 21–27 October 2025 | wind and south foehn of 23 October |
| `lugano-zurich-2025-10-21.json` | 46.0, 8.96 and 47.48, 8.54 | 21–27 October 2025 | pressure curve of the foehn sheet |

The files are not compressed: F-Droid's scanner refuses archives in the source.

The recorded values are unchanged. The answers are cut to seven days, `generationtime_ms` is dropped, and the UTC
offset is that of the recorded days (the archive gives the offset of the moment it is asked). `convective_inhibition` is
null: the archive has none for this model.

Requests: `https://historical-forecast-api.open-meteo.com/v1/forecast?latitude=<lat>&longitude=<lon>&models=icon_seamless&timezone=Europe/Berlin&start_date=<first day>&end_date=<last day>&hourly=<hourly>&daily=<daily>`

- Places: `hourly` is `temperature_2m,dew_point_2m,wind_speed_10m,wind_direction_10m,surface_pressure,cloud_cover_low,cloud_cover_mid,cloud_cover_high,precipitation,shortwave_radiation,precipitation_probability,wind_gusts_10m,cape,convective_inhibition,freezing_level_height,sunshine_duration,is_day`
  and `temperature`, `dew_point`, `wind_speed`, `wind_direction` and `geopotential_height` at 1000, 975, 950, 925, 900,
  850, 800, 700, 600, 500, 400, 300 and 250 hPa (`temperature_1000hPa` and so on); `daily` is
  `temperature_2m_max,temperature_2m_min,weather_code`.
- Lugano and Zurich, in one request: `latitude=46.0,47.48&longitude=8.96,8.54&hourly=pressure_msl,relative_humidity_2m`,
  no `daily`.
