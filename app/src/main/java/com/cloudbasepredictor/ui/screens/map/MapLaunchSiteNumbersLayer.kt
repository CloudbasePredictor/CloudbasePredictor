@file:Suppress("FunctionNaming")

package com.cloudbasepredictor.ui.screens.map

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Flag
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.cloudbasepredictor.ui.places.LaunchSiteColor
import com.cloudbasepredictor.ui.places.NumberBadge
import com.cloudbasepredictor.ui.places.NumberBadgeColor
import com.cloudbasepredictor.ui.preview.PreviewData
import com.cloudbasepredictor.ui.theme.CloudbasePredictorTheme
import org.maplibre.compose.expressions.dsl.const
import org.maplibre.compose.expressions.dsl.image
import org.maplibre.compose.expressions.value.SymbolAnchor
import org.maplibre.compose.layers.SymbolLayer
import org.maplibre.compose.sources.GeoJsonData
import org.maplibre.compose.sources.rememberGeoJsonSource
import org.maplibre.compose.util.MaplibreComposable

/**
 * The numbers of the Launch sites sheet at the top right of their flags. Each number is an icon, like
 * the favorite labels: the raster layers have no glyphs for native text.
 */
@Composable
@MaplibreComposable
internal fun LaunchSiteNumbersLayer(sites: List<NumberedLaunchSite>) {
    val density = LocalDensity.current
    val measurer = rememberTextMeasurer()
    sites.forEach { numbered ->
        key(numbered.site.id) {
            val source = rememberGeoJsonSource(
                data = GeoJsonData.JsonString(buildLaunchSitesFeatureCollection(listOf(numbered.site))),
            )
            val painter = remember(numbered.number, density) {
                NumberBadgePainter(
                    text = measurer.measure(
                        text = numbered.number.toString(),
                        style = BadgeTextStyle,
                    ),
                    minSize = with(density) { BADGE_SIZE.toPx() },
                    padding = with(density) { BADGE_PADDING.toPx() },
                    border = with(density) { BADGE_BORDER.toPx() },
                )
            }
            val size = with(density) { DpSize(painter.intrinsicSize.width.toDp(), painter.intrinsicSize.height.toDp()) }
            SymbolLayer(
                id = "$LAUNCH_SITE_NUMBERS_LAYER_ID-${numbered.site.id}",
                source = source,
                iconImage = image(value = painter, size = size),
                iconAnchor = const(SymbolAnchor.BottomLeft),
                // The flag stands on its point; the badge sits at its top right.
                iconOffset = const(BADGE_OFFSET),
                iconAllowOverlap = const(true),
                iconIgnorePlacement = const(true),
            )
        }
    }
}

private class NumberBadgePainter(
    private val text: TextLayoutResult,
    minSize: Float,
    padding: Float,
    private val border: Float,
) : Painter() {
    override val intrinsicSize: Size = Size(
        width = maxOf(minSize, text.size.width + padding * 2),
        height = minSize,
    )

    override fun DrawScope.onDraw() {
        val radius = size.height / 2f
        drawRoundRect(
            color = NumberBadgeColor,
            cornerRadius = CornerRadius(radius),
        )
        drawRoundRect(
            color = Color.White,
            cornerRadius = CornerRadius(radius),
            style = Stroke(width = border),
        )
        drawText(
            textLayoutResult = text,
            topLeft = Offset((size.width - text.size.width) / 2f, (size.height - text.size.height) / 2f),
        )
    }
}

private const val LAUNCH_SITE_NUMBERS_LAYER_ID = "launch-site-number"
private val BadgeTextStyle = TextStyle(color = Color.White, fontSize = 10.sp, fontWeight = FontWeight.Bold)
private val BADGE_OFFSET = DpOffset(x = 6.dp, y = (-15).dp)
private val BADGE_SIZE = 16.dp
private val BADGE_PADDING = 4.dp
private val BADGE_BORDER = 1.dp

@Preview(showBackground = true)
@Composable
private fun LaunchSiteNumbersLayerPreview() {
    CloudbasePredictorTheme {
        Box(modifier = Modifier.padding(8.dp)) {
            Icon(Icons.Filled.Flag, contentDescription = null, tint = LaunchSiteColor)
            NumberBadge(
                number = PreviewData.launchSiteRows.first().number ?: 1,
                modifier = Modifier.align(Alignment.TopEnd),
            )
        }
    }
}
