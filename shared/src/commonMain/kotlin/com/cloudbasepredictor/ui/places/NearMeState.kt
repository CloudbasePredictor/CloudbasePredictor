package com.cloudbasepredictor.ui.places

import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.setValue
import com.cloudbasepredictor.model.PlaceLocation
import com.cloudbasepredictor.model.SavedPlace
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

/** What the platform may do with the location when Near me is tapped. */
enum class LocationAccess {
    /** The location may be used. */
    ALLOWED,

    /** The platform asks the user first: the system prompt or that of the browser. */
    ASK,

    /** The user refused it; only the settings can allow it again. */
    DENIED,
}

/** Where Near me stands; [Off] while its card is closed. */
sealed interface NearMeStatus {
    data object Off : NearMeStatus

    /** The system or the browser asks the user for the location. */
    data object Asking : NearMeStatus

    /** The location may be used, but the device has no fix yet. */
    data object Waiting : NearMeStatus

    /** No fix came within the timeout; a later one still shows. */
    data object TimedOut : NearMeStatus

    data object Denied : NearMeStatus

    /** The map has gone to [location]. */
    data class Found(val location: PlaceLocation) : NearMeStatus
}

/** What a button of the Near me card does. */
enum class NearMeAction {
    SHOW_FORECAST,

    /** Taps Near me again: the platform checks the access and waits for a fix anew. */
    RETRY,
    OPEN_SETTINGS,
}

/** The texts of the Near me card in the language of the app. */
data class NearMeTexts(
    val title: String,
    val asking: String,
    val waiting: String,
    val timedOut: String,
    val denied: String,
    val showForecast: String,
    val retry: String,
    /** Null where the platform cannot open its settings, as in the browser: its card offers to try again. */
    val openSettings: String?,
)

/** The "My location" card: [message] says where the device is or why it is not known yet. */
data class NearMeCard(
    val title: String,
    val message: String,
    val action: NearMeAction?,
    val actionLabel: String?,
    /** Whether the card waits for the user or the device, so that a platform can show it is busy. */
    val isWaiting: Boolean,
)

/**
 * Near me, the same on Android and in the browser: the map goes to the device and shows the "My location"
 * card, and the card says what stands in the way until then. The platform asks for the access and reports
 * its answer and each fix; this state decides what the card says. [NearMeEffects] times the wait.
 *
 * The one entry point is [start], which the platform calls from its Near me control.
 */
