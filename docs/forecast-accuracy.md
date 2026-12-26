# How accurate the forecasts are

This page says what the thermal and foehn forecasts of the app were compared with, how far off they were, and what was
never checked. How the numbers are calculated is in
[Atmospheric calculation references](forecast-calculation-references.md).

All numbers come from past weather: forecasts for days that are over, compared with what was measured on those days.
A good score there does not promise the same score for tomorrow. Where this page says "unknown", the comparison
behind the number did not record it; nothing is guessed.

## Thermals

The thermic chart shows the thermal top, its strength, the hours with thermals and the cloud base. The formula in use
since pull request #110 takes the terrain around the place into account. "Older formula" below means
the one before it. The app still uses the older formula while it has no terrain heights for a place, for example
offline or in the first seconds at a new place.

### What it was compared with

| Measurement | Cases | Where | When |
|---|---|---|---|
| Weather balloon soundings near airports | 377 | 16 stations, 8 in the USA and 8 in Europe, none in the Alps | 2 to 15 March and 15 to 28 June 2026 |
| Paraglider flights, from the flight logs (Korner 2026, see [Sources](#sources)) | 595 for the top, 476 of them for the strength | 15 places in the Swiss Alps | Flight days in May and August 2024, April and May 2025, March and June 2026 |
| Lidars, hours without rain | 1,702 hours | 8 sites in Europe | 21 days per site, November 2025 to November 2026 |

The errors below are averages over the places, so that each place counts the same.

The formula was fixed before the forecasts for the soundings and flight cases above were looked at. The soundings were
not used to fit it. The flights partly were: about half of the 595 cases are among the flights on which its terrain part
was tuned, at that time with measured weather instead of a forecast. The lidar hours were partly used for the fit.

**Soundings,** cases per station:

- USA: Boise 28, Medford 28, Elko 27, Albuquerque 19, Flagstaff 19, Amarillo 18, Topeka 18, Glasgow (Montana) 14.
- Europe: Stuttgart 29, Budapest 28, Zagreb 28, Belgrade 27, Ljubljana 27, Warsaw 27 (sounding from Legionowo),
  Bucharest 26, Cuneo 14.

**Flight sites,** cases per place; the terrain rule of the app decides the kind:

- Valley floors: Visp 93, Sion 64, Ulrichen 52, Evolène 41, Evionnaz 38, Bagnes 35, Mottec 22, Andermatt 10,
  Grächen 10, Disentis 7.
- Crests: Eggishorn 91, Les Attelas 35, Les Diablerets 21, Gütsch 10.
- Terrace: Montana 66.
- Days: 9 to 11 May, 10 to 13 August and 28 to 31 August 2024; 11 April and 10 May 2025; 3, 4, 7 and 8 March and 18, 20
  and 21 June 2026.

**Lidars:**

- Used for the check only, 1,061 hours: Jülich, Cabauw, Bucharest, Potenza (760 m high) and Kappelrodeck (at the edge
  of the Black Forest).
- Used for the fit, 641 hours: Palaiseau, Cluj and Limassol.
- Per site 12 days from April to September 2026, 6 in autumn 2026 and 3 in winter 2025/26, chosen without regard to the
  weather.

**Earlier set.** An earlier, smaller set was partly seen while the formula was developed:

- The same 16 sounding stations, 17 to 30 August 2026 (213 cases, not used for fitting).
- 14 mountain places (598 cases) on flight days in April, May, June and October 2025 and April 2026. Valley floors:
  Visp, Sion, Ulrichen, Evolène, Mottec, Bagnes, Evionnaz, Zermatt, Grächen. Crests: Eggishorn, Les Attelas,
  Les Diablerets, Gornergrat. Terrace: Montana.
- European lowland in December: Zagreb, Belgrade and Bucharest, 7 to 20 December 2026 (35 soundings).
- 8 airports in Alpine valleys, 17 to 30 August 2026, only for the jumps of the top from hour to hour: Innsbruck, Sion,
  Samedan, Bolzano, Aosta, Chambéry, Garmisch-Partenkirchen, Oberstdorf.
- The five lidar sites used for the check only.

**What counts as measured:**

- **Top, soundings:** the height up to which the air is mixed, the median of three readings of the same sounding: how
  far air rises from the ground without extra warmth, where the virtual potential temperature first is 1.5 K above its
  lowest value further down, and the method of Liu and Liang 2010 (see [Sources](#sources)).
- **Top, flights:** the height below which 90 % of the climbs of an hour ended, in a square of about 33 km around the
  place, with at least six climbs. Pilots leave a thermal before it ends, so the true top is higher.
- **Strength, flights:** the median of the climb rates of an hour in the same square, with at least eight climbs, plus
  1.3 m/s for the sink of the glider.
- **Strength, lidars:** 1.47 times the largest standard deviation of the vertical wind in an hour, with the sun at
  least 10 degrees up. The factor is an assumption and can be off by about 20 %.

**Forecasts.** The soundings, airports and flight sites were compared with archived forecasts of the default model of
Open-Meteo ("best match"). The app offers it too, but starts with another model, ICON Seamless, whose thermal errors
were not measured. The archive joins the first hours of every model run ([Historical Forecast
API](https://open-meteo.com/en/docs/historical-forecast-api)), and most global models run every 6 hours. So these are
forecasts made a few hours ahead, not on the day before, and a forecast for tomorrow or later can be further off than
the numbers here. The exact number of hours of each case is unknown. The forecasts for 2024 come from the weather
models of that year. The lidars were compared with forecasts of a third model, ECMWF IFS.

### Thermal top

Mean absolute error of the nominal top:

| Measured against | Older formula | This formula |
|---|---|---|
| Soundings near airports (377) | 492 m | 308 m |
| Flight sites (595) | 768 m | 374 m |
| of them valley floors | 728 m | 405 m |
| of them crests | 928 m | 318 m |
| Earlier set: 16 sounding stations | 621 m | 412 m |
| Earlier set: 14 mountain places | 887 m | 515 m |

Known misses:

- **Crests:** the top is mostly 200 to 300 m too high.
- **Valley floors:** the top can be off either way. It also jumps by more than 1,000 m from one hour to the next more
  often than before: 141 instead of 85 of 1,792 pairs of hours at valley airports, 409 instead of 251 of 5,152 at
  mountain places (earlier set).
- **Valley floors in October:** the largest known miss. 79 cases at Visp, Zermatt, Grächen, Evolène and Mottec in
  October 2025 (earlier set), on average about 1,290 m too low. The older formula was about 1,360 m too low there.
- **December over European lowland:** slightly worse than the older formula, 232 m instead of 199 m, mostly too low
  (earlier set).

### Strength

Mean absolute error of the updraft (the speed of the rising air, not the climb rate of a glider):

| Measured against | Older formula | This formula |
|---|---|---|
| Flight sites (476) | 0.95 m/s | 0.51 m/s |
| of them crests (134) | 1.20 m/s | 0.77 m/s |
| Earlier set: valley floors | 0.67 m/s | 0.43 m/s |
| Earlier set: crests | 1.41 m/s | 0.72 m/s |
| Earlier set: 5 lidar sites (1,061 hours) | 0.76 m/s | 0.57 m/s |

How often strong hours occur, on the 1,702 lidar hours:

| Hours with | Measured | Older formula | This formula |
|---|---|---|---|
| 3 m/s or more | 1 % | 13 % | 1 % |
| 2 m/s or more | 8 % | 30 % | 22 % |
| 1.5 m/s or more | 24 % | 40 % | 48 % |

- At the lidar sites middle strengths are somewhat too high: where the app shows 1.5 to 2 m/s, the lidars measured
  1.26 m/s on average.
- Against the climbs of paraglider pilots the strength is 0.42 m/s too low on average, with the older formula 0.67 m/s
  (the 476 cases above, at all flight sites but Disentis, which has too few).
- For a model that does not deliver lifted index, convective inhibition and boundary-layer height (see [Missing model
  values](forecast-calculation-references.md#missing-model-values)), the older formula now shows 0.16 m/s more on
  average than when its numbers above were measured (ICON Seamless, archived forecasts of June and July 2025, 4,148
  daytime hours at Brauneck, Innsbruck, Eggishorn and Warsaw). The nominal top and the strength of this formula do not
  use those values, so their numbers stay as they are, apart from the few hours in which those values decide whether
  thermals are drawn at all.

### Hours with thermals

The hours with thermals are practically the same as with the older formula; single very weak cells in the evening can
disappear with the lower top. Against measurements in the same two fortnights of 2026 as the soundings, and at the
flight sites:

| Check | Older formula | This formula |
|---|---|---|
| Soundings show thermals, the app shows none (380 soundings, 19 airports) | 5.4 % | 5.4 % |
| Airports report cumulus, the app shows no thermals (1,663 hours, 26 airports) | 9.4 % | 9.5 % |
| Pilots climb, the app shows no thermals (964 hours, 18 places) | 0.1 % | 0.1 % |
| The app shows thermals, the ground is less than 1 °C warmer than the air (2,184 hours, 8 airports in the USA) | 12.1 % | 11.8 % |

- **Soundings:** the 16 stations above, Pittsburgh, Greensboro and Peachtree City (Georgia). A sounding shows thermals
  when air from the ground rises 500 m or more.
- **Cumulus:** the 26 airports listed under [Cloud base](#cloud-base), with the sun at least 10 degrees up.
- **Pilots:** the 15 flight sites above, Zermatt, Gornergrat and Crap Masegn, in hours with at least three climbs.
- **Ground:** Boise, Albuquerque, Flagstaff, Glasgow (Montana), Topeka, Pittsburgh, Greensboro and Peachtree City. The
  ground temperature comes from a climate station 40 to 130 km away, so single hours can differ.

### Cloud base

- **Airports:** the cloud bases are identical to those of the older formula. They were compared with airport weather
  reports and German ceilometers in the same two fortnights, at 26 airports: the 16 above, Pittsburgh, Greensboro,
  Peachtree City (Georgia), Nuremberg and Leipzig/Halle, and in the Alps Innsbruck, Sion, Lugano,
  Garmisch-Partenkirchen and Oberstdorf.
  - Where a base is drawn and cumulus is reported, its height is off by 169 m (median per airport, averaged over 25
    airports, all but Lugano, 727 hours): 101 m in the eastern USA, 147 m in the western USA, 182 m in the European
    lowland and 240 m in the Alps (only 37 hours). Only clouds near the condensation level at the airport count as
    cumulus here, which keeps this error small.
  - In 53 % of the hours in which airports report cumulus, no base is drawn, in the Alps in 80 %; for those hours the
    chart can show a "cumulus possible" mark (see
    [Cumulus possible](forecast-calculation-references.md#cumulus-possible)).
  - In 6 % of the hours without clouds a base is drawn (2,577 hours). Counted at the 15 airports that report a sky
    without clouds up to 3,650 m: the 11 in the USA, Nuremberg, Leipzig/Halle, Garmisch-Partenkirchen and Oberstdorf.
- **Crests:** fewer cloud bases are drawn, and more of them are right: 19 of 28 instead of 17 of 63 are within 300 m
  of the flight ceiling (161 hours at Eggishorn, Les Attelas, Les Diablerets, Gütsch, Gornergrat and Crap Masegn, on
  the flight days above). On the earlier set about half of the correct bases disappear: 7 of 10 are right instead of 13
  of 28.

### Not checked

- **Winter:** there are no unseen winter data. The December lowland number above comes from the earlier set.
- **Alpine airports:** no soundings come from them; only their cloud base and hours were checked.
- **Eastern USA:** the thermal top was scored at one station only, Topeka in Kansas. Pittsburgh and Peachtree City gave
  one sounding each, too few to count.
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

- **Foehn index of MeteoSwiss**, measured at 39 automatic stations (table below).
- **Innsbruck foehn diagnosis** of the University of Innsbruck (ACINN), for the station at the university.
- **Derived foehn days** at stations without a foehn index, worked out from wind, gust, humidity and temperature
  (after Dürr 2008). At ten Swiss stations in 2023 this finds 97 % of the measured foehn days, and 90 % of the days it
  finds are right; at Innsbruck in 2024 and 2026 both are 96 %.

| Zone | Stations with the foehn index |
|---|---|
| North, 0 to 40 km | Altdorf, Andeer, Davos, Engelberg, Evionnaz, Meiringen, Montana, Sion, Visp |
| North, 40 to 65 km | Adelboden, Aigle, Bad Ragaz, Chur, Einsiedeln, Elm, Giswil, Glarus, Interlaken, Luzern |
| North, over 65 km | Altenrhein, Ebnat-Kappel, Güttingen, Hörnli, Oberriet, St. Gallen, Vaduz, Wädenswil, Zurich |
| South, 0 to 15 km | Comprovasco, Piotta, Robbia, San Bernardino, Vicosoprano |
| South, 15 to 50 km | Cevio, Grono, Locarno-Monti, Magadino |
| South, over 50 km | Lugano, Stabio |

The model is `icon_seamless`, the same as in the app. Only daytime was scored, 06 to 18 UTC.

What counts as a **foehn day**:

- Foehn index: at least 120 minutes of foehn between 06 and 18 UTC. A zone has a foehn day when at least one of its
  stations has one.
- Innsbruck: the same 120 minutes; a 10-minute value counts as foehn from a foehn probability of 50 % on.
- Derived foehn days: at least two derived foehn hours between 06 and 18 UTC.

"Found" is the share of foehn days on which "likely" or "strong" is shown; "false alarms" is the share of the days
without a foehn day on which one of them is shown. "Possible" alone does not count. Winter is November to February,
spring March to May, summer June to August, autumn September and October.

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

Per season, foehn days found and false alarms on days without foehn:

| Zone | Winter | Spring | Summer | Autumn |
|---|---|---|---|---|
| North, 0 to 40 km | 35 of 39, 27 % | 23 of 36, 2 % | 8 of 9, 12 % | 11 of 11, 10 % |
| North, 40 to 65 km | 35 of 38, 27 % | 19 of 23, 8 % | 9 of 9, 11 % | 10 of 11, 12 % |
| North, over 65 km | 11 of 14, 20 % | 11 of 12, 8 % | 2 of 2, 5 % | 3 of 3, 12 % |
| South, 0 to 15 km (2023) | 53 of 60, 22 % | 41 of 41, 25 % | 24 of 30, 23 % | 8 of 9, 25 % |
| South, 15 to 50 km | 12 of 13, 9 % | 17 of 18, 19 % | 11 of 11, 35 % | 6 of 6, 34 % |
| South, over 50 km | 7 of 7, 15 % | 10 of 10, 18 % | 10 of 11, 23 % | 4 of 5, 19 % |

- South within 15 km "likely" or "strong" is shown on 49 % of all days, because north foehn is measured there on 39 %
  of the days; 70 % of the shown days are foehn days. "Strong" is shown on 24 % of the days, 81 of 88 of them foehn
  days.
- Far from the ridge only 35 to 42 % of the "likely" days are foehn days at the stations.
- Western Switzerland, 2023: Lugano - Zurich works there too, no other pair is clearly better. Visp, Crans-Montana and
  Adelboden: 87 to 93 % found, 27 to 28 % false alarms.
- Sion, Evionnaz, Aigle and Interlaken use the stricter limits of the far zone because foehn is rare there; this choice
  has no unseen test. The two tables above count these stations with the limits of the near zones.

### Tyrol sector, Bolzano - Innsbruck

North, 0 to 65 km, scored on 2025 against the Innsbruck foehn diagnosis (325 days with enough values, 43 foehn days),
from 2 hPa:

| Season | Foehn days found | False alarms, days without foehn |
|---|---|---|
| Whole year | 43 of 43 | 20 % |
| Winter | 11 of 11 | 40 % |
| Spring | 22 of 22 | 9 % |
| Summer | 4 of 4 | 9 % |
| Autumn | 6 of 6 | 25 % |

A level is shown on 31 % of the days.

Ten more Tyrolean stations in the same zone, those with at least 15 derived foehn days in 2025, also from 2 hPa:

| Station | Distance from the ridge | Derived foehn days | Found | False alarms |
|---|---|---|---|---|
| Steinach, Wipp valley | 11 km | 95 | 87 % | 12 % |
| Mayrhofen, Zillertal | 13 km | 31 | 100 % | 25 % |
| Umhausen, Ötztal | 28 km | 22 | 95 % | 28 % |
| Innsbruck airport | 31 km | 54 | 83 % | 23 % |
| Landeck | 33 km | 31 | 97 % | 25 % |
| Jenbach | 39 km | 29 | 100 % | 26 % |
| Imst | 41 km | 16 | 88 % | 29 % |
| Seefeld | 42 km | 50 | 94 % | 22 % |
| Achenkirch | 52 km | 32 | 88 % | 26 % |
| Ehrwald | 57 km | 58 | 97 % | 19 % |

- Bavarian edge (north, over 65 km), from 4 hPa, checked from Reutte and Tannheim only: 16 of 18 derived days found, a
  level on 21 % of the days, about one in ten of them with foehn in the valley. Launch heights and stations in Bavaria
  are not checked.

### Not checked

- Night hours, places between the stations, other models.
- **East of 12.8 E:** the pair Klagenfurt - Salzburg has no measured check and would show south foehn on 64 % of the
  winter days. The app shows nothing there.

### Where the app shows no foehn

At four stations at the French edge of the Alps the Swiss rule is on for 65 to 89 % of the derived foehn days (2024 to
2026) and for 30 % of the other days. Other pressure pairs were tried there and at the Slovenian edge, scored on 2023
against derived foehn days, the bora against the measured wind; none reaches 80 %, so nothing is shown. Abroad, 9 of 13
valley stations were judged not trustworthy for derived foehn days over the whole year.
Crest wind and cold-air measures improved the rule too little and are not used.

| Region | Stations | Best pair and limit | Days found | False alarms |
|---|---|---|---|---|
| Arve valley, Chamonix | Le Tour | Turin - Geneva 8 hPa | 4 of 11 | 2 % |
| Tarentaise | Bourg-Saint-Maurice, Val d'Isère | Turin - Geneva 6.5 hPa | 8 of 32 | 5 % |
| Maurienne | Sainte-Marie-de-Cuines | Turin - Chambery 5 hPa | 3 of 4 | 9 % |
| Upper Sava valley, north foehn | Lesce | Klagenfurt - Ljubljana 2.5 hPa | 5 of 16 | 10 % |
| Carinthia, October to March | Ferlach, Bad Eisenkappel, Klagenfurt airport, Villach, Loibl tunnel | Trieste - Klagenfurt 2.5 hPa | 52 of 78 | 10 % |
| Bora in Primorska, Slovenia | Nova Gorica, Postojna, Portorož | Zagreb - Trieste 3.5 hPa | 105 of 143 | 17 % |

## Sources

- Flights: Korner, J., 2026: Paraglider flight logs as hypsometers: derived data and code,
  [doi:10.5281/zenodo.23474337](https://doi.org/10.5281/zenodo.23474337), CC BY 4.0.
- Soundings: [Integrated Global Radiosonde Archive](https://www.ncei.noaa.gov/pub/data/igra/) (IGRA), NOAA.
- Mixed height in soundings: Liu, S., and Liang, X.-Z., 2010: Observed diurnal cycle climatology of planetary boundary
  layer height. Journal of Climate, 23, 5790-5809, [doi:10.1175/2010JCLI3552.1](https://doi.org/10.1175/2010JCLI3552.1).
- Airport weather reports: archive of the [Iowa Environmental Mesonet](https://mesonet.agron.iastate.edu/).
- German ceilometers: German Weather Service, [open data](https://opendata.dwd.de/), CC BY 4.0.
- Ground temperature in the USA: [U.S. Climate Reference Network](https://www.ncei.noaa.gov/pub/data/uscrn/), NOAA.
- Lidars and the forecasts used with them: ACTRIS [Cloudnet](https://cloudnet.fmi.fi/), CC BY 4.0.
- Foehn index of the Swiss automatic stations: [MeteoSwiss open data](https://opendatadocs.meteoswiss.ch/), CC BY 4.0.
- Innsbruck foehn diagnosis: [ACINN, University of Innsbruck](https://acinn-data.uibk.ac.at/station/1/FOEHN/),
  CC BY 4.0.
- Derived foehn days: Dürr, B., 2008: Automatisiertes Verfahren zur Bestimmung von Föhn in Alpentälern.
  Arbeitsberichte der MeteoSchweiz, 223.
- Station data for the derived foehn days outside Switzerland and for the bora: GeoSphere Austria, hourly station data,
  [doi:10.60669/9bdm-yq93](https://doi.org/10.60669/9bdm-yq93), CC BY 4.0; Météo-France, "Données climatologiques de
  base - horaires", on [data.gouv.fr](https://www.data.gouv.fr/), Licence Ouverte 2.0; for Slovenia the NOAA Integrated
  Surface Database, open to the public.
- Forecasts and archived forecasts: [Open-Meteo](https://open-meteo.com/en/docs), CC BY 4.0.
