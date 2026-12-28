@file:Suppress("FunctionNaming")

package com.cloudbasepredictor.web

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.cloudbasepredictor.ui.theme.CloudbasePredictorTheme
import com.cloudbasepredictor.web.i18n.WebStrings
import com.cloudbasepredictor.web.i18n.englishWebStrings
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/** The short messages of the whole page, over its open dialogs and, by a cutout, over its HTML maps. */
@Composable
internal fun WebMessageHost(messages: SnackbarHostState, modifier: Modifier = Modifier) {
    SnackbarHost(messages, modifier) { data -> WebMessage(data.visuals.message) }
}

@Composable
private fun WebMessage(message: String) {
    val overlayState = LocalWebOverlayState.current
    val density = LocalDensity.current.density
    DisposableEffect(overlayState) { onDispose { overlayState.messageBounds = null } }
    Snackbar(
        modifier = Modifier
            .padding(12.dp)
            .onGloballyPositioned { coordinates ->
                val bounds = coordinates.boundsInRoot()
                overlayState.messageBounds = Rect(bounds.topLeft / density, bounds.size / density)
            },
        // The corners that the maps are cut out with.
        shape = RoundedCornerShape(WebOverlayCornerRadius),
    ) {
        Text(message)
    }
}

/** Shows [message] at once: it takes the place of the one on the screen. */
internal suspend fun SnackbarHostState.showLatest(
    message: String,
    duration: SnackbarDuration = SnackbarDuration.Short,
) {
    currentSnackbarData?.dismiss()
    showSnackbar(message, duration = duration)
}

/** Copies the link to a page of the app and tells in [messages] how it went. */
internal fun linkCopy(
    scope: CoroutineScope,
    messages: SnackbarHostState,
    strings: WebStrings,
): (WebRouteState) -> Unit = { route ->
    copyWebShareUrl(route) { isCopied ->
        val texts = strings.favoritesShare
        scope.launch { messages.showLatest(if (isCopied) texts.linkCopied else texts.linkNotCopied) }
    }
}

@Preview(name = "Web message", showBackground = true, widthDp = 390)
@Composable
private fun WebMessagePreview() {
    CloudbasePredictorTheme {
        Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.BottomCenter) {
            WebMessage(englishWebStrings.favoritesShare.linkCopied)
        }
    }
}
