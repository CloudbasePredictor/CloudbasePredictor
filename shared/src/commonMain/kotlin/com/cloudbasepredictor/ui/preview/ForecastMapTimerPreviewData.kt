@file:Suppress("MagicNumber")

package com.cloudbasepredictor.ui.preview

import com.cloudbasepredictor.ui.panes.ForecastMapTimer

/** The timer on the map in the pause of ten seconds, for the previews. */
internal object ForecastMapTimerPreviewData {
    private val waiting = ForecastMapTimer.Waiting(endMs = 10_000, totalMs = 10_000, firstSeconds = 10)

    /** What the timer shows, each with the time then. */
    val moments: List<Pair<ForecastMapTimer, Long>> =
        listOf(waiting to 400, waiting to 4_300, waiting to 9_200, ForecastMapTimer.Loading to 250)
}
