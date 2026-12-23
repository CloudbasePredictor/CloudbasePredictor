@file:Suppress("FunctionNaming")

package com.cloudbasepredictor.ui.panes

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.cloudbasepredictor.ui.theme.CloudbasePredictorTheme

/** The icons on the left of a wide window. Every pane on the screen is among the [selected] ones. */
@Composable
fun MainNavigationRail(
    label: (MainNavigationItem) -> String,
    selected: Set<MainNavigationItem>,
    onClick: (MainNavigationItem) -> Unit,
    modifier: Modifier = Modifier,
) {
    NavigationRail(
        modifier = modifier.fillMaxHeight(),
        containerColor = MaterialTheme.colorScheme.surfaceContainer,
    ) {
        // With the browser's own bars a phone can be too short even for this, so the rail scrolls.
        Column(
            modifier = Modifier.verticalScroll(rememberScrollState()),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            MainNavigationItem.entries.forEach { item ->
                NavigationRailItem(
                    selected = item in selected,
                    onClick = { onClick(item) },
                    icon = { Icon(imageVector = item.icon, contentDescription = null) },
                    label = { Text(label(item)) },
                    modifier = Modifier.testTag(item.testTag),
                    colors = NavigationRailItemDefaults.colors(
                        selectedTextColor = MaterialTheme.colorScheme.onSurface,
                    ),
                    alwaysShowLabel = true,
                )
            }
        }
    }
}

@Preview(showBackground = true, heightDp = 360)
@Composable
private fun MainNavigationRailPreview() {
    CloudbasePredictorTheme {
        MainNavigationRail(
            label = { it.name.lowercase() },
            selected = setOf(MainNavigationItem.MAP, MainNavigationItem.FORECAST),
            onClick = {},
        )
    }
}
