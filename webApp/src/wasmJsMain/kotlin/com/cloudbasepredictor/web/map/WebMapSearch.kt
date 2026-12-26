@file:OptIn(kotlin.js.ExperimentalWasmJsInterop::class)

package com.cloudbasepredictor.web.map

import com.cloudbasepredictor.ui.places.MapSearchTestTags
import com.cloudbasepredictor.ui.places.PlaceSheetRow
import kotlinx.browser.document
import org.w3c.dom.HTMLDivElement
import org.w3c.dom.HTMLElement
import org.w3c.dom.HTMLInputElement
import org.w3c.dom.events.Event

/**
 * The search of the map as HTML, like the chips: the field at the top of the map and, while it is open, the
 * results under it down to the bottom edge. The field is a combobox whose list the arrow keys walk; Enter takes
 * the row, the first one when none is chosen. Escape closes the results, then empties the field, as Back does
 * in the Android app. What it shows comes from [render]; what the user does goes to [callbacks].
 */
internal class WebMapSearch(private val callbacks: WebMapSearchCallbacks) {
    private val input = (document.createElement("input") as HTMLInputElement).apply {
        type = "text"
        className = "cloudbase-map-search-input"
        setAttribute("role", "combobox")
        setAttribute("aria-autocomplete", "list")
        setAttribute("aria-expanded", "false")
        setAttribute("aria-controls", LIST_ID)
        setAttribute("autocomplete", "off")
        setAttribute("spellcheck", "false")
        setAttribute("enterkeyhint", "search")
        setAttribute("data-testid", MapSearchTestTags.FIELD)
        addEventListener("input", { callbacks.onTextChanged(value) })
        addEventListener("focus", { callbacks.onOpen() })
        addEventListener("click", { callbacks.onOpen() })
        addEventListener("keydown", ::onKeyDown)
    }
    private val icon = (document.createElement("span") as HTMLElement).apply {
        className = "cloudbase-map-search-icon"
        setAttribute("aria-hidden", "true")
        innerHTML = svg(SEARCH_ICON_PATH)
    }
    private val back = domButton("", "cloudbase-map-search-back") {
        callbacks.onClose()
        input.focus()
    }.apply { innerHTML = svg(BACK_ICON_PATH) }
    private val clear = domButton("", "cloudbase-map-search-clear") {
        callbacks.onClear()
        input.focus()
    }.apply {
        innerHTML = svg(CLOSE_ICON_PATH)
        setAttribute("data-testid", MapSearchTestTags.BAR_CLEAR)
    }
    private val notice = (document.createElement("div") as HTMLDivElement).apply {
        className = "cloudbase-map-search-notice"
        setAttribute("role", "status")
        setAttribute("data-testid", MapSearchTestTags.TOWNS_NOTICE)
    }
    private val list = (document.createElement("div") as HTMLDivElement).apply {
        id = LIST_ID
        className = "cloudbase-map-search-list"
        setAttribute("role", "listbox")
    }
    private val message = (document.createElement("div") as HTMLDivElement).apply {
        className = "cloudbase-map-search-message"
        setAttribute("role", "status")
    }

    /** The bar with the field, for the top of the map. */
    val bar: HTMLDivElement = (document.createElement("div") as HTMLDivElement).apply {
        className = "cloudbase-map-search"
        setAttribute("role", "search")
        setAttribute("data-testid", MapSearchTestTags.BAR)
        appendChild(icon)
        appendChild(back)
        appendChild(input)
        appendChild(clear)
    }

    /** The results, which cover the map under the bar while the search is open. */
    val panel: HTMLDivElement = (document.createElement("div") as HTMLDivElement).apply {
        className = "cloudbase-map-search-panel"
        setAttribute("data-testid", MapSearchTestTags.SEARCH)
        style.display = "none"
        appendChild(notice)
        appendChild(list)
        appendChild(message)
    }

    private var view: WebMapSearchView? = null
    private var shownRows: List<PlaceSheetRow> = emptyList()
    private var active = NONE

    fun render(next: WebMapSearchView) {
        val previous = view
        view = next
        if (previous?.strings != next.strings) applyStrings(next)
        if (input.value != next.text) input.value = next.text
        input.setAttribute("aria-expanded", next.isOpen.toString())
        bar.classList.toggle("cloudbase-map-search-open", next.isOpen)
        clear.style.display = if (next.text.isEmpty()) "none" else ""
        panel.style.display = if (next.isOpen) "" else "none"
        notice.textContent = next.notice.orEmpty()
        notice.style.display = if (next.notice == null) "none" else ""
        message.textContent = next.message.orEmpty()
        message.style.display = if (next.message == null) "none" else ""
        if (next.rows.map { it.key to it.detail } != shownRows.map { it.key to it.detail }) showRows(next.rows)
    }

