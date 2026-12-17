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
    fun `row 1239 review - the Aparece en answers are kept a week, a «none» too, each with the time it was first answered`() {
        val day = ArtistCompletedData.CHECK_EVERY_MS
        val kept = mapOf(
            "mx|appears|old" to ArtistCompletedData.GuestAnswer(album, at = 0L),
            "mx|appears|none" to ArtistCompletedData.GuestAnswer(null, at = 5 * day),
        )
        val now = 8 * day
        val session = mapOf("mx|appears|none" to null, "mx|appears|new" to album)
        val next = ArtistCompletedData.keptGuestAnswers(kept, session, now)
        assertEquals("past a week: dropped", setOf("mx|appears|none", "mx|appears|new"), next.keys)
        assertEquals("answered the same again: its time stays", 5 * day, next.getValue("mx|appears|none").at)
        assertEquals(now, next.getValue("mx|appears|new").at)
        val record = ArtistCompletedData(artistId = "UCa", guestAnswers = next)
        assertFalse("answers alone are worth writing", record.isEmpty)
        val read = ArtistCompletedData.decode("UCa", ArtistCompletedData.encode(record))
        assertEquals(next, read?.guestAnswers)
        assertEquals(next.keys, read?.freshGuestAnswers(now)?.keys)
        assertTrue(read?.freshGuestAnswers(5 * day + ArtistCompletedData.GUEST_ANSWER_MS)?.keys == setOf("mx|appears|new"))
        // A copy kept before them reads none.
        assertTrue(ArtistCompletedData.decode("UCa", "{\"v\":3,\"artistId\":\"UCa\"}")?.guestAnswers?.isEmpty() == true)
    }

    @Test
    fun `row 1239 second review D2 - the Aparece en records are kept with the answers, for a Ver todo with no pass behind it`() {
        val albums = listOf(
            iad1tya.echo.music.utils.AppleMusicArtistPage.Album("111", "Colaboración", "Otro Artista", guestYear = 2019),
            iad1tya.echo.music.utils.AppleMusicArtistPage.Album("222", "Navidad", null),
        )
        val records = ArtistCompletedData.GuestRecords("mx", albums.map(ArtistCompletedData.GuestRecord::of))
        val record = ArtistCompletedData(artistId = "UCa", guestRecords = records)
        assertFalse("records alone are worth writing", record.isEmpty)
        val read = ArtistCompletedData.decode("UCa", ArtistCompletedData.encode(record))
        assertEquals(records, read?.guestRecords)
        assertEquals(albums, read?.guestRecords?.records?.map { it.toAlbum() })
        // A copy kept before them reads none.
        assertNull(ArtistCompletedData.decode("UCa", "{\"v\":3,\"artistId\":\"UCa\"}")?.guestRecords)
    }

    @Test
    fun `row 1239 third review - what Ver todo found for the kept records comes back from the answers, in order, once`() {
        val albums = (1..5).map { iad1tya.echo.music.utils.AppleMusicArtistPage.Album("g$it", "Colaboración $it", "Artista $it") }
        val records = ArtistCompletedData.GuestRecords("mx", albums.map(ArtistCompletedData.GuestRecord::of))
        fun found(id: String) = AlbumItem(browseId = id, playlistId = "OLAK_$id", title = id, artists = null, thumbnail = "")
        val memo = ArtistExtraSources.MatchMemo()
        // Found while scrolled (g4 and g1, the same album as g2), «not on YouTube Music» (g3), never answered (g5); another store's
        // answer for the same id is not these records'.
        memo.put(ArtistExtraSources.appearsMemoKey("mx", "g4"), found("MPREb_4"))
        memo.put(ArtistExtraSources.appearsMemoKey("mx", "g1"), found("MPREb_1"))
        memo.put(ArtistExtraSources.appearsMemoKey("mx", "g2"), found("MPREb_1"))
        memo.put(ArtistExtraSources.appearsMemoKey("mx", "g3"), null)
        memo.put(ArtistExtraSources.appearsMemoKey("us", "g5"), found("MPREb_5"))
        assertEquals(listOf("MPREb_1", "MPREb_4"), records.foundIn(memo).map { it.id })
        // After a restart: the answers kept on the phone restored into a fresh memo give the same finds.
        val restored = ArtistExtraSources.MatchMemo()
        restored.restoreAnswers(memo.answersFor(albums.map { ArtistExtraSources.appearsMemoKey("mx", it.appleId) }))
        assertEquals(listOf("MPREb_1", "MPREb_4"), records.foundIn(restored).map { it.id })
        assertTrue(records.foundIn(ArtistExtraSources.MatchMemo()).isEmpty())
    }

    @Test
    fun `the matches worth keeping are those of the items shown`() {
        assertEquals(setOf("MPREb_a", "UCb", "aura~ar~us~123"), record().shownIds())
        assertTrue(ArtistCompletedData(artistId = "UCa").isEmpty)
        assertNull(ArtistCompletedData.fileOf("bad/id"))
    }

    @Test
    fun `row 1286 - the whole Spotify discography read by Ver todo is kept, «no such artist» too, and an older copy reads none`() {
        val releases = listOf(SpotifyArtistInfo.Release("s1", "Solo", "2020-05-01", 2020, "https://a", "SINGLE"))
        val part = ArtistCompletedData.Part(ArtistCompletedData.StoreDiscography("sp", releases), at = 9L)
        val record = ArtistCompletedData(artistId = "UCa", spotifyDiscography = part)
        assertFalse("the discography alone is worth writing", record.isEmpty)
        assertEquals(part, ArtistCompletedData.decode("UCa", ArtistCompletedData.encode(record))?.spotifyDiscography)
        val none = record.copy(spotifyDiscography = ArtistCompletedData.Part(ArtistCompletedData.StoreDiscography(null, emptyList()), at = 9L))
        assertEquals(none, ArtistCompletedData.decode("UCa", ArtistCompletedData.encode(none)))
        assertNull(ArtistCompletedData.decode("UCa", "{\"v\":3,\"artistId\":\"UCa\"}")?.spotifyDiscography)
    }

    @Test
    fun `row 1288 - the releases Ver todo built are kept a week with their tile, a «none» too, and an older copy reads none`() {
        val answers = mapOf(
            "ar~mx~1" to ArtistCompletedData.GuestAnswer(built, at = 5L),
            "sr~-~x" to ArtistCompletedData.GuestAnswer(null, at = 6L),
        )
        val record = ArtistCompletedData(artistId = "UCa", builtAnswers = answers)
        assertFalse("the answers alone are worth writing", record.isEmpty)
        assertEquals(answers, ArtistCompletedData.decode("UCa", ArtistCompletedData.encode(record))?.builtAnswers)
        assertTrue(ArtistCompletedData.decode("UCa", "{\"v\":3,\"artistId\":\"UCa\"}")?.builtAnswers?.isEmpty() == true)
    }

    @Test
    fun `row 1332 - the Apple page chosen among the namesakes is kept, alone too, and an older copy has none`() {
        val choice = ArtistCompletedData.ApplePageChoice("6557918", "https://music.apple.com/us/artist/marcos-witt/1823732922")
        val record = ArtistCompletedData(artistId = "UCa", applePage = choice)
        assertFalse("the choice alone is worth writing", record.isEmpty)
        assertEquals(choice, ArtistCompletedData.decode("UCa", ArtistCompletedData.encode(record))?.applePage)
        assertNull(ArtistCompletedData.decode("UCa", "{\"v\":3,\"artistId\":\"UCa\"}")?.applePage)
    }
}
