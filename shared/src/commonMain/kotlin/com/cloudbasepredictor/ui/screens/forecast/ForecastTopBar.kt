@file:Suppress("FunctionNaming", "LongParameterList")

package com.cloudbasepredictor.ui.screens.forecast

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Map
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.StarBorder
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.cloudbasepredictor.model.ForecastMode
import com.cloudbasepredictor.ui.preview.ForecastPreviewData
import com.cloudbasepredictor.ui.preview.PreviewForecastScreenStrings
import com.cloudbasepredictor.ui.theme.CloudbasePredictorTheme

/** Everything above the chart in one row; a name that does not fit there gets its own line. */
@Composable
fun ForecastTopBar(
    strings: ForecastScreenStrings,
    placeName: String?,
    isFavorite: Boolean,
    selectedMode: ForecastMode,
    onModeSelected: (ForecastMode) -> Unit,
    onFavoriteClick: () -> Unit,
    isRefreshEnabled: Boolean,
    isRefreshing: Boolean,
    onRefresh: () -> Unit,
    onOpenMap: (() -> Unit)?,
    modifier: Modifier = Modifier,
    onClose: (() -> Unit)? = null,
) {
    val name = placeName ?: strings.title

    Surface(
        modifier = modifier.fillMaxWidth(),
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = ForecastControlsElevation,
    ) {
        BoxWithConstraints(modifier = Modifier.windowInsetsPadding(WindowInsets.statusBars)) {
            // Star, four modes and refresh stand next to the name, and the map and Close where they have a button.
            val buttonCount = 2 + listOfNotNull(onOpenMap, onClose).size
            val controlsWidth = CONTROL_SIZE * buttonCount + MODE_PICKER_WIDTH + HORIZONTAL_PADDING * 2
            val nameFitsInRow = maxWidth - controlsWidth >= MIN_NAME_WIDTH_IN_ROW

            Column {
                if (!nameFitsInRow) {
                    ForecastPlaceName(
                        strings = strings,
                        name = name,
                        style = MaterialTheme.typography.titleMedium.copy(lineHeight = NAME_STRIP_LINE_HEIGHT),
                        onClick = onFavoriteClick,
                        contentPadding = PaddingValues(horizontal = 16.dp),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = HORIZONTAL_PADDING)
                        .padding(top = if (nameFitsInRow) 8.dp else 0.dp, bottom = if (nameFitsInRow) 8.dp else 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    ForecastFavoriteButton(strings, isFavorite = isFavorite, onClick = onFavoriteClick)

                    if (nameFitsInRow) {
                        ForecastPlaceName(
                            strings = strings,
                            name = name,
                            style = MaterialTheme.typography.titleLarge,
                            onClick = onFavoriteClick,
                            contentPadding = PaddingValues(start = 4.dp, end = 12.dp),
                            modifier = Modifier.weight(1f).height(CONTROL_SIZE),
                        )
                    }

                    ForecastModePicker(
                        strings = strings,
                        selectedMode = selectedMode,
                        onModeSelected = onModeSelected,
                        modifier = if (nameFitsInRow) Modifier.width(MODE_PICKER_WIDTH) else Modifier.weight(1f),
                    )

                    ForecastRefreshButton(strings, isRefreshEnabled, isRefreshing, onClick = onRefresh)

                    if (onOpenMap != null) {
                        IconButton(onClick = onOpenMap) {
                            Icon(imageVector = Icons.Outlined.Map, contentDescription = strings.openMap)
                        }
                    }
                    if (onClose != null) ForecastCloseButton(strings.closeForecast, onClick = onClose)
                }
            }
        }
    }
}

@Composable
internal fun ForecastFavoriteButton(
    strings: ForecastScreenStrings,
    isFavorite: Boolean,
    onClick: () -> Unit,
) {
    IconButton(onClick = onClick) {
        Icon(
            imageVector = if (isFavorite) Icons.Filled.Star else Icons.Outlined.StarBorder,
            contentDescription = strings.favoriteButtonName(isFavorite),
        )
    }
}

/** The name on one line: a long one shrinks to [MIN_NAME_FONT_SIZE] and then ends in an ellipsis. */
@Composable
internal fun ForecastPlaceName(
    strings: ForecastScreenStrings,
    name: String,
    style: TextStyle,
    onClick: () -> Unit,
    contentPadding: PaddingValues,
    modifier: Modifier = Modifier,
) {
    val screenReaderName = strings.placeName(name)
    Box(
        modifier = modifier.semantics { if (HEADING_HIDES_BUTTON) heading() },
        propagateMinConstraints = true,
    ) {
        Box(
            modifier = Modifier
                .clickable(
                    onClickLabel = strings.openPlaceDialog,
                    role = Role.Button,
                    onClick = onClick,
                )
                .semantics {
                    if (!HEADING_HIDES_BUTTON) heading()
                    screenReaderName?.let { contentDescription = it }
                }
                .padding(contentPadding),
            contentAlignment = Alignment.CenterStart,
        ) {
            Text(
                text = name,
                style = style,
                autoSize = TextAutoSize.StepBased(
                    minFontSize = MIN_NAME_FONT_SIZE,
                    maxFontSize = style.fontSize,
                    stepSize = NAME_FONT_SIZE_STEP,
                ),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/** In a browser an element has one role, so there the heading has to be an element around the button. */
internal expect val HEADING_HIDES_BUTTON: Boolean

@Composable
internal fun ForecastRefreshButton(
    strings: ForecastScreenStrings,
    enabled: Boolean,
    isRefreshing: Boolean,
    onClick: () -> Unit,
) {
    val refreshDescription = strings.refresh
    IconButton(
        onClick = onClick,
        enabled = enabled && !isRefreshing,
        modifier = Modifier.semantics {
            contentDescription = refreshDescription
        },
    ) {
        if (isRefreshing) {
            CircularProgressIndicator(
                modifier = Modifier.size(20.dp),
                strokeWidth = 2.dp,
            )
        } else {
            Icon(
                imageVector = Icons.Outlined.Refresh,
                contentDescription = null,
            )
        }
    }
}

/** Leaves only the map on the screen. */
@Composable
fun ForecastCloseButton(label: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    IconButton(onClick = onClick, modifier = modifier.testTag(ForecastTestTags.CLOSE_BUTTON)) {
        Icon(imageVector = Icons.Outlined.Close, contentDescription = label)
    }
}

/** Marks the header, or the column beside the chart, off from the chart. */
internal val ForecastControlsElevation = 2.dp

private val CONTROL_SIZE = 48.dp
private val MODE_PICKER_WIDTH = CONTROL_SIZE * 4
private val HORIZONTAL_PADDING = 4.dp
private val MIN_NAME_WIDTH_IN_ROW = 160.dp

private val NAME_STRIP_LINE_HEIGHT = 22.sp
private val MIN_NAME_FONT_SIZE = 12.sp
private val NAME_FONT_SIZE_STEP = 0.5.sp

@Preview(showBackground = true, widthDp = 320)
@Preview(showBackground = true, widthDp = 600)
@Composable
private fun ForecastTopBarPreview() {
    CloudbasePredictorTheme {
        ForecastTopBar(
            strings = PreviewForecastScreenStrings,
            placeName = "${ForecastPreviewData.savedPlace.latitude}, ${ForecastPreviewData.savedPlace.longitude}",
            isFavorite = false,
            selectedMode = ForecastMode.THERMIC,
            onModeSelected = {},
            onFavoriteClick = {},
            isRefreshEnabled = true,
            isRefreshing = false,
            onRefresh = {},
            onOpenMap = {},
        )
    }
}

@Preview(showBackground = true)
@Composable
private fun ForecastTopBarFavoritePreview() {
    CloudbasePredictorTheme {
        ForecastTopBar(
            strings = PreviewForecastScreenStrings,
            placeName = ForecastPreviewData.savedPlace.name,
            isFavorite = ForecastPreviewData.savedPlace.isFavorite,
            selectedMode = ForecastMode.THERMIC,
            onModeSelected = {},
            onFavoriteClick = {},
            isRefreshEnabled = true,
            isRefreshing = true,
            onRefresh = {},
            onOpenMap = {},
        )
    }
}
