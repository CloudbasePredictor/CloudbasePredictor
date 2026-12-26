package com.cloudbasepredictor.data.search

import com.cloudbasepredictor.data.launch.LaunchSiteNameIndex
import kotlinx.coroutines.yield

/**
 * The best [limit] launch sites of the index for [key]. One pass over the folded names finds every name with
 * the first query word at a word start; only those are classified, so a query costs about one scan of the
 * folded text (about 170,000 characters). It yields every few hundred candidates for the browser.
 */
internal suspend fun LaunchSiteNameIndex.search(
    key: SearchQueryKey,
    origin: SearchOrigin?,
    limit: Int,
): List<RankedResult> {
    val firstWord = key.words.firstOrNull() ?: return emptyList()
    val candidates = ArrayList<Candidate>()
    var examined = 0
    var position = foldedNames.indexOf(firstWord)
    while (position >= 0) {
        val entry = entryAt(position)
        val start = foldedStarts[entry]
        val end = foldedEnd(entry)
        val atWordStart = position == start || foldedNames[position - 1] == ' '
        if (atWordStart) {
            matchFolded(foldedNames.substring(start, end), key)?.let { tier ->
                val distance = origin?.distanceTo(latitudeAt(entry), longitudeAt(entry))
                candidates += Candidate(entry, tier, distance, end - start)
            }
            if (++examined % CANDIDATES_PER_SLICE == 0) yield()
        }
        // A name is classified once; elsewhere a later word of the same name may still start with the word.
        position = foldedNames.indexOf(firstWord, if (atWordStart) end + 1 else position + 1)
    }
    return candidates
        .sortedWith(CANDIDATE_RANKING)
        .take(limit)
        .map { candidate ->
            val site = get(candidate.entry)
            RankedResult(
                result = PlaceSearchResult(
                    kind = PlaceSearchResultKind.LAUNCH_SITE,
                    id = site.id,
                    name = site.name,
                    detail = site.countryCode,
                    latitude = site.latitude,
                    longitude = site.longitude,
                    distanceMeters = candidate.distanceMeters,
                ),
                tier = candidate.tier,
            )
        }
}

/** The entry whose folded name holds [position]: the last one starting at or before it. */
private fun LaunchSiteNameIndex.entryAt(position: Int): Int {
    var low = 0
    var high = foldedStarts.size - 1
    while (low < high) {
        val middle = (low + high + 1) ushr 1
        if (foldedStarts[middle] <= position) low = middle else high = middle - 1
    }
    return low
}

private class Candidate(
    val entry: Int,
    val tier: MatchTier,
    val distanceMeters: Double?,
    val foldedLength: Int,
)

private val CANDIDATE_RANKING: Comparator<Candidate> =
    compareBy<Candidate> { it.tier.ordinal }
        .thenBy { it.distanceMeters ?: Double.MAX_VALUE }
        .thenBy { it.foldedLength }
        .thenBy { it.entry }

private const val CANDIDATES_PER_SLICE = 256
