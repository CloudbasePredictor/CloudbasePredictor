package com.cloudbasepredictor.ui.screens.forecast

import com.cloudbasepredictor.data.units.DisplayUnits
import com.cloudbasepredictor.data.units.UnitPreset
import com.cloudbasepredictor.data.units.resolveDisplayUnits
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class WindSurfaceRowTest {

    private val kmh = UnitPreset.METRIC_KMH.resolveDisplayUnits()
    private val mps = UnitPreset.METRIC_MPS.resolveDisplayUnits()

    private fun cell(
        sample: WindSurfaceSample?,
        units: DisplayUnits = kmh,
        calmWord: String = "calm",
    ) = windSurfaceRowCell(sample, units, calmWord)

    private fun sample(speedKmh: Float?, directionDeg: Float?) = WindSurfaceSample(12, speedKmh, directionDeg)

    @Test
    fun windShowsTheSpeedInTheChosenUnitBesideAnArrow() {
        val wind = sample(speedKmh = 18f, directionDeg = 250f)

        assertEquals(WindSurfaceRowCell(listOf("18"), arrowDirectionDeg = 250f), cell(wind))
        assertEquals(listOf("5.0", "5"), cell(wind, units = mps).texts)
        assertEquals(listOf("11"), cell(wind, units = UnitPreset.IMPERIAL.resolveDisplayUnits()).texts)
        assertEquals(listOf("10"), cell(wind, units = UnitPreset.AVIATION.resolveDisplayUnits()).texts)
    }

    @Test
    fun theWholeMeterPerSecondFormIsRoundedFromTheSpeedNotFromItsDecimal() {
        // 8.9 km/h = 2.47 m/s ("2.5"), 44.9 km/h = 12.47 m/s ("12.5"), 9.18 km/h = 2.55 m/s.
        assertEquals(listOf("2.5", "2"), cell(sample(speedKmh = 8.9f, directionDeg = 90f), units = mps).texts)
        assertEquals(listOf("12.5", "12"), cell(sample(speedKmh = 44.9f, directionDeg = 90f), units = mps).texts)
        for (tenth in 45..49) {
            val metersPerSecond = 3f + tenth / 100f
            val texts = cell(sample(speedKmh = metersPerSecond * 3.6f, directionDeg = 90f), units = mps).texts
            assertEquals("3", texts.last(), "$metersPerSecond m/s: $texts")
        }
        assertEquals(listOf("2.6", "3"), cell(sample(speedKmh = 9.18f, directionDeg = 90f), units = mps).texts)
    }

    @Test
    fun aMissingValueShowsADashWithoutAnArrow() {
        val dash = WindSurfaceRowCell(listOf(WIND_SURFACE_NO_VALUE), arrowDirectionDeg = null)

        assertEquals(dash, cell(null))
        assertEquals(dash, cell(sample(speedKmh = null, directionDeg = 90f)))
        assertEquals(dash, cell(sample(speedKmh = 9f, directionDeg = null)))
    }

    @Test
    fun calmShowsTheWordAndFallsBackToZero() {
        val calm = sample(speedKmh = 0.6f, directionDeg = 90f)

        assertEquals(WindSurfaceRowCell(listOf("calm", "0"), null), cell(calm))
        assertEquals(listOf("Stille", "0"), cell(calm, calmWord = "Stille").texts)
    }

    @Test
    fun calmEndsAtOneKilometerPerHour() {
        assertEquals(listOf("calm", "0"), cell(sample(speedKmh = 0.99f, directionDeg = 90f)).texts)
        assertEquals(WindSurfaceRowCell(listOf("1"), 90f), cell(sample(speedKmh = 1f, directionDeg = 90f)))
    }

    @Test
    fun theTooltipShowsTheExactValueWithItsUnitAlsoForCalm() {
        val wind = sample(speedKmh = 18f, directionDeg = 250f)
        val calm = sample(speedKmh = 0.72f, directionDeg = 10f)

        assertEquals("18 km/h  250°", windSurfaceTooltipValue(wind, kmh, "calm"))
        assertEquals("5.0 m/s  250°", windSurfaceTooltipValue(wind, mps, "calm"))
        assertEquals("0.2 m/s  10°  calm", windSurfaceTooltipValue(calm, mps, "calm"))
        assertEquals("0.7 km/h  10°  calm", windSurfaceTooltipValue(calm, kmh, "calm"))
        assertEquals(WIND_SURFACE_NO_VALUE, windSurfaceTooltipValue(sample(null, null), kmh, "calm"))
    }

    @Test
    fun aCalmTooltipNeverReadsOneKilometerPerHour() {
        for (hundredths in 95..99) {
            val calm = sample(speedKmh = hundredths / 100f, directionDeg = 10f)
            assertEquals("0.9 km/h  10°  calm", windSurfaceTooltipValue(calm, kmh, "calm"))
        }
        assertEquals("0.0 km/h  10°  calm", windSurfaceTooltipValue(sample(0f, 10f), kmh, "calm"))
    }

    @Test
    fun theRowTakesTapsOnlyBetweenThePlotAndItsBottom() {
        assertFalse(isInWindSurfaceRow(y = 100f, plotBottom = 100f, rowBottom = 114f))
        assertTrue(isInWindSurfaceRow(y = 100.5f, plotBottom = 100f, rowBottom = 114f))
        assertTrue(isInWindSurfaceRow(y = 114f, plotBottom = 100f, rowBottom = 114f))
        // The legend and the time axis below the row.
        assertFalse(isInWindSurfaceRow(y = 114.5f, plotBottom = 100f, rowBottom = 114f))
        assertFalse(isInWindSurfaceRow(y = 140f, plotBottom = 100f, rowBottom = 114f))
        // A chart without the row.
        assertFalse(isInWindSurfaceRow(y = 105f, plotBottom = 100f, rowBottom = 100f))
    }

    /**
     * The row as the chart lays it out at density 1 (px = dp): a [screenWidthDp] canvas with the 60 dp axis
     * on the left, hours 6..22, glyphs 48 dp, arrows 10 dp, 2 dp gaps, and mono digits 0.6 em of the
     * 10 sp row font wide.
     */
    private fun layOut(
        screenWidthDp: Float,
        fontScale: Float,
        speedsKmh: List<Float?>,
        units: DisplayUnits,
        calmWord: String = "calm",
    ): Pair<List<WindSurfaceRowSlot>, List<WindSurfaceRowText>> {
        val plotLeft = 60f
        val columnWidth = (screenWidthDp - plotLeft) / HOURS
        val clusters = buildWindHourClusters(HOURS, windHourClusterSize(columnWidth, glyphSize = 48f))
        val slots = clusters.map { cluster ->
            val speed = speedsKmh[cluster.representativeIndex]
            val rowCell = windSurfaceRowCell(speed?.let { WindSurfaceSample(12, it, 250f) }, units, calmWord)
            val centerX = plotLeft + cluster.centerColumn * columnWidth
            WindSurfaceRowSlot(centerX, rowCell.texts, hasArrow = rowCell.arrowDirectionDeg != null)
        }
        val texts = placeWindSurfaceRowTexts(
            slots = slots,
            textWidth = { text -> width(text, fontScale) },
            arrowLength = ARROW,
            gap = GAP,
            plotLeft = plotLeft,
            plotRight = screenWidthDp,
        )
        return slots to texts
    }

    private fun width(text: String, fontScale: Float) = text.length * DIGIT_WIDTH_EM * FONT_SIZE_SP * fontScale

    /** Asserts that no arrow or text of the row overlaps another or leaves the plot, and returns the texts. */
    private fun assertNoOverlaps(
        layout: Pair<List<WindSurfaceRowSlot>, List<WindSurfaceRowText>>,
        fontScale: Float,
        screenWidthDp: Float,
    ): List<String?> {
        val (slots, texts) = layout
        // Spans (start, end, slot index) of every arrow and text.
        val spans = buildList {
            slots.zip(texts).forEachIndexed { index, (slot, text) ->
                if (slot.hasArrow) add(Triple(slot.centerX - ARROW / 2f, slot.centerX + ARROW / 2f, index))
                text.text?.let { add(Triple(text.left, text.left + width(it, fontScale), index)) }
            }
        }.sortedBy { it.first }
        spans.zipWithNext().forEach { (left, right) ->
            // A number stays GAP from its own arrow and twice that from other hours.
            val minimum = if (left.third == right.third) GAP else 2 * GAP
            assertTrue(left.second + minimum <= right.first + EPSILON, "$left too close to $right in $texts")
        }
        assertTrue(spans.first().first >= 60f && spans.last().second <= screenWidthDp, "$spans")
        return texts.map { it.text }
    }

    @Test
    fun arrowsStayUnderTheirHoursAndNoTextOverlapsAtTheRightEdge() {
        // The last cluster on a narrow phone is a single hour at 22 h; the previous one ends three hours before.
        val cases = listOf(
            // m/s with decimals: "3.4" next to "3.4" was the reported overlap at 320 dp.
            Triple(320f, mps, List<Float?>(HOURS) { 12.24f }),
            // m/s with two-digit values like "12.5".
            Triple(360f, mps, List<Float?>(HOURS) { 45f }),
            Triple(320f, mps, List<Float?>(HOURS) { 45f }),
            // Two-digit km/h, and three-digit km/h where a text may be left out but nothing overlaps.
            Triple(320f, kmh, List<Float?>(HOURS) { 45f }),
            Triple(360f, kmh, List<Float?>(HOURS) { 105f }),
            // Calm, dash and wind next to each other at the edge.
            Triple(320f, kmh, List(HOURS) { hour -> listOf(0.4f, null, 30f)[hour % 3] }),
        )
        for ((width, units, speeds) in cases) {
            for (fontScale in listOf(1f, 1.15f, 1.3f)) {
                val layout = layOut(width, fontScale, speeds, units)
                val (slots, _) = layout
                val columnWidth = (width - 60f) / HOURS
                // Each arrow stays at the x of the glyph column above it, so a tap on it reads its hour;
                // at 320 dp the last one is the single 22 h column.
                val clusters = buildWindHourClusters(HOURS, windHourClusterSize(columnWidth, glyphSize = 48f))
                slots.zip(clusters).forEach { (slot, cluster) ->
                    assertEquals(60f + cluster.centerColumn * columnWidth, slot.centerX, EPSILON)
                }
                if (width == 320f) assertEquals(width - columnWidth / 2f, slots.last().centerX, EPSILON)
                val texts = assertNoOverlaps(layout, fontScale, width)
                val allShown = fontScale == 1f && speeds.all { (it ?: 0f) < 100f }
                if (allShown) assertTrue(texts.all { it != null }, "$width $units $texts")
            }
        }
    }

    @Test
    fun theLastTextMovesLeftOfItsArrowOrShortensRatherThanOverlap() {
        val (slots, texts) = layOut(320f, 1f, List(HOURS) { 12.24f }, mps)

        assertEquals(listOf("3.4"), texts.map { it.text }.distinct())
        // Each text sits beside its own arrow: right of it, but left of it at the edge.
        texts.zip(slots).forEach { (text, slot) ->
            val width = 3 * DIGIT_WIDTH_EM * FONT_SIZE_SP
            val right = text.left == slot.centerX + ARROW / 2f + GAP
            val left = text.left + width == slot.centerX - ARROW / 2f - GAP
            assertTrue(right || left, "$text $slot")
        }
        assertTrue(texts.first().left > slots.first().centerX)
        assertTrue(texts.last().left < slots.last().centerX)

        // Two-digit m/s at font scale 1.3: the last two texts go left of their arrows, the one before them
        // stays right of its arrow in whole units instead of moving left too; the first keep their decimal.
        val (scaledSlots, scaled) = layOut(320f, 1.3f, List(HOURS) { 45f }, mps)
        assertEquals(listOf("12.5", "12.5", "13", "13", "13"), scaled.map { it.text })
        assertEquals(
            listOf(true, true, true, false, false),
            scaled.zip(scaledSlots).map { (text, slot) -> text.left > slot.centerX },
        )
    }

    @Test
    fun theCalmWordGivesWayToZeroWhereItDoesNotFit() {
        val (_, texts) = layOut(320f, 1.3f, List(HOURS) { 0.4f }, kmh, calmWord = "Stille")

        assertEquals("0", texts.last().text)
    }

    private companion object {
        const val HOURS = 17
        const val ARROW = 10f
        const val GAP = 2f
        const val FONT_SIZE_SP = 10f
        const val DIGIT_WIDTH_EM = 0.6f
        const val EPSILON = 0.001f
    }

    @Test
    fun theGustOfTheTappedHourShowsInTheChosenUnit() {
        val gusty = WindSurfaceSample(14, speedKmh = 12f, directionDeg = 330f, gustKmh = 33f)

        assertEquals("gusts 33 km/h", windGustTooltipValue(gusty, kmh, "gusts"))
        assertEquals("gusts 9.2 m/s", windGustTooltipValue(gusty, mps, "gusts"))
        assertEquals("Böen 18 kt", windGustTooltipValue(gusty, UnitPreset.AVIATION.resolveDisplayUnits(), "Böen"))
        assertEquals("gusts 21 mph", windGustTooltipValue(gusty, UnitPreset.IMPERIAL.resolveDisplayUnits(), "gusts"))
    }

    @Test
    fun anHourWithoutAGustShowsADashAndAHatchedStrip() {
        val withoutGust = sample(speedKmh = 12f, directionDeg = 330f)

        assertEquals("gusts $WIND_SURFACE_NO_VALUE", windGustTooltipValue(withoutGust, kmh, "gusts"))
        assertEquals("gusts $WIND_SURFACE_NO_VALUE", windGustTooltipValue(null, kmh, "gusts"))
        assertEquals(null, windGustStripColor(withoutGust.gustKmh))
    }

    @Test
    fun aForecastWithoutAnyGustDrawsNoStrip() {
        // Saved before gusts were requested, or from a model without them: the chart keeps its old height.
        val noGusts = listOf(9, 12, 15).map { WindSurfaceSample(it, speedKmh = 12f, directionDeg = 330f) }
        assertFalse(hasWindGustStrip(noGusts))
        assertFalse(hasWindGustStrip(emptyList()))
    }

    @Test
    fun aForecastWithSomeGustsDrawsTheStripAndHatchesOnlyTheHoursWithoutOne() {
        val partly = listOf(
            WindSurfaceSample(9, speedKmh = 8f, directionDeg = 300f, gustKmh = 18f),
            WindSurfaceSample(12, speedKmh = 12f, directionDeg = 330f),
            WindSurfaceSample(15, speedKmh = 15f, directionDeg = 340f, gustKmh = 31.7f),
        )
        assertTrue(hasWindGustStrip(partly))
        val colors = partly.map { windGustStripColor(it.gustKmh) }
        assertEquals(listOf(true, false, true), colors.map { it != null })
    }

    @Test
    fun theGustStripUsesTheWindColorScaleOfTheChart() {
        assertEquals(windSpeedColor(33f).copy(alpha = WIND_GUST_STRIP_ALPHA), windGustStripColor(33f))
        // Calm gusts are the blue of the scale start, gusts above the scale the red of its maximum.
        assertEquals(windSpeedColor(0f).copy(alpha = WIND_GUST_STRIP_ALPHA), windGustStripColor(0f))
        assertEquals(windGustStripColor(WIND_SPEED_COLOR_SCALE_MAX_KMH), windGustStripColor(95f))
        // A gust of 33 km/h is not drawn like the 12 km/h mean wind beside it.
        assertTrue(windGustStripColor(33f) != windGustStripColor(12f))
        val gust = requireNotNull(windGustStripColor(33f))
        assertTrue(gust.green > gust.blue, "33 km/h lies between the green and the yellow of the scale: $gust")
    }
}
