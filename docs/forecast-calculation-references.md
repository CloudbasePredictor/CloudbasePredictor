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
