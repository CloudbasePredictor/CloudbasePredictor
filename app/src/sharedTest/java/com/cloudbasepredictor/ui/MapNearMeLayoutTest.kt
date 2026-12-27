package com.cloudbasepredictor.ui

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.cloudbasepredictor.testutil.checkLayouts
import com.cloudbasepredictor.testutil.layoutCasesWithRail
import com.cloudbasepredictor.ui.components.MapTestTags
import com.cloudbasepredictor.ui.places.NearMeState
import com.cloudbasepredictor.ui.places.card
import com.cloudbasepredictor.ui.preview.NearMePreviewData
import com.cloudbasepredictor.ui.screens.map.MapScreen
import com.cloudbasepredictor.ui.screens.map.MapUiState
import kotlin.time.Duration.Companion.hours
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** The "My location" card of Near me in the layout cases of the map. */
@RunWith(AndroidJUnit4::class)
class MapNearMeLayoutTest {
    @get:Rule
    val composeRule = createComposeRule()

    /** The "My location" card of Near me in each of its states keeps its buttons and the map's apart. */
    @Test
    fun mapNearMeCard_keepsControlsApart() {
        composeRule.checkLayouts(
            cases = layoutCasesWithRail(*LANGUAGES),
            variants = NearMePreviewData.statuses,
            content = { status ->
                CompositionLocalProvider(LocalInspectionMode provides true) {
                    MapScreen(
                        uiState = MapUiState(),
                        onMapTapped = { _, _ -> },
                        onFavoriteTapped = {},
                        onLaunchSiteTapped = {},
                        onOpenForecast = {},
                        onSaveCameraPosition = { _, _, _ -> },
                        // Long enough that no wait ends while the layouts are checked.
                        nearMe = remember(status) { NearMeState(status, timeout = 1.hours) },
                    )
                }
            },
        ) { status ->
            checkMapChrome(topTags = listOf(MapTestTags.FAVORITES_CHIP, MapTestTags.SETTINGS_BUTTON), hasCard = true)
            val hasAction = status.card(NearMePreviewData.texts)?.action != null
            val cardControls = listOfNotNull(
                node(hasTestTag(MapTestTags.SELECTION_CARD_CLOSE_BUTTON)),
                if (hasAction) node(hasTestTag(MapTestTags.NEAR_ME_ACTION_BUTTON)) else null,
            )
            checkControls(cardControls)
        }
    }

    private companion object {
        val LANGUAGES = arrayOf("en", "de", "ru")
    }
}
