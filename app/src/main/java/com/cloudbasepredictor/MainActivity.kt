package com.cloudbasepredictor

import android.content.Intent
import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.runtime.CompositionLocalProvider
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

        setContent {
            CompositionLocalProvider(
                LocalMetroViewModelFactory provides appGraph.metroViewModelFactory,
            ) {
                CloudbasePredictorApp(
                    databaseErrorManager = appGraph.databaseErrorManager,
                    themeRepository = appGraph.themeRepository,
                    panePreferences = appGraph.panePreferences,
                )
            }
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
