package com.cloudbasepredictor.ui.navigation

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.cloudbasepredictor.data.storage.InMemoryKeyValueStorage
import com.cloudbasepredictor.model.PlaceLocation
import com.cloudbasepredictor.ui.panes.PanePreferences
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** The forecast of the rail goes back to the place the user opened, not to one of a link shown once. */
@RunWith(AndroidJUnit4::class)
class PaneNavigatorOpenOnceTest {
    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private lateinit var navController: NavHostController
    private lateinit var navigator: PaneNavigator

    @Test
    fun theForecastOfTheRail_skipsAPlaceOpenedOnce() {
        composeRule.setContent {
            val controller = rememberNavController()
            navController = controller
            NavHost(navController = controller, startDestination = TopLevelDestination.Map.route) {
                composable(TopLevelDestination.Map.route) {}
                composable(
                    route = TopLevelDestination.Forecast.route,
                    arguments = listOf(
                        navArgument(TopLevelDestination.FORECAST_PLACE_LOCATION_ARGUMENT) { type = NavType.StringType },
                        navArgument(TopLevelDestination.FORECAST_PLACE_NAME_ARGUMENT) {
                            type = NavType.StringType
                            nullable = true
                            defaultValue = null
                        },
                    ),
                ) {}
            }
            navigator = rememberPaneNavigator(controller, PanePreferences(InMemoryKeyValueStorage())) {}
        }

        onNavigator { it.openForecast(OWN) }
        onNavigator { navController.popBackStack() }
        onNavigator { it.openForecastOnce(LINKED) }
        onNavigator { navController.popBackStack() }
        onNavigator { it.openForecast() }

        composeRule.runOnIdle {
            val opened = navController.currentBackStackEntry?.arguments
                ?.getString(TopLevelDestination.FORECAST_PLACE_LOCATION_ARGUMENT)
            assertEquals(OWN.toRouteValue(), opened)
        }
    }

    /** On the navigator of the back stack as it is now, as the rail and the pages get it. */
    private fun onNavigator(action: (PaneNavigator) -> Unit) {
        composeRule.waitForIdle()
        composeRule.runOnIdle { action(navigator) }
    }

    private companion object {
        val OWN = PlaceLocation(47.6634, 11.5233, "Brauneck")
        val LINKED = PlaceLocation(46.9313, 8.3473, "Stanserhorn")
    }
}