@Stable
class NearMeState(
    status: NearMeStatus = NearMeStatus.Off,
    /** How long the card waits for a fix before it says that none came. */
    val timeout: Duration = NEAR_ME_TIMEOUT,
) {
    var status by mutableStateOf(status)
        private set

    /** Changes with each new wait, so that the timeout counts from the latest tap. */
    var attempt by mutableIntStateOf(0)
        private set

    /** Where the map flies once the device is found. */
    var flyTarget by mutableStateOf<FlyTarget?>(null)
        private set

    val isShown: Boolean
        get() = status != NearMeStatus.Off

    /** A tap on Near me; [location] is the fix the platform already has, if any. */
    fun start(access: LocationAccess, location: PlaceLocation?) {
        when (access) {
            LocationAccess.ALLOWED -> allowed(location)
            LocationAccess.ASK -> {
                attempt++
                status = NearMeStatus.Asking
            }
            LocationAccess.DENIED -> denied()
        }
    }

    /** The user allowed the location, or it was allowed already. */
    fun allowed(location: PlaceLocation?) {
        if (location != null) {
            found(location)
        } else {
            attempt++
            status = NearMeStatus.Waiting
        }
    }

    fun denied() {
        status = NearMeStatus.Denied
    }

    /** A new fix, or null once the location is lost. Found only while the card waits for it. */
    fun locationChanged(location: PlaceLocation?) {
        if (location == null) return
        val current = status
        if (current == NearMeStatus.Asking || current == NearMeStatus.Waiting || current == NearMeStatus.TimedOut) {
            found(location)
        }
    }

    /**
     * The wait of [attempt] is over; ignored when a later tap or answer started a new one. The question counts as
     * waiting too: a browser may keep saying that it asks after the user allowed, and then no fix may come.
     */
    fun timedOut(attempt: Int) {
        if (status.isTimed && attempt == this.attempt) status = NearMeStatus.TimedOut
    }

    fun dismiss() {
        status = NearMeStatus.Off
    }

    private fun found(location: PlaceLocation) {
        status = NearMeStatus.Found(location)
        flyTarget = FlyTarget(location, (flyTarget?.count ?: 0) + 1)
    }

    /** The card in [texts]; null while it is closed. */
    fun card(texts: NearMeTexts): NearMeCard? = status.card(texts)

    companion object {
        /** Turning the device keeps the card; a wait starts its timeout again. */
        val Saver: Saver<NearMeState, Any> = listSaver(
            save = { state ->
                val found = state.status as? NearMeStatus.Found
                listOf(
                    state.status.kind.name,
                    found?.location?.latitude ?: Double.NaN,
                    found?.location?.longitude ?: Double.NaN,
                    state.timeout.inWholeMilliseconds,
                )
            },
            restore = { saved ->
                val latitude = saved[1] as Double
                val status = if (saved[0] == NearMeKind.FOUND.name) {
                    NearMeStatus.Found(PlaceLocation(latitude = latitude, longitude = saved[2] as Double))
                } else {
                    STATUSES.firstOrNull { it.kind.name == saved[0] } ?: NearMeStatus.Off
                }
                NearMeState(status, timeout = (saved[3] as Long).milliseconds)
            },
        )

        private val STATUSES = listOf(
            NearMeStatus.Off,
            NearMeStatus.Asking,
            NearMeStatus.Waiting,
            NearMeStatus.TimedOut,
            NearMeStatus.Denied,
        )
    }
}

/** Which [NearMeStatus] it is, without its data: for the saved state and the pages of the browser. */
enum class NearMeKind { OFF, ASKING, WAITING, TIMED_OUT, DENIED, FOUND }

val NearMeStatus.kind: NearMeKind
    get() = when (this) {
        NearMeStatus.Off -> NearMeKind.OFF
        NearMeStatus.Asking -> NearMeKind.ASKING
        NearMeStatus.Waiting -> NearMeKind.WAITING
        NearMeStatus.TimedOut -> NearMeKind.TIMED_OUT
        NearMeStatus.Denied -> NearMeKind.DENIED
        is NearMeStatus.Found -> NearMeKind.FOUND
    }

/** The card of this status in [texts]; null for [NearMeStatus.Off]. */
fun NearMeStatus.card(texts: NearMeTexts): NearMeCard? {
    fun card(message: String, action: NearMeAction?, label: String?, isWaiting: Boolean = false) =
        NearMeCard(texts.title, message, action, label, isWaiting)
    return when (this) {
        NearMeStatus.Off -> null
        NearMeStatus.Asking -> card(texts.asking, action = null, label = null, isWaiting = true)
        NearMeStatus.Waiting -> card(texts.waiting, action = null, label = null, isWaiting = true)
        NearMeStatus.TimedOut -> card(texts.timedOut, NearMeAction.RETRY, texts.retry)
        NearMeStatus.Denied -> if (texts.openSettings != null) {
            card(texts.denied, NearMeAction.OPEN_SETTINGS, texts.openSettings)
        } else {
            card(texts.denied, NearMeAction.RETRY, texts.retry)
        }
        is NearMeStatus.Found -> card(
            message = SavedPlace.fromCoordinates(location.latitude, location.longitude).name,
            action = NearMeAction.SHOW_FORECAST,
            label = texts.showForecast,
        )
    }
}

/** How long Near me waits for a fix before it says that none came. */
val NEAR_ME_TIMEOUT: Duration = 15.seconds

/** Whether [NearMeEffects] times this status: the question and the wait for a fix. */
val NearMeStatus.isTimed: Boolean
    get() = this == NearMeStatus.Asking || this == NearMeStatus.Waiting
