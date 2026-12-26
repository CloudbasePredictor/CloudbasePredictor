package com.cloudbasepredictor.web.map

import com.cloudbasepredictor.ui.panes.ForecastMapTimer
import com.cloudbasepredictor.ui.panes.ForecastMapTimerFace
import com.cloudbasepredictor.ui.panes.ForecastMapTimerStrings
import com.cloudbasepredictor.ui.panes.ForecastMapWait
import kotlinx.browser.document
import kotlinx.browser.window
import org.w3c.dom.Element
import org.w3c.dom.HTMLDivElement
import org.w3c.dom.HTMLElement
import kotlin.math.roundToInt

/**
 * The timer of [ForecastMapTimer] as HTML, because the map covers what Compose draws; it looks like
 * [com.cloudbasepredictor.ui.panes.ForecastMapTimerDisc]. styles.css draws the spinner and the reduced motion.
 */
internal class WebForecastMapTimer(private val strings: () -> ForecastMapTimerStrings) {
    private val timer = ForecastMapTimer()
    private var frame: Int? = null

    /** The disc. It takes no touches and says nothing to the screen reader. */
    val element: HTMLDivElement = div("cloudbase-map-timer").apply {
        setAttribute("aria-hidden", "true")
        setAttribute("data-testid", "forecast-map-timer")
        innerHTML = TIMER_SVG
    }
    private val ring: Element = requireNotNull(element.querySelector(".cloudbase-map-timer-left"))
    private val number = div("cloudbase-map-timer-number").also(element::appendChild)

    /** What the screen reader says; always in the page, so that it hears also the first text. */
    private val announcement = div("cloudbase-visually-hidden").apply { setAttribute("role", "status") }

    fun addTo(host: HTMLElement) {
        host.appendChild(element)
        host.appendChild(announcement)
    }

    fun update(wait: ForecastMapWait?, isLoading: Boolean) {
        timer.update(wait, isLoading, now())
        frame?.let(window::cancelAnimationFrame)
        render()
    }

    fun release() {
        frame?.let(window::cancelAnimationFrame)
        frame = null
        element.remove()
        announcement.remove()
    }

    /** Asks for the next frame only while there is something to show. */
    private fun render() {
        val face = timer.faceAt(now())
        frame = if (face == null) null else window.requestAnimationFrame { render() }
        show(face)
    }

    private fun show(face: ForecastMapTimerFace?) {
        when (face) {
            is ForecastMapTimerFace.Waiting -> {
                val percent = face.ringPart(inSteps = isMotionReduced()) * PERCENT
                ring.setAttribute("stroke-dasharray", "$percent $PERCENT")
                number.changeText(face.seconds.toString())
                element.setAttribute(STATE, "waiting")
                announcement.changeText(strings().waiting(face.firstSeconds))
            }
            ForecastMapTimerFace.Loading -> {
                ring.setAttribute("stroke-dasharray", "$SPINNER_PERCENT $PERCENT")
                number.changeText("")
                element.setAttribute(STATE, "loading")
                announcement.changeText(strings().loading)
            }
            // The disc fades out as it was.
            null -> {
                element.removeAttribute(STATE)
                announcement.changeText("")
            }
        }
        if (face != null) standAboveCard()
    }

    /**
     * On the large map the disc stands on the credits or on the card of a place, both of which change their height,
     * and never over the chips at the top. The small map has neither: there styles.css places it.
     */
    private fun standAboveCard() {
        val host = element.parentElement?.takeIf { it.classList.contains("cloudbase-map-root") } ?: return
        val hostBox = host.getBoundingClientRect()
        val below = listOf(".cloudbase-map-selection-card", ".cloudbase-map-credits")
            .mapNotNull { host.querySelector(it)?.getBoundingClientRect() }
            .filter { it.height > 0 }
            .minOfOrNull { it.top } ?: hostBox.bottom
        val chipsBottom = host.querySelector(".cloudbase-map-chips")?.getBoundingClientRect()?.bottom ?: hostBox.top
        val top = maxOf(below - GAP_PX - element.offsetHeight, chipsBottom + GAP_PX)
        element.style.top = "${(top - hostBox.top).roundToInt()}px"
    }
}

/** An unchanged text is not written again: the screen reader would repeat it. */
private fun HTMLElement.changeText(text: String) {
    if (textContent != text) textContent = text
}

private fun div(cssClass: String): HTMLDivElement =
    (document.createElement("div") as HTMLDivElement).apply { className = cssClass }

private fun now(): Long = window.performance.now().toLong()

private fun isMotionReduced(): Boolean = window.matchMedia("(prefers-reduced-motion: reduce)").matches

private const val STATE = "data-state"
private const val PERCENT = 100f
private const val SPINNER_PERCENT = 25
private const val GAP_PX = 8.0

private const val TIMER_SVG =
    """<svg viewBox="0 0 36 36" width="36" height="36" fill="none" stroke-width="3" stroke-linecap="round">""" +
        """<circle class="cloudbase-map-timer-track" cx="18" cy="18" r="15.5"/>""" +
        """<circle class="cloudbase-map-timer-left" cx="18" cy="18" r="15.5" pathLength="100"/>""" +
        """<path class="cloudbase-map-timer-dots" d="M13 18h.01M18 18h.01M23 18h.01"/></svg>"""
