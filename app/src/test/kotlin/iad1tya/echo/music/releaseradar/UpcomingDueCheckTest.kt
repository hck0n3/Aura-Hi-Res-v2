package iad1tya.echo.music.releaseradar

import com.music.innertube.models.AlbumItem
import com.music.innertube.pages.ArtistSection
import iad1tya.echo.music.db.entities.ReleaseRadarItem
import iad1tya.echo.music.db.entities.UpcomingReleaseEntity
import java.io.File
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Row 1215 (owner 2026-12-14): «en Próximamente me aparece que no ha estrenado, y cuando me voy al artista ya estrenó, y allí me sigue
 * saliendo sin estrenar». A «No disponible aún» card is looked for on its artist's own YouTube Music page when Novedades opens, matched
 * by its title AND proven by the same songs as Apple's release; found, it is a radar row and leaves «Próximamente». The titles are real
 * Apple Music titles of 2026-12 (iTunes `lookup`, us, fetched 2026-12-14): Apple keeps «(feat. X)» in a single's name.
 * Review of row 1215 (fresh eyes): an edition, a subtitle or a part is another record; the eve counts; a racing «Ir al artista» wins.
 */
class UpcomingDueCheckTest {

    private val today = LocalDate.of(2026, 12, 12)
    private val now = 1_000_000_000_000L

    private fun card(
        id: String,
        title: String,
        day: LocalDate,
        artistId: String = "UCbBaYg2UToDaoOwo-R6xi4g",
        presaved: Boolean = false,
    ) = UpcomingReleaseEntity(id, artistId, "Anuel AA", title, AppleReleases.epochOf(day), presaved = presaved)

    private fun album(id: String, title: String, year: Int? = 2026, typeText: String? = null) =
        AlbumItem(browseId = id, playlistId = "OLAK$id", title = title, artists = null, year = year, thumbnail = "t", typeText = typeText)

    private fun radarRow(playId: String, day: LocalDate) = ReleaseRadarItem(
        id = "k$playId", artistId = "", title = "x", artist = "y", type = "Single",
        releaseDate = day.atStartOfDay(), source = "spotify", playId = playId,
    )

    @Test
    fun `an Apple card whose day came, or comes tomorrow, is looked for, newest first, once per interval unless asked`() {
        val out = card("apple:1", "Instagram (feat. Blessd & Wisin)", today)
        val older = card("apple:2", "Neblina (feat. Ovy On the Drums)", today.minusDays(3))
        val eve = card("apple:3", "Mañana", today.plusDays(1))
        val later = card("apple:6", "Pasado mañana", today.plusDays(2))
        val tooOld = card("apple:4", "Hace mucho", today.minusDays(ReleaseRadarRetention.LOOKUP_RETRY_DAYS + 1))
        val spotify = card("4abc", "Spotify", today)
        val local = card("apple:5", "Sin canal", today, artistId = "LAabcdefgh")
        // A Korean title folds to «artist|» in the radar's key: inserting it would be ignored against another such row.
        val hangul = card("apple:10", "봄날", today)
        val rows = listOf(older, eve, later, tooOld, spotify, local, hangul, out)
        assertEquals("Thursday evening in the Americas: tomorrow's card is asked too", listOf(eve, out, older),
            UpcomingDueCheck.due(rows, today, emptyMap(), now, force = false))
        assertEquals("anuelaa|", ReleaseRadarMatching.dedupeKey("Anuel AA", "봄날"))

        val justChecked = mapOf(out.id to now - 10 * 60 * 1000L, older.id to now - UpcomingDueCheck.RECHECK_MS, eve.id to now - 1L)
        assertEquals("checked 10 min ago waits; the interval passed asks", listOf(older),
            UpcomingDueCheck.due(rows, today, justChecked, now, force = false))
        assertEquals("a pull asks again at once", listOf(eve, out, older), UpcomingDueCheck.due(rows, today, justChecked, now, force = true))
        assertEquals("a clock set back does not hold a card", listOf(eve, out, older),
            UpcomingDueCheck.due(rows, today, mapOf(out.id to now + 60_000L), now, force = false))
    }

    @Test
    fun `the day comes by the user's own clock, west and east of UTC`() {
        val release = LocalDate.of(2026, 12, 12)
        val c = card("apple:9", "FLOREXER", release)
        // 23:30 on the 11th in Guatemala is already the 12th in UTC; it is the eve there, and Latin releases are out on Thursday evening
        // in the Americas: the card is looked for (it leaves only on the songs' proof, keeping Apple's date).
        val guatemala = ZonedDateTime.of(2026, 12, 11, 23, 30, 0, 0, ZoneId.of("America/Guatemala"))
        assertEquals(LocalDate.of(2026, 12, 12), guatemala.withZoneSameInstant(ZoneId.of("UTC")).toLocalDate())
        assertEquals(listOf(c), UpcomingDueCheck.due(listOf(c), guatemala.toLocalDate(), emptyMap(), now, false))
        assertTrue(UpcomingDueCheck.due(listOf(c), guatemala.plusHours(1).toLocalDate(), emptyMap(), now, false).isNotEmpty())
        assertTrue("two days ahead is not the eve", UpcomingDueCheck.due(listOf(c), guatemala.minusDays(1).toLocalDate(), emptyMap(), now, false).isEmpty())
        // 00:30 on the 12th in Tokyo is still the 11th in UTC: out there.
        val tokyo = ZonedDateTime.of(2026, 12, 12, 0, 30, 0, 0, ZoneId.of("Asia/Tokyo"))
        assertEquals(LocalDate.of(2026, 12, 11), tokyo.withZoneSameInstant(ZoneId.of("UTC")).toLocalDate())
        assertEquals(listOf(c), UpcomingDueCheck.due(listOf(c), tokyo.toLocalDate(), emptyMap(), now, false))
    }

    @Test
    fun `Apple's feat credit does not hide the single the artist page lists`() {
        val earlier = emptySet<String>()
        assertTrue(UpcomingDueCheck.sameRelease("Instagram (feat. Blessd & Wisin)", today, album("a", "Instagram"), earlier))
        assertTrue(UpcomingDueCheck.sameRelease("Instagram (feat. Blessd & Wisin)", today, album("a", "Instagram (feat. Blessd & Wisin)"), earlier))
        assertTrue("no year on the page", UpcomingDueCheck.sameRelease("Instagram", today, album("a", "Instagram", year = null), earlier))
        assertTrue(UpcomingDueCheck.sameRelease("Instagram", today, album("a", "Instagram (feat. Blessd & Wisin)"), earlier))
        assertTrue(UpcomingDueCheck.sameRelease("Instagram feat. Blessd", today, album("a", "Instagram"), earlier))
        assertTrue("a store suffix", UpcomingDueCheck.sameRelease("Instagram - Single", today, album("a", "Instagram"), earlier))
        assertTrue("an EP's suffix", UpcomingDueCheck.sameRelease("Neblina - EP", today, album("a", "Neblina"), earlier))
        assertTrue("an explicit mark", UpcomingDueCheck.sameRelease("Instagram [Explicit]", today, album("a", "Instagram"), earlier))
        assertTrue(UpcomingDueCheck.sameRelease("Instagram", today, album("a", "Instagram (Clean)"), earlier))
        // The radar's own matcher keeps the guest's name in the wanted title, which YouTube Music's «Instagram» does not contain.
        val radarWanted = "instagram (feat. blessd & wisin)".replace(Regex("\\b(?:feat|ft|featuring)\\b"), " ")
            .replace(Regex("[^a-z0-9]+"), " ").trim()
        assertFalse("instagram".contains(radarWanted))
    }

    @Test
    fun `another version, a live record, another year or an earlier single is not the release`() {
        val none = emptySet<String>()
        assertTrue(UpcomingDueCheck.sameRelease("Loco x Volver (Versión Salsa)", today, album("s", "Loco x Volver (Versión Salsa)"), none))
        assertFalse(UpcomingDueCheck.sameRelease("Loco x Volver (Versión Salsa)", today, album("o", "Loco x Volver"), none))
        assertFalse(UpcomingDueCheck.sameRelease("Instagram", today, album("r", "Instagram (Remix)"), none))
        assertFalse(UpcomingDueCheck.sameRelease("GRUPO FRONTERA", today, album("l", "GRUPO FRONTERA (LIVE)"), none))
        assertFalse(UpcomingDueCheck.sameRelease("Instagram", today, album("y", "Instagram", year = 2025), none))
        assertFalse(UpcomingDueCheck.sameRelease("Otro", today, album("x", "Instagram"), none))
        assertFalse("a title with no letters left never matches", UpcomingDueCheck.sameRelease("()", today, album("e", "()"), none))
        // Review of row 1215: the old matcher stripped every parenthetical, so all of these took a plain «X» from March.
        for (title in listOf(
            "Nadie Sabe (Deluxe Edition)", "Nadie Sabe (Deluxe Version)", "Nadie Sabe (Deluxe)", "Nadie Sabe [Deluxe Edition]",
            "Mañana Será Bonito (Bichota Season)", "Nadie Sabe (Pt. 2)", "Nadie Sabe, Pt. 2", "Nadie Sabe (Remastered)",
        )) {
            val plain = title.substringBefore(" (").substringBefore(" [").substringBefore(",")
            assertFalse("$title is not $plain", UpcomingDueCheck.sameRelease(title, today, album("old", plain), none))
            assertFalse("$plain is not $title", UpcomingDueCheck.sameRelease(plain, today, album("new", title), none))
        }
        assertFalse(UpcomingDueCheck.sameRelease("Nadie Sabe (Deluxe Edition)", today, album("d", "Nadie Sabe (Deluxe Version)"), none))
        assertFalse("the guest's credit apart, the edition still counts",
            UpcomingDueCheck.sameRelease("Instagram (feat. Blessd) [Deluxe]", today, album("i", "Instagram"), none))
        // A single «Real Hasta La Muerte II» the radar held weeks before the album's day is not the album.
        val albumCard = card("apple:7", "Real Hasta La Muerte II", today)
        val radar = listOf(radarRow("single", today.minusDays(20)), radarRow("dayBefore", today.minusDays(1)))
        val earlier = UpcomingDueCheck.earlierPlayIds(albumCard, radar)
        assertEquals("a store a day ahead still counts as the release", setOf("single"), earlier)
        assertFalse(UpcomingDueCheck.sameRelease(albumCard.title, today, album("single", "Real Hasta La Muerte II"), earlier))
        assertTrue(UpcomingDueCheck.sameRelease(albumCard.title, today, album("album", "Real Hasta La Muerte II"), earlier))
    }

