@file:Suppress("FunctionNaming")

package com.cloudbasepredictor.web

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.cloudbasepredictor.ui.theme.CloudbasePredictorTheme
import com.cloudbasepredictor.web.preview.WebPreviewData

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
    val cardInteraction = remember { MutableInteractionSource() }
    val density = LocalDensity.current.density
    val overlayState = LocalWebOverlayState.current
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = SCRIM_ALPHA))
            .dismissibleOverlay(onDismiss)
            .clickable(interactionSource = scrimInteraction, indication = null, onClick = onDismiss),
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
                .clickable(interactionSource = cardInteraction, indication = null, onClick = {}),
            shape = RoundedCornerShape(WebOverlayCornerRadius),
            tonalElevation = OverlayElevation,
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
        ) {
            Column(
                modifier = Modifier.padding(style.padding),
                verticalArrangement = Arrangement.spacedBy(style.spacing),
            ) {
                WebOverlayScope(this, isTopmost = overlayState.top.let { it == null || it === entry }).content()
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
 * CSS `path()` that keeps the HTML view with bounds [view] visible everywhere except where [card]
 * lies over it. Both rectangles are in CSS pixels; the result is relative to the view.
 */
internal fun htmlViewCutoutPath(view: Rect, card: Rect, cornerRadius: Float): String {
    val outline = "M0 0H${view.width}V${view.height}H0Z"
    if (!view.overlaps(card)) return outline
    val hole = card.translate(-view.left, -view.top)
    val radius = minOf(cornerRadius, hole.width / 2f, hole.height / 2f)
    val arc = "A$radius $radius 0 0 1"
    return outline +
        "M${hole.left + radius} ${hole.top}" +
        "H${hole.right - radius}$arc ${hole.right} ${hole.top + radius}" +
        "V${hole.bottom - radius}$arc ${hole.right - radius} ${hole.bottom}" +
        "H${hole.left + radius}$arc ${hole.left} ${hole.bottom - radius}" +
        "V${hole.top + radius}$arc ${hole.left + radius} ${hole.top}Z"
}

internal val WebOverlayCornerRadius = 28.dp
private val OverlayElevation = 6.dp
private const val SCRIM_ALPHA = 0.5f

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
