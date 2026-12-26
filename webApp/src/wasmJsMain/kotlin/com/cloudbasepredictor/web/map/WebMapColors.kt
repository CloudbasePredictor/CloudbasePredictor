package com.cloudbasepredictor.web.map

import androidx.compose.material3.ColorScheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import org.w3c.dom.HTMLElement
import kotlin.math.roundToInt

/**
 * The colors of the theme for the HTML controls over the map, which Compose does not draw. styles.css
 * reads them as custom properties and falls back to the light theme without them.
 */
internal data class WebMapColors(
    val isDark: Boolean,
    /** Buttons, cards, menus and the attribution, nearly opaque so the map does not show through. */
    val surface: String,
    /** The same, opaque, for the results of the search, which cover the map and its controls. */
    val solidSurface: String,
    val onSurface: String,
    val onSurfaceVariant: String,
    val primary: String,
    val onPrimary: String,
    val outline: String,
    /** Error text on the surface, such as that of the form for a place by coordinates. */
    val error: String,
)

internal fun ColorScheme.toWebMapColors() = WebMapColors(
    isDark = surface.luminance() < DARK_SURFACE_LUMINANCE,
    surface = surface.copy(alpha = SURFACE_ALPHA).toCssRgba(),
    solidSurface = surface.copy(alpha = 1f).toCssRgba(),
    onSurface = onSurface.toCssRgba(),
    onSurfaceVariant = onSurfaceVariant.toCssRgba(),
    primary = primary.toCssRgba(),
    onPrimary = onPrimary.toCssRgba(),
    outline = outlineVariant.toCssRgba(),
    error = error.toCssRgba(),
)

internal fun WebMapColors.applyTo(host: HTMLElement) {
    host.classList.toggle(DARK_CLASS, isDark)
    host.style.setProperty("--map-surface", surface)
    host.style.setProperty("--map-surface-solid", solidSurface)
    host.style.setProperty("--map-on-surface", onSurface)
    host.style.setProperty("--map-on-surface-variant", onSurfaceVariant)
    host.style.setProperty("--map-primary", primary)
    host.style.setProperty("--map-on-primary", onPrimary)
    host.style.setProperty("--map-outline", outline)
    host.style.setProperty("--map-error", error)
}

private fun Color.toCssRgba(): String {
    val channels = listOf(red, green, blue).joinToString(" ") { (it * RGB_MAX).roundToInt().toString() }
    return "rgb($channels / ${(alpha * PERCENT).roundToInt()}%)"
}

private const val DARK_CLASS = "cloudbase-map-dark"
private const val DARK_SURFACE_LUMINANCE = 0.5f
private const val SURFACE_ALPHA = 0.94f
private const val RGB_MAX = 255f
private const val PERCENT = 100f
