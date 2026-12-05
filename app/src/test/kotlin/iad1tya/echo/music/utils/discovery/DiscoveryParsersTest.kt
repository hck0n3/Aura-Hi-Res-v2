package iad1tya.echo.music.utils.discovery

import iad1tya.echo.music.utils.discovery.DiscoveryParsers.AppleKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

/** The readers of the discovery shelves against trimmed copies of real answers (2026-12-03). */
class DiscoveryParsersTest {

    private fun fixture(name: String): String =
        requireNotNull(javaClass.getResource("/discovery/$name")) { "missing fixture $name" }.readText()

    @Test
    fun `Apple top charts give the songs with their length and the albums, in chart order`() {
        val items = DiscoveryParsers.appleItems(fixture("apple_music/top_charts_es.html"))
        val songs = items.filter { it.kind == AppleKind.SONG }
        val albums = items.filter { it.kind == AppleKind.ALBUM }
        assertEquals(4, songs.size)
        val first = songs.first()
        assertEquals("Sexo Nama (feat. De La Rose)", first.title)
        assertEquals("Anuel AA", first.subtitle)
        assertEquals(299_429, first.durationMs)
        assertEquals("6839341154", first.appleId)
        assertTrue(first.artworkUrl!!.endsWith("/600x600bb.jpg"))
        assertFalse(first.artworkUrl!!.contains("{"))
        assertEquals("Real Hasta La Muerte II", albums.first().title)
        assertEquals("Anuel AA", albums.first().subtitle)
        assertTrue(items.any { it.kind == AppleKind.PLAYLIST })
    }

    @Test
    fun `the Apple new music page gives albums and songs by id`() {
        val items = DiscoveryParsers.appleItems(fixture("apple_music/new_es.html"))
        assertTrue(items.count { it.kind == AppleKind.ALBUM } >= 3)
        assertTrue(items.count { it.kind == AppleKind.SONG } >= 3)
        assertTrue(items.all { it.appleId.all(Char::isLetterOrDigit) || it.appleId.startsWith("pl.") })
        assertEquals(items.size, items.distinctBy { it.kind to it.appleId }.size)
    }

    @Test
    fun `a page without Apple's data is no items, never an error`() {
        assertTrue(DiscoveryParsers.appleItems("<html></html>").isEmpty())
        assertTrue(DiscoveryParsers.appleItems("""<script id="serialized-server-data">{not json</script>""").isEmpty())
    }

    @Test
    fun `iTunes lookup gives the release date, the genre and the kind`() {
        val entries = DiscoveryParsers.itunesEntries(fixture("apple_music/itunes_lookup_new_mx.json"))
        assertEquals(6, entries.size)
        val album = entries.first()
        assertTrue(album.isAlbum)
        assertEquals("Latin Urban", album.genre)
        assertEquals(LocalDate.of(2026, 11, 26), album.releaseDate)
        assertTrue(album.artworkUrl!!.contains("600x600bb"))
        val song = entries.first { !it.isAlbum }
        assertTrue(song.durationMs > 0)
        assertTrue(DiscoveryParsers.itunesEntries("<html>").isEmpty())
    }

    @Test
    fun `Spotify's grid gives the categories with their image, and the music filter drops podcasts and audiobooks`() {
        val grid = DiscoveryParsers.spotifyCategories(fixture("spotify/search_grid_es.html"))
        assertTrue(grid.any { it.title == "Latina" && it.id == "0JQ5DAqbMKFxXaXKP7zcDp" && it.imageUrl != null })
        assertFalse("«Eventos en directo» links to /concerts, not a category", grid.any { it.title == "Eventos en directo" })
        val music = DiscoveryRules.musicCategories(grid).map { it.title }
        assertTrue(music.containsAll(listOf("Latina", "Pop", "Hip hop", "Décadas", "Música para entrenar")))
        for (gone in listOf("Música", "Pódcasts", "Audiolibros", "El 2026 en pódcasts", "Misterio e intriga")) {
            assertFalse(gone, music.contains(gone))
        }
    }

    @Test
    fun `a Spotify category page gives its playlist shelves and leaves the albums out`() {
        val shelves = DiscoveryParsers.spotifyCategoryShelves(fixture("spotify/genre_latin.html"))
        assertTrue(shelves.isNotEmpty())
        val all = shelves.flatMap { it.playlists }
        assertTrue(all.any { it.title == "Lo mejor del mes" && it.id == "37i9dQZF1DWZoF06RIo9el" })
        assertTrue(all.all { it.id.length == 22 })
        assertFalse(all.any { it.title == "Real Hasta La Muerte II" })
    }

