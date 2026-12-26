@file:Suppress("FunctionNaming")

package com.cloudbasepredictor.ui.screens.about

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.cloudbasepredictor.data.remote.OpenMeteoStop
import com.cloudbasepredictor.data.remote.OpenMeteoStopReason
import com.cloudbasepredictor.data.remote.OpenMeteoUsage
import com.cloudbasepredictor.ui.preview.OpenMeteoUsagePreviewData
import com.cloudbasepredictor.ui.theme.CloudbasePredictorTheme

/** The calls of the last 24 hours, and when the app and the service last stopped one, if they did. */
@Composable
fun OpenMeteoUsageLines(
    usage: OpenMeteoUsage,
    strings: OpenMeteoUsageStrings,
    formatDateTime: (Long) -> String,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        openMeteoUsageTexts(usage, strings, formatDateTime).forEach { text ->
            Text(
                text = text,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.bodySmall,
            )
        }
    }
}

fun openMeteoUsageTexts(
    usage: OpenMeteoUsage,
    strings: OpenMeteoUsageStrings,
    formatDateTime: (Long) -> String,
): List<String> = listOfNotNull(
    strings.dayCalls.fill(usage.dayCalls, usage.dayStop),
    usage.lastStop?.let { stop -> strings.stopped(stop).fill(formatDateTime(stop.atMillis), stop.limit) },
    usage.refusedAtMillis?.let { strings.refused.fill(formatDateTime(it)) },
)

private fun OpenMeteoUsageStrings.stopped(stop: OpenMeteoStop) = when (stop.reason) {
    OpenMeteoStopReason.MINUTE -> stoppedMinute
    OpenMeteoStopReason.HOUR -> stoppedHour
    OpenMeteoStopReason.DAY -> stoppedDay
    OpenMeteoStopReason.BUSY_ADDRESS -> stoppedBusyAddress
}

private fun String.fill(vararg values: Any?) =
    values.fold(this) { text, value -> text.replaceFirst("%s", value.toString()) }

@Preview(showBackground = true, widthDp = 320)
@Composable
private fun OpenMeteoUsageLinesPreview() {
    CloudbasePredictorTheme {
        OpenMeteoUsageLines(
            usage = OpenMeteoUsagePreviewData.usage,
            strings = OpenMeteoUsagePreviewData.strings,
            formatDateTime = { OpenMeteoUsagePreviewData.TIME },
        )
    }
}
