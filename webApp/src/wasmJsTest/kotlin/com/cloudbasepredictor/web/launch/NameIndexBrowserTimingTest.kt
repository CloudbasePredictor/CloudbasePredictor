@file:OptIn(kotlin.js.ExperimentalWasmJsInterop::class)

package com.cloudbasepredictor.web.launch

import com.cloudbasepredictor.data.launch.LaunchSiteNameIndex
import com.cloudbasepredictor.data.search.DefaultPlaceSearch
import com.cloudbasepredictor.data.search.PlaceSearchQuery
import com.cloudbasepredictor.data.search.SearchOrigin
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.last
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.seconds

/**
 * The name index on the browser's only thread, in real time. The probe lives in JavaScript, outside the coroutine
 * queue: a `PerformanceObserver` for `longtask` entries (tasks of 50 ms or more, in which the page could neither
 * draw nor take input), and a `setTimeout` chain whose longest gap bounds the time without a timer turn.
 */
class NameIndexBrowserTimingTest {
    @Test
    fun loadingAndSearchingTheIndexLeavesTheBrowserFrequentTurns() = runTest(timeout = TEST_TIMEOUT) {
        val text = syntheticIndex(SITE_COUNT)
        val timings = withContext(Dispatchers.Default) { measure(text) }

        println(
            "Name index in the browser: ${text.length} chars, $SITE_COUNT names; parse and fold " +
                "${timings.parseMillis} ms (${timings.parseTicks} timer turns), first query " +
                "${timings.firstQueryMillis} ms, next query " +
                "${timings.nextQueryMillis} ms, longest setTimeout gap ${timings.longestBlockMillis} ms, " +
                "longest long task ${timings.longestLongTaskMillis} ms " +
                "(${timings.longTasks} long tasks, observer ${if (timings.observerSupported) "on" else "unsupported"})",
        )
        assertEquals(DefaultPlaceSearch.MAX_LAUNCH_SITE_RESULTS, timings.firstResults)
        assertTrue(timings.timerTicks > MINIMUM_TICKS, "the probe ran ${timings.timerTicks} times")
        // Relative to the work, so a fast machine cannot hide one long task: with a timer every 8 ms slice the
        // probe gets a turn about every 12 ms of parse; a coroutine yield gives it one per 16 slices at best.
        val expectedParseTicks = timings.parseMillis / MILLIS_PER_EXPECTED_TICK
        assertTrue(
            timings.parseTicks >= expectedParseTicks,
            "${timings.parseTicks} timer turns during a parse of ${timings.parseMillis} ms, " +
                "expected $expectedParseTicks",
        )
        // The browser's own long-task entries measure single tasks; the timer gap can also span several short
        // tasks in a row, or a busy test machine, so it only has to show that the page is not starved.
        assertTrue(timings.observerSupported, "the test browser (Chrome) reports long tasks")
        assertTrue(timings.longestLongTaskMillis < BLOCK_BUDGET_MILLIS, "long task ${timings.longestLongTaskMillis} ms")
        assertTrue(timings.longestBlockMillis < GAP_BUDGET_MILLIS, "no timer turn for ${timings.longestBlockMillis} ms")
    }

    private suspend fun measure(text: String): Timings {
        // A task of its own for the probe: the task that built the text is not measured.
        delay(PROBE_START_MILLIS)
        startBrowserProbe()
        delay(PROBE_START_MILLIS)
        val ticksBeforeParse = probeTicks()
        val parseStart = now()
        val index = LaunchSiteNameIndex.parse(text)
        val parseMillis = now() - parseStart
        val parseTicks = probeTicks() - ticksBeforeParse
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
        // The probe measures the gap that ends with its next turn, so it needs one turn after the work.
        delay(PROBE_START_MILLIS)
        stopBrowserProbe()
        return Timings(
            parseMillis = parseMillis.toInt(),
            firstQueryMillis = firstQueryMillis.toInt(),
            nextQueryMillis = nextQueryMillis.toInt(),
            longestBlockMillis = probeLongestGap().toInt(),
            timerTicks = probeTicks(),
            parseTicks = parseTicks,
            longestLongTaskMillis = probeLongestLongTask().toInt(),
            longTasks = probeLongTasks(),
            observerSupported = probeObserverSupported(),
            firstResults = first.results.size,
        )
    }

    private class Timings(
        val parseMillis: Int,
        val firstQueryMillis: Int,
        val nextQueryMillis: Int,
        val longestBlockMillis: Int,
        val timerTicks: Int,
        val parseTicks: Int,
        val longestLongTaskMillis: Int,
        val longTasks: Int,
        val observerSupported: Boolean,
        val firstResults: Int,
    )

    private companion object {
        // The size of the published index: 11,500 sites.
        const val SITE_COUNT = 11_500
        // A frame is 16 ms and the browser calls a task of 50 ms or more a long task; the budget leaves room for a
        // loaded test machine.
        const val BLOCK_BUDGET_MILLIS = 100
        const val GAP_BUDGET_MILLIS = 300
        const val MINIMUM_TICKS = 10
        const val MILLIS_PER_EXPECTED_TICK = 25
        const val PROBE_START_MILLIS = 50L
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

/** Starts a `setTimeout` chain and, where supported, a `longtask` observer; results stay on `globalThis`. */
private fun startBrowserProbe(): Unit = js(
    """{
    const probe = { running: true, started: performance.now(), last: performance.now(), gap: 0, ticks: 0,
        longest: 0, longTasks: 0, observer: null, supported: false };
    globalThis.__nameIndexProbe = probe;
    const tick = () => {
        if (!probe.running) return;
        const now = performance.now();
        probe.gap = Math.max(probe.gap, now - probe.last);
        probe.last = now;
        probe.ticks++;
        setTimeout(tick, 0);
    };
    setTimeout(tick, 0);
    try {
        if ((PerformanceObserver.supportedEntryTypes || []).includes('longtask')) {
            probe.observer = new PerformanceObserver((list) => {
                for (const entry of list.getEntries()) {
                    if (entry.startTime < probe.started) continue;
                    probe.longest = Math.max(probe.longest, entry.duration);
                    probe.longTasks++;
                }
            });
            probe.observer.observe({ type: 'longtask' });
            probe.supported = true;
        }
    } catch (e) { probe.supported = false; }
}""",
)

private fun stopBrowserProbe(): Unit = js(
    """{
    const probe = globalThis.__nameIndexProbe;
    probe.running = false;
    if (probe.observer) {
        for (const entry of probe.observer.takeRecords()) {
            if (entry.startTime < probe.started) continue;
            probe.longest = Math.max(probe.longest, entry.duration);
            probe.longTasks++;
        }
        probe.observer.disconnect();
    }
}""",
)

private fun probeLongestGap(): Double = js("globalThis.__nameIndexProbe.gap")

private fun probeTicks(): Int = js("globalThis.__nameIndexProbe.ticks")

private fun probeLongestLongTask(): Double = js("globalThis.__nameIndexProbe.longest")

private fun probeLongTasks(): Int = js("globalThis.__nameIndexProbe.longTasks")

private fun probeObserverSupported(): Boolean = js("globalThis.__nameIndexProbe.supported")
