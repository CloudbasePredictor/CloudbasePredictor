package com.cloudbasepredictor.web.map

import com.cloudbasepredictor.data.units.AltitudeUnit
import com.cloudbasepredictor.model.LaunchSiteDisplay
import com.cloudbasepredictor.model.ParaglidingLaunchSite
import com.cloudbasepredictor.ui.places.NearMeCard
import com.cloudbasepredictor.ui.places.formatSiteAltitude
import com.cloudbasepredictor.web.i18n.WebStrings
import kotlinx.browser.document
import org.w3c.dom.HTMLButtonElement
import org.w3c.dom.HTMLDivElement

/**
 * The card at the bottom of the map: the selected place or launch site with "Show forecast", or the
 * "My location" card of Near me in its place.
 */
internal class WebMapSelectionCard(private val strings: WebStrings) {
    private var card: HTMLDivElement? = null
    private var label: HTMLDivElement? = null
    private var detail: HTMLDivElement? = null
    private var source: HTMLDivElement? = null
    private var confirm: HTMLButtonElement? = null

    fun build(parent: HTMLDivElement, onConfirm: () -> Unit, onClose: () -> Unit) {
        val label = div("cloudbase-map-selection-label")
        val detail = div("cloudbase-map-selection-detail").apply { style.display = "none" }
        val source = div("cloudbase-map-selection-source").apply { style.display = "none" }
        this.label = label
        this.detail = detail
        this.source = source
        val text = div("cloudbase-map-selection-text").apply {
            appendChild(label)
            appendChild(detail)
            appendChild(source)
        }
        val confirm = domButton(strings.showForecast, "cloudbase-map-confirm") { onConfirm() }
        this.confirm = confirm
        val close = domButton("×", "cloudbase-map-selection-close") { onClose() }.apply {
            title = strings.actionClose
            setAttribute("aria-label", strings.actionClose)
        }
        card = div("cloudbase-map-selection-card").apply {
            setAttribute("data-testid", "map-selection-card")
            appendChild(text)
            appendChild(confirm)
            appendChild(close)
        }.also(parent::appendChild)
    }

    fun showSelection(state: WebMapRenderState) {
        val selectedMarker = state.markers.firstOrNull { it.kind == WebMapMarkerKind.SELECTED }
        val launchSite = state.selectedLaunchSite
        val hasSelection = launchSite != null || selectedMarker != null && state.pane == null
        card?.apply {
            style.display = if (hasSelection) "flex" else "none"
            removeAttribute("data-near-me")
            classList.remove(WAITING_CLASS)
        }
        label?.textContent = launchSite?.name ?: selectedMarker?.title.orEmpty()
        detail?.removeAttribute("role")
        if (launchSite == null) clearLaunchDetail() else showLaunchDetail(launchSite, state.altitudeUnit)
        confirm?.apply {
            textContent = strings.showForecast
            disabled = selectedMarker == null
            // In a pane the tap itself has opened the forecast.
            style.display = if (state.pane == null) "" else "none"
        }
    }

    /** The "My location" card; [status] names its state for the checks of the page. */
    fun showNearMe(nearMe: NearMeCard, status: String?) {
        card?.apply {
            style.display = "flex"
            setAttribute("data-near-me", status.orEmpty())
            classList.toggle(WAITING_CLASS, nearMe.isWaiting)
        }
        label?.textContent = nearMe.title
        clearLaunchDetail()
        detail?.apply {
            textContent = nearMe.message
            style.display = "block"
            // A screen reader says what changed while the card waits.
            setAttribute("role", "status")
        }
        confirm?.apply {
            textContent = nearMe.actionLabel.orEmpty()
            disabled = false
            style.display = if (nearMe.action != null) "" else "none"
        }
    }

    fun release() {
        card = null
        label = null
        detail = null
        source = null
        confirm = null
    }

    private fun clearLaunchDetail() {
        detail?.apply {
            textContent = ""
            style.display = "none"
        }
        source?.apply {
            textContent = ""
            style.display = "none"
        }
    }

    private fun showLaunchDetail(site: ParaglidingLaunchSite, altitudeUnit: AltitudeUnit) {
        detail?.apply {
            textContent = launchDetailText(site, altitudeUnit)
            style.display = "block"
        }
        val source = source ?: return
        source.textContent = ""
        source.appendChild(document.createTextNode(strings.launchSiteDataPrefix))
        source.appendChild(domLink("ParaglidingEarth", site.link ?: PARAGLIDING_EARTH_HOME))
        source.appendChild(document.createTextNode(strings.launchSiteLicenseSuffix))
        source.style.display = "block"
    }

    private fun launchDetailText(site: ParaglidingLaunchSite, altitudeUnit: AltitudeUnit): String {
        return buildList {
            site.altitudeMeters?.let {
                add(strings.launchDetailAltitude.replace("%s", formatSiteAltitude(it, altitudeUnit)))
            }
            LaunchSiteDisplay.windDirectionsSummary(site)?.let { add(strings.launchDetailWind.replace("%s", it)) }
            LaunchSiteDisplay.activitiesSummary(site)?.let { add(strings.launchDetailActivities.replace("%s", it)) }
            site.landingName?.let { add(strings.launchDetailLanding.replace("%s", it)) }
            LaunchSiteDisplay.shortDescription(site)?.let { add(it) }
            add(formatCoordinates(site.toPlaceLocation()))
        }.joinToString(separator = "\n")
    }

    private fun div(className: String): HTMLDivElement =
        (document.createElement("div") as HTMLDivElement).apply { this.className = className }
}

/** Styles.css turns the card of a wait busy. */
private const val WAITING_CLASS = "cloudbase-map-selection-waiting"