    @Test
    fun `only the artist's own shelves count, never Aparece en`() {
        val c = card("apple:8", "Neblina (feat. Ovy On the Drums)", today)
        val guest = ArtistSection("Aparece en", listOf(album("g", "Neblina")), null)
        assertTrue(UpcomingDueCheck.candidatesOnArtistPage(c, listOf(guest), emptySet()).isEmpty())
        val singles = ArtistSection("Sencillos y EP", listOf(album("n", "Neblina"), album("o", "Otra")), null)
        val albums = ArtistSection("Álbumes", listOf(album("n", "Neblina"), album("dx", "Neblina (Deluxe)")), null)
        assertEquals(listOf("n"), UpcomingDueCheck.candidatesOnArtistPage(c, listOf(guest, singles, albums), emptySet()).map { it.id })
    }

    private fun lookup(name: String) =
        requireNotNull(javaClass.getResource("/apple_music/$name")) { "missing fixture $name" }.readText()

    private fun release(trackCount: Int, rawTitle: String = "X") = AppleReleases.Release(
        appleId = "1", artistId = "2", artist = "A", title = rawTitle, rawTitle = rawTitle, date = today, trackCount = trackCount,
        artworkUrl = null,
    )

    @Test
    fun `the title is not enough, the songs prove the release`() {
        // Instagram (feat. Blessd & Wisin) - Single: 1 song, 269533 ms (iTunes lookup, us, 2026-12-14).
        assertTrue(UpcomingDueCheck.sameSongs(1, listOf(269_533), 0, listOf(270)))
        assertTrue("YouTube Music a second or two apart", UpcomingDueCheck.sameSongs(1, listOf(269_533), 0, listOf(268)))
        assertFalse("another cut of the song", UpcomingDueCheck.sameSongs(1, listOf(269_533), 0, listOf(273)))
        assertFalse("the album with the single's name", UpcomingDueCheck.sameSongs(1, listOf(269_533), 0, listOf(270, 201, 188)))
        val standard = listOf(201_000, 188_400, 225_000)
        assertTrue("order apart", UpcomingDueCheck.sameSongs(3, standard, 0, listOf(225, 201, 188)))
        assertFalse("a deluxe edition has more songs", UpcomingDueCheck.sameSongs(3, standard, 0, listOf(225, 201, 188, 150, 160)))
        assertFalse("the standard edition for a deluxe",
            UpcomingDueCheck.sameSongs(5, standard + listOf(150_000, 160_000), 0, listOf(225, 201, 188)))
        assertFalse("a song without its length", UpcomingDueCheck.sameSongs(3, standard, 0, listOf(225, null, 188)))
        assertFalse(UpcomingDueCheck.sameSongs(3, listOf(201_000, 0, 225_000), 0, listOf(201, 0, 225)))
        assertFalse("nothing is no proof", UpcomingDueCheck.sameSongs(0, emptyList(), 0, emptyList()))
        assertFalse("no Apple song: not this proof", UpcomingDueCheck.sameSongs(3, emptyList(), 0, listOf(225, 201, 188)))
        // Each YouTube Music song is used once: two Apple songs of 200 s need two.
        assertFalse(UpcomingDueCheck.sameSongs(3, listOf(200_000, 200_400, 300_000), 0, listOf(200, 260, 300)))
    }

    @Test
    fun `only songs count, and a song iTunes left out does not hold the release`() {
        val singles = requireNotNull(AppleReleases.parseTracks(lookup("itunes_lookup_songs_two_singles_us.json")))
        assertEquals(listOf(269_533), singles.getValue("6840215161").songsMs)
        assertEquals(listOf(213_825), singles.getValue("6843133572").songsMs)
        // the eternal sunshine tour live: 24 = 23 songs + 1 music video; YouTube Music has the 23 songs.
        val tour = requireNotNull(AppleReleases.parseTracks(lookup("itunes_lookup_songs_6839353606_us.json"))).getValue("6839353606")
        assertEquals(23 to 1, tour.songsMs.size to tour.videos)
        val tourYt = tour.songsMs.map { (it + 500) / 1000 }.reversed()
        assertTrue(UpcomingDueCheck.sameSongs(24, tour.songsMs, tour.videos, tourYt))
        assertFalse("a 24th track", UpcomingDueCheck.sameSongs(24, tour.songsMs, tour.videos, tourYt + 200))
        // HABIBTI (FOMO): 24 = 15 songs + 9 music videos.
        val habibti = requireNotNull(AppleReleases.parseTracks(lookup("itunes_lookup_songs_6818209777_us.json"))).getValue("6818209777")
        assertEquals(15 to 9, habibti.songsMs.size to habibti.videos)
        assertTrue(UpcomingDueCheck.sameSongs(24, habibti.songsMs, habibti.videos, habibti.songsMs.map { it / 1000 }))
        // Pisteando Con La Regida, Vol. 4: 18 tracks, iTunes gives 17 songs (track 1 missing, us and mx).
        val body = lookup("itunes_lookup_songs_6841631966_us.json")
        val vol4 = requireNotNull(AppleReleases.parseTracks(body)).getValue("6841631966")
        assertEquals(18, requireNotNull(AppleReleases.parseLookup(body)).single().trackCount)
        assertEquals(17 to 0, vol4.songsMs.size to vol4.videos)
        val vol4Yt = vol4.songsMs.map { (it + 500) / 1000 }
        assertTrue("YouTube Music's 18, the missing one among them", UpcomingDueCheck.sameSongs(18, vol4.songsMs, 0, vol4Yt + 190))
        assertFalse("third review: YouTube Music must have the whole count", UpcomingDueCheck.sameSongs(18, vol4.songsMs, 0, vol4Yt))
        assertFalse("never more than Apple's count", UpcomingDueCheck.sameSongs(18, vol4.songsMs, 0, vol4Yt + 190 + 191))
        assertFalse("every Apple song must be there", UpcomingDueCheck.sameSongs(18, vol4.songsMs, 0, vol4Yt.drop(1) + 900))
        // Maluma - Hits Pa' Siempre (28) and Patient Zero - Single (3): no song at all.
        assertNull(requireNotNull(AppleReleases.parseTracks(lookup("itunes_lookup_songs_6810306053_us.json")))["6810306053"])
        val patient = lookup("itunes_lookup_songs_6821937445_us.json")
        assertNull(requireNotNull(AppleReleases.parseTracks(patient))["6821937445"])
        assertEquals("Patient Zero - Single" to 3, requireNotNull(AppleReleases.parseLookup(patient)).single().let { it.rawTitle to it.trackCount })
        assertNull(AppleReleases.parseTracks("not json"))
    }

    @Test
    fun `without Apple's songs the exact title, year, type and count prove it`() {
        val three = List(3) { 200 to false }
        val r = release(3, "Patient Zero - Single")
        assertTrue(UpcomingDueCheck.proves("Patient Zero", today, r, null, album("p", "Patient Zero"), three, "Single", null))
        assertFalse("the guest credit apart is not enough here",
            UpcomingDueCheck.proves("Patient Zero (feat. Y)", today, r, null, album("p", "Patient Zero"), three, "Single", null))
        assertFalse("no year on the page",
            UpcomingDueCheck.proves("Patient Zero", today, r, null, album("p", "Patient Zero", year = null), three, "Single", null))
        assertFalse("another count", UpcomingDueCheck.proves("Patient Zero", today, r, null, album("p", "Patient Zero"), three.drop(1), "Single", null))
        assertFalse("an album, not the single", UpcomingDueCheck.proves("Patient Zero", today, r, null, album("p", "Patient Zero"), three, "Album", null))
        val hits = release(28, "Maluma - Hits Pa' Siempre")
        assertTrue(UpcomingDueCheck.proves(
            "Maluma - Hits Pa' Siempre", today, hits, null, album("h", "Maluma - Hits Pa' Siempre"), List(28) { 200 to false }, "Album", null,
        ))
        assertFalse("Apple's count holds videos it did not list",
            UpcomingDueCheck.proves("Patient Zero", today, r, AppleReleases.Tracks(emptyList(), 1), album("p", "Patient Zero"), three, "Single", null))
    }

    @Test
    fun `a song greyed out on the page is no proof, the eve included`() {
        val r = release(1, "Instagram (feat. Blessd & Wisin) - Single")
        val apple = AppleReleases.Tracks(listOf(269_533), 0)
        val yt = album("i", "Instagram")
        assertTrue(UpcomingDueCheck.proves("Instagram (feat. Blessd & Wisin)", today, r, apple, yt, listOf(270 to false), "Single", null))
        assertFalse(UpcomingDueCheck.proves("Instagram (feat. Blessd & Wisin)", today, r, apple, yt, listOf(270 to true), "Single", null))
        assertFalse(UpcomingDueCheck.proves("Instagram (feat. Blessd & Wisin)", today, r, apple, yt, emptyList(), "Single", null))
        assertFalse(UpcomingDueCheck.proves("Instagram", today, release(1), null, yt, listOf(270 to true), "Single", null))
    }

    @Test
    fun `a pre-order's short list never lets the earlier single prove the album`() {
        // The eve of a 12-song album «X»: Apple lists only the title single already out (1 song); the artist page shows the earlier
        // single «X» the radar never held.
        val albumRelease = release(12, "X")
        val preOrder = AppleReleases.Tracks(listOf(213_825), 0)
        assertFalse(UpcomingDueCheck.sameSongs(12, listOf(213_825), 0, listOf(214)))
        assertFalse(UpcomingDueCheck.proves("X", today, albumRelease, preOrder, album("s", "X"), listOf(214 to false), "Single", 1))
        assertFalse("not even with twelve songs on the page: eleven of Apple's are unknown",
            UpcomingDueCheck.sameSongs(12, listOf(213_825), 0, List(12) { 214 }))
        // Eleven of twelve listed (one left out, as measured): the album page with all twelve proves it.
        val eleven = List(11) { 180_000 + it * 10_000 }
        val twelve = eleven.map { (it + 500) / 1000 } + 300
        val r12 = release(12, "X")
        assertTrue(UpcomingDueCheck.proves("X", today, r12, AppleReleases.Tracks(eleven, 0), album("a", "X"), twelve.map { it to false }, null, 12))
        assertFalse("the header says more songs than the page lists (unreleased rows dropped)",
            UpcomingDueCheck.proves("X", today, r12, AppleReleases.Tracks(eleven, 0), album("a", "X"), twelve.map { it to false }, null, 13))
        assertFalse("a Single page never proves an Apple album",
            UpcomingDueCheck.proves("X", today, r12, AppleReleases.Tracks(eleven, 0), album("a", "X"), twelve.map { it to false }, "Single", 12))
        assertTrue("an EP page proves an Apple EP",
            UpcomingDueCheck.proves("X", today, release(12, "X - EP"), AppleReleases.Tracks(eleven, 0), album("a", "X"), twelve.map { it to false }, "EP", 12))
    }

