# Atmospheric calculation references

`AtmosphericReferenceTest` and `AtmosphericReferenceData` in `engine/src/commonTest` provide
published numerical examples and independently derived analytic cases. They run on JVM and
Wasm without files, network access, Python, or another scientific library at test time.
They complement `GoldenFixtureTest`: no expected value here was obtained by running the
Kotlin engine or copying its forecast output.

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

The heights come from the Open-Meteo elevation API, in one request per place. The service counts its 25 points as 25
calls, more than a whole forecast, so the app saves the heights on their own (`TerrainHeightsRepository`): under the
coordinates rounded to four decimals, apart from the forecasts and without an end date. All models and refreshes of the
place use them. The newest 200 places are kept, favorites before others.

The forecast never waits for the heights. They are asked for when the forecast of a place has been shown for two
seconds, so a map that is moved from place to place asks for none on the way. The chart of a new place therefore starts
with the older formula and changes once when the heights come. After a failure the next refreshed forecast asks again.

### Measured accuracy

Mean absolute errors against measurements that were not used for fitting: 377 soundings at airports and 595 cases at
flight sites, from spring and summer of 2024 to 2026. The formula was fixed before they were looked at.

| | Older formula | This formula |
|---|---|---|
| Top, airports | 492 m | 308 m |
| Top, flight sites | 768 m | 374 m |
| Top, valley floors among them | 728 m | 405 m |
| Top, crests among them | 928 m | 318 m |
| Strength, flight sites | 0.95 m/s | 0.51 m/s |
| Strength, crests among them | 1.20 m/s | 0.77 m/s |

On crests the top is mostly 200 to 300 m too high; at valley floors it can be off either way. The hours with thermals
are practically the same and the cloud bases at the airports identical. On crests fewer cloud bases are drawn, and more
of them are right: 19 of 28 instead of 17 of 63 are within 300 m of the flight ceiling.

The largest known miss at valley floors is in October, on the earlier data: 79 cases at 5 places, on average about
1,290 m too low. The older formula was about 1,360 m too low there.

Limits: there are no unused winter data. On the earlier data the December top over European lowland got slightly worse,
from 199 m to 232 m, mostly too low. Few stations are in the eastern USA, and no soundings come from Alpine airports.

### Sources

Consulted on 2026-12-24.

- Deardorff, J. W., 1970: Convective Velocity and Temperature Scales for the Unstable Planetary Boundary Layer and for
  Rayleigh Convection. J. Atmos. Sci., 27, 1211-1213,
  [doi:10.1175/1520-0469(1970)027<1211:CVATSF>2.0.CO;2](https://doi.org/10.1175/1520-0469%281970%29027%3C1211%3ACVATSF%3E2.0.CO%3B2).
- Flights: Korner, J., 2026: Paraglider flight logs as hypsometers: derived data and code,
  [doi:10.5281/zenodo.23474337](https://doi.org/10.5281/zenodo.23474337), CC BY 4.0.
- Terrain: [Open-Meteo elevation API](https://open-meteo.com/en/docs/elevation-api), Copernicus DEM GLO-90.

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
