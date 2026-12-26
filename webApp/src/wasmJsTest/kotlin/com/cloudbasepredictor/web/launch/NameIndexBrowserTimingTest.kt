@file:OptIn(kotlin.js.ExperimentalWasmJsInterop::class)

package com.cloudbasepredictor.web.launch

import com.cloudbasepredictor.data.launch.LaunchSiteNameIndex
import com.cloudbasepredictor.data.search.DefaultPlaceSearch
import com.cloudbasepredictor.data.search.SearchOrigin
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.last
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import kotlin.test.Test
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.seconds

/**
 * The name index on the browser's only thread, in real time, measured from JavaScript: a `setTimeout` chain
 * that must get a turn at the parse's pauses, and a `PerformanceObserver` for `longtask` entries (tasks of
 * 50 ms or more, in which the page could neither draw nor take input).
 */
class NameIndexBrowserTimingTest {
    @Test
    fun theParseLeavesTheBrowserItsTurnsAndAQueryIsQuick() = runTest(timeout = 60.seconds) {
        val text = syntheticIndex()
        withContext(Dispatchers.Default) {
            // A task of its own for the probe, apart from the one that built the text.
            delay(PROBE_SETTLE_MILLIS)
            startBrowserProbe()
            delay(PROBE_SETTLE_MILLIS)
            val ticksBefore = probeTicks()
            val parseStart = performanceNow()
            val index = LaunchSiteNameIndex.parse(text)
            val parseMillis = performanceNow() - parseStart
            val parseTicks = probeTicks() - ticksBefore
            val search = DefaultPlaceSearch(
                favorites = { emptyList() },
                launchSiteNames = { index },
                towns = { _, _ -> emptyList() },
                townsEnabled = { false },
                dispatcher = Dispatchers.Default,
            )
            val queryMillis = QUERIES.map { query ->
                val start = performanceNow()
                search.results(flowOf(query)) { ORIGIN }.last()
                (performanceNow() - start).toInt()
            }
            delay(PROBE_SETTLE_MILLIS)
            stopBrowserProbe()
            val longTask = probeLongestLongTask()

            println(
                "Name index in the browser: ${text.length} chars, $SITE_COUNT names; parse ${parseMillis.toInt()} ms " +
                    "with $parseTicks timer turns; queries ${QUERIES.zip(queryMillis)} ms; " +
                    "longest long task ${longTask.toInt()} ms",
            )
            // At least one turn per two pauses: a coroutine yield instead of the timer gives one or two in all.
            val expectedTicks = SITE_COUNT / LaunchSiteNameIndex.ROWS_PER_PAUSE / 2
            assertTrue(parseTicks >= expectedTicks, "$parseTicks timer turns in the parse, expected $expectedTicks")
            assertTrue(probeObserverSupported(), "the test browser (Chrome) reports long tasks")
            assertTrue(longTask < LONG_TASK_BUDGET_MILLIS, "long task ${longTask.toInt()} ms")
        }
    }

    private companion object {
        // The size of the published index.
        const val SITE_COUNT = 11_500
        // A browser long task is 50 ms or more; the budget leaves room for a loaded test machine.
        const val LONG_TASK_BUDGET_MILLIS = 100.0
        const val PROBE_SETTLE_MILLIS = 50L
        val ORIGIN = SearchOrigin(latitude = 46.0, longitude = 8.0)
        val QUERIES = listOf("mo", "monte", "col de", "sant", "grappa mon")
        val WORDS = listOf(
            "Monte", "Col de", "Säntis", "Brauneck", "Pré", "Puy", "Cerro", "Mont", "Pic", "Šmarna",
            "Ölberg", "Grappa", "Forclaz", "Łysica", "Niederhorn", "Pointe", "Serra", "Tête", "Wasserkuppe", "Dôme",
        )

        /** An index shaped like the published one: about 40 bytes a row, some accents, two words a name. */
        fun syntheticIndex(): String = buildString {
            append("#launch-site-names\t1\n#source\tParaglidingEarth\n#license\tCC BY-SA 3.0\n")
            for (i in 0 until SITE_COUNT) {
                val name = "${WORDS[i % WORDS.size]} ${WORDS[(i * 7 + 3) % WORDS.size]} $i"
                val latitude = (i % 1_400) / 10.0 - 70.0
                val longitude = (i % 3_600) / 10.0 - 180.0
                append("$i\t$latitude\t$longitude\tch\t$name\n")
            }
        }
    }
}

private fun performanceNow(): Double = js("performance.now()")

/** Starts a `setTimeout` chain and, where supported, a `longtask` observer; results stay on `globalThis`. */
private fun startBrowserProbe(): Unit = js(
    """{
    const probe = { running: true, started: performance.now(), ticks: 0, longest: 0, observer: null };
    globalThis.__nameIndexProbe = probe;
    const tick = () => {
        if (!probe.running) return;
        probe.ticks++;
        setTimeout(tick, 0);
    };
    setTimeout(tick, 0);
    const record = (entries) => {
        for (const entry of entries) {
            if (entry.startTime >= probe.started) probe.longest = Math.max(probe.longest, entry.duration);
        }
    };
    if ((PerformanceObserver.supportedEntryTypes || []).includes('longtask')) {
        probe.observer = new PerformanceObserver((list) => record(list.getEntries()));
        probe.observer.observe({ type: 'longtask' });
        probe.record = record;
    }
}""",
)

private fun stopBrowserProbe(): Unit = js(
    """{
    const probe = globalThis.__nameIndexProbe;
    probe.running = false;
    if (probe.observer) {
        probe.record(probe.observer.takeRecords());
        probe.observer.disconnect();
    }
}""",
)

private fun probeTicks(): Int = js("globalThis.__nameIndexProbe.ticks")

private fun probeLongestLongTask(): Double = js("globalThis.__nameIndexProbe.longest")

private fun probeObserverSupported(): Boolean = js("globalThis.__nameIndexProbe.observer !== null")
