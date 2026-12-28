package com.cloudbasepredictor.model

import kotlin.test.Test
import kotlin.test.assertEquals

class ManualFavoriteInputTest {
    @Test
    fun parseManualFavoriteInput_acceptsDecimalDegrees() {
        val input = validInput(name = "Zurich", coordinates = "47.3769, 8.5417")

        assertEquals("Zurich", input.name)
        assertEquals(47.3769, input.latitude, 0.0000001)
        assertEquals(8.5417, input.longitude, 0.0000001)
    }

    @Test
    fun parseManualFavoriteInput_acceptsDecimalCommaCoordinates() {
        val input = validInput(name = "Kronplatz", coordinates = "46,7399 11,9573")

        assertEquals(46.7399, input.latitude, 0.0000001)
        assertEquals(11.9573, input.longitude, 0.0000001)
    }

    @Test
    fun parseManualFavoriteInput_acceptsLabelledCoordinatesWithExtraNumbers() {
        val input = validInput(name = "Annecy", coordinates = "lat=45.8992 lon=6.1294 altitude=447")

        assertEquals(45.8992, input.latitude, 0.0000001)
        assertEquals(6.1294, input.longitude, 0.0000001)
    }

    @Test
    fun parseManualFavoriteInput_acceptsCardinalDirectionCoordinates() {
        val input = validInput(name = "Cape Town", coordinates = "33.9249 S, 18.4241 E")

        assertEquals(-33.9249, input.latitude, 0.0000001)
        assertEquals(18.4241, input.longitude, 0.0000001)
    }

    @Test
    fun parseManualFavoriteInput_acceptsDmsCoordinates() {
        val input = validInput(name = "Zurich", coordinates = "47 22 36.8 N 8 32 30.1 E")

        assertEquals(47.3768889, input.latitude, 0.0000001)
        assertEquals(8.5416944, input.longitude, 0.0000001)
    }

    @Test
    fun parseManualFavoriteInput_acceptsReversedCardinalOrder() {
        val input = validInput(name = "Zurich", coordinates = "E 8.5417 N 47.3769")

        assertEquals(47.3769, input.latitude, 0.0000001)
        assertEquals(8.5417, input.longitude, 0.0000001)
    }

    @Test
    fun parseManualFavoriteInput_normalizesNameWhitespace() {
        val input = validInput(name = "  Brauneck   South  ", coordinates = "47.6468, 11.5216")

        assertEquals("Brauneck South", input.name)
    }

    @Test
    fun parseManualFavoriteInput_rejectsBlankName() {
        assertEquals(
            ManualFavoriteInputError.BLANK_NAME,
            invalidInput(name = " ", coordinates = "47.3769, 8.5417"),
        )
    }

    @Test
    fun parseManualFavoriteInput_rejectsBlankCoordinates() {
        assertEquals(
            ManualFavoriteInputError.BLANK_COORDINATES,
            invalidInput(name = "Zurich", coordinates = " "),
        )
    }

    @Test
    fun parseManualFavoriteInput_rejectsAmbiguousCoordinates() {
        assertEquals(
            ManualFavoriteInputError.COORDINATES_FORMAT,
            invalidInput(name = "Zurich", coordinates = "47.3769, 8.5417, 1200"),
        )
    }

    @Test
    fun parseManualFavoriteInput_rejectsLatitudeOutOfRange() {
        assertEquals(
            ManualFavoriteInputError.LATITUDE_OUT_OF_RANGE,
            invalidInput(name = "Invalid", coordinates = "91.0, 8.5417"),
        )
    }

    @Test
    fun parseManualFavoriteInput_rejectsLongitudeOutOfRange() {
        assertEquals(
            ManualFavoriteInputError.LONGITUDE_OUT_OF_RANGE,
            invalidInput(name = "Invalid", coordinates = "47.3769, 181.0"),
        )
    }

