@file:Suppress("TooManyFunctions")

package com.cloudbasepredictor.web.map

import com.cloudbasepredictor.ui.places.FACT_SEPARATOR
import com.cloudbasepredictor.ui.places.LaunchSiteCardContent
import com.cloudbasepredictor.ui.places.LaunchSiteCardSection
import com.cloudbasepredictor.ui.places.LaunchSiteCardText
import com.cloudbasepredictor.ui.places.LaunchSiteCardTexts
import com.cloudbasepredictor.ui.places.LaunchSiteCreditLine
import com.cloudbasepredictor.ui.places.LaunchSiteCreditLink
import com.cloudbasepredictor.ui.places.LaunchSiteTranslationButton
import com.cloudbasepredictor.ui.places.WindRose
import com.cloudbasepredictor.ui.places.WindRoseSector
import kotlinx.browser.document
import org.w3c.dom.Element
import org.w3c.dom.HTMLElement
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Fills the body of the card of a launch site. All texts of the data go in as text nodes, never as HTML. The texts
 * scroll between the name and the credits, which stay in view where the map is high enough (styles.css). [buttons]
 * stand over all texts of the open card; under the closed one they stay in view with the credits.
 */
internal fun HTMLElement.showLaunchSiteDetails(content: LaunchSiteCardContent, isOpen: Boolean, buttons: HTMLElement) {
    textContent = ""
    listOfNotNull(content.originalName).plus(if (isOpen) content.otherNames else emptyList())
        .forEach { appendText("div", "cloudbase-launch-small", it) }
    appendChild(factsRow(content))
    if (!isOpen) {
        content.warning?.let { warning ->
            appendElement("div", "cloudbase-launch-warning") {
                appendText("span", "", WARNING_SIGN).apply {
                    setAttribute("role", "img")
                    setAttribute("aria-label", content.sections.first { it.isWarning }.title)
                }
                appendElement("div", "") { appendClosedText("cloudbase-launch-clamp", warning) }
            }
        }
        content.summary?.let { appendClosedText("cloudbase-launch-small cloudbase-launch-clamp", it) }
    }
    if (isOpen) {
        appendChild(buttons)
        appendElement("div", "cloudbase-launch-sections") {
            content.sections.forEach { appendChild(sectionElement(it)) }
        }
    }
}

/** [onToggle] opens and closes the card, [onTranslate] switches between the originals and their translations. */
internal fun launchSiteButtons(
    content: LaunchSiteCardContent,
    texts: LaunchSiteCardTexts,
    isOpen: Boolean,
    onToggle: () -> Unit,
    onTranslate: (LaunchSiteTranslationButton) -> Unit,
): HTMLElement = element("div", "") {
    if (!content.canOpen) return@element
    val more = domButton(if (isOpen) texts.less else texts.more, "cloudbase-launch-more") { onToggle() }
    more.setAttribute("aria-expanded", isOpen.toString())
    appendChild(more)
    content.translation?.takeIf { isOpen || it.isOnClosedCard }?.let { translation ->
        appendChild(domButton(translation.label, TRANSLATION_BUTTON_CLASS) { onTranslate(translation) })
    }
}

/** A line for each source, whose name leads to the page of the launch there. */
internal fun HTMLElement.showLaunchSiteCredits(credits: List<LaunchSiteCreditLine>) {
    textContent = ""
    credits.forEach { credit ->
        appendElement("span", "cloudbase-launch-credit") {
            append(credit.before)
            credit.links.forEachIndexed { index, link ->
                if (index > 0) append(", ")
                appendCreditLink(link)
            }
            append(credit.after)
            credit.change?.let {
                append(FACT_SEPARATOR)
                appendCreditLink(it)
            }
        }
    }
}

private fun HTMLElement.appendCreditLink(link: LaunchSiteCreditLink) {
    val url = link.url
    if (url == null) append(link.label) else appendChild(domLink(link.label, url))
}

private fun factsRow(content: LaunchSiteCardContent): HTMLElement = element("div", "cloudbase-launch-facts") {
    content.rose?.let { appendChild(roseElement(it)) }
    appendElement("div", "") {
        content.facts.forEach { appendText("div", "", it) }
        appendText("div", "cloudbase-launch-small", content.coordinates)
    }
}

