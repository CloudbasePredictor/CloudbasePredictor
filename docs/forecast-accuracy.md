# How accurate the forecasts are

This page says what the thermal and foehn forecasts of the app were compared with, how far off they were, and what was
never checked. How the numbers are calculated is in
[Atmospheric calculation references](forecast-calculation-references.md).

All numbers come from past weather: forecasts for days that are over, compared with what was measured on those days.
A good score there does not promise the same score for tomorrow. Where this page says "unknown" or "not in the notes",
the research notes of the project do not say it, and nothing was guessed.

## Thermals

The thermic chart shows the thermal top, its strength, the hours with thermals and the cloud base. The formula in use
since pull request #110 takes the terrain around the place into account. "Older formula" below means
the one before it. The app still uses the older formula while it has no terrain heights for a place, for example
offline or in the first seconds at a new place.

### What it was compared with

| Measurement | Cases | Where | When |
|---|---|---|---|
| Weather balloon soundings at airports | 377 | Unknown: the stations are not listed in the notes. Few are in the eastern USA; none is at an Alpine airport. | Spring and summer, 2024 to 2026 |
| Paraglider flights at flight sites, from the flight logs (Korner 2026, see [Sources](#sources)) | 595 | Flight sites in the Swiss Alps; their names are not listed in the notes | Spring and summer, 2024 to 2026 |
| Lidars, in all weather | 1,702 hours | 8 sites on flat land; their names are not listed in the notes | Unknown |

The formula was fixed before the soundings and flight cases above were looked at; none of them was used to fit it. The
lidar hours were partly used for the fit.

An earlier, smaller set was partly seen while the formula was developed: 16 airports (not used for fitting), 14
mountain places, valley floors, crests and lidars on flat land. Its places and dates are not listed in the notes
either.

Unknown as well: which forecast model and which lead time the numbers belong to.

### Thermal top

Mean absolute error of the nominal top:

| Measured against | Older formula | This formula |
|---|---|---|
| Soundings at airports (377) | 492 m | 308 m |
| Flight sites (595) | 768 m | 374 m |
| of them valley floors | 728 m | 405 m |
| of them crests | 928 m | 318 m |
| Earlier set: 16 airports | 621 m | 412 m |
| Earlier set: 14 mountain places | 887 m | 515 m |

Known misses:

- **Crests:** the top is mostly 200 to 300 m too high.
- **Valley floors:** the top can be off either way. It also jumps by more than 1,000 m from one hour to the next more
  often than before: 141 instead of 85 of 1,792 pairs of hours at valley airports, 409 instead of 251 of 5,152 at
  mountain places (earlier set).
- **Valley floors in October:** the largest known miss. 79 cases at 5 places (earlier set), on average about 1,290 m
  too low. The older formula was about 1,360 m too low there.
- **December over European lowland:** slightly worse than the older formula, 232 m instead of 199 m, mostly too low
  (earlier set).

### Strength

Mean absolute error of the climb rate:

| Measured against | Older formula | This formula |
|---|---|---|
| Flight sites (595) | 0.95 m/s | 0.51 m/s |
| of them crests | 1.20 m/s | 0.77 m/s |
| Earlier set: valley floors | 0.67 m/s | 0.43 m/s |
| Earlier set: crests | 1.41 m/s | 0.72 m/s |
| Earlier set: flat land, lidar | 0.76 m/s | 0.57 m/s |

How often strong hours occur, on the 1,702 lidar hours:

| Hours with | Measured | Older formula | This formula |
|---|---|---|---|
| 3 m/s or more | 1 % | 13 % | 1 % |
| 2 m/s or more | 8 % | 30 % | 22 % |
| 1.5 m/s or more | 24 % | 40 % | 48 % |

- On flat land middle strengths are somewhat too high: where the app shows 1.5 to 2 m/s, the lidars measured 1.26 m/s
  on average.
- Against the climbs of paraglider pilots the strength is about 0.4 m/s too low.
- For a model that does not deliver lifted index, convective inhibition and boundary-layer height (see
  [Missing model values](forecast-calculation-references.md#missing-model-values)), the older formula now shows 0.16
  m/s more on average than when its numbers above were measured. The nominal top and the strength of this formula do
  not use those values, so their numbers stay as they are, apart from the few hours in which those values decide
  whether thermals are drawn at all.

### Hours with thermals

The hours with thermals are practically the same as with the older formula; single very weak cells in the evening can
disappear with the lower top. No error of the hours against a measurement is in the notes.

### Cloud base

- **Airports:** the cloud bases are identical to those of the older formula. Their error against a measurement is not
  recorded. In about half of the hours in which airports report cumulus, no base is drawn; for those hours the chart
  can show a "cumulus possible" mark (see
  [Cumulus possible](forecast-calculation-references.md#cumulus-possible)).
- **Crests:** fewer cloud bases are drawn, and more of them are right: 19 of 28 instead of 17 of 63 are within 300 m
  of the flight ceiling. On the earlier set about half of the correct bases disappear.

### Not checked

- **Winter:** there are no unseen winter data. The December lowland number above comes from the earlier set.
- **Alpine airports:** no soundings come from them.
- **Eastern USA:** few stations.
- **Mountains outside the Swiss Alps:** the flight sites are all in the Swiss Alps.
- **Forecasts saved before the day:** no score of them is published yet.

## Foehn

The app estimates foehn from the difference in sea-level pressure across the main ridge of the Alps (rule in
[Foehn in the Alps](forecast-calculation-references.md#foehn-in-the-alps)). It describes the flow over the Alps, not
whether foehn reaches a given valley. No signal does not mean that a place is safe.

### Where the app shows foehn

| Sector | Pressure pair, south - north | North of the ridge | South of the ridge |
|---|---|---|---|
| Swiss, 6.8 to 9.8 E | Lugano - Zurich-Kloten | up to 85 km | up to 85 km |
| Tyrol, 9.8 to 12.8 E | Bolzano - Innsbruck | up to 85 km | not shown |

Each side is split into zones by the distance from the main ridge: north 0 to 65 km and over 65 km; south 0 to 15 km,
15 to 50 km and over 50 km. Not shown: west of 6.8 E, around Chamonix and Mont Blanc, east of 12.8 E, and South Tyrol.

Levels are shown for today and the next 4 days. At 5 to 6 days most zones found only 58 to 79 % of the foehn days
(scored for Lugano - Zurich only).

### What the foehn levels were compared with

- **Foehn index of MeteoSwiss**, measured at Swiss automatic stations. Which stations belong to which zone is not
  listed in the notes.
- **Innsbruck foehn diagnosis** of the University of Innsbruck (ACINN).
- **Derived foehn days** at stations without a foehn index, worked out from wind, gust, humidity and temperature
  (after Dürr 2008). At Swiss stations this finds 97 % of the measured foehn days, and 90 % of the days it finds are
  right.

The model is `icon_seamless`, the same as in the app. Only daytime was scored.

"Found" counts foehn days with a level shown; "false alarms" counts days without foehn with a level shown. The exact
definition of a foehn day in these checks is not in the notes.

### Swiss sector, Lugano - Zurich

Limits tuned on 2024 and 2026, scored once on 2025 (351 days) against the foehn index of MeteoSwiss:

| Zone | Foehn days found | False alarms, days without foehn | False alarms, winter |
|---|---|---|---|
| North, 0 to 40 km | 81 % (99 % with gusts of 50 km/h or more) | 14 % | 27 % |
| North, 40 to 65 km | 90 % | 15 % | 27 % |
| North, over 65 km | 87 % | 12 % | 20 % |
| South, 0 to 15 km (scored on 2023) | 90 % | 24 % | 22 % |
| South, 15 to 50 km | 96 % | 22 % | 9 % |
| South, over 50 km | 94 % | 18 % | 15 % |

- South within 15 km a level is shown on 49 % of all days, because north foehn is measured there on 39 % of the days;
  70 % of the shown days are foehn days. "Strong" is shown on 24 % of the days, 81 of 88 of them foehn days.
- Far from the ridge only 35 to 42 % of the "likely" days are foehn days at the stations.
- Western Switzerland, 2023: Lugano - Zurich works there too, no other pair is clearly better. Visp, Crans-Montana and
  Adelboden: 87 to 93 % found, 27 to 34 % false alarms.
- Sion, Evionnaz, Aigle and Interlaken use the stricter limits of the far zone because foehn is rare there; this choice
  has no unseen test.
- The notes give no other season than winter separately for this sector.

### Tyrol sector, Bolzano - Innsbruck

Scored on 2025 against the Innsbruck foehn diagnosis (325 days, 43 foehn days), from 2 hPa:

| Season | Foehn days found | False alarms, days without foehn |
|---|---|---|
| Whole year | 43 of 43 | 20 % |
| Winter | unknown | 40 % |
| Spring and summer | unknown | 9 % |
| Autumn | unknown | 25 % |

- A level is shown on 31 % of the days.
- Ten Tyrolean stations with derived foehn days: 83 to 100 % found, 12 to 29 % false alarms. Their names are not
  listed in the notes.
- Bavarian edge (north, over 65 km), from 4 hPa, checked from Reutte and Tannheim only: 16 of 18 derived days found, a
  level on 21 % of the days, about one in ten of them with foehn in the valley. Launch heights and stations in Bavaria
  are not checked.
- The notes give no numbers per zone for this sector.

### Not checked

- Night hours, places between the stations, other models.
- **East of 12.8 E:** the pair Klagenfurt - Salzburg has no measured check and would show south foehn on 64 % of the
  winter days. The app shows nothing there.

### Where the app shows no foehn

At the French and Slovenian edges of the Alps the Swiss rule is on for 65 to 89 % of the foehn days and for 30 % of the
others. Other pressure pairs were tried there, scored on 2023 against derived foehn days; none reaches 80 %, so nothing
is shown. Abroad, 9 of 13 valley stations were judged not trustworthy for derived foehn days.
Crest wind and cold-air measures improved the rule too little and are not used.

| Region | Best pair and limit | Days found | False alarms |
|---|---|---|---|
| Arve valley, Chamonix | Turin - Geneva 8 hPa | 4 of 11 | 2 % |
| Tarentaise | Turin - Geneva 6.5 hPa | 8 of 32 | 5 % |
| Maurienne | Turin - Chambery 5 hPa | 3 of 4 | 9 % |
| Upper Sava valley, north foehn | Klagenfurt - Ljubljana 2.5 hPa | 5 of 16 | 10 % |
| Carinthia, October to March | Trieste - Klagenfurt 2.5 hPa | 52 of 78 | 10 % |
| Bora at the Slovenian coast | Zagreb - Trieste 3.5 hPa | 105 of 143 | 17 % |

## Sources

- Flights: Korner, J., 2026: Paraglider flight logs as hypsometers: derived data and code,
  [doi:10.5281/zenodo.23474337](https://doi.org/10.5281/zenodo.23474337), CC BY 4.0.
- Foehn index of the Swiss automatic stations: [MeteoSwiss open data](https://opendatadocs.meteoswiss.ch/), CC BY 4.0.
- Innsbruck foehn diagnosis: [ACINN, University of Innsbruck](https://acinn-data.uibk.ac.at/station/1/FOEHN/),
  CC BY 4.0.
- Derived foehn days: Dürr, B., 2008: Automatisiertes Verfahren zur Bestimmung von Föhn in Alpentälern.
  Arbeitsberichte der MeteoSchweiz, 223.
- Forecasts and archived forecasts: [Open-Meteo](https://open-meteo.com/en/docs), CC BY 4.0.
