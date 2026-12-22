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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.cloudbasepredictor.R
import com.cloudbasepredictor.model.ForecastMode
import com.cloudbasepredictor.ui.preview.PreviewData
import com.cloudbasepredictor.ui.theme.CloudbasePredictorTheme

@Composable
internal fun ForecastTopBar(
    placeName: String?,
    isFavorite: Boolean,
    selectedMode: ForecastMode,
    onModeSelected: (ForecastMode) -> Unit,
    onFavoriteClick: () -> Unit,
    isRefreshEnabled: Boolean,
    isRefreshing: Boolean,
    onRefresh: () -> Unit,
    onOpenMap: () -> Unit,
) {
    val name = placeName ?: stringResource(R.string.title_forecast)

    Surface(
        modifier = Modifier.fillMaxWidth(),
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 2.dp,
    ) {
        BoxWithConstraints(modifier = Modifier.windowInsetsPadding(WindowInsets.statusBars)) {
            val nameFitsInRow = maxWidth - SINGLE_ROW_CONTROLS_WIDTH >= MIN_NAME_WIDTH_IN_ROW

            Column {
                if (!nameFitsInRow) {
                    ForecastPlaceName(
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
                    ForecastFavoriteButton(isFavorite = isFavorite, onClick = onFavoriteClick)

                    if (nameFitsInRow) {
                        ForecastPlaceName(
                            name = name,
                            style = MaterialTheme.typography.titleLarge,
                            onClick = onFavoriteClick,
                            contentPadding = PaddingValues(start = 4.dp, end = 12.dp),
                            modifier = Modifier.weight(1f).height(CONTROL_SIZE),
                        )
                    }

                    ForecastModePicker(
                        selectedMode = selectedMode,
                        onModeSelected = onModeSelected,
                        modifier = if (nameFitsInRow) Modifier.width(MODE_PICKER_WIDTH) else Modifier.weight(1f),
                    )

                    ForecastRefreshButton(
                        enabled = isRefreshEnabled,
                        isRefreshing = isRefreshing,
                        onClick = onRefresh,
                    )

                    IconButton(onClick = onOpenMap) {
                        Icon(
                            imageVector = Icons.Outlined.Map,
                            contentDescription = stringResource(R.string.cd_open_map),
                        )
                    }
                }
            }
        }
    }
}

@Composable
@Suppress("FunctionNaming")
private fun ForecastFavoriteButton(
    isFavorite: Boolean,
    onClick: () -> Unit,
) {
    IconButton(onClick = onClick) {
        Icon(
            imageVector = if (isFavorite) Icons.Filled.Star else Icons.Outlined.StarBorder,
            contentDescription = stringResource(R.string.cd_favorites),
        )
    }
}

/** The name on one line: a long one shrinks to [MIN_NAME_FONT_SIZE] and then ends in an ellipsis. */
@Composable
@Suppress("FunctionNaming")
private fun ForecastPlaceName(
    name: String,
    style: TextStyle,
    onClick: () -> Unit,
    contentPadding: PaddingValues,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier
            .clickable(
                onClickLabel = stringResource(R.string.cd_favorites),
                role = Role.Button,
                onClick = onClick,
            )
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

@Composable
@Suppress("FunctionNaming")
private fun ForecastRefreshButton(
    enabled: Boolean,
    isRefreshing: Boolean,
    onClick: () -> Unit,
) {
    val refreshDescription = stringResource(R.string.action_refresh)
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

private val CONTROL_SIZE = 48.dp
private val MODE_PICKER_WIDTH = CONTROL_SIZE * 4
private val HORIZONTAL_PADDING = 4.dp

// Star, four modes, refresh and map next to the name.
private val SINGLE_ROW_CONTROLS_WIDTH = CONTROL_SIZE * 3 + MODE_PICKER_WIDTH + HORIZONTAL_PADDING * 2
private val MIN_NAME_WIDTH_IN_ROW = 160.dp

private val NAME_STRIP_LINE_HEIGHT = 22.sp
private val MIN_NAME_FONT_SIZE = 12.sp
private val NAME_FONT_SIZE_STEP = 0.5.sp

@Preview(showBackground = true, widthDp = 320)
@Preview(showBackground = true, widthDp = 600)
@Composable
@Suppress("FunctionNaming")
private fun ForecastTopBarPreview() {
    CloudbasePredictorTheme {
        ForecastTopBar(
            placeName = "${PreviewData.savedPlace.latitude}, ${PreviewData.savedPlace.longitude}",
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
            placeName = PreviewData.savedPlace.name,
            isFavorite = PreviewData.savedPlace.isFavorite,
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
