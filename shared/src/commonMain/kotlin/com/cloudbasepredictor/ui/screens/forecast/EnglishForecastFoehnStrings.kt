package com.cloudbasepredictor.ui.screens.forecast

/** The English foehn texts, for previews, tests and the English web catalog; Android takes its resources. */
val englishForecastFoehnStrings = ForecastFoehnStrings(
    title = "Foehn",
    possible = "possible",
    likely = "likely",
    strong = "dangerous",
    noData = "no data",
    openDetails = "Foehn details",
    dayMarkPossible = "Foehn possible",
    dayMarkLikely = "Foehn likely",
    dayMarkStrong = "Dangerous foehn likely",
    dayMarkNoData = "No foehn data",
    southFoehn = "South foehn",
    northFoehn = "North foehn",
    possibleSouthFoehn = "Possible south foehn",
    likelySouthFoehn = "Likely south foehn",
    strongSouthFoehn = "Dangerous south foehn likely",
    possibleNorthFoehn = "Possible north foehn",
    likelyNorthFoehn = "Likely north foehn",
    strongNorthFoehn = "Dangerous north foehn likely",
    noFoehnData = "No foehn data",
    downloadFailed = "The pressure could not be downloaded. Try again later.",
    pressureDifference = "Pressure south − north, hPa",
    sideLabel = "Side of the main ridge",
    sideNorth = "north",
    sideSouth = "south",
    distanceLabel = "Distance from the main ridge",
    sourceLabel = "Estimate from",
    valleyNote = "Here the foehn often blows over the mountains without reaching the valley.",
    notSafeNote = "The estimate describes the flow over the Alps, not the wind at one launch. " +
        "No mark does not mean that it is safe to fly.",
    staleNote = "A newer download failed; these are the last saved values.",
    helpStrip = "The strip above the time axis marks the hours of foehn: dots for possible, hatching for likely, " +
        "solid for dangerous foehn. Its label gives the level of the day and on how many of 10 such days foehn came. " +
        "Tap it for the details and the pressure curve.",
    helpThermals = "At likely and dangerous foehn the thermals are hatched too: the foehn can tear them apart.",
    helpDays = "The mark on a day shows its level between 06 and 18 UTC: a hollow dot for possible, a filled dot " +
        "for likely, a dot in a ring for dangerous foehn; 6/10 tells on how many of 10 such days foehn came " +
        "to the valley. A question mark means that values are missing.",
    helpRule = "The app compares the sea-level pressure of {south} and {north} from ICON; south of the ridge it also " +
        "checks whether the air at {south} is dry. North of the ridge in Tyrol, a pool of cold air in the valley " +
        "lowers the level. The numbers count on how many of 10 days like this foehn, and dangerous foehn with gusts " +
        "of 40 km/h or more, came to the valley stations of the zone in 2024 to 2026. The last day is less certain, " +
        "and no mark does not mean that it is safe.",
    tenths = "{n} of 10",
    valleyLine = "Foehn in the valley: on about {n} of 10 days like this",
    dangerLine = "Dangerous at the landing: on about {n} of 10 (gusts of 40 km/h or more)",
    dangerHalfLine = "Dangerous at the landing: on about half of the days like this (gusts of 40 km/h or more)",
    smallPrint = "Counted at the valley stations of this zone, 2024 to 2026. Valleys differ a lot; this is not a " +
        "forecast for your landing field. At launch height the foehn wind is stronger and starts earlier.",
    helpAloft = "Aloft the foehn wind is stronger than in the valley: the guides advise against flying north of the " +
        "ridge from about 4 hPa.",
)
