package com.cloudbasepredictor.data.search

import com.cloudbasepredictor.data.launch.LaunchSiteNameIndex
import com.cloudbasepredictor.model.ForecastMapLocation
import com.cloudbasepredictor.model.forecastMapDistanceMeters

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

/** The tier at which [name] matches this query, or null when it does not. */
internal fun SearchQueryKey.match(name: String): MatchTier? = matchFolded(name.foldForSearch(), this)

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

/**
 * The best [limit] launch sites of the index for [key], with distances from [origin]. Every folded name is
 * compared; only a match that can still enter the best [limit] becomes a result, kept in [RANKING] order, so a
 * short query that matches thousands of names costs no sort of them all.
 */
internal fun LaunchSiteNameIndex.search(key: SearchQueryKey, origin: SearchOrigin?, limit: Int): List<RankedResult> {
    val best = ArrayList<RankedResult>(limit + 1)
    for (i in entries.indices) {
        val nameTier = matchFolded(foldedNames[i], key)
        // The launch is found once, by the name that matches best; its own name wins a tie.
        val other = otherNames[i]
            ?.mapNotNull { name -> matchFolded(name.folded, key)?.let { name.name to it } }
            ?.minByOrNull { it.second }
            ?.takeIf { nameTier == null || it.second < nameTier }
        val tier = (other?.second ?: nameTier)?.takeIf { best.size < limit || it <= best.last().tier } ?: continue
        val site = entries[i]
        val candidate = RankedResult(
            result = PlaceSearchResult(
                kind = PlaceSearchResultKind.LAUNCH_SITE,
                id = site.id,
                name = site.name,
                detail = site.countryCode,
                matchedName = other?.first,
                latitude = site.latitude,
                longitude = site.longitude,
                distanceMeters = origin?.distanceTo(site.latitude, site.longitude),
            ),
            tier = tier,
        )
        val position = best.binarySearch { RANKING.compare(it, candidate) }.let { if (it < 0) -it - 1 else it }
        if (position < limit) {
            best.add(position, candidate)
            if (best.size > limit) best.removeAt(limit)
        }
    }
    return best
}

internal fun SearchOrigin.distanceTo(latitude: Double, longitude: Double): Double =
    forecastMapDistanceMeters(
        ForecastMapLocation(this.latitude, this.longitude),
        ForecastMapLocation(latitude, longitude),
    )
