@file:Suppress("FunctionNaming")

package com.cloudbasepredictor.ui.places

import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.tooling.preview.Preview
import com.cloudbasepredictor.ui.preview.NearMePreviewData
import com.cloudbasepredictor.ui.theme.CloudbasePredictorTheme
import kotlinx.coroutines.delay
import kotlin.time.Duration

/** Near me, kept when the device turns. */
@Composable
fun rememberNearMeState(timeout: Duration = NEAR_ME_TIMEOUT): NearMeState =
    rememberSaveable(saver = NearMeState.Saver) { NearMeState(timeout = timeout) }

/**
 * Ends the wait for a fix after [NearMeState.timeout], and the question too where [timesQuestion]: a browser may
 * keep its question open without an answer, while the system of Android always answers its own.
 */
@Composable
fun NearMeEffects(state: NearMeState, timesQuestion: Boolean = true) {
    val isTimed = state.status == NearMeStatus.Waiting || (timesQuestion && state.status == NearMeStatus.Asking)
    val attempt = state.attempt
    LaunchedEffect(isTimed, attempt) {
        if (!isTimed) return@LaunchedEffect
        delay(state.timeout)
        state.timedOut(attempt)
    }
}

@Preview(name = "Near me cards", showBackground = true)
@Composable
private fun NearMeEffectsPreview() {
    CloudbasePredictorTheme {
        Surface {
            val state = remember { NearMePreviewData.foundState() }
            NearMeEffects(state)
            val card = state.card(NearMePreviewData.texts)
            Text(text = listOfNotNull(card?.title, card?.message).joinToString("\n"))
        }
    }
}
