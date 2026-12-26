# Atmospheric calculation references

`AtmosphericReferenceTest` and `AtmosphericReferenceData` in `engine/src/commonTest` provide
published numerical examples and independently derived analytic cases. They run on JVM and
Wasm without files, network access, Python, or another scientific library at test time.
They complement `GoldenFixtureTest`: no expected value here was obtained by running the
Kotlin engine or copying its forecast output.

This page holds the method. How far the forecasts were off against measurements is in
[How accurate the forecasts are](forecast-accuracy.md).

## Sources and conventions

Sources were consulted on 2026-09-04. Versioned MetPy 1.6 documentation keeps the reference
equations stable; later MetPy releases can use different saturation/LCL formulations.

- [Unidata MetPy 1.6 dry lapse example](https://unidata.github.io/MetPy/v1.6/api/generated/metpy.calc.dry_lapse.html):
  a 15 °C parcel at 1000 hPa cools to 8.65249458, 1.92593808, and -12.91786723 °C at
  925, 850, and 700 hPa. These are published values, not newly generated engine snapshots.
- [Unidata MetPy 1.6 moist lapse example](https://unidata.github.io/MetPy/v1.6/api/generated/metpy.calc.moist_lapse.html):
  a saturated 5 °C parcel at 925 hPa cools to 0.99716773, -8.88545598, -28.37637988, and
  -60.11086751 °C at 850, 700, 500, and 300 hPa.
- [Unidata MetPy 1.6 potential temperature](https://unidata.github.io/MetPy/v1.6/api/generated/metpy.calc.potential_temperature.html):
  Poisson's equation is `theta = T * (p0 / p)^kappa`, with absolute temperature in K.
  The published 273 K, 800 hPa example gives 290.972015 K. Here `p0 = 1000 hPa`.
- [Unidata MetPy 1.6 saturation vapor pressure](https://unidata.github.io/MetPy/v1.6/api/generated/metpy.calc.saturation_vapor_pressure.html):
  the Bolton (1980) liquid-water approximation is `es = 6.112 * exp(17.67 * t / (t + 243.5))`,
  with `t` in °C and `es` in hPa. The published 25 °C example gives 31.6742944 hPa.
  The -20 °C case also uses liquid-water saturation, not saturation over ice.
- [Unidata MetPy 1.6 mixing ratio](https://unidata.github.io/MetPy/v1.6/api/generated/metpy.calc.mixing_ratio.html):
  `r = epsilon * e / (p - e)`, with both pressures in the same units. Our independent
  humidity table uses the rounded `epsilon = 0.622`; `r` is kg/kg, and `1000*r` is g/kg.
  Inverting vapor pressure gives the dew point. These are mass mixing ratios, not specific humidity.
- [Unidata MetPy 1.6 LCL](https://unidata.github.io/MetPy/v1.6/api/generated/metpy.calc.lcl.html):
  the published launch at 943 hPa, 33 °C, and 28 °C dew point gives 877.563323 hPa.
  The other cases solve the same saturation condition independently by bisection with
  `kappa = 2/7`, rather than interpolating the engine's pressure levels.
- [Unidata MetPy 1.6 CAPE/CIN](https://unidata.github.io/MetPy/v1.6/api/generated/metpy.calc.cape_cin.html):
  buoyant energy integrates the parcel/environment temperature difference. Its virtual
  temperature formulation reduces in the dry approximation to
  `B = g * (Tparcel - Tenv) / Tenv` and energy `integral(B dz)`.
  The engine integrates the dry parcel with actual temperature and reports CIN as a positive
  magnitude. A column without positive buoyancy accumulates inhibition through the supplied profile
  top; the stable-column case verifies that convention, not MetPy's no-LFC return convention.

## Corpus and tolerances

All tolerances are absolute. They describe approximation/representation error, not a claim
that the forecast is meteorologically accurate to that precision.

| Case | Reference | Tolerance | Reason |
| --- | --- | --- | --- |
| Published dry ascent | Four temperatures above | 0.03 °C | Engine `kappa = 0.286` versus reference `2/7`; maximum difference is about 0.027 °C |
| Published moist ascent | Four temperatures above | 0.05 °C to 700 hPa, 0.15 °C at 500 hPa, 0.3 °C at 300 hPa | The engine's constants, temperature-dependent latent heat and virtual temperature; the difference grows with height to about 0.2 °C |
| Relative humidity | 0.525116545 (20/10 °C), 0.192964046 (25/0 °C) | 0.000001 | Float arithmetic |
| Standard-atmosphere surface pressure | 1013.25, 954.605969, 845.553532, 701.074448 hPa at 0, 500, 1500, 3000 m | 0.001 hPa | Rounded literals and Float result |
| Published potential temperature | 290.972015 K | 0.02 K | Rounded kappa contributes about 0.019 K |
| Identity at 1000 hPa | 20 °C = 293.15 K | 0.0001 K/°C | Float arithmetic only |
| Vapor pressure | Humidity table below | 0.00002 hPa | Rounded literals and Float exponential |
| Mixing ratio | Humidity table below | 0.00002 g/kg; 0.00000003 kg/kg | Unit conversion and Float arithmetic |
| Inverse dew point | -20, 0, 10, 25 °C | 0.0001 °C | Rounded independent ratios and Float logarithm |
| LCL MSL height | `1.5 + (pSurface - pLcl)*0.01` km for `pLcl` = 877.563323, 861.725118, 677.456602 hPa | 0.003 km, which is 0.3 hPa | Rounded kappa shifts roots by 0.079–0.186 hPa; 2 hPa input spacing adds interpolation error |
| Neutral dry column | CIN = 0 J/kg | 0.01 J/kg | Pressure midpoint and Float roundoff |
| Stable dry column | CIN = 189.417045 J/kg | 0.1 J/kg | Pressure-midpoint quadrature differs from the analytic value by about 0.07 J/kg |

| Dew point (°C) | Pressure (hPa) | Vapor pressure (hPa) | Mixing ratio (g/kg) |
| --- | --- | --- | --- |
| -20 | 700 | 1.257399876 | 1.119300187 |
| 0 | 1000 | 6.112 | 3.825042661 |
| 10 | 850 | 12.271695994 | 9.111539949 |
| 25 | 1000 | 31.674294362 | 20.345851585 |

The LCL launches are `(p hPa, T °C, Td °C) = (943,33,28), (1000,20,10), (850,15,0)`.
All disable surface heating and use an explicit 1.5 km MSL origin. Their heights are a
prescribed linear geometry to check interpolation and altitude units, not a hydrostatic
pressure-to-height atmosphere.

The dry-column input contains 21 levels at 100 m spacing, from 0 to 2000 m. Its analytic
parcel has `Tparcel(z) = 293.15 - (9.81/1004)*z` K and
`p(z) = 1000*(Tparcel(z)/293.15)^(1/0.286)` hPa. This is an idealized test column with
the stated rounded constants. The neutral environment equals that parcel. The stable
environment is `1.01*Tparcel` in K while the launch parcel remains 20 °C. The engine puts the
launch in place of the lowest level, so the buoyancy is constant only above 100 m,
`B = -9.81*0.01/1.01 m/s²`, which gives `9.81*0.01/1.01*1900 J/kg`. In the lowest 100 m the
environment is the mean of 293.15 K and the level above; that layer adds 4.872489 J/kg, and the sum
is 189.417045 J/kg. Both use -60 °C dew point and no heating,
so the parcel stays unsaturated over the supplied column. The stable environment is a
prescribed perturbation, not an independently hydrostatically rebalanced sounding.

## Surface heating and solar time

`estimateSurfaceHeating` scales the heating with a triangle: 1 at solar noon, 0 eight hours away, and no
heating more than seven hours from solar noon. That window holds 15 forecast hours when solar noon falls
on a whole hour and 14 otherwise. The hour is mean local solar time,
`clock hour - whole hours of the UTC offset + longitude / 15`, so the same sun gives the same heating
whatever the clocks say.

The fraction of the UTC offset is dropped (truncated toward zero) because Open-Meteo labels the hours with
the full offset but fills them with the values of whole UTC hours. Three days of temperature, radiation and
pressure requested with `timezone=auto` and with `timezone=GMT` match with a shift of exactly 5 h for Bir
(+5:30) and Pokhara (+5:45), -3 h for St John's (-3:30) and -9 h for the Marquesas (-9:30).

The equation of time (at most 16 minutes) is left out. It changes the factor by at most 0.034; on the
recorded Brauneck day the full 16 minutes move the tops of the drawn thermals by at most 25 m.

## Thermal top and strength

`ThermalForecastEngine` lifts a parcel from the place until it is as cold as the air around it. The heating at the
ground (the trigger excess `H` of the section above) decides when thermals start; the parcel starts with less.

### Start of the thermal

| Line | Excess over the 2 m air |
|---|---|
| nominal | `min(1.0, 0.55 H)` °C |
| low | nominal x 0.35 / 0.55 |
| high | nominal x 0.80 / 0.55, or nominal when the hour is too stable |

`ThermalTerrain` describes the place with 25 terrain heights: the place and 8 directions at 2, 5 and 10 km.

- Valley depth is the 90th percentile of the 24 heights around minus the height of the place. The valley weight grows
  from 0 at 500 m to 1 at 800 m.
- Crest height is the height of the place minus the mean of the 16 heights within 5 km. The crest weight grows from 0
  at 150 m to 1 at 450 m.

With both weights 0 the table above is all. Otherwise (`ThermalStart`):

- The start follows the free air at slope height plus `min(1.5, 0.55 H)` °C. At a valley floor it lies between the
  excess of the table and that of the formula without terrain. On a crest it can be up to 3 °C colder than the 2 m
  air. After that it is limited to 1 °C above a slope thermal in the free air, which can make it colder still when the
  2 m air is very warm.
- Above a valley floor a second thermal starts at slope height; the higher top counts. It needs `H >= 5` °C, or
  `H >= 2` °C on a day whose largest `H` is at least 6 °C, and valley air at most 6 °C colder than the slope air.

### Strength

A column has one strength, `0.70 w*`, with 0.75 and 1.25 times that as the low and high value (`ColumnUpdraft`).
`w* = (g / T * F * depth)^(1/3)` is the convective velocity scale of Deardorff. `F` is the radiation that heats the
ground, after the penalties for low cloud and rain, divided by the density and heat capacity of the air. The factor
0.70 also holds the share of the radiation that becomes heat in the air. The depth is the nominal top above the place;
on a crest the crest height is added. Without radiation data the strength comes from the buoyancy in each layer.

Thermals are drawn only in hours in which the formula without terrain would draw one below the new top.

### Without terrain heights

The older formula applies as a whole: excess `min(3, 0.55 H)` °C and strength from the buoyancy in each layer. The new
rules without terrain would be worse at valley floors.

The heights come from the project's [terrain grid](https://github.com/CloudbasePredictor/terrain-grid#readme), static
files on GitHub Pages with a height about every 550 m, made from Copernicus DEM GLO-90. A file covers one degree and
10 km around it, so a place needs only the file of its own cell (`TerrainGrid`). The heights of the 24 points around the
place are interpolated between the four nearest ones; the height of the place itself is the one of its forecast.

The index of the grid is part of both apps (`shared/terrain-grid/index.json`) and tells for every cell:

- a file: the heights are read from it. When it cannot be loaded, the terrain is unknown;
- flat land or sea: both weights are 0, without a request;
- not covered (south of 60° S and north of 84° N): the terrain is unknown.

The heights of the newest 200 places are saved on their own (`TerrainHeightsRepository`), favorites before others: under
the coordinates rounded to four decimals, apart from the forecasts and without an end date. All models and refreshes of
the place use them. The last 8 files stay in memory; Android also keeps up to 20 MB of files on the device
(`CachingTerrainCellSource`).

The file is asked for together with the forecast, which never waits for it. Places in one cell share one request. When
the file comes after the forecast, the chart starts with the older formula and changes once. After a failure the next
download or refresh of the forecast asks again.

### Missing model values

Not every model delivers lifted index, convective inhibition and boundary-layer height. On Open-Meteo (checked
2026-12-25 for Brauneck) GFS gives all three; ICON Seamless gives inhibition in its live forecast and none of them in
its archive; ECMWF IFS, AROME and ARPEGE give none.

A missing value never lowers the top or the strength. A check that needs it is skipped, not failed:

- without boundary-layer height the strength has no boundary-layer factor, the clear dry day of zero CAPE is judged
  by radiation, low cloud and rain alone, and neither the top nor the drawn layers are checked against the boundary
  layer;
- without inhibition or lifted index the high line of the top is allowed as when they are low.

The confidence starts at 4 points and loses one for each finding, such as rain, weak sun, wind shear or a coarse
bracket of pressure levels. It is high from 2.5 points and medium from 1. Any of the three values missing costs half a
point, once, and caps nothing: it never costs high confidence and only tips a medium hour of 1 point to low. Without a
missing value the score is a whole number, so the thresholds give the same classes as 3 and 1 did before. A delivered
value works as before.

Recounted on archived forecasts of 61 days, June and July 2025, at Brauneck, Innsbruck, Eggishorn and Warsaw (daytime
hours, with and without terrain heights). GFS did not change in a single hour. ICON Seamless changed as follows:

- nominal top: unchanged;
- high line of the top: 17 m higher on average with terrain heights, at most 1,011 m; 70 m without them;
- strength with terrain heights: unchanged, apart from one evening hour that now shows a thermal of 0.9 m/s
  (whether an hour has thermals is decided by the formula without terrain heights, which uses the three values);
  without them 0.16 m/s stronger on average, at most 1.2 m/s, and 171 more of 4,148 hours show thermals, mostly weak
  ones;
- confidence of the hours with thermals and terrain heights, high / medium / low: 0 / 1,484 / 933 before,
  1,588 / 713 / 116 now; without terrain heights 0 / 1,392 / 1,228 before, 1,586 / 699 / 335 now. GFS at the same
  places and days, unchanged: 1,425 / 766 / 59 with terrain heights, 1,229 / 989 / 176 without.

### Missing pressure levels

The app works with 19 pressure levels from 1000 to 250 hPa. ICON Seamless delivers 13 of them (not 875, 750, 650, 550,
450 and 350 hPa) and ECMWF IFS 9 (1000, 925, 850, 700, 600, 500, 400, 300 and 250 hPa). `HourlyForecastConversion.kt`
fills the others and marks them as synthetic:

- between two delivered levels, temperature, dew point, wind speed, wind direction (the short way round) and height are
  each linear in the logarithm of the pressure;
- below the lowest or above the highest delivered level, the height is that of the standard atmosphere plus the mean
  difference of the four nearest levels from it. The other values continue the line through the same four levels to
  that height. The dew point stays at least 1.5 °C below the temperature and the wind at most 180 km/h. A value that is
  delivered on one side only is continued in the same way;
- a filled level is never a source for another one. A value missing at a neighbour is taken from the next level that
  has it.

The wind chart does not draw filled levels.

Checked by leaving those levels out of 497 stored forecasts that have all 19. The mean error of the nominal top at the
airports (2,296 hours) is 321 m with all levels, 320 m with the levels of ICON Seamless and 332 m with those of ECMWF
IFS.

### Measured accuracy

The errors of the top, the strength, the hours and the cloud base against soundings, flight sites and lidars, the
known misses and what was not checked are in [How accurate the forecasts are](forecast-accuracy.md#thermals).

### Sources

Consulted on 2026-12-24.

- Deardorff, J. W., 1970: Convective Velocity and Temperature Scales for the Unstable Planetary Boundary Layer and for
  Rayleigh Convection. J. Atmos. Sci., 27, 1211-1213,
  [doi:10.1175/1520-0469(1970)027<1211:CVATSF>2.0.CO;2](https://doi.org/10.1175/1520-0469%281970%29027%3C1211%3ACVATSF%3E2.0.CO%3B2).
- Flights: Korner, J., 2026: Paraglider flight logs as hypsometers: derived data and code,
  [doi:10.5281/zenodo.23474337](https://doi.org/10.5281/zenodo.23474337), CC BY 4.0.
- Terrain: [terrain grid](https://github.com/CloudbasePredictor/terrain-grid) made from Copernicus DEM GLO-90. The
  formula was developed with the heights of the
  [Open-Meteo elevation API](https://open-meteo.com/en/docs/elevation-api), from the same model at full resolution.

`ThermalTerrainForecastTest` holds reference numbers from the implementation the formula was developed with.

## Cumulus possible

The thermic chart draws a cumulus where the nominal thermal reaches the convective condensation level (CCL): from that
cloud base up to the moist top. In about half of the hours in which airports report cumulus no base is drawn, so the
engine adds a mark, `ThermalForecastResult.cumulusPossibleKm`:

- only in an hour with drawn thermals and without a drawn cloud base;
- when the upper edge of the top range (`topHighKm`) comes within 300 m of the condensation level of the 2 m air (its
  LCL without the heating excess);
- at the lower of that level and the CCL.

The chart draws the mark as the dashed outline of a small cloud of fixed height, because the top of such a cloud is not
known. It can lie inside the thermal cells.

The mark changes nothing else. Test J1 (`GoldenFixtureTest.j1CumulusPossibleMarkLeavesBaseCellsTopAndHoursAsTheyAre`)
runs every hour of the golden fixture without terrain and with the terrain of a flat place, a valley floor and a crest,
with and without the mark: base, cells, top and hours are identical, and the mark comes only in hours with thermals
and without a drawn base. `ThermalTerrainForecastTest` checks the 300 m rule on a made-up sounding against the
condensation height of the 2 m air by Espy's rule of 125 m per degree of dew point spread.

## Foehn in the Alps

No open foehn forecast for the Alps was found, so the app estimates foehn itself from the sea-level pressure on both
sides of the main ridge. The code is `engine/.../domain/foehn` (rule, tables, ridge, region) and
`shared/.../data/foehn` (request and storage). The levels and numbers speak about the valley stations of a zone, not
about one launch or landing field: no signal does not mean that a place is safe.

### Rule

One rule for the whole year and for all five days (`FoehnRule`). `D` = sea-level pressure (`pressure_msl`, model
`icon_seamless`) at the south point minus the north point of the sector, hPa, hour by hour. North of the ridge a
positive `D` means south foehn; south of it a negative `D` means north foehn. Each hour gets the level whose limit
the size of `D` towards the place reaches. Nothing else enters: no value at the place, no height of the place.
A place exactly at a distance limit belongs to the zone beyond it ("0 to 15 km" means under 15 km).

| Zone | Distance from the main ridge | possible | likely | dangerous foehn likely | Number |
|---|---|---|---|---|---|
| North | 0 to 15 km | 1.5 | 3.5 (Tyrol 2) | 6.5 (Tyrol 7) | yes |
| North | 15 to 65 km | 2.5 | 6 (Tyrol 5) | 8.5 (Tyrol 7.5) | yes |
| North | over 65 km | 4 | 8.5 | 8.5 | no |
| North, western boxes | any | 4 | 9.5 | 9.5 | no |
| Swiss south | 0 to 15 km | 4.5 | 7 (dry 4.5) | 9 (dry 9) | yes |
| Swiss south | 15 to 50 km | 5.5 | 9 (dry 7) | 11 (dry 11) | yes |
| Swiss south | over 50 km | 6 | 10 (dry 7) | 10 (dry 9.5) | yes |
| Tyrol south | 0 to 15 km | 3.5 | none (dry 3.5) | none | yes |
| Tyrol south | 15 to 40 km, and the Puster valley | 4 | 5.5 (dry 4.5) | none (dry 9) | yes |
| Tyrol south | over 40 km | 4.5 | 9 (dry 6.5) | none | yes |

- "likely" is the lowest `D` at which foehn came to the valley stations of the zone on half of such days or more;
  "dangerous foehn likely" the lowest `D` at which dangerous foehn did, never below "likely"
  (`FOEHN_DANGEROUS_FROM_TENTHS` = 5). "none" means the share never reaches half in that zone.
- A **foehn day** at a station has at least 2 hours between 06 and 18 UTC with measured foehn. A **dangerous-foehn
  day** has at least 2 such hours with a gust of 40 km/h or more: about the trim speed of a common paraglider. The
  definition only builds the tables; the app measures no gust.
- **Dry air, south of the ridge** (`FOEHN_DRY_AIR_STEP`): a day is dry when in some hour between 06 and 18 UTC `D`
  reaches "possible" and the relative humidity at 2 m at the south point (Lugano, Bolzano) is 50 % or less. Only dry
  days reach "likely" and higher, with the dry limits and the dry tables; on other days the level stays "possible"
  with one constant number per zone. Without the humidity the pressure-only limits and tables apply.
- **Cold air, north of the ridge in Tyrol** (`FOEHN_COLD_AIR_STEP`): the 0 to 15 and 15 to 65 km zones of the Tyrol
  sector compare the potential temperature at 2 m at Brenner with that at Innsbruck, each from its 2 m temperature
  and the standard pressure at its height (1598 and 584 m). A day has no cold air in the valley when in some hour
  between 06 and 18 UTC `D` reaches "possible" and Brenner is at most 2 K (`FOEHN_COLD_AIR_MAX_KELVIN`) potentially
  warmer than Innsbruck: the foehn has mixed the valley air through to the pass. Such days take the Tyrol limits of
  the table and their own numbers; on days with cold air the level stays "possible" with the numbers of cold-air
  days, because the valley air holds the foehn off the valley floor. Without a temperature the pressure-only limits
  and tables apply. The step warns of danger; it never says that foehn will blow. Not used in the Swiss sector and
  beyond 65 km, where it was not fitted.
- **Winter, north of the ridge:** from November to February the north side takes its winter table and shows
  "possible" at most: foehn reaches the valley floor there about a third as often as from March to October. In Tyrol
  the winter numbers are split by cold air the same way.
- A missing value of either point gives "no data" for that hour, never an empty hour.
- Levels exist for today and the next 4 days, all computed alike; the last day is the least certain (see Checks).
- The tables (`FoehnTables.kt`) are generated from the frozen tables of the study and are not edited by hand. A
  public copy of those is `engine/src/commonTest/resources/foehn_tables_2026-12-26.json`;
  `python3 scripts/foehn/generate_foehn_tables.py` rebuilds `FoehnTables.kt` from it, and `FoehnTablesTest` checks
  every zone, limit and tenth against it.

### Numbers

Each day with a level gets two numbers, in tenths, from the day's largest `D` towards the place between 06 and
18 UTC (local hours by Central European time, summer time from the last Sunday of March to the last Sunday of
October): on how many of 10 such days foehn came to the valley stations of the zone, and on how many dangerous foehn
did. They are fitted per zone on March to October of 2024 to 2026 (shares made non-decreasing with `D`, steps of
0.5 hPa, a step on at least 60 station-days from 15 different days) and rounded to tenths.

- Foehn is shown at most as 7 of 10, below "likely" at most as 4. Dangerous foehn is shown at most as 4 of 10 below
  the top level, and at the top level as "about half". Above these caps the check could not tell the steps apart.
- North of the ridge beyond 65 km and in the western boxes there is no number, only the word: 4 stations each, and
  no skill on the unseen period.
- The number is never shown as a percent.

### Region

| Longitude | North of the ridge | South of the ridge | Pair, south - north |
|---|---|---|---|
| 6.8 to 9.8 E | up to 85 km | up to 85 km | Lugano 46.00 N 8.96 E - Zurich-Kloten 47.48 N 8.54 E |
| 9.8 to 12.8 E | up to 85 km | up to 85 km | Bolzano 46.50 N 11.35 E - Innsbruck 47.26 N 11.39 E |

- The Tyrol sector asks for a third point for the cold-air step, Brenner 47.00 N 11.51 E, on the main ridge.

- 85 km holds the Bavarian mountains (Brauneck 72, Tegelberg 76, Kampenwand 75, Hochfelln 76 km) and the Saentis
  (82 km), and leaves out Munich (123), Kempten (101) and Zurich (91 km).
- West of 7.0 E only north of 46.15 N: around Chamonix and Mont Blanc the rule does not work. West of 6.8 E and east
  of 12.8 E nothing is shown.
- Outside the region nothing about foehn is asked for or shown.
- The Puster valley box, 46.70 to 46.86 N and 11.66 to 12.37 E, counts as 15 to 40 km beyond 15 km from the ridge.

The main ridge is an own line, latitude and longitude from west to east: 45.83 6.86, 45.87 7.17, 45.98 7.66,
45.94 7.87, 46.25 8.03, 46.48 8.39, 46.56 8.56, 46.56 8.80, 46.50 9.17, 46.51 9.33, 46.40 9.70, 46.41 10.02,
46.83 10.51, 46.90 11.10, 47.00 11.51, 47.08 12.19, 47.07 12.69, 47.12 13.10, 47.25 13.56, 47.27 14.07, 47.45 14.67,
47.60 15.50. The distance is to the nearest segment, on a plane through the place (111.195 km per degree of latitude,
the degree of longitude shortened by the cosine of the latitude); the side is the side of that segment. The limits
were scored with this line.

### Western exception

In the west of the Swiss sector foehn rarely reaches the valley floors. North of the ridge two boxes take their own
limits (North, western boxes) at any distance:

| Box | South | North | West | East |
|---|---|---|---|---|
| Lower Valais from Sion down, Chablais | - | 46.45 N | 6.8 E | 7.42 E |
| Lowland valleys of the Bernese Oberland, lakes of Thun and Brienz | 46.65 N | - | 6.8 E | 8.10 E |

`FoehnRegionTest` checks them with these places (coordinates of the centre from Wikipedia, rounded):

| Place | Latitude, longitude | Distance | Limits |
|---|---|---|---|
| Visp | 46.293 N 7.882 E | 12 km | North, 0 to 15 km |
| Crans-Montana | 46.313 N 7.488 E | 39 km | North, 15 to 65 km |
| Adelboden | 46.492 N 7.560 E | 45 km | North, 15 to 65 km |
| Sion | 46.231 N 7.359 E | 34 km | North, western boxes |
| Evionnaz | 46.182 N 7.023 E | 36 km | North, western boxes |
| Aigle | 46.318 N 6.971 E | 52 km | North, western boxes |
| Interlaken | 46.686 N 7.863 E | 44 km | North, western boxes |

Grindelwald, Lauterbrunnen and Meiringen, valleys with frequent foehn, stay outside.

### Request and storage

One request per sector asks Open-Meteo for `pressure_msl,relative_humidity_2m` of `icon_seamless` at its two fixed
points, in Tyrol `pressure_msl,relative_humidity_2m,temperature_2m` at its three, 5 days in the time of Central
Europe (`timezone=Europe/Zurich`, which all places of the region keep): one weighted call per point. An answer saved
without the humidity or the temperature or with other points is asked for again. It holds no
coordinate of the user and is not sent with the setting off, outside the region or with simulated data. All places of
a sector share the answer. It is saved with the forecasts (Room on Android, IndexedDB in the browser), one small row
per sector that does not count against the limit of saved forecasts. While a place is shown it is asked for again at
the next expected model run (3 hours for ICON) or at the end of the local day, and after a failed download with the
backoff of the forecast; meanwhile a saved answer up to 72 hours old is shown, marked as old. A current saved answer
is shown at once, without a loading state.

### Display

The forecast screen shows the levels on Thermic and Wind, Android and the web alike
(`shared/.../ui/screens/forecast/ForecastFoehn*.kt`, `views/ForecastFoehnStrip.kt`):

- A strip of about 22 dp between the plot and the time axis, only on a day with a level or with "no data" in the
  hours 06 to 22; other days keep their height. Dots mean possible, stripes likely, a solid bar dangerous foehn; grey
  stripes "no data". A narrow column of Thermic shows the strongest hour in it. Its touch area is 48 dp high. Its
  label carries the word and number of the day, "Foehn likely · 6 of 10", on the longest run of the day's level that
  has an hour between 06 and 18 UTC, where its measured width fits; else in the widest free part of the strip, else
  at the strip's start in place of the title. It never stands on a run of another level. A number of 0 is left out
  ("Foehn possible").
- The word of a day, its chip, the label of the strip and the sheet take the level of the day's largest `D` between
  06 and 18 UTC, the hours its numbers come from, so word and number never disagree. The strip still shows each
  hour from 06 to 22 by its own level, so an evening hour may show more than the day.
- Light thin stripes over the drawn thermals at likely and dangerous foehn, up to the thermal top or the cloud base;
  the strip stays the main signal.
- Each day of the 5 gets a mark on its chip: a dot in the colour of the level of the day, hollow for possible, filled
  for likely and a dot in a ring for dangerous foehn, and "6/10" where the zone has a number; "?" for "no data". Its
  name for screen readers says the level and the number ("Dangerous foehn likely · 7 of 10").
- A tap on the strip opens a sheet titled with the level of the selected day ("Likely south foehn"). Under
  the title two bars of ten segments: "Foehn in the valley: on about 6 of 10 days like this" and "Dangerous at the
  landing: on about 3 of 10", with small print on where they were counted. Then `D` over the 5 days on an axis
  south minus north, the halves named "South foehn" with an arrow up and "North foehn" with an arrow down, the bands
  of the levels only on the half of the place, the hours without values, the side, the distance from the ridge and
  the source.
- While the pressure loads nothing is shown; after a failed download without a saved answer the 5 days show "no data"
  and the sheet says "No foehn data" with the reason.
- Simulated and fake data use an invented pressure, humidity and temperature series (`SimulatedFoehnPressure.kt`)
  with every level, a day without foehn, a day of dry north foehn, no cold air in the valley and missing hours, and
  send no request; the browser gates answer with the same series.

### Checks

Tables and limits tuned on 2024-01-01 to 2026-11-30 at 91 valley stations, frozen, then scored once on the unseen
period 2022-11-13 to 2023-12-31. Found / false alarms, then the share of right warnings:

| Zone | Any level, against foehn days, March to October | "likely" or more | "dangerous", against dangerous-foehn days |
|---|---|---|---|
| North 0 to 15 km | 81/20, 45 % | 47/6, 59 % | 35/3, 41 % |
| North 15 to 65 km | 83/18, 27 % | 32/3, 45 % | 24/1, 46 % |
| North over 65 km | 85/11, 14 % | 20/2, 19 % | 40/2, 19 % |
| Swiss south 0 to 15 km | 71/17, 54 % | 48/4, 77 % | 32/2, 66 % |
| Swiss south 15 to 50 km | 89/13, 50 % | 39/1, 88 % | 19/1, 54 % |
| Swiss south over 50 km | 92/11, 48 % | 31/1, 83 % | 35/2, 50 % |
| Tyrol south 0 to 15 km | 67/29, 44 % | none | none |
| Tyrol south 15 to 40 km | 77/21, 50 % | 47/8, 62 % | none |
| Tyrol south over 40 km | 79/18, 40 % | 6/0, 93 % | none |

- These are the pressure-only levels. With the dry-air step "likely" or more finds 62 % of the foehn days on the
  south side instead of 26 %, at 10 % false alarms, right on 59 % of its days, and holds 87 % of the dangerous-foehn
  days instead of 49 % (March to October).
- Almost every dangerous-foehn day (93 to 97 %) had a level, but only about one in five had the top level: the
  danger number on every level matters more than the top level.
- Stated against measured numbers, March to October, days with a level: south side 45 % against 46 % (dangerous
  12 % against 15 %); north side 36 % against 27 % (dangerous 18 % against 12 %). 2023 was the weakest of the four
  years north of the ridge; the upper north-side numbers are known to about 2 tenths. With the dry-air step the
  south-side foehn number held within one tenth from 0 to 8 of 10, in the season and in winter.
- Winter, north side: the March to October table would state 43 % where 12 % was measured; the winter table states
  15 %. South of the ridge one table serves the year (49 % stated, 41 % measured).
- Lead time, 2024 to 2026 with the forecasts of 1 to 5 days earlier: up to four days ahead the levels find 3 to 5
  points fewer foehn days at the same false alarms and the numbers stay within one tenth; five days ahead 6 to 10
  points fewer and the upper north-side numbers 1 to 2 tenths high.
- The number is a zone average; single stations differ widely (north 15 to 65 km at 4 to 6 hPa: foehn on 0 to 82 %
  of such days depending on the station).
- Not checked: night hours, places between the stations, launch heights, other models.

### Sources

Consulted on 2026-12-24 and 2026-12-26.

- Forecasts, archived forecasts and earlier runs: [Open-Meteo](https://open-meteo.com/en/docs), CC BY 4.0, model
  `icon_seamless` of DWD.
- Foehn index of the Swiss automatic stations: [MeteoSwiss open data](https://opendatadocs.meteoswiss.ch/), CC BY 4.0.
- Hourly station data of Austria: [GeoSphere Austria Data Hub](https://data.hub.geosphere.at/), dataset
  `klima-v2-1h`.
- Station data of South Tyrol: [open data of the Autonomous Province of Bolzano](https://geoservices.buergernetz.bz.it/services/meteo/v1/).
- Hourly observations of Germany: [DWD open data](https://opendata.dwd.de/climate_environment/CDC/observations_germany/climate/hourly/).
- Landing in strong wind: DHV-info 170, "Starkwindlanden"; DHV-magazin 239, "Windfarben für die Sicherheit"; SHV,
  Swiss Glider 09/10 2023, the Vercorin accident. None of them gives a landing limit in numbers; the 40 km/h gust of
  the dangerous-foehn day follows from them.
- Innsbruck foehn diagnosis: [ACINN, University of Innsbruck](https://acinn-data.uibk.ac.at/station/1/FOEHN/),
  CC BY 4.0.
- Foehn days at stations without a foehn index are derived from wind, gust, humidity and temperature after Dürr, B.,
  2008: Automatisiertes Verfahren zur Bestimmung von Föhn in Alpentälern. Arbeitsberichte der MeteoSchweiz, 223. Its
  score at Swiss stations is in [How accurate the forecasts are](forecast-accuracy.md#what-the-foehn-levels-were-compared-with).

## List of places

The list of places (`summarizeForecast` in `shared/.../data/places/ForecastDaySummary.kt`) sums each
day up from the same thermic chart the forecast screen draws (`buildThermicChartFromData`, with the
terrain heights when they are known). An hour from 8 to 20 h local time is usable when all of these
hold:

- the thermal height above the place, the lower of the thermal top and the cloud base less its
  clearance, is at least 600 m;
- the strongest climb of the hour is at least 1.8 m/s;
- the 10 m wind (`wind_speed_10m`, the wind row of the wind chart) is at most 20 km/h and the gusts
  (`wind_gusts_10m`) at most 30 km/h;
- the rain is at most 0.1 mm.

A missing value does not count against an hour. Three usable hours in a row make a full day,
one or two a short day. A day without one names the reason of most of its daylight hours, in the
order rain, wind, low, weak; daylight hours are those the forecast marks as day (`is_day`, which the
surface heating of the chart uses), so that a December evening does not make every day "low". The
summary is saved with its forecast when the forecast is downloaded, with a calculation version
(`PLACES_SUMMARY_VERSION`) and whether the terrain was known; either changing makes it calculated
again, as for a forecast saved before the list of places. One recorded day takes about 10 ms on a
desktop JVM (`ForecastSummaryFixtureTest`).

### Requests of the list

Opening the list only reads saved forecasts. While it is open and seen (not with the app in the
background or in a hidden browser tab), the places load by themselves only in this bound
(`PlacesOverviewController`): within one update of one model, a window of the model's update
interval, at most six places, each once, and only of the six nearest near ones that have an outdated saved
forecast; one after another and not on data saver. A place refused with too many requests ends the
round and may load by itself later. The six count for the whole app (`PlacesLoadBudget`, one per process
on Android and one per browser page), whichever forecast screen shows the list, also after the map was opened in
between. Each model keeps its own six, so a switch to another model and back within the update
loads nothing again. A tap on "Load forecast" is not counted: it is one request the user asked for.
With a run every three hours that is at most 48 forecasts a day for each model the list is shown
with, about 408 weighted Open-Meteo calls at the 8.5 calls of a forecast of ICON Seamless. A place
loaded from the list also needs its terrain heights, as its chart does; they come from the project's
own files, and the list waits at most 5 seconds for them. Android keeps the 30 newest saved forecasts over all
places and models, so with more favourites, or two models, the oldest fall back to "Load forecast".

### The app's own stop

`OpenMeteoCallBudget` counts every request to Open-Meteo in the HTTP client, by the rule of the service: a forecast
costs its hourly and daily variables divided by ten (8.5 calls for ICON Seamless, 6.3 for ECMWF, 11.7 for the
others), the foehn pressure one call for each point, a search one, the file of a model run none. It stops at 300 calls a
minute, 2,500 an hour and 5,000 a day, half of what the free service allows to one address, and at half of
that for loads the user did not ask for: a refresh by itself, the near places of the list and the renewal of a saved
foehn answer. Such a stop sends nothing and shows the message of an answer 429, except at a near place of the list,
which stays as it was. A real answer 429 stops every kind of request until the wait it
names is over, a minute when it names none. The hour, the day and the wait are kept on the device and shared by
browser tabs.

## Moist adiabats of the Stüve grid

The grid lines are integrated with `moistAdiabatTempFromPointC`, the function of the parcel line, from
round temperatures at 1000 hPa. `StuveMoistAdiabatTest` compares them with table 4 of the U.S. Weather
Bureau's [Technical Paper No. 14](https://www.weather.gov/media/owp/oh/hdsc/docs/TP14.pdf) (1951), the
temperature on pseudo-adiabats by pressure and 1000 hPa temperature. The table is in 0.1 °F; its columns
32, 50, 68 and 77 °F are exactly 0, 10, 20 and 25 °C.

| Pressure (hPa) | Largest difference (°C) | Tolerance (°C) |
| --- | --- | --- |
| 850 | 0.08 | 0.1 |
| 700 | 0.20 | 0.25 |
| 500 | 0.33 | 0.4 |
| 300 | 0.49 | 0.6 |

The table rests on vapor pressure data of 1934 and 1939 and is rounded to 0.1 °F.

## Independent reproduction

The additional values and profile inputs were calculated with Python standard-library
double-precision math, using the source equations above. No Kotlin helpers were called.
This self-contained script reproduces them; it is documentation, not a test dependency.

```python
from math import exp

def vapor_pressure(t_c):
    return 6.112 * exp(17.67 * t_c / (t_c + 243.5))

def mixing_ratio(t_c, p_hpa):
    e = vapor_pressure(t_c)
    return 0.622 * e / (p_hpa - e)

for t, p in [(-20, 700), (0, 1000), (10, 850), (25, 1000)]:
    print(t, p, vapor_pressure(t), 1000 * mixing_ratio(t, p))

for p, t, td in [(943, 33, 28), (1000, 20, 10), (850, 15, 0)]:
    conserved_ratio = mixing_ratio(td, p)
    low, high = 400.0, float(p)
    for _ in range(80):
        mid = (low + high) / 2
        parcel_c = (t + 273.15) * (mid / p) ** (2 / 7) - 273.15
        if mixing_ratio(parcel_c, mid) > conserved_ratio:
            high = mid
        else:
            low = mid
    print("LCL", p, t, td, (low + high) / 2)

for z in range(0, 2001, 100):
    tk = 293.15 - (9.81 / 1004) * z
    p = 1000 * (tk / 293.15) ** (1 / 0.286)
    print(f"DryLevel({p:.6f}f, {tk - 273.15:.6f}f, {z / 1000:.1f}f),")

t_100 = 293.15 - (9.81 / 1004) * 100
parcel = (293.15 + t_100) / 2
environment = (293.15 + 1.01 * t_100) / 2
print("Stable CIN", 9.81 * 0.01 / 1.01 * 1900 + 9.81 * (environment - parcel) / environment * 100)

for t, td in [(20, 10), (25, 0)]:
    print("Relative humidity", t, td, vapor_pressure(td) / vapor_pressure(t))

for z in [0, 500, 1500, 3000]:
    print("Surface pressure", z, 1013.25 * (1 - 0.0065 * z / 288.15) ** 5.2561)
```

These cases detect temperature-offset, pressure-ratio/exponent, mixing-ratio unit,
saturation-coefficient, LCL crossing/interpolation, altitude-unit, and negative-buoyancy
sign/scaling regressions. They do not independently validate cloud-top selection, CCL
selection, thermal-strength calibration, or forecast skill against observed soundings. Differences in those model assumptions need separate review;
production equations must not be changed merely to force reference agreement.
