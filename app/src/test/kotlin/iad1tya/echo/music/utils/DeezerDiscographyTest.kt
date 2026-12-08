package iad1tya.echo.music.utils

import iad1tya.echo.music.spotify.SpotifyArtistInfo
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Owner 2026-12-08: Deezer's releases of the artist, read in the shape Spotify's are merged. The fixtures follow the fields Deezer's public
 * API documents (`/search/artist`, `/artist/<id>/albums`: `id`, `title`, `release_date`, `cover_xl`, `record_type`, `explicit_lyrics`,
 * `next`); the sandbox that wrote them could not reach api.deezer.com (proxy 403), so the live shape is [NOT VERIFIED] there.
 */
class DeezerDiscographyTest {

    private fun obj(text: String) = requireNotNull(DeezerDiscography.answerOf(text))

    private val search = """
        {"data":[
          {"id":4213491,"name":"Lauren Daigle","link":"https://www.deezer.com/artist/4213491","picture_xl":"x.jpg","nb_album":40,"nb_fan":1,"type":"artist"},
          {"id":99,"name":"Lauren Daigle Tribute","type":"artist"}
        ],"total":2}
    """.trimIndent()

    @Test
    fun `the artist is the one search hit of exactly that name, never an ambiguous one`() {
        assertEquals("4213491", DeezerDiscography.pickArtistId(obj(search), "lauren  DAIGLE"))
        assertEquals("4213491", DeezerDiscography.pickArtistId(obj(search), "Lauren Daigle"))
        assertNull("no hit of that name", DeezerDiscography.pickArtistId(obj(search), "Lauren"))
        val two = """{"data":[{"id":1,"name":"Alex Campos"},{"id":2,"name":"Álex Campos"}]}"""
        assertNull("two artists of that name: which one is unknown", DeezerDiscography.pickArtistId(obj(two), "Alex Campos"))
        val same = """{"data":[{"id":1,"name":"Alex Campos"},{"id":1,"name":"Alex Campos"}]}"""
        assertEquals("the same artist twice is one", "1", DeezerDiscography.pickArtistId(obj(same), "Alex Campos"))
        assertNull(DeezerDiscography.pickArtistId(obj(search), " "))
    }

    @Test
    fun `record_type maps to the kinds Spotify's releases carry`() {
        assertEquals("ALBUM", DeezerDiscography.kindOf("album"))
        assertEquals("EP", DeezerDiscography.kindOf("ep"))
        assertEquals("SINGLE", DeezerDiscography.kindOf("single"))
        assertEquals("COMPILATION", DeezerDiscography.kindOf("compile"))
        assertEquals("ALBUM", DeezerDiscography.kindOf(" Album "))
        assertNull(DeezerDiscography.kindOf("audiobook"))
        assertNull(DeezerDiscography.kindOf(null))
    }

    private val albumsPage1 = """
        {"data":[
          {"id":51174732,"title":"Look Up Child","link":"https://www.deezer.com/album/51174732","cover_xl":"https://cdn-images.dzcdn.net/images/cover/a/1000x1000-000000-80-0-0.jpg","release_date":"2018-09-07","record_type":"album","explicit_lyrics":false,"type":"album"},
          {"id":422233537,"title":"Lauren Daigle","cover_xl":"https://cdn-images.dzcdn.net/images/cover/b/1000x1000-000000-80-0-0.jpg","release_date":"2023-05-12","record_type":"album","explicit_lyrics":true,"type":"album"},
          {"id":3,"title":"Thank God I Do","release_date":"2023-03-31","record_type":"single","type":"album"},
          {"id":4,"title":"Behold (A Christmas Collection)","release_date":"0000-00-00","record_type":"ep","type":"album"},
          {"id":5,"title":"  ","release_date":"2020-01-01","record_type":"single"},
          {"title":"no id","release_date":"2020-01-01","record_type":"single"}
        ],"total":7,"next":"https://api.deezer.com/artist/4213491/albums?limit=100&index=100"}
    """.trimIndent()

    private val albumsPage2 = """
        {"data":[{"id":6,"title":"Hits Cristianos 2019","release_date":"2019-02-01","record_type":"compile","type":"album"},
                 {"id":3,"title":"Thank God I Do","release_date":"2023-03-31","record_type":"single","type":"album"}],
         "total":7,"next":"https://api.deezer.com/artist/4213491/albums?limit=100&index=200"}
    """.trimIndent()

    @Test
    fun `a page's releases keep Deezer's id, title, date, cover and kind, an explicit one too`() {
        val releases = DeezerDiscography.releasesOf(obj(albumsPage1))
        assertEquals(listOf("51174732", "422233537", "3", "4"), releases.map { it.id })
        assertEquals(
            SpotifyArtistInfo.Release(
                "422233537", "Lauren Daigle", "2023-05-12", 2023,
                "https://cdn-images.dzcdn.net/images/cover/b/1000x1000-000000-80-0-0.jpg", "ALBUM",
            ),
            releases[1],
        )
        assertEquals("SINGLE", releases[2].kind)
        // Deezer's «unknown date» is no year.
        assertNull(releases[3].year)
        assertNull(releases[3].releaseDate)
        assertEquals("EP", releases[3].kind)
    }

