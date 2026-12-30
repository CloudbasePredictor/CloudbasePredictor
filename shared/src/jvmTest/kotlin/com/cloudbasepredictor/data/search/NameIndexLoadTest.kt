package com.cloudbasepredictor.data.search

import com.cloudbasepredictor.data.launch.LaunchSiteNameIndex
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.measureTimedValue
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.last
import kotlinx.coroutines.runBlocking

/**
 * Reads a name index of the size of the published one and reports the time to read and search it, so a change of
 * the format or of the matching that makes it slow shows here first.
 */
class NameIndexLoadTest {
    @Test
    fun anIndexOfTheWholeDatabaseLoadsAndAnswersQuickly() = runBlocking {
        val text = nameIndex()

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
            "Name index: ${text.length} characters, ${index.entries.size} names; parse and fold cold $coldParseTime, " +
                "warm $warmParseTime; first query $firstQueryTime, next query $nextQueryTime",
        )
        assertEquals(NAMES, index.entries.size)
        assertEquals(DefaultPlaceSearch.MAX_LAUNCH_SITE_RESULTS, first.results.size)
        assertTrue(coldParseTime.inWholeMilliseconds < BUDGET_MILLIS, "parse took $coldParseTime")
        assertTrue(firstQueryTime.inWholeMilliseconds < BUDGET_MILLIS, "first query took $firstQueryTime")
    }

    private fun nameIndex() = buildString {
        append("#launch-site-names\t1\n#source\tParaglidingEarth\n#license\tCC BY-SA 4.0\n")
        repeat(NAMES) { number ->
            val name = "${WORDS[number % WORDS.size]} Übungshügel $number Süd-Ost"
            append("pge:$number\t${number % 170 - 85}.25\t${number % 350 - 175}.5\tch\t$name\n")
        }
    }

    private companion object {
        const val NAMES = 12_000
        val WORDS = listOf("Monte", "Col de la", "Gamskogl", "Pic", "Startplatz", "Mont", "Cerro")

        // Generous for a shared CI runner; a local run takes a fraction of it.
        const val BUDGET_MILLIS = 3_000L
    }
}
