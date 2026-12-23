@file:Suppress("FunctionNaming")

package com.cloudbasepredictor.web.favorites

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.cloudbasepredictor.ui.theme.CloudbasePredictorTheme
import com.cloudbasepredictor.web.forecast.WebForecastScreenPlatform
import com.cloudbasepredictor.web.i18n.LocalWebStrings

/** Tells where the favorites are stored and, with [offersAndroidApp], that the Android app keeps them. */
@Composable
internal fun FavoritesStorageNoticeDialog(
    notice: StorageNotice,
    offersAndroidApp: Boolean,
    onDismiss: () -> Unit,
) {
    val strings = LocalWebStrings.current.favoritesStorage
    val uriHandler = LocalUriHandler.current
    val openApp: @Composable () -> Unit = {
        TextButton(
            onClick = {
                uriHandler.openUri(ANDROID_APP_URL)
                onDismiss()
            },
        ) {
            Text(strings.getAndroidApp)
        }
    }
    WebForecastScreenPlatform.Dialog(
        title = if (notice == StorageNotice.NOT_SAVED) strings.notSavedTitle else strings.title,
        onDismiss = onDismiss,
        confirmActions = { TextButton(onClick = onDismiss) { Text(strings.ok) } },
        dismissAction = openApp.takeIf { offersAndroidApp },
    ) {
        Column(
            modifier = Modifier.verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            val explanation = if (notice == StorageNotice.NOT_SAVED) strings.notSaved else strings.browserMayClear
            Text(text = explanation, style = MaterialTheme.typography.bodyMedium)
            if (offersAndroidApp) {
                Text(text = strings.androidAppKeeps, style = MaterialTheme.typography.bodyMedium)
            }
        }
    }
}

private const val ANDROID_APP_URL = "https://heyvasily.com/#cloudbase-predictor"

@Preview(name = "Favorites storage notice", showBackground = true, widthDp = 360, heightDp = 480)
@Composable
private fun FavoritesStorageNoticeDialogPreview() {
    CloudbasePredictorTheme {
        FavoritesStorageNoticeDialog(StorageNotice.SAVED_IN_BROWSER, offersAndroidApp = true, onDismiss = {})
    }
}

@Preview(name = "Favorites storage notice, Apple", showBackground = true, widthDp = 360, heightDp = 480)
@Composable
private fun FavoritesStorageNoticeDialogApplePreview() {
    CloudbasePredictorTheme {
        FavoritesStorageNoticeDialog(StorageNotice.SAVED_IN_BROWSER, offersAndroidApp = false, onDismiss = {})
    }
}

@Preview(name = "Favorites not stored", showBackground = true, widthDp = 360, heightDp = 480)
@Composable
private fun FavoritesNotStoredDialogPreview() {
    CloudbasePredictorTheme {
        FavoritesStorageNoticeDialog(StorageNotice.NOT_SAVED, offersAndroidApp = true, onDismiss = {})
    }
}
