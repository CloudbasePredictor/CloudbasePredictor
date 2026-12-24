package com.cloudbasepredictor.web.i18n

import com.cloudbasepredictor.data.forecast.ForecastAge
import com.cloudbasepredictor.data.forecast.ForecastAgeUnit
import com.cloudbasepredictor.data.units.UnitPreset
import com.cloudbasepredictor.data.units.resolveDisplayUnits
import com.cloudbasepredictor.model.ForecastMode
import com.cloudbasepredictor.model.WeatherCondition
import com.cloudbasepredictor.ui.preview.ForecastPreviewData
import com.cloudbasepredictor.ui.screens.forecast.ForecastHelpStrings
import com.cloudbasepredictor.ui.screens.forecast.forecastHelpSummary
import com.cloudbasepredictor.ui.screens.forecast.thermicTypicalDeviation
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

class WebLanguageTest {
    @Test
    fun fromTag_matchesPrimarySubtagElseEnglish() {
        assertEquals(WebLanguage.GERMAN, WebLanguage.fromTag("de-DE"))
        assertEquals(WebLanguage.ENGLISH, WebLanguage.fromTag("en-US"))
        assertEquals(WebLanguage.RUSSIAN, WebLanguage.fromTag("ru"))
        assertEquals(WebLanguage.ENGLISH, WebLanguage.fromTag("xx"))
        assertEquals(WebLanguage.ENGLISH, WebLanguage.fromTag(null))
    }

    @Test
    fun resolve_systemUsesTagOtherwiseSelf() {
        assertEquals(WebLanguage.FRENCH, WebLanguage.SYSTEM.resolve("fr-CH"))
        assertEquals(WebLanguage.RUSSIAN, WebLanguage.RUSSIAN.resolve("de-DE"))
        assertEquals(WebLanguage.ENGLISH, WebLanguage.SYSTEM.resolve(null))
    }

    @Test
    fun everyLanguageKeepsItsOwnTranslation() {
        assertEquals(germanWebStrings, webStringsFor(WebLanguage.GERMAN))
        assertEquals(georgianWebStrings, webStringsFor(WebLanguage.GEORGIAN))
        assertEquals(thaiWebStrings, webStringsFor(WebLanguage.THAI))
        assertEquals(chineseWebStrings, webStringsFor(WebLanguage.CHINESE))
        assertNotEquals(englishWebStrings, webStringsFor(WebLanguage.GEORGIAN))
        assertNotEquals(englishWebStrings, webStringsFor(WebLanguage.THAI))
        assertNotEquals(englishWebStrings, webStringsFor(WebLanguage.CHINESE))
    }

    // The canvas draws scripts without a loaded font as empty boxes, so such a language must be
    // unreachable from the menu, from a stored choice and from the browser locale.
    @Test
    fun languagesWithoutACanvasFontResolveToEnglishEverywhere() {
        val withoutFont = listOf(WebLanguage.GEORGIAN, WebLanguage.THAI, WebLanguage.CHINESE)

        assertEquals(withoutFont, WebLanguage.entries.filterNot { it.canvasFontAvailable })
        withoutFont.forEach { language ->
            assertFalse(language in WebLanguage.selectable, language.name)
            assertFalse(language in WebLanguage.menuOptions, language.name)
            assertEquals(WebLanguage.ENGLISH, language.resolve("de-DE"), language.name)
            assertEquals(WebLanguage.ENGLISH, WebLanguage.fromTag(language.tag), language.name)
            assertEquals(WebLanguage.ENGLISH, WebLanguage.SYSTEM.resolve(language.tag), language.name)
        }
        assertEquals(WebLanguage.ENGLISH, WebLanguage.SYSTEM.resolve("th-TH"))
        assertEquals(WebLanguage.ENGLISH, WebLanguage.SYSTEM.resolve("zh-Hans-CN"))
    }

    @Test
    fun menuOffersSystemFirstThenEveryLanguageTheCanvasCanDraw() {
        assertEquals(
            listOf(
                WebLanguage.SYSTEM,
                WebLanguage.ENGLISH,
                WebLanguage.GERMAN,
                WebLanguage.SPANISH,
                WebLanguage.FRENCH,
                WebLanguage.PORTUGUESE,
                WebLanguage.RUSSIAN,
            ),
            WebLanguage.menuOptions,
        )
    }

    // Guards the flag in both directions: a language cannot be offered while its translation needs a
    // script the bundled font lacks, and cannot stay hidden once its text is drawable.
    @Test
    fun canvasFontFlagMatchesTheScriptOfEveryTranslation() {
        WebLanguage.entries.filterNot { it == WebLanguage.SYSTEM }.forEach { language ->
            val strings = webStringsFor(language)
            val sample = listOf(
                language.displayName,
                strings.navMap,
                strings.navForecast,
                strings.navSettings,
                strings.navAbout,
                strings.actionSave,
                strings.actionCancel,
                strings.forecast[FORECAST_TODAY],
            ) + strings.forecast.weekdayShort + strings.forecast.monthShort

            assertEquals(
                language.canvasFontAvailable,
                sample.all { it.usesOnlyCanvasFontScripts() },
                language.name,
            )
        }
    }

