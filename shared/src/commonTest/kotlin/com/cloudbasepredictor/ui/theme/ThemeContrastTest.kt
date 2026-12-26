package com.cloudbasepredictor.ui.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import com.cloudbasepredictor.ui.screens.forecast.views.CHART_TEXT_COLORS
import com.cloudbasepredictor.ui.screens.forecast.views.chartBackground
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Text of both themes has WCAG AA contrast, 4.5 : 1, on every surface it stands on. */
class ThemeContrastTest {
    @Test
    fun textOnSurfacesHasAaContrast() {
        val problems = THEMES.flatMap { (theme, colors) ->
            val surfaces = colors.surfaces()
            listOf("onSurface" to colors.onSurface, "onSurfaceVariant" to colors.onSurfaceVariant)
                .flatMap { (text, color) ->
                    surfaces.mapNotNull { (surface, background) ->
                        problem("$theme $text on $surface", color, background)
                    }
                }
        }

        assertTrue(problems.isEmpty(), problems.joinToString("\n"))
    }

    @Test
    fun textOnItsContainerHasAaContrast() {
        val problems = THEMES.flatMap { (theme, colors) ->
            listOf(
                Triple("onPrimary on primary", colors.onPrimary, colors.primary),
                Triple("onPrimaryContainer on primaryContainer", colors.onPrimaryContainer, colors.primaryContainer),
                Triple("onSecondary on secondary", colors.onSecondary, colors.secondary),
                Triple(
                    "onSecondaryContainer on secondaryContainer",
                    colors.onSecondaryContainer,
                    colors.secondaryContainer,
                ),
                Triple("onTertiary on tertiary", colors.onTertiary, colors.tertiary),
                Triple("onError on error", colors.onError, colors.error),
                Triple("onErrorContainer on errorContainer", colors.onErrorContainer, colors.errorContainer),
                // Links and text buttons.
                Triple("primary on surface", colors.primary, colors.surface),
                Triple("error on surface", colors.error, colors.surface),
            ).mapNotNull { (pair, text, background) -> problem("$theme $pair", text, background) }
        }

        assertTrue(problems.isEmpty(), problems.joinToString("\n"))
    }

    @Test
    fun colouredChartLabelsHaveAaContrastOnTheChart() {
        val problems = THEMES.flatMap { (theme, colors) ->
            val background = colors.chartBackground()
            CHART_TEXT_COLORS.mapNotNull { color ->
                val name = "$theme chart text ${color.toArgb().toUInt().toString(16)}"
                problem(name, color.readableOn(background), background)
            }
        }

        assertTrue(problems.isEmpty(), problems.joinToString("\n"))
    }

    @Test
    fun aColourWithEnoughContrastStaysAsItIs() {
        val blue = Color(0xFF1565C0)

        assertEquals(blue, blue.readableOn(LightColors.surface))
    }

    @Test
    fun aColourWithTooLittleContrastChangesOnlyAsMuchAsItMust() {
        val orange = Color(0xFFFF8C00)
        val darker = orange.readableOn(LightColors.surface)

        assertTrue(contrastRatio(darker, LightColors.surface) in WCAG_AA_TEXT_CONTRAST..WCAG_AA_TEXT_CONTRAST + 0.1f)
        assertTrue(darker.red > darker.green && darker.green > darker.blue, "still orange: $darker")
    }

    @Test
    fun contrastRatioMatchesWcagExamples() {
        assertEquals(21f, contrastRatio(Color.Black, Color.White), 0.01f)
        assertEquals(1f, contrastRatio(Color.White, Color.White), 0.01f)
        // #767676 is the lightest grey with 4.5 : 1 on white.
        assertEquals(4.54f, contrastRatio(Color(0xFF767676), Color.White), 0.01f)
    }

    private fun problem(name: String, text: Color, background: Color): String? {
        val ratio = contrastRatio(text, background)
        return if (ratio >= WCAG_AA_TEXT_CONTRAST) null else "$name: ${(ratio * 100).toInt() / 100f} : 1"
    }

    private fun ColorScheme.surfaces() = listOf(
        "background" to background,
        "surface" to surface,
        "surfaceVariant" to surfaceVariant,
        "surfaceContainerLowest" to surfaceContainerLowest,
        "surfaceContainerLow" to surfaceContainerLow,
        "surfaceContainer" to surfaceContainer,
        "surfaceContainerHigh" to surfaceContainerHigh,
        "surfaceContainerHighest" to surfaceContainerHighest,
        "chart" to chartBackground(),
    )

    private companion object {
        val THEMES = listOf("light" to LightColors, "dark" to DarkColors)
    }
}
