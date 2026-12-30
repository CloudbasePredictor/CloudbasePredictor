@file:Suppress("FunctionNaming")

package com.cloudbasepredictor.ui.places

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.cloudbasepredictor.model.LaunchSiteWind
import com.cloudbasepredictor.ui.preview.LaunchSitePreviewData
import com.cloudbasepredictor.ui.theme.CloudbasePredictorTheme

/** How far a sector reaches from the middle to the ring: the length tells the rating without the color. */
@Suppress("MagicNumber")
enum class WindRoseRating(val reach: Float) {
    GOOD(1f),
    POSSIBLE(0.7f),
    BAD(0.43f),
}

/** The sector of one direction; [startDegrees] counts clockwise from east, as canvases do. */
data class WindRoseSector(val rating: WindRoseRating, val startDegrees: Float) {
    companion object {
        const val SWEEP_DEGREES = 40f
    }
}

/** The wind of a launch as a rose. A direction that no source rates has no sector. */
data class WindRose(val wind: LaunchSiteWind, /** For screen readers. */ val description: String) {
    val sectors: List<WindRoseSector>
        get() = LaunchSiteWind.DIRECTIONS.mapIndexedNotNull { index, direction ->
            val rating = when (direction) {
                in wind.good -> WindRoseRating.GOOD
                in wind.possible -> WindRoseRating.POSSIBLE
                in wind.bad -> WindRoseRating.BAD
                else -> null
            }
            rating?.let {
                WindRoseSector(it, index * DEGREES_PER_DIRECTION - RIGHT_ANGLE - WindRoseSector.SWEEP_DEGREES / 2)
            }
        }
}

/** The rose with the letter N above it, which screen readers read as one picture with its description. */
@Composable
fun WindRoseImage(rose: WindRose, modifier: Modifier = Modifier, size: Dp = 44.dp) {
    val colors = if (MaterialTheme.colorScheme.surface.luminance() < DARK_LUMINANCE) DARK_COLORS else LIGHT_COLORS
    val ring = MaterialTheme.colorScheme.outline
    Column(
        modifier = modifier.semantics {
            contentDescription = rose.description
            role = Role.Image
        },
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = LaunchSiteWind.DIRECTIONS.first(),
            modifier = Modifier.clearAndSetSemantics {},
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            fontSize = 10.sp,
            lineHeight = 11.sp,
            fontWeight = FontWeight.Bold,
        )
        Canvas(Modifier.size(size)) {
            val radius = this.size.minDimension / 2
            drawCircle(ring, radius = radius - 0.5.dp.toPx(), style = Stroke(1.dp.toPx()))
            rose.sectors.forEach { sector ->
                val reach = (radius - 1.dp.toPx()) * sector.rating.reach
                drawArc(
                    color = colors.getValue(sector.rating),
                    startAngle = sector.startDegrees,
                    sweepAngle = WindRoseSector.SWEEP_DEGREES,
                    useCenter = true,
                    topLeft = Offset(center.x - reach, center.y - reach),
                    size = Size(reach * 2, reach * 2),
                )
            }
        }
    }
}

private const val DEGREES_PER_DIRECTION = 45f
private const val RIGHT_ANGLE = 90f
private const val DARK_LUMINANCE = 0.5f

private val LIGHT_COLORS = mapOf(
    WindRoseRating.GOOD to Color(0xFF00796B),
    WindRoseRating.POSSIBLE to Color(0xFF4A9E92),
    WindRoseRating.BAD to Color(0xFFC4473F),
)
private val DARK_COLORS = mapOf(
    WindRoseRating.GOOD to Color(0xFF4DB6AC),
    WindRoseRating.POSSIBLE to Color(0xFF35978C),
    WindRoseRating.BAD to Color(0xFFEF8A80),
)

@Preview
@Composable
private fun WindRoseImagePreview() {
    CloudbasePredictorTheme {
        Surface {
            Row(Modifier.padding(16.dp), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                LaunchSitePreviewData.windRoses.forEach { WindRoseImage(it) }
            }
        }
    }
}
