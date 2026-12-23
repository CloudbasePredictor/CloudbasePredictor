@file:Suppress("FunctionNaming", "LongParameterList")

package com.cloudbasepredictor.ui.panes

import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.Measurable
import androidx.compose.ui.layout.MeasureResult
import androidx.compose.ui.layout.MeasureScope
import androidx.compose.ui.layout.layoutId
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.cloudbasepredictor.ui.preview.ForecastPreviewData
import com.cloudbasepredictor.ui.theme.CloudbasePredictorTheme

/** The border between the panes: where it is and what moves it. */
class PaneBorder(
    /** For screen readers. */
    val label: String,
    /** The part of the room that the forecast gets. */
    val share: Float,
    /** Called once the border rests, not on the way. */
    val onShareChanged: (Float) -> Unit,
    val onDraggedChanged: (Boolean) -> Unit = {},
)

/**
 * The forecast and the map, side by side or one above the other with a border that can be moved, or
 * only one of them. Each pane keeps its place in the composition, so changing the arrangement, moving
 * the border or closing the other pane does not start it again. [pane] shows a visible pane; it may
 * keep a closed one for a moment to fade it out, if there is no [arrangement].
 */
@Composable
fun ForecastMapPanes(
    arrangement: PaneArrangement?,
    visible: VisiblePanes,
    border: PaneBorder,
    forecast: @Composable () -> Unit,
    map: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    pane: @Composable (isVisible: Boolean, content: @Composable () -> Unit) -> Unit = { isVisible, content ->
        if (isVisible) content()
    },
) {
    val split = arrangement.takeIf { visible.areBoth }
    val state = remember { PaneBorderState() }
    Layout(
        modifier = modifier,
        content = {
            // In the order in which a keyboard and a screen reader reach them.
            Box(Modifier.layoutId(PaneSlot.FORECAST)) { pane(visible.forecast, forecast) }
            if (split != null) {
                // Another arrangement has another border, so a drag of this one ends with it.
                key(split) { PaneBorderHandle(split, border, state, Modifier.layoutId(PaneSlot.BORDER)) }
            }
            Box(Modifier.layoutId(PaneSlot.MAP)) { pane(visible.map, map) }
        },
    ) { measurables, constraints ->
        val slots = measurables.associateBy { it.layoutId as PaneSlot }
        if (split == null) {
            measureSinglePane(slots, constraints, visible, showsClosed = arrangement == null)
        } else {
            measureSplitPanes(slots, constraints, split, state, state.draggedShare ?: border.share)
        }
    }
}

private enum class PaneSlot { FORECAST, BORDER, MAP }

private class PaneBorderState {
    /** Not null while the border is being moved. */
    var draggedShare by mutableStateOf<Float?>(null)

    /** Room for both panes in dp. */
    var room by mutableFloatStateOf(0f)
}

private fun MeasureScope.measureSinglePane(
    slots: Map<PaneSlot, Measurable>,
    constraints: Constraints,
    visible: VisiblePanes,
    showsClosed: Boolean,
): MeasureResult {
    val whole = Constraints.fixed(constraints.maxWidth, constraints.maxHeight)
    val map = slots.getValue(PaneSlot.MAP).measure(whole)
    val forecast = slots.getValue(PaneSlot.FORECAST).measure(whole)
    return layout(whole.maxWidth, whole.maxHeight) {
        if (visible.map || showsClosed) map.place(0, 0)
        if (visible.forecast || showsClosed) forecast.place(0, 0, zIndex = 1f)
    }
}

private fun MeasureScope.measureSplitPanes(
    slots: Map<PaneSlot, Measurable>,
    constraints: Constraints,
    arrangement: PaneArrangement,
    state: PaneBorderState,
    share: Float,
): MeasureResult {
    val width = constraints.maxWidth
    val height = constraints.maxHeight
    val length = if (arrangement.isSideBySide) width else height
    val border = PANE_BORDER_DP.dp.roundToPx()
    val room = (length - border).coerceAtLeast(0)
    state.room = room.toDp().value
    val first = arrangement.forecastSize(share, state.room).dp.roundToPx().coerceAtMost(room)
    fun along(size: Int) =
        if (arrangement.isSideBySide) Constraints.fixed(size, height) else Constraints.fixed(width, size)

    val forecast = slots.getValue(PaneSlot.FORECAST).measure(along(first))
    val map = slots.getValue(PaneSlot.MAP).measure(along(room - first))
    val handle = slots.getValue(PaneSlot.BORDER).measure(along(HANDLE_TOUCH_SIZE.roundToPx()))
    val handleStart = first - HANDLE_OVER_FORECAST.roundToPx()
    return layout(width, height) {
        if (arrangement.isSideBySide) {
            // Mirrored in right-to-left languages.
            map.placeRelative(first + border, 0)
            forecast.placeRelative(0, 0)
            handle.placeRelative(handleStart, 0, zIndex = 1f)
        } else {
            map.place(0, first + border)
            forecast.place(0, 0)
            handle.place(0, handleStart, zIndex = 1f)
        }
    }
}