    @Test
    fun `the embed page gives the playlist's songs with every artist and the length`() {
        val playlist = DiscoveryParsers.spotifyEmbedPlaylist(fixture("spotify/embed_playlist_viva_latino.html"))
        assertNotNull(playlist)
        assertEquals("Viva Latino", playlist!!.name)
        assertEquals(3, playlist.tracks.size)
        assertEquals("Bichote", playlist.tracks[0].title)
        assertEquals(listOf("Anuel AA"), playlist.tracks[0].artists)
        assertEquals(200_869, playlist.tracks[0].durationMs)
        assertEquals("6S1w1u1J8fldyPXuje4AGw", playlist.tracks[0].id)
        assertEquals(listOf("Fuerza Regida", "Grand Theft Auto VI"), playlist.tracks[1].artists)
        assertNull(DiscoveryParsers.spotifyEmbedPlaylist("<html></html>"))
    }

    @Test
    fun `the artist overview gives the related artists and the monthly listeners`() {
        val union = DiscoveryParsers.parseObject(fixture("spotify/artist_union_related_bad_bunny.json"))!!
        val related = DiscoveryParsers.spotifyRelatedArtists(union)
        assertEquals(listOf("Rauw Alejandro", "J Balvin", "Tainy", "JHAYCO"), related.map { it.name })
        assertEquals("1mcTU81TzQhprhouKaTkpq", related.first().spotifyId)
        assertTrue(related.first().imageUrl!!.startsWith("https://i.scdn.co/"))
        assertEquals(89_563_805L, DiscoveryParsers.spotifyMonthlyListeners(union))
    }

    @Test
    fun `the charts page gives the visitor's own Top 50, never the global one`() {
        val shelves = DiscoveryParsers.spotifyCategoryShelves(fixture("spotify/genre_charts_us.html"))
        assertEquals("Top 50 - USA", DiscoveryRules.localTop50(shelves, countryNameEnglish = null)?.title)
        assertEquals("Top 50 - Mexico", DiscoveryRules.localTop50(shelves, countryNameEnglish = "Mexico")?.title)
        assertEquals("not listed: the featured one", "Top 50 - USA", DiscoveryRules.localTop50(shelves, "Narnia")?.title)
        assertNull(DiscoveryRules.localTop50(emptyList(), "Mexico"))
    }

    @Test
    fun `a genre page gives only its New Releases albums and Best New Songs, in page order`() {
        val html = fixture("apple_music/genre_latin_mx.html")
        val albums = DiscoveryParsers.appleShelf(html, "New Releases")
        assertEquals(listOf("Real Hasta La Muerte II", "Disco Duro", "Latinaje Deluxe", "CUANDO SEA GRANDE"), albums.map { it.title })
        assertTrue(albums.all { it.kind == AppleKind.ALBUM })
        assertEquals("6839341139", albums.first().appleId)
        assertEquals("Anuel AA", albums.first().subtitle)
        assertTrue(albums.first().artworkUrl!!.endsWith("/600x600bb.jpg"))
        val songs = DiscoveryParsers.appleShelf(html, "best new songs")
        assertEquals(4, songs.size)
        assertTrue(songs.all { it.kind == AppleKind.SONG })
        assertEquals("Malas Ideas", songs.first().title)
        assertEquals("Anuel AA", songs[1].subtitle)
        assertTrue(DiscoveryParsers.appleShelf(html, "Nuevos lanzamientos").isEmpty())
        assertTrue(DiscoveryParsers.appleShelf("<html></html>", "New Releases").isEmpty())
    }

    @Test
    fun `the genre room gives every genre page with its English name`() {
        val genres = DiscoveryParsers.appleGenres(fixture("apple_music/genre_room_mx.html"))
        assertEquals(52, genres.size)
        assertEquals(genres.size, genres.distinctBy { it.curatorId }.size)
        assertTrue(genres.all { it.curatorId.all(Char::isDigit) && it.title.isNotBlank() })
        assertEquals("1531542847", genres.first { it.title == "Latin" }.curatorId)
        assertEquals("989061415", genres.first { it.title == "Hip-Hop/Rap" }.curatorId)
        assertTrue("no invisible marks before a name", genres.any { it.title == "T-Pop" })
        assertTrue(DiscoveryParsers.appleGenres("<html></html>").isEmpty())
    }

    @Test
    fun `the chips show the genre names in the app's language, matched by page id`() {
        val english = DiscoveryParsers.appleGenres(fixture("apple_music/genre_room_mx.html"))
        val spanish = DiscoveryParsers.appleGenres(fixture("apple_music/genre_room_mx_es.html"))
        val labelled = DiscoveryParsers.labelled(english, spanish)
        assertEquals(english.map { it.curatorId to it.title }, labelled.map { it.curatorId to it.title })
        val latin = labelled.first { it.curatorId == "1531542847" }
        assertEquals("Latin", latin.title)
        assertEquals("Latinoamérica", latin.label)
        assertEquals("Hip-hop/rap", labelled.first { it.title == "Hip-Hop/Rap" }.label)
        assertEquals("not in the localized room: English", english, DiscoveryParsers.labelled(english, emptyList()))
    }
}
