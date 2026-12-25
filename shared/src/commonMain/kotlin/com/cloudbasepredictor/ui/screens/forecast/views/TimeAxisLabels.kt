package com.cloudbasepredictor.ui.screens.forecast.views

import androidx.compose.ui.unit.dp

/**
 * How many minutes apart the labels of a time axis stand. The axis keeps its own [baseMinutes] where
 * labels [labelWidth] wide leave [gap] between them at [widthPerMinute]; on a narrower chart it labels
 * every second or fourth of those times instead, so the labels never run together.
 */
internal fun timeLabelStepMinutes(baseMinutes: Int, widthPerMinute: Float, labelWidth: Float, gap: Float): Int =
    TIME_LABEL_STEP_FACTORS.map { baseMinutes * it }
        .firstOrNull { step -> step * widthPerMinute >= labelWidth + gap }
        ?: (baseMinutes * TIME_LABEL_STEP_FACTORS.last())

private val TIME_LABEL_STEP_FACTORS = listOf(1, 2, 4)

/** The least room between two labels of a time axis. */
internal val TIME_LABEL_GAP = 6.dp

internal const val MINUTES_IN_HOUR = 60
