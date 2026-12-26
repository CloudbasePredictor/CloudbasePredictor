@file:Suppress("FunctionNaming", "MagicNumber")

package com.cloudbasepredictor.ui.preview

import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.tooling.preview.Preview
import com.cloudbasepredictor.model.PlaceLocation
import com.cloudbasepredictor.ui.places.LocationAccess
import com.cloudbasepredictor.ui.places.NearMeState
import com.cloudbasepredictor.ui.places.NearMeStatus
import com.cloudbasepredictor.ui.places.NearMeTexts
import com.cloudbasepredictor.ui.theme.CloudbasePredictorTheme

/** A pilot at the foot of the Brauneck, for the previews of the Near me card. */
object NearMePreviewData {
    val device = PlaceLocation(latitude = 47.6957, longitude = 11.5590)

    val texts = NearMeTexts(
        title = "My location",
        asking = "Allow the location to see where you are.",
        waiting = "Waiting for the location…",
        timedOut = "No location yet. Check that location is turned on, then try again.",
        denied = "The app may not use the location. Allow it in the settings to see where you are.",
        showForecast = "Show forecast",
        retry = "Try again",
        openSettings = "Open settings",
    )

    /** As in the browser, which cannot open its settings. */
    val browserTexts = texts.copy(
        denied = "This site may not use your location. Allow it in the site settings of your browser, then try again.",
        openSettings = null,
    )

    val statuses: List<NearMeStatus> = listOf(
        NearMeStatus.Asking,
        NearMeStatus.Waiting,
        NearMeStatus.TimedOut,
        NearMeStatus.Denied,
        NearMeStatus.Found(device),
    )

    fun foundState(): NearMeState = NearMeState().apply { start(LocationAccess.ALLOWED, device) }

    fun waitingState(): NearMeState = NearMeState().apply { start(LocationAccess.ALLOWED, null) }

    fun deniedState(): NearMeState = NearMeState().apply { start(LocationAccess.DENIED, null) }
}

@Preview(name = "Near me preview data", showBackground = true)
@Composable
private fun NearMePreviewDataPreview() {
    CloudbasePredictorTheme {
        Text(text = NearMePreviewData.texts.title + ": " + NearMePreviewData.device.toRouteValue())
    }
}
