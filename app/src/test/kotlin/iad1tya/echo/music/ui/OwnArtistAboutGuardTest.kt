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
        assertTrue(load.contains("loadFallbackBio(page)"))
    }

    @Test
    fun `phone and TV draw only its About`() {
        val phone = main("ui/newui/AuraArtistScreen.kt")
        assertTrue(phone.contains("(if (showLocal) ownAboutPage else artistPage)?.takeIf { showArtistDescription }"))
        assertTrue(phone.contains("} else if (showLocal && ownAboutPage != null) {"))
        // Its declaration (twice: the state and the flow), «Acerca de» and where it goes: anything more would be its music.
        assertEquals(4, uses(phone))
        val tv = main("ui/tv/TvArtistScreen.kt")
        assertTrue(tv.contains("val about = (if (ownFiles) ownAboutPage else artistPage)?.takeIf { showArtistDescription }?.let { artistPage ->"))
        assertEquals(3, uses(tv))
    }
}