private fun sectionElement(section: LaunchSiteCardSection): HTMLElement =
    element("section", if (section.isWarning) "cloudbase-launch-warning-section" else "") {
        appendElement("h4", "") {
            if (section.isWarning) appendText("span", "", "$WARNING_SIGN ").setAttribute("aria-hidden", "true")
            append(section.title)
        }
        section.texts.forEach { text ->
            val earlier = text.outdatedTranslation
            val parent = if (earlier == null) this else appendElement("div", "cloudbase-launch-outdated-pair") {}
            parent.appendText("div", "cloudbase-launch-origin", text.origin)
            parent.appendSourceText("p", "", text)
            if (earlier != null) {
                parent.appendElement("div", "cloudbase-launch-outdated") {
                    appendText("div", "cloudbase-launch-origin", earlier.label)
                    appendText("p", "", earlier.text).lang = earlier.language
                }
            }
        }
    }

private fun roseElement(rose: WindRose): HTMLElement = element("div", "cloudbase-launch-rose") {
    setAttribute("role", "img")
    setAttribute("aria-label", rose.description)
    val svg = svgElement("svg", "viewBox" to "0 0 $ROSE_SIZE $ROSE_SIZE", "aria-hidden" to "true")
    svg.appendChild(svgElement("circle", "cx" to "$ROSE_RADIUS", "cy" to "$ROSE_RADIUS", "r" to "${ROSE_RADIUS - 1}"))
    rose.sectors.forEach { sector ->
        svg.appendChild(svgElement("path", "class" to sector.rating.name.lowercase(), "d" to sectorPath(sector)))
    }
    appendText("span", "", "N").setAttribute("aria-hidden", "true")
    appendChild(svg)
}

private fun sectorPath(sector: WindRoseSector): String {
    val reach = (ROSE_RADIUS - 1) * sector.rating.reach
    fun point(degrees: Float): String {
        val radians = degrees * PI / HALF_TURN
        return listOf(cos(radians), sin(radians))
            .joinToString(" ") { ((ROSE_RADIUS + reach * it) * HUNDREDTHS).roundToInt().div(HUNDREDTHS).toString() }
    }
    val end = sector.startDegrees + WindRoseSector.SWEEP_DEGREES
    return "M$ROSE_RADIUS ${ROSE_RADIUS}L${point(sector.startDegrees)}A$reach $reach 0 0 1 ${point(end)}Z"
}

private fun svgElement(name: String, vararg attributes: Pair<String, String>): Element =
    document.createElementNS("http://www.w3.org/2000/svg", name).apply {
        attributes.forEach { (key, value) -> setAttribute(key, value) }
    }

private fun element(tag: String, cssClass: String, fill: HTMLElement.() -> Unit): HTMLElement =
    (document.createElement(tag) as HTMLElement).apply {
        className = cssClass
        fill()
    }

private fun HTMLElement.appendElement(tag: String, cssClass: String, fill: HTMLElement.() -> Unit): HTMLElement =
    element(tag, cssClass, fill).also { appendChild(it) }

private fun HTMLElement.appendText(tag: String, cssClass: String, text: String): HTMLElement =
    appendElement(tag, cssClass) { textContent = text }

private fun HTMLElement.append(text: String) {
    appendChild(document.createTextNode(text))
}

/** A text of the data, in its language for screen readers. */
private fun HTMLElement.appendSourceText(tag: String, cssClass: String, text: LaunchSiteCardText) {
    val element = appendText(tag, cssClass, text.text)
    text.language?.let { element.setAttribute("lang", it) }
}

/** The start of a text on the closed card, under the mark of a translation, so that a low card never cuts the mark. */
private fun HTMLElement.appendClosedText(cssClass: String, text: LaunchSiteCardText) {
    text.translationMark?.let { appendText("div", "cloudbase-launch-origin", it) }
    appendSourceText("div", cssClass, text)
}

internal const val TRANSLATION_BUTTON_CLASS = "cloudbase-launch-translation"
private const val WARNING_SIGN = "⚠"
private const val ROSE_RADIUS = 22
private const val ROSE_SIZE = ROSE_RADIUS * 2
private const val HALF_TURN = 180
private const val HUNDREDTHS = 100.0
