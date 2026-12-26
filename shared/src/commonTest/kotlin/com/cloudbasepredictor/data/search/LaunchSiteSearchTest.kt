package com.cloudbasepredictor.data.search

import com.cloudbasepredictor.data.launch.LaunchSiteName
import com.cloudbasepredictor.data.launch.LaunchSiteNameIndex
import com.cloudbasepredictor.data.launch.LaunchSiteSnapshotAttribution
import kotlin.test.Test
import kotlin.test.assertEquals

class LaunchSiteSearchTest {
    @Test
    fun theTopTwentyAreTheFirstTwentyOfAllMatchesSorted() {
        for ((query, origin) in listOf("monte" to null, "monte" to ORIGIN, "grappa" to ORIGIN, "monte grap" to null)) {
            val key = SearchQueryKey(query)

            val fast = INDEX.search(key, origin, LIMIT).map { it.result.id }

            assertEquals(allMatchesSorted(key, origin).take(LIMIT), fast, "\"$query\" from $origin")
        }
    }

    @Test
    fun sitesOfTheSameNameKeepOneOrderByIdAtTheCutOff() {
        // Thirty sites called "Monte" without an origin tie on everything but the id.
        val sites = List(30) { i -> LaunchSiteName("dup-${29 - i}", "Monte", 45.0, 11.0, "it") }
        val index = LaunchSiteNameIndex.of(sites, ATTRIBUTION)

        val ids = index.search(SearchQueryKey("monte"), origin = null, limit = LIMIT).map { it.result.id }

        assertEquals(sites.map { it.id }.sorted().take(LIMIT), ids)
    }

    private fun allMatchesSorted(key: SearchQueryKey, origin: SearchOrigin?): List<String> =
        INDEX.entries
            .mapNotNull { site ->
                key.match(site.name)?.let { tier ->
                    val result = PlaceSearchResult(
                        kind = PlaceSearchResultKind.LAUNCH_SITE,
                        id = site.id,
                        name = site.name,
                        detail = site.countryCode,
                        latitude = site.latitude,
                        longitude = site.longitude,
                        distanceMeters = origin?.distanceTo(site.latitude, site.longitude),
                    )
                    RankedResult(result, tier)
                }
            }
            .sortedWith(RANKING)
            .map { it.result.id }

    private companion object {
        const val LIMIT = 20
        val ORIGIN = SearchOrigin(45.8, 11.8)
        val ATTRIBUTION = LaunchSiteSnapshotAttribution("ParaglidingEarth", "CC BY-SA 3.0")
        val WORDS = listOf("Monte", "Grappa", "Col", "Cima", "Monte Grappa", "Passo")

        /**
         * Sixty sites, most of them matching "monte": several tiers and duplicate names, with the best
         * matches (the exact "Monte" and "Grappa Monte" sites) at the end, after the list is full.
         */
        val INDEX = LaunchSiteNameIndex.of(
            List(54) { i ->
                LaunchSiteName(
                    id = "s$i",
                    name = "${WORDS[i % WORDS.size]} ${WORDS[(i * 5 + 1) % WORDS.size]}",
                    latitude = 45.0 + (i % 9) * 0.1,
                    longitude = 11.0 + (i % 7) * 0.1,
                    countryCode = "it",
                )
            } + List(6) { i ->
                LaunchSiteName("late$i", if (i % 2 == 0) "Monte" else "Grappa Monte", 45.8, 11.8 + i * 0.01, "it")
            },
            ATTRIBUTION,
        )
    }
}