    @Test
    fun helpIsTranslated() {
        WebLanguage.selectable.forEach { language ->
            val help = webStringsFor(language).forecastHelp
            assertTrue(help.allTexts().all(String::isNotBlank), language.name)
            if (language != WebLanguage.ENGLISH) {
                assertNotEquals(englishForecastHelpStrings.thermicSummary, help.thermicSummary, language.name)
            }
        }
    }

    @Test
    fun helpNamesTheChosenUnitInEveryLanguage() {
        val defaultUnits = listOf("km/h", "км/ч", "m/s", "м/с")
        val units = UnitPreset.IMPERIAL.resolveDisplayUnits()
        val shownUnits = mapOf(
            ForecastMode.THERMIC to units.verticalSpeed.label,
            ForecastMode.WIND to units.windSpeed.label,
        )
        WebLanguage.entries.forEach { language ->
            shownUnits.forEach { (mode, unit) ->
                val state = ForecastPreviewData.stateForMode(mode).copy(displayUnits = units)
                val text = forecastHelpSummary(state, webStringsFor(language).forecastHelp)
                assertTrue(unit in text, "${language.name}: $text")
                assertTrue(defaultUnits.none { it in text }, "${language.name}: $text")
            }
            val deviation = thermicTypicalDeviation(units, webStringsFor(language).forecastHelp)
            listOf("1000–1300 ft", "650–1000 ft", "500–650 ft").forEach { range ->
                assertTrue(range in deviation, "${language.name}: $deviation")
            }
        }
    }

    @Test
    fun cloudHelpExplainsTheCaptionsOfTheChart() {
        WebLanguage.entries.forEach { language ->
            val strings = webStringsFor(language)
            val chart = strings.forecastChart
            val layers = "${chart.cloudHigh} / ${chart.cloudMid} / ${chart.cloudLow}"
            assertTrue(strings.forecastHelp.cloudLegendLayers.startsWith(layers), language.name)
            assertTrue(strings.forecastHelp.cloudLegendRain.startsWith(chart.rain), language.name)
        }
    }

    /** On a screen of 320 dp the panel of the thermic chart holds 37 characters of its fixed-width font. */
    @Test
    fun limitOfTheThermalIsALabelWithItsReasonAndFitsThePanel() {
        WebLanguage.entries.forEach { language ->
            val chart = webStringsFor(language).forecastChart
            val confidence = listOf(chart.confidenceHigh, chart.confidenceMedium, chart.confidenceLow)
                .maxBy(String::length)
            val reason = listOf(
                chart.limitHeating, chart.limitInversion, chart.limitCloudBase, chart.limitProfileTop,
                chart.limitRain, chart.limitWeakSun, chart.limitWindShear, chart.limitMissingData,
            ).maxBy(String::length)
            val longest = "${chart.confidence} $confidence  ${chart.limit} $reason"
            assertTrue(chart.limit.endsWith(":"), "$language: ${chart.limit}")
            assertTrue(longest.length <= 37, "$language: $longest")
        }
    }

    @Test
    fun forecastAgeIsTranslatedAndDrawable() {
        assertEquals("12 h old", englishWebStrings.forecastAge.text(ForecastAge(12, ForecastAgeUnit.HOURS)))
        assertEquals("2 дня назад", russianWebStrings.forecastAge.text(ForecastAge(2, ForecastAgeUnit.DAYS)))
        WebLanguage.selectable.forEach { language ->
            val strings = webStringsFor(language)
            val texts = ForecastAgeUnit.entries.map { strings.forecastAge.text(ForecastAge(3, it)) } +
                listOf(strings.forecastAge.outdated, strings.couldNotRefresh, strings.couldNotRefreshOffline)
            assertTrue(texts.none { '{' in it } && texts.take(3).all { '3' in it }, language.name)
            assertEquals("", texts.joinToString("").filterNot { it.code < 0x80 || it.isLetter() }, language.name)
        }
    }

    @Test
    fun favoritesStorageNoticeIsTranslated() {
        val notices = WebLanguage.entries.filterNot { it == WebLanguage.SYSTEM }
            .map { webStringsFor(it).favoritesStorage }
        assertEquals(notices.size, notices.map { it.browserMayClear }.distinct().size)
        assertTrue(notices.all { "Android" in it.androidAppKeeps && "Android" in it.getAndroidApp })
    }