    @Test
    fun `only a failed request takes the short mark`() {
        val looked = setOf("apple:1", "apple:2", "apple:3", "apple:4")
        // 1: artist page failed. 2: Apple's lookup failed or cooled down. 3: Apple answered without it. 4: an album page failed.
        assertEquals(setOf("apple:1", "apple:2", "apple:4"),
            UpcomingDueCheck.unansweredCards(looked, setOf("apple:2", "apple:3", "apple:4"), listOf("apple:2"), listOf("apple:4")))
    }

    @Test
    fun `a pass does not put back a card a check turned into a radar row`() {
        val converted = card("apple:1", "Instagram", today)
        val albumCard = card("apple:2", "Real Hasta La Muerte II", today.plusDays(3))
        val rows = listOf(
            ReleaseRadarItem("anuelaa|instagram", "", "Instagram", "Anuel AA", "single", today.atStartOfDay(), source = "apple", playId = "p"),
            ReleaseRadarItem("anuelaa|realhastalamuerteii", "", "Real Hasta La Muerte II", "Anuel AA", "single",
                today.minusDays(20).atStartOfDay(), source = "spotify", playId = "s"),
        )
        assertEquals("an older single of the album's name keeps the album's card", listOf(albumCard),
            AppleReleases.withoutReleased(listOf(converted, albumCard), rows))
        assertEquals(listOf(converted, albumCard), AppleReleases.withoutReleased(listOf(converted, albumCard), emptyList()))
    }

    private fun keyRow(playId: String, day: LocalDate, source: String = "spotify", title: String = "Real Hasta La Muerte II") =
        ReleaseRadarItem(
            id = ReleaseRadarMatching.dedupeKey("Anuel AA", title), artistId = "", title = title, artist = "Anuel AA", type = "single",
            releaseDate = day.atStartOfDay(), source = source, playId = playId,
        )

    @Test
    fun `the owner's case - the pass lets the album take the key of the November single and never drops its card unproven`() {
        val single = keyRow("single", today.minusDays(25))
        val album = keyRow("album", today).copy(type = "album")
        assertFalse("the single does not stand for the album", ReleaseRadarRetention.sameHeldRelease(single, today))
        assertTrue("a store a day ahead is the same release", ReleaseRadarRetention.sameHeldRelease(keyRow("x", today.minusDays(1)), today))
        // Fifth review: a year-only fallback row (1 January) may be the November single or the album — it proves neither.
        val ytRow = keyRow("x", LocalDate.of(today.year, 1, 1), "yt")
        assertEquals(ReleaseRadarRetention.Held.UNKNOWN, ReleaseRadarRetention.heldRelease(ytRow, today))
        assertFalse("a year-only row is not reused as the release", ReleaseRadarRetention.sameHeldRelease(ytRow, today))
        assertFalse("nor is its album excluded as an older one", ReleaseRadarRetention.olderHeldRelease(ytRow, today))
        assertTrue(ReleaseRadarRetention.olderHeldRelease(single, today))
        assertTrue("it is upgradeYtRows', not an older release", ReleaseRadarRetention.newerOfHeldKeys(listOf(ytRow), listOf(album)).isEmpty())
        assertEquals("the album found by the search takes it", listOf("album"),
            ReleaseRadarRetention.upgradeYtRows(listOf(ytRow), listOf(album)).upserts.map { it.playId })
        assertEquals(listOf(album), ReleaseRadarRetention.newerOfHeldKeys(listOf(single), listOf(album)))
        assertTrue("the same album is not rewritten", ReleaseRadarRetention.newerOfHeldKeys(listOf(album), listOf(album.copy(fetchedAt = album.fetchedAt.plusDays(1)))).isEmpty())
        assertTrue("an album of the same days is not replaced", ReleaseRadarRetention.newerOfHeldKeys(listOf(keyRow("other", today)), listOf(album)).isEmpty())
        assertTrue(ReleaseRadarRetention.newerOfHeldKeys(emptyList(), listOf(album)).isEmpty())
        // The card of the album on its day: kept while only the single holds the key; dropped once the album's row is there.
        val card = card("apple:7", "Real Hasta La Muerte II", today)
        assertTrue(AppleReleases.awaitsItsRow(card, today, listOf(single)))
        assertTrue("the eve too", AppleReleases.awaitsItsRow(card("apple:8", "Real Hasta La Muerte II", today.plusDays(1)), today, listOf(single)))
        assertFalse(AppleReleases.awaitsItsRow(card, today, listOf(single, album)))
        assertFalse("an announced card far ahead is Apple's to keep or drop", AppleReleases.awaitsItsRow(card("apple:9", "Y", today.plusDays(5)), today, emptyList()))
        assertFalse("past the days it is searched", AppleReleases.awaitsItsRow(card("apple:10", "Y", today.minusDays(ReleaseRadarRetention.LOOKUP_RETRY_DAYS + 1)), today, emptyList()))
    }

    @Test
    fun `Guardar al estrenarse saves the release's own album, never the older single of that name`() {
        val card = card("apple:7", "Real Hasta La Muerte II", today, presaved = true)
        val single = keyRow("single", today.minusDays(25))
        assertNull(UpcomingDueCheck.presaveAlbumId(card, listOf(single)))
        assertEquals(setOf("single"), UpcomingDueCheck.olderAlbumIds(card, listOf(single)))
        assertEquals("album", UpcomingDueCheck.presaveAlbumId(card, listOf(single, keyRow("album", today))))
        assertEquals("a store a day ahead", "early", UpcomingDueCheck.presaveAlbumId(card, listOf(keyRow("early", today.minusDays(1)))))
        // Fifth review: a year-only row of its year may be the November single — never saved on that alone, nor excluded.
        val yt = keyRow("yt", LocalDate.of(today.year, 1, 1), "yt")
        assertNull("a year-only row proves nothing", UpcomingDueCheck.presaveAlbumId(card, listOf(yt)))
        assertTrue("nor is it an older release to exclude", UpcomingDueCheck.olderAlbumIds(card, listOf(single, yt)) == setOf("single"))
        assertEquals("only rows from before the card's day − 1 are older", emptySet<String>(),
            UpcomingDueCheck.olderAlbumIds(card, listOf(keyRow("early", today.minusDays(1)))))
        assertNull("another title's row", UpcomingDueCheck.presaveAlbumId(card, listOf(keyRow("o", today, title = "Otro"))))
    }

    // ── Fifth review of row 1215 ─────────────────────────────────────────────────────────────────────

    @Test
    fun `D1 - a year-only row is neither an earlier album nor the card's, and another album proven replaces it`() {
        val albumCard = card("apple:7", "Real Hasta La Muerte II", today)
        val ytAlbum = keyRow("ytAlbum", LocalDate.of(today.year, 1, 1), "yt")
        // The variant: the year-only row IS the album — it must not be ruled out as «earlier» (the card stayed 7 days).
        assertTrue(UpcomingDueCheck.earlierPlayIds(albumCard, listOf(ytAlbum)).isEmpty())
        assertTrue(UpcomingDueCheck.sameRelease(albumCard.title, today, album("ytAlbum", "Real Hasta La Muerte II"), emptySet()))
        // Tenth review: proven the same album — the exact-date row takes the year-only row's slot (a hidden one would show nowhere).
        assertEquals(UpcomingDueCheck.Slot.REPLACE, UpcomingDueCheck.slotFor(ytAlbum, "ytAlbum", emptySet()))
        // The case: it is the November single's album — the album the songs proved takes the key.
        assertEquals(UpcomingDueCheck.Slot.REPLACE, UpcomingDueCheck.slotFor(keyRow("ytSingle", LocalDate.of(today.year, 1, 1), "yt"), "album", emptySet()))
    }

    private fun pick(
        matches: List<AlbumItem>,
        type: String?,
        exclude: Set<String> = emptySet(),
        title: String = "Real Hasta La Muerte II",
        tracks: Int = 20,
    ) = ReleaseRadarRetention.pickYouTubeAlbum(matches, exclude, 2026, type, title, tracks)?.id

    @Test
    fun `D2 - the search picks among every match, never the older single, another year's or a Single for an album`() {
        val single = album("single", "Real Hasta La Muerte II", typeText = "Single")
        val theAlbum = album("album", "Real Hasta La Muerte II", typeText = "Álbum")
        val albumType = ReleaseRadarMatching.TYPE_ALBUM
        assertEquals("the title single first in the results does not hide the album", "album", pick(listOf(single, theAlbum), albumType))
        assertNull("the single the table no longer holds is still not the album", pick(listOf(single), albumType))
        assertEquals("the excluded older album is skipped inside the match, not after the first one", "album",
            pick(listOf(album("single", "Real Hasta La Muerte II"), theAlbum), null, exclude = setOf("single")))
        assertNull("another year's", pick(listOf(album("old", "X", year = 2024)), null, title = "X"))
        assertEquals("no year on the result", "n", pick(listOf(album("n", "X", year = null)), albumType, title = "X"))
        assertEquals("an album before an EP", "a",
            pick(listOf(album("ep", "X", typeText = "EP"), album("a", "X", typeText = "Álbum")), albumType, title = "X"))
        // Sixth review: the type only breaks a tie between results of the release's own title (a Single last, never ruled out).
        assertEquals("type unknown: among its own title, a Single last", "album", pick(listOf(single, theAlbum), null))
        assertEquals("type unknown: a Single when it is all there is", "single", pick(listOf(single), null))
        assertEquals("a single release takes the Single", "single", pick(listOf(theAlbum, single), ReleaseRadarMatching.TYPE_SINGLE))
        assertNull(pick(emptyList(), null))
        // iTunes and Apple give no type: seven songs or more is an album (a single is 1–3, an EP 4–6).
        assertEquals(albumType, ReleaseRadarRetention.searchType(ReleaseRadarMatching.TYPE_UNKNOWN, 20))
        assertEquals(ReleaseRadarMatching.TYPE_UNKNOWN, ReleaseRadarRetention.searchType(ReleaseRadarMatching.TYPE_UNKNOWN, 3))
        assertEquals(ReleaseRadarMatching.TYPE_SINGLE, ReleaseRadarRetention.searchType(ReleaseRadarMatching.TYPE_SINGLE, 1))
    }

