package iad1tya.echo.music.ui

import iad1tya.echo.music.ui.screens.SEARCH_RESULTS_ROUTE
import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Owner 2026-12-21: the back gesture plays the pop transitions, not navigation-compose 2.10's shrinking default.
 */
class AuraNavHostPredictiveBackGuardTest {
    private val repoRoot: File by lazy {
        generateSequence(File("").absoluteFile) { it.parentFile }
            .firstOrNull { File(it, "settings.gradle.kts").isFile }
            ?: error("could not locate the repository root from ${File("").absolutePath}")
    }

    private fun main(path: String) = File(repoRoot, "app/src/main/kotlin/com/music/echo/$path").readText()

    @Test
    fun `the back gesture plays the pop transitions`() {
        assertTrue(main("MainActivity.kt").contains("iad1tya.echo.music.ui.component.AuraNavHost("))
        val host = main("ui/component/AuraNavHost.kt")
        assertTrue(host.contains("else popEnterTransition()"))
        assertTrue(host.contains("else popExitTransition()"))
    }

    @Test
    fun `the search results page keeps its own pop transitions on the gesture`() {
        val nav = main("ui/screens/NavigationBuilder.kt")
        assertTrue("the constant names the results page's route", nav.contains("route = \"$SEARCH_RESULTS_ROUTE\","))
        val results = nav.substringAfter("route = \"$SEARCH_RESULTS_ROUTE\",").substringBefore("    composable(")
        assertTrue(results.contains("popEnterTransition = searchResultsPopEnterTransition,"))
        assertTrue(results.contains("popExitTransition = searchResultsPopExitTransition,"))
    }
}
