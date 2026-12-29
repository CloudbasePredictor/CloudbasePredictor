package com.cloudbasepredictor.web.i18n

import com.cloudbasepredictor.model.LaunchSiteActivity
import com.cloudbasepredictor.model.LaunchSiteTopic
import com.cloudbasepredictor.data.forecast.ForecastAge
import com.cloudbasepredictor.data.forecast.ForecastAgeUnit
import com.cloudbasepredictor.data.language.AppLanguage
import com.cloudbasepredictor.data.remote.OpenMeteoStop
import com.cloudbasepredictor.data.remote.OpenMeteoStopReason
import com.cloudbasepredictor.data.remote.OpenMeteoUsage
import com.cloudbasepredictor.data.units.UnitPreset
import com.cloudbasepredictor.data.units.resolveDisplayUnits
import com.cloudbasepredictor.model.ForecastMode
import com.cloudbasepredictor.model.WeatherCondition
import com.cloudbasepredictor.ui.preview.ForecastPreviewData
import com.cloudbasepredictor.ui.screens.about.openMeteoUsageTexts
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
        assertEquals(AppLanguage.GERMAN, WebLanguages.fromTag("de-DE"))
        assertEquals(AppLanguage.ENGLISH, WebLanguages.fromTag("en-US"))
        assertEquals(AppLanguage.RUSSIAN, WebLanguages.fromTag("ru"))
        assertEquals(AppLanguage.ENGLISH, WebLanguages.fromTag("xx"))
        assertEquals(AppLanguage.ENGLISH, WebLanguages.fromTag(null))
    }

    @Test
    fun resolve_systemUsesTagOtherwiseSelf() {
        assertEquals(AppLanguage.FRENCH, AppLanguage.SYSTEM.resolve("fr-CH"))
        assertEquals(AppLanguage.RUSSIAN, AppLanguage.RUSSIAN.resolve("de-DE"))
        assertEquals(AppLanguage.ENGLISH, AppLanguage.SYSTEM.resolve(null))
    }

    @Test
    fun everyLanguageKeepsItsOwnTranslation() {
        assertEquals(germanWebStrings, webStringsFor(AppLanguage.GERMAN))
        assertEquals(georgianWebStrings, webStringsFor(AppLanguage.GEORGIAN))
        assertEquals(thaiWebStrings, webStringsFor(AppLanguage.THAI))
        assertEquals(chineseWebStrings, webStringsFor(AppLanguage.CHINESE))
        assertNotEquals(englishWebStrings, webStringsFor(AppLanguage.GEORGIAN))
        assertNotEquals(englishWebStrings, webStringsFor(AppLanguage.THAI))
        assertNotEquals(englishWebStrings, webStringsFor(AppLanguage.CHINESE))
    }

    // The canvas draws scripts without a loaded font as empty boxes, so such a language must be
    // unreachable from the menu, from a stored choice and from the browser locale.
    @Test
    fun languagesWithoutACanvasFontResolveToEnglishEverywhere() {
        val withoutFont = listOf(AppLanguage.CHINESE, AppLanguage.THAI, AppLanguage.GEORGIAN)

        assertEquals(withoutFont, AppLanguage.entries.filterNot { it.canvasFontAvailable })
        withoutFont.forEach { language ->
            assertFalse(language in WebLanguages.selectable, language.name)
            assertFalse(language in WebLanguages.menuOptions, language.name)
            assertEquals(AppLanguage.ENGLISH, language.resolve("de-DE"), language.name)
            assertEquals(AppLanguage.ENGLISH, WebLanguages.fromTag(language.languageTag), language.name)
            assertEquals(AppLanguage.ENGLISH, AppLanguage.SYSTEM.resolve(language.languageTag), language.name)
        }
        assertEquals(AppLanguage.ENGLISH, AppLanguage.SYSTEM.resolve("th-TH"))
        assertEquals(AppLanguage.ENGLISH, AppLanguage.SYSTEM.resolve("zh-Hans-CN"))
    }

    @Test
    fun menuOffersSystemFirstThenEveryLanguageTheCanvasCanDrawInTheOrderOfTheApp() {
        assertEquals(
            listOf(
                AppLanguage.SYSTEM,
                AppLanguage.ENGLISH,
                AppLanguage.SPANISH,
                AppLanguage.GERMAN,
                AppLanguage.RUSSIAN,
                AppLanguage.FRENCH,
                AppLanguage.PORTUGUESE,
            ),
            WebLanguages.menuOptions,
        )
    }

    // Guards the flag in both directions: a language cannot be offered while its translation needs a
    // script the bundled font lacks, and cannot stay hidden once its text is drawable.
    @Test
    fun canvasFontFlagMatchesTheScriptOfEveryTranslation() {
        AppLanguage.entries.filterNot { it == AppLanguage.SYSTEM }.forEach { language ->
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
        WebLanguages.selectable.forEach { language ->
            val help = webStringsFor(language).forecastHelp
            assertTrue(help.allTexts().all(String::isNotBlank), language.name)
            if (language != AppLanguage.ENGLISH) {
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
        AppLanguage.entries.forEach { language ->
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
        AppLanguage.entries.forEach { language ->
            val strings = webStringsFor(language)
            val chart = strings.forecastChart
            val layers = "${chart.cloudHigh} / ${chart.cloudMid} / ${chart.cloudLow}"
            assertTrue(strings.forecastHelp.cloudLegendLayers.startsWith(layers), language.name)
            assertTrue(strings.forecastHelp.cloudLegendRain.startsWith(chart.rain), language.name)
            // The chart shows the amount as a bare number.
            assertTrue("mm" in strings.forecastHelp.cloudLegendRain, language.name)
        }
    }

    /** On a screen of 320 dp the panel of the thermic chart holds 37 characters of its fixed-width font. */
    @Test
    fun limitOfTheThermalIsALabelWithItsReasonAndFitsThePanel() {
        AppLanguage.entries.forEach { language ->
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

    /** The gust strip is named in the altitude axis column, 52 dp wide, which holds 10 characters at 8 sp. */
    @Test
    fun gustLabelFitsTheAxisColumn() {
        AppLanguage.entries.forEach { language ->
            val gusts = webStringsFor(language).forecastChart.windGusts
            assertTrue(gusts.isNotBlank() && gusts.length <= GUST_LABEL_CHARACTERS, "$language: $gusts")
        }
    }

    @Test
    fun forecastAgeIsTranslatedAndDrawable() {
        assertEquals("12 h old", englishWebStrings.forecastAge.text(ForecastAge(12, ForecastAgeUnit.HOURS)))
        assertEquals("2 дня назад", russianWebStrings.forecastAge.text(ForecastAge(2, ForecastAgeUnit.DAYS)))
        WebLanguages.selectable.forEach { language ->
            val strings = webStringsFor(language)
            val texts = ForecastAgeUnit.entries.map { strings.forecastAge.text(ForecastAge(3, it)) } +
                listOf(strings.forecastAge.outdated, strings.couldNotRefresh, strings.couldNotRefreshOffline)
            assertTrue(texts.none { '{' in it } && texts.take(3).all { '3' in it }, language.name)
            assertEquals("", texts.joinToString("").filterNot { it.code < 0x80 || it.isLetter() }, language.name)
        }
    }

    @Test
    fun foehnNamesTheChosenUnitInEveryLanguage() {
        val units = UnitPreset.AVIATION.resolveDisplayUnits()
        AppLanguage.entries.forEach { language ->
            val strings = webStringsFor(language)
            val foehn = strings.forecastFoehn
            listOf(
                foehn.dangerText(3, aboutHalf = false, units),
                foehn.dangerText(5, aboutHalf = true, units),
                foehn.ruleText("Bolzano", "Innsbruck", units),
            ).forEach { text -> assertTrue("22 kt" in text && '{' !in text && "40" !in text, "$language: $text") }
        }
    }

    @Test
    fun theLaunchSiteCardIsTranslated() {
        val texts = AppLanguage.entries.filterNot { it == AppLanguage.SYSTEM }.map { webStringsFor(it).launchSiteCard }
        texts.forEach { card ->
            assertEquals(LaunchSiteActivity.entries.toSet(), card.activities.keys)
            assertEquals(LaunchSiteTopic.entries.toSet(), card.topics.keys)
            val templates = listOf(
                card.originalName, card.wind, card.possibleDirections,
                card.roseGood, card.rosePossible, card.roseBad, card.roseUnknown,
            )
            assertTrue(templates.all { it.split("%s").size == 2 }, "$templates")
        }
        assertEquals(texts.size, texts.map { it.more }.distinct().size)
        assertEquals(texts.size, texts.map { it.languageTag }.distinct().size)
        assertEquals("Data: ", webStringsFor(AppLanguage.ENGLISH).launchSiteDataPrefix)
        assertEquals("Данные: ", webStringsFor(AppLanguage.RUSSIAN).launchSiteDataPrefix)
    }

    @Test
    fun favoritesStorageNoticeIsTranslated() {
        val notices = AppLanguage.entries.filterNot { it == AppLanguage.SYSTEM }
            .map { webStringsFor(it).favoritesStorage }
        assertEquals(notices.size, notices.map { it.browserMayClear }.distinct().size)
        assertTrue(notices.all { "Android" in it.androidAppKeeps && "Android" in it.getAndroidApp })
    }

    @Test
    fun everyLanguageTellsTheStopsOfOpenMeteoRequestsApart() {
        val usage = OpenMeteoUsage(dayCalls = 120, dayStop = 5_000, lastStop = null, refusedAtMillis = 2)
        AppLanguage.entries.forEach { language ->
            val texts = OpenMeteoStopReason.entries.map { reason ->
                val limit = 300.takeUnless { reason == OpenMeteoStopReason.BUSY_ADDRESS }
                val strings = webStringsFor(language).aboutOpenMeteoUsage
                openMeteoUsageTexts(usage.copy(lastStop = OpenMeteoStop(1, reason, limit)), strings) { "at $it" }
            }
            texts.forEach { (calls, stopped, refused) ->
                assertTrue("120" in calls && "5000" in calls, "$language: $calls")
                assertTrue("at 1" in stopped, "$language: $stopped")
                assertTrue("at 2" in refused, "$language: $refused")
                assertTrue(listOf(calls, stopped, refused).none { "%" in it }, "$language: $stopped")
            }
            val stops = texts.map { it[1] }
            assertEquals(stops.size, stops.distinct().size, language.name)
            assertEquals(listOf(true, true, true, false), stops.map { "300" in it }, language.name)
        }
    }

    @Test
    fun aMapMoveTooShortToCountNamesTheLimit() {
        AppLanguage.entries.forEach { language ->
            val strings = webStringsFor(language)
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
        assertEquals(englishWebStrings, webStringsFor(AppLanguage.ENGLISH))
        assertEquals(englishWebStrings, webStringsFor(AppLanguage.SYSTEM))
    }

    @Test
    fun everyLanguageHasCompleteForecastDateAndTemplateData() {
        AppLanguage.entries.forEach { language ->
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
                "Overcast",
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
        AppLanguage.entries.forEach { language ->
            val expected = if (language == AppLanguage.RUSSIAN) {
                "https://t.me/cloudbasepredictor_ru"
            } else {
                "https://t.me/cloudbasepredictor_en"
            }
            assertEquals(expected, webStringsFor(language).aboutFeedbackUrl, language.name)
        }
    }

    @Test
    fun websiteOpensTheLandingPageInTheUiLanguageWhereOneExists() {
        AppLanguage.entries.forEach { language ->
            val pageLanguage = when (language) {
                AppLanguage.RUSSIAN -> "ru"
                AppLanguage.GERMAN -> "de"
                else -> "en"
            }
            assertEquals(
                "https://cloudbasepredictor.github.io/landing/?lang=$pageLanguage",
                webStringsFor(language).aboutWebsiteUrl,
                language.name,
            )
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
    thermicTopUncertainty,
    thermicCumulusLegend,
    thermicCumulusPossibleLegend,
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
    windGustsInfo,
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
    modelRunLabel,
    thermicScaleStart,
    windScaleStart,
    scaleMaximum,
)

private const val GUST_LABEL_CHARACTERS = 10