/** Moves with a drag, with the arrow keys and with the adjust gesture of a screen reader. */
@Composable
private fun PaneBorderHandle(
    arrangement: PaneArrangement,
    border: PaneBorder,
    state: PaneBorderState,
    modifier: Modifier = Modifier,
) {
    val interactions = remember { MutableInteractionSource() }
    val isFocused by interactions.collectIsFocusedAsState()
    val isDragged by interactions.collectIsDraggedAsState()
    val density = LocalDensity.current.density
    val isMirrored = arrangement.isSideBySide && LocalLayoutDirection.current == LayoutDirection.Rtl
    val currentBorder by rememberUpdatedState(border)
    val shares = arrangement.shares(state.room)
    val shown = (state.draggedShare ?: border.share).coerceIn(shares)
    val moveTo = { share: Float -> currentBorder.onShareChanged(share.coerceIn(shares)) }
    // Where the pointer wants the border, also beyond the limits, so that it meets the pointer again.
    var wanted by remember { mutableFloatStateOf(0f) }

    LaunchedEffect(isDragged) { currentBorder.onDraggedChanged(isDragged) }
    // A window that gets too small, or the browser's Back, can take the border away under the pointer.
    DisposableEffect(state) {
        onDispose {
            state.draggedShare = null
            currentBorder.onDraggedChanged(false)
        }
    }

    Box(
        modifier = modifier
            .testTag(PaneTestTags.BORDER)
            .pointerHoverIcon(paneResizeIcon(arrangement.isSideBySide))
            .draggable(
                state = rememberDraggableState { delta ->
                    if (state.room > 0f) {
                        wanted += (if (isMirrored) -delta else delta) / density / state.room
                        state.draggedShare = wanted.coerceIn(shares)
                    }
                },
                orientation = if (arrangement.isSideBySide) Orientation.Horizontal else Orientation.Vertical,
                interactionSource = interactions,
                startDragImmediately = true,
                onDragStarted = { wanted = currentBorder.share.coerceIn(shares) },
                onDragStopped = {
                    state.draggedShare?.let(moveTo)
                    state.draggedShare = null
                },
            )
            .onKeyEvent { event ->
                val step = paneBorderStep(event.key, arrangement.isSideBySide, isMirrored)
                if (step != 0 && event.type == KeyEventType.KeyDown) moveTo(shown + step * KEY_STEP)
                step != 0
            }
            .focusable(interactionSource = interactions)
            .semantics {
                contentDescription = border.label
                progressBarRangeInfo = ProgressBarRangeInfo(shown, shares)
                setProgress { share ->
                    moveTo(share)
                    true
                }
            },
    ) {
        PaneBorderBar(arrangement.isSideBySide, isActive = isFocused || isDragged)
    }
}

@Composable
private fun PaneBorderBar(isSideBySide: Boolean, isActive: Boolean) {
    // The strip between the panes is not in the middle of the area that takes the touches.
    val stripStart = HANDLE_OVER_FORECAST
    val stripEnd = HANDLE_TOUCH_SIZE - HANDLE_OVER_FORECAST - PANE_BORDER_DP.dp
    val thickness = if (isActive) ACTIVE_BAR_THICKNESS else BAR_THICKNESS
    Box(
        modifier = Modifier
            .fillMaxSize()
            .then(
                if (isSideBySide) {
                    Modifier.padding(start = stripStart, end = stripEnd)
                } else {
                    Modifier.padding(top = stripStart, bottom = stripEnd)
                },
            )
            .background(MaterialTheme.colorScheme.surfaceContainer),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier
                .size(
                    width = if (isSideBySide) thickness else BAR_LENGTH,
                    height = if (isSideBySide) BAR_LENGTH else thickness,
                )
                .background(
                    color = with(MaterialTheme.colorScheme) { if (isActive) primary else outline },
                    shape = CircleShape,
                ),
        )
    }
}

/** 1 when [key] enlarges the forecast, -1 when it enlarges the map, 0 for any other key. */
internal fun paneBorderStep(key: Key, isSideBySide: Boolean, isMirrored: Boolean): Int {
    val forward = if (isSideBySide) Key.DirectionRight else Key.DirectionDown
    val backward = if (isSideBySide) Key.DirectionLeft else Key.DirectionUp
    val step = when (key) {
        forward -> 1
        backward -> -1
        else -> 0
    }
    return if (isMirrored) -step else step
}

object PaneTestTags {
    const val BORDER = "pane_border"
}

// A comfortable target. Most of what is wider than the strip lies over the map: the chart and the
// days react to a touch at their edge, while a map can be moved anywhere.
private val HANDLE_TOUCH_SIZE = 48.dp
private val HANDLE_OVER_FORECAST = 8.dp
private val BAR_LENGTH = 48.dp
private val BAR_THICKNESS = 4.dp
private val ACTIVE_BAR_THICKNESS = 8.dp
private const val KEY_STEP = 0.05f

@Preview(name = "Side by side", showBackground = true, widthDp = 800, heightDp = 360)
@Preview(name = "Mirrored", showBackground = true, widthDp = 800, heightDp = 360, locale = "ar")
@Composable
private fun ForecastMapPanesPreview() {
    ForecastMapPanesSample(PaneArrangement.SHORT)
}

@Preview(name = "Stacked", showBackground = true, widthDp = 720, heightDp = 1280)
@Composable
private fun ForecastMapPanesStackedPreview() {
    ForecastMapPanesSample(PaneArrangement.STACKED)
}

@Composable
private fun ForecastMapPanesSample(arrangement: PaneArrangement) {
    CloudbasePredictorTheme {
        ForecastMapPanes(
            arrangement = arrangement,
            visible = VisiblePanes(forecast = true, map = true),
            border = PaneBorder(label = "", share = arrangement.defaultShare, onShareChanged = {}),
            forecast = { Surface(Modifier.fillMaxSize()) { Text(ForecastPreviewData.savedPlace.name) } },
            map = {
                Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.secondaryContainer) {
                    Text(ForecastPreviewData.savedPlace.id)
                }
            },
        )
    }
}
