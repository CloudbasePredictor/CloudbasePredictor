package com.cloudbasepredictor.data.search

import kotlin.math.PI
import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/** How well a name matches a query, best first. */
internal enum class MatchTier {
    /** The whole name is the query: "Fiesch" for "fiesch". */
    EXACT,

    /** The name starts with the query: "Fiesch Kühboden" for "fies". */
    PREFIX,

    /** A later word of the name starts with the query: "Monte Grappa" for "grap". */
    WORD_PREFIX,

    /** Every word of the query starts a word of the name, in any order: "Grappa Monte" for "monte grap". */
    ALL_WORDS,

    /** A town the geocoder found under another name, such as "München" for "Munich". */
    OTHER,
}

/** A folded query: its text and words, see [foldForSearch]. */
internal class SearchQueryKey(text: String) {
    val folded: String = text.foldForSearch()
    val words: List<String> = folded.searchWords()
}

/** A folded name, prepared once and matched against many queries. */
internal class SearchNameKey(name: String) {
    private val folded: String = name.foldForSearch()

    fun match(query: SearchQueryKey): MatchTier? = matchFolded(folded, query)
}

/** The tier at which the folded [name] matches [query], or null when it does not. */
internal fun matchFolded(name: String, query: SearchQueryKey): MatchTier? {
    val text = query.folded
    return when {
        text.isEmpty() -> null
        name == text -> MatchTier.EXACT
        name.startsWith(text) -> MatchTier.PREFIX
        name.contains(" $text") -> MatchTier.WORD_PREFIX
        query.words.size > 1 && query.words.all { word -> name.startsWith(word) || name.contains(" $word") } ->
            MatchTier.ALL_WORDS
        else -> null
    }
}

/** Great-circle distance in metres. */
internal fun distanceMeters(
    fromLatitude: Double,
    fromLongitude: Double,
    toLatitude: Double,
    toLongitude: Double,
): Double {
    val deltaLatitude = (toLatitude - fromLatitude).toRadians()
    val deltaLongitude = (toLongitude - fromLongitude).toRadians()
    val haversine = sin(deltaLatitude / 2).let { it * it } +
        cos(fromLatitude.toRadians()) * cos(toLatitude.toRadians()) * sin(deltaLongitude / 2).let { it * it }
    return 2 * EARTH_RADIUS_METERS * asin(min(1.0, sqrt(haversine)))
}

internal fun SearchOrigin.distanceTo(latitude: Double, longitude: Double): Double =
    distanceMeters(this.latitude, this.longitude, latitude, longitude)

private fun Double.toRadians(): Double = this * PI / HALF_TURN_DEGREES

private const val EARTH_RADIUS_METERS = 6_371_000.0
private const val HALF_TURN_DEGREES = 180.0
