package com.cloudbasepredictor.testutil

import android.app.Activity
import android.view.ViewGroup
import androidx.core.view.allViews
import androidx.test.platform.app.InstrumentationRegistry
import com.cloudbasepredictor.model.ForecastMapLocation
import org.maplibre.android.maps.MapView

/** On the main thread. */
internal fun Activity.findMapView(): MapView? =
    (window.decorView as ViewGroup).allViews.filterIsInstance<MapView>().firstOrNull()

/** Where the real map in the window stands, null while there is none or it still starts. */
internal fun Activity.mapCenter(): ForecastMapLocation? {
    var center: ForecastMapLocation? = null
    InstrumentationRegistry.getInstrumentation().runOnMainSync {
        findMapView()?.getMapAsync { map ->
            center = map.cameraPosition.target?.let { ForecastMapLocation(it.latitude, it.longitude) }
        }
    }
    return center
}
