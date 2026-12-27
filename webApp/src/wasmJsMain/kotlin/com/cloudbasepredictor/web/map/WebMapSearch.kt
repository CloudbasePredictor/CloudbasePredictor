@file:OptIn(kotlin.js.ExperimentalWasmJsInterop::class)

package com.cloudbasepredictor.web.map

import com.cloudbasepredictor.ui.places.MapSearchTestTags
import com.cloudbasepredictor.ui.places.PlaceSheetRow
import kotlinx.browser.document
import kotlinx.browser.window
import org.w3c.dom.HTMLDivElement
import org.w3c.dom.HTMLElement
import org.w3c.dom.HTMLInputElement
import org.w3c.dom.Node
import org.w3c.dom.events.Event

/**
 * The search of the map as HTML, like the chips: the field at the top of the map and, while it is open, the
 * results under it down to the bottom edge. The field is a combobox whose list the arrow keys walk; Enter takes
 * the row, the first one when none is chosen. Escape closes the results, then empties the field, as Back does
 * in the Android app. The results open on a click in the field, on typing or on ArrowDown, not on the focus alone,
 * and close with the back arrow, a press outside them or the focus leaving for another control. Keys that an
 * input method uses while it composes are its own. What it shows comes from [render]; what the user does goes
 * to [callbacks].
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
        input.blur()
    }.apply {
        innerHTML = svg(BACK_ICON_PATH)
        keepsFocusInField()
    }
    private val clear = domButton("", "cloudbase-map-search-clear") {
        callbacks.onClear()
        input.focus()
    }.apply {
        innerHTML = svg(CLOSE_ICON_PATH)
        setAttribute("data-testid", MapSearchTestTags.BAR_CLEAR)
        keepsFocusInField()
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
        closesWhenFocusLeaves()
    }

    /** The results, which cover the map under the bar while the search is open. */
    val panel: HTMLDivElement = (document.createElement("div") as HTMLDivElement).apply {
        className = "cloudbase-map-search-panel"
        setAttribute("data-testid", MapSearchTestTags.SEARCH)
        // No stop of Tab, which a browser makes of a box that scrolls: the arrow keys of the field walk the rows.
        tabIndex = -1
        style.display = "none"
        appendChild(notice)
        appendChild(list)
        appendChild(message)
        closesWhenFocusLeaves()
    }

    private var view: WebMapSearchView? = null
    private var shownRows: List<PlaceSheetRow> = emptyList()
    private var active = NONE
    private var coveredHost: HTMLElement? = null

    /** Tab is down and has not moved the focus yet. */
    private var isTabbing = false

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
        if (next.rows != shownRows) showRows(next.rows)
    }

    /** While the results are open, what they cover on [host] takes no focus and no clicks. */
    fun coverMap(host: HTMLElement, isOpen: Boolean) {
        if (coveredHost !== host) {
            coveredHost = host
            // A press on the map beside the results, which takes no clicks while they are open, closes them.
            host.addEventListener("pointerdown", { event ->
                val target = eventTarget(event)
                if (target != null && !isInSearch(target)) closeIfOpen()
            })
        }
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

    private fun closeIfOpen() {
        if (view?.isOpen == true) callbacks.onClose()
    }

    /**
     * The focus moving out of the search, by Tab or to another control, closes the results. A switch to another
     * window or browser tab takes the focus too, but keeps them.
     */
    private fun HTMLElement.closesWhenFocusLeaves() {
        addEventListener("keydown", { event -> isTabbing = isTabKey(event) })
        addEventListener("keyup", { isTabbing = false })
        addEventListener("focusout", { event ->
            val next = relatedTarget(event)
            val isByTab = isTabbing
            isTabbing = false
            when {
                next != null -> if (!isInSearch(next)) closeIfOpen()
                // Past the last control of the page the focus goes to the browser itself, and the page loses it as
                // in a switch to another window: only the key tells the two apart.
                isByTab -> closeIfOpen()
                // The focus went to no element, such as by a press on the page: closed once it has settled, while
                // the page still has the focus.
                else -> window.setTimeout({
                    if (document.hasFocus() && !isInSearch(document.activeElement)) closeIfOpen()
                    null
                }, 0)
            }
        })
    }

    private fun isInSearch(node: Node?): Boolean = bar.contains(node) || panel.contains(node)

    private fun showRows(rows: List<PlaceSheetRow>) {
        val isSamePlaces = rows.map { it.key } == shownRows.map { it.key }
        // The row the arrows chose stays chosen when more results arrive, such as the towns.
        val activeKey = shownRows.getOrNull(active)?.key
        shownRows = rows
        if (isSamePlaces) {
            // New texts of the same places, such as the distances while the map moves: the rows stay, so that a
            // click that has begun on one still ends on it.
            rows.forEachIndexed { index, row ->
                val element = document.getElementById(optionId(index))
                element?.querySelector(".cloudbase-map-search-row-title")?.textContent = row.title
                element?.querySelector(".cloudbase-map-search-row-detail")?.textContent = row.detail
            }
            return
        }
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
                addEventListener("click", { shownRows.getOrNull(index)?.let(callbacks.onPick) })
            }.also(list::appendChild)
        }
        setActive(rows.indexOfFirst { it.key == activeKey })
    }

    private fun onKeyDown(event: Event) {
        val current = view ?: return
        // Enter, the arrows and Escape belong to an input method while it composes, such as for Chinese.
        if (isComposing(event)) return
        when (eventKey(event)) {
            "ArrowDown" -> {
                event.preventDefault()
                if (!current.isOpen) callbacks.onOpen()
                walk(forward = true)
            }
            "ArrowUp" -> {
                event.preventDefault()
                walk(forward = false)
            }
            "Enter" -> {
                event.preventDefault()
                shownRows.getOrNull(active.coerceAtLeast(0))?.takeIf { current.isOpen }?.let(callbacks.onPick)
            }
            "Escape" -> {
                // Marked as handled, so that nothing else on the page answers the same key.
                event.preventDefault()
                escape(current)
            }
        }
    }

    /** The next or the previous row, round from the last to the first. */
    private fun walk(forward: Boolean) {
        if (shownRows.isEmpty()) return
        setActive(
            when {
                forward -> if (active >= shownRows.lastIndex) 0 else active + 1
                else -> if (active <= 0) shownRows.lastIndex else active - 1
            },
        )
    }

    private fun escape(current: WebMapSearchView) {
        when {
            current.isOpen -> callbacks.onClose()
            current.text.isNotEmpty() -> callbacks.onClear()
            else -> input.blur()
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
}

private fun optionId(index: Int) = "$LIST_ID-$index"

/** A press on a button of the bar leaves the focus in the field, so the field does not lose and regain it. */
private fun HTMLElement.keepsFocusInField() {
    addEventListener("mousedown", { event -> event.preventDefault() })
}

private fun svg(path: String) =
    """<svg viewBox="0 0 24 24" width="22" height="22" aria-hidden="true"><path d="$path"/></svg>"""

private fun eventKey(event: JsAny): String = js("event.key")

private fun isComposing(event: JsAny): Boolean = js("event.isComposing === true || event.keyCode === 229")

/** Tab or Shift+Tab; with another modifier it is a shortcut of the browser or the system. */
private fun isTabKey(event: JsAny): Boolean =
    js("event.key === 'Tab' && !event.ctrlKey && !event.altKey && !event.metaKey")

private fun eventTarget(event: JsAny): Node? = js("event.target instanceof Node ? event.target : null")

private fun relatedTarget(event: JsAny): Node? =
    js("event.relatedTarget instanceof Node ? event.relatedTarget : null")

private fun scrollIntoViewNearest(element: HTMLElement): Unit = js("element.scrollIntoView({ block: 'nearest' })")

private const val COVERED_BY_RESULTS = ".cloudbase-map-canvas, .cloudbase-map-chips, .cloudbase-map-bottom, " +
    ".cloudbase-map-manual-form, .cloudbase-map-status"
private const val LIST_ID = "cloudbase-map-search-list"
private const val NONE = -1

private const val SEARCH_ICON_PATH =
    "M15.5 14h-.79l-.28-.27A6.47 6.47 0 0 0 16 9.5 6.5 6.5 0 1 0 9.5 16c1.61 0 3.09-.59 4.23-1.57l.27.28v.79l5 " +
        "4.99L20.49 19zm-6 0C7.01 14 5 11.99 5 9.5S7.01 5 9.5 5 14 7.01 14 9.5 11.99 14 9.5 14z"
private const val BACK_ICON_PATH = "M20 11H7.83l5.59-5.59L12 4l-8 8 8 8 1.41-1.41L7.83 13H20z"
