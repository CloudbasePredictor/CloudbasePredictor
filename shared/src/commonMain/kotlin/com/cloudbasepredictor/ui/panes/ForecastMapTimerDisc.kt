@file:Suppress("FunctionNaming")

package com.cloudbasepredictor.ui.panes

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.cloudbasepredictor.ui.preview.ForecastMapTimerPreviewData
import com.cloudbasepredictor.ui.theme.CloudbasePredictorTheme

/**
 * The small timer on the map: the seconds until the forecast loads, then its loading; [nowMillis] is the clock of
 * [ForecastMapLoads]. It takes no touches: they go to the map below. Keep it in the composition also without a [timer],
 * or the screen reader misses the first text.
 */
@Composable
fun ForecastMapTimerDisc(
    timer: ForecastMapTimer?,
    nowMillis: () -> Long,
    strings: ForecastMapTimerStrings,
    isMotionReduced: Boolean,
    modifier: Modifier = Modifier,
) {
    // Read while drawing, so that a frame of the ring composes nothing.
    var nowMs by remember { mutableLongStateOf(0L) }
    // Stays while the disc fades out.
    var shown by remember { mutableStateOf(timer) }
    LaunchedEffect(timer, nowMillis) {
        if (timer == null) return@LaunchedEffect
        shown = timer
        while (true) {
            nowMs = nowMillis()
            withFrameMillis {}
        }
    }
    val announcement = when (timer) {
        is ForecastMapTimer.Waiting -> strings.waiting(timer.firstSeconds)
        ForecastMapTimer.Loading -> strings.loading
        null -> null
    }
    val visibility by animateFloatAsState(
        targetValue = if (timer != null) 1f else 0f,
        animationSpec = if (isMotionReduced) snap() else tween(FADE_MS),
    )
    val isVisible by remember { derivedStateOf { visibility > 0f } }
    Box(
        modifier = modifier.size(DISC_SIZE).clearAndSetSemantics {
            liveRegion = LiveRegionMode.Polite
            if (announcement != null) contentDescription = announcement
        },
    ) {
        if (isVisible) {
            Disc(
                timer = shown,
                nowMillis = { nowMs },
                isMotionReduced = isMotionReduced,
                modifier = Modifier.graphicsLayer {
                    alpha = visibility
                    scaleX = HIDDEN_SCALE + (1 - HIDDEN_SCALE) * visibility
                    scaleY = scaleX
                },
            )
        }
    }
}

@Composable
private fun Disc(
    timer: ForecastMapTimer?,
    nowMillis: () -> Long,
    isMotionReduced: Boolean,
    modifier: Modifier = Modifier,
) {
    val seconds by remember(timer) {
        derivedStateOf { (timer as? ForecastMapTimer.Waiting)?.secondsAt(nowMillis()) }
    }
    val colors = MaterialTheme.colorScheme
    Box(
        modifier = modifier
            .size(DISC_SIZE)
            .shadow(SHADOW, CircleShape, clip = false)
            .background(colors.surface.copy(alpha = SURFACE_ALPHA), CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        Canvas(Modifier.fillMaxSize()) {
            drawRing(colors.outlineVariant, startDegrees = 0f, sweepDegrees = FULL_CIRCLE)
            if (timer is ForecastMapTimer.Waiting) {
                drawRing(colors.primary, RING_TOP, FULL_CIRCLE * timer.ringPartAt(nowMillis(), isMotionReduced))
            } else if (isMotionReduced) {
                drawDots(colors.onSurface)
            } else {
                drawRing(colors.primary, RING_TOP + nowMillis() % SPIN_MS * FULL_CIRCLE / SPIN_MS, SPINNER_SWEEP)
            }
        }
        seconds?.let { Text(text = it.toString(), color = colors.onSurface, style = secondsStyle()) }
    }
}

/** Grows with the font of the user as far as two digits fit into the ring. */
@Composable
private fun secondsStyle(): TextStyle = with(LocalDensity.current) {
    TextStyle(
        fontSize = minOf(SECONDS_FONT.toDp(), MAX_SECONDS_FONT).toSp(),
        fontWeight = FontWeight.Medium,
        fontFeatureSettings = "tnum",
    )
}

private fun DrawScope.drawRing(color: Color, startDegrees: Float, sweepDegrees: Float) {
    val stroke = RING_WIDTH.toPx()
    val inset = RING_INSET.toPx() + stroke / 2
    drawArc(
        color = color,
        startAngle = startDegrees,
        sweepAngle = sweepDegrees,
        useCenter = false,
        topLeft = Offset(inset, inset),
        size = Size(size.width - 2 * inset, size.height - 2 * inset),
        style = Stroke(stroke, cap = StrokeCap.Round),
    )
}

private fun DrawScope.drawDots(color: Color) {
    for (step in -1..1) {
        drawCircle(color, DOT_RADIUS.toPx(), center + Offset(step * DOT_STEP.toPx(), 0f))
    }
}

private val DISC_SIZE = 36.dp
private val SHADOW = 2.dp
private const val SURFACE_ALPHA = 0.94f
private val RING_WIDTH = 3.dp
private val RING_INSET = 1.dp
private val SECONDS_FONT = 15.sp
private val MAX_SECONDS_FONT = 19.dp
private val DOT_RADIUS = 1.5.dp
private val DOT_STEP = 5.dp
private const val FULL_CIRCLE = 360f
private const val RING_TOP = -90f
private const val SPINNER_SWEEP = 90f
private const val SPIN_MS = 1_000L
private const val FADE_MS = 150
private const val HIDDEN_SCALE = 0.85f

@Preview(name = "Light")
@Composable
private fun ForecastMapTimerDiscPreview() {
    ForecastMapTimerDiscSample(isDark = false)
}

@Preview(name = "Dark")
@Composable
private fun ForecastMapTimerDiscDarkPreview() {
    ForecastMapTimerDiscSample(isDark = true)
}

@Preview(name = "Font 2.0", fontScale = 2f)
@Composable
private fun ForecastMapTimerDiscLargeFontPreview() {
    ForecastMapTimerDiscSample(isDark = false)
}

/** Waiting, just before the end and loading; then the same with reduced motion. */
@Composable
internal fun ForecastMapTimerDiscSample(isDark: Boolean) {
    CloudbasePredictorTheme(darkTheme = isDark) {
        Row(
            modifier = Modifier.background(MaterialTheme.colorScheme.secondaryContainer).padding(DISC_SIZE / 2),
            horizontalArrangement = Arrangement.spacedBy(DISC_SIZE / 2),
        ) {
            for (isMotionReduced in listOf(false, true)) {
                ForecastMapTimerPreviewData.moments.forEach { (timer, nowMs) ->
                    Disc(timer = timer, nowMillis = { nowMs }, isMotionReduced = isMotionReduced)
                }
            }
        }
    }
}
