package com.cloudbasepredictor.web.map

import com.cloudbasepredictor.model.understoodCoordinatesText
import kotlinx.browser.document
import org.w3c.dom.HTMLDivElement
import org.w3c.dom.HTMLInputElement

/** The line under [input] with the point read from its text. The style keeps its height while it is empty. */
internal class WebUnderstoodCoordinates(private val input: HTMLInputElement) {
    val line = (document.createElement("div") as HTMLDivElement).apply {
        className = "cloudbase-map-manual-understood"
        // Read out when it changes.
        setAttribute("role", "status")
        setAttribute("data-testid", "manual-favorite-understood")
    }

    init {
        input.addEventListener("input", { update() })
    }

    fun update() {
        line.textContent = understoodCoordinatesText(input.value).orEmpty()
    }
}