    @Test
    fun toSavedPlace_usesCoordinateIdAndManualName() {
        val place = validInput(name = "Manual Zurich", coordinates = "47.37694, 8.54173").toSavedPlace()

        assertEquals("place:47.3769:8.5417", place.id)
        assertEquals("Manual Zurich", place.name)
        assertEquals(true, place.isFavorite)
    }

    /** Both apps call this parser, so the table holds for the dialog on Android and for the form on the web. */
    @Test
    fun parseManualFavoriteInput_readsEveryNotation() {
        val expected = mapOf(
            // A decimal point somewhere: every comma separates.
            "47,8.5" to (47.0 to 8.5),
            "46,7.9" to (46.0 to 7.9),
            "47.5,8" to (47.5 to 8.0),
            "47.5,11.5" to (47.5 to 11.5),
            "47.5, 11.5" to (47.5 to 11.5),
            "47.5 11.5" to (47.5 to 11.5),
            "47.5; 11.5" to (47.5 to 11.5),
            "-47,-8.5" to (-47.0 to -8.5),
            // Decimal commas.
            "47,5 11,5" to (47.5 to 11.5),
            "47,5, 11,5" to (47.5 to 11.5),
            "47,5; 11,5" to (47.5 to 11.5),
            "47,5;11,5" to (47.5 to 11.5),
            "47,5,11,5" to (47.5 to 11.5),
            "-47,5,-11,5" to (-47.5 to -11.5),
            "47, 8,5" to (47.0 to 8.5),
            "47,8 5" to (47.8 to 5.0),
            // Whole degrees.
            "47 8" to (47.0 to 8.0),
            "47, 8" to (47.0 to 8.0),
            "47,-8" to (47.0 to -8.0),
            // Labels.
            "lat=47,lon=8.5" to (47.0 to 8.5),
            "lat=47,5 lon=11,5" to (47.5 to 11.5),
            "Latitude: 47.5, Longitude: 11.5" to (47.5 to 11.5),
            // Directions, also with minutes and seconds.
            "47.5N,11.5E" to (47.5 to 11.5),
            "47,5 N 11,5 E" to (47.5 to 11.5),
            "47,5N,11,5E" to (47.5 to 11.5),
            "N47.5,E11.5" to (47.5 to 11.5),
            "S 47,5 W 11,5" to (-47.5 to -11.5),
            "47°30'N 11°30'E" to (47.5 to 11.5),
            "47°30'N,11°30.0'E" to (47.5 to 11.5),
            "47° 30,0' N, 11° 30,0' E" to (47.5 to 11.5),
            "47°30'36.0\"N 11°30'36.0\"E" to (47.51 to 11.51),
            "47°30'36,0\"N 11°30'36,0\"E" to (47.51 to 11.51),
        )

        assertReads(expected)
    }

    @Test
    fun parseManualFavoriteInput_readsOnlyTheCoordinates() = assertReads(
        mapOf(
            // A decimal comma beside a letter stays one, whatever stands elsewhere.
            "47,5 N 11.5 E" to (47.5 to 11.5),
            "47.5 N 11,5 E" to (47.5 to 11.5),
            "N 47,5 E 11.5" to (47.5 to 11.5),
            "lat 47,8 lon 8.5" to (47.8 to 8.5),
            "47,5N, 11,5E (1.850 m)" to (47.5 to 11.5),
            "47,38 N 8,54 E, 1.200 m" to (47.38 to 8.54),
            "lat=45.8992,lon=6.1294,447" to (45.8992 to 6.1294),
            "lat=45,8992,lon=6,1294,447" to (45.8992 to 6.1294),
            "lat=47,5 lon=11,5 alt=1.200" to (47.5 to 11.5),
            "lat 47.5 lon 11.5 28.12.2026" to (47.5 to 11.5),
            "47.5N 11.5E 28.12.2026" to (47.5 to 11.5),
            "47.5N 11.5E 2026-12-28" to (47.5 to 11.5),
            "(47,5,11,5)" to (47.5 to 11.5),
            "47,3769,8,5417 Zurich" to (47.3769 to 8.5417),
            "47,3769,8,5417." to (47.3769 to 8.5417),
            "47.3769,8.5417 Wien" to (47.3769 to 8.5417),
            "N 47.3769,8.5417 E" to (47.3769 to 8.5417),
        ),
    )

