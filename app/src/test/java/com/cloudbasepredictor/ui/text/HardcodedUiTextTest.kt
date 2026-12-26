package com.cloudbasepredictor.ui.text

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Finds words written directly in the UI sources instead of the string resources.
 *
 * Identifiers with a separator, such as "map_close_button" or a URL, pass. A literal that is no UI text, but looks
 * like one, goes to [NOT_TRANSLATED].
 */
class HardcodedUiTextTest {
    @Test
    fun uiSourcesHoldNoTextOfTheirOwn() {
        val files = UI_SOURCES.flatMap { root -> File(root).walk().filter { it.extension == "kt" } }
            .filterNot { it.parentFile?.name == "preview" || it.name in SKIPPED_FILES }
        assertTrue("Only ${files.size} UI sources found", files.size > MIN_FILES)

        val found = files.flatMap { file -> textsIn(file.readText()).map { "${file.name}: $it" } }

        assertEquals("Move these texts to the string resources", emptyList<String>(), found)
    }

    @Test
    fun recognizesTextAndIgnoresIdentifiers() {
        val source = """
            const val TAG = "map_close_button"
            Text("Theme")
            append("${'$'}{strings.parcel} hPa")
            text = "best ${'$'}{best.joinToString(", ")}; possible"
            Timber.w("Unable to load %s", name(1))
            val start = "calm" // "a comment"
            @Preview
            Text("Only in a preview")
        """.trimIndent()

        assertEquals(listOf("Theme", "best ; possible", "calm"), textsIn(source))
    }

    private fun textsIn(source: String): List<String> {
        val code = source.lineSequence().takeWhile { !it.startsWith("@Preview") }
            .filterNot { it.startsWith("import ") }
            .joinToString("\n")
            .replace(RAW_STRING, "")
            .replace("'\"'", "")
            .replace(BLOCK_COMMENT, "")
            .replace(LINE_COMMENT, "")
            .replace(TEMPLATE, "")
            .replace(TEMPLATE, "")
            .withoutCalls()
        return LITERAL.findAll(code).map { it.groupValues[1] }
            .filter { WORD.containsMatchIn(it) && !IDENTIFIER.matches(it) && it.trim() !in NOT_TRANSLATED }
            .toList()
    }

    /** Drops log messages, failed checks and annotations together with their arguments. */
    private fun String.withoutCalls(): String {
        var code = this
        while (true) {
            val start = NON_UI_CALL.find(code)?.range ?: return code
            var depth = 1
            var end = start.last + 1
            while (depth > 0 && end < code.length) {
                if (code[end] == '(') depth++
                if (code[end] == ')') depth--
                end++
            }
            code = code.removeRange(start.first, end)
        }
    }

    private companion object {
        const val MIN_FILES = 40
        val UI_SOURCES = listOf(
            "src/main/java/com/cloudbasepredictor/ui",
            "../shared/src/commonMain/kotlin/com/cloudbasepredictor/ui",
        )

        /** Routes, test tags, map sources with their fixed attribution, and English defaults that Android replaces. */
        val SKIPPED_FILES = setOf(
            "TopLevelDestination.kt",
            "ForecastTestTags.kt",
            "MapLayerStyle.kt",
            "EnglishForecastTexts.kt",
            "EnglishForecastFoehnStrings.kt",
        )

        /** Settled abbreviations, formats, data keys and the chart states that screen readers speak in English. */
        val NOT_TRANSLATED = setOf(
            "CCL", "CAPE", "CIN", "PBL", "hPa", "- hPa",
            "EEE", "dMMM", "UTC", "dd.MM.yyyy h:mma",
            "name", "placeId", "launchSiteId", "debug", "release", "package",
            "cursor", "idle", "pinned", "tracking", "tnum",
            "Legacy forecast route restored without placeLocation",
            "Invalid forecast placeLocation route argument:",
            "Both panes are closed",
            "placeholderT:00",
            "ICON · open-meteo.com",
        )

        val RAW_STRING = Regex("\"\"\".*?\"\"\"", RegexOption.DOT_MATCHES_ALL)
        val BLOCK_COMMENT = Regex("/\\*.*?\\*/", RegexOption.DOT_MATCHES_ALL)
        val LINE_COMMENT = Regex("(?<!:)//.*")
        val TEMPLATE = Regex("\\$\\{[^{}]*\\}|\\$\\w+")
        val NON_UI_CALL = Regex("(Timber\\.\\w+|require|check|@\\w+(:\\w+)?)\\(")
        val LITERAL = Regex("\"((?:[^\"\\\\\\n]|\\\\.)*)\"")
        val WORD = Regex("\\p{L}{3}")
        val IDENTIFIER = Regex("(?=.*[-_/{])\\S+")
    }
}
