package com.cloudbasepredictor.model

import kotlin.test.Test
import kotlin.test.assertEquals

class UnderstoodCoordinatesTest {
    @Test
    fun showsThePointWithItsHemispheres() = assertShows(
        mapOf(
            "47.3769, 8.5417" to "47.3769° N, 8.5417° E",
            "33.92 N 18.42 W" to "33.9200° N, 18.4200° W",
            "-33.92, 18.42" to "33.9200° S, 18.4200° E",
            "33.92 S, 70.5 W" to "33.9200° S, 70.5000° W",
            "47 22 36.8 N 8 32 30.1 E" to "47.3769° N, 8.5417° E",
            // The parser does not read the words: the line is there to show it.
            "33.92 South 18.42 West" to "33.9200° N, 18.4200° E",
        ),
    )

    @Test
    fun roundsToFourDecimals_andZeroHasNoSouthOrWest() = assertShows(
        mapOf(
            "0, 0" to "0.0000° N, 0.0000° E",
            "-0, -0" to "0.0000° N, 0.0000° E",
            "-0.00004, -0.00004" to "0.0000° N, 0.0000° E",
            "-0.00005, -0.00005" to "0.0001° S, 0.0001° W",
            "47.37694, 8.54176" to "47.3769° N, 8.5418° E",
            "-90, -180" to "90.0000° S, 180.0000° W",
        ),
    )

    @Test
    fun showsNothingWhileThePointIsNotUnderstood() = assertShows(
        listOf("", " ", "33.92", "47,8,5", "91, 8", "47, 181", "somewhere").associateWith { null },
    )

    private fun assertShows(expected: Map<String, String?>) =
        assertEquals(expected, expected.mapValues { (text, _) -> understoodCoordinatesText(text) })
}
