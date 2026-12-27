package com.cloudbasepredictor.web.map

import com.cloudbasepredictor.ui.panes.ForecastMapTimer
import com.cloudbasepredictor.web.i18n.englishForecastMapTimerStrings
import kotlinx.browser.document
import org.w3c.dom.HTMLDivElement
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class WebForecastMapTimerTest {
    private val host = document.createElement("div") as HTMLDivElement
    private var nowMs = 0L
    private val timer = WebForecastMapTimer({ nowMs }) { englishForecastMapTimerStrings }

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

        val waiting = ForecastMapTimer.Waiting(endMs = 4_500, totalMs = 5_000, firstSeconds = 5)
        timer.update(waiting)
        assertEquals("5", timer.element.textContent)
        nowMs = ALMOST_OVER_MS
        timer.update(waiting)
        assertEquals("waiting", state())
        assertEquals("1", timer.element.textContent)
        assertEquals("The forecast updates in 5 seconds", spoken())

        timer.update(ForecastMapTimer.Loading)
        assertEquals("loading", state())
        assertEquals("", timer.element.textContent)
        assertEquals("Loading forecast…", spoken())
    }

    @Test
    fun withoutATimerTheDiscGoes() {
        timer.update(ForecastMapTimer.Loading)
        timer.update(null)

        assertNull(state())
        assertEquals("", spoken())
    }

    private fun state() = timer.element.getAttribute("data-state")

    private fun spoken() = host.querySelector("[role=status]")?.textContent

    private companion object {
        const val ALMOST_OVER_MS = 4_400L
    }
}
