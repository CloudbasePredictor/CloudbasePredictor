@file:Suppress("FunctionNaming")

package com.cloudbasepredictor.web.forecast

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.cloudbasepredictor.ui.screens.forecast.ForecastCloseButton
import com.cloudbasepredictor.ui.theme.CloudbasePredictorTheme
import com.cloudbasepredictor.web.i18n.LocalWebStrings
import com.cloudbasepredictor.web.presentation.LocalWindowLayout

/** The web app can be opened on the forecast without a place; Android always has one. */
@Composable
internal fun WebForecastNoLocation(
    onOpenMap: (() -> Unit)?,
    /** Closes the forecast beside the map; null where it is the only pane. */
    onClose: (() -> Unit)?,
    onFavoriteLocationsClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val strings = LocalWebStrings.current
    Box(modifier) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Text(strings.chooseLocationPrompt, textAlign = TextAlign.Center)
            // The map beside it already waits for the choice.
            if (onOpenMap != null) {
                Spacer(Modifier.height(12.dp))
                Button(onClick = onOpenMap) { Text(strings.openMap) }
            }
            // Without the rail nothing else on the screen leads to the favorites.
            if (!LocalWindowLayout.current.hasNavigationRail) {
                Spacer(Modifier.height(12.dp))
                TextButton(onClick = onFavoriteLocationsClick) { Text(strings.favoriteLocations) }
            }
        }
        if (onClose != null) {
            ForecastCloseButton(strings.closeForecast, onClose, Modifier.align(Alignment.TopEnd).padding(4.dp))
        }
    }
}

@Preview(name = "Web forecast without a place", showBackground = true, widthDp = 360, heightDp = 640)
@Composable
private fun WebForecastNoLocationPreview() {
    CloudbasePredictorTheme {
        WebForecastNoLocation(onOpenMap = null, onClose = {}, onFavoriteLocationsClick = {})
    }
}