    /** While the results are open, what they cover on [host] takes no focus and no clicks. */
    fun coverMap(host: HTMLElement, isOpen: Boolean) {
        val covered = host.querySelectorAll(COVERED_BY_RESULTS)
        for (index in 0 until covered.length) {
            val element = covered.item(index) as? HTMLElement ?: continue
            if (isOpen) element.setAttribute("inert", "") else element.removeAttribute("inert")
        }
    }

    private fun applyStrings(view: WebMapSearchView) {
        input.placeholder = view.strings.placeholder
        input.setAttribute("aria-label", view.strings.placeholder)
        list.setAttribute("aria-label", view.strings.placeholder)
        back.setAttribute("aria-label", view.strings.close)
        back.title = view.strings.close
        clear.setAttribute("aria-label", view.strings.clear)
        clear.title = view.strings.clear
    }

    private fun showRows(rows: List<PlaceSheetRow>) {
        shownRows = rows
        list.innerHTML = ""
        rows.forEachIndexed { index, row ->
            (document.createElement("div") as HTMLDivElement).apply {
                id = optionId(index)
                className = "cloudbase-map-search-row"
                setAttribute("role", "option")
                setAttribute("aria-selected", "false")
                appendChild(document.createElement("span").apply {
                    className = "cloudbase-map-search-row-title"
                    textContent = row.title
                })
                appendChild(document.createElement("span").apply {
                    className = "cloudbase-map-search-row-detail"
                    textContent = row.detail
                })
                // Keeps the focus in the field, which a press would take before the click.
                addEventListener("mousedown", { event -> event.preventDefault() })
                addEventListener("click", { callbacks.onPick(row) })
            }.also(list::appendChild)
        }
        setActive(NONE)
    }

    private fun onKeyDown(event: Event) {
        val current = view ?: return
        when (eventKey(event)) {
            "ArrowDown" -> {
                event.preventDefault()
                if (!current.isOpen) callbacks.onOpen()
                if (shownRows.isNotEmpty()) setActive(if (active >= shownRows.lastIndex) 0 else active + 1)
            }
            "ArrowUp" -> {
                event.preventDefault()
                if (shownRows.isNotEmpty()) setActive(if (active <= 0) shownRows.lastIndex else active - 1)
            }
            "Enter" -> {
                event.preventDefault()
                shownRows.getOrNull(active.coerceAtLeast(0))?.takeIf { current.isOpen }?.let(callbacks.onPick)
            }
            "Escape" -> {
                // Marked as handled, so that nothing else on the page answers the same key.
                event.preventDefault()
                when {
                    current.isOpen -> callbacks.onClose()
                    current.text.isNotEmpty() -> callbacks.onClear()
                    else -> input.blur()
                }
            }
        }
    }

    private fun setActive(index: Int) {
        list.children.let { rows ->
            for (i in 0 until rows.length) rows.item(i)?.setAttribute("aria-selected", (i == index).toString())
        }
        active = index
        if (index == NONE) {
            input.removeAttribute("aria-activedescendant")
        } else {
            input.setAttribute("aria-activedescendant", optionId(index))
            scrollIntoViewNearest(list.children.item(index) as HTMLElement)
        }
    }

    private fun optionId(index: Int) = "$LIST_ID-$index"
}

private fun svg(path: String) =
    """<svg viewBox="0 0 24 24" width="22" height="22" aria-hidden="true"><path d="$path"/></svg>"""

private fun eventKey(event: JsAny): String = js("event.key")

private fun scrollIntoViewNearest(element: HTMLElement): Unit = js("element.scrollIntoView({ block: 'nearest' })")

private const val COVERED_BY_RESULTS = ".cloudbase-map-canvas, .cloudbase-map-chips, .cloudbase-map-bottom, " +
    ".cloudbase-map-manual-form, .cloudbase-map-status"
private const val LIST_ID = "cloudbase-map-search-list"
private const val NONE = -1

private const val SEARCH_ICON_PATH =
    "M15.5 14h-.79l-.28-.27A6.47 6.47 0 0 0 16 9.5 6.5 6.5 0 1 0 9.5 16c1.61 0 3.09-.59 4.23-1.57l.27.28v.79l5 " +
        "4.99L20.49 19zm-6 0C7.01 14 5 11.99 5 9.5S7.01 5 9.5 5 14 7.01 14 9.5 11.99 14 9.5 14z"
private const val BACK_ICON_PATH = "M20 11H7.83l5.59-5.59L12 4l-8 8 8 8 1.41-1.41L7.83 13H20z"
