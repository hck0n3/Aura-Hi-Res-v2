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
        assertTrue(vm.contains("val outcome = iad1tya.echo.music.utils.ArtistBioFallback.resolve("))
        // Review fix: Apple's page address is kept with the copy, so the English bio is asked from it too; an Apple page not
        // answered in time, or a step that could not be taken, never makes a final «none».
        assertTrue(vm.contains("appleBioAnswers[artistId] = ArtistCompletedData.AppleBio(sections.artistName, bio, pageUrl)"))
        // Round 2: this session's Apple answer (a late retry's too) is read first; an Apple step still missing is taken when Apple
        // answers, and an old copy without the page's address is not fresh (the page is read once).
        assertTrue(vm.contains("appleKnown() ?: run {"))
        assertTrue(vm.contains("appleStepOwed.set(AppleStepOwed(name, languageTag, outcome))"))
        assertTrue(vm.contains("        noteAnswer(PART_APPLE_BIO)\n        takeOwedAppleStep()\n"))
        assertTrue(vm.contains("ArtistBioFallback.appleStep(owed.name, owed.languageTag, known, owed.before)"))
        assertTrue(vm.contains("it.fresh(now) && it.value.pageUrl != null"))
        assertTrue(vm.contains("val final = !outcome.failed && !outcome.incomplete"))
        assertFalse(vm.contains("applePageUrl"))
        assertTrue(main("viewmodels/ArtistCompletedData.kt").contains("data class AppleBio(val artistName: String?, val bio: ArtistBioFallback.Bio?, val pageUrl: String? = null)"))
        assertTrue(main("viewmodels/ArtistCompletedData.kt").contains("const val BIO_CHAIN = 2"))
        // Review fix: «Acerca de» waits 12 s at most for its sources.
        assertTrue(vm.contains("kotlinx.coroutines.delay(ABOUT_WAIT_CAP_MS)"))
        // Round 2: from the start of the bio search, not from the page's creation.
        assertTrue(vm.contains("            val cap = viewModelScope.launch {\n                kotlinx.coroutines.delay(ABOUT_WAIT_CAP_MS)"))
        assertTrue(vm.contains("cap.cancel()"))
        assertFalse(vm.contains("    init {\n        // Review fix (row 1043): «Acerca de» never waits longer"))
        assertTrue(vm.contains("private const val ABOUT_WAIT_CAP_MS = 12_000L"))
        // A «no bio» kept on the phone by an older search does not freeze the artist empty.
        assertTrue(vm.contains("val finalAnswer = part.value != null || kept.bioChain == ArtistCompletedData.BIO_CHAIN"))
        assertTrue(vm.contains("bioChain = if (bio != null) ArtistCompletedData.BIO_CHAIN else kept?.bioChain ?: 0,"))
        val bio = main("utils/ArtistBioFallback.kt")
        assertTrue(bio.contains("if (summary == null || isDisambiguation(summary)) return null"))
        assertTrue(bio.contains("if (GENRE_WORDS.containsMatchIn(fold(summary.description.orEmpty()))) return null"))
        assertTrue(bio.contains("if (unanswered) continue"))
        // A music title («Lead (banda)») only with the page's evidence, and its page only when it names some of it.
        assertTrue(bio.contains("if (evidence.isEmpty()) return null"))
        assertTrue(bio.contains("corroborates(\"\${page.description.orEmpty()} \$it\", evidence)"))
        // Review fix: the plain title without the evidence, but never a redirect to another name; the search's page as a music title's.
        // Round 2: a redirect is kept when the page names the artist as its other name or names the evidence (2Pac → Tupac Shakur).
        assertTrue(bio.contains("summary(base, name)?.takeIf { isAbout(it, name) }?.let { plain ->"))
        // Round 3: another name's page only as its subject's alias, never by the evidence, never a group for a person.
        assertTrue(bio.contains("return !(looksLikePerson(artistName) && GROUP_INTRO.containsMatchIn(fold(extract)))"))
        assertTrue(bio.contains("acceptSummary(page, name)?.takeIf { isAbout(page, name) }"))
        assertTrue(bio.contains("isAbout(page, name) && corroborates("))
        assertFalse(bio.contains("evidence.filter { it != own }"))
        assertTrue(bio.contains("return summary(base, key)?.let { take(it) }"))
        assertTrue(bio.contains("qualifiedBio(page, name, evidence)?.let { return WikiFind(it, page.wikidata) }"))
        // Round 2: the app language's page of the same Wikidata item is shown once another edition's names the evidence.
        assertTrue(bio.contains("val (text, edition) = found.wikidata?.let { held[it] } ?: (found.text to step.edition)"))
        assertTrue(bio.contains("\"ppprop\" to \"disambiguation|wikibase_item\","))
        assertTrue(bio.contains("val english = AppleMusicArtistPage.bioIn(url, \"en-US\") ?: return before.copy(failed = true, incomplete = false)"))
        assertTrue(bio.contains("val url = known.pageUrl ?: return before.copy(incomplete = true)"))
    }

    /** Review fix (row 1043): the player's «Acerca del artista» card and the TV panel show the artist page's bio. */
    @Test
    fun `the player's card and the TV panel ask the artist page's chain`() {
        val info = main("ui/tv/TvArtistInfo.kt")
        assertTrue(info.contains("ArtistBioFallback.resolve("))
        assertTrue(info.contains("evidence = ArtistBioFallback.evidenceOf(artistPage),"))
        assertTrue(info.contains("ArtistViewModel.fallbackBioCache[artistId] ?: TvArtistInfoCache.bios[artistId]"))
        // Round 2: the bio reads the Spotify answer the card's listeners got, never a second request.
        assertTrue(info.contains("spotify = { playerSpotifyOutcome(appContext, id, name) },"))
        val card = main("ui/newui/AuraPlayerInfo.kt")
        assertTrue(card.contains("val outcome = playerSpotifyOutcome(context.applicationContext, artistId, name)"))
        assertTrue(card.contains(".also { if (!it.failed) playerSpotifyAnswers[artistId] = it }"))
        assertTrue(main("ui/newui/AuraPlayerInfo.kt").contains("val webBio = rememberTvArtistWebBio(artistId, page,"))
    }

    /** Review fix (row 1043): BitChord's «Acerca de» shows loading lines while asked, and Aura's sentence names songs, not videos. */
    @Test
    fun `BitChord shows loading lines and the sentence lists songs only`() {
        val phone = main("ui/newui/AuraArtistScreen.kt")
        assertTrue(phone.contains("val aboutLoading = about == null && artistPage != null && !showLocal && showArtistDescription && !fallbackBioSettled"))
        assertTrue(phone.contains("if (about != null || aboutLoading || subscribers != null || monthly != null || spotifyMonthly != null) {"))
        assertTrue(phone.contains("if (aboutLoading) {\n                    ShimmerHost("))
        assertTrue(phone.contains(".filterNot { it.isVideoSong }"))
        assertTrue(phone.contains("iad1tya.echo.music.lyrics.LyricsQuery.cleanTitle(it.title.trim())"))
    }
}
