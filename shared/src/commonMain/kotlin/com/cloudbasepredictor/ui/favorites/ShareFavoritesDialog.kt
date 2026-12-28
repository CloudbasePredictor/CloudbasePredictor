@file:Suppress("FunctionNaming", "LongParameterList")

package com.cloudbasepredictor.ui.favorites

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.QrCode2
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.cloudbasepredictor.model.FavoritesShareLink
import com.cloudbasepredictor.ui.preview.FavoritesSharePreviewData
import com.cloudbasepredictor.ui.preview.PreviewForecastScreenPlatform
import com.cloudbasepredictor.ui.screens.forecast.ForecastScreenPlatform
import com.cloudbasepredictor.ui.theme.CloudbasePredictorTheme
import io.github.alexzhirkevich.qrose.options.QrErrorCorrectionLevel
import io.github.alexzhirkevich.qrose.rememberQrCodePainter

/**
 * Gives the favorites to another device as [link]: sent with [onShareLink] or copied with [copyAction],
 * whichever the platform has, and as a QR code of the same link on request.
 */
@Composable
fun ShareFavoritesDialog(
    strings: FavoritesShareStrings,
    platform: ForecastScreenPlatform,
    link: String,
    onShareLink: (() -> Unit)?,
    copyAction: LinkCopyAction?,
    onDismiss: () -> Unit,
    initiallyShowsQrCode: Boolean = false,
) {
    var showsQrCode by rememberSaveable { mutableStateOf(initiallyShowsQrCode) }
    // Whether the last tap on Copy put the link on the clipboard; null before the answer.
    var isCopied by remember(link) { mutableStateOf<Boolean?>(null) }
    // Read outside the dialog, whose own window on Android is only as large as the dialog.
    val windowHeight = with(LocalDensity.current) { LocalWindowInfo.current.containerSize.height.toDp() }
    platform.Dialog(
        title = strings.shareFavorites,
        onDismiss = onDismiss,
        confirmActions = {
            if (copyAction != null) {
                val copy = {
                    isCopied = null
                    copyAction.onCopy { isCopied = it }
                }
                if (onShareLink == null) {
                    FilledAction(copyAction.label, Icons.Outlined.ContentCopy, copy)
                } else {
                    OutlinedButton(onClick = copy) { ActionLabel(copyAction.label, Icons.Outlined.ContentCopy) }
                }
            }
            if (onShareLink != null) FilledAction(strings.shareLink, Icons.Outlined.Share, onShareLink)
        },
        dismissAction = { TextButton(onClick = onDismiss) { Text(strings.close) } },
    ) {
        ShareFavoritesContent(
            link = link,
            strings = strings,
            showsQrCode = showsQrCode,
            onToggleQrCode = { showsQrCode = !showsQrCode },
            copyResult = isCopied,
            copyAction = copyAction,
            windowHeight = windowHeight,
        )
    }
}

