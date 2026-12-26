@file:Suppress("FunctionNaming")

package com.cloudbasepredictor.ui.screens.map

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.cloudbasepredictor.ui.places.MapSearchState
import com.cloudbasepredictor.ui.places.MapSearchStrings
import com.cloudbasepredictor.ui.places.MapSearchTestTags
import com.cloudbasepredictor.ui.preview.PlacesSheetPreviewData
import com.cloudbasepredictor.ui.theme.CloudbasePredictorTheme

/**
 * The bar at the top of the map that opens the search: it looks like the field that it opens, and it keeps the
 * text of the last search with a button that empties it.
 */
@Composable
internal fun MapSearchBar(
    text: String,
    strings: MapSearchStrings,
    onClick: () -> Unit,
    onClear: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val elevation by animateDpAsState(if (isPressed) 6.dp else 2.dp)
    Surface(
        onClick = onClick,
        modifier = modifier
            .height(SEARCH_BAR_HEIGHT)
            .semantics {
                role = Role.Button
                // With text, the bar would read only that text: the name says that it is the search.
                if (text.isNotEmpty()) contentDescription = strings.placeholder
            }
            .testTag(MapSearchTestTags.BAR),
        shape = RoundedCornerShape(SEARCH_BAR_HEIGHT / 2),
        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.94f),
        contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
        shadowElevation = elevation,
        interactionSource = interactionSource,
    ) {
        Row(
            modifier = Modifier.padding(start = 16.dp, end = if (text.isEmpty()) 16.dp else 0.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Icon(
                imageVector = Icons.Outlined.Search,
                contentDescription = null,
                modifier = Modifier.size(22.dp),
                tint = MaterialTheme.colorScheme.primary,
            )
            Text(
                text = text.ifEmpty { strings.placeholder },
                modifier = Modifier.weight(1f),
                color = MaterialTheme.colorScheme.run { if (text.isEmpty()) onSurfaceVariant else onSurface },
                style = MaterialTheme.typography.bodyLarge,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (text.isNotEmpty()) {
                IconButton(onClick = onClear, modifier = Modifier.testTag(MapSearchTestTags.BAR_CLEAR)) {
                    Icon(Icons.Outlined.Close, contentDescription = strings.clear)
                }
            }
        }
    }
}

/**
 * The field of the open search, which has the focus at once: Back to close the search at the start, and Clear at
 * the end while there is text. The search runs while the user types.
 */
@Composable
internal fun MapSearchField(
    search: MapSearchState,
    strings: MapSearchStrings,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val focus = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    LaunchedEffect(focus) { focus.requestFocus() }
    TextField(
        value = search.text,
        onValueChange = { search.text = it },
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 8.dp)
            .focusRequester(focus)
            .testTag(MapSearchTestTags.FIELD),
        textStyle = MaterialTheme.typography.bodyLarge,
        placeholder = { Text(strings.placeholder, maxLines = 1) },
        leadingIcon = {
            IconButton(onClick = onClose) {
                Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = strings.close)
            }
        },
        trailingIcon = if (search.text.isNotEmpty()) {
            {
                IconButton(onClick = { search.text = "" }) {
                    Icon(Icons.Outlined.Close, contentDescription = strings.clear)
                }
            }
        } else {
            null
        },
        singleLine = true,
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        // The results come while typing; the key of the keyboard only puts the keyboard away to show them.
        keyboardActions = KeyboardActions(onSearch = { keyboard?.hide() }),
        colors = TextFieldDefaults.colors(
            focusedContainerColor = Color.Transparent,
            unfocusedContainerColor = Color.Transparent,
        ),
    )
}

/** As high as the buttons of the map beside it. */
internal val SEARCH_BAR_HEIGHT = 48.dp

@Preview(name = "Search bar and field", widthDp = 360)
@Composable
private fun MapSearchBarPreview() {
    CloudbasePredictorTheme {
        Surface {
            Column(modifier = Modifier.padding(8.dp)) {
                MapSearchBar(
                    text = "",
                    strings = PlacesSheetPreviewData.strings.search,
                    onClick = {},
                    onClear = {},
                    modifier = Modifier.fillMaxWidth(),
                )
                MapSearchBar(
                    text = PlacesSheetPreviewData.searchText,
                    strings = PlacesSheetPreviewData.strings.search,
                    onClick = {},
                    onClear = {},
                    modifier = Modifier.fillMaxWidth(),
                )
                MapSearchField(
                    search = remember { MapSearchState(text = PlacesSheetPreviewData.searchText) },
                    strings = PlacesSheetPreviewData.strings.search,
                    onClose = {},
                )
            }
        }
    }
}
