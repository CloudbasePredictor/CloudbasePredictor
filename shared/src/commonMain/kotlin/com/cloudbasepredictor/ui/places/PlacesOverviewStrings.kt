package com.cloudbasepredictor.ui.places

/**
 * The texts of the list of places, from the resources on Android and from the web strings in the browser.
 * A `%s` stands for the value named in the comment.
 */
data class PlacesOverviewStrings(
    /** The title of the list. */
    val title: String,
    /** What a tap on the place name does. */
    val openList: String,
    /** `%s` is the name of the place on screen. */
    val nearSection: String,
    val fartherSection: String,
    /** Under the name of the place on screen. */
    val shownNow: String,
    /** `%s` is the distance. */
    val distanceKm: String,
    /** `%s` is the distance. */
    val distanceMiles: String,
    val loadForecast: String,
    val reasonRain: String,
    /** `%s` is the wind or gust speed, without its unit. */
    val reasonWind: String,
    /** Thermals below 600 m above the place. */
    val reasonLow: String,
    /** Thermals weaker than 1.8 m/s. */
    val reasonWeak: String,
    val legendThermals: String,
    /** `%s` is a height, such as 1.3 km. */
    val legendHeight: String,
    val legendSavedEarlier: String,
    /** For screen readers: three good hours in a row or more. */
    val fullDay: String,
    /** For screen readers: one or two good hours. */
    val shortDay: String,
    /** For screen readers: a day the forecast does not reach. */
    val noForecast: String,
    /** Shown while there is no favorite. */
    val noFavorites: String,
    /** Under the name when a download failed for want of a connection; the whole text is for screen readers. */
    val errorOffline: String,
    /** Under the name after an answer 429: the service asks to wait. */
    val errorRateLimited: String,
    /** Under the name after any other failed download. */
    val errorFailed: String,
    /** For screen readers: the button and the long press that open the actions of a row; `%s` is the name. */
    val rowActions: String,
    /** The action that opens the forecast of the place. */
    val open: String,
    val rename: String,
    /** The title of the dialog that renames a place. */
    val renameTitle: String,
    /** In the header of the list: the link of all favorites. */
    val shareAll: String,
    /** `%s` is a distance measured from the device. */
    val distanceFromYou: String,
    /** The choice that orders the favorites by their distance from the device. */
    val sortByDistanceFromYou: String,
    /** Above the favorites in that order. */
    val byDistanceFromYouSection: String,
)
