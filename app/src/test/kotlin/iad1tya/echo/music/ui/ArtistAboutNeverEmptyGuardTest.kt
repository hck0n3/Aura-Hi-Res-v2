package iad1tya.echo.music.ui

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Row 1043 — owner 2026-12-09: «el Acerca de de algunos artistas sale vacío; no me gusta». The artist page's «Acerca de» (new design,
 * BitChord and TV) is never drawn empty: a blank bio of YouTube Music is none, Wikipedia's disambiguation and genre pages are never the
 * bio, every source is asked even after an unanswered one, Apple's English bio is the last source, and when none has a bio the section
 * shows Aura's own sentence (name and popular songs). The pure parts are in `utils/ArtistBioFallbackTest.kt`.
 */
class ArtistAboutNeverEmptyGuardTest {

    private val root: File = generateSequence(File("").absoluteFile) { it.parentFile }
        .firstOrNull { File(it, "settings.gradle.kts").isFile } ?: error("repo root not found")

    private fun read(path: String) = File(root, path).also { assertTrue("$path se movió", it.isFile) }.readText()

    private fun main(path: String) = read("app/src/main/kotlin/com/music/echo/$path")

    @Test
    fun `every About falls back to Aura's sentence once the sources answered`() {
        val phone = main("ui/newui/AuraArtistScreen.kt")
        assertTrue(phone.contains("?.let { artistAbout(it, fallbackBio) ?: artistGeneratedAbout(it, fallbackBioSettled) }"))
        assertTrue(phone.contains("val about = artistAbout(artistPage, fallbackBio) ?: artistGeneratedAbout(artistPage, fallbackBioSettled)"))
        assertTrue(phone.contains("if (!settled || name.isEmpty()) return null"))
        // Aura's sentence is already in the app's language: never sent to the translator.
        assertEquals(2, Regex(Regex.escape("rememberAboutTranslation(about.translatableText, webBio?.language)")).findAll(phone).count())
        assertTrue(phone.contains("val translatableText: String? get() = plainText.takeUnless { generated }"))
        // A blank bio of YouTube Music is none (the web one is looked for and shown).
        assertTrue(phone.contains("if (iad1tya.echo.music.utils.ArtistBioFallback.hasOwnBio(page)) {"))
        assertTrue(phone.contains("val webBio = fallbackBio?.takeIf { it.text.isNotBlank() } ?: return null"))
        val tv = main("ui/tv/TvArtistScreen.kt")
        assertTrue(tv.contains("artistAbout(artistPage, fallbackBio) ?: artistGeneratedAbout(artistPage, fallbackBioSettled)"))
        assertTrue(tv.contains("rememberAboutTranslation(about?.translatableText, about?.webBio?.language)"))
        assertTrue(main("ui/tv/TvArtistInfo.kt").contains("val needsWeb = page != null && !ArtistBioFallback.hasOwnBio(page)"))
        assertTrue(main("ui/newui/AboutTranslation.kt").contains("?.takeIf { wanted && it.text.isNotBlank() }"))
        for (values in listOf("values", "values-es")) {
            val strings = read("app/src/main/res/$values/echo_strings.xml")
            for (key in listOf("artist_about_generated", "artist_about_generated_songs", "artist_about_song_quote")) {
                assertTrue("$values: $key", strings.contains("<string name=\"$key\">"))
            }
        }
    }

    @Test
    fun `the page settles its bio search and asks every source`() {
        val vm = main("viewmodels/ArtistViewModel.kt")
        assertTrue(vm.contains("if (iad1tya.echo.music.utils.ArtistBioFallback.hasOwnBio(page)) return"))
        // Cached, finished, and a page that could not be read again: each settles the search.
        assertTrue(Regex(Regex.escape("_fallbackBioSettled.value = true")).findAll(vm).count() >= 4)
        assertTrue(vm.contains("if (!loaded && isActive) _fallbackBioSettled.value = true"))
        // Spotify is asked after an unanswered Wikipedia too; Apple's English bio is the last source.
        assertFalse(vm.contains("if (outcome.bio == null && !outcome.failed) {"))
        assertTrue(vm.contains("evidence = iad1tya.echo.music.utils.ArtistBioFallback.evidenceOf(page),"))
        assertTrue(vm.contains("iad1tya.echo.music.utils.AppleMusicArtistPage.bioIn(url, \"en-US\")"))
        // A «no bio» kept on the phone by an older search does not freeze the artist empty.
        assertTrue(vm.contains("val finalAnswer = part.value != null || kept.bioChain == ArtistCompletedData.BIO_CHAIN"))
        assertTrue(vm.contains("bioChain = if (bio != null) ArtistCompletedData.BIO_CHAIN else kept?.bioChain ?: 0,"))
        val bio = main("utils/ArtistBioFallback.kt")
        assertTrue(bio.contains("if (summary == null || isDisambiguation(summary)) return null"))
        assertTrue(bio.contains("if (GENRE_WORDS.containsMatchIn(fold(summary.description.orEmpty()))) return null"))
        assertTrue(bio.contains("if (unanswered) continue"))
        // A music title («Lead (banda)») only with the page's evidence, and its page only when it names some of it.
        assertTrue(bio.contains("val titles = if (evidence.isEmpty()) emptyList() else InfoSourceOrder.wikipediaArtistTitles(name, edition)"))
        assertTrue(bio.contains("namesAny(\"\${page.description.orEmpty()} \$it\", evidence)"))
    }
}
