package com.cloudbasepredictor.ui.screens.forecast

import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusEventModifierNode
import androidx.compose.ui.focus.FocusRequesterModifierNode
import androidx.compose.ui.focus.FocusState
import androidx.compose.ui.focus.requestFocus
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.node.TraversableNode
import androidx.compose.ui.node.findNearestAncestor
import androidx.compose.ui.platform.InspectorInfo
import kotlinx.coroutines.launch
import kotlinx.coroutines.yield

/**
 * Keeps the keyboard focus on the controls inside, which [keepsFocus] marks, when the layout builds them
 * again in another place: a narrower window rearranges the header, and a turned phone moves the controls
 * into the column beside the chart. A control that leaves the layout while it has the focus hands it to
 * the control of the same key that takes its place. Compose itself drops the focus of a control that
 * leaves the layout, also of movable content that only moves.
 */
internal fun Modifier.keepsFocusOfControls(): Modifier = this then FocusKeeperElement

/**
 * Lets the control keep the keyboard focus when the layout builds it again elsewhere under the same [key],
 * inside [keepsFocusOfControls]. It goes before the clickable modifier of the control.
 */
internal fun Modifier.keepsFocus(key: Any): Modifier = this then KeepFocusElement(key)

/** Keys of the controls that stand once on the screen; a view is its mode, a day its date. */
internal enum class FocusKey { FAVORITE, PLACE_NAME, MODEL, HELP, REFRESH, MAP, CLOSE }

private object FocusKeeperElement : ModifierNodeElement<FocusKeeperNode>() {
    override fun create() = FocusKeeperNode()

    override fun update(node: FocusKeeperNode) = Unit

    override fun InspectorInfo.inspectableProperties() {
        name = "keepsFocusOfControls"
    }

    override fun hashCode() = 0

    override fun equals(other: Any?) = other === this
}

private class FocusKeeperNode : Modifier.Node(), TraversableNode {
    override val traverseKey: Any get() = FocusKeeperNode

    private val attached = mutableMapOf<Any, MutableList<KeepFocusNode>>()

    /** The key of a control that left the layout with the focus, until the end of this frame. */
    private var pending: Any? = null

    fun onAttach(key: Any, node: KeepFocusNode) {
        attached.getOrPut(key) { mutableListOf() }.add(node)
        if (pending == key) {
            pending = null
            node.restoreFocus()
        }
    }

    fun onDetach(key: Any, node: KeepFocusNode, hadFocus: Boolean) {
        attached[key]?.let { nodes ->
            nodes.remove(node)
            if (nodes.isEmpty()) attached.remove(key)
        }
        if (!hadFocus || !isAttached) return
        // The control in the new place may be there already; otherwise it comes in this frame.
        val successor = attached[key]?.lastOrNull()
        if (successor != null) {
            successor.restoreFocus()
        } else {
            pending = key
            coroutineScope.launch {
                yield()
                if (pending == key) pending = null
            }
        }
    }

    fun onFocused() {
        pending = null
    }

    override fun onDetach() {
        attached.clear()
        pending = null
    }

    companion object
}

private data class KeepFocusElement(val key: Any) : ModifierNodeElement<KeepFocusNode>() {
    override fun create() = KeepFocusNode(key)

    override fun update(node: KeepFocusNode) {
        node.key = key
    }

    override fun InspectorInfo.inspectableProperties() {
        name = "keepsFocus"
        properties["key"] = key
    }
}

private class KeepFocusNode(var key: Any) : Modifier.Node(), FocusEventModifierNode, FocusRequesterModifierNode {
    private var keeper: FocusKeeperNode? = null
    private var hasFocus = false

    // When the control leaves the layout, the focus target below this node drops the focus first, and only
    // then is this node detached: the focus it had a moment ago still counts.
    private var lostFocusThisFrame = false

    override fun onAttach() {
        keeper = findNearestAncestor(FocusKeeperNode) as? FocusKeeperNode
        keeper?.onAttach(key, this)
    }

    override fun onDetach() {
        keeper?.onDetach(key, this, hadFocus = hasFocus || lostFocusThisFrame)
        keeper = null
        hasFocus = false
        lostFocusThisFrame = false
    }

    override fun onFocusEvent(focusState: FocusState) {
        val focused = focusState.hasFocus
        if (hasFocus && !focused) {
            lostFocusThisFrame = true
            coroutineScope.launch {
                yield()
                lostFocusThisFrame = false
            }
        }
        if (focused) keeper?.onFocused()
        hasFocus = focused
    }

    fun restoreFocus() {
        coroutineScope.launch { requestFocus() }
    }
}
