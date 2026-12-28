package com.cloudbasepredictor.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.cloudbasepredictor.model.ForecastModel
import com.cloudbasepredictor.testutil.LayoutCase
import com.cloudbasepredictor.testutil.SimulatedTestData
import com.cloudbasepredictor.testutil.checkLayouts
import com.cloudbasepredictor.testutil.largeWindow
import com.cloudbasepredictor.ui.panes.WindowLayout
import com.cloudbasepredictor.ui.screens.forecast.ForecastScreen
import com.cloudbasepredictor.ui.screens.forecast.ForecastTestTags
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** The model button when another model answered than the chosen one: it names both and cuts neither at any font. */
@RunWith(AndroidJUnit4::class)
class ModelNamesLayoutTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val context = InstrumentationRegistry.getInstrumentation().targetContext

    @Test
    fun modelButton_namesBothModelsOnANarrowPhone() = checkBothModelNames(
        cases = listOf(320.dp, 360.dp, 412.dp).flatMap { width ->
            LANGUAGES.map { LayoutCase(DpSize(width, 640.dp), 1f, it) } + LayoutCase(DpSize(width, 640.dp), 2f)
        },
        isShort = false,
        isBesideMap = false,
    )

    @Test
    fun modelButton_namesBothModelsBesideTheMapOfAPhoneOnItsSide() = checkBothModelNames(
        cases = listOf(largeWindow(640, 360), largeWindow(731, 411)).flatMap { window ->
            listOf(1f, 2f).map { LayoutCase(window.forecastPane(besideMap = true), it) }
        },
        isShort = true,
        isBesideMap = true,
    )

    @Test
    fun modelButton_namesBothModelsInTheColumnOfAPhoneOnItsSide() = checkBothModelNames(
        cases = listOf(1f, 2f).map { LayoutCase(largeWindow(731, 411).forecastPane(besideMap = false), it) },
        isShort = true,
        isBesideMap = false,
    )

    private fun checkBothModelNames(cases: List<LayoutCase>, isShort: Boolean, isBesideMap: Boolean) {
        val state = SimulatedTestData.forecastUiState(context)
        var neededDp = 0f
        composeRule.checkLayouts(
            cases = cases,
            variants = listOf(
                ForecastModel.ICON_D2 to ForecastModel.ICON_EU,
                ForecastModel.METEOFRANCE_AROME to ForecastModel.METEOFRANCE_ARPEGE,
            ),
            content = { (chosen, answering) ->
                // At least two lines, the second one after an arrow as wide as the font is high.
                val density = LocalDensity.current
                val size = if (density.fontScale == 1f) TWO_LINES_FONT_DP else SMALLEST_FONT_DP
                val style = MaterialTheme.typography.labelMedium.copy(fontSize = with(density) { size.dp.toSp() })
                val second = rememberTextMeasurer().measure(answering.shortName, style, softWrap = false)
                neededDp = size + second.size.width / density.density
                ForecastScreen(
                    uiState = state.copy(selectedModel = chosen, resolvedModel = answering),
                    onDateSelected = {},
                    onOpenMap = {},
                    layout = WindowLayout(hasNavigationRail = isShort, isShort = isShort, arrangement = null),
                    isBesideMap = isBesideMap,
                )
            },
        ) { models ->
            val button = node(hasTestTag(ForecastTestTags.MODEL_SELECTOR_BUTTON))
            checkControls(listOf(button), scrolling = true)
            val names = nodes(hasTestTag(ForecastTestTags.MODEL_NAMES), useUnmergedTree = true).singleOrNull()
            require(names != null && names.boundsDp().width >= neededDp - 1) {
                "the names have ${names?.boundsDp()?.width} of $neededDp dp"
            }
            val spoken = button.config.getOrNull(SemanticsProperties.ContentDescription)?.joinToString().orEmpty()
            require(models.toList().all { it.displayName in spoken }) { "a screen reader hears \"$spoken\"" }
        }
    }

    private companion object {
        val LANGUAGES = arrayOf("en", "de", "ru")

        // In two lines, and shrunk under the largest fonts.
        const val TWO_LINES_FONT_DP = 11f
        const val SMALLEST_FONT_DP = 9f
    }
}