    @Test
    fun parseManualFavoriteInput_readsEveryMinus_andKeepsTheHalfOfTheGlobe() = assertReads(
        mapOf(
            "\u221233.92, \u221218.42" to (-33.92 to -18.42),
            "\u201333,92; \u201418,42" to (-33.92 to -18.42),
            "lat=\u221233.92 lon=18.42" to (-33.92 to 18.42),
            "-33.92-18.42" to (-33.92 to -18.42),
            "+47.5\u221211.5" to (47.5 to -11.5),
            // A dash with a space on each side separates the numbers.
            "47.5 \u2013 11.5" to (47.5 to 11.5),
            "47.5 - 11.5" to (47.5 to 11.5),
            "Brauneck - 47.5, 11.5" to (47.5 to 11.5),
            "47.5N-11.5E" to (47.5 to 11.5),
            "33.92 South 18.42 West" to (-33.92 to -18.42),
            "33.92 deg S 18.42 deg E" to (-33.92 to 18.42),
            "lat 33.92 S lon 18.42 W" to (-33.92 to -18.42),
        ),
    )

    @Test
    fun parseManualFavoriteInput_refusesWhatCanBeReadInTwoWays() {
        val texts = listOf(
            "47,8", "47,8,5", "-47,8,5", "47,5,11,5,2", "47,22,36 N 8,32,30 E",
            "47.5,11,5", "47.5 11,5", "47,5 11.5", "47.8.5", "47,8 (1.850 m)", "lat 47.5 lon 11,447",
            // Beside directions a comma never parts degrees from minutes, and an altitude is no minute.
            "47,38.5 N 8,32.5 E", "N 47,8.5 E", "N 47.5 E 11,447", "N 47.5 E 11, 30 m", "N 47.5 30 E 11.5 30",
            "lat 47 30 lon 11 30",
            // A dash that can be a minus or a separator, a minus on its own, half of a number.
            "47.5-11.5", "47.5\u201311.5", "-33.92\u201318.42", "- 33.92, - 18.42", "47.5 \u2212 11.5",
            "lat - 33.92 lon 18.42", ".5, 11.5",
            // Two halves of the globe.
            "47.5N, -11.5E", "S 33.92, 18.42 W", "33.92, 18.42 W", "lon, lat: 11.5, 47.5",
        )

        assertEquals(
            texts.associateWith { ManualFavoriteInputError.COORDINATES_FORMAT.name },
            texts.associateWith(::read),
        )
    }

    private fun assertReads(expected: Map<String, Pair<Double, Double>>) = assertEquals(
        expected.mapValues { (_, point) -> rounded(point.first, point.second) },
        expected.mapValues { (text, _) -> read(text) },
    )

    /** The point of [coordinates], or the name of the error. */
    private fun read(coordinates: String): String =
        when (val result = parseManualFavoriteInput(name = "Place", coordinates = coordinates)) {
            is ManualFavoriteInputResult.Valid -> rounded(result.input.latitude, result.input.longitude)
            is ManualFavoriteInputResult.Invalid -> result.error.name
        }

    private fun rounded(latitude: Double, longitude: Double): String =
        SavedPlace.fromCoordinates(latitude, longitude).name

    private fun validInput(name: String, coordinates: String): ManualFavoriteInput {
        val result = parseManualFavoriteInput(name = name, coordinates = coordinates)
        return (result as ManualFavoriteInputResult.Valid).input
    }

    private fun invalidInput(name: String, coordinates: String): ManualFavoriteInputError {
        val result = parseManualFavoriteInput(name = name, coordinates = coordinates)
        return (result as ManualFavoriteInputResult.Invalid).error
    }
}
