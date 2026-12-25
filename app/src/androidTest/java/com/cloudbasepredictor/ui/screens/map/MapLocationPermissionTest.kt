package com.cloudbasepredictor.ui.screens.map

import android.Manifest
import android.app.Activity
import android.app.Instrumentation
import android.content.IntentFilter
import android.os.Build
import android.os.ParcelFileDescriptor
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.lifecycle.Lifecycle
import androidx.test.filters.SdkSuppress
import androidx.test.platform.app.InstrumentationRegistry
import com.cloudbasepredictor.R
import com.cloudbasepredictor.ui.components.MapTestTags
import com.cloudbasepredictor.ui.theme.CloudbasePredictorTheme
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test

/** The user denied the location for good and grants it in the settings after all. */
@SdkSuppress(minSdkVersion = Build.VERSION_CODES.TIRAMISU)
class MapLocationPermissionTest {
    /**
     * The v2 rule queues coroutine resumptions instead of running them where they are resumed.
     * The location provider resumes from its own thread, and the v1 rule then ran the map's
     * composition there, which MapLibre rejects. The app composes on the main thread.
     */
    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext
    private val settingsMonitor = Instrumentation.ActivityMonitor(
        IntentFilter(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply { addDataScheme("package") },
        Instrumentation.ActivityResult(Activity.RESULT_OK, null),
        true,
    )

    @Before
    fun denyForGood() {
        PERMISSIONS.forEach { shell("pm set-permission-flags ${context.packageName} $it user-set user-fixed") }
        instrumentation.addMonitor(settingsMonitor)
        shell("appops set com.android.shell android:mock_location allow")
        shell("cmd location set-location-enabled true")
        PROVIDERS.forEach {
            shell("cmd location providers add-test-provider $it")
            shell("cmd location providers set-test-provider-enabled $it true")
        }
    }

    /** Taking the permission back at once would end the process of the tests. */
    @After
    fun restore() {
        instrumentation.removeMonitor(settingsMonitor)
        PROVIDERS.forEach { shell("cmd location providers remove-test-provider $it") }
        PERMISSIONS.forEach { shell("pm clear-permission-flags ${context.packageName} $it user-set user-fixed") }
        context.revokeSelfPermissionsOnKill(PERMISSIONS)
    }

    @Test
    fun locationDeniedForGood_leadsToTheSettings_andIsUsedAfterwards() {
        val isShown = mutableStateOf(true)
        var camera: Pair<Double, Double>? = null
        composeRule.setContent {
            CloudbasePredictorTheme {
                if (isShown.value) {
                    MapScreen(
                        uiState = MapUiState(),
                        onMapTapped = { _, _ -> },
                        onFavoriteTapped = {},
                        onLaunchSiteTapped = {},
                        onOpenForecast = {},
                        onSaveCameraPosition = { latitude, longitude, _ -> camera = latitude to longitude },
                    )
                }
            }
        }

        composeRule.onNodeWithTag(MapTestTags.CURRENT_LOCATION_BUTTON).performClick()
        val action = context.getString(R.string.action_open_settings)
        composeRule.waitUntil(TIMEOUT_MILLIS) {
            // The permission request covers the screen for a moment.
            composeRule.onAllNodes(hasText(action)).fetchSemanticsNodes(atLeastOneRootRequired = false).isNotEmpty()
        }
        composeRule.onNodeWithText(context.getString(R.string.map_location_permission_denied)).assertIsDisplayed()
        composeRule.onNodeWithText(action).performClick()
        composeRule.waitUntil(TIMEOUT_MILLIS) { settingsMonitor.hits == 1 }

        val scenario = composeRule.activityRule.scenario
        scenario.moveToState(Lifecycle.State.CREATED)
        PERMISSIONS.forEach { instrumentation.uiAutomation.grantRuntimePermission(context.packageName, it) }
        scenario.moveToState(Lifecycle.State.RESUMED)
        repeat(LOCATION_UPDATES) {
            PROVIDERS.forEach {
                shell("cmd location providers set-test-provider-location $it --location $LATITUDE,$LONGITUDE")
            }
            composeRule.waitForIdle()
            Thread.sleep(LOCATION_INTERVAL_MILLIS)
        }
        composeRule.runOnUiThread { isShown.value = false }
        composeRule.waitForIdle()

        val (latitude, longitude) = requireNotNull(camera)
        assertEquals(LATITUDE, latitude, CAMERA_TOLERANCE_DEGREES)
        assertEquals(LONGITUDE, longitude, CAMERA_TOLERANCE_DEGREES)
    }

    private fun shell(command: String): String =
        ParcelFileDescriptor.AutoCloseInputStream(instrumentation.uiAutomation.executeShellCommand(command))
            .bufferedReader().use { it.readText() }

    private companion object {
        val PERMISSIONS = listOf(
            Manifest.permission.ACCESS_FINE_LOCATION,
            Manifest.permission.ACCESS_COARSE_LOCATION,
        )
        val PROVIDERS = listOf("gps", "network", "fused")
        const val LATITUDE = 47.5
        const val LONGITUDE = 11.5
        const val CAMERA_TOLERANCE_DEGREES = 0.01
        const val LOCATION_UPDATES = 8
        const val LOCATION_INTERVAL_MILLIS = 1_000L
        const val TIMEOUT_MILLIS = 15_000L
    }
}
