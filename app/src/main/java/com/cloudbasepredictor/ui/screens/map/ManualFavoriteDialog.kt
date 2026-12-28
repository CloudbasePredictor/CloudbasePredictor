package com.cloudbasepredictor.ui.screens.map

import android.view.WindowManager
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.text
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.DialogWindowProvider
import com.cloudbasepredictor.R
import com.cloudbasepredictor.model.ManualFavoriteInputError
import com.cloudbasepredictor.model.ManualFavoriteInputResult
import com.cloudbasepredictor.model.SavedPlace
import com.cloudbasepredictor.model.parseManualFavoriteInput
import com.cloudbasepredictor.model.understoodCoordinatesText
import com.cloudbasepredictor.ui.components.MapTestTags
import com.cloudbasepredictor.ui.preview.PreviewData
import com.cloudbasepredictor.ui.theme.CloudbasePredictorTheme

@Composable
internal fun ManualFavoriteDialog(
    onSave: (SavedPlace) -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    initialName: String = "",
    initialCoordinates: String = "",
) {
    var name by rememberSaveable { mutableStateOf(initialName) }
    var coordinates by rememberSaveable { mutableStateOf(initialCoordinates) }
    var inputError by rememberSaveable { mutableStateOf<ManualFavoriteInputError?>(null) }

    // Read out here: inside the dialog it is the size of the dialog.
    val screenHeight = with(LocalDensity.current) { LocalWindowInfo.current.containerSize.height.toDp() }

    AlertDialog(
        modifier = modifier,
        onDismissRequest = onDismiss,
        title = {
            Text(text = stringResource(R.string.dialog_title_add_manual_favorite))
        },
        text = {
            MakeRoomForKeyboard(screenHeight)
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                OutlinedTextField(
                    value = name,
                    onValueChange = {
                        name = it
                        inputError = null
                    },
                    label = { Text(text = stringResource(R.string.label_name)) },
                    singleLine = true,
                    isError = inputError == ManualFavoriteInputError.BLANK_NAME ||
                        inputError == ManualFavoriteInputError.NAME_TOO_LONG,
                    modifier = Modifier.fillMaxWidth(),
                )
                Column {
                    OutlinedTextField(
                        value = coordinates,
                        onValueChange = {
                            coordinates = it
                            inputError = null
                        },
                        label = { Text(text = stringResource(R.string.label_coordinates)) },
                        placeholder = { Text(text = stringResource(R.string.manual_favorite_coordinates_placeholder)) },
                        isError = inputError == ManualFavoriteInputError.BLANK_COORDINATES ||
                            inputError == ManualFavoriteInputError.COORDINATES_FORMAT ||
                            inputError == ManualFavoriteInputError.LATITUDE_OUT_OF_RANGE ||
                            inputError == ManualFavoriteInputError.LONGITUDE_OUT_OF_RANGE,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    UnderstoodCoordinates(coordinates)
                }
                Text(
                    text = stringResource(R.string.manual_favorite_coordinates_help),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                val currentError = inputError
                if (currentError != null) {
                    Text(
                        text = currentError.message(),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    when (val result = parseManualFavoriteInput(name, coordinates)) {
                        is ManualFavoriteInputResult.Valid -> {
                            onSave(result.input.toSavedPlace())
                            onDismiss()
                        }
                        is ManualFavoriteInputResult.Invalid -> {
                            inputError = result.error
                        }
                    }
                },
            ) {
                Text(text = stringResource(R.string.action_save))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(text = stringResource(R.string.action_cancel))
            }
        },
    )
}

/**
 * Upright the window of the dialog shrinks above the keyboard: the texts scroll and the buttons stay in sight. A phone
 * on its side has no room for that: there the system moves the window to the field.
 */
@Composable
private fun MakeRoomForKeyboard(screenHeight: Dp) {
    val window = (LocalView.current.parent as? DialogWindowProvider)?.window ?: return
    val mode = if (screenHeight >= MIN_HEIGHT_TO_SHRINK) {
        @Suppress("DEPRECATION") // Its replacement, insets, reaches a window that wraps its content in steps.
        WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE
    } else {
        WindowManager.LayoutParams.SOFT_INPUT_ADJUST_PAN
    }
    // After Compose, which leaves the choice to the system.
    LaunchedEffect(window, mode) { window.setSoftInputMode(mode) }
}

/** The point read from the typed text. Its line stays free without one, so that the buttons do not move. */
@Composable
private fun UnderstoodCoordinates(coordinates: String) {
    val point = remember(coordinates) { understoodCoordinatesText(coordinates) }
    val style = MaterialTheme.typography.bodySmall
    val requester = remember { BringIntoViewRequester() }
    LaunchedEffect(point) { if (point != null) requester.bringIntoView() }
    val description = "${stringResource(R.string.label_coordinates)}: $point"
    Text(
        text = point.orEmpty(),
        style = style,
        // With large fonts the text gets smaller, so that the last letter stays on the line.
        maxLines = 1,
        autoSize = TextAutoSize.StepBased(minFontSize = 6.sp, maxFontSize = style.fontSize),
        modifier = Modifier
            .padding(start = 16.dp, top = 4.dp)
            .bringIntoViewRequester(requester)
            .testTag(MapTestTags.MANUAL_FAVORITE_UNDERSTOOD)
            .clearAndSetSemantics {
                liveRegion = LiveRegionMode.Polite
                if (point != null) {
                    text = AnnotatedString(point)
                    contentDescription = description
                }
            },
    )
}

@Composable
private fun ManualFavoriteInputError.message(): String {
    return when (this) {
        ManualFavoriteInputError.BLANK_NAME -> stringResource(R.string.manual_favorite_error_blank_name)
        ManualFavoriteInputError.NAME_TOO_LONG -> stringResource(R.string.manual_favorite_error_name_too_long)
        ManualFavoriteInputError.BLANK_COORDINATES -> stringResource(R.string.manual_favorite_error_blank_coordinates)
        ManualFavoriteInputError.COORDINATES_FORMAT -> stringResource(R.string.manual_favorite_error_coordinates_format)
        ManualFavoriteInputError.LATITUDE_OUT_OF_RANGE -> stringResource(R.string.manual_favorite_error_latitude_range)
        ManualFavoriteInputError.LONGITUDE_OUT_OF_RANGE -> stringResource(R.string.manual_favorite_error_longitude_range)
    }
}

private val MIN_HEIGHT_TO_SHRINK = 480.dp

@Preview(showBackground = true)
@Composable
private fun ManualFavoriteDialogPreview() {
    CloudbasePredictorTheme {
        ManualFavoriteDialog(
            onSave = {},
            onDismiss = {},
            initialName = PreviewData.manualFavoriteName,
            initialCoordinates = PreviewData.manualFavoriteCoordinates,
        )
    }
}
