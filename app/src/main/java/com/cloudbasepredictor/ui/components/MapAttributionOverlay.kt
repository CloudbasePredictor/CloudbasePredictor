@file:Suppress("FunctionNaming")

package com.cloudbasepredictor.ui.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.cloudbasepredictor.R
import com.cloudbasepredictor.ui.preview.PreviewData
import com.cloudbasepredictor.ui.theme.CloudbasePredictorTheme

private val MapAttributionMinFontSize = 6.sp
private val MapAttributionAutoSizeStep = 0.25.sp

/** Small, but not below 10 sp, so the credits stay readable. */
private val MapAttributionStripFontSize = 11.sp

/** Over any map the theme's text keeps more than 4.5:1 against the band. */
internal const val MAP_ATTRIBUTION_STRIP_ALPHA = 0.9f

@Composable
fun MapAttributionOverlay(
    text: String = stringResource(R.string.map_attribution_compact),
    detailText: String? = null,
    modifier: Modifier = Modifier,
) {
    var showDetails by rememberSaveable { mutableStateOf(false) }
    val clickableModifier = if (detailText != null) {
        Modifier.clickable { showDetails = true }
    } else {
        Modifier
    }

    Surface(
        modifier = modifier
            .widthIn(max = 360.dp)
            .testTag(MapTestTags.ATTRIBUTION_OVERLAY)
            .then(clickableModifier),
        shape = RoundedCornerShape(4.dp),
        color = Color.White.copy(alpha = 0.68f),
        contentColor = Color(0xFF202124),
        tonalElevation = 1.dp,
    ) {
        val textStyle = MaterialTheme.typography.labelSmall
        Text(
            text = text,
            style = textStyle,
            autoSize = TextAutoSize.StepBased(
                minFontSize = MapAttributionMinFontSize,
                maxFontSize = textStyle.fontSize,
                stepSize = MapAttributionAutoSizeStep,
            ),
            maxLines = 1,
            overflow = TextOverflow.Clip,
            softWrap = false,
            modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp),
        )
    }

    if (showDetails && detailText != null) {
        MapAttributionDetails(detailText = detailText, onDismiss = { showDetails = false })
    }
}

/**
 * The attribution of the map screen: a band along the bottom edge in the colors of the theme. The
 * text keeps its size, also at a large font scale, and wraps instead of shrinking or being cut; where
 * the band gets less height than the wrapped text, the text scrolls.
 */
@Composable
fun MapAttributionStrip(
    text: String,
    modifier: Modifier = Modifier,
    detailText: String? = null,
    /** Kept clear by the text only: the strip itself reaches the bottom edge, behind the navigation bar. */
    textInsets: WindowInsets = MapAttributionTextInsets,
) {
    var showDetails by rememberSaveable { mutableStateOf(false) }
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .testTag(MapTestTags.ATTRIBUTION_OVERLAY)
            .then(if (detailText != null) Modifier.clickable { showDetails = true } else Modifier),
        color = MaterialTheme.colorScheme.surface.copy(alpha = MAP_ATTRIBUTION_STRIP_ALPHA),
        contentColor = MaterialTheme.colorScheme.onSurface,
    ) {
        Text(
            text = text,
            style = mapAttributionStripTextStyle(),
            modifier = Modifier
                .windowInsetsPadding(textInsets)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 8.dp, vertical = MapAttributionStripTextPadding),
        )
    }

    if (showDetails && detailText != null) {
        MapAttributionDetails(detailText = detailText, onDismiss = { showDetails = false })
    }
}

/**
 * The least height of [MapAttributionStrip] that still shows one whole line of its text above
 * [textInsets]: the line, its padding and the inset below it.
 */
@Composable
internal fun mapAttributionStripMinHeight(textInsets: WindowInsets = MapAttributionTextInsets): Dp {
    val style = mapAttributionStripTextStyle()
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    val lineHeight = remember(style, density, measurer) { measurer.measure("©", style).size.height }
    return with(density) {
        lineHeight.toDp() + MapAttributionStripTextPadding * 2 + textInsets.getBottom(density).toDp()
    }
}

@Composable
private fun mapAttributionStripTextStyle(): TextStyle =
    MaterialTheme.typography.labelSmall.copy(fontSize = MapAttributionStripFontSize)

private val MapAttributionTextInsets: WindowInsets
    @Composable get() = WindowInsets.navigationBars.only(WindowInsetsSides.Bottom)

private val MapAttributionStripTextPadding = 3.dp

@Composable
private fun MapAttributionDetails(
    detailText: String,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(text = stringResource(R.string.map_attribution_title)) },
        text = { Text(text = detailText) },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text(text = stringResource(R.string.action_close))
            }
        },
    )
}

@Preview(showBackground = true)
@Composable
private fun MapAttributionOverlayPreview() {
    CloudbasePredictorTheme {
        MapAttributionOverlay()
    }
}

@Preview(showBackground = true, widthDp = 360, fontScale = 1.3f)
@Composable
private fun MapAttributionStripPreview() {
    CloudbasePredictorTheme(darkTheme = true) {
        MapAttributionStrip(
            text = PreviewData.mapAttributionText,
            detailText = PreviewData.mapAttributionDetailText,
        )
    }
}
