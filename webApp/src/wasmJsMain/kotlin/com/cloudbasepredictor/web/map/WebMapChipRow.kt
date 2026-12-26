package com.cloudbasepredictor.web.map

import org.w3c.dom.HTMLButtonElement
import org.w3c.dom.HTMLDivElement

/**
 * Shows as much of the chips in [row] as fits whole, so that none runs under the buttons at its end: all with
 * their icons, then the star alone for Favorites, then the other chips without their icons. Where even those do
 * not fit, as with a large font, the row scrolls and fades at its end until it is scrolled there.
 */
internal class WebMapChipRow(private val row: HTMLDivElement, private val launchSites: HTMLButtonElement) {
    private val observer = createResizeObserver { fit() }.also { it.observe(row) }

    init {
        row.addEventListener("scroll", { markEnd() })
    }

    /** The launch sites chip shows only while the map shows launch sites. */
    fun showLaunchSites(isShown: Boolean) {
        launchSites.style.display = if (isShown) "" else "none"
        fit()
    }

    private fun fit() {
        for (fit in CHIP_FITS) {
            row.setAttribute("data-fit", fit)
            if (row.scrollWidth <= row.clientWidth) break
        }
        markEnd()
    }

    fun release() {
        observer.disconnect()
    }

    private fun markEnd() {
        row.classList.toggle("cloudbase-map-chips-at-end", row.scrollLeft + row.clientWidth >= row.scrollWidth - 1)
    }
}

/** From the fullest to the plainest; styles.css shows each. */
private val CHIP_FITS = listOf("full", "star", "text", "scroll")
