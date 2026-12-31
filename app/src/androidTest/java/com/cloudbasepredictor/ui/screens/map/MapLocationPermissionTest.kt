package com.cloudbasepredictor.ui.screens.map

import android.Manifest
import android.app.Activity
import android.app.Instrumentation
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationManager
import android.location.provider.ProviderProperties
import android.os.Build
import android.os.SystemClock
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.lifecycle.Lifecycle
import androidx.test.filters.SdkSuppress
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.BySelector
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.Until
import com.cloudbasepredictor.R
import com.cloudbasepredictor.model.PlaceLocation
import com.cloudbasepredictor.testutil.shell
import com.cloudbasepredictor.ui.components.MapTestTags
import com.cloudbasepredictor.ui.places.NearMeState
import com.cloudbasepredictor.ui.theme.CloudbasePredictorTheme
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assume.assumeFalse
import org.junit.Before
import org.junit.FixMethodOrder
import org.junit.Rule
import org.junit.Test
import org.junit.runners.MethodSorters
import java.util.regex.Pattern
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

/**
 * Near me through the real permission of the system: the prompt, a refusal that leads to the settings, the
 * "My location" card once allowed, and the wait for a fix that does not come.
 *
 * The permission, once granted, stays for the rest of the process: taking it back would end the process of
 * the tests. So the test that needs it not granted yet runs first, by name.
 */
