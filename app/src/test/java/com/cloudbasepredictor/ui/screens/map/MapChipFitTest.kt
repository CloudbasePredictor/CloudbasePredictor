package com.cloudbasepredictor.ui.screens.map

import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * Names 60, 50 and 80 dp wide: with their icons the chips take 340 dp, with the star alone 282 dp and,
 * without the other icons, 238 dp, each with two gaps of 6 dp.
 */
class MapChipFitTest {
    private val names = listOf(60.dp, 50.dp, 80.dp)

    @Test
    fun aWideRow_showsEveryChipWithItsIconAndName() {
        assertEquals(MapChipFit.FULL, mapChipFit(340.dp, names))
    }

    @Test
    fun aNarrowerRow_showsTheStarAloneFirst() {
        assertEquals(MapChipFit.STAR, mapChipFit(339.dp, names))
        assertEquals(MapChipFit.STAR, mapChipFit(282.dp, names))
    }

    @Test
    fun aPhoneRowTooNarrowForTheIcons_dropsThemFromTheOtherChips() {
        assertEquals(MapChipFit.TEXT, mapChipFit(281.dp, names))
        assertEquals(MapChipFit.TEXT, mapChipFit(238.dp, names))
    }

    @Test
    fun aRowTooNarrowEvenForTheNames_scrolls() {
        assertEquals(MapChipFit.SCROLL, mapChipFit(237.dp, names))
    }
}
