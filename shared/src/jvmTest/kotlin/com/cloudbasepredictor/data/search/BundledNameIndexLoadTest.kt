package com.cloudbasepredictor.data.search

import com.cloudbasepredictor.data.launch.LaunchSiteNameIndex
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.measureTimedValue
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.last
import kotlinx.coroutines.runBlocking

/**
 * Reads the name index the APK ships and reports its size and the time to read and search it, so a change of
 * the format or of the matching that makes it slow shows here first.
 */
class BundledNameIndexLoadTest {
    @Test
    fun theBundledIndexLoadsAndAnswersQuickly() = runBlocking {
        val file = File(BUNDLED_INDEX_PATH)
        val text = file.readText()

        val (index, coldParseTime) = measureTimedValue { LaunchSiteNameIndex.parse(text) }
        val (_, warmParseTime) = measureTimedValue { LaunchSiteNameIndex.parse(text) }
        val search = DefaultPlaceSearch(
            favorites = { emptyList() },
            launchSiteNames = { index },
            towns = { _, _ -> emptyList() },
            townsEnabled = { false },
        )
        val (first, firstQueryTime) = measureTimedValue {
            search.results(flowOf("monte")) { SearchOrigin(46.0, 8.0) }.last()
        }
        val (_, nextQueryTime) = measureTimedValue {
            search.results(flowOf("col de")) { SearchOrigin(46.0, 8.0) }.last()
        }

        println(
            "Name index: ${file.length()} bytes, ${index.entries.size} names; parse and fold cold $coldParseTime, " +
                "warm $warmParseTime; first query $firstQueryTime, next query $nextQueryTime",
        )
        assertEquals("ParaglidingEarth, FFVL, HPGT flysteder", index.attribution.name)
        assertEquals("CC BY-SA 4.0", index.attribution.license)
        assertTrue(index.entries.size > MINIMUM_NAMES, "${index.entries.size} names")
        assertEquals(DefaultPlaceSearch.MAX_LAUNCH_SITE_RESULTS, first.results.size)
        assertTrue(coldParseTime.inWholeMilliseconds < BUDGET_MILLIS, "parse took $coldParseTime")
        assertTrue(firstQueryTime.inWholeMilliseconds < BUDGET_MILLIS, "first query took $firstQueryTime")
    }

    @Test
    fun theBundledOtherNamesFindTheirLaunch() = runBlocking {
        val index = LaunchSiteNameIndex.parse(File(BUNDLED_INDEX_PATH).readText())
            .withOtherNames(File(BUNDLED_OTHER_NAMES_PATH).readText())
        val (id, names) = index.otherNames.entries.first()

        val key = SearchQueryKey(names.first().name)
        assertTrue(index.entries[id].id in index.search(key, null, 20).map { it.result.id }, names.first().name)
    }

    @Test
    fun aSearchForTheRealNameFindsASiteTheSourceHoldsInABrokenEncoding() = runBlocking {
        val index = LaunchSiteNameIndex.parse(File(BUNDLED_INDEX_PATH).readText())
        val search = DefaultPlaceSearch(
            favorites = { emptyList() },
            launchSiteNames = { index },
            towns = { _, _ -> emptyList() },
            townsEnabled = { false },
        )

        val names = search.results(flowOf("Ötz")) { SearchOrigin(47.0, 11.0) }.last().results.map { it.name }

        assertTrue("Gamskogl Ötztal" in names && "Ötz Mittelstation" in names, "$names")
    }

    private companion object {
        const val BUNDLED_INDEX_PATH = "../app/src/main/assets/launch-sites/launches/names.tsv"
        const val BUNDLED_OTHER_NAMES_PATH = "../app/src/main/assets/launch-sites/launches/other-names.tsv"
        const val MINIMUM_NAMES = 10_000
        // Generous for a shared CI runner; a local run takes a fraction of it.
        const val BUDGET_MILLIS = 3_000L
    }
}
