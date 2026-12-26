package com.cloudbasepredictor.ui.screens.forecast

import com.cloudbasepredictor.domain.foehn.FoehnSignal
import com.cloudbasepredictor.ui.preview.ForecastFoehnPreviewData
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull

/** The previews show what they name: numbers at the preview place, the word alone far north of the ridge. */
class ForecastFoehnPreviewDataTest {
    @Test
    fun thePreviewPlaceHasDangerousFoehnWithItsNumbers() {
        assertEquals(FoehnSignal.STRONG, ForecastFoehnPreviewData.foehn.selectedDayMark)
        assertNotNull(ForecastFoehnPreviewData.foehn.selectedDayProbability)
        assertNotNull(ForecastFoehnPreviewData.dayChips.first().foehnTenths)
    }

    @Test
    fun southTyrolHasDryNorthFoehnWithNumbers() {
        assertEquals(FoehnSignal.LIKELY, ForecastFoehnPreviewData.southTyrolFoehn.selectedDayMark)
        assertNotNull(ForecastFoehnPreviewData.southTyrolFoehn.selectedDayProbability)
    }

    @Test
    fun farNorthHasLevelsWithoutNumbers() {
        val brauneck = ForecastFoehnPreviewData.farNorthFoehn
        assertNotNull(brauneck.selectedDayMark)
        assertNull(brauneck.selectedDayProbability)
        assertFalse(brauneck.hasNumber)
    }
}