@SdkSuppress(minSdkVersion = Build.VERSION_CODES.TIRAMISU)
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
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
    private val locationManager = context.getSystemService(LocationManager::class.java)

    /** The prompt is a window of the system, which Compose does not see. */
    private val device = UiDevice.getInstance(instrumentation)
    private val settingsMonitor = Instrumentation.ActivityMonitor(
        IntentFilter(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply { addDataScheme("package") },
        Instrumentation.ActivityResult(Activity.RESULT_OK, null),
        true,
    )
    private val isShown = mutableStateOf(true)
    private var camera: Pair<Double, Double>? = null
    private val openedForecasts = mutableListOf<PlaceLocation>()

    @Before
    fun setUp() {
        instrumentation.addMonitor(settingsMonitor)
        // No public API: only the user picks the mock location app and switches the location on.
        shell("appops set ${context.packageName} android:mock_location allow")
        shell("cmd location set-location-enabled true")
        PROVIDERS.forEach {
            locationManager.addTestProvider(it, ProviderProperties.Builder().build())
            locationManager.setTestProviderEnabled(it, true)
        }
    }

    /** Taking the permission back at once would end the process of the tests. */
    @After
    fun restore() {
        instrumentation.removeMonitor(settingsMonitor)
        PROVIDERS.forEach { locationManager.removeTestProvider(it) }
        // No public API lets the system ask again after a refusal.
        PERMISSIONS.forEach { shell("pm clear-permission-flags ${context.packageName} $it user-set user-fixed") }
        context.revokeSelfPermissionsOnKill(PERMISSIONS)
    }

    @Test
    fun a_notAllowedYet_showsTheSystemPrompt_andARefusalLeadsToTheSettings() {
        assumeFalse("the location was allowed earlier in this process", isGranted())
        showMap()

        refuseLocation()

        composeRule.onNodeWithText(context.getString(R.string.map_location_permission_denied)).assertIsDisplayed()
    }

    @Test
    fun b_deniedForGood_leadsToTheSettings_andShowsMyLocationAfterwards() {
        showMap()
        // Android asks twice and then no more.
        repeat(2) { refuseLocation() }

        composeRule.onNodeWithTag(MapTestTags.NEAR_ME_BUTTON).performClick()
        val action = context.getString(R.string.action_open_settings)
        // The permission request covers the screen for a moment.
        waitForText(action)
        composeRule.onNodeWithText(context.getString(R.string.map_location_permission_denied)).assertIsDisplayed()
        composeRule.onNodeWithText(action).performClick()
        waitUntil { settingsMonitor.hits == 1 }

        val scenario = composeRule.activityRule.scenario
        scenario.moveToState(Lifecycle.State.CREATED)
        PERMISSIONS.forEach { instrumentation.uiAutomation.grantRuntimePermission(context.packageName, it) }
        scenario.moveToState(Lifecycle.State.RESUMED)
        repeat(LOCATION_UPDATES) {
            PROVIDERS.forEach {
                locationManager.setTestProviderLocation(it, testLocation(it))
            }
            composeRule.waitForIdle()
            Thread.sleep(LOCATION_INTERVAL_MILLIS)
        }

        // The "My location" card names the place by its coordinates and opens its forecast.
        composeRule.onNodeWithText(context.getString(R.string.map_near_me_title)).assertIsDisplayed()
        composeRule.onNodeWithText("47.5000, 11.5000").assertIsDisplayed()
        composeRule.onNodeWithTag(MapTestTags.NEAR_ME_ACTION_BUTTON).performClick()
        composeRule.runOnIdle {
            val opened = openedForecasts.single()
            assertEquals(LATITUDE, opened.latitude, CAMERA_TOLERANCE_DEGREES)
            assertEquals(LONGITUDE, opened.longitude, CAMERA_TOLERANCE_DEGREES)
        }
        // Back closes the card.
        composeRule.runOnUiThread { composeRule.activity.onBackPressedDispatcher.onBackPressed() }
        composeRule.onNodeWithText(context.getString(R.string.map_near_me_title)).assertDoesNotExist()

        composeRule.runOnUiThread { isShown.value = false }
        composeRule.waitForIdle()
        val (latitude, longitude) = requireNotNull(camera)
        assertEquals(LATITUDE, latitude, CAMERA_TOLERANCE_DEGREES)
        assertEquals(LONGITUDE, longitude, CAMERA_TOLERANCE_DEGREES)
    }

    @Test
    fun c_allowedWithoutAFix_waits_thenSaysSo_andBackClosesTheCard() {
        PERMISSIONS.forEach { instrumentation.uiAutomation.grantRuntimePermission(context.packageName, it) }
        // The test providers stand in for the real ones and report no fix. Turning the location off instead
        // makes Google Play services cover the app with a warning.
        showMap(NearMeState(timeout = SHORT_TIMEOUT))

        composeRule.onNodeWithTag(MapTestTags.NEAR_ME_BUTTON).performClick()
        composeRule.onNodeWithText(context.getString(R.string.map_waiting_for_location)).assertIsDisplayed()
        // The wait counts on the clock of the test, which runs on by itself only while frames are drawn.
        composeRule.mainClock.advanceTimeBy(SHORT_TIMEOUT.inWholeMilliseconds + CLOCK_SLACK_MILLIS)
        waitForText(context.getString(R.string.map_near_me_timed_out))
        composeRule.onNodeWithText(context.getString(R.string.action_retry)).assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.action_retry)).performClick()
        composeRule.onNodeWithText(context.getString(R.string.map_waiting_for_location)).assertIsDisplayed()

        composeRule.runOnUiThread { composeRule.activity.onBackPressedDispatcher.onBackPressed() }
        composeRule.waitForIdle()
        assertEquals(0, composeRule.onAllNodes(hasTestTag(MapTestTags.SELECTION_CARD)).fetchSemanticsNodes().size)
    }

    private fun showMap(nearMe: NearMeState = NearMeState()) {
        composeRule.setContent {
            CloudbasePredictorTheme {
                if (isShown.value) {
                    MapScreen(
                        uiState = MapUiState(),
                        onMapTapped = { _, _ -> },
                        onFavoriteTapped = {},
                        onLaunchSiteTapped = {},
                        onOpenForecast = {},
                        onOpenForecastAt = { openedForecasts += it },
                        onSaveCameraPosition = { latitude, longitude, _ -> camera = latitude to longitude },
                        nearMe = nearMe,
                    )
                }
            }
        }
    }

    /** Taps Near me, refuses in the prompt and waits until the app has the answer. */
    private fun refuseLocation() {
        composeRule.onNodeWithTag(MapTestTags.NEAR_ME_BUTTON).performClick()
        // The prompt covers the map, whose card says meanwhile that the location is asked for.
        waitUntil { device.hasObject(DENY_BUTTON) }
        // A touch is lost while the prompt still opens. It has to be gone before Near me may ask again.
        waitUntil {
            device.findObject(DENY_BUTTON)?.click()
            device.wait(Until.gone(DENY_BUTTON), PROMPT_CLOSE_MILLIS)
        }
        waitForText(context.getString(R.string.action_open_settings))
    }

    private fun testLocation(provider: String) = Location(provider).apply {
        latitude = LATITUDE
        longitude = LONGITUDE
        accuracy = ACCURACY_METERS
        time = System.currentTimeMillis()
        elapsedRealtimeNanos = SystemClock.elapsedRealtimeNanos()
    }

    private fun isGranted(): Boolean = PERMISSIONS.any {
        context.checkSelfPermission(it) == PackageManager.PERMISSION_GRANTED
    }

    private fun waitForText(text: String) = waitUntil {
        composeRule.onAllNodes(hasText(text)).fetchSemanticsNodes(atLeastOneRootRequired = false).isNotEmpty()
    }

    private fun waitUntil(condition: () -> Boolean) = composeRule.waitUntil(TIMEOUT_MILLIS, condition)

    private companion object {
        val PERMISSIONS = listOf(
            Manifest.permission.ACCESS_FINE_LOCATION,
            Manifest.permission.ACCESS_COARSE_LOCATION,
        )
        val DENY_BUTTON: BySelector =
            By.res(Pattern.compile("com\\.android\\.permissioncontroller:id/permission_deny.*button"))
        val PROVIDERS =
            listOf(LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER, LocationManager.FUSED_PROVIDER)
        val SHORT_TIMEOUT: Duration = 2.seconds
        const val LATITUDE = 47.5
        const val LONGITUDE = 11.5
        const val ACCURACY_METERS = 10f
        const val CAMERA_TOLERANCE_DEGREES = 0.01
        const val LOCATION_UPDATES = 8
        const val LOCATION_INTERVAL_MILLIS = 1_000L
        const val TIMEOUT_MILLIS = 15_000L
        const val PROMPT_CLOSE_MILLIS = 2_000L
        const val CLOCK_SLACK_MILLIS = 500L
    }
}
