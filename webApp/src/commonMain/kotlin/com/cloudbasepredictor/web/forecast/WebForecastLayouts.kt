@file:Suppress("FunctionNaming", "MatchingDeclarationName")

package com.cloudbasepredictor.web.forecast

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.cloudbasepredictor.model.ForecastMode
import com.cloudbasepredictor.web.preview.WebPreviewData

/** What the forecast screen shows, without its arrangement. */
internal class ForecastScreenParts(
    val header: @Composable () -> Unit,
    val selectors: @Composable () -> Unit,
    val dayChips: @Composable () -> Unit,
    val chart: @Composable (Modifier) -> Unit,
    val footer: @Composable () -> Unit,
)

/** Everything in one column, for portrait and desktop. */
@Composable
internal fun PortraitForecastLayout(parts: ForecastScreenParts, modifier: Modifier = Modifier) {
    Column(
        // Cap and center the content on wide desktop screens so the header actions no longer
        // drift to the far edge and the chart stops stretching edge-to-edge. Mirrors the
        // Settings/About destinations (DestinationMaxWidth / ContentMaxWidth); a no-op on
        // phone-width viewports where the available width is already below the cap.
        modifier = modifier
            .widthIn(max = ForecastContentMaxWidth)
            .fillMaxSize()
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        parts.header()
        parts.selectors()
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            parts.dayChips()
        }
        parts.chart(
            Modifier
                .fillMaxWidth()
                .weight(1f),
        )
        parts.footer()
    }
}

/** For a phone on its side: the controls stand left of the chart, which gets the full height. */
@Composable
internal fun LandscapeForecastLayout(parts: ForecastScreenParts, modifier: Modifier = Modifier) {
    Row(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 8.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Column(
            modifier = Modifier
                .width(LandscapeControlsWidth)
                .fillMaxHeight(),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Column(
                modifier = Modifier
                    .weight(1f, fill = false)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                parts.header()
                parts.selectors()
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) { parts.dayChips() }
            }
            // The age of the forecast stays in sight while the controls above scroll.
            parts.footer()
        }
        parts.chart(
            Modifier
                .weight(1f)
                .fillMaxHeight(),
        )
    }
}

// Shared with the Settings/About destinations (DestinationMaxWidth / ContentMaxWidth) so every web
// screen caps and centers its content at the same width on wide desktop displays.
private val ForecastContentMaxWidth = 1_080.dp

/** The view selector with the help button is the widest control. */
private val LandscapeControlsWidth = 244.dp

@Preview(name = "Forecast in phone landscape", widthDp = 660, heightDp = 360, showBackground = true)
@Composable
private fun LandscapeForecastLayoutPreview() {
    MaterialTheme {
        LandscapeForecastLayout(
            parts = ForecastScreenParts(
                header = { Text(WebPreviewData.favoritePlaces.first().name) },
                selectors = { WebForecastModePicker(selectedMode = ForecastMode.STUVE, onModeSelected = {}) },
                dayChips = { FilterChip(selected = true, onClick = {}, label = { Text("Today 18 Apr") }) },
                chart = { chartModifier ->
                    Box(chartModifier.background(MaterialTheme.colorScheme.surfaceContainer))
                },
                footer = { Text("Forecast data by Open-Meteo.com") },
            ),
        )
    }
}
