package com.cloudbasepredictor.ui.screens.forecast

/** The English foehn texts, for previews, tests and the English web catalog; Android takes its resources. */
val englishForecastFoehnStrings = ForecastFoehnStrings(
    title = "Foehn",
    possible = "possible",
    likely = "likely",
    strong = "strong",
    noData = "no data",
    openDetails = "Foehn details",
    dayMarkPossible = "Foehn possible",
    dayMarkLikely = "Foehn likely",
    dayMarkStrong = "Strong foehn",
    dayMarkNoData = "No foehn data",
    southFoehn = "South foehn",
    northFoehn = "North foehn",
    possibleSouthFoehn = "Possible south foehn",
    likelySouthFoehn = "Likely south foehn",
    strongSouthFoehn = "Strong south foehn",
    possibleNorthFoehn = "Possible north foehn",
    likelyNorthFoehn = "Likely north foehn",
    strongNorthFoehn = "Strong north foehn",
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
        "solid for strong. Tap it for the pressure curve of the next days.",
    helpThermals = "At likely and strong foehn the thermals are hatched too: the foehn can tear them apart.",
    helpDays = "The bars on a day show its strongest level, one to three; a question mark means that values " +
        "are missing.",
    helpRule = "The app compares the sea-level pressure of {south} and {north} from ICON. It describes the flow " +
        "over the Alps, not whether the foehn reaches a given valley, and no mark does not mean that it is safe.",
    twoStepsNote = "Here “possible” comes from the pressure alone. “Likely” also needs gusts at this place near " +
        "the ridge, or farther away no cold air lying in the valley, so the curve has no band for it.",
    southTyrolNote = "South of the main ridge the app warns of north foehn, so the curve falls below zero. In the " +
        "valleys it takes Bolzano − Innsbruck, near the ridge Merano − Landeck, with the gust, the humidity or the " +
        "temperatures. Within 15 km of the ridge there are no levels from April to September.",
    launchHeightNote = "South of the main ridge above about 1,550 m the level comes from the gust and a wind between " +
        "west and east over north at this place, for today and tomorrow only, not from the curve; only “strong” also " +
        "needs Bolzano − Innsbruck at −8 hPa or lower. Within 15 km of the ridge there are no levels from April to " +
        "September.",
    heightUnknownNote = "The forecast gives no height for this place, so the app cannot tell a valley from a launch " +
        "above about 1,550 m and shows no levels south of the main ridge.",
)
