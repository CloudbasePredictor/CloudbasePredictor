package com.cloudbasepredictor.web.map

import kotlinx.browser.document
import org.w3c.dom.HTMLInputElement
import org.w3c.dom.events.Event
import kotlin.test.Test
import kotlin.test.assertEquals

class WebUnderstoodCoordinatesTest {
    private val input = document.createElement("input") as HTMLInputElement
    private val understood = WebUnderstoodCoordinates(input)

    @Test
    fun theLineFollowsTheText() {
        val shown = listOf("33.92", "33.92 S 18.42 W", "33.92 South 18.42 West", "33.92, 18.42, 7").map { text ->
            input.value = text
            input.dispatchEvent(Event("input"))
            understood.line.textContent
        }

        assertEquals(listOf("", "33.9200° S, 18.4200° W", "33.9200° N, 18.4200° E", ""), shown)
    }

    @Test
    fun theLineEmptiesWithTheForm() {
        input.value = "47.3769, 8.5417"
        understood.update()
        assertEquals("47.3769° N, 8.5417° E", understood.line.textContent)

        input.value = ""
        understood.update()

        assertEquals("", understood.line.textContent)
    }
}
