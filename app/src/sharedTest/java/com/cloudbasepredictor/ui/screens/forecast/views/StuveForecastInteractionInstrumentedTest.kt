package com.cloudbasepredictor.ui.screens.forecast.views

import android.graphics.Color
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.TouchInjectionScope
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.click
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.pinch
import androidx.compose.ui.test.swipe
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.cloudbasepredictor.data.forecast.DEFAULT_TOP_ALTITUDE_KM
import com.cloudbasepredictor.data.forecast.MAX_TOP_ALTITUDE_KM
import com.cloudbasepredictor.model.ForecastMode
import com.cloudbasepredictor.testutil.ChartTexts
import com.cloudbasepredictor.testutil.SimulatedTestData
import com.cloudbasepredictor.testutil.isNearColor
import com.cloudbasepredictor.ui.preview.ForecastPreviewData
import com.cloudbasepredictor.ui.screens.forecast.ForecastScreen
import com.cloudbasepredictor.ui.screens.forecast.ForecastTestTags.STUVE_CHART_CANVAS
import com.cloudbasepredictor.ui.screens.forecast.ForecastTestTags.WIND_VIEW
import com.cloudbasepredictor.ui.screens.forecast.StuveActiveThetaKKey
import com.cloudbasepredictor.ui.screens.forecast.StuveAltitudeZoom
import com.cloudbasepredictor.ui.theme.CloudbasePredictorTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class StuveForecastInteractionInstrumentedTest {
    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    @get:Rule
    val chartTexts = ChartTexts()

    @Test
    fun stuveView_autoFitsTopAltitude_whenOpened() {
        val zoom = StuveAltitudeZoom()

        composeRule.setContent {
            CloudbasePredictorTheme {
                StuveForecastView(
                    strings = ForecastPreviewData.chartStrings,
                    uiState = SimulatedTestData.forecastUiState(
                        composeRule.activity,
                        mode = ForecastMode.STUVE,
                    ),
                    zoom = zoom,
                )
            }
        }

        composeRule.waitForIdle()

        composeRule.runOnIdle {
            assertTrue(zoom.topAltitudeKm > DEFAULT_TOP_ALTITUDE_KM + 0.4f)
        }
    }

    @Test
    fun forecastScreen_zoomOfStuve_leavesTheOtherChartsAlone() {
        val reported = mutableListOf<Float>()
        var mode by mutableStateOf(ForecastMode.STUVE)
        composeRule.setContent {
            CloudbasePredictorTheme {
                ForecastScreen(
                    uiState = SimulatedTestData.forecastUiState(composeRule.activity, mode = mode),
                    onDateSelected = {},
                    onOpenMap = {},
                    onForecastViewportTopChanged = { reported += it },
                )
            }
        }
        composeRule.waitForIdle()
        // Neither the automatic fit nor a pinch in the diagram changes the zoom that the other charts share.
        composeRule.onNodeWithTag(STUVE_CHART_CANVAS).performTouchInput { pinchOut() }
        composeRule.waitForIdle()
        assertEquals(emptyList<Float>(), reported)

        mode = ForecastMode.WIND
        composeRule.waitForIdle()
        composeRule.onNodeWithTag(WIND_VIEW).performTouchInput { pinchOut() }
        composeRule.waitForIdle()
        assertTrue("a pinch on the wind chart zooms them", reported.last() < DEFAULT_TOP_ALTITUDE_KM)
    }

    @Test
    fun forecastScreen_savesAZoomByHandOfStuveAndNeverItsFit() {
        val saved = mutableListOf<Float>()
        var zoom by mutableStateOf(StuveAltitudeZoom(onSave = { saved += it }))
        composeRule.setContent {
            CloudbasePredictorTheme {
                key(zoom) {
                    ForecastScreen(
                        uiState = SimulatedTestData.forecastUiState(composeRule.activity, mode = ForecastMode.STUVE),
                        onDateSelected = {},
                        onOpenMap = {},
                        stuveZoom = zoom,
                    )
                }
            }
        }
        composeRule.waitForIdle()
        val fit = zoom.topAltitudeKm
        assertTrue("the diagram opens fitted", fit > DEFAULT_TOP_ALTITUDE_KM)
        assertEquals("the fit is not saved", emptyList<Float>(), saved)

        composeRule.onNodeWithTag(STUVE_CHART_CANVAS).performTouchInput { pinchOut() }
        composeRule.waitForIdle()
        assertTrue("a pinch zooms in", saved.last() < fit)
        assertEquals(zoom.topAltitudeKm, saved.last())

        // A zoom above the fit comes back; one below it opens at least fitted.
        zoom = StuveAltitudeZoom(savedTopAltitudeKm = MAX_TOP_ALTITUDE_KM)
        composeRule.waitForIdle()
        assertEquals(MAX_TOP_ALTITUDE_KM, zoom.topAltitudeKm)
        zoom = StuveAltitudeZoom(savedTopAltitudeKm = saved.last())
        composeRule.waitForIdle()
        assertEquals(fit, zoom.topAltitudeKm)
    }

    @Test
    fun forecastScreen_everyNotchOfTheWheelMovesAReopenedStuve() {
        var zoom by mutableStateOf(StuveAltitudeZoom())
        composeRule.setContent {
            CloudbasePredictorTheme {
                key(zoom) {
                    ForecastScreen(
                        uiState = SimulatedTestData.forecastUiState(composeRule.activity, mode = ForecastMode.STUVE),
                        onDateSelected = {},
                        onOpenMap = {},
                        stuveZoom = zoom,
                    )
                }
            }
        }
        composeRule.waitForIdle()
        val firstNotchKm = zoom.topAltitudeKm / 1.15f

        // Opened again after one notch in: fitted, and the same notch gives the very height that is saved.
        zoom = StuveAltitudeZoom(savedTopAltitudeKm = firstNotchKm)
        composeRule.waitForIdle()
        val pictures = mutableListOf(diagram())
        repeat(2) {
            composeRule.runOnIdle { zoom.zoomByHand(zoom.topAltitudeKm / 1.15f) }
            composeRule.waitForIdle()
            pictures += diagram()
        }
        assertFalse("the first notch moves the diagram", pictures[0].contentEquals(pictures[1]))
        assertFalse("the second notch moves it on", pictures[1].contentEquals(pictures[2]))
    }

    private fun diagram(): IntArray {
        val image = composeRule.onNodeWithTag(STUVE_CHART_CANVAS).captureToImage()
        return IntArray(image.width * image.height).also { image.readPixels(it) }
    }

    private fun TouchInjectionScope.pinchOut() = pinch(
        start0 = Offset(width * 0.4f, centerY),
        end0 = Offset(width * 0.2f, centerY),
        start1 = Offset(width * 0.6f, centerY),
        end1 = Offset(width * 0.8f, centerY),
        durationMillis = 250,
    )

    @Test
    fun stuveView_tapPinsCursorReadout() {
        val zoom = StuveAltitudeZoom()

        composeRule.setContent {
            CloudbasePredictorTheme {
                StuveForecastView(
                    strings = ForecastPreviewData.chartStrings,
                    uiState = SimulatedTestData.forecastUiState(
                        composeRule.activity,
                        mode = ForecastMode.STUVE,
                    ),
                    zoom = zoom,
                )
            }
        }

        composeRule.waitForIdle()

        composeRule.onNodeWithTag(STUVE_CHART_CANVAS)
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "idle"))
            .performTouchInput {
                click(center)
            }

        composeRule.waitForIdle()

        composeRule.onNodeWithTag(STUVE_CHART_CANVAS)
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "pinned"))
    }

    @Test
    fun stuveView_backDismissesPinnedOverlayBeforeNavigating() {
        val zoom = StuveAltitudeZoom()

        composeRule.setContent {
            CloudbasePredictorTheme {
                StuveForecastView(
                    strings = ForecastPreviewData.chartStrings,
                    uiState = SimulatedTestData.forecastUiState(
                        composeRule.activity,
                        mode = ForecastMode.STUVE,
                    ),
                    zoom = zoom,
                    overlayBackHandler = { enabled, onBack ->
                        BackHandler(enabled = enabled, onBack = onBack)
                    },
                )
            }
        }

        composeRule.waitForIdle()

        // Tap to pin the readout overlay.
        composeRule.onNodeWithTag(STUVE_CHART_CANVAS).performTouchInput { click(center) }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag(STUVE_CHART_CANVAS)
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "pinned"))

        // Pressing back must dismiss the overlay (and not navigate away).
        composeRule.runOnUiThread {
            composeRule.activity.onBackPressedDispatcher.onBackPressed()
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag(STUVE_CHART_CANVAS)
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "idle"))
    }

    @Test
    fun stuveView_tapSetsActiveThetaK() {
        val zoom = StuveAltitudeZoom()

        composeRule.setContent {
            CloudbasePredictorTheme {
                StuveForecastView(
                    strings = ForecastPreviewData.chartStrings,
                    uiState = SimulatedTestData.forecastUiState(
                        composeRule.activity,
                        mode = ForecastMode.STUVE,
                    ),
                    zoom = zoom,
                )
            }
        }

        composeRule.waitForIdle()

        composeRule.onNodeWithTag(STUVE_CHART_CANVAS).performTouchInput {
            click(center)
        }

        composeRule.waitForIdle()

        // After tapping, the active theta-K semantics key must be present and finite.
        val node = composeRule.onNodeWithTag(STUVE_CHART_CANVAS)
            .fetchSemanticsNode()
        val thetaK = node.config.getOrElseNullable(StuveActiveThetaKKey) { null }
        assertNotNull("Active theta-K should be set after tap", thetaK)
        assertTrue("Active theta-K must be a positive finite value", thetaK!! > 0f && thetaK.isFinite())
    }

    /** Tapping the left side (colder) vs. the right side (warmer) of the chart at the same
     *  vertical position must produce different active parcel guide theta-K values. */
    @Test
    fun stuveView_tapAtDifferentXSamePressure_producesDifferentParcelGuides() {
        val zoom = StuveAltitudeZoom()

        composeRule.setContent {
            CloudbasePredictorTheme {
                StuveForecastView(
                    strings = ForecastPreviewData.chartStrings,
                    uiState = SimulatedTestData.forecastUiState(
                        composeRule.activity,
                        mode = ForecastMode.STUVE,
                    ),
                    zoom = zoom,
                )
            }
        }

        composeRule.waitForIdle()

        // Tap left-center (colder part of the Skew-T diagram).
        composeRule.onNodeWithTag(STUVE_CHART_CANVAS).performTouchInput {
            click(Offset(width * 0.30f, height * 0.45f))
        }
        composeRule.waitForIdle()
        val leftThetaK = composeRule.onNodeWithTag(STUVE_CHART_CANVAS)
            .fetchSemanticsNode()
            .config.getOrElseNullable(StuveActiveThetaKKey) { null }

        // Tap right-center (warmer part of the Skew-T diagram), same relative Y.
        composeRule.onNodeWithTag(STUVE_CHART_CANVAS).performTouchInput {
            click(Offset(width * 0.70f, height * 0.45f))
        }
        composeRule.waitForIdle()
        val rightThetaK = composeRule.onNodeWithTag(STUVE_CHART_CANVAS)
            .fetchSemanticsNode()
            .config.getOrElseNullable(StuveActiveThetaKKey) { null }

        assertNotNull("Left-side tap should produce active theta-K", leftThetaK)
        assertNotNull("Right-side tap should produce active theta-K", rightThetaK)
        assertFalse(
            "Left tap (x=0.30) and right tap (x=0.70) at same pressure should give different theta-K",
            kotlin.math.abs(leftThetaK!! - rightThetaK!!) < 1f,
        )
    }

    /** While the finger moves, the read-out follows it; lifting it takes the read-out away. */
    @Test
    fun stuveView_dragInsideChart_readsUnderTheFingerUntilItLifts() {
        showStuve()
        val canvas = composeRule.onNodeWithTag(STUVE_CHART_CANVAS)

        canvas.performTouchInput {
            down(Offset(width * 0.25f, height * 0.50f))
            moveTo(Offset(width * 0.40f, height * 0.50f))
        }
        composeRule.waitForIdle()
        canvas.assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "tracking"))
        val leftThetaK = requireNotNull(activeThetaK())

        canvas.performTouchInput { moveTo(Offset(width * 0.75f, height * 0.50f)) }
        composeRule.waitForIdle()
        val rightThetaK = requireNotNull(activeThetaK())
        assertTrue("warmer to the right: $leftThetaK, $rightThetaK", rightThetaK > leftThetaK + 1f)
        val pressureBelow = pressureReadout()

        canvas.performTouchInput { moveTo(Offset(width * 0.75f, height * 0.30f)) }
        composeRule.waitForIdle()
        val pressureAbove = pressureReadout()
        assertTrue("less pressure further up: $pressureBelow, $pressureAbove hPa", pressureAbove < pressureBelow)

        canvas.performTouchInput { up() }
        composeRule.waitForIdle()
        canvas.assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "idle"))
        assertNull(activeThetaK())
        assertTrue(chartTexts.of(canvas).none { it.endsWith(" hPa") })
    }

    /** The handle under the plot sets the temperature at which the parcel starts: warmer to the right. */
    @Test
    fun stuveView_parcelValue_isAboveAHeldFingerAndAtThePointAfterATap() {
        showStuve()
        val canvas = composeRule.onNodeWithTag(STUVE_CHART_CANVAS)
        // The value at the point has a decimal, the one under the plot has none.
        val isValue = { text: String -> text.startsWith("Parcel ") && '.' in text }
        var point = Offset.Zero
        canvas.performTouchInput {
            point = Offset(width * 0.5f, height * 0.5f)
            down(point)
        }
        composeRule.waitForIdle()
        val fingertip = with(composeRule.density) { 24.dp.toPx() }
        assertTrue("held: above the finger", chartTexts.boxOf(canvas, isValue).bottom < point.y - fingertip)

        canvas.performTouchInput { up() }
        composeRule.waitForIdle()
        assertTrue("tapped: below the point", chartTexts.boxOf(canvas, isValue).top > point.y)
    }

    @Test
    fun stuveView_heatingHandleDrag_changesTheStartOfTheParcel() {
        showStuve()
        assertNull("no heating before the drag", activeThetaK())
        val handle = heatingHandle()

        // To the left: on this warm day the handle stands near the right end of the scale.
        dragHeatingHandle(by = (-48).dp)
        val colder = requireNotNull(activeThetaK()) { "the drag at $handle missed the handle" }
        val moved = with(composeRule.density) { (heatingHandle().x - handle.x).toDp() }
        assertEquals("the handle stays under the finger", -48f, moved.value, 2f)

        dragHeatingHandle(by = 24.dp)
        val warmer = requireNotNull(activeThetaK())
        assertTrue("warmer to the right: $colder, $warmer", warmer > colder + 1f)
        composeRule.onNodeWithTag(STUVE_CHART_CANVAS)
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "idle"))
    }

    private fun showStuve() {
        composeRule.setContent {
            CloudbasePredictorTheme {
                StuveForecastView(
                    strings = ForecastPreviewData.chartStrings,
                    uiState = SimulatedTestData.forecastUiState(composeRule.activity, mode = ForecastMode.STUVE),
                )
            }
        }
        composeRule.waitForIdle()
    }

    private fun activeThetaK(): Float? = composeRule.onNodeWithTag(STUVE_CHART_CANVAS)
        .fetchSemanticsNode()
        .config.getOrElseNullable(StuveActiveThetaKKey) { null }

    /** The pressure in the badge at the cursor. */
    private fun pressureReadout(): Int = chartTexts.of(composeRule.onNodeWithTag(STUVE_CHART_CANVAS))
        .single { it.endsWith(" hPa") }.removeSuffix(" hPa").toInt()

    private fun dragHeatingHandle(by: Dp) {
        val handle = heatingHandle()
        composeRule.onNodeWithTag(STUVE_CHART_CANVAS).performTouchInput {
            swipe(start = handle, end = handle + Offset(by.toPx(), 0f), durationMillis = 200)
        }
        composeRule.waitForIdle()
    }

    /** The middle of the green handle where the chart draws it. */
    private fun heatingHandle(): Offset {
        val image = composeRule.onNodeWithTag(STUVE_CHART_CANVAS).captureToImage()
        val pixels = IntArray(image.width * image.height).also { image.readPixels(it) }
        val green = pixels.indices.filter { isNearColor(pixels[it], HANDLE_GREEN, tolerance = 2) }
        assertTrue("the chart shows its handle", green.isNotEmpty())
        return Offset(
            x = green.map { it % image.width }.average().toFloat(),
            y = green.map { it / image.width }.average().toFloat(),
        )
    }

    @Test
    fun stuveView_twoFingerPinchZoom_changesTopAltitude() {
        val zoom = StuveAltitudeZoom()

        composeRule.setContent {
            CloudbasePredictorTheme {
                StuveForecastView(
                    strings = ForecastPreviewData.chartStrings,
                    uiState = SimulatedTestData.forecastUiState(
                        composeRule.activity,
                        mode = ForecastMode.STUVE,
                    ),
                    zoom = zoom,
                )
            }
        }

        composeRule.waitForIdle()
        val autoFitTopAltitudeKm = composeRule.runOnIdle { zoom.topAltitudeKm }

        composeRule.onNodeWithTag(STUVE_CHART_CANVAS).performTouchInput {
            val centerX = width / 2f
            val centerY = height / 2f
            val startHalfSpan = width * 0.12f
            val endHalfSpan = startHalfSpan * 2.2f

            pinch(
                start0 = Offset(centerX - startHalfSpan, centerY),
                end0 = Offset(centerX - endHalfSpan, centerY),
                start1 = Offset(centerX + startHalfSpan, centerY),
                end1 = Offset(centerX + endHalfSpan, centerY),
                durationMillis = 250,
            )
        }

        composeRule.waitForIdle()

        composeRule.runOnIdle {
            assertTrue(zoom.topAltitudeKm < autoFitTopAltitudeKm - 0.6f)
        }
    }

    private companion object {
        val HANDLE_GREEN = Color.rgb(0x59, 0xA3, 0x6A)
    }
}
