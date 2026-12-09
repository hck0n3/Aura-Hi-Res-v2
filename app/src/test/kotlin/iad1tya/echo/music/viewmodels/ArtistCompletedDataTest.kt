package iad1tya.echo.music.viewmodels

import com.music.innertube.models.AlbumItem
import com.music.innertube.models.Artist
import com.music.innertube.models.ArtistItem
import com.music.innertube.models.PlaylistItem
import com.music.innertube.models.SongItem
import iad1tya.echo.music.spotify.SpotifyArtistInfo
import iad1tya.echo.music.ui.screens.artist.ArtistExtraSources
import iad1tya.echo.music.ui.screens.artist.ArtistPopularOrder
import iad1tya.echo.music.utils.ArtistBioFallback
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

/** Owner 2026-12-04: what an artist page completed from Apple Music and Spotify stays on the phone, checked at most once a day. */
class ArtistCompletedDataTest {

    private val album = AlbumItem(browseId = "MPREb_a", playlistId = "OLAK5uy_a", title = "Album", artists = listOf(Artist("A", "UCa")), year = 2020, thumbnail = "https://x")
    private val built = PlaylistItem("aura~ar~us~123", "Single", Artist("A", null), null, "https://y", null, null, null)
    private val similar = ArtistItem(id = "UCb", title = "B", thumbnail = null, shuffleEndpoint = null, radioEndpoint = null)
    private val song = SongItem(id = "abcdefghijk", title = "Song", artists = listOf(Artist("A", "UCa")), thumbnail = "https://z")

    private fun record() = ArtistCompletedData(
        artistId = "UCa",
        extras = ArtistCompletedData.Part(
            ArtistExtraSources.Extras(
                liveAlbums = emptyList(),
                appearsOn = listOf(album),
                similarArtists = listOf(similar),
                albums = listOf(album, built),
                latest = ArtistExtraSources.Latest(built, "2026-11-30"),
                topSongs = listOf("song"),
                years = mapOf("aura~ar~us~123" to 2026),
                appleIds = mapOf("aura~ar~us~123" to "123"),
            ),
            at = 1_000L,
        ),
        videos = ArtistCompletedData.Part(listOf(song), 1_000L),
        spotify = ArtistCompletedData.Part(
            SpotifyArtistInfo.Info("sp", 3_004_978, "Bio", emptyList(), null, emptyList(), relatedArtists = emptyList()),
            2_000L,
        ),
        latest = ArtistCompletedData.Part(null, 2_000L),
        ranking = ArtistCompletedData.Part(ArtistPopularOrder.Ranking(listOf("song"), mapOf("song" to song)), 3_000L),
        bio = ArtistCompletedData.Part(ArtistBioFallback.Bio("Texto", ArtistBioFallback.Source.WIKIPEDIA, "es"), 3_000L),
        memo = mapOf("us|release|123" to album),
        appleBio = ArtistCompletedData.Part(
            ArtistCompletedData.AppleBio("A", ArtistBioFallback.Bio("Bio de Apple", ArtistBioFallback.Source.APPLE_MUSIC, "es-MX")),
            3_000L,
        ),
        language = "es-MX",
    )

    @Test
    fun `a record survives encoding, every part and the albums, lists and artists in it`() {
        val record = record()
        assertEquals(record, ArtistCompletedData.decode("UCa", ArtistCompletedData.encode(record)))
    }

    @Test
    fun `another artist, a cut text or another version is never read`() {
        val text = ArtistCompletedData.encode(record())
        assertNull(ArtistCompletedData.decode("UCother", text))
        assertNull(ArtistCompletedData.decode("UCa", text.dropLast(3)))
        assertNull(ArtistCompletedData.decode("UCa", "{\"v\":99,\"artistId\":\"UCa\"}"))
    }

    /** Owner 2026-12-09 («el Acerca de de algunos artistas sale vacío»): a «no bio» kept before the current search is not final. */
    @Test
    fun `the bio search a record was written with survives encoding, and an older record reads as the first one`() {
        val current = record().copy(bioChain = ArtistCompletedData.BIO_CHAIN)
        assertEquals(ArtistCompletedData.BIO_CHAIN, ArtistCompletedData.decode("UCa", ArtistCompletedData.encode(current))?.bioChain)
        assertEquals(0, ArtistCompletedData.decode("UCa", "{\"v\":1,\"artistId\":\"UCa\",\"bio\":{\"value\":null,\"at\":5}}")?.bioChain)
        assertTrue(ArtistCompletedData.BIO_CHAIN > 0)
    }

    /** Review fix (row 1043): Apple's page address is kept with its bio, for the English bio on a visit that reads Apple from here. */
    @Test
    fun `Apple's page address survives encoding, and an older copy reads it as not known`() {
        val apple = ArtistCompletedData.AppleBio("A", null, "https://music.apple.com/mx/artist/a/1")
        val current = record().copy(appleBio = ArtistCompletedData.Part(apple, at = 7L))
        assertEquals(apple, ArtistCompletedData.decode("UCa", ArtistCompletedData.encode(current))?.appleBio?.value)
        val old = ArtistCompletedData.decode("UCa", "{\"v\":1,\"artistId\":\"UCa\",\"appleBio\":{\"value\":{\"artistName\":\"A\",\"bio\":null},\"at\":5}}")
        assertNull(old?.appleBio?.value?.pageUrl)
    }

    @Test
    fun `a part is final for a day, then only shown until it is checked`() {
        val part = ArtistCompletedData.Part("x", at = 10_000L)
        assertTrue(part.fresh(10_000L + ArtistCompletedData.CHECK_EVERY_MS - 1))
        assertFalse(part.fresh(10_000L + ArtistCompletedData.CHECK_EVERY_MS))
        // A clock set back is no proof it was checked: it is checked again.
        assertFalse(part.fresh(9_000L))
    }

    @Test
    fun `a session answer replaces the kept part, but never an empty or missing answer`() {
        val kept = ArtistCompletedData.Part(listOf("a", "b"), 1L)
        val answer = ArtistCompletedData.Part(listOf("a", "c"), 2L)
        val empty = ArtistCompletedData.Part(emptyList<String>(), 3L)
        assertSame(answer, ArtistCompletedData.next(answer, kept) { it.isEmpty() })
        assertSame(kept, ArtistCompletedData.next(null, kept) { it.isEmpty() })
        assertSame(kept, ArtistCompletedData.next(empty, kept) { it.isEmpty() })
        assertSame(empty, ArtistCompletedData.next(empty, null) { it.isEmpty() })
    }

    @Test
    fun `the matches worth keeping are those of the items shown`() {
        assertEquals(setOf("MPREb_a", "UCb", "aura~ar~us~123"), record().shownIds())
        assertTrue(ArtistCompletedData(artistId = "UCa").isEmpty)
        assertNull(ArtistCompletedData.fileOf("bad/id"))
    }
}
