package iad1tya.echo.music.ui.newui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Row 1040 (owner 2026-12-09): the album's «Acerca de» without Apple's web-player token, Wikipedia's credit under a Wikipedia
 * text, and «Lo que dijo la crítica» on the phone page (both designs), never on the TV. The parser itself is pinned by
 * `utils/WikipediaCriticReceptionTest`.
 */
class AlbumCriticsGuardTest {
    private val root: File by lazy {
        generateSequence(File("").absoluteFile) { it.parentFile }
            .firstOrNull { File(it, "settings.gradle.kts").isFile } ?: error("repo root not found")
    }

    private fun main(path: String) =
        File(root, "app/src/main/$path").also { assertTrue("$path se movió", it.isFile) }.readText()

    @Test
    fun `the album description never uses Apple's web-player token`() {
        val vm = main("kotlin/com/music/echo/viewmodels/AlbumViewModel.kt")
        assertFalse(vm.contains("AppleMusicAboutAlbum"))
        assertFalse(vm.contains("AppleMusicTokenProvider"))
        assertFalse(File(root, "app/src/main/kotlin/com/music/echo/utils/AppleMusicAboutAlbum.kt").exists())
        assertFalse(File(root, "app/src/main/kotlin/com/music/echo/utils/AppleMusicTokenProvider.kt").exists())
        assertTrue(vm.contains("return Described(null, answered)"))
    }

    @Test
    fun `Wikipedia requests name the app and nothing about the user`() {
        val wiki = main("kotlin/com/music/echo/utils/Wikipedia.kt")
        assertTrue(wiki.contains("install(UserAgent) { agent = \"AuraHiRes/2 (https://github.com/hck0n3/Aura-Hi-Res-v2; Android music player)\" }"))
    }

    @Test
    fun `a 429 stops the critics lookup unanswered and cools every critics lookup down`() {
        val wiki = main("kotlin/com/music/echo/utils/Wikipedia.kt")
        assertTrue(wiki.contains("private const val THROTTLE_COOLDOWN_MS = 10 * 60_000L"))
        assertTrue(wiki.contains("error.response.status.value == 429) throttledUntil = System.currentTimeMillis() + THROTTLE_COOLDOWN_MS"))
        val lookup = wiki.substringAfter("suspend fun albumCriticReview(").substringBefore("\n    }\n")
        assertEquals(3, lookup.split("if (throttled()) return CriticLookup(null, false)").size - 1)
        assertTrue(lookup.indexOf("if (throttled()) return CriticLookup(null, false)") < lookup.indexOf("albumInfo(albumTitle, artistName, edition)"))
        assertTrue(wiki.contains("}.onFailure { noteThrottle(it) }.getOrNull()"))
        assertTrue(wiki.substringAfter("private suspend fun pageSummary(").substringBefore("\n    }\n").contains("noteThrottle(it)"))
    }

    @Test
    fun `a Wikipedia description carries its credit line, opening the article, in both designs`() {
        val screen = main("kotlin/com/music/echo/ui/newui/AuraAlbumScreen.kt")
        assertEquals(2, screen.split("descriptionWikipediaUrl?.let { AlbumWikipediaSourceLine(it) }").size - 1)
        val line = screen.substringAfter("private fun AlbumWikipediaSourceLine(url: String)").substringBefore("\n}\n")
        assertTrue(line.contains("R.string.artist_bio_source_wikipedia"))
        assertTrue(line.contains("uriHandler.openUri(url)"))
        val vm = main("kotlin/com/music/echo/viewmodels/AlbumViewModel.kt")
        assertTrue(vm.contains("wiki?.second?.takeIf { runs.isNullOrEmpty() && text != null && text == wiki.first }"))
        assertTrue(vm.contains("FoundDescription(it, step.edition, fromApple = false, wikiArticle = lookup.article)"))
    }

