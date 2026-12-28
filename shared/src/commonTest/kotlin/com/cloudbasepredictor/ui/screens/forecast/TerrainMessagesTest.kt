package com.cloudbasepredictor.ui.screens.forecast

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class TerrainMessagesTest {
    @Test
    fun saidOnceForAPlaceUntilItsHeightsHadCome() {
        val messages = TerrainMessages()

        assertTrue(messages.tell("a"))
        assertFalse(messages.tell("a"))
        assertTrue(messages.tell("b"))
        messages.forget("a")
        assertTrue(messages.tell("a"))
        assertFalse(messages.tell("b"))
    }
}
