@file:Suppress("FunctionNaming")

package com.cloudbasepredictor.web

import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathOperation
import androidx.compose.ui.graphics.toSvg
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.cloudbasepredictor.ui.theme.CloudbasePredictorTheme
import com.cloudbasepredictor.web.preview.WebPreviewData
import kotlin.math.pow

/** One open [WebOverlay]; [cardBounds] is in dp (CSS pixels) relative to the app root. */
internal class WebOverlayEntry {
    var cardBounds: Rect? by mutableStateOf(null)
    var content: @Composable () -> Unit by mutableStateOf({})
}

/**
 * The in-canvas overlays that are open now, the topmost last.
 *
 * Compose draws on a canvas, and the browser always shows HTML elements (the MapLibre maps, native
 * text inputs) above it. The HTML views read this state to step back while an overlay is open;
 * otherwise they cover the dialog and take its taps.
 */
internal class WebOverlayState {
    private val entries = mutableStateListOf<WebOverlayEntry>()

    /** The border between the map and the forecast is being moved; the map must not take the pointer. */
    var isPaneBorderDragged by mutableStateOf(false)

    /** The [WebMessageHost] shows a message here, over the maps but without stopping them; in CSS pixels. */
    var messageBounds: Rect? by mutableStateOf(null)

    val top: WebOverlayEntry?
        get() = entries.lastOrNull()

    val open: List<WebOverlayEntry> get() = entries

    fun open(entry: WebOverlayEntry) {
        entries += entry
    }

    fun close(entry: WebOverlayEntry) {
        entries -= entry
    }
}

internal val LocalWebOverlayState = staticCompositionLocalOf { WebOverlayState() }

/** Scope of the [WebOverlay] content; [isTopmost] is false while another overlay covers this one. */
internal class WebOverlayScope(columnScope: ColumnScope, val isTopmost: Boolean) : ColumnScope by columnScope

/**
 * Scrim and card shared by every web dialog. [WebOverlayHost] draws them in the app's own composition
 * rather than as a Compose `Dialog`/`Popup`: on the wasmJs target the popup layer is unreliable
 * (dismissing it can tear down the shared canvas).
 */
@Composable
internal fun WebOverlay(
    onDismiss: () -> Unit,
    style: WebOverlayStyle = WebOverlayStyle(),
    content: @Composable WebOverlayScope.() -> Unit,
) {
    val overlayState = LocalWebOverlayState.current
    val entry = remember { WebOverlayEntry() }
    SideEffect { entry.content = { WebOverlayCard(entry, onDismiss, style, content) } }
    DisposableEffect(overlayState, entry) {
        overlayState.open(entry)
        onDispose { overlayState.close(entry) }
    }
}

/** Shows the open overlays over everything it is placed on, however small the pane that opened them. */
@Composable
internal fun WebOverlayHost(state: WebOverlayState) {
    state.open.forEach { entry -> key(entry) { entry.content() } }
}

@Composable
private fun WebOverlayCard(
    entry: WebOverlayEntry,
    onDismiss: () -> Unit,
    style: WebOverlayStyle,
    content: @Composable WebOverlayScope.() -> Unit,
) {
    val scrimInteraction = remember { MutableInteractionSource() }
    val currentOnDismiss by rememberUpdatedState(onDismiss)
    val density = LocalDensity.current.density
    val overlayState = LocalWebOverlayState.current
    val isTopmost = overlayState.top.let { it == null || it === entry }
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = SCRIM_ALPHA))
            .dismissibleOverlay(onDismiss, isTopmost)
            .focusable(interactionSource = scrimInteraction)
            // Taps only, not `clickable`: a click action makes the scrim and the card controls of the
            // accessibility tree that hold the controls of the card. The click of a screen reader on one of
            // those bubbles up to them in the browser, and the scrim would close the dialog.
            .pointerInput(Unit) { detectTapGestures(onTap = { currentOnDismiss() }) },
        contentAlignment = style.alignment,
    ) {
        Surface(
            modifier = Modifier
                .widthIn(max = style.maxWidth)
                .fillMaxWidth()
                .padding(style.margin)
                .onGloballyPositioned { coordinates ->
                    val bounds = coordinates.boundsInRoot()
                    entry.cardBounds = Rect(bounds.topLeft / density, bounds.size / density)
                }
                // Consume taps on the card so they do not fall through to the scrim.
                .pointerInput(Unit) { detectTapGestures(onTap = {}) },
            shape = RoundedCornerShape(WebOverlayCornerRadius),
            tonalElevation = OverlayElevation,
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
        ) {
            Column(
                modifier = Modifier.padding(style.padding),
                verticalArrangement = Arrangement.spacedBy(style.spacing),
            ) {
                WebOverlayScope(this, isTopmost).content()
            }
        }
    }
}

internal data class WebOverlayStyle(
    val alignment: Alignment = Alignment.Center,
    val maxWidth: Dp = 480.dp,
    val margin: Dp = 12.dp,
    val padding: Dp = 20.dp,
    val spacing: Dp = 12.dp,
)

/**
 * CSS `path()` (even-odd) that keeps the HTML view with bounds [view] visible everywhere except where
 * one of the [cards] lies over it; a card may lie on another. All rectangles are in CSS pixels; the
 * result is relative to the view. It is never empty: a browser ignores such a path and keeps the last one.
 */
internal fun htmlViewCutoutPath(view: Rect, cards: List<Rect>, cornerRadius: Float): String {
    val wholeView = Path().apply { addRect(Rect(Offset.Zero, view.size)) }
    return cards.fold(wholeView) { visible, card ->
        val hole = roundedRectPath(card.translate(-view.left, -view.top), cornerRadius)
        Path.combine(PathOperation.Difference, visible, hole)
    }.toSvg().ifBlank { NOTHING_VISIBLE_PATH }
}

/** Like `addRoundRect`, but with cubic corners: `toSvg()` leaves out the conic ones that it uses. */
private fun roundedRectPath(rect: Rect, cornerRadius: Float): Path = Path().apply {
    val radius = minOf(cornerRadius, rect.width / 2f, rect.height / 2f)
    val inset = radius * (1f - CIRCLE_HANDLE)
    with(rect) {
        moveTo(left + radius, top)
        lineTo(right - radius, top)
        cubicTo(right - inset, top, right, top + inset, right, top + radius)
        lineTo(right, bottom - radius)
        cubicTo(right, bottom - inset, right - inset, bottom, right - radius, bottom)
        lineTo(left + radius, bottom)
        cubicTo(left + inset, bottom, left, bottom - inset, left, bottom - radius)
        lineTo(left, top + radius)
        cubicTo(left, top + inset, left + inset, top, left + radius, top)
        close()
    }
}

/** How bright the page stays behind [count] open overlays: each one draws its own scrim. */
internal fun brightnessBehindOverlays(count: Int): Float = (1f - SCRIM_ALPHA).pow(count)

internal val WebOverlayCornerRadius = 28.dp
private val OverlayElevation = 6.dp
private const val SCRIM_ALPHA = 0.5f

/** A valid path without any area. */
private const val NOTHING_VISIBLE_PATH = "M0 0Z"

/** The length of the Bézier handles of a quarter circle, relative to its radius. */
private const val CIRCLE_HANDLE = 0.5523f

@Preview(name = "Web overlay", showBackground = true, widthDp = 360, heightDp = 320)
@Composable
private fun WebOverlayPreview() {
    CloudbasePredictorTheme {
        WebOverlay(onDismiss = {}) {
            Text(WebPreviewData.favoritePlaces.first().name)
        }
        WebOverlayHost(LocalWebOverlayState.current)
    }
}
