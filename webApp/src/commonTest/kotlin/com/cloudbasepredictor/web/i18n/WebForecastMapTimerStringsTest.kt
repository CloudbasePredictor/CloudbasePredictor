package com.cloudbasepredictor.web.i18n

import com.cloudbasepredictor.data.language.AppLanguage
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class WebForecastMapTimerStringsTest {
    @Test
    fun everyLanguageNamesTheSeconds() {
        AppLanguage.entries.forEach { language ->
            val strings = webStringsFor(language).forecastMapTimer
            for (seconds in 1..10) assertTrue(seconds.toString() in strings.waiting(seconds), language.name)
            assertTrue(strings.loading.isNotBlank(), language.name)
        }
    }

    @Test
    fun theSecondsFollowTheirNumber() {
        val english = englishForecastMapTimerStrings.waiting
        assertEquals("The forecast updates in 1 second", english(1))
        assertEquals("The forecast updates in 5 seconds", english(5))
        val russian = russianForecastMapTimerStrings.waiting
        assertEquals("Прогноз обновится через 1 секунду", russian(1))
        assertEquals("Прогноз обновится через 2 секунды", russian(2))
        assertEquals("Прогноз обновится через 5 секунд", russian(5))
    }
}
