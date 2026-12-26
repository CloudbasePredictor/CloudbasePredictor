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
 * Reads the name index the APK ships and reports its size, the time to read and search it and the heap it keeps
 * on the JVM, so a change of the format or of the matching that makes it slow or large shows here first.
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
            search.results(flowOf(PlaceSearchQuery("monte", SearchOrigin(46.0, 8.0)))).last()
        }
        val (_, nextQueryTime) = measureTimedValue {
            search.results(flowOf(PlaceSearchQuery("col de", SearchOrigin(46.0, 8.0)))).last()
        }

        println(
            "Name index: ${file.length()} bytes, ${index.size} names; parse and fold cold $coldParseTime, " +
                "warm $warmParseTime; first query $firstQueryTime, next query $nextQueryTime",
        )
        assertEquals("ParaglidingEarth", index.attribution.name)
        assertEquals("CC BY-SA 3.0", index.attribution.license)
        assertTrue(index.size > MINIMUM_NAMES, "${index.size} names")
        assertEquals(DefaultPlaceSearch.MAX_LAUNCH_SITE_RESULTS, first.results.size)
        assertTrue(coldParseTime.inWholeMilliseconds < BUDGET_MILLIS, "parse took $coldParseTime")
        assertTrue(firstQueryTime.inWholeMilliseconds < BUDGET_MILLIS, "first query took $firstQueryTime")
    }

    @Test
    fun theLoadedIndexKeepsAboutOneMegabyte() = runBlocking {
        val text = File(BUNDLED_INDEX_PATH).readText()
        // A first parse loads the classes, so the measured difference is the index alone.
        LaunchSiteNameIndex.parse(text)
        // Several copies held at once average out the noise of one heap reading.
        val before = usedHeapAfterGc()
        val copies = List(COPIES) { LaunchSiteNameIndex.parse(text) }
        val after = usedHeapAfterGc()
        val retained = (after - before) / COPIES

        println("Name index heap on the JVM: about ${retained / KIBIBYTE} KiB for ${copies.first().size} names")
        assertTrue(copies.all { it.size > MINIMUM_NAMES })
        assertTrue(retained < HEAP_BUDGET_BYTES, "retained $retained bytes")
    }

    private fun usedHeapAfterGc(): Long {
        val runtime = Runtime.getRuntime()
        repeat(GC_ROUNDS) {
            System.gc()
            Thread.sleep(GC_PAUSE_MILLIS)
        }
        return runtime.totalMemory() - runtime.freeMemory()
    }

    private companion object {
        const val BUNDLED_INDEX_PATH = "../app/src/main/assets/launch-sites/names.tsv"
        const val MINIMUM_NAMES = 10_000
        // Generous for a shared CI runner; a local run takes a fraction of it.
        const val BUDGET_MILLIS = 3_000L
        const val HEAP_BUDGET_BYTES = 2_000_000L
        const val KIBIBYTE = 1024
        const val GC_ROUNDS = 4
        const val COPIES = 10
        const val GC_PAUSE_MILLIS = 50L
    }
}
