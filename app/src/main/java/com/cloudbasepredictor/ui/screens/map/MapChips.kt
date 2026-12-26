@file:Suppress("FunctionNaming")

package com.cloudbasepredictor.ui.screens.map

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.cloudbasepredictor.R
import com.cloudbasepredictor.ui.components.MapTestTags
import com.cloudbasepredictor.ui.theme.CloudbasePredictorTheme

/** The chips at the top of the map: Favorites, Recent and Launch sites. */
@Composable
internal fun MapChips(
    isCompact: Boolean,
    onFavoritesClick: () -> Unit,
    onRecentClick: () -> Unit,
    onLaunchSitesClick: (() -> Unit)?,
) {
    MapChip(
        label = stringResource(R.string.cd_favorites),
        imageVector = Icons.Filled.Star,
        onClick = onFavoritesClick,
        isIconOnly = isCompact,
        modifier = Modifier.testTag(MapTestTags.FAVORITES_CHIP),
    )
    MapChip(
        label = stringResource(R.string.map_chip_recent),
        imageVector = Icons.Outlined.History,
        onClick = onRecentClick,
        modifier = Modifier.testTag(MapTestTags.RECENT_CHIP),
    )
    if (onLaunchSitesClick != null) {
        MapChip(
            label = stringResource(R.string.map_chip_launch_sites),
            imageVector = Icons.Filled.Flag,
            onClick = onLaunchSitesClick,
            modifier = Modifier.testTag(MapTestTags.LAUNCH_SITES_CHIP),
        )
    }
}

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
    modifier: Modifier = Modifier,
    /** Only the icon, which then carries [label] for screen readers. */
    isIconOnly: Boolean = false,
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
            modifier = Modifier.padding(start = 12.dp, end = if (isIconOnly) 12.dp else 16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Icon(
                imageVector = imageVector,
                contentDescription = label.takeIf { isIconOnly },
                modifier = Modifier.size(18.dp),
                tint = MaterialTheme.colorScheme.primary,
            )
            if (!isIconOnly) {
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelLarge,
                    maxLines = 1,
                )
            }
        }
    }
}

private val CHIP_HEIGHT = 40.dp
private val CHIP_CORNER = 8.dp
private val CHIP_FADE = 24.dp
private val CHIP_GAP = 8.dp

@Preview(name = "Map chips on a phone", widthDp = 300)
@Composable
private fun MapChipsCompactPreview() {
    CloudbasePredictorTheme {
        val scrollState = rememberScrollState()
        Row(
            modifier = Modifier.fadingEnd(scrollState.canScrollForward).horizontalScroll(scrollState).padding(8.dp),
            horizontalArrangement = Arrangement.spacedBy(CHIP_GAP),
        ) {
            MapChips(isCompact = true, onFavoritesClick = {}, onRecentClick = {}, onLaunchSitesClick = {})
        }
    }
}
