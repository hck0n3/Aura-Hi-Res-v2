package iad1tya.echo.music.reco

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Registry row 1012 (owner 2026-12-08): the review fixes of Inicio's seasonal shelf that SeasonalShelfTest and
 * HomeSectionOrderTest do not reach — the view model's day cache and retry, the taste's minimum of known songs, and the shelf
 * claiming its lists after every other Inicio shelf. Source-text checks: they live in a Hilt view model and in Compose.
 */
class SeasonalShelfGuardTest {
    private val root: File = generateSequence(File("").absoluteFile) { it.parentFile }
        .firstOrNull { File(it, "settings.gradle.kts").isFile } ?: error("repo root not found")

    private fun main(path: String): String {
        val f = File(root, "app/src/main/kotlin/com/music/echo/$path")
        assertTrue("$path moved: update this test", f.isFile)
        return f.readText()
    }

    private val viewModel by lazy { main("viewmodels/SeasonalHomeViewModel.kt") }

    @Test
    fun `row 1012 - fewer than 3 songs of known faith decide nothing, the shelf shows both`() {
        assertEquals(3, SeasonalShelf.FAITH_MIN_KNOWN_SONGS)
        val taste = viewModel.substringAfter("private suspend fun taste(): SeasonalShelf.Taste {").substringBefore("\n    }\n")
        val known = taste.indexOf("val knownSongs = plays.asSequence().map { it.songId }.distinct().count { isChristian(it) != null }")
        val gate = taste.indexOf("if (knownSongs < SeasonalShelf.FAITH_MIN_KNOWN_SONGS) return SeasonalShelf.Taste.BOTH")
        val share = taste.indexOf("SeasonalShelf.christianShare(")
        assertTrue("the minimum is checked before the share decides", known in 0 until gate && gate < share)
        // An unknown answer is remembered too (getOrPut would ask again for every null).
        assertTrue(taste.contains("if (christianSongs.containsKey(songId)) christianSongs[songId] else run {"))
        assertTrue(taste.contains("}.also { christianSongs[songId] = it }"))
    }

    @Test
    fun `row 1012 - loaded once a day, a failed load is tried again on the next return to Inicio`() {
        val load = viewModel.substringAfter("fun load() {").substringBefore("\n    }\n")
        assertTrue(load.contains("if (loading?.isActive == true || loadedDay == day) return"))
        assertTrue(load.contains("today(day).also { loadedDay = day }"))
        assertFalse("never latched for the life of the view model", viewModel.contains("private var started = false"))
        // A failed YouTube search is a failed load, not «nothing found for today».
        assertTrue(viewModel.contains(".getOrThrow().items.filterIsInstance<PlaylistItem>()"))
        // Inicio asks again on every resume, phone and TV.
        assertTrue(
            main("ui/newui/AuraHomeScreen.kt").contains(
                "androidx.lifecycle.compose.LifecycleResumeEffect(seasonalOn, homeReady) {\n" +
                    "        if (seasonalOn && homeReady) seasonalViewModel.load()",
            ),
        )
        assertTrue(
            main("ui/tv/TvHomeScreen.kt").contains(
                "androidx.lifecycle.compose.LifecycleResumeEffect(seasonalOn) {\n" +
                    "        if (seasonalOn) seasonalViewModel.load()",
            ),
        )
    }

    @Test
    fun `row 1012 - the day's cache keeps the whole list, so its menu keeps Reproducir, Aleatorio and Radio`() {
        assertTrue(viewModel.contains("private data class SeasonalDaily(val day: String, val key: String, val lists: List<PlaylistItem>)"))
        assertTrue(viewModel.contains("val value = SeasonalDaily(today.toString(), key, lists)"))
        assertFalse("no reduced copy without endpoints", viewModel.contains("playEndpoint = null"))
    }

    @Test
    fun `row 1012 - the seasonal shelf takes only lists no other Inicio shelf shows`() {
        val home = main("ui/newui/AuraHomeScreen.kt")
        val feed = home.substringAfter("internal fun buildAuraHomeFeed(").substringBefore("return AuraHomeFeed(")
        assertTrue(feed.contains("HomeSection.Seasonal -> Unit"))
        assertFalse(feed.contains("HomeSection.Seasonal -> seasonalShown"))
        val loopEnd = feed.indexOf("HomeSection.MoodAndGenres -> Unit")
        val claim = feed.indexOf("if (HomeSection.Seasonal in sections) seasonalShown = shown.claim(seasonal) { it.id }")
        assertTrue("claimed after every other shelf", loopEnd in 0 until claim)
        // The TV's Inicio builds the same feed.
        assertTrue(main("ui/tv/TvHomeScreen.kt").contains("seasonal = seasonalShelf?.playlists,"))
    }
}