/** The texts and the code of [ShareFavoritesDialog]; on a low window the code stands beside the texts. */
@Composable
private fun ShareFavoritesContent(
    link: String,
    strings: FavoritesShareStrings,
    showsQrCode: Boolean,
    onToggleQrCode: () -> Unit,
    copyResult: Boolean?,
    copyAction: LinkCopyAction?,
    windowHeight: Dp,
) {
    val showsCode = showsQrCode && FavoritesShareLink.fitsQrCode(link)
    val toggle = @Composable {
        TextButton(onClick = onToggleQrCode) {
            ActionLabel(if (showsQrCode) strings.hideQrCode else strings.showQrCode, Icons.Outlined.QrCode2)
        }
    }
    val notes = @Composable {
        Text(text = strings.shareNote, style = MaterialTheme.typography.bodyMedium)
        if (copyResult != null && copyAction != null) {
            Text(
                text = if (copyResult) copyAction.copiedMessage else copyAction.failedMessage,
                color = if (copyResult) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.bodyMedium,
            )
        }
    }
    if (showsCode && windowHeight < CompactWindowHeight) {
        // A phone held sideways: the code stands beside the texts, as high as the window leaves room,
        // so that it is seen whole without scrolling.
        Row(horizontalArrangement = Arrangement.spacedBy(ContentSpacing)) {
            QrCodeImage(
                link = link,
                strings = strings,
                modifier = Modifier.size(
                    (windowHeight - CompactDialogFrameHeight).coerceIn(QrMinSize, QrMaxSize),
                ),
            )
            Column(
                modifier = Modifier.weight(1f).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(ContentSpacing),
            ) {
                notes()
                toggle()
                QrCodeNote(strings)
            }
        }
    } else {
        Column(
            modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(ContentSpacing),
        ) {
            notes()
            toggle()
            when {
                !showsQrCode -> Unit
                showsCode -> LinkQrCode(link, strings)
                else -> Text(
                    text = strings.qrCodeTooLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
        }
    }
}

/** The code as wide as the window allows, which keeps the modules of a link of 20 places large enough. */
@Composable
private fun LinkQrCode(link: String, strings: FavoritesShareStrings) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(ContentSpacing),
    ) {
        QrCodeImage(
            link = link,
            strings = strings,
            modifier = Modifier.widthIn(max = QrMaxSize).fillMaxWidth().aspectRatio(1f),
        )
        QrCodeNote(strings)
    }
}

/** Dark on white in both themes, with the quiet zone that a camera needs around it. */
@Composable
private fun QrCodeImage(link: String, strings: FavoritesShareStrings, modifier: Modifier) {
    Box(
        modifier = modifier
            .background(Color.White, RoundedCornerShape(QrCornerRadius))
            .padding(QrQuietZone),
    ) {
        Image(
            // The lowest correction keeps the modules of a long link large; a screen is not a worn label.
            painter = rememberQrCodePainter(data = link, errorCorrectionLevel = QrErrorCorrectionLevel.Low),
            contentDescription = strings.qrCodeContentDescription,
            modifier = Modifier.fillMaxSize(),
        )
    }
}

@Composable
private fun QrCodeNote(strings: FavoritesShareStrings) {
    Text(
        text = strings.qrCodeNote,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        style = MaterialTheme.typography.bodySmall,
    )
}

@Composable
private fun FilledAction(label: String, icon: ImageVector, onClick: () -> Unit) {
    Button(onClick = onClick) { ActionLabel(label, icon) }
}

@Composable
private fun ActionLabel(label: String, icon: ImageVector) {
    Icon(imageVector = icon, contentDescription = null, modifier = Modifier.size(ActionIconSize))
    Spacer(modifier = Modifier.width(ActionIconSpacing))
    Text(label)
}

private val ContentSpacing = 12.dp
private val QrMaxSize = 360.dp
private val QrMinSize = 96.dp

/** Below this height a window is a phone held sideways, too low for the code under the texts. */
private val CompactWindowHeight = 480.dp

/** What a dialog takes of the window height around its content: margins, title and buttons. */
private val CompactDialogFrameHeight = 200.dp
private val QrQuietZone = 12.dp
private val QrCornerRadius = 12.dp
private val ActionIconSize = 18.dp
private val ActionIconSpacing = 8.dp

@Preview(showBackground = true)
@Composable
private fun ShareFavoritesDialogPreview() {
    CloudbasePredictorTheme {
        ShareFavoritesDialog(
            strings = FavoritesSharePreviewData.strings,
            platform = PreviewForecastScreenPlatform,
            link = FavoritesSharePreviewData.link,
            onShareLink = {},
            copyAction = null,
            onDismiss = {},
        )
    }
}

@Preview(showBackground = true)
@Composable
private fun ShareFavoritesDialogQrCodePreview() {
    CloudbasePredictorTheme {
        ShareFavoritesDialog(
            strings = FavoritesSharePreviewData.strings,
            platform = PreviewForecastScreenPlatform,
            link = FavoritesSharePreviewData.link,
            onShareLink = null,
            copyAction = FavoritesSharePreviewData.copyAction,
            onDismiss = {},
            initiallyShowsQrCode = true,
        )
    }
}
