package iad1tya.echo.music.ui

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Row 2383 — an artist of the user's own files has «Acerca de», on the phone and the TV, read from the whole artist's page; nothing
 * else of that page is drawn there (row 2332).
 */
class OwnArtistAboutGuardTest {

    private val root: File = generateSequence(File("").absoluteFile) { it.parentFile }
        .firstOrNull { File(it, "settings.gradle.kts").isFile } ?: error("repo root not found")

    private fun main(path: String) = File(root, "app/src/main/kotlin/com/music/echo/$path").readText()

    private fun uses(text: String) = Regex("\\bownAboutPage\\b").findAll(text).count()

    @Test
    fun `the about page is the whole artist's and is not asked for while hidden`() {
        val vm = main("viewmodels/ArtistViewModel.kt")
        assertTrue(vm.contains("val ownAboutPage: StateFlow<ArtistPage?> = fullArtistId"))
        val load = vm.substringAfter("private suspend fun ownAboutPageOf(").substringBefore("\n    }\n")
        assertTrue(load.indexOf("ShowArtistDescriptionKey") in 0 until load.indexOf("YouTube.artist(id)"))
    }

    @Test
    fun `phone and TV draw only its About`() {
        val phone = main("ui/newui/AuraArtistScreen.kt")
        assertTrue(phone.contains("val ownAbout = ownAboutPage?.takeIf { showLocal && showArtistDescription }?.let { artistAbout(it, ownBio) }"))
        assertTrue(phone.contains("val about = ownAbout ?: artistPage?.takeIf { !showLocal && showArtistDescription }"))
        assertTrue(phone.contains("} else if (ownAbout != null) {"))
        val tv = main("ui/tv/TvArtistScreen.kt")
        assertTrue(tv.contains("ownAboutPage?.takeIf { showArtistDescription }?.let { artistAbout(it, ownBio) }"))
        // Its state (twice), its bio's search and «Acerca de»: anything more would be the artist's streaming music.
        assertEquals(4, uses(phone))
        assertEquals(4, uses(tv))
    }
}
