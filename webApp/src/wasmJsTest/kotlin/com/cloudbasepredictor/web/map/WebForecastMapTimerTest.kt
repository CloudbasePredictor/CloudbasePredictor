package com.cloudbasepredictor.web.map

import com.cloudbasepredictor.ui.panes.ForecastMapWait
import com.cloudbasepredictor.web.i18n.englishForecastMapTimerStrings
import kotlinx.browser.document
import org.w3c.dom.HTMLDivElement
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class WebForecastMapTimerTest {
    private val host = document.createElement("div") as HTMLDivElement
    private val timer = WebForecastMapTimer { englishForecastMapTimerStrings }

    init {
        document.body?.appendChild(host)
        timer.addTo(host)
    }

    @AfterTest
    fun removeTheTimer() {
        timer.release()
        assertEquals(0, host.childElementCount)
        host.remove()
    }

    @Test
    fun theWaitAndThenItsLoadAreShownAndSpoken() {
        assertNull(state())
        assertEquals("", spoken())

        timer.update(ForecastMapWait(leftMs = 4_500, totalMs = 5_000), isLoading = false)
        timer.update(ForecastMapWait(leftMs = 100, totalMs = 5_000), isLoading = false)
        assertEquals("waiting", state())
        assertEquals("1", timer.element.textContent)
        assertEquals("The forecast updates in 5 seconds", spoken())

        timer.update(wait = null, isLoading = true)
        assertEquals("loading", state())
        assertEquals("", timer.element.textContent)
        assertEquals("Loading forecast…", spoken())
    }

    @Test
    fun aLoadWithoutAWaitShowsNothing() {
        timer.update(wait = null, isLoading = true)

        assertNull(state())
        assertEquals("", spoken())
    }

    private fun state() = timer.element.getAttribute("data-state")

    private fun spoken() = host.querySelector("[role=status]")?.textContent
}
