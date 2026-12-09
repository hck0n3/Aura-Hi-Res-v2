package iad1tya.echo.music.utils

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

/**
 * Owner 2026-12-03 («aprovechar Apple Music» on the album page). The fixtures are REAL answers fetched on 2026-12-03, trimmed to the
 * fields read: the iTunes album searches «Taylor Swift Midnights» (us) and «Bad Bunny DeBÍ TiRAR MáS FOToS» (mx, which does NOT list the
 * album), Apple's search page for the latter (mx), the iTunes lookup of its id, and the public album pages of Midnights (us: English notes,
 * Atmos + Lossless; mx: no notes), Kind of Blue (us: Hi-Res Lossless) and DeBÍ TiRAR MáS FOToS (mx: Spanish notes).
 */
class AppleMusicAlbumPageTest {

    private fun fixture(name: String): String =
        requireNotNull(javaClass.getResource("/apple_music/$name")) { "missing fixture $name" }.readText()

    @Test
    fun `the album is matched by artist, exact title and year, never a deluxe edition or another artist's cover`() {
        val hits = AppleMusicAlbumPage.parseItunes(fixture("itunes_search_album_midnights_us.json"))
        assertNotNull(hits)
        val hit = AppleMusicAlbumPage.pickAlbum(hits!!, "Midnights", "Taylor Swift", 2022)
        assertEquals("1649434996", hit?.appleId)
        assertEquals(LocalDate.of(2022, 10, 21), hit?.releaseDate)
        assertEquals("℗ 2022 Taylor Swift", hit?.copyright)
        assertEquals("https://music.apple.com/us/album/midnights/1649434996", hit?.url)
        // Unknown year on YouTube's side still matches; a year two apart does not.
        assertEquals("1649434996", AppleMusicAlbumPage.pickAlbum(hits, "Midnights", "Taylor Swift", null)?.appleId)
        assertNull(AppleMusicAlbumPage.pickAlbum(hits, "Midnights", "Taylor Swift", 2024))
        // Another artist with the same album title is not it.
        assertNull(AppleMusicAlbumPage.pickAlbum(hits, "Midnights", "Lana Del Rey", 2022))
        // A YouTube «Midnights (3am Edition)» finds that edition, not the standard one.
        assertEquals("1650859878", AppleMusicAlbumPage.pickAlbum(hits, "Midnights (3am Edition)", "Taylor Swift", 2022)?.appleId)
    }

    @Test
    fun `row 1039 - Apple's album lends its date, label and badges only to a YouTube album of about as many songs`() {
        // iTunes (us, 2026-12-09): Lauren Daigle's 23-song album and her 8-clip bundle, which YouTube Music titles «Lauren Daigle» too.
        val hits = AppleMusicAlbumPage.parseItunes(
            """{"resultCount":2,"results":[
              {"wrapperType":"collection","collectionId":1694346740,"collectionName":"Lauren Daigle","artistName":"Lauren Daigle",
               "collectionViewUrl":"https://music.apple.com/us/album/lauren-daigle/1694346740?uo=4","releaseDate":"2023-09-08T07:00:00Z",
               "copyright":"℗ 2023 Centricity Music","trackCount":23},
              {"wrapperType":"collection","collectionId":1830512736,"collectionName":"Lauren Daigle TikTok Bundle","artistName":"Lauren Daigle",
               "collectionViewUrl":"https://music.apple.com/us/album/lauren-daigle-tiktok-bundle/1830512736?uo=4","releaseDate":"2023-04-27T07:00:00Z",
               "trackCount":8}]}""",
        )!!
        assertEquals(23, hits.first().trackCount)
        assertEquals("1694346740", AppleMusicAlbumPage.pickAlbum(hits, "Lauren Daigle", "Lauren Daigle", 2023, trackCount = 23)?.appleId)
        assertNull("the 8-clip release is not the 23-song album", AppleMusicAlbumPage.pickAlbum(hits, "Lauren Daigle", "Lauren Daigle", 2023, trackCount = 8))
        assertEquals("unknown count: as before", "1694346740", AppleMusicAlbumPage.pickAlbum(hits, "Lauren Daigle", "Lauren Daigle", 2023)?.appleId)
        assertFalse(AppleMusicAlbumPage.similarTrackCount(23, 8))
        assertTrue("a standard edition against its deluxe", AppleMusicAlbumPage.similarTrackCount(13, 18))
        assertTrue(AppleMusicAlbumPage.similarTrackCount(1, 4))
        assertFalse(AppleMusicAlbumPage.similarTrackCount(1, 5))
        assertTrue(AppleMusicAlbumPage.similarTrackCount(null, 8))
        assertTrue(AppleMusicAlbumPage.similarTrackCount(23, 0))
    }

