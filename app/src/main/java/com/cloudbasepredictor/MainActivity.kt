package com.cloudbasepredictor

import android.content.Intent
import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.runtime.CompositionLocalProvider
import com.cloudbasepredictor.data.place.SavedSharedLink
import com.cloudbasepredictor.data.place.SharedFavoritesInbox
import com.cloudbasepredictor.ui.CloudbasePredictorApp
import dev.zacsweers.metrox.viewmodel.LocalMetroViewModelFactory

class MainActivity : AppCompatActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val appGraph = (application as CloudbasePredictorApplication).appGraph
        // A link is read once: after a restart of the activity the window that shows it is restored instead,
        // and a task reopened from the recent apps brings back the intent of a link that was answered.
        val fromRecents = (intent.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY) != 0
        if (savedInstanceState == null && !fromRecents) receiveFavoritesLink(intent)
        // After the process was ended, the places of a link that was not answered yet, with their ticks.
        savedInstanceState?.restoreSharedFavorites(appGraph.sharedFavoritesInbox)

        setContent {
            CompositionLocalProvider(
                LocalMetroViewModelFactory provides appGraph.metroViewModelFactory,
            ) {
                CloudbasePredictorApp(
                    databaseErrorManager = appGraph.databaseErrorManager,
                    themePreference = appGraph.userPreferences.themePreference,
                    panePreferences = appGraph.panePreferences,
                    forecastMapLoads = appGraph.forecastMapLoads,
                )
            }
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        val inbox = (application as CloudbasePredictorApplication).appGraph.sharedFavoritesInbox
        outState.putInt(SHARED_FAVORITES_RECEIVED_KEY, inbox.received.value)
        inbox.toSaved()?.let { saved ->
            outState.putString(SHARED_FAVORITES_KEY, saved.payload)
            outState.putIntArray(SHARED_FAVORITES_UNTICKED_KEY, saved.unticked)
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        receiveFavoritesLink(intent)
    }

    /** A link of shared favorites, from the web app or another app; the map then asks before it adds them. */
    private fun receiveFavoritesLink(intent: Intent?) {
        if (intent?.action != Intent.ACTION_VIEW) return
        (application as CloudbasePredictorApplication).appGraph.sharedFavoritesInbox.receive(intent.dataString)
    }
}

private fun Bundle.restoreSharedFavorites(inbox: SharedFavoritesInbox) {
    // A recreation in the same process has the count already.
    if (inbox.received.value == 0) inbox.restoreReceived(getInt(SHARED_FAVORITES_RECEIVED_KEY))
    val payload = getString(SHARED_FAVORITES_KEY) ?: return
    inbox.restore(SavedSharedLink(payload, getIntArray(SHARED_FAVORITES_UNTICKED_KEY) ?: IntArray(0)))
}

private const val SHARED_FAVORITES_KEY = "sharedFavorites"
private const val SHARED_FAVORITES_UNTICKED_KEY = "sharedFavoritesUnticked"
private const val SHARED_FAVORITES_RECEIVED_KEY = "sharedFavoritesReceived"
