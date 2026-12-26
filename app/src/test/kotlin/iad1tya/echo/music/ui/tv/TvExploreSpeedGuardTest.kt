package iad1tya.echo.music.ui.tv

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 982 (owner 2026-12-06, T19): «Modo TV: se siente un poco lento explorando, y el Inicio cuesta que cargue un poco». Inicio's
 * shelves shared one slot type with the chips, «Acceso rápido» and the Wrapped banner, so a shelf scrolling in could take one of
 * those slots (and rebuild it) and the frame budget of the next shelf was estimated with theirs; and the backdrop's wash decoded
 * the cover and ran a palette again for every card the remote came back to, and on every return to Inicio (flat ground until
 * then). Shelves now have their own slot type, and each artwork's wash colours are read once per session.
 */
class TvExploreSpeedGuardTest {

    private val root: File = generateSequence(File("").absoluteFile) { it.parentFile }
        .firstOrNull { File(it, "settings.gradle.kts").isFile } ?: error("repo root not found")

    private fun main(path: String) =
        File(root, "app/src/main/kotlin/com/music/echo/$path").also { assertTrue("$path se movió", it.isFile) }.readText()

    @Test
    fun `982 every Inicio shelf has the shelf slot type, and the other rows keep theirs`() {
        val home = main("ui/tv/TvHomeScreen.kt")
        assertTrue(home.contains("private const val TV_HOME_SHELF = \"tv_home_shelf\""))
        // Both shelf builders (YouTube items and local songs) and the two shelves written out in place.
        assertEquals(2, Regex(Regex.escape("item(key = key, contentType = TV_HOME_SHELF) {\n            TvPage(listState, key, hero = { TvHomeHero(focus) }) { TvShelf(")).findAll(home).count())
        assertTrue(home.contains("item(key = \"tv_keep_local\", contentType = TV_HOME_SHELF) {\n"))
        assertTrue(home.contains("item(key = \"tv_podcasts\", contentType = TV_HOME_SHELF) {\n"))
        assertTrue(home.contains("item(key = \"tv_moods\", contentType = \"tv_moods\") {\n"))
        // Every TvShelf on Inicio is drawn by an item of the shelf type.
        val shelves = home.split("TvShelf(").drop(1).size
        assertEquals("the pinned lists' own shelf is the fifth (row 2288)", 5, shelves)
        assertEquals(shelves, Regex("contentType = TV_HOME_SHELF\\) \\{\\s+TvPage\\([^\\n]+\\) \\{\\s+TvShelf\\(").findAll(home).count())
        // The rows other guards pin by their exact text are as they were (TvCoversGuardTest, TvWrappedGuardTest,
        // MusicRequestCardGuardTest), and the shelf items' own keys too (TvShellGuardTest).
        assertTrue(home.contains("item(key = \"tv_home_chips\")"))
        assertTrue(home.contains("item(key = TV_HOME_TOP)"))
        assertTrue(home.contains("items(list.distinctBy { it.id }, key = { it.id }) { yt ->"))
    }

    @Test
    fun `982 the wash colours of an artwork are read once and drawn at once when it comes back`() {
        val components = main("ui/tv/TvComponents.kt")
        val wash = components.substringAfter("private fun TvCoverWash(").substringBefore("private fun tvWashRaster(")
        // Seeded from the memo, so Inicio opened again draws its wash from the first frame.
        // Row 1236 sixth review: also re-keyed once when the list's whole picture is back after its retry (the memo is read first).
        assertTrue(wash.contains("produceState<AuraBloomEntry?>(memo?.let { tvWashColours[it] }, memo, again) {"))
        // Row 1236 fourth review: memoised per artwork AND per cut (a list's own picture gives its first cover's colours).
        assertTrue(wash.contains("val memo = url?.let { AuraCoverFocus.keyOf(it, listArt) }"))
        // A remembered artwork is never decoded again; a new one is read as before (row 940) and only a real result is kept.
        assertTrue(wash.contains("tvWashColours[key]?.let { value = it; return@produceState }"))
        assertTrue(wash.contains("extractAuraBloom(context, art.resize(TV_BACKDROP_DECODE_PX, TV_BACKDROP_DECODE_PX), listArt = listArt, onStoredPicture = { standIn = true })"))
        // Row 1236 fifth review: colours read off a list's stored picture (offline) are drawn but never memoised under the cut's key.
        assertTrue(wash.contains(".getOrNull()?.let {\n            if (!standIn) tvWashColours.put(key, it)\n            value = it\n        }"))
        // Bounded, its own store (never the shared one the player's colours live in), built on first use only.
        assertTrue(components.contains("private val tvWashColours by lazy { LruCache<String, AuraBloomEntry>(TV_WASH_MEMO_ENTRIES) }"))
        assertTrue(components.contains("private const val TV_WASH_MEMO_ENTRIES = 32"))
        assertFalse(components.contains("AuraBloomCache"))
        // Still one Crossfade per change, painted once (row 940's guard, TvHomeBackdropGuardTest).
        assertTrue(wash.contains("val raster = tvWashRaster(shown, size)"))
    }

    @Test
    fun `982 only the TV changed`() {
        val tvOnly = File(root, "app/src/main/kotlin").walkTopDown()
            .filter { it.extension == "kt" && it.readText().let { text -> text.contains("TV_HOME_SHELF") || text.contains("tvWashColours") } }
            .map { it.name }
            .sorted()
            .toList()
        assertEquals(listOf("TvComponents.kt", "TvHomeScreen.kt"), tvOnly)
    }
}
