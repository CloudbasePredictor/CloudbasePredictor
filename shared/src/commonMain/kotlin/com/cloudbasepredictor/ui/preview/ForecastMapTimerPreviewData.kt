@file:Suppress("MagicNumber")

package com.cloudbasepredictor.ui.preview

import com.cloudbasepredictor.ui.panes.ForecastMapTimerFace

/** The timer on the map in the pause of ten seconds, for the previews. */
internal object ForecastMapTimerPreviewData {
    private val full = ForecastMapTimerFace.Waiting(leftMs = 9_600, totalMs = 10_000, firstSeconds = 10)
    private val waiting = full.copy(leftMs = 5_700)
    private val almostOver = full.copy(leftMs = 800)

    val faces: List<ForecastMapTimerFace> = listOf(full, waiting, almostOver, ForecastMapTimerFace.Loading)
}
