package iad1tya.echo.music.ui.newui

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** Owner 2026-12-03 («Popularidad»): the discoverer score of Estadísticas, pinned as text (no SDK here). */
class AuraDiscoveryPopularityGuardTest {

    private val root: File by lazy {
        generateSequence(File("").absoluteFile) { it.parentFile }
            .firstOrNull { File(it, "settings.gradle.kts").isFile } ?: error("repo root not found")
    }

    private fun main(path: String) = File(root, "app/src/main/kotlin/com/music/echo/$path").readText()

    @Test
    fun `only the top artists' names leave the phone, a bounded number, once per session`() {
        val vm = main("viewmodels/DiscoveryViewModel.kt")
        val load = vm.substringAfter("fun loadPopularity(").substringBefore("// ── Taps")
        assertTrue(load.contains(".take(POPULARITY_ARTISTS)"))
        assertTrue("same artists: no new requests", load.contains("if (ids == popularityFor) return"))
        assertTrue("only the name is looked up", load.contains("DiscoveryRepository.artistFacts(context, artist.artist.name)"))
        assertTrue("local files never", load.contains("!it.artist.isLocal"))
        val repo = main("utils/discovery/DiscoveryRepository.kt")
        assertTrue("once per artist and session", repo.contains("artistCache[key]?.let { return@withContext it }"))
        val screen = main("ui/newui/AuraStatsScreen.kt")
        assertTrue(screen.contains("item(key = \"aura_stats_popularity\", contentType = \"aura_stats_popularity\") {"))
        assertTrue(screen.contains("if (popularityOn) discoveryViewModel.loadPopularity(mostPlayedArtists)"))
        assertFalse("no endless animation", Regex("""rememberInfiniteTransition|withFrameNanos""").containsMatchIn(screen))
    }
}
