package iad1tya.echo.music.viewmodels

import iad1tya.echo.music.utils.ItunesAlbumHit
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Row 1207 (owner 2026-12-14: Lauren Daigle's page shows the 8-clip «Lauren Daigle» instead of her 23-song album; «a saber cuántos
 * artistas más le pasa lo mismo»). Fixtures measured on 2026-12-14 against the public iTunes Search / Lookup API (no network here):
 * `term=Lauren+Daigle&entity=album&attribute=artistTerm&country=us` (artist 722177758) and `lookup?id=1830512736,1694346740&entity=song`.
 */
class EditionSearchBudgetTest {

    private val root: File = generateSequence(File("").absoluteFile) { it.parentFile }
        .first { File(it, "settings.gradle.kts").exists() }

    /** Her multi-track iTunes releases (title, track count), as the store lists them. */
    private val itunes = listOf(
        "Behold: The Complete Set (Bonus Video Version)" to 20, "Lauren Daigle" to 23, "Look Up Child (Deluxe Edition)" to 17,
        "Look Up Child" to 13, "How Can It Be" to 12, "Behold" to 10, "How Can It Be (Deluxe Edition)" to 17,
        "Lauren Daigle (Instrumental)" to 23, "Apple Music Nashville Sessions" to 8, "Sessions" to 8, "Behold: The Complete Set" to 15,
        "Behold (Instrumental)" to 14, "Lauren Daigle TikTok Bundle" to 8,
    )

    /** The 8 clips (seconds) of the TikTok bundle, Apple 1830512736 — YouTube Music lists it as «Lauren Daigle». */
    private val bundle = listOf(
        30 to "Saint Ferdinand (feat. Jon Batiste & Natalie Hemby)", 23 to "New", 43 to "To Know Me", 63 to "Kaleidoscope Jesus",
        64 to "Valuable", 51 to "Don’t Believe Them", 26 to "Ego", 38 to "These Are The Days",
    )

    /** The 23 songs of the album, Apple 1694346740 (OLAK5uy_najTWGIp_CsLnFzUd2rKBAN3MVU80SnCw on YouTube Music). */
    private val album = listOf(
        258 to "Thank God I Do", 257 to "Saint Ferdinand (feat. Jon Batiste & Natalie Hemby)", 176 to "New", 191 to "Waiting",
        211 to "To Know Me", 234 to "Kaleidoscope Jesus", 269 to "Valuable", 226 to "Don't Believe Them", 208 to "Ego",
        230 to "These Are The Days", 242 to "Salvation Mountain (feat. Gary Clark Jr.)", 289 to "Back To Me", 200 to "21 Days",
        249 to "Love Me Still", 57 to "Interlude #1", 213 to "Turbulent Skies", 154 to "Sometimes", 53 to "Interlude #2",
        188 to "Inherited", 221 to "He’s Never Gunna Change", 208 to "Be Okay", 54 to "Interlude #3", 220 to "You’re All I’ll Take With Me",
    )

    @Test
    fun `row 1207 - the page's own probes alone spend the four reads on Lauren Daigle's page`() {
        val floors = buildFloorTracks(itunes)
        // The bundle is its own iTunes title, so «Lauren Daigle» is floored by the album (23), and the bundle's tile is probed first.
        assertEquals(23, floors[plainKey(reconKey("Lauren Daigle"))])
        // Her shelved albums iTunes floors: every one is a probe of the page («wanted»), more than the page's four reads.
        val shelf = listOf("Lauren Daigle", "Behold: The Complete Set", "Look Up Child", "How Can It Be", "Behold", "Sessions")
        val floored = shelf.filter { floors[plainKey(reconKey(it))] != null }
        assertEquals(shelf, floored)
        assertTrue(floored.size >= 4)
        assertEquals(shelf.first(), floored.maxByOrNull { floors[plainKey(reconKey(it))] ?: 0 })
    }

    @Test
    fun `row 1207 - the bundle fails, the album passes, so a search that can read one hit finds it`() {
        val failing = ArtistItemsViewModel.qualityOf(bundle)
        assertFalse(failing.basicOk)
        assertTrue(looksLikeClipBundle(bundle.map { it.first }))
        val real = ArtistItemsViewModel.qualityOf(album)
        assertTrue(real.basicOk)
        assertFalse(looksLikeClipBundle(album.map { it.first }))
        // What betterEditionAnswer demands of a hit it could read: complete against the iTunes floor, at least as many songs.
        assertTrue(isComplete(real, buildFloorTracks(itunes)[plainKey(reconKey("Lauren Daigle"))]) && real.songCount >= failing.songCount)
        // The page's edition score shows the album over the bundle once both are known.
        assertTrue(editionRank(real) > editionRank(failing))
        assertTrue(editionRank(real) > editionRank(null))
    }

    @Test
    fun `row 1207 - row 1206's identity check keeps Lauren Daigle's own catalogue`() {
        val hits = itunes.map { (title, count) -> ItunesAlbumHit(title = title, trackCount = count, artistId = "722177758", artistName = "Lauren Daigle") }
        // What her page lists: the bundle's «Lauren Daigle» proves nothing (it is her name), the other albums do.
        val own = listOf("Lauren Daigle", "Look Up Child", "How Can It Be", "Behold", "Thank God I Do", "You Say")
        assertEquals(hits, provenCatalogue(hits, own, "Lauren Daigle"))
    }

    @Test
    fun `row 1207 - each better-edition search of the artist page reads with its own budget`() {
        val page = File(root, "app/src/main/kotlin/com/music/echo/viewmodels/ArtistViewModel.kt").readText()
        assertTrue(page.contains("val searchReads = java.util.concurrent.atomic.AtomicInteger(0)"))
        assertTrue(page.contains("ArtistItemsViewModel.betterEdition(album, quality, name, artistId, searchReads, BETTER_EDITION_READS)"))
        assertTrue(page.contains("private const val BETTER_EDITION_READS = 3"))
        // Before: the search read from what the probes left — nothing on a page with four floored albums.
        assertFalse(page.contains("betterEdition(album, quality, name, artistId, editionReads, MAX_EDITION_READS)"))
        // The probes keep their own cap; the searches keep theirs.
        assertTrue(page.contains(".filter { editionReads.incrementAndGet() <= MAX_EDITION_READS }"))
        assertTrue(page.contains("if (betterEditionsAsked.incrementAndGet() > MAX_BETTER_EDITION_SEARCHES) break"))
        // The album page already had its own: the same three reads.
        val albumPage = File(root, "app/src/main/kotlin/com/music/echo/viewmodels/AlbumViewModel.kt").readText()
        assertTrue(albumPage.contains("private const val BETTER_EDITION_READS = 3"))
    }
}