    @Test
    fun `row 1039 - a deluxe edition holding every song of the YouTube album is that album`() {
        // Review: a 10-song standard edition on YouTube Music against Apple's 16-song deluxe.
        val tracks = AppleMusicAlbumPage.parseTrackNames(
            """{"resultCount":4,"results":[
              {"wrapperType":"collection","collectionName":"Album (Deluxe)"},
              {"wrapperType":"track","trackName":"Canción Uno"},
              {"wrapperType":"track","trackName":"Dos (feat. Otro)"},
              {"wrapperType":"track","trackName":"Tres [Bonus Track]"}]}""",
        )!!
        assertEquals(listOf("Canción Uno", "Dos (feat. Otro)", "Tres [Bonus Track]"), tracks)
        assertTrue(AppleMusicAlbumPage.containsSongs(tracks, listOf("Cancion uno", "Dos")))
        assertFalse("another release", AppleMusicAlbumPage.containsSongs(tracks, listOf("Canción Uno", "Cuatro", "Cinco")))
        assertFalse(AppleMusicAlbumPage.containsSongs(tracks, emptyList()))
        assertNull(AppleMusicAlbumPage.parseTrackNames("<html>403 Forbidden</html>"))
    }

    @Test
    fun `an answer that is not iTunes is a failure, not an empty catalogue`() {
        assertNull(AppleMusicAlbumPage.parseItunes("<html>403 Forbidden</html>"))
        assertEquals(emptyList<AppleMusicAlbumPage.Hit>(), AppleMusicAlbumPage.parseItunes("""{"resultCount":0,"results":[]}"""))
    }

    @Test
    fun `when iTunes Search misses the album, Apple's search page finds it and a lookup dates it`() {
        val itunes = AppleMusicAlbumPage.parseItunes(fixture("itunes_search_album_dtmf_mx.json"))!!
        assertNull("iTunes lists only covers of it", AppleMusicAlbumPage.pickAlbum(itunes, "DeBÍ TiRAR MáS FOToS", "Bad Bunny", 2025))

        val page = AppleMusicAlbumPage.parseSearchPage(fixture("search_dtmf_mx.html"))
        assertNotNull(page)
        val candidate = AppleMusicAlbumPage.pickAlbum(page!!, "DeBÍ TiRAR MáS FOToS", "Bad Bunny", null)
        assertEquals("1787022393", candidate?.appleId)
        assertEquals("https://music.apple.com/mx/album/deb%C3%AD-tirar-m%C3%A1s-fotos/1787022393", candidate?.url)

        val lookup = AppleMusicAlbumPage.parseItunes(fixture("itunes_lookup_1787022393_mx.json"))!!.single()
        assertEquals(LocalDate.of(2025, 1, 5), lookup.releaseDate)
        assertEquals("℗ 2024 Rimas Entertainment LLC.", lookup.copyright)
    }

    @Test
    fun `the album page gives the editor notes as plain text and the audio badges`() {
        val midnights = AppleMusicAlbumPage.parseAlbumPage(fixture("album_midnights_us.html"))
        assertNotNull(midnights)
        val notes = midnights!!.notes!!
        assertTrue(notes.startsWith("Let‘s start with that speech."))
        assertFalse("tags are dropped", notes.contains("<i>"))
        assertTrue("the italic title stays as text", notes.contains("On Midnights, her tenth LP"))
        assertTrue("paragraphs are kept", notes.contains("\n\n"))
        assertEquals(AppleMusicAlbumPage.AudioBadges(lossless = true, hiResLossless = false, dolbyAtmos = true), midnights.badges)

        val kindOfBlue = AppleMusicAlbumPage.parseAlbumPage(fixture("album_kind_of_blue_us.html"))!!
        assertTrue(kindOfBlue.badges.hiResLossless)
        assertTrue(kindOfBlue.notes!!.startsWith("100 Best Albums In the years"))

        val spanish = AppleMusicAlbumPage.parseAlbumPage(fixture("album_dtmf_mx.html"))!!
        assertTrue(spanish.notes!!.startsWith("Un sinnúmero de artistas boricuas"))
    }

    @Test
    fun `a store without notes for the album answers no notes, and a page of another shape answers null`() {
        val mx = AppleMusicAlbumPage.parseAlbumPage(fixture("album_midnights_mx.html"))
        assertNotNull(mx)
        assertNull(mx!!.notes)
        assertTrue(mx.badges.any)
        assertNull(AppleMusicAlbumPage.parseAlbumPage("<html><body>nothing</body></html>"))
    }

    @Test
    fun `the label names only Hi-Res Lossless and Dolby Atmos, never plain Lossless`() {
        val midnights = AppleMusicAlbumPage.parseAlbumPage(fixture("album_midnights_us.html"))!!.badges
        assertEquals(listOf("Dolby Atmos"), midnights.highlights)
        val kindOfBlue = AppleMusicAlbumPage.parseAlbumPage(fixture("album_kind_of_blue_us.html"))!!.badges
        assertEquals(listOf("Hi-Res Lossless", "Dolby Atmos"), kindOfBlue.highlights)
        assertEquals(emptyList<String>(), AppleMusicAlbumPage.AudioBadges(lossless = true, hiResLossless = false, dolbyAtmos = false).highlights)
    }

    @Test
    fun `the source line recognises the stored notes whatever the whitespace`() {
        val notes = AppleMusicAlbumPage.parseAlbumPage(fixture("album_midnights_us.html"))!!.notes!!
        assertTrue(AppleMusicAlbumPage.isSameText(notes.replace("\n\n", "\n"), notes))
        assertFalse(AppleMusicAlbumPage.isSameText("Midnights is the tenth studio album by Taylor Swift.", notes))
        assertFalse(AppleMusicAlbumPage.isSameText(null, notes))
    }
}
