@file:OptIn(kotlin.js.ExperimentalWasmJsInterop::class)

package com.cloudbasepredictor.web.launch

import com.cloudbasepredictor.data.launch.LaunchSiteNameIndex
import com.cloudbasepredictor.data.search.DefaultPlaceSearch
import com.cloudbasepredictor.data.search.PlaceSearchQuery
import com.cloudbasepredictor.data.search.SearchOrigin
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.last
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import kotlinx.coroutines.yield
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.seconds

/**
 * The name index on the browser's only thread, in real time: a ticker coroutine runs beside the load and the
 * searches, and the longest gap between its turns is the longest span in which the page could not draw.
 */
class NameIndexBrowserTimingTest {
    @Test
    fun loadingAndSearchingTheIndexLeavesTheBrowserFrequentTurns() = runTest(timeout = TEST_TIMEOUT) {
        val text = syntheticIndex(SITE_COUNT)
        val timings = withContext(Dispatchers.Default) { measure(text) }

        println(
            "Name index in the browser: ${text.length} chars, $SITE_COUNT names; parse and fold " +
                "${timings.parseMillis} ms, first query ${timings.firstQueryMillis} ms, next query " +
                "${timings.nextQueryMillis} ms, longest span without a turn ${timings.longestBlockMillis} ms",
        )
        assertEquals(DefaultPlaceSearch.MAX_LAUNCH_SITE_RESULTS, timings.firstResults)
        assertTrue(timings.longestBlockMillis < BLOCK_BUDGET_MILLIS, "blocked ${timings.longestBlockMillis} ms")
    }

    private suspend fun measure(text: String): Timings = coroutineScope {
        var longestBlock = 0.0
        var running = true
        val ticker = launch {
            var last = now()
            while (running) {
                yield()
                val current = now()
                longestBlock = maxOf(longestBlock, current - last)
                last = current
            }
        }
        val parseStart = now()
        val index = LaunchSiteNameIndex.parse(text)
        val parseMillis = now() - parseStart
        val search = DefaultPlaceSearch(
            favorites = { emptyList() },
            launchSiteNames = { index },
            towns = { _, _ -> emptyList() },
            townsEnabled = { false },
            dispatcher = Dispatchers.Default,
        )
        val firstStart = now()
        val first = search.results(flowOf(PlaceSearchQuery("monte", ORIGIN))).last()
        val firstQueryMillis = now() - firstStart
        val nextStart = now()
        search.results(flowOf(PlaceSearchQuery("col de", ORIGIN))).last()
        val nextQueryMillis = now() - nextStart
        running = false
        ticker.join()
        Timings(
            parseMillis = parseMillis.toInt(),
            firstQueryMillis = firstQueryMillis.toInt(),
            nextQueryMillis = nextQueryMillis.toInt(),
            longestBlockMillis = longestBlock.toInt(),
            firstResults = first.results.size,
        )
    }

    private class Timings(
        val parseMillis: Int,
        val firstQueryMillis: Int,
        val nextQueryMillis: Int,
        val longestBlockMillis: Int,
        val firstResults: Int,
    )

    private companion object {
        // The size of the published index: 11,500 sites.
        const val SITE_COUNT = 11_500
        // A frame budget is 16 ms; a search that keeps every span under this still feels immediate.
        const val BLOCK_BUDGET_MILLIS = 100
        val TEST_TIMEOUT = 60.seconds
        val ORIGIN = SearchOrigin(latitude = 46.0, longitude = 8.0)
        val WORDS = listOf(
            "Monte", "Col de", "Säntis", "Brauneck", "Pré", "Puy", "Cerro", "Mont", "Pic", "Šmarna",
            "Ölberg", "Grappa", "Forclaz", "Łysica", "Niederhorn", "Pointe", "Serra", "Tête", "Wasserkuppe", "Dôme",
        )

        /** An index shaped like the published one: about 40 bytes a row, some accents, two words a name. */
        fun syntheticIndex(count: Int): String = buildString {
            append("#launch-site-names\t1\n#source\tParaglidingEarth\n#license\tCC BY-SA 3.0\n")
            for (i in 0 until count) {
                val name = "${WORDS[i % WORDS.size]} ${WORDS[(i * 7 + 3) % WORDS.size]} $i"
                val latitude = (i % 1_400) / 10.0 - 70.0
                val longitude = (i % 3_600) / 10.0 - 180.0
                append("$i\t$latitude\t$longitude\tch\t$name\n")
            }
        }

        fun now(): Double = performanceNow()
    }
}

private fun performanceNow(): Double = js("performance.now()")
