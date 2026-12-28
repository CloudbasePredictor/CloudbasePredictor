package com.cloudbasepredictor.ui.text

import com.cloudbasepredictor.data.language.AppLanguage
import com.cloudbasepredictor.ui.screens.forecast.HELP_SUMMIT_ERROR_PLACEHOLDER
import com.cloudbasepredictor.ui.screens.forecast.HELP_TYPICAL_ERROR_PLACEHOLDER
import com.cloudbasepredictor.ui.screens.forecast.HELP_UNIT_PLACEHOLDER
import com.cloudbasepredictor.ui.screens.forecast.HELP_WINTER_ERROR_PLACEHOLDER
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.w3c.dom.Element

class TranslatedHelpTest {
    /** The units are chosen in Settings, so no translation may name a fixed one. */
    @Test
    fun helpNamesTheChosenUnitInEveryLanguage() {
        translations().forEach { file ->
            listOf("help_thermic_summary", "help_wind_summary").forEach { name ->
                val text = file.string(name)
                val message = "$name in ${file.parentFile?.name}: $text"
                assertEquals(message, 1, text.split(HELP_UNIT_PLACEHOLDER).size - 1)
                assertFalse(message, FIXED_UNIT.containsMatchIn(text))
            }
            val deviation = file.string("help_thermic_typical_deviation")
            listOf(HELP_TYPICAL_ERROR_PLACEHOLDER, HELP_SUMMIT_ERROR_PLACEHOLDER, HELP_WINTER_ERROR_PLACEHOLDER)
                .forEach { assertEquals(deviation, 1, deviation.split(it).size - 1) }
        }
    }

    @Test
    fun cloudHelpExplainsTheCaptionsOfTheChart() {
        translations().forEach { file ->
            val layers = listOf("high", "mid", "low").joinToString(" / ") { file.string("chart_cloud_$it") }
            val message = file.parentFile?.name
            assertTrue(message, file.string("help_cloud_legend_layers").startsWith(layers))
            val rain = file.string("help_cloud_legend_rain")
            assertTrue(message, rain.startsWith(file.string("chart_rain")))
            // The chart shows the amount as a bare number.
            assertTrue("$message: $rain", "mm" in rain)
        }
    }

    /** On a screen of 320 dp the panel of the thermic chart holds this many characters of its fixed-width font. */
    @Test
    fun limitOfTheThermalIsALabelWithItsReasonAndFitsThePanel() {
        translations().forEach { file ->
            val limit = file.string("chart_limit")
            val confidences = listOf("high", "medium", "low").map { file.string("chart_confidence_$it") }
            val reasons = LIMIT_REASONS.map { file.string("chart_limit_$it") }
            val longest = "${file.string("chart_confidence")} ${confidences.maxBy(String::length)}  " +
                "$limit ${reasons.maxBy(String::length)}"
            assertTrue("${file.parentFile?.name}: $limit", limit.last() in ":：")
            assertTrue("${file.parentFile?.name}: $longest", longest.drawnLength() <= PANEL_CHARACTERS)
        }
    }

    /** The gust strip is named in the altitude axis column, 52 dp wide, which holds 10 characters at 8 sp. */
    @Test
    fun gustLabelFitsTheAxisColumnAndHelpExplainsTheStrip() {
        translations().forEach { file ->
            val gusts = file.string("chart_wind_gusts")
            val message = "${file.parentFile?.name}: $gusts"
            assertTrue(message, gusts.isNotBlank() && gusts.drawnLength() <= GUST_LABEL_CHARACTERS)
            assertTrue(message, file.string("help_wind_gusts").contains("10 m"))
        }
    }

    /** Thai marks above and below a letter take no width. */
    private fun String.drawnLength(): Int = count { it.category != CharCategory.NON_SPACING_MARK }

    private fun translations(): List<File> {
        val files = File("src/main/res").listFiles().orEmpty()
            .filter { it.name.startsWith("values") }
            .map { File(it, "strings.xml") }
            .filter(File::exists)
        assertEquals(AppLanguage.entries.size - 1, files.size)
        return files
    }

    private fun File.string(name: String): String {
        val elements = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(this)
            .getElementsByTagName("string")
        return (0 until elements.length).map { elements.item(it) as Element }
            .single { it.getAttribute("name") == name }
            .textContent
    }

    private companion object {
        const val PANEL_CHARACTERS = 37
        const val GUST_LABEL_CHARACTERS = 10
        val LIMIT_REASONS = listOf(
            "heating", "inversion", "cloud_base", "profile_top", "rain", "weak_sun", "wind_shear", "missing_data",
        )
        val FIXED_UNIT = Regex("[a-zа-яა-ჰก-๙]+\\.?/[a-zа-яა-ჰก-๙]+", RegexOption.IGNORE_CASE)
    }
}