    @Test
    fun ignoredMapMovesNameTheLimit() {
        WebLanguage.entries.forEach { language ->
            val strings = webStringsFor(language)
            assertTrue("%s" in strings.mapUpdateTooSoon, language.name)
            assertTrue("%s" in strings.mapUpdateTooClose, language.name)
        }
    }

    @Test
    fun scriptCheckIgnoresDigitsPunctuationAndSymbols() {
        assertTrue("Thermik 12 °C · 3,5 m/s — «Ёж», Übergänge".usesOnlyCanvasFontScripts())
        assertTrue("".usesOnlyCanvasFontScripts())
        assertFalse("ไทย".usesOnlyCanvasFontScripts())
        assertFalse("ქართული".usesOnlyCanvasFontScripts())
        assertFalse("12月".usesOnlyCanvasFontScripts())
    }

    @Test
    fun englishRemainsTheFallbackForUnknownLanguages() {
        assertEquals(englishWebStrings, webStringsFor(WebLanguage.ENGLISH))
        assertEquals(englishWebStrings, webStringsFor(WebLanguage.SYSTEM))
    }

    @Test
    fun everyLanguageHasCompleteForecastDateAndTemplateData() {
        WebLanguage.entries.forEach { language ->
            val forecast = webStringsFor(language).forecast
            assertEquals(7, forecast.weekdayShort.size, language.name)
            assertEquals(12, forecast.monthShort.size, language.name)
            assertTrue(forecast[FORECAST_TODAY].isNotBlank(), language.name)
            assertTrue(forecast[FORECAST_DAY_MONTH].contains("{day}"), language.name)
            assertTrue(forecast[FORECAST_DAY_MONTH].contains("{month}"), language.name)
            assertTrue(forecast[FORECAST_TEMPERATURE_CELSIUS].contains("{value}"), language.name)
            listOf(
                forecast[FORECAST_SUMMARY_THERMIC],
                forecast[FORECAST_SUMMARY_STUVE],
                forecast[FORECAST_SUMMARY_WIND],
                forecast[FORECAST_SUMMARY_CLOUD],
            ).forEach { summary ->
                assertTrue(summary.contains("{day}"), language.name)
                assertTrue(summary.contains("{place}"), language.name)
                assertTrue(summary.contains("{weather}"), language.name)
            }
            assertTrue(forecast[FORECAST_SUMMARY_THERMIC].contains("{high}"), language.name)
            assertTrue(forecast[FORECAST_SUMMARY_THERMIC].contains("{low}"), language.name)
            WeatherCondition.entries.forEach { condition ->
                assertTrue(forecast.weatherLabel(condition.ordinal).isNotBlank(), language.name)
            }
        }
    }

    @Test
    fun weatherLabelsFollowSharedConditionOrder() {
        val labels = WeatherCondition.entries.map { condition ->
            englishWebForecastStrings.weatherLabel(condition.ordinal)
        }

        assertEquals(
            listOf(
                "Clear sky",
                "Partly cloudy",
                "Fog",
                "Drizzle",
                "Rain",
                "Snow",
                "Rain showers",
                "Snow showers",
                "Thunderstorm",
                "Unknown weather",
            ),
            labels,
        )
    }

    @Test
    fun feedbackChatIsRussianOnlyForRussian() {
        WebLanguage.entries.forEach { language ->
            val expected = if (language == WebLanguage.RUSSIAN) {
                "https://t.me/cloudbasepredictor_ru"
            } else {
                "https://t.me/cloudbasepredictor_en"
            }
            assertEquals(expected, webStringsFor(language).aboutFeedbackUrl, language.name)
        }
    }
}

private fun ForecastHelpStrings.allTexts(): List<String> = listOf(
    thermicTitle,
    thermicSummary,
    thermicModelBlocksInfo,
    thermicCursorInfo,
    thermicTypicalDeviation,
    thermicDashedLinesTitle,
    thermicDryTopLine,
    thermicCloudBaseLine,
    thermicMoistTopLine,
    thermicPressureLevelsLine,
    stuveTitle,
    stuveSummary,
    stuveLinesTitle,
    stuveTemperatureLine,
    stuveDewpointLine,
    stuveParcelLine,
    stuveActiveParcelLine,
    stuveCclLine,
    stuveReferenceGrid,
    stuveControlsTitle,
    stuveControlHour,
    stuveControlCursor,
    stuveControlHeatingZoom,
    windTitle,
    windSummary,
    windModelLevelsInfo,
    windSurfaceRowInfo,
    windMoistureTitle,
    windCclLine,
    cloudTitle,
    cloudSummary,
    cloudLegendSun,
    cloudLegendRadiation,
    cloudLegendLayers,
    cloudLegendRain,
    statusNoPlace,
    modelLabel,
    dataDownloadedLabel,
    thermicScaleStart,
    windScaleStart,
    scaleMaximum,
)
