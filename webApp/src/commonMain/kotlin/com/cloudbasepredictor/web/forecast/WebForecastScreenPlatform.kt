@file:Suppress("FunctionNaming")

package com.cloudbasepredictor.web.forecast

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.cloudbasepredictor.ui.places.LocalTimeFormat
import com.cloudbasepredictor.ui.preview.PlacesSheetPreviewData
import com.cloudbasepredictor.ui.screens.forecast.ForecastScreenPlatform
import com.cloudbasepredictor.ui.screens.forecast.views.ForecastOverlayBackHandler
import com.cloudbasepredictor.ui.screens.forecast.views.ignoreForecastOverlayBack
import com.cloudbasepredictor.ui.theme.CloudbasePredictorTheme
import com.cloudbasepredictor.web.WebOverlay
import com.cloudbasepredictor.web.WebOverlayStyle
import com.cloudbasepredictor.web.WebTextField
import com.cloudbasepredictor.web.i18n.LocalWebStrings
import com.cloudbasepredictor.web.preview.WebPreviewData

/** The in-canvas cards and the native input around the contents of the shared forecast screen. */
internal object WebForecastScreenPlatform : ForecastScreenPlatform {
    override val overlayBackHandler: ForecastOverlayBackHandler = ignoreForecastOverlayBack

    @Composable
    override fun rememberDateTimeFormat(): (Long) -> String {
        val timeFormat = LocalWebTimeFormat.current
        return { millis -> "${formatLocalDate(millis)} ${timeFormat.timeOfDay(millis)}" }
    }

    @Composable
    override fun Dialog(
        title: String?,
        onDismiss: () -> Unit,
        confirmActions: @Composable () -> Unit,
        dismissAction: (@Composable () -> Unit)?,
        content: @Composable () -> Unit,
    ) {
        WebOverlay(onDismiss = onDismiss) {
            if (title != null) {
                Text(
                    text = title,
                    modifier = Modifier.semantics { heading() },
                    style = MaterialTheme.typography.headlineSmall,
                )
            }
            CompositionLocalProvider(LocalOverlayIsTopmost provides isTopmost) {
                Box(modifier = Modifier.weight(1f, fill = false)) { content() }
            }
            FlowRow(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                dismissAction?.invoke()
                confirmActions()
            }
        }
    }

    @Composable
    override fun Sheet(onDismiss: () -> Unit, content: @Composable () -> Unit) {
        WebOverlay(
            onDismiss = onDismiss,
            // The content brings its own side and bottom margins, as in the sheet of Android.
            style = WebOverlayStyle(
                alignment = Alignment.BottomCenter,
                maxWidth = SheetMaxWidth,
                padding = 0.dp,
                spacing = 0.dp,
            ),
        ) {
            Column(
                modifier = Modifier
                    .weight(1f, fill = false)
                    .padding(top = 20.dp)
                    .verticalScroll(rememberScrollState()),
            ) { content() }
            // A mouse or keyboard cannot swipe the sheet away.
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.align(Alignment.End).padding(end = 16.dp, bottom = 8.dp),
            ) {
                Text(LocalWebStrings.current.actionClose)
            }
        }
    }

    @Composable
    override fun NameField(
        value: String,
        onValueChange: (String) -> Unit,
        label: String,
        onSubmit: () -> Unit,
        onCancel: () -> Unit,
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                text = LocalWebStrings.current.manualNamePlaceholder,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.bodySmall,
            )
            Box(modifier = Modifier.fillMaxWidth().height(48.dp)) {
                // The native input is always above the canvas, so it must leave when another overlay
                // opens over this one.
                if (LocalOverlayIsTopmost.current) {
                    WebTextField(
                        value = value,
                        onValueChange = onValueChange,
                        label = label,
                        onSubmit = onSubmit,
                        onCancel = onCancel,
                        modifier = Modifier.fillMaxSize(),
                    )
                }
            }
        }
    }
}

/** The date in the browser's time zone, in the format of Android's help dialog. */
internal expect fun formatLocalDate(timestampMillis: Long): String

/** The days and times in the language of the app, by the clock of the browser. */
internal val LocalWebTimeFormat = staticCompositionLocalOf<LocalTimeFormat> { PlacesSheetPreviewData.timeFormat }

private val LocalOverlayIsTopmost = compositionLocalOf { true }
private val SheetMaxWidth = 560.dp

@Preview(name = "Web forecast sheet", showBackground = true, widthDp = 360, heightDp = 320)
@Composable
private fun WebForecastScreenPlatformPreview() {
    CloudbasePredictorTheme {
        WebForecastScreenPlatform.Sheet(onDismiss = {}) {
            Text(WebPreviewData.favoritePlaces.first().name)
        }
    }
}
