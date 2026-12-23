package com.cloudbasepredictor.ui.text

import com.cloudbasepredictor.data.language.AppLanguage
import com.cloudbasepredictor.ui.screens.forecast.HELP_UNIT_PLACEHOLDER
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test
import org.w3c.dom.Element

/** The help names the units chosen in Settings, so no translation may name a fixed one. */
class TranslatedHelpUnitsTest {
    @Test
    fun helpNamesTheChosenUnitInEveryLanguage() {
        val files = File("src/main/res").listFiles().orEmpty()
            .filter { it.name.startsWith("values") }
            .map { File(it, "strings.xml") }
            .filter(File::exists)
        assertEquals(AppLanguage.entries.size - 1, files.size)

        files.forEach { file ->
            listOf("help_thermic_summary", "help_wind_summary").forEach { name ->
                val text = file.string(name)
                val message = "$name in ${file.parentFile?.name}: $text"
                assertEquals(message, 1, text.split(HELP_UNIT_PLACEHOLDER).size - 1)
                assertFalse(message, FIXED_UNIT.containsMatchIn(text))
            }
        }
    }

    private fun File.string(name: String): String {
        val elements = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(this)
            .getElementsByTagName("string")
        return (0 until elements.length).map { elements.item(it) as Element }
            .single { it.getAttribute("name") == name }
            .textContent
    }

    private companion object {
        val FIXED_UNIT = Regex("[a-zа-яა-ჰก-๙]+\\.?/[a-zа-яა-ჰก-๙]+", RegexOption.IGNORE_CASE)
    }
}