    @Test
    fun `D3 - Apple's feat credit is the same release as Spotify's row, never a second row of that album`() {
        val instagram = card("apple:1", "Instagram (feat. Blessd & Wisin)", today)
        val spotify = keyRow("P", today, title = "Instagram")
        assertEquals("anuelaa|instagram", UpcomingDueCheck.creditlessKey("Anuel AA", "Instagram (feat. Blessd & Wisin)"))
        assertEquals(listOf("anuelaa|instagramsingle", "anuelaa|instagram"), AppleReleases.releaseKeys("Anuel AA", "Instagram - Single"))
        assertTrue("no key for a title that folds to nothing", AppleReleases.releaseKeys("Anuel AA", "봄날").isEmpty())
        assertTrue("released: the card goes", AppleReleases.withoutReleased(listOf(instagram), listOf(spotify)).isEmpty())
        assertFalse("it does not wait 7 days for its own row", AppleReleases.awaitsItsRow(instagram, today, listOf(spotify)))
        assertTrue(AppleReleases.visibleUpcoming(listOf(instagram), today, AppleReleases.releasedDays(listOf(spotify))).isEmpty())
        assertEquals("an older single of the name keeps it", listOf(instagram),
            AppleReleases.withoutReleased(listOf(instagram), listOf(keyRow("old", today.minusDays(20), title = "Instagram"))))
        assertEquals("presaved: saved from Spotify's row", "P", UpcomingDueCheck.presaveAlbumId(instagram.copy(presaved = true), listOf(spotify)))
        assertEquals("an edition is still another record", listOf(card("apple:2", "Instagram (Deluxe)", today)),
            AppleReleases.withoutReleased(listOf(card("apple:2", "Instagram (Deluxe)", today)), listOf(spotify)))
        // The check never writes a second row of an album the table already lists under another key: the card simply goes.
        assertEquals(UpcomingDueCheck.Slot.HELD, UpcomingDueCheck.slotFor(null, "P", emptySet(), listedElsewhere = true))
        assertEquals(UpcomingDueCheck.Slot.HELD, UpcomingDueCheck.slotFor(keyRow("single", today.minusDays(20)), "P", setOf("single"), true))
        assertEquals(UpcomingDueCheck.Slot.SAME, UpcomingDueCheck.slotFor(keyRow("P", today), "P", emptySet(), true))
        // «Estrenos» lists an album once even if two rows play it (rows written before this rule).
        val twice = listOf(keyRow("P", today, title = "Instagram (feat. Blessd & Wisin)"), spotify, keyRow("", today, title = "a"), keyRow("", today, title = "b"))
        assertEquals(listOf(twice[0], twice[2], twice[3]), ReleaseRadarRetention.onePerAlbum(twice))
    }

    @Test
    fun `M4 - the album replaces a single this same pass wrote, read from the table inside the transaction`() {
        // An artist followed today: the pass's first step writes the November single; the start-of-pass snapshot does not have it.
        val single = keyRow("single", today.minusDays(25))
        val album = keyRow("album", today).copy(type = "album", source = AppleReleases.SOURCE_APPLE)
        assertTrue("the old snapshot (empty) let insert-IGNORE keep the single", ReleaseRadarRetention.newerOfHeldKeys(emptyList(), listOf(album)).isEmpty())
        assertEquals("the table as it is now", listOf(album), ReleaseRadarRetention.newerOfHeldKeys(listOf(single), listOf(album)))
    }

    // ── Sixth review of row 1215 ─────────────────────────────────────────────────────────────────────

    @Test
    fun `R6 D1 - the release's own title first, a title that only contains it never for an album or an unknown type`() {
        // A Spotify card «Amor» marked to save (type unknown): «Amor de Verano» of the same year only contains it.
        val amorDeVerano = album("verano", "Amor de Verano", typeText = "Álbum")
        val amor = album("amor", "Amor", typeText = "Single")
        assertEquals("amor", pick(listOf(amorDeVerano, amor), null, title = "Amor", tracks = 0))
        assertNull("nothing of its own title: nothing", pick(listOf(amorDeVerano), null, title = "Amor", tracks = 0))
        // An album not on YouTube Music yet does not take its «Pt. 1» or its remixes.
        val partOne = album("p1", "X Pt. 1", typeText = "EP")
        val remixes = album("rmx", "X (Remixes)", typeText = "EP")
        assertNull(pick(listOf(partOne, remixes), ReleaseRadarMatching.TYPE_ALBUM, title = "X"))
        assertEquals("x", pick(listOf(partOne, album("x", "X", typeText = "Álbum")), ReleaseRadarMatching.TYPE_ALBUM, title = "X"))
        // A guest credit apart, the title is its own (Spotify «Instagram», YouTube Music «Instagram (feat. …)»); a single never takes a
        // title that only contains its own when its own is there.
        val featured = album("f", "Instagram (feat. Blessd & Wisin)", typeText = "Single")
        assertEquals("f", pick(listOf(featured), ReleaseRadarMatching.TYPE_SINGLE, title = "Instagram", tracks = 1))
        assertEquals("own", pick(listOf(remixes, album("own", "X", typeText = "Single")), ReleaseRadarMatching.TYPE_SINGLE, title = "X", tracks = 1))
        // Seventh review (D2): nor when its own is not there — a single or an EP never takes a different record whose title contains it.
        assertNull(pick(listOf(remixes), ReleaseRadarMatching.TYPE_SINGLE, title = "X", tracks = 1))
        assertNull(pick(listOf(album("v", "Amor de Verano", typeText = "EP")), ReleaseRadarMatching.TYPE_EP, title = "Amor", tracks = 5))
        // Apple's title with the credit is the YouTube Music title without it.
        assertTrue(ReleaseRadarRetention.exactTitle("Instagram (feat. Blessd & Wisin)", "Instagram"))
        assertTrue(ReleaseRadarRetention.exactTitle("Beyoncé", "Beyonce"))
        assertFalse(ReleaseRadarRetention.exactTitle("Amor", "Amor de Verano"))
        assertFalse(ReleaseRadarRetention.exactTitle("X", "X (Remixes)"))
    }

    @Test
    fun `R6 M4 M8 - a short album may be a YouTube Single, an unknown type rules nothing out`() {
        val single = album("s", "X", typeText = "Single")
        assertEquals("a two-song Spotify album YouTube Music files as a single", "s", pick(listOf(single), ReleaseRadarMatching.TYPE_ALBUM, title = "X", tracks = 2))
        assertNull("four songs or more: never a Single", pick(listOf(single), ReleaseRadarMatching.TYPE_ALBUM, title = "X", tracks = 4))
        assertNull("an unknown count: never a Single", pick(listOf(single), ReleaseRadarMatching.TYPE_ALBUM, title = "X", tracks = 0))
        assertEquals("another exact one wins", "a",
            pick(listOf(single, album("a", "X", typeText = "Álbum")), ReleaseRadarMatching.TYPE_ALBUM, title = "X", tracks = 2))
        assertEquals("type unknown: the pick itself rules no type out", "s", pick(listOf(single), null, title = "X", tracks = 0))
        // Seventh review (D3): but a marked card of unknown type saves only a result that cannot be older than its day — a result gives
        // only its year, so the same-title single of earlier that year never spends the mark ([ReleaseRadarRetention.notOlderThan]).
        assertTrue(ReleaseRadarRetention.notOlderThan(listOf(single), LocalDate.of(2026, 3, 6)).isEmpty())
        assertEquals(listOf(single), ReleaseRadarRetention.notOlderThan(listOf(single), LocalDate.of(2026, 1, 1)))
        assertTrue("no year proves nothing", ReleaseRadarRetention.notOlderThan(listOf(album("n", "X", year = null)), LocalDate.of(2026, 1, 1)).isEmpty())
    }

    @Test
    fun `R6 D2 - the presave mark passes only from a card Apple no longer gives, to the same release on the same day`() {
        val album = card("apple:1", "X", today.plusDays(7), presaved = true)
        val single = card("apple:2", "X - Single", today)
        assertFalse("a week apart: not the same release", AppleReleases.sameCardRelease(album, single))
        assertTrue("Apple still gives the marked album: it passes nothing on",
            AppleReleases.goneMarkedCards(listOf(album, single), setOf(album.id, single.id), setOf(album.artistId)).isEmpty())
        val newId = card("apple:3", "X", today.plusDays(7))
        val gone = AppleReleases.goneMarkedCards(listOf(album), setOf(newId.id), setOf(album.artistId))
        assertEquals(listOf(album), gone)
        assertTrue("the new id of the same day inherits it", gone.any { AppleReleases.sameCardRelease(it, newId) })
        assertTrue("an artist Apple did not answer for passes nothing on",
            AppleReleases.goneMarkedCards(listOf(album), emptySet(), emptySet()).isEmpty())
        assertTrue("the other edition of the same day is the same release",
            AppleReleases.sameCardRelease(album, card("apple:4", "X [Clean]", today.plusDays(7))))
    }

