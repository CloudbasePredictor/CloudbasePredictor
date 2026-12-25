@file:Suppress("FunctionNaming")

package com.cloudbasepredictor.ui.screens.forecast

import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.cloudbasepredictor.ui.preview.ForecastPreviewData
import com.cloudbasepredictor.ui.preview.PreviewForecastScreenPlatform
import com.cloudbasepredictor.ui.preview.PreviewForecastScreenStrings
import com.cloudbasepredictor.ui.theme.CloudbasePredictorTheme

/** Asks before a favorite goes, because nothing brings it back. Opens over the dialog that has the button. */
@Composable
fun DeleteFavoriteDialog(
    strings: ForecastScreenStrings,
    platform: ForecastScreenPlatform,
    placeName: String,
    onDelete: () -> Unit,
    onDismiss: () -> Unit,
) {
    platform.Dialog(
        title = null,
        onDismiss = onDismiss,
        confirmActions = {
            TextButton(onClick = onDelete) {
                Text(text = strings.delete, color = MaterialTheme.colorScheme.error)
            }
        },
        dismissAction = {
            TextButton(onClick = onDismiss) { Text(text = strings.cancel) }
        },
    ) {
        // A long name scrolls on a short screen; the buttons stay.
        Text(
            text = strings.deleteFavoriteQuestion(placeName),
            modifier = Modifier
                .verticalScroll(rememberScrollState())
                .semantics { heading() },
            color = MaterialTheme.colorScheme.onSurface,
            style = MaterialTheme.typography.titleLarge,
        )
    }
}

@Preview(showBackground = true)
@Composable
private fun DeleteFavoriteDialogPreview() {
    CloudbasePredictorTheme {
        DeleteFavoriteDialog(
            strings = PreviewForecastScreenStrings,
            platform = PreviewForecastScreenPlatform,
            placeName = ForecastPreviewData.savedPlace.name,
            onDelete = {},
            onDismiss = {},
        )
    }
}
