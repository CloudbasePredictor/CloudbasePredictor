@file:Suppress("FunctionNaming")

package com.cloudbasepredictor.ui.screens.map

import android.content.Context
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.cloudbasepredictor.R
import com.cloudbasepredictor.ui.components.MapTestTags
import com.cloudbasepredictor.ui.components.readableContentWidth
import com.cloudbasepredictor.ui.places.NearMeAction
import com.cloudbasepredictor.ui.places.NearMeCard
import com.cloudbasepredictor.ui.places.NearMeTexts
import com.cloudbasepredictor.ui.places.card
import com.cloudbasepredictor.ui.preview.NearMePreviewData
import com.cloudbasepredictor.ui.theme.CloudbasePredictorTheme

/** The texts of the Near me card in the language of the app. */
@Composable
internal fun rememberNearMeTexts(): NearMeTexts {
    val context = LocalContext.current
    val configuration = LocalConfiguration.current
    return remember(context, configuration) { nearMeTexts(context) }
}

internal fun nearMeTexts(context: Context) = NearMeTexts(
    title = context.getString(R.string.map_near_me_title),
    asking = context.getString(R.string.map_near_me_asking),
    waiting = context.getString(R.string.map_waiting_for_location),
    timedOut = context.getString(R.string.map_near_me_timed_out),
    denied = context.getString(R.string.map_location_permission_denied),
    showForecast = context.getString(R.string.action_show_forecast),
    retry = context.getString(R.string.action_retry),
    openSettings = context.getString(R.string.action_open_settings),
)

/**
 * The "My location" card of Near me, in the place of the card of a selection: where the device is, or why
 * that is not known yet, with what helps on: the forecast, another try or the settings.
 */
@Composable
internal fun MapNearMeCard(
    card: NearMeCard,
    onAction: (NearMeAction) -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .readableContentWidth()
            .padding(start = 16.dp, top = 8.dp, end = 16.dp, bottom = 8.dp),
    ) {
        Card(
            modifier = Modifier.fillMaxWidth().testTag(MapTestTags.SELECTION_CARD),
            shape = RoundedCornerShape(24.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.96f)),
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                // The text scrolls on a short screen or at a large font scale; the buttons stay visible.
                Column(
                    modifier = Modifier
                        .weight(1f, fill = false)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Text(
                        text = card.title,
                        style = MaterialTheme.typography.titleMedium,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        if (card.isWaiting) {
                            CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                        }
                        Text(
                            text = card.message,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            // A screen reader says what changed while the card waits.
                            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                        )
                    }
                }
                NearMeCardActions(card = card, onAction = onAction, onDismiss = onDismiss)
            }
        }
    }
}

@Composable
private fun NearMeCardActions(
    card: NearMeCard,
    onAction: (NearMeAction) -> Unit,
    onDismiss: () -> Unit,
) {
    FlowRow(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        OutlinedButton(
            onClick = onDismiss,
            modifier = Modifier.testTag(MapTestTags.SELECTION_CARD_CLOSE_BUTTON),
        ) {
            Text(text = stringResource(R.string.action_close))
        }
        val action = card.action
        val actionLabel = card.actionLabel
        if (action != null && actionLabel != null) {
            Button(
                onClick = { onAction(action) },
                modifier = Modifier.testTag(MapTestTags.NEAR_ME_ACTION_BUTTON),
            ) {
                Text(text = actionLabel)
            }
        }
    }
}

@Preview(name = "Near me: every state", showBackground = true, heightDp = 900)
@Composable
private fun MapNearMeCardPreview() {
    CloudbasePredictorTheme {
        Column {
            NearMePreviewData.statuses.forEach { status ->
                status.card(NearMePreviewData.texts)?.let { MapNearMeCard(card = it, onAction = {}, onDismiss = {}) }
            }
        }
    }
}
