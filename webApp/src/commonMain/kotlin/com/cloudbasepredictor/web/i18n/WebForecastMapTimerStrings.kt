package com.cloudbasepredictor.web.i18n

import com.cloudbasepredictor.ui.panes.ForecastMapTimerStrings

/*
 * What the screen reader says about the timer on the map, as in the Android app. The wait is at most the longest
 * pause of ten seconds, so only the forms for 1 to 10 are needed.
 */

internal val englishForecastMapTimerStrings = ForecastMapTimerStrings(
    waiting = { "The forecast updates in $it ${if (it == 1) "second" else "seconds"}" },
    loading = "Loading forecast…",
)

internal val germanForecastMapTimerStrings = ForecastMapTimerStrings(
    waiting = { "Die Vorhersage wird in $it ${if (it == 1) "Sekunde" else "Sekunden"} aktualisiert" },
    loading = "Vorhersage wird geladen…",
)

internal val spanishForecastMapTimerStrings = ForecastMapTimerStrings(
    waiting = { "El pronóstico se actualiza en $it ${if (it == 1) "segundo" else "segundos"}" },
    loading = "Cargando el pronóstico…",
)

internal val frenchForecastMapTimerStrings = ForecastMapTimerStrings(
    waiting = { "Les prévisions seront mises à jour dans $it ${if (it == 1) "seconde" else "secondes"}" },
    loading = "Chargement des prévisions…",
)

internal val portugueseForecastMapTimerStrings = ForecastMapTimerStrings(
    waiting = { "A previsão é atualizada dentro de $it ${if (it == 1) "segundo" else "segundos"}" },
    loading = "A carregar a previsão…",
)

internal val russianForecastMapTimerStrings = ForecastMapTimerStrings(
    waiting = { seconds ->
        val unit = when (seconds) {
            1 -> "секунду"
            in RUSSIAN_FEW -> "секунды"
            else -> "секунд"
        }
        "Прогноз обновится через $seconds $unit"
    },
    loading = "Загрузка прогноза…",
)

internal val georgianForecastMapTimerStrings = ForecastMapTimerStrings(
    waiting = { "პროგნოზი განახლდება $it წამში" },
    loading = "იტვირთება პროგნოზი…",
)

internal val thaiForecastMapTimerStrings = ForecastMapTimerStrings(
    waiting = { "การพยากรณ์จะอัปเดตใน $it วินาที" },
    loading = "กำลังโหลดการพยากรณ์…",
)

internal val chineseForecastMapTimerStrings = ForecastMapTimerStrings(
    waiting = { "预报将在 $it 秒后更新" },
    loading = "正在加载预报…",
)

private val RUSSIAN_FEW = 2..4