    @Test
    fun `R6 D3 - a single with a guest credit never takes the album of its title, one way only`() {
        val albumCard = card("apple:7", "X", today)
        val featSingle = keyRow("featSingle", today, title = "X (feat. Y)")
        assertEquals("the album card stays for its own proof", listOf(albumCard), AppleReleases.withoutReleased(listOf(albumCard), listOf(featSingle)))
        assertTrue(AppleReleases.awaitsItsRow(albumCard, today, listOf(featSingle)))
        assertNull("never saved as the album", UpcomingDueCheck.presaveAlbumId(albumCard.copy(presaved = true), listOf(featSingle)))
        assertEquals(listOf(albumCard), AppleReleases.visibleUpcoming(listOf(albumCard), today, AppleReleases.releasedDays(listOf(featSingle))))
        // Apple's single with the credit is Spotify's single without it — but not Spotify's ALBUM of that name.
        val instagram = card("apple:1", "Instagram (feat. Blessd & Wisin)", today)
        assertTrue(AppleReleases.withoutReleased(listOf(instagram), listOf(keyRow("P", today, title = "Instagram"))).isEmpty())
        val albumRow = keyRow("A", today, title = "Instagram").copy(type = ReleaseRadarMatching.TYPE_ALBUM)
        assertEquals(listOf(instagram), AppleReleases.withoutReleased(listOf(instagram), listOf(albumRow)))
        assertNull(UpcomingDueCheck.presaveAlbumId(instagram.copy(presaved = true), listOf(albumRow)))
        assertNull(AppleReleases.creditFreeKey("Anuel AA", "X"))
        assertEquals("anuelaa|instagram", AppleReleases.creditFreeKey("Anuel AA", "Instagram (feat. Blessd & Wisin)"))
    }

    @Test
    fun `R6 M5 - a year-only row replaced by another album is news, and only the same album keeps seen`() {
        val yt = keyRow("ytSingle", LocalDate.of(today.year, 1, 1), "yt").copy(seen = true)
        val album = keyRow("album", today).copy(type = "album")
        val up = ReleaseRadarRetention.upgradeYtRows(listOf(yt), listOf(album))
        assertEquals(setOf(album.id), up.changedIds)
        assertFalse("another album is not seen", up.upserts.single().seen)
        val same = ReleaseRadarRetention.upgradeYtRows(listOf(yt), listOf(album.copy(playId = "ytSingle")))
        assertTrue(same.changedIds.isEmpty())
        assertTrue("the same album keeps seen", same.upserts.single().seen)
    }

    @Test
    fun `R6 M6 M7 - a held card is remembered, and Apple's feat card goes beside Spotify's card of the same days`() {
        val held = mapOf("apple:1" to "MPREb_a", "apple:2" to "MPREb_b")
        assertEquals(held, AppleReleases.readHeldCards(AppleReleases.writeHeldCards(held)))
        assertTrue(AppleReleases.readHeldCards(setOf("broken", "\tx", "y\t")).isEmpty())
        val spotify = card("4abc", "Instagram", today.plusDays(3))
        val apple = card("apple:1", "Instagram (feat. Blessd & Wisin)", today.plusDays(3))
        assertEquals(listOf(spotify), AppleReleases.visibleUpcoming(listOf(spotify, apple), today))
        val later = card("apple:2", "Instagram (feat. Blessd & Wisin)", today.plusDays(10))
        assertEquals("another day is another release", listOf(spotify, later), AppleReleases.visibleUpcoming(listOf(spotify, later), today))
        // Non-Latin titles (no radar key): the check cannot look them up, so the pass does not keep them for it.
        assertFalse(AppleReleases.awaitsItsRow(card("apple:10", "봄날", today), today, emptyList()))
    }

    // ── Seventh review of row 1215 ───────────────────────────────────────────────────────────────────

    @Test
    fun `R7 D1 R8 R9 - the year-only rows of an artist iTunes settled are hidden, never deleted, and stay hidden until pruned`() {
        val jan1 = LocalDate.of(today.year, 1, 1)
        val answeredYt = keyRow("ytA", jan1, "yt", title = "Old Single").copy(artistId = "UCa", seen = true)
        val byName = keyRow("ytB", jan1, "yt", title = "Other").copy(id = "anuelaa|other")
        val replaced = keyRow("ytC", jan1, "yt", title = "Replaced").copy(artistId = "UCa")
        val heldAlbum = keyRow("ytH", jan1, "yt", title = "Held").copy(artistId = "UCa")
        val notAnswered = keyRow("ytD", jan1, "yt", title = "Kept").copy(artistId = "UCz", artist = "Someone Else", id = "someoneelse|kept")
        val spotify = keyRow("S", today, title = "Real").copy(artistId = "UCa")
        val known = listOf(answeredYt, byName, replaced, heldAlbum, notAnswered, spotify)
        val stale = ReleaseRadarRetention.staleYtRows(known, setOf("UCa"), setOf("anuel aa"), setOf(replaced.id), today)
        assertEquals(listOf(answeredYt.id, byName.id, heldAlbum.id), stale)
        // Tenth review: the held cards' albums are read inside the transaction, where the rows are hidden.
        assertEquals("never the album of a held «Próximamente» card", listOf(answeredYt.id),
            ReleaseRadarRetention.hiddenYtRows(listOf(answeredYt, heldAlbum), setOf("ytH")).map { it.id })
        assertTrue("nobody settled: nothing", ReleaseRadarRetention.staleYtRows(known, emptySet(), emptySet(), emptySet(), today).isEmpty())
        // Ninth review: an already expired row is drawn nowhere — nothing to change, its first fetchedAt stays (row 674).
        val expired = answeredYt.copy(fetchedAt = today.minusDays(ReleaseRadarRetention.MAX_AGE_DAYS + 1).atStartOfDay())
        assertTrue(ReleaseRadarRetention.staleYtRows(listOf(expired), setOf("UCa"), emptySet(), emptySet(), today).isEmpty())
        // Hidden, not deleted: the row stays (seen kept) and no screen draws it; a row a check replaced meanwhile is left alone.
        val proven = spotify.copy(id = answeredYt.id, source = AppleReleases.SOURCE_APPLE)
        val hidden = ReleaseRadarRetention.hiddenYtRows(listOf(answeredYt, byName, proven), emptySet())
        assertEquals(listOf(answeredYt.id, byName.id), hidden.map { it.id })
        assertTrue(hidden.first().seen)
        assertTrue(hidden.all { ReleaseRadarRetention.isHiddenYt(it) })
        assertTrue(ReleaseRadarRetention.visible(hidden, emptySet(), emptySet(), today).isEmpty())
        // Tenth review (row 675): a card hidden while the user looks at it stays until the next visit; real expiry is unchanged.
        assertEquals(listOf(hidden.first()), ReleaseRadarRetention.visible(hidden, emptySet(), setOf("ytA"), today))
        assertTrue(ReleaseRadarRetention.visible(listOf(expired), emptySet(), setOf("ytA"), today).isEmpty())
        assertTrue("already hidden: nothing to write",
            ReleaseRadarRetention.staleYtRows(hidden, setOf("UCa"), setOf("anuel aa"), emptySet(), today).isEmpty())
        // The fallback gives it again: a release the table knows (insert-IGNORE keeps the hidden row, it is not new, not re-inserted).
        assertTrue(ReleaseRadarRetention.withoutDuplicateAlbums(hidden, listOf(byName.copy(id = "anuelaa|otherspelling"))).isEmpty())
        // A row a source replaces does not take the hidden placeholder date.
        val up = ReleaseRadarRetention.upgradeYtRows(hidden, listOf(spotify.copy(id = byName.id, playId = "ytB")))
        assertFalse(up.upserts.single().fetchedAt == ReleaseRadarRetention.YT_HIDDEN_AT)
        // Tenth review: a «Próximamente» check that proves the album of a hidden (or visible) year-only row takes its slot, visible, its
        // «seen» kept (no second notice); another source's row of that album is still SAME.
        val ytRow = hidden.first()
        assertEquals(UpcomingDueCheck.Slot.REPLACE, UpcomingDueCheck.slotFor(ytRow, "ytA", emptySet()))
        val provenRow = spotify.copy(id = ytRow.id, playId = "ytA", source = AppleReleases.SOURCE_APPLE)
        val taken = ReleaseRadarRetention.keepingYtState(listOf(ytRow), listOf(provenRow)).single()
        assertTrue(taken.seen)
        assertFalse(ReleaseRadarRetention.isHiddenYt(taken))
        assertEquals(listOf(taken), ReleaseRadarRetention.visible(listOf(taken), emptySet(), emptySet(), today))
        assertEquals("not a year-only row: as given", provenRow, ReleaseRadarRetention.keepingYtState(listOf(spotify), listOf(provenRow)).single())
    }

    @Test
    fun `R8 M5 R9 D2 - only feat is a guest credit, and keys keep every letter`() {
        // Ninth review (D2): «(con Mariachi)» / «(with Orchestra)» name a version — never the original (the search has no songs' proof).
        assertEquals("x con mariachi", UpcomingDueCheck.creditlessTitleKey("X (con Mariachi)"))
        assertNull(pick(listOf(album("v", "X (with Orchestra)", typeText = "Single")), ReleaseRadarMatching.TYPE_SINGLE, title = "X", tracks = 1))
        val versionCard = card("apple:8", "X (con Mariachi)", today)
        assertEquals(listOf(versionCard), AppleReleases.withoutReleased(listOf(versionCard), listOf(keyRow("s", today, title = "X"))))
        assertEquals("x", UpcomingDueCheck.creditlessTitleKey("X (feat. Y)"))
        // «LOVE 사랑» and «LOVE 이별» are two releases: one never hides the other's card or skips its search.
        val love = card("apple:9", "LOVE 사랑", today)
        assertEquals(listOf(love), AppleReleases.withoutReleased(listOf(love), listOf(keyRow("b", today, title = "LOVE 이별"))))
        assertTrue(AppleReleases.withoutReleased(listOf(love), listOf(keyRow("c", today, title = "Love 사랑"))).isEmpty())
        assertNull(AppleReleases.releasedOn("Anuel AA", "LOVE 사랑", AppleReleases.releasedDays(listOf(keyRow("b", today, title = "LOVE 이별")))))
        assertEquals("Latin titles keep the radar key", ReleaseRadarMatching.dedupeKey("Bad Bunny", "Debí Tirar"), AppleReleases.letterKey("Bad Bunny", "Debí Tirar"))
        assertEquals(listOf(card("apple:10", "LOVE 이별", today.plusDays(3))),
            AppleReleases.visibleUpcoming(listOf(card("apple:10", "LOVE 이별", today.plusDays(3)), card("4abc", "LOVE 사랑", today.plusDays(3))), today)
                .filter { AppleReleases.isAppleUpcoming(it) })
        // A hidden row does not stand for a release either.
        val hiddenRow = keyRow("h", LocalDate.of(today.year, 1, 1), "yt", title = "X").copy(fetchedAt = ReleaseRadarRetention.YT_HIDDEN_AT)
        assertTrue(AppleReleases.releasedDays(listOf(hiddenRow)).isEmpty())
    }

