@file:Suppress("FunctionNaming")

package com.cloudbasepredictor.ui.places

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.cloudbasepredictor.ui.preview.LaunchSitePreviewData
import com.cloudbasepredictor.ui.theme.CloudbasePredictorTheme

/** "Restricted" or "Closed" beside the name of a launch site, on its card and in the list. */
@Composable
fun LaunchSiteStatusChip(status: LaunchSiteStatusLabel, modifier: Modifier = Modifier) {
    Surface(
        modifier = modifier.testTag(LAUNCH_SITE_STATUS_TAG),
        shape = RoundedCornerShape(8.dp),
        color = if (status.isClosed) MaterialTheme.colorScheme.error else RestrictedColor,
        contentColor = if (status.isClosed) MaterialTheme.colorScheme.onError else OnRestrictedColor,
    ) {
        Text(
            text = status.text,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.SemiBold,
        )
    }
}

const val LAUNCH_SITE_STATUS_TAG = "launch_site_status"

/** The same in light and dark. */
private val RestrictedColor = Color(0xFFF2B14C)
private val OnRestrictedColor = Color(0xFF2E2112)

@Preview
@Composable
private fun LaunchSiteStatusChipPreview() {
    CloudbasePredictorTheme {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            LaunchSitePreviewData.statusLabels.forEach { LaunchSiteStatusChip(it) }
        }
    }
}
