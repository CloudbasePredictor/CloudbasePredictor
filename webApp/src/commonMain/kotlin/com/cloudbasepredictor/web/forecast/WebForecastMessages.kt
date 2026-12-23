@file:Suppress("FunctionNaming")

package com.cloudbasepredictor.web.forecast

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.cloudbasepredictor.model.PlaceLocation
import com.cloudbasepredictor.ui.theme.CloudbasePredictorTheme
import com.cloudbasepredictor.web.i18n.LocalWebStrings
import com.cloudbasepredictor.web.presentation.LocalForecastWithoutTitleRow
import com.cloudbasepredictor.web.preview.WebPreviewData

@Composable
internal fun WebForecastNoLocation(
    onChooseLocation: () -> Unit,
    onFavoriteLocationsClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val strings = LocalWebStrings.current
    CenteredMessage(onFavoriteLocationsClick, modifier) {
        Text(strings.chooseLocationPrompt)
        Spacer(Modifier.height(12.dp))
        Button(onClick = onChooseLocation) { Text(strings.openMap) }
    }
}

@Composable
internal fun WebForecastLoading(
    location: PlaceLocation,
    onFavoriteLocationsClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val strings = LocalWebStrings.current
    CenteredMessage(onFavoriteLocationsClick, modifier) {
        CircularProgressIndicator()
        Spacer(Modifier.height(12.dp))
        Text(strings.loadingForecastFor.replace("%s", location.name ?: strings.selectedLocationFallback))
    }
}

@Composable
internal fun WebForecastError(
    message: String,
    onRetry: () -> Unit,
    onFavoriteLocationsClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val strings = LocalWebStrings.current
    CenteredMessage(onFavoriteLocationsClick, modifier) {
        Text(message, color = MaterialTheme.colorScheme.error, textAlign = TextAlign.Center)
        Spacer(Modifier.height(12.dp))
        Button(onClick = onRetry) { Text(strings.actionRetry) }
    }
}

@Composable
private fun CenteredMessage(
    onFavoriteLocationsClick: () -> Unit,
    modifier: Modifier,
    content: @Composable () -> Unit,
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        content()
        // Without the title row nothing else on the screen leads to the favorites.
        if (LocalForecastWithoutTitleRow.current) {
            Spacer(Modifier.height(12.dp))
            TextButton(onClick = onFavoriteLocationsClick) {
                Text(LocalWebStrings.current.favoriteLocations)
            }
        }
    }
}

@Preview(name = "Web forecast loading on a phone", showBackground = true, widthDp = 360, heightDp = 640)
@Composable
private fun WebForecastLoadingPreview() {
    CloudbasePredictorTheme {
        CompositionLocalProvider(LocalForecastWithoutTitleRow provides true) {
            WebForecastLoading(location = WebPreviewData.brauneck, onFavoriteLocationsClick = {})
        }
    }
}
