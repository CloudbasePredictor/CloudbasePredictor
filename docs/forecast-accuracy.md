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

The app estimates foehn from the forecast sea-level pressure on both sides of the main ridge (rule in
[Foehn in the Alps](forecast-calculation-references.md#foehn-in-the-alps)). No open foehn forecast for the Alps was
found to take it from. The levels and the numbers speak about the valley stations of a zone, not about one launch or
one landing field. No mark does not mean that it is safe to fly. The app warns of the danger of foehn; it never says
that foehn will blow.

### Where the app shows foehn

| Sector | Pressure pair, south - north | North of the ridge | South of the ridge |
|---|---|---|---|
| Swiss, 6.8 to 9.8 E | Lugano - Zurich-Kloten | up to 85 km | up to 85 km |
| Tyrol, 9.8 to 12.8 E | Bolzano - Innsbruck, and Brenner for the cold-air step | up to 85 km | up to 85 km |

The zone of a place comes from its distance from the main ridge and its side:

- north of the ridge: 0 to 15 km, 15 to 65 km, and beyond 65 km up to 85 km;
- two boxes in the west of Switzerland, where foehn rarely reaches the valley floor: the Lower Valais with the
  Chablais, and the lowland valleys of the Bernese Oberland;
- the Swiss south side: 0 to 15 km, 15 to 50 km, and beyond 50 km;
- South Tyrol: 0 to 15 km, 15 to 40 km with the Italian Puster valley, and beyond 40 km.

Not shown: west of 6.8 E, around Chamonix and Mont Blanc, and east of 12.8 E
([Where the app shows no foehn](#where-the-app-shows-no-foehn)). Levels are shown for today and the next 4 days; the
last days are the least certain ([Lead time](#lead-time)).

### What the app computes

- **Pressure difference.** `D` is the sea-level pressure at the south point minus the north point of a sector, hour
  by hour, from the ICON model of DWD (`icon_seamless` on Open-Meteo). North of the main ridge a positive `D` means
  south foehn; south of it a negative `D` means north foehn.
- **One rule.** The same rule holds for the whole year and for all five days. It uses nothing at the place: no
  wind, no gust and no height.
- **Levels.** Each zone has three limits on `D`, measured towards the place:
  - "possible" is the lowest limit;
  - "likely" starts where foehn reached the zone's valley stations on at least half of such days;
  - "dangerous foehn likely" starts where dangerous foehn did, and never below "likely".
- **Two numbers per day.** From the day's largest `D` between 06 and 18 UTC the app states two numbers:
  - on how many of 10 such days foehn came to the valley stations of the zone;
  - on how many of 10 dangerous foehn did.

  The numbers are always shown as "x of 10", never as a percent.

### What "dangerous" means

The guides for paraglider and hang glider pilots give no wind limit for the landing in numbers. That holds for the
German, Swiss and Austrian federations (DHV, SHV and ÖAeC). Their texts agree on three steps:

- strong wind from 20 to 25 km/h;
- "avoid" at 30 km/h of mean wind;
- no forward speed against the wind from about 40 km/h.

A **dangerous-foehn day** at a valley station has at least 2 hours between 06 and 18 UTC with measured foehn and a
gust of 40 km/h or more. Three things set the 40 km/h:

- It is about the trim speed of a common paraglider, so in such a gust the glider no longer moves forward.
- It is where the red gust class of the DHV wind colours starts.
- It is the gust that the valley station showed before the Vercorin accident of 2023, which the SHV analysed.

A hang glider trims slower than that, so the same definition serves both. It only builds the tables: the app
measures no gust. A **foehn day** has at least 2 foehn hours in the same window.

### What the foehn levels were compared with

- **Stations.** The tables come from 91 valley stations: MeteoSwiss, GeoSphere Austria, the weather service of South
  Tyrol and DWD.
- **Measured foehn.**
  - At the Swiss stations it is the foehn index of MeteoSwiss.
  - At stations without such an index, foehn hours are derived from wind, gust, humidity and temperature after Dürr
    (2008). At the Swiss stations this method finds 97 % of the measured foehn days, and 90 % of the days it finds
    are right.
  - The Innsbruck foehn diagnosis of the University of Innsbruck served as a check.
- **Periods.** The tables were fitted on 2024-01-01 to 2026-11-30. They were frozen and then scored once on an
  unseen period, 2022-11-13 to 2023-12-31. No table and no limit was changed after the scoring.
- **Model.** `icon_seamless`, the same as in the app. Only daytime was scored, 06 to 18 UTC.

### The tables

- **Fit.** The tables were fitted per zone on March to October, with the following rules:
  - all station-days of the zone are pooled;
  - `D` is taken in steps of 0.5 hPa;
  - the share of days with foehn never falls as `D` grows;
  - a step rests on at least 60 station-days from 15 different days;
  - each share is rounded to tenths.
- **Caps.** The shown numbers are capped:
  - foehn is shown at most as 7 of 10, and below "likely" at most as 4;
  - dangerous foehn is shown at most as 4 of 10 below the top level;
  - at the top level the danger line reads "about half".

  Above these caps the unseen period could not tell the steps apart. The caps were themselves read off the unseen
  period.
- **Dry air south of the ridge.** A day counts as dry when the relative humidity at 2 m at Lugano or Bolzano is 50 %
  or less in an hour when `D` reaches "possible". Only a dry day reaches "likely" or higher, using its own limits
  and tables. On other days the level stays "possible", with one small number per zone. The humidity comes in the
  same request as the pressure.
- **Winter north of the ridge.** From November to February the north side uses a winter table and shows "possible"
  at most. There, at the same `D`, foehn reached the valley floor about a third as often as from March to October.
- **Cold air north of the ridge in Tyrol.** Up to 65 km north of the ridge in the Tyrol sector, a day counts as
  without cold air in the valley when, in an hour when `D` reaches "possible", the potential temperature at 2 m at
  the Brenner pass point (47.00 N, 11.51 E, 1,598 m) is at most 2 K above that at Innsbruck (584 m). Then the foehn
  has mixed the valley air through to the pass. Such a day uses its own limits and tables: "likely" from 2 hPa and
  "dangerous foehn likely" from 7 hPa within 15 km, from 5 and 7.5 hPa at 15 to 65 km. On a day with cold air the
  level stays "possible", with the small numbers of such days. In winter both kinds of day stay at "possible" and
  take their own winter numbers. The 2 m temperature comes in the same request as the pressure. The step was fitted
  for both north sectors together and frozen with the other tables; it is used in the Tyrol sector only
  ([Cold air north of the ridge in Tyrol](#cold-air-north-of-the-ridge-in-tyrol)).
- **No number in two places.** Beyond 65 km north of the ridge and in the two western boxes, only the word is shown:
  - each has 4 stations;
  - the tables had no skill on the unseen period;
  - one station carried most of the foehn.

  There the app also says that foehn often blows over the mountains without reaching the valley.

### Reliability on the unseen period

Station-days with a level shown, March to October 2023, stated against measured:

| | Stated | Measured |
|---|---|---|
| Foehn, south side | 45 % | 46 % |
| Dangerous foehn, south side | 12 % | 15 % |
| Foehn, north side | 36 % | 27 % |
| Dangerous foehn, north side | 18 % | 12 % |

- **South side.** The foehn number held within one tenth from 1 to 7 of 10. With the dry-air step it held within one
  tenth from 0 to 8 of 10, in the season and in winter.
- **North side.** The numbers were right up to 3 of 10. From 4 of 10 upward the measured share was 1 to 3 tenths
  lower than stated.
  - 2023 was the weakest of the four years for foehn north of the ridge, and 2024 the strongest.
  - The upper steps rest on 6 to 25 days a year.
  - So the upper north-side numbers are known only to about 2 tenths.
- **Dangerous foehn.** The numbers were right up to 3 of 10. Above that, the measured share was about half on the
  south side and a third to a half on the north side, whatever was stated. This is why the top level reads "about
  half".
- **Single stations.** The number is an average over the zone, and single stations differ widely. At 4 to 6 hPa,
  15 to 65 km north of the ridge, foehn came on 0 to 82 % of such days, depending on the station.

Levels against measured days, unseen period, March to October. "81/20, 45 %" means: 81 % of the foehn days were
found, a level was shown on 20 % of the days without foehn, and 45 % of the days with a level were foehn days.

| Zone | Any level, against foehn days | "likely" or more, against foehn days | "dangerous", against dangerous-foehn days |
|---|---|---|---|
| North 0 to 15 km | 81/20, 45 % | 47/6, 59 % | 35/3, 41 % |
| North 15 to 65 km | 83/18, 27 % | 32/3, 45 % | 24/1, 46 % |
| North beyond 65 km | 85/11, 14 % | 20/2, 19 % | 40/2, 19 % |
| Swiss south 0 to 15 km | 71/17, 54 % | 48/4, 77 % | 32/2, 66 % |
| Swiss south 15 to 50 km | 89/13, 50 % | 39/1, 88 % | 19/1, 54 % |
| Swiss south beyond 50 km | 92/11, 48 % | 31/1, 83 % | 35/2, 50 % |
| South Tyrol 0 to 15 km | 67/29, 44 % | none | none |
| South Tyrol 15 to 40 km | 77/21, 50 % | 47/8, 62 % | none |
| South Tyrol beyond 40 km | 79/18, 40 % | 6/0, 93 % | none |

- **Pressure only.** These are the levels without the dry-air and the cold-air steps. With the dry-air step, on the
  south side:
  - "likely" or more finds 62 % of the foehn days instead of 26 %, at 10 % false alarms, and is right on 59 % of its
    days;
  - it holds 87 % of the dangerous-foehn days instead of 49 %;
  - South Tyrol within 15 km gets a "likely" level that is right on about half of its days.
- **Where the danger shows.** Almost every dangerous-foehn day, 93 to 97 %, had some level. Only about one in five
  had the top level. So the danger number is shown on every level, and "possible" is not a level that says harmless.
- **Over the year.** Any level found 80 % of the foehn days with 22 % false alarms. In winter it found 88 % with 27 %.

### Cold air north of the ridge in Tyrol

Scored on the same unseen period, north of the ridge up to 65 km in the Tyrol sector (17 valley stations), the
rule without the step → with it. The tables of the step were frozen before this scoring. These figures are a reading
of one sector out of the scoring of both, so their ranges are wide.

- **Levels, March to October.** "likely" or more: 27/3.3, 42 % → 32/3.0, 49 %. It finds 5.6 points more of the foehn
  days (90 % range -4.5 to +14.8) at 0.2 points fewer false alarms.
- **Numbers.** The Brier skill of the foehn number rises by 0.037 from March to October, 0.056 over the year and
  0.120 from November to February; that of the dangerous-foehn number by 0.018, 0.043 and 0.092. The ranges over the
  year and in winter lie at or above zero.
- **Days with cold air in the valley, March to October.** Without the step the app stated 36 % for these days, and
  19 % were measured; with the step it states 20 %. Dangerous foehn: 13 % stated without the step, 5 % with it,
  5 % measured.
- **Winter.** On a winter day without cold air the step states about 4 of 10, and 43 % were measured; the winter
  table without the step said 2 to 3 of 10. On the other winter days it states 1 of 10 or less, and 4 % were
  measured. Winter stays at "possible": with the step a winter "likely" would have been right on only 28 % of its
  days.
- **Tenth by tenth** the numbers are not more reliable than before; the gain is in telling the days apart.
- **Second check.** Fitted again on 2025 and 2026 and scored on 2023-09-01 to 2024-12-31, which overlaps the tuning
  years: the skill of the foehn number rises by 0.035, 0.060 and 0.192 (season, year, winter), all ranges above
  zero.
- **Lead time.** Checked with earlier runs on 2024 to 2026. Today and tomorrow the step keeps its gain: the
  difference between pass and valley hardly moves (0.0 K on average, spread 1.5 K). From the third day the hours come
  from coarser models that do not hold the cold air in the valley; the difference is 0.8 to 1.7 K smaller, with a
  spread of 3 K around the limit of 2 K. Up to four days ahead a small gain stays from March to October. In winter
  the gain is gone from the third day, and on the days it calls "no cold air" the step states 36 to 37 % where 12 to
  22 % were measured. At five days ahead its "likely" is right less often (60 → 48 %). The app uses the step on all
  five days.
- **Swiss sector.** Not used: it needs two more points, and its numbers did not improve beyond their ranges on the
  unseen period.

### Winter

- **North of the ridge.** The March to October table would have stated 43 % for the unseen winter months, where 12 %
  was measured. The winter table states 15 %, and its numbers held from 0 to 5 of 10. Winter therefore shows
  "possible" at most there: foehn stayed below half of the days at every `D`.
- **South of the ridge.** One table serves the whole year: 49 % stated, 41 % measured. The dangerous-foehn number was
  about right.

### Lead time

- **Data.** Earlier runs of the same model were checked for 2024 to 2026, with forecasts made 1 to 5 days ahead.
  They exist from January 2024 only, so this check covers the fitting years, not the unseen period.
- **How far `D` moves.** Against the latest run, the day's largest `D` moves by:
  - 0.8 to 1.0 hPa one day earlier;
  - 1.6 to 1.9 hPa four days earlier;
  - 2.1 to 2.6 hPa five days earlier.
- **Up to four days ahead.** The levels find 3 to 5 points fewer foehn days at the same false alarms, and the numbers
  stay within one tenth.
- **Five days ahead.** The levels find 6 to 10 points fewer foehn days, and the upper north-side numbers are 1 to 2
  tenths too high.
- **In the app.** The fifth day is read 4 to 5 days ahead, so the app says that the last day is less certain. The
  dry-air step keeps its gain at every lead; the cold-air step does not
  ([Cold air north of the ridge in Tyrol](#cold-air-north-of-the-ridge-in-tyrol)).

### Limits

- **Valley floor only.** The numbers count measured foehn at valley stations. Aloft the foehn wind is stronger and
  starts earlier. North of the ridge the guides advise against flying from about 4 hPa, where the app may still show
  "possible".
- **Not checked:**
  - night hours;
  - places between the stations;
  - launch heights;
  - models other than ICON.
- **South Tyrol.** Pressure alone never reaches the "dangerous" level there. Within 15 km of the ridge more pressure
  does not make foehn at the valley stations more likely.
- **Outside the region.** East of 12.8 E and at the French and Slovenian edges of the Alps no pair was good enough,
  so nothing is shown there (below).

### Where the app shows no foehn

At four stations at the French edge of the Alps the Swiss rule is on for 65 to 89 % of the derived foehn days (2024 to
2026) and for 30 % of the other days. Other pressure pairs were tried there and at the Slovenian edge, scored on 2023
against derived foehn days, the bora against the measured wind; none reaches 80 %, so nothing is shown. Abroad, 9 of 13
valley stations were judged not trustworthy for derived foehn days over the whole year.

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
- Hourly station data of Austria: [GeoSphere Austria Data Hub](https://data.hub.geosphere.at/), dataset
  `klima-v2-1h`.
- Station data of South Tyrol:
  [open data of the Autonomous Province of Bolzano](https://geoservices.buergernetz.bz.it/services/meteo/v1/).
- Hourly observations of Germany:
  [DWD open data](https://opendata.dwd.de/climate_environment/CDC/observations_germany/climate/hourly/).
- Innsbruck foehn diagnosis: [ACINN, University of Innsbruck](https://acinn-data.uibk.ac.at/station/1/FOEHN/),
  CC BY 4.0.
- Derived foehn days: Dürr, B., 2008: Automatisiertes Verfahren zur Bestimmung von Föhn in Alpentälern.
  Arbeitsberichte der MeteoSchweiz, 223.
- Station data for the derived foehn days outside Switzerland and for the bora: GeoSphere Austria, hourly station data,
  [doi:10.60669/9bdm-yq93](https://doi.org/10.60669/9bdm-yq93), CC BY 4.0; Météo-France, "Données climatologiques de
  base - horaires", on [data.gouv.fr](https://www.data.gouv.fr/), Licence Ouverte 2.0; for Slovenia the NOAA Integrated
  Surface Database, open to the public.
- Forecasts, archived forecasts and earlier runs: [Open-Meteo](https://open-meteo.com/en/docs), CC BY 4.0; for foehn
  the model `icon_seamless` of DWD.
- Landing in strong wind:
  - [DHV-info 170, "Starkwindlanden"](https://fluso.ch/wp-content/uploads/2018/02/6-landeeinteilung-bei-starkwind.pdf);
  - [DHV-magazin 239, "Windfarben für die Sicherheit"](https://www.dhv.de/media/jahre/2024/07_wetter/Wetterwissen/DHVmagazin_Artikel/Wind/2_2023_239_Windfarben_fuer_die_Sicherheit.pdf);
  - [SHV, Swiss Glider 09/10 2023, the Vercorin accident](https://www.shv-fsvl.ch/fileadmin/files/redakteure/Allgemein/Sicherheit/Sicherheit/Unfall_Vercorin.pdf).
