package iad1tya.echo.music.ui.newui

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** Owner 2026-12-03 («Tendencias de búsqueda»): with the field empty, the country's top as query rows. Pinned as text. */
class AuraDiscoveryTrendingGuardTest {

    private val root: File by lazy {
        generateSequence(File("").absoluteFile) { it.parentFile }
            .firstOrNull { File(it, "settings.gradle.kts").isFile } ?: error("repo root not found")
    }

    @Test
    fun `trends show only with the field empty, off the TV, from the daily chart, and a tap searches`() {
        val src = File(root, "app/src/main/kotlin/com/music/echo/ui/newui/AuraSearchSuggestions.kt").readText()
        assertTrue(src.contains("val showTrending = query.isBlank() && !isTvOrCar"))
        assertTrue(src.contains("LaunchedEffect(showTrending) { if (showTrending) discoveryViewModel.loadTrending() }"))
        assertTrue("before the history", src.indexOf("auraTrendingItems(") < src.indexOf("key = \"aura_history_header\""))
        val rows = src.substringAfter("internal fun LazyListScope.auraTrendingItems(")
        assertTrue(rows.contains("onClick = { ActionLog.tap(ActionId.SEARCH_TRENDING); onSearch(query) }"))
        assertTrue(rows.contains("songs?.take(AURA_TRENDING_SHOWN)"))
        val vm = File(root, "app/src/main/kotlin/com/music/echo/viewmodels/DiscoveryViewModel.kt").readText()
        assertTrue("the same daily cache as Inicio", vm.substringAfter("fun loadTrending()").contains("DiscoveryRepository.countryCharts("))
    }
}
