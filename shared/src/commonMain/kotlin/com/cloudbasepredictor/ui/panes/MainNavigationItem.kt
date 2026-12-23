package com.cloudbasepredictor.ui.panes

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Map
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Star
import androidx.compose.material.icons.outlined.WbCloudy
import androidx.compose.ui.graphics.vector.ImageVector

/** What [MainNavigationRail] leads to. */
enum class MainNavigationItem(internal val icon: ImageVector) {
    FAVORITES(Icons.Outlined.Star),
    MAP(Icons.Outlined.Map),
    FORECAST(Icons.Outlined.WbCloudy),
    SETTINGS(Icons.Outlined.Settings),
    ;

    val testTag: String get() = "navigation_${name.lowercase()}"
}
