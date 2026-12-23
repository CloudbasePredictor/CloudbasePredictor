package com.cloudbasepredictor.data.forecast

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class ForecastDaySelectionTest {
    @Test
    fun selectedDateMovesTowardsTodayAndEndsThere() {
        val today = listOf("2026-02-27", "2026-02-28", "2026-03-01", "2026-03-02")
        assertEquals(listOf(2, 1, 0, 0), today.map { selectedDayIndex("2026-03-01", it) })
        assertEquals(0, selectedDayIndex(null, "2026-03-01"))
        assertEquals(0, selectedDayIndex("Saturday", "2026-03-01"))
    }

    @Test
    fun dateAfterCrossesTheMonth() {
        assertEquals("2026-03-01", isoDateAfter("2026-02-27", 2))
        assertNull(isoDateAfter("2026-02-30", 1))
    }
}
