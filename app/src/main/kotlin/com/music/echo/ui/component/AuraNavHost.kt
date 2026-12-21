package iad1tya.echo.music.ui.component

import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import iad1tya.echo.music.ui.screens.SEARCH_RESULTS_ROUTE
import iad1tya.echo.music.ui.screens.searchResultsPopEnterTransition
import iad1tya.echo.music.ui.screens.searchResultsPopExitTransition

/**
 * The app's [NavHost], whose back gesture plays the same pop transitions as a back press.
 *
 * Owner 2026-12-21 (2.0.79-beta3: «todas las animaciones cuando hago para atrás … se ve todo el cuadro grandote y se hace
 * pequeño»): navigation-compose 2.10 gave the predictive back gesture its own default, `scaleOut(0.7f)` over a `fadeIn`
 * (`DefaultNavTransitions.predictivePop*`), where 2.9.8 played the pop transitions. Passing the pop transitions as the
 * predictive ones restores what the gesture did before. The search results page keeps its own pop transitions there too,
 * as NavHost looks up a destination's own transitions first.
 */
@Composable
fun AuraNavHost(
    navController: NavHostController,
    startDestination: String,
    modifier: Modifier = Modifier,
    enterTransition: AnimatedContentTransitionScope<NavBackStackEntry>.() -> EnterTransition,
    exitTransition: AnimatedContentTransitionScope<NavBackStackEntry>.() -> ExitTransition,
    popEnterTransition: AnimatedContentTransitionScope<NavBackStackEntry>.() -> EnterTransition,
    popExitTransition: AnimatedContentTransitionScope<NavBackStackEntry>.() -> ExitTransition,
    builder: NavGraphBuilder.() -> Unit,
) {
    NavHost(
        navController = navController,
        startDestination = startDestination,
        modifier = modifier,
        enterTransition = enterTransition,
        exitTransition = exitTransition,
        popEnterTransition = popEnterTransition,
        popExitTransition = popExitTransition,
        predictivePopEnterTransition = { _ ->
            if (targetState.destination.route == SEARCH_RESULTS_ROUTE) searchResultsPopEnterTransition() else popEnterTransition()
        },
        predictivePopExitTransition = { _ ->
            if (initialState.destination.route == SEARCH_RESULTS_ROUTE) searchResultsPopExitTransition() else popExitTransition()
        },
        builder = builder,
    )
}
