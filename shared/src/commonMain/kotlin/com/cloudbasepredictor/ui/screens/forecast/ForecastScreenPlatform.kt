@file:Suppress("FunctionNaming", "LongParameterList")

package com.cloudbasepredictor.ui.screens.forecast

import androidx.compose.runtime.Composable
import com.cloudbasepredictor.model.ForecastMode
import com.cloudbasepredictor.model.ForecastModel
import com.cloudbasepredictor.model.SavedPlace
import com.cloudbasepredictor.ui.screens.forecast.views.ForecastOverlayBackHandler

/**
 * What each platform supplies to the forecast screen itself. Dialogs are windows on Android and
 * cards inside the canvas on the web, where the only reliable text field is a native HTML input.
 */
interface ForecastScreenPlatform {
    val overlayBackHandler: ForecastOverlayBackHandler

    /** Writes a moment as the local date and the time of day in the clock format that the app has elsewhere. */
    @Composable
    fun rememberDateTimeFormat(): (Long) -> String

    /** The content scrolls by itself when it is too tall. A dialog without a [title] has its heading there. */
    @Composable
    fun Dialog(
        title: String?,
        onDismiss: () -> Unit,
        confirmActions: @Composable () -> Unit,
        dismissAction: (@Composable () -> Unit)?,
        content: @Composable () -> Unit,
    )

    @Composable
    fun Sheet(onDismiss: () -> Unit, content: @Composable () -> Unit)

    @Composable
    fun NameField(
        value: String,
        onValueChange: (String) -> Unit,
        label: String,
        onSubmit: () -> Unit,
        onCancel: () -> Unit,
    )
}

/** What the user can do on the forecast screen. */
class ForecastScreenActions(
    /** Gets the date (yyyy-MM-dd) of the day. */
    val onDateSelected: (String) -> Unit,
    val onModeSelected: (ForecastMode) -> Unit,
    val onVisibleTopAltitudeChanged: (Float) -> Unit,
    val onStuveHourChanged: (Int) -> Unit,
    val onSaveFavorite: (String) -> Unit,
    val onDeleteFavorite: () -> Unit,
    val onFavoriteSelected: (SavedPlace) -> Unit,
    val onShareLink: () -> Unit,
    val onRefresh: () -> Unit,
    val onModelSelected: (ForecastModel) -> Unit,
    /** Null where the map is always one tap away in the app navigation. */
    val onOpenMap: (() -> Unit)?,
    /** Closes the forecast beside the map; null where it is the only pane. */
    val onClose: (() -> Unit)? = null,
    /** The list of places opened (true) or closed; while it is open it may load the near places. */
    val onPlacesShown: (Boolean) -> Unit = {},
    /** Another place on one of its days, the date as yyyy-MM-dd. */
    val onPlaceDaySelected: (SavedPlace, String) -> Unit = { _, _ -> },
    /** A tap on Load forecast in the list of places. */
    val onLoadPlaceForecast: (SavedPlace) -> Unit = {},
    /** Renames a favorite of the list of places other than the place on screen, which [onSaveFavorite] renames. */
    val onRenameFavorite: (SavedPlace, String) -> Unit = { _, _ -> },
    /** Deletes a favorite of the list of places other than the place on screen, which [onDeleteFavorite] deletes. */
    val onDeleteFavoritePlace: (SavedPlace) -> Unit = {},
    /** Shares the link of a place of the list other than the place on screen, which [onShareLink] shares. */
    val onSharePlaceLink: (SavedPlace) -> Unit = {},
    val terrainMessages: TerrainMessages = TerrainMessages(),
    /** Says that the thermals are calculated without the terrain; cancelled when that has to go. */
    val showTerrainMessage: suspend () -> Unit = {},
)
