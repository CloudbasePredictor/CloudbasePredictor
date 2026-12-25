package com.cloudbasepredictor.ui.screens.forecast

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** Widths close to those of English with Roboto at font scale 1; the rule, not the fonts, is under test. */
class ForecastHeaderLayoutTest {
    private fun widths(
        available: Float,
        nameMin: Float = 90f,
        placeButtons: Int = 2,
        age: Float = 0f,
        labelScale: Float = 1f,
    ) = ForecastHeaderWidths(
        available = available,
        placeButtons = placeButtons,
        nameMin = nameMin,
        viewSegments = mapOf(
            ForecastViewLabels.BESIDE to 92f * labelScale,
            ForecastViewLabels.UNDER to 56f * labelScale,
            ForecastViewLabels.UNDER_SMALL to 50f * labelScale,
            ForecastViewLabels.NONE to 48f,
        ),
        modelButton = mapOf(ForecastModelLabel.FULL to 134f, ForecastModelLabel.SHORT to 66f),
        caption = 76f,
        captionWithBy = 89f,
        age = age,
    )

    @Test
    fun phonesStackThePlaceAboveTheViews() {
        listOf(320f, 360f, 412f, 442f).forEach { width ->
            val arrangement = forecastHeaderArrangement(widths(width))
            assertFalse(arrangement.isOneRow, "$width dp")
            assertFalse(arrangement.isNameOnOwnLine, "$width dp")
        }
    }

    @Test
    fun phonesShortenTheModelAndKeepHelpInThePlaceRow() {
        val narrow = forecastHeaderArrangement(widths(320f))
        assertTrue(narrow.isHelpInHeader)
        assertEquals(ForecastModelLabel.SHORT, narrow.modelLabel)

        val phone = forecastHeaderArrangement(widths(360f))
        assertTrue(phone.isHelpInHeader)
        assertEquals(ForecastModelLabel.SHORT, phone.modelLabel)
        assertEquals(ForecastViewLabels.UNDER, phone.viewLabels)

        val foldable = forecastHeaderArrangement(widths(442f))
        assertEquals(ForecastModelLabel.FULL, foldable.modelLabel)
    }

    @Test
    fun inTwoRowsANameWithoutRoomBesideHelpGetsItsOwnLine() {
        // 320 dp less star, help, refresh and map leave 128 dp for the name.
        assertFalse(forecastHeaderArrangement(widths(320f, nameMin = 128f)).isNameOnOwnLine)
        val medium = forecastHeaderArrangement(widths(320f, nameMin = 130f))
        assertTrue(medium.isNameOnOwnLine)
        assertTrue(medium.isHelpInHeader)

        // 360 dp less the header padding, as it comes back from pixels.
        assertFalse(forecastHeaderArrangement(widths(351.4f, nameMin = 159f)).isNameOnOwnLine)
        assertTrue(forecastHeaderArrangement(widths(351.4f, nameMin = 160f)).isNameOnOwnLine)
    }

    @Test
    fun wideWindowsHaveOneRowWithNamesBesideTheIcons() {
        val desktop = forecastHeaderArrangement(widths(1000f, placeButtons = 2))
        assertTrue(desktop.isOneRow)
        assertTrue(desktop.isHelpInHeader)
        assertEquals(ForecastViewLabels.BESIDE, desktop.viewLabels)
        assertEquals(ForecastModelLabel.FULL, desktop.modelLabel)

        val tablet = forecastHeaderArrangement(widths(700f))
        assertTrue(tablet.isOneRow)
        assertEquals(ForecastViewLabels.UNDER, tablet.viewLabels)
    }

    @Test
    fun aNameThatDoesNotFitGetsItsOwnLineAndLeavesHelpInTheRow() {
        val arrangement = forecastHeaderArrangement(widths(320f, nameMin = 200f))
        assertTrue(arrangement.isNameOnOwnLine)
        assertTrue(arrangement.isHelpInHeader)
    }

    @Test
    fun largeFontsGiveUpTheViewNamesBeforeTheViewsGetTooSmall() {
        val arrangement = forecastHeaderArrangement(widths(320f, labelScale = 1.6f))
        assertEquals(ForecastViewLabels.NONE, arrangement.viewLabels)
        assertEquals(ForecastModelLabel.SHORT, arrangement.modelLabel)
    }

    @Test
    fun byTakesOnlyTheWidthNothingElseNeeds() {
        // Every step is the same with and without "by": the width it needs is never taken from the views.
        (320..1200).forEach { width ->
            val withBy = widths(width.toFloat())
            val withoutBy = withBy.copy(captionWithBy = withBy.caption)
            val arrangement = forecastHeaderArrangement(withBy)
            assertEquals(forecastHeaderArrangement(withoutBy).copy(showsBy = arrangement.showsBy), arrangement)
            if (arrangement.showsBy && !arrangement.isOneRow) {
                val views = withBy.viewSegments.getValue(arrangement.viewLabels) * 4
                assertTrue(views + HEADER_GAP_DP + withBy.blockWidth(arrangement) <= width, "$width dp")
            }
        }
    }

    @Test
    fun theCaptionNeverMakesTheBlockWiderThanTheViewsLeave() {
        val tight = widths(320f, labelScale = 2f).copy(caption = 150f, captionWithBy = 180f, fixedCaption = 76f)
        val arrangement = forecastHeaderArrangement(tight)
        assertFalse(arrangement.captionScales)
        assertTrue(tight.blockWidth(arrangement) <= 320f - 4 * HEADER_CONTROL_DP - HEADER_GAP_DP)
    }

    @Test
    fun anOutdatedAgeCountsAsALineUnderTheModelButton() {
        val fresh = forecastHeaderArrangement(widths(412f))
        val outdated = forecastHeaderArrangement(widths(412f, age = 60f))
        assertEquals(fresh, outdated)
        assertEquals(widths(412f).blockWidth(fresh), widths(412f, age = 60f).blockWidth(outdated))

        // Wider than the source line, it widens the block and takes the steps a long source line would.
        val desktop = widths(1000f)
        val longAge = desktop.copy(age = 300f)
        assertEquals(300f, longAge.blockWidth(forecastHeaderArrangement(longAge)))
        assertEquals(
            forecastHeaderArrangement(desktop.copy(caption = 300f, captionWithBy = 300f)).copy(showsBy = false),
            forecastHeaderArrangement(longAge).copy(showsBy = false),
        )
    }
}