    @Test
    fun `R7 D2 M4 - the search lets Apple's credited title reach its own YouTube title, and nothing that only contains it`() {
        val anuel = listOf(com.music.innertube.models.Artist("Anuel AA", null))
        fun yt(id: String, title: String, type: String) =
            AlbumItem(browseId = id, playlistId = "OLAK$id", title = title, artists = anuel, year = 2026, thumbnail = "t", typeText = type)
        val own = yt("own", "Instagram", "Single")
        val longer = yt("long", "Instagram Live Sessions", "EP")
        val matches = ReleaseRadarRetention.strictMatches(listOf(longer, own), "Instagram (feat. Blessd & Wisin)", "Anuel AA")
        assertEquals("the credit-free branch is reached through the search's own filter", listOf(own), matches)
        assertEquals("own", ReleaseRadarRetention.pickYouTubeAlbum(matches, emptySet(), 2026, ReleaseRadarMatching.TYPE_SINGLE, "Instagram (feat. Blessd & Wisin)", 1)?.id)
        // Spotify's «Instagram» still finds YouTube Music's credited title (forward «contains»), and a longer title is never picked.
        val forward = ReleaseRadarRetention.strictMatches(listOf(longer, yt("f", "Instagram (feat. Blessd & Wisin)", "Single")), "Instagram", "Anuel AA")
        assertEquals(listOf("long", "f"), forward.map { it.id })
        assertEquals("f", ReleaseRadarRetention.pickYouTubeAlbum(forward, emptySet(), 2026, ReleaseRadarMatching.TYPE_SINGLE, "Instagram", 1)?.id)
        assertNull(ReleaseRadarRetention.pickYouTubeAlbum(listOf(longer), emptySet(), 2026, ReleaseRadarMatching.TYPE_SINGLE, "Instagram", 1))
        assertTrue("another artist never", ReleaseRadarRetention.strictMatches(listOf(own), "Instagram", "Bad Bunny").isEmpty())
    }

    @Test
    fun `R7 M5 M7 - the mark passes one way only, and titles keep every letter`() {
        val day = today.plusDays(7)
        val album = card("apple:1", "X", day, presaved = true)
        assertFalse("the marked album never passes to the single with a guest", AppleReleases.sameCardRelease(album, card("apple:2", "X (feat. Y)", day)))
        assertTrue("the credited title passes to the same title without it",
            AppleReleases.sameCardRelease(card("apple:3", "Instagram (feat. Blessd & Wisin)", day, presaved = true), card("apple:4", "Instagram", day)))
        assertTrue("an explicit mark apart, both ways", AppleReleases.sameCardRelease(card("apple:5", "X [Clean]", day), album))
        assertFalse("another artist", AppleReleases.sameCardRelease(album, UpcomingReleaseEntity("apple:6", "UCo", "Bad Bunny", "X", AppleReleases.epochOf(day))))
        assertFalse(ReleaseRadarRetention.exactTitle("LOVE 사랑", "LOVE 이별"))
        assertTrue(ReleaseRadarRetention.exactTitle("LOVE 사랑", "Love 사랑"))
        assertTrue(ReleaseRadarRetention.exactTitle("Beyoncé feat. Jay-Z", "Beyonce"))
        assertNull(pick(listOf(album("b", "LOVE 이별")), null, title = "LOVE 사랑", tracks = 0))
    }

    @Test
    fun `a failure that repeats is retried soon only a few times`() {
        assertTrue((1..UpcomingDueCheck.MAX_SHORT_RETRIES).all { UpcomingDueCheck.retriesSoon(it) })
        assertFalse(UpcomingDueCheck.retriesSoon(UpcomingDueCheck.MAX_SHORT_RETRIES + 1))
        assertFalse(UpcomingDueCheck.retriesSoon(0))
    }

    @Test
    fun `an album named like an earlier single takes the single's row, another album of the same days does not`() {
        val albumCard = card("apple:7", "Real Hasta La Muerte II", today)
        val single = radarRow("single", today.minusDays(20))
        val earlier = UpcomingDueCheck.earlierPlayIds(albumCard, listOf(single))
        assertEquals(UpcomingDueCheck.Slot.REPLACE, UpcomingDueCheck.slotFor(single, "album", earlier))
        assertEquals(UpcomingDueCheck.Slot.FREE, UpcomingDueCheck.slotFor(null, "album", earlier))
        assertEquals(UpcomingDueCheck.Slot.SAME, UpcomingDueCheck.slotFor(radarRow("album", today), "album", earlier))
        assertEquals(UpcomingDueCheck.Slot.TAKEN, UpcomingDueCheck.slotFor(radarRow("other", today.minusDays(1)), "album", earlier))
    }

    @Test
    fun `a card nobody answered for is asked again in a few minutes`() {
        val c = card("apple:1", "Instagram", today)
        val mark = mapOf(c.id to UpcomingDueCheck.shortMark(now))
        assertTrue(UpcomingDueCheck.due(listOf(c), today, mark, now + 60_000L, force = false).isEmpty())
        assertEquals(listOf(c), UpcomingDueCheck.due(listOf(c), today, mark, now + UpcomingDueCheck.NO_ANSWER_RECHECK_MS, force = false))
    }

    @Test
    fun `a Spotify card takes the date its album has in the pass's discographies`() {
        val spotifyCard = card("4abc", "Nadie Sabe", today.plusDays(7))
        val same = card("5def", "Otro", today.plusDays(3))
        val apple = card("apple:1", "Nadie Sabe", today.plusDays(7))
        val dates = mapOf("4abc" to today, "5def" to today.plusDays(3), "apple:1" to today)
        val fixed = AppleReleases.correctedSpotifyCards(listOf(spotifyCard, same, apple), dates)
        assertEquals("only the moved Spotify card, by its album id; Apple's keep Apple's date", listOf("4abc"), fixed.map { it.id })
        assertEquals(today, AppleReleases.dayOf(fixed.single()))
        assertTrue("out now, it leaves «Próximamente» at once", AppleReleases.visibleUpcoming(fixed, today).isEmpty())
        assertTrue(AppleReleases.correctedSpotifyCards(listOf(spotifyCard), emptyMap()).isEmpty())
    }

    @Test
    fun `a card still to come west of UTC is not pruned the evening before`() {
        val release = LocalDate.of(2026, 12, 12)
        val c = card("4abc", "Spotify", release)
        val evening = ZonedDateTime.of(2026, 12, 11, 20, 0, 0, 0, ZoneId.of("America/Bogota"))
        assertTrue("the instant was already past the card's UTC epoch", evening.toInstant().toEpochMilli() > c.releaseEpochMs)
        assertFalse(c.releaseEpochMs < AppleReleases.pruneBefore(evening.toLocalDate()))
        assertTrue("the day after it, it goes", c.releaseEpochMs < AppleReleases.pruneBefore(release.plusDays(1)))
        assertFalse("on its day it stays for the presave step", c.releaseEpochMs < AppleReleases.pruneBefore(release))
    }

    // ── Wiring, read from the source ─────────────────────────────────────────────────────────────────

    private val root: File = generateSequence(File("").absoluteFile) { it.parentFile }
        .firstOrNull { File(it, "settings.gradle.kts").isFile } ?: error("repo root not found")

    private fun kt(path: String) =
        File(root, "app/src/main/kotlin/com/music/echo/$path").also { assertTrue("$path moved", it.isFile) }.readText()

    /** The text between two anchors; a missing anchor fails here instead of quietly widening the slice to the whole file. */
    private fun String.between(start: String, end: String): String {
        assertTrue("anchor missing: $start", contains(start))
        val rest = substringAfter(start)
        assertTrue("anchor missing after $start: $end", rest.contains(end))
        return rest.substringBefore(end)
    }

    @Test
    fun `Novedades looks the cards up on entry, after a pass and on return from the artist`() {
        val vm = kt("viewmodels/NovedadesViewModel.kt")
        val entry = vm.between("fun onScreenEntered()", "fun refreshByUser()")
        assertTrue(entry.contains("if (!refreshRunsRadar) viewModelScope.launch { ReleaseRadarWorker.checkDueUpcoming(context) }"))
        val radar = vm.between("private fun refreshRadar(automatic: Boolean)", "fun refresh()")
        assertTrue(radar.indexOf("ReleaseRadarWorker.runInForeground(context, automatic)") <
            radar.indexOf("ReleaseRadarWorker.checkDueUpcoming(context, force = !automatic)"))
        assertTrue(vm.contains("fun onUpcomingArtistOpened(item: UpcomingReleaseEntity) = ReleaseRadarWorker.forgetDueCheck(context, item.id)"))
        val screen = kt("ui/newui/AuraNovedadesScreen.kt")
        assertEquals(2, Regex("""viewModel\.onUpcomingArtistOpened\(item\); navController\.navigate\(route\)""").findAll(screen).count())
        // Row 1216: Spotify's card takes the date Spotify gives now.
        assertTrue(vm.contains("if (!date.isAfter(today) && prev == null) return@mapNotNull null"))
        // Review of row 1216: and on every radar pass, from the discographies the pass downloads anyway (no request of its own).
        val worker = kt("releaseradar/ReleaseRadarWorker.kt")
        assertTrue(worker.contains("val corrected = AppleReleases.correctedSpotifyCards(database.upcomingReleases().first(), spotifyDates)"))
        assertTrue(worker.contains(".onEach { album -> if (album.id.isNotBlank()) parseExactDate(album.releaseDate)?.let { spotifyDates[album.id] = it } }"))
        assertTrue(worker.contains("spotifyDates = gathered.spotifyDates"))
    }

