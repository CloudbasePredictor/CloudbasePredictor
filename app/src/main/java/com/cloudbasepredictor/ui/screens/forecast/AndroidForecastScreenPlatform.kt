@file:Suppress("FunctionNaming")

package com.cloudbasepredictor.ui.screens.forecast

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import com.cloudbasepredictor.R
import com.cloudbasepredictor.ui.preview.PreviewData
import com.cloudbasepredictor.ui.screens.forecast.views.ForecastOverlayBackHandler
import com.cloudbasepredictor.ui.screens.map.rememberLocalTimeFormat
import com.cloudbasepredictor.ui.theme.CloudbasePredictorTheme
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** The Android windows and text field around the contents of the shared forecast screen. */
internal object AndroidForecastScreenPlatform : ForecastScreenPlatform {
    override val overlayBackHandler: ForecastOverlayBackHandler = { enabled, onBack ->
        BackHandler(enabled = enabled, onBack = onBack)
    }

    @Composable
    override fun rememberDateTimeFormat(): (Long) -> String {
        val timeFormat = rememberLocalTimeFormat()
        return remember(timeFormat) {
            val date = SimpleDateFormat("dd.MM.yyyy", Locale.getDefault())
            fun format(millis: Long) = "${date.format(Date(millis))} ${timeFormat.timeOfDay(millis)}"
            ::format
        }
    }

    @Composable
    override fun Dialog(
        title: String?,
        onDismiss: () -> Unit,
        confirmActions: @Composable () -> Unit,
        dismissAction: (@Composable () -> Unit)?,
        content: @Composable () -> Unit,
    ) {
        AlertDialog(
            onDismissRequest = onDismiss,
            title = title?.let { { Text(text = it) } },
            text = content,
            confirmButton = confirmActions,
            dismissButton = dismissAction,
        )
    }

    @OptIn(ExperimentalMaterial3Api::class)
    @Composable
    override fun Sheet(onDismiss: () -> Unit, content: @Composable () -> Unit) {
        ModalBottomSheet(
            onDismissRequest = onDismiss,
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        ) {
            // The models do not fit on a phone in landscape.
            Column(modifier = Modifier.verticalScroll(rememberScrollState())) { content() }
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
        OutlinedTextField(
            value = value,
            onValueChange = onValueChange,
            label = { Text(text = label) },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

@Preview(showBackground = true)
@Composable
private fun AndroidForecastScreenPlatformPreview() {
    CloudbasePredictorTheme {
        AndroidForecastScreenPlatform.Dialog(
            title = stringResource(R.string.dialog_title_edit_favorite),
            onDismiss = {},
            confirmActions = { TextButton(onClick = {}) { Text(text = stringResource(R.string.action_save)) } },
            dismissAction = null,
        ) {
            AndroidForecastScreenPlatform.NameField(
                value = PreviewData.savedPlace.name,
                onValueChange = {},
                label = stringResource(R.string.label_name),
                onSubmit = {},
                onCancel = {},
            )
        }
    }
}
