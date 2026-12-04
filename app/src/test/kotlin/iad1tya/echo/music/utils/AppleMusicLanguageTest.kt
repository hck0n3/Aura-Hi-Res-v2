package iad1tya.echo.music.utils

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Owner 2026-12-03: Apple Music's texts in the app's language. The fixtures are REAL pages fetched on 2026-12-03, trimmed to the fields
 * read: Coldplay's artist page in the us store as it is (en-US) and asked with `?l=es-419` (Apple answers with its es-MX page), and the
 * album pages of «Kind of Blue» (Spanish notes exist) and «Midnights» (none in Spanish: Apple leaves them out, no English fill) with
 * `?l=es-419`.
 */
class AppleMusicLanguageTest {

    private fun fixture(name: String): String =
        requireNotNull(javaClass.getResource("/apple_music/$name")) { "missing fixture $name" }.readText()

    @Test
    fun `the artist page gives its bio as plain text, in the page's language`() {
        val spanish = requireNotNull(AppleMusicArtistPage.parse(fixture("artist_coldplay_us_l_es.html")))
        assertEquals("es-MX", spanish.bioLanguage)
        val bio = spanish.bio!!
        assertTrue(bio.startsWith("Tocada por la varita del éxito desde sus comienzos"))
        assertFalse("tags are dropped", bio.contains("<I>"))
        assertTrue("the italic title stays as text", bio.contains("Desde Parachutes, el álbum debut"))

        val english = requireNotNull(AppleMusicArtistPage.parse(fixture("artist_coldplay_us.html")))
        assertEquals("en-US", english.bioLanguage)
        assertTrue(english.bio!!.startsWith("Coldplay isn’t only one of the most popular British bands"))
    }

    @Test
    fun `asked in Spanish, the shelves keep their ids, years, markers and latest release`() {
        val english = requireNotNull(AppleMusicArtistPage.parse(fixture("artist_coldplay_us.html")))
        val spanish = requireNotNull(AppleMusicArtistPage.parse(fixture("artist_coldplay_us_l_es.html")))
        for (shelf in listOf<(AppleMusicArtistPage.Sections) -> List<AppleMusicArtistPage.Album>>(
            { it.studioAlbums }, { it.singles }, { it.liveAlbums },
        )) {
            assertEquals(shelf(english).map { it.appleId to it.year }, shelf(spanish).map { it.appleId to it.year })
            assertTrue(shelf(spanish).isNotEmpty())
        }
        assertEquals(english.similarArtists, spanish.similarArtists)
        assertEquals(english.seeAll, spanish.seeAll)
        assertTrue(spanish.seeAll.contains(AppleMusicArtistPage.Shelf.SINGLES))
        assertEquals(english.playlists.map { it.appleId }, spanish.playlists.map { it.appleId })
        // The latest release's date line is «22 ago 2025» in Spanish, «Aug 22, 2025» in English: the same year.
        assertNotNull(spanish.latestRelease)
        assertEquals(english.latestRelease!!.appleId, spanish.latestRelease!!.appleId)
        assertEquals(english.latestRelease!!.year, spanish.latestRelease!!.year)
        assertEquals(english.topSongs, spanish.topSongs)
        // Only Apple's own playlist names are translated.
        assertEquals("Coldplay Video Essentials", english.playlists[1].title)
        assertEquals("Coldplay: vídeos imprescindibles", spanish.playlists[1].title)
    }

    @Test
    fun `an artist page without a bio has none`() {
        val page = requireNotNull(AppleMusicArtistPage.parse(fixture("artist_juanes_mx.html")))
        assertNull(page.bio)
        assertNull(page.bioLanguage)
    }

    @Test
    fun `the album page says its language, and gives no notes when Apple has none in it`() {
        val kindOfBlue = requireNotNull(AppleMusicAlbumPage.parseAlbumPage(fixture("album_kind_of_blue_us_l_es.html")))
        assertEquals("es-MX", kindOfBlue.language)
        assertTrue(kindOfBlue.notes!!.startsWith("En 1959, entre la disolución del primer quinteto de Miles Davis"))

        val english = requireNotNull(AppleMusicAlbumPage.parseAlbumPage(fixture("album_kind_of_blue_us_lang.html")))
        assertEquals("en-US", english.language)
        assertTrue(english.notes!!.startsWith("100 Best Albums In the years"))

        val midnights = requireNotNull(AppleMusicAlbumPage.parseAlbumPage(fixture("album_midnights_us_l_es.html")))
        assertEquals("es-MX", midnights.language)
        assertNull("no Spanish notes, and no English ones in their place", midnights.notes)
        assertTrue(midnights.badges.any)
    }

    @Test
    fun `a page without a language attribute has none`() {
        assertNull(AppleMusicAlbumPage.pageLanguage("<!DOCTYPE html><html><head></head></html>"))
        assertNull(AppleMusicAlbumPage.parseAlbumPage(fixture("album_midnights_mx.html"))!!.language)
        assertEquals("pt-BR", AppleMusicAlbumPage.pageLanguage("""<html dir="ltr" lang="pt-BR"><head>"""))
    }
}