    @Test
    fun `the check is bounded, quiet and leaves the pass lock alone`() {
        val worker = kt("releaseradar/ReleaseRadarWorker.kt")
        val check = worker.between("internal suspend fun checkDue(force: Boolean)", "private suspend fun savePresaved(")
        assertTrue(check.contains("UpcomingDueCheck.due(cards, today, checkedAt, nowMs, force)"))
        assertTrue(check.contains(".entries.take(UpcomingDueCheck.MAX_ARTISTS)"))
        assertTrue(check.contains("YouTube.artist(channelId)"))
        assertFalse("no notification about the screen the user is looking at", check.contains("postNotification("))
        assertTrue("counts only in the shared log (rule 4)",
            check.contains("\"RADAR_DUE checked=%d candidates=%d found=%d\", checked.size, candidates.size, rows.size"))
        // The proof: Apple's songs (the lookup the check makes) against the YouTube Music album's.
        assertTrue(check.contains("\"entity\" to \"song\""))
        assertTrue(check.contains("AppleReleases.parseTracks(body)?.let { tracks.putAll(it) }"))
        // Second review: greyed-out songs count against the proof.
        assertTrue(check.contains("page.songs.map { it.duration to it.unavailable }, page.typeText, page.declaredSongCount,"))
        // Third review: the slot is decided on the table inside the transaction, and a card goes only if its row is there after.
        val tx = check.between("database.withTransaction {", "prefs.edit().putBoolean(HAD_RELEASES_KEY, true)")
        assertTrue(tx.indexOf("val before = releasesByIds(proven.map { it.second.id }).associateBy { it.id }") in 0 until tx.indexOf("upsertReleases(replaced)"))
        assertTrue("a radar row of the key holding another album of the same days keeps the card",
            tx.contains("(it.third != UpcomingDueCheck.Slot.TAKEN && after[it.second.id]?.playId == it.second.playId)"))
        // Fifth review (D3): an album the table lists under another key is never a second row; its card goes as out.
        assertTrue(tx.indexOf("val listed = releasesByPlayIds(proven.map { it.second.playId }.distinct())") in 0 until tx.indexOf("insertNewReleasesIgnore(inserted)"))
        assertTrue(tx.contains("val elsewhere = listed[row.playId].orEmpty().any { it != row.id } || !claimed.add(row.playId)"))
        assertTrue(tx.contains("it.third == UpcomingDueCheck.Slot.HELD ||"))
        // Fifth review (rule 7): a card the radar already lists is not looked for again every 30 min.
        assertTrue(check.contains("AppleReleases.withoutReleased(UpcomingDueCheck.due(cards, today, checkedAt, nowMs, force), radar)"))
        assertTrue(tx.indexOf("val after = releasesByIds(") < tx.indexOf("deleteUpcomingByIds(done)"))
        assertTrue("an Apple answer without the id is a normal mark", check.contains("if (body == null || answered == null) {\n                        appleUnanswered += batch"))
        assertTrue(check.contains("albumUnanswered += card.id"))
        val write = check.between("database.withTransaction {", "prefs.edit().putBoolean(HAD_RELEASES_KEY, true)")
        assertTrue("an older album of the key gives way, only that row",
            write.contains("val replaced = slots.filter { it.third == UpcomingDueCheck.Slot.REPLACE }.map { it.second }"))
        assertTrue(write.contains("if (replaced.isNotEmpty()) upsertReleases(replaced)"))
        assertFalse("no other row's seen changes (row 674)", write.contains("markAllReleasesSeen") || write.contains("seen = "))
        assertTrue("«Ir al artista» during the check wins", check.contains("dueForgottenAt.filterValues { it > startGeneration }.keys"))
        assertTrue("and the forget marks do not pile up", check.contains("dueForgottenAt.clear()"))
        assertTrue("nobody answered: a short mark, not every entry",
            check.contains("AppleReleases.readAnsweredAt(marked), short, UpcomingDueCheck.shortMark(nowMs), keep,"))
        assertTrue(worker.contains("internal fun passRunning(): Boolean = PASS_LOCK.isLocked"))
        val entry = worker.between("suspend fun checkDueUpcoming(context: Context, force: Boolean = false): Int {", "fun forgetDueCheck(")
        // Review of row 1215: a request met by a running check or pass is left pending, a pull's force kept, and run by whoever ends.
        assertTrue(entry.indexOf("duePendingForce = duePendingForce || force") in 0 until entry.indexOf("if (passRunning()) return 0"))
        // Second review: one drain at a time; a caller waits for the running one (bounded), so a pull's spinner outlives its check.
        assertTrue(entry.contains("dueDrain?.takeIf { it.isActive } ?: context.applicationScope.async { drainDueChecks(context) }.also { dueDrain = it }"))
        assertTrue(entry.contains("return kotlinx.coroutines.withTimeoutOrNull(DUE_AWAIT_MS) { drain.await() } ?: 0"))
        assertTrue("a drain ends only with no request left",
            entry.contains("if (!duePending || passRunning() || !iad1tya.echo.music.utils.NetworkState.online.value) {\n                        dueDrain = null"))
        // Registry 998: «a pass is running» must keep meaning a pass. The due check's code, the waiter for a cancelled pass included,
        // never takes the pass lock; up to the waiter it does not even name it.
        assertTrue(entry.contains("internal fun runPendingDueCheck(context: Context, after: kotlinx.coroutines.Job? = null) {"))
        assertFalse("the check never touches the pass lock",
            entry.between("", "internal fun runPendingDueCheck(context: Context, after: kotlinx.coroutines.Job? = null) {").contains("PASS_LOCK"))
        val dueCode = worker.between("suspend fun checkDueUpcoming(context: Context, force: Boolean = false): Int {", "private class PassCaller(")
        assertFalse("nothing of the due check takes the pass lock",
            Regex("""PASS_LOCK\.(withLock|lock|tryLock)""").containsMatchIn(dueCode))
        val run = worker.between("suspend fun run(automatic: Boolean = false): Boolean = PASS_LOCK.withLock {", "private suspend fun runLocked()")
        assertTrue("after the pass let go of its lock", run.indexOf("}.also {") < run.indexOf("runPendingDueCheck(context)"))
        // Second review: a pass cancelled half-way (WorkManager, battery saver) hands the pending check to the app's scope.
        val pass = worker.between("private suspend fun runLocked()", "private suspend fun gatherSpotify(")
        assertTrue(pass.contains("runPendingDueCheck(context, after = coroutineContext[PassCaller]?.job)\n            throw e\n        } catch (e: Exception) {\n            Timber.tag(TAG).e(e, \"Release radar run failed\")"))
        assertTrue(worker.contains("private suspend fun runLocked(): Boolean = withContext(Dispatchers.IO + PassCaller(kotlinx.coroutines.currentCoroutineContext()[kotlinx.coroutines.Job])) {"))
        // Third review: a pass's Apple step does not put back a card a check converted meanwhile.
        assertTrue(pass.contains("val stillUpcoming = AppleReleases.withoutReleased(apple.upcoming, out)"))
        assertFalse(pass.contains("if (apple.upcoming.isNotEmpty()) upsertUpcomingReleases(apple.upcoming)"))
        val pending = worker.between("internal fun runPendingDueCheck(context: Context, after: kotlinx.coroutines.Job? = null) {", "private class PassCaller(")
        // Fourth review: the request is read after the wait, so one made while the cancelled pass still held its lock is served.
        assertTrue(pending.contains("app.applicationScope.launch {\n                after.join()\n                if (synchronized(DUE_STATE) { duePending }) startDrain(app)"))
        assertTrue(pending.indexOf("after.join()") < pending.lastIndexOf("duePending"))
        // Fourth review (rule 7): repeated failures take the short mark only a few times in a row.
        assertTrue(check.contains("UpcomingDueCheck.retriesSoon(dueShortStreak.merge(id, 1, Int::plus) ?: 1)"))
        assertTrue(check.contains("val marked = AppleReleases.writeAnsweredAt(current, (checked + unanswered) - forgotten - short, nowMs, keep)"))
        // Fourth review: «Guardar al estrenarse» read inside the transaction, not before the network.
        assertTrue(tx.contains("val fresh = upcomingByIds(proven.map { it.first.id }).associateBy { it.id }"))
        assertTrue(tx.indexOf("val fresh = upcomingByIds(") < tx.indexOf("deleteUpcomingByIds(done)"))
        // Fourth review: the pass — an older single of the album's name neither blocks the album nor drops its card unproven.
        // Fifth review (M4): decided on the table inside each transaction — the Apple one sees the rows this pass just wrote.
        val mainTx = pass.between("database.withTransaction {", "if (migratedNow)")
        assertTrue(mainTx.contains("newerOfKey = ReleaseRadarRetention.newerOfHeldKeys(releasesByIds(items.map { it.id }.distinct()), items)"))
        assertTrue(mainTx.indexOf("newerOfKey = ReleaseRadarRetention.newerOfHeldKeys(") < mainTx.indexOf("if (newerOfKey.isNotEmpty()) upsertReleases(newerOfKey)"))
        assertFalse(pass.contains("ReleaseRadarRetention.newerOfHeldKeys(known.values"))
        val appleTx = pass.between("val appleNewIds = HashSet<String>()", "if (apple.rows.isNotEmpty()) prefs.edit()")
        assertTrue(appleTx.indexOf("val heldNow = releasesByIds(apple.rows.map { it.id }.distinct())") in 0 until
            appleTx.indexOf("val appleNewerOfKey = ReleaseRadarRetention.newerOfHeldKeys(heldNow, apple.rows)"))
        assertTrue(appleTx.indexOf("if (appleNewerOfKey.isNotEmpty()) upsertReleases(appleNewerOfKey)") < appleTx.indexOf("insertNewReleasesIgnore(apple.rows)"))
        assertTrue(appleTx.contains("val out = releasesByIds(apple.upcoming.flatMap { AppleReleases.releaseKeys(it.artistName, it.title) }.distinct())"))
        // Fifth review (M5): an album that took the single's row is news.
        assertTrue(pass.contains("(it.id !in existingIds || it.id in replacedIds) && it.playId !in heldAlbums"))
        assertTrue(pass.contains("val appleNewCount = apple.rows.count { it.id in appleNewIds && it.playId !in heldAlbums"))
        val apple = worker.between("private suspend fun gatherApple(", "private suspend fun fetchFollowedSpotifyArtists(")
        assertTrue(apple.contains("if (heldRow != null && ReleaseRadarRetention.sameHeldRelease(heldRow, release.date)) return@async null"))
        assertFalse(apple.contains("if (key in held) return@async null"))
        // Fifth review (D1/D2): only an OLDER release's album is excluded, inside the pick among every match.
        assertTrue(apple.contains("val olderId = heldRow?.takeIf { ReleaseRadarRetention.olderHeldRelease(it, release.date) }?.playId"))
        assertTrue(apple.contains("matches, setOfNotNull(olderId), release.date.year,"))
        assertTrue(apple.contains("!(row.id in stillListed && row.id !in heldOut && AppleReleases.awaitsItsRow(row, today, releasedRows))"))
        // Sixth review (D2): the mark passes only from a marked card Apple no longer gives, to the same release on the same day.
        assertTrue(apple.contains("val goneMarked = AppleReleases.goneMarkedCards(existing, splitIds, answeredArtists)"))
        assertTrue(apple.contains("val carried = !card.presaved && goneMarked.any { AppleReleases.sameCardRelease(it, card) }"))
        assertFalse(apple.contains("presavedKeys"))
        // Sixth review (M6, rule 7): a card a check found listed under another key is not written back while that album is there.
        assertTrue(apple.contains(".filterNot { it.id in heldOut }"))
        assertTrue(apple.contains(".filterValues { it in releasedPlayIds }"))
        assertTrue(tx.contains("heldCards = slots.filter { it.third == UpcomingDueCheck.Slot.HELD }.associate { (card, row, _) -> card.id to row.playId }"))
        assertTrue(check.contains("val held = AppleReleases.readHeldCards(prefs.getStringSet(DUE_HELD_KEY, null).orEmpty()) + heldCards"))
        // Sixth review (D3): only a NEWER release of the pass stands for the artist.
        assertTrue(apple.contains("if (passNewest != null && passNewest.isAfter(release.date)) return@async null"))
        // Sixth review (M5): one replaced by another album is news. Seventh review (D1): the year-only rows of an artist iTunes settled.
        // Eighth review: HIDDEN, never deleted (row 674: the kept row stops a release from coming back as new), re-read inside the main
        // transaction after the upgrade's own writes; never a held card's album. Ninth review: a tombstone only — no way back.
        assertFalse(pass.contains("dropYtIds"))
        assertFalse(pass.contains("deleteReleasesByIds(staleYtIds)"))
        assertTrue(pass.contains("itunesSettled = itunes.settledArtistIds to itunes.settledNames"))
        assertTrue(pass.contains("known.values, itunesSettled.first, itunesSettled.second, upgrade.upserts.mapTo(HashSet()) { it.id } + items.map { it.id }, today,"))
        // Tenth review: the held cards' albums are read inside the main transaction, under the marks' lock.
        assertTrue(mainTx.contains("val heldCardAlbums = if (staleYtIds.isEmpty()) emptySet() else synchronized(DUE_MARKS_LOCK) {\n                        AppleReleases.readHeldCards(prefs.getStringSet(DUE_HELD_KEY, null).orEmpty()).values.toSet()"))
        assertTrue(mainTx.indexOf("val heldCardAlbums = ") in 0 until mainTx.indexOf("ReleaseRadarRetention.hiddenYtRows(releasesByIds(staleYtIds), heldCardAlbums)"))
        assertTrue(mainTx.indexOf("if (upgrade.upserts.isNotEmpty()) upsertReleases(upgrade.upserts)\n                    // Eighth review: hidden, not deleted") in 0 until
            mainTx.indexOf("val toInsert = ReleaseRadarRetention.withoutDuplicateAlbums(known.values, items)"))
        assertTrue(mainTx.contains("val hidden = if (staleYtIds.isEmpty()) emptyList() else ReleaseRadarRetention.hiddenYtRows(releasesByIds(staleYtIds), heldCardAlbums)\n                    if (hidden.isNotEmpty()) upsertReleases(hidden)"))
        // Tenth review (D): a proven row that takes a year-only row's slot keeps its «seen» and never its hidden date.
        assertTrue(write.contains("val replaced = slots.filter { it.third == UpcomingDueCheck.Slot.REPLACE }.map { it.second }\n                    .let { ReleaseRadarRetention.keepingYtState(before.values, it) }"))
        assertFalse(worker.contains("fallbackOnly"))
        assertFalse(worker.contains("revivedYtRows"))
        // Ninth review (M3): a hidden row lists nothing — a check never turns a card HELD because of it, nor keeps a HELD mark for it.
        assertTrue(tx.contains("val listed = releasesByPlayIds(proven.map { it.second.playId }.distinct()).filterNot(ReleaseRadarRetention::isHiddenYt)\n                    .groupBy({ it.playId }, { it.id })"))
        assertTrue(apple.contains("val releasedPlayIds = releasedRows.filterNot(ReleaseRadarRetention::isHiddenYt).mapNotNullTo(HashSet()) { it.playId.takeIf(String::isNotBlank) }"))
        assertTrue(worker.contains("?: run {\n                                if (hits.isNotEmpty()) noneInWindow += artist\n                                return@withPermit null to collab\n                            }"))
        assertTrue(worker.contains("settledArtistIds = (rows.map { it.artistId } + noneInWindow.map { it.id }).filterTo(HashSet()) { it.isNotBlank() },"))
        // Seventh review (M8, rule 7): a held card's release, or one the pass holds under another key the same days, is not searched.
        assertTrue(apple.indexOf("if (AppleReleases.UPCOMING_ID_PREFIX + release.appleId in heldBefore) return@async null") in 0 until
            apple.indexOf("runCatching { matchSpotifyToYoutubeAlbum(release.title, artist.name)"))
        assertTrue(apple.contains("if (AppleReleases.releasedOn(artist.name, release.title, passDays)?.let { !it.isBefore(release.date.minusDays(1)) } == true) {\n                        return@async null"))
        assertTrue(apple.contains("val passDays = AppleReleases.releasedDays(items)"))
        // Seventh review (M6): the HELD mark is written inside the check's transaction, and re-read inside the pass's Apple transaction.
        assertTrue(tx.indexOf("val held = AppleReleases.readHeldCards(prefs.getStringSet(DUE_HELD_KEY, null).orEmpty()) + heldCards") in
            tx.indexOf("heldCards = slots.filter {") until tx.indexOf("if (rows.isEmpty()) {"))
        assertTrue(appleTx.indexOf("val toWrite = stillUpcoming.filterNot { it.id in heldByCheck }\n                    if (toWrite.isNotEmpty()) upsertUpcomingReleases(toWrite)") >
            appleTx.indexOf("AppleReleases.readHeldCards(prefs.getStringSet(DUE_HELD_KEY, null).orEmpty()).keys"))
        assertFalse(appleTx.contains("upsertUpcomingReleases(stillUpcoming)"))
        // Seventh review (M4): the strict filter lets the release's own title through when a guest credit is all that differs.
        assertTrue(worker.contains("return ReleaseRadarRetention.strictMatches(result.items.filterIsInstance<AlbumItem>(), albumName, artistName)"))
        assertTrue(pass.contains("val replacedIds = newerOfKey.mapTo(HashSet()) { it.id } + upgrade.changedIds"))
        assertTrue(pass.contains("appleNewIds += appleUpgrade.changedIds"))
        assertTrue(apple.contains("dropUpcomingIds = (drop + unfollowed).distinct()"))
        // Fifth review (D3): no second row of an album the table lists; a released card is not written back; a replaced id carries the presave.
        assertTrue(apple.contains("val foundRows = foundAll.filter { row -> listedAlbums[row.playId].orEmpty().all { it == row.id } }"))
        assertTrue(apple.contains("val cards = AppleReleases.withoutReleased(listedCards, releasedRows)"))
        assertTrue(apple.contains("rows = foundRows,"))
        assertTrue(apple.contains("cards.any { it.presaved && it.id != marked.id && AppleReleases.sameCardRelease(marked, it) }"))
        // Owner 2026-12-21: the collaborations path (guestCandidate) follows the same three rules, hence one more of each.
        assertEquals("every stored-row reuse checks it is the same release", 3,
            Regex("""ReleaseRadarRetention\.sameHeldRelease\(stored, (hit\.)?date\)""").findAll(worker).count())
        assertEquals("each excludes only an older release's album", 3,
            Regex("""val older = stored\?\.takeIf \{ ReleaseRadarRetention\.olderHeldRelease\(it, (hit\.)?date\) \}""").findAll(worker).count())
        assertEquals("all five searches pick among every match", 5, Regex("""ReleaseRadarRetention\.pickYouTubeAlbum\(""").findAll(worker).count())
        assertFalse("nothing discards after the first match any more", worker.contains("?.takeUnless { it.id == older"))
        assertTrue(worker.between("private suspend fun matchSpotifyToYoutubeAlbum(", "private fun normalizeForMatch(").contains("): List<AlbumItem>? {"))
        val presave = worker.between("private suspend fun savePresaved(", "private suspend fun saveAlbumToLibrary(")
        assertTrue(presave.contains("val card = current[snapshot.id]?.takeIf { it.presaved } ?: continue"))
        assertTrue(presave.contains("val albumId = UpcomingDueCheck.presaveAlbumId(card, rows)"))
        // Fifth review (M6): an Apple card on its last day is searched too, chosen like the radar's own searches.
        assertTrue(presave.contains("?: if (AppleReleases.isAppleUpcoming(card) && !last) {"))
        // Sixth review (M8): its type unknown, only its own title and no type rule. Seventh review (D3): and only a result that cannot
        // be older than the card's day; a card of unknown type not of 1 January is not searched at all (it waits for its radar row).
        assertTrue(presave.contains("val kind = appleCardTypes[card.id]?.takeIf { it.first != ReleaseRadarMatching.TYPE_UNKNOWN }"))
        assertTrue(presave.contains("} else if (kind == null && day.dayOfYear > 1) {\n                    null\n                } else {"))
        assertTrue(presave.contains("if (kind == null) ReleaseRadarRetention.notOlderThan(it, day) else it,\n                            older, AppleReleases.dayOf(card).year, kind?.first, card.title, kind?.second ?: 0,"))
        assertFalse(presave.contains("?: ReleaseRadarMatching.TYPE_ALBUM"))
        // Fifth review (D3): Novedades lists an album once and hides a card by the title without a guest credit.
        assertTrue(kt("releaseradar/ReleaseRadarFeed.kt")
            .contains("ReleaseRadarRetention.onePerAlbum(ReleaseRadarRetention.visible(rows, retired.toSet(), shown, LocalDate.now()))"))
        assertTrue(kt("viewmodels/NovedadesViewModel.kt")
            .contains("AppleReleases.visibleUpcoming(upcoming, LocalDate.now(), AppleReleases.releasedDays(radar))"))
        assertFalse("no key → playId map that picks the older single", presave.contains("albumByKey"))
        val forget = worker.between("fun forgetDueCheck(context: Context, cardId: String) {", "\n        }\n")
        assertTrue(forget.contains("synchronized(DUE_MARKS_LOCK)"))
        assertTrue(forget.contains("dueForgottenAt[cardId] = dueForgetGeneration.incrementAndGet()"))
    }
}