    @Test
    fun `next is followed only on Deezer's API`() {
        assertEquals("https://api.deezer.com/artist/4213491/albums?limit=100&index=100", DeezerDiscography.nextOf(obj(albumsPage1)))
        assertNull(DeezerDiscography.nextOf(obj("""{"data":[],"next":"https://example.com/artist/1/albums?index=100"}""")))
        assertNull(DeezerDiscography.nextOf(obj("""{"data":[]}""")))
    }

    @Test
    fun `an error answer or a body that is no JSON object is no answer`() {
        assertNull(DeezerDiscography.answerOf("""{"error":{"type":"Exception","message":"Quota limit exceeded","code":4}}"""))
        assertNull(DeezerDiscography.answerOf("<html>"))
        assertNull(DeezerDiscography.answerOf("[]"))
    }

    @Test
    fun `the read follows next up to its page cap, each release once`() = runBlocking {
        val asked = ArrayList<String>()
        val outcome = DeezerDiscography.fetchWith(" Lauren Daigle ") { url ->
            asked += url
            when {
                url.contains("/search/artist") -> search
                url.endsWith("index=100") -> albumsPage2
                url.contains("/artist/4213491/albums") -> albumsPage1
                else -> null
            }
        }
        assertFalse(outcome.failed)
        assertEquals(listOf("51174732", "422233537", "3", "4"), outcome.releases.map { it.id })
        assertEquals(
            listOf(
                "https://api.deezer.com/search/artist?q=Lauren+Daigle&limit=5",
                "https://api.deezer.com/artist/4213491/albums?limit=100",
                "https://api.deezer.com/artist/4213491/albums?limit=100&index=100",
            ),
            asked,
        )
        assertEquals(DeezerDiscography.MAX_PAGES, asked.size - 1)
    }

    @Test
    fun `no such artist is an answer, an unanswered request or an error page is a failure with nothing`() = runBlocking {
        val none = DeezerDiscography.fetchWith("Nobody At All") { """{"data":[],"total":0}""" }
        assertFalse(none.failed)
        assertTrue(none.releases.isEmpty())
        val offline = DeezerDiscography.fetchWith("Lauren Daigle") { null }
        assertTrue(offline.failed)
        val quota = DeezerDiscography.fetchWith("Lauren Daigle") { url ->
            if (url.contains("/search/")) search else """{"error":{"type":"Exception","message":"Quota limit exceeded","code":4}}"""
        }
        assertTrue(quota.failed)
        assertTrue("a failed read gives nothing, never a part", quota.releases.isEmpty())
        var asked = 0
        val blank = DeezerDiscography.fetchWith("  ") { asked++; search }
        assertFalse(blank.failed)
        assertEquals("no name, no request", 0, asked)
    }

    private val albumTracks = """
        {"data":[
          {"id":3135556,"readable":true,"title":"Rescue","title_short":"Rescue","duration":263,"track_position":1,"disk_number":1,"explicit_lyrics":false,"artist":{"id":4213491,"name":"Lauren Daigle","type":"artist"},"type":"track"},
          {"id":3135557,"title":"You Say","duration":275,"artist":{"id":4213491,"name":"Lauren Daigle"},"type":"track"},
          {"id":3135558,"title":" ","duration":200,"artist":{"name":"Lauren Daigle"}},
          {"id":3135559,"title":"Look Up Child","artist":{"name":""}}
        ],"total":4}
    """.trimIndent()

    @Test
    fun `a Deezer-only release's songs come from its tracks list, on its title, and an unanswered page is no answer`() = runBlocking {
        val asked = ArrayList<String>()
        val tracks = DeezerDiscography.albumTracksWith("51174732", "Look Up Child") { url -> asked += url; albumTracks }
        assertEquals(listOf("https://api.deezer.com/album/51174732/tracks?index=0&limit=100"), asked)
        assertEquals(
            listOf(
                AppleMusicArtistPage.Track("Rescue", listOf("Lauren Daigle"), "Look Up Child", 263_000L),
                AppleMusicArtistPage.Track("You Say", listOf("Lauren Daigle"), "Look Up Child", 275_000L),
                AppleMusicArtistPage.Track("Look Up Child", emptyList(), "Look Up Child", null),
            ),
            tracks,
        )
        assertNull("offline", DeezerDiscography.albumTracksWith("1", null) { null })
        assertNull("an error answer", DeezerDiscography.albumTracksWith("1", null) { """{"error":{"type":"DataException","code":800}}""" })
        assertEquals("an album with no songs", emptyList<AppleMusicArtistPage.Track>(), DeezerDiscography.albumTracksWith("1", null) { """{"data":[],"total":0}""" })
    }

    @Test
    fun `a Deezer-only release opened without its title reads the title from the album first`() = runBlocking {
        val asked = ArrayList<String>()
        val tracks = DeezerDiscography.albumTracksWith("51174732", null) { url ->
            asked += url
            if (url.endsWith("/album/51174732")) """{"id":51174732,"title":"Look Up Child"}""" else albumTracks
        }
        assertEquals(listOf("https://api.deezer.com/album/51174732", "https://api.deezer.com/album/51174732/tracks?index=0&limit=100"), asked)
        assertEquals(listOf("Look Up Child"), tracks.orEmpty().map { it.album }.distinct())
    }
}
