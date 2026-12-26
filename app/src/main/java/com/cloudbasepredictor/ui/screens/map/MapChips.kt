@file:Suppress("FunctionNaming")

package com.cloudbasepredictor.ui.screens.map

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Flag
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.outlined.History
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.cloudbasepredictor.R
import com.cloudbasepredictor.ui.components.MapTestTags
import com.cloudbasepredictor.ui.theme.CloudbasePredictorTheme

/** The chips that lead to places, as many of them whole as [maxWidth] allows; see [MapChipFit]. */
@Composable
internal fun MapChipRow(
    onFavoritesClick: () -> Unit,
    onRecentClick: () -> Unit,
    onLaunchSitesClick: (() -> Unit)?,
    modifier: Modifier = Modifier,
) {
    val favorites = stringResource(R.string.cd_favorites)
    val recent = stringResource(R.string.map_chip_recent)
    val launchSites = stringResource(R.string.map_chip_launch_sites).takeIf { onLaunchSitesClick != null }
    val style = MaterialTheme.typography.labelLarge
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    BoxWithConstraints(modifier = modifier) {
        val widths = remember(favorites, recent, launchSites, style, density, measurer) {
            listOfNotNull(favorites, recent, launchSites).map { label ->
                with(density) { measurer.measure(label, style, maxLines = 1).size.width.toDp() }
            }
        }
        val fit = mapChipFit(maxWidth, widths)
        val scrollState = rememberScrollState()
        Row(
            modifier = Modifier
                .fadingEnd(fit == MapChipFit.SCROLL && scrollState.canScrollForward)
                .horizontalScroll(scrollState),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(CHIP_GAP),
        ) {
            MapChip(
                label = favorites,
                imageVector = Icons.Filled.Star,
                onClick = onFavoritesClick,
                content = if (fit == MapChipFit.FULL) ChipContent.FULL else ChipContent.ICON,
                modifier = Modifier.testTag(MapTestTags.FAVORITES_CHIP),
            )
            val others = if (fit == MapChipFit.FULL || fit == MapChipFit.STAR) ChipContent.FULL else ChipContent.TEXT
            MapChip(
                label = recent,
                imageVector = Icons.Outlined.History,
                onClick = onRecentClick,
                content = others,
                modifier = Modifier.testTag(MapTestTags.RECENT_CHIP),
            )
            if (onLaunchSitesClick != null && launchSites != null) {
                MapChip(
                    label = launchSites,
                    imageVector = Icons.Filled.Flag,
                    onClick = onLaunchSitesClick,
                    content = others,
                    modifier = Modifier.testTag(MapTestTags.LAUNCH_SITES_CHIP),
                )
            }
        }
    }
}

private enum class ChipContent { FULL, ICON, TEXT }

/** Fades the end of a row that scrolls on. */
internal fun Modifier.fadingEnd(isFading: Boolean): Modifier = if (!isFading) {
    this
} else {
    graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
        .drawWithContent {
            drawContent()
            val fade = CHIP_FADE.toPx()
            drawRect(
                brush = Brush.horizontalGradient(
                    colors = listOf(Color.Black, Color.Transparent),
                    startX = size.width - fade,
                    endX = size.width,
                ),
                blendMode = BlendMode.DstIn,
            )
        }
}

@Composable
private fun MapChip(
    label: String,
    imageVector: ImageVector,
    onClick: () -> Unit,
    content: ChipContent,
    modifier: Modifier = Modifier,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val elevation by animateDpAsState(if (isPressed) 6.dp else 2.dp)
    Surface(
        onClick = onClick,
        modifier = modifier.heightIn(min = CHIP_HEIGHT),
        shape = RoundedCornerShape(CHIP_CORNER),
        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.94f),
        contentColor = MaterialTheme.colorScheme.onSurface,
        shadowElevation = elevation,
        interactionSource = interactionSource,
    ) {
        Row(
            modifier = when (content) {
                ChipContent.FULL -> Modifier.padding(start = CHIP_START, end = CHIP_END)
                ChipContent.ICON -> Modifier.padding(horizontal = (STAR_CHIP_WIDTH - ICON_SIZE) / 2)
                ChipContent.TEXT -> Modifier.padding(horizontal = TEXT_CHIP_PADDING)
            },
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(ICON_GAP),
        ) {
            if (content != ChipContent.TEXT) {
                Icon(
                    imageVector = imageVector,
                    // Only the icon: it carries the name for screen readers.
                    contentDescription = label.takeIf { content == ChipContent.ICON },
                    modifier = Modifier.size(ICON_SIZE),
                    tint = MaterialTheme.colorScheme.primary,
                )
            }
            if (content != ChipContent.ICON) {
                Text(text = label, style = MaterialTheme.typography.labelLarge, maxLines = 1)
            }
        }
    }
}

private val CHIP_HEIGHT = 40.dp
private val CHIP_CORNER = 8.dp
private val CHIP_FADE = 24.dp

@Preview(name = "Map chips on a phone", widthDp = 280)
@Composable
private fun MapChipRowPreview() {
    CloudbasePredictorTheme {
        MapChipRow(
            onFavoritesClick = {},
            onRecentClick = {},
            onLaunchSitesClick = {},
            modifier = Modifier.padding(8.dp),
        )
    }
}
