package com.cloudbasepredictor

import android.content.Context
import android.content.Intent
import androidx.core.net.toUri
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.cloudbasepredictor.model.FavoritesShareLink
import com.cloudbasepredictor.model.ForecastLink
import com.cloudbasepredictor.model.PlaceLocation
import com.cloudbasepredictor.model.SavedPlace
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith

/** Which links of a browser or a messenger the manifest gives to the app. */
@RunWith(AndroidJUnit4::class)
class SharedFavoritesLinkFilterTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()

    @Test
    fun aLinkOfSharedFavoritesOpensTheApp() {
        val favorites = listOf(SavedPlace.fromCoordinates(47.66, 11.52).copy(name = "Brauneck Süd"))

        assertEquals(listOf(MainActivity::class.java.name), activitiesFor(FavoritesShareLink.toUrl(favorites)))
        // The web app offers its link with the places in the query.
        val fromWebApp = FavoritesShareLink.URL_PREFIX + "?${FavoritesShareLink.QUERY_PARAMETER}=" +
            FavoritesShareLink.encodePayload(favorites)
        assertEquals(listOf(MainActivity::class.java.name), activitiesFor(fromWebApp))
    }

    @Test
    fun otherLinksStayInTheBrowser() {
        listOf(
            ForecastLink(PlaceLocation(47.66, 11.52, "Brauneck")).toUrl(),
            FavoritesShareLink.URL_PREFIX.removeSuffix(FavoritesShareLink.PATH),
            "https://cloudbasepredictor.github.io/Other/${FavoritesShareLink.PATH}",
            FavoritesShareLink.URL_PREFIX.replace("cloudbasepredictor.github.io", "example.org"),
        ).forEach { url -> assertEquals(url, emptyList<String>(), activitiesFor(url)) }
    }

    private fun activitiesFor(url: String): List<String> {
        val open = Intent(Intent.ACTION_VIEW, url.toUri())
            .addCategory(Intent.CATEGORY_BROWSABLE)
            .setPackage(context.packageName)
        return context.packageManager.queryIntentActivities(open, 0).map { it.activityInfo.name }
    }
}
