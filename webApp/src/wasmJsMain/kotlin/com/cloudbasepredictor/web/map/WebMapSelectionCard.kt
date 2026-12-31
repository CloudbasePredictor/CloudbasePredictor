package com.cloudbasepredictor.web.map

import com.cloudbasepredictor.model.LaunchTextLanguages
import com.cloudbasepredictor.model.LaunchTextCatalog
import com.cloudbasepredictor.model.ParaglidingLaunchSite
import com.cloudbasepredictor.ui.places.LaunchSiteCardContent
import com.cloudbasepredictor.ui.places.NearMeCard
import com.cloudbasepredictor.ui.places.launchSiteCardContent
import com.cloudbasepredictor.web.i18n.WebStrings
import kotlinx.browser.document
import org.w3c.dom.HTMLButtonElement
import org.w3c.dom.HTMLDivElement

/**
 * The card at the bottom of the map: the selected place or launch site with "Show forecast", or the
 * "My location" card of Near me in its place.
 */
internal class WebMapSelectionCard(
    private val strings: WebStrings,
    private val onLaunchTextsTranslated: (Set<LaunchTextLanguages>, Boolean) -> Unit,
) {
    private var card: HTMLDivElement? = null
    private var text: HTMLDivElement? = null
    private var label: HTMLDivElement? = null
    private var status: HTMLDivElement? = null
    private var detail: HTMLDivElement? = null
    private var source: HTMLDivElement? = null

    /** The credits, and over them the buttons of a closed card of a launch site. */
    private var footer: HTMLDivElement? = null
    private var confirm: HTMLButtonElement? = null

    /** The launch site on the card, and whether the card shows all its texts. */
    private var launchSite: LaunchSiteCardContent? = null
    private var launchSiteId: String? = null
    private var isOpen = false

    fun build(parent: HTMLDivElement, onConfirm: () -> Unit, onClose: () -> Unit) {
        val label = div("cloudbase-map-selection-label")
        val status = div("cloudbase-launch-status").apply { style.display = "none" }
        val detail = div("cloudbase-map-selection-detail").apply { style.display = "none" }
        val source = div("cloudbase-map-selection-source")
        val footer = div("cloudbase-map-selection-footer").apply { style.display = "none" }
        this.label = label
        this.status = status
        this.detail = detail
        this.source = source
        this.footer = footer
        val text = div("cloudbase-map-selection-text").apply {
            appendChild(label)
            appendChild(status)
            appendChild(detail)
            appendChild(footer)
        }
        this.text = text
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
        detail?.removeAttribute("role")
        if (launchSite == null) {
            label?.textContent = selectedMarker?.title.orEmpty()
            clearLaunchDetail()
        } else {
            showLaunchDetail(launchSite, state)
        }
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
        text = null
        label = null
        status = null
        detail = null
        source = null
        footer = null
        confirm = null
    }

    private fun clearLaunchDetail() {
        launchSite = null
        launchSiteId = null
        isOpen = false
        card?.classList?.remove(LAUNCH_CLASS, OPEN_CLASS)
        status?.style?.display = "none"
        detail?.apply {
            textContent = ""
            style.display = "none"
        }
        footer?.style?.display = "none"
    }

    private fun showLaunchDetail(site: ParaglidingLaunchSite, state: WebMapRenderState) {
        val content = launchSiteCardContent(
            site = site,
            favoriteName = state.launchFavoriteName,
            altitudeUnit = state.altitudeUnit,
            rowTexts = strings.placeSheets.sheet.rows,
            texts = strings.launchSiteCard,
            translated = state.translatedLaunchTexts,
            catalog = state.translationCatalog ?: LaunchTextCatalog(strings.launchSiteCard.languageTag),
        )
        // The map renders often; a card that says the same keeps its place in the text.
        if (content == launchSite) return
        // The button for the translations is a new one after its press, and its place in the texts stays.
        val scrollTop = text?.scrollTop?.takeIf { site.id == launchSiteId } ?: 0.0
        val hasFocus = document.activeElement?.classList?.contains(TRANSLATION_BUTTON_CLASS) == true
        if (site.id != launchSiteId) isOpen = false
        launchSiteId = site.id
        launchSite = content
        renderLaunchSite(content)
        text?.scrollTop = scrollTop
        if (hasFocus) focusButton(TRANSLATION_BUTTON_CLASS)
    }

    private fun renderLaunchSite(content: LaunchSiteCardContent) {
        card?.classList?.apply {
            add(LAUNCH_CLASS)
            toggle(OPEN_CLASS, isOpen)
        }
        label?.textContent = content.title
        status?.apply {
            textContent = content.status?.text.orEmpty()
            classList.toggle("closed", content.status?.isClosed == true)
            style.display = if (content.status != null) "block" else "none"
        }
        val buttons = launchSiteButtons(
            content = content,
            texts = strings.launchSiteCard,
            isOpen = isOpen,
            onToggle = ::toggleLaunchSite,
            onTranslate = { onLaunchTextsTranslated(it.languages, it.showsTranslation) },
        )
        detail?.apply {
            showLaunchSiteDetails(content, isOpen, buttons)
            style.display = "block"
        }
        source?.showLaunchSiteCredits(content.credits)
        footer?.apply {
            textContent = ""
            if (!isOpen) appendChild(buttons)
            source?.let(::appendChild)
            style.display = "block"
        }
        text?.scrollTop = 0.0
    }

    private fun toggleLaunchSite() {
        val content = launchSite ?: return
        isOpen = !isOpen
        renderLaunchSite(content)
        // The button is a new one.
        focusButton("cloudbase-launch-more")
    }

    private fun focusButton(className: String) {
        (text?.querySelector(".$className") as? HTMLButtonElement)?.focus()
    }

    private fun div(className: String): HTMLDivElement =
        (document.createElement("div") as HTMLDivElement).apply { this.className = className }
}

/** Styles.css turns the card of a wait busy. */
private const val WAITING_CLASS = "cloudbase-map-selection-waiting"

/** The card of a launch site, and the same with all texts. */
private const val LAUNCH_CLASS = "cloudbase-launch-card"
private const val OPEN_CLASS = "cloudbase-launch-open"