    @Test
    fun `the critics card is read once by the phone page, kept, and drawn in both designs`() {
        val screen = main("kotlin/com/music/echo/ui/newui/AuraAlbumScreen.kt")
        assertTrue(screen.contains("criticAlbum?.let { viewModel.loadCriticReview(it.album.title, it.artists.firstOrNull()?.name) }"))
        assertEquals(2, screen.split("criticReview?.let { review ->").size - 1)
        val card = screen.substringAfter("private fun AlbumCriticsCard(").substringBefore("\n}\n")
        assertTrue(card.contains("rememberAboutTranslation(review.quote, review.edition)"))
        assertTrue(card.contains("AboutTranslationLine(translation)"))
        assertTrue(card.contains("R.string.album_critics_credit"))
        assertTrue(card.contains("uriHandler.openUri(review.url)"))

        val vm = main("kotlin/com/music/echo/viewmodels/AlbumViewModel.kt")
        val load = vm.substringAfter("fun loadCriticReview(").substringBefore("\n    }\n")
        assertTrue(load.contains("if (criticJob != null) return"))
        assertTrue(load.indexOf("AlbumCriticMemo.needsLookup(memo, language, today)") in 1 until load.indexOf("Wikipedia.albumCriticReview("))
        assertTrue(load.contains("if (lookup.review != null || lookup.answered)"))
        // Review fix 2: a card stored by an older parser is not shown while it is read again.
        assertTrue(load.contains("AlbumCriticMemo.shown(memo)?.let { criticReview.value = it }"))
        assertFalse(load.contains("memo?.review"))

        val wiki = main("kotlin/com/music/echo/utils/Wikipedia.kt")
        assertTrue(wiki.contains("albumLookupLock.withLock"))
        // One request per edition: the whole article, read with its track listing and infobox (review fix 1).
        assertTrue(wiki.contains("val page = parseApi(edition, article)"))
        assertTrue(wiki.contains("parameter(\"prop\", \"wikitext\")"))
        // Third review: a parser bug is «no card», never a crash of the album page (the lookup runs in a bare viewModelScope.launch).
        assertTrue(wiki.contains("runCatching { WikipediaCriticReception.parsePage(wikitext, albumTitle, artistName) }.getOrNull()"))
        assertFalse(wiki.contains("?.let { WikipediaCriticReception.parsePage(it, albumTitle, artistName) }"))
        assertFalse(wiki.contains("parameter(\"section\""))
    }

    @Test
    fun `the page's titles are read only from track listings and infoboxes, chosen by name first`() {
        // Re-review fix 4: an article has hundreds of citation templates; their parameters are never split for titles.
        val parser = main("kotlin/com/music/echo/utils/WikipediaCriticReception.kt")
        val titles = parser.substringAfter("private fun pageTitles(").substringBefore("\n    }\n")
        val filter = titles.indexOf("TRACK_LISTS.any { name.startsWith(it) } || name.startsWith(\"infobox\") || name.startsWith(\"ficha de\")")
        assertTrue(filter in 0 until titles.indexOf("params(text.substring(range))"))
    }

    @Test
    fun `the TV pages never ask for the critics`() {
        File(root, "app/src/main/kotlin/com/music/echo/ui/tv").walkTopDown().filter { it.isFile && it.extension == "kt" }.forEach {
            val text = it.readText()
            assertFalse(it.name, text.contains("loadCriticReview") || text.contains("criticReview"))
        }
    }

    @Test
    fun `the card's texts exist in English and Spanish`() {
        val en = main("res/values/strings.xml")
        val es = main("res/values-es/strings.xml")
        for (key in listOf("album_critics_title", "album_critics_quote", "album_critics_byline", "album_critics_credit", "album_critics_open_article")) {
            assertTrue(key, en.contains("<string name=\"$key\">"))
            assertTrue("$key (es)", es.contains("<string name=\"$key\">"))
        }
        assertTrue(es.contains("<string name=\"album_critics_title\">Lo que dijo la crítica</string>"))
    }
}
