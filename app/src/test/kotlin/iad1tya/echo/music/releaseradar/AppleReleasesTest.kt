package iad1tya.echo.music.releaseradar

import iad1tya.echo.music.db.entities.UpcomingReleaseEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

/**
 * Owner 2026-12-03 («Novedades con Apple»). The fixtures are REAL iTunes answers fetched on 2026-12-03, trimmed: the artist search
 * «2 Chainz» (mx) and ONE `lookup` of seven artists' newest albums (mx, `entity=album&limit=25&sort=recent`, the releases since
 * 2026-09-20, the artist rows and three guest albums), where Slayyyter's and 2 Chainz's albums of 2026-12-04 and Post Malone's of
 * 2026-12-11 are pre-releases.
 */
class AppleReleasesTest {

    private fun fixture(name: String): String =
        requireNotNull(javaClass.getResource("/apple_music/$name")) { "missing fixture $name" }.readText()

    private val today = LocalDate.of(2026, 12, 3)
    private val windowStart = today.minusDays(ReleaseRadarRetention.MAX_AGE_DAYS)

    @Test
    fun `the artist id is the hit with exactly that name, not a look-alike`() {
        val body = fixture("itunes_search_artist_2chainz_mx.json")
        assertEquals("435300447", AppleReleases.pickArtistId(body, "2 Chainz"))
        assertEquals("1442194514", AppleReleases.pickArtistId(body, "2Chainz"))
        assertNull(AppleReleases.pickArtistId(body, "Chainz"))
        assertTrue(AppleReleases.isItunesAnswer(body))
        assertTrue("an empty search is an answer", AppleReleases.isItunesAnswer("""{"resultCount":0,"results":[]}"""))
        assertFalse(AppleReleases.isItunesAnswer("<html>403</html>"))
    }

    @Test
    fun `the lookup gives dated albums with the YouTube title and a large cover`() {
        val releases = AppleReleases.parseLookup(fixture("itunes_lookup_recent_albums_mx.json"))
        assertNotNull(releases)
        val single = releases!!.single { it.appleId == "6835905699" }
        assertEquals("A Week in Paris - A COLORS SHOW", single.title)
        assertEquals("A Week in Paris - A COLORS SHOW - Single", single.rawTitle)
        assertEquals(LocalDate.of(2026, 11, 25), single.date)
        assertEquals("435300447", single.artistId)
        assertTrue(single.artworkUrl!!.endsWith("/600x600bb.jpg"))
        assertNull(AppleReleases.parseLookup("<html>busy</html>"))
    }

    @Test
    fun `released and announced releases are split, the artists' own only`() {
        val releases = AppleReleases.parseLookup(fixture("itunes_lookup_recent_albums_mx.json"))!!
        val ids = setOf("159260351", "1126808565", "1424342162", "435300447", "6557918", "966309175", "331066376")
        val split = AppleReleases.split(releases, ids, today, windowStart)
        assertEquals(
            listOf("WOR\$T GIRL IN AMERICA / wor\$t man in america", "Playaz Only Live Once", "Stoney (10 Year Anniversary)"),
            split.upcoming.map { it.title },
        )
        assertTrue(split.upcoming.all { it.date.isAfter(today) })
        assertTrue("released inside the window", split.released.all { !it.date.isBefore(windowStart) && !it.date.isAfter(today) })
        assertTrue(split.released.any { it.title == "Es Navidad" })
        assertFalse("a 2012 album re-added to the store is not news", split.released.any { it.title == "Red" })
        // Guest albums (another artist's id) never count, whatever the window.
        val wide = AppleReleases.split(releases, ids, today, LocalDate.of(2000, 1, 1))
        assertFalse(wide.released.any { it.artist.startsWith("PARTYNEXTDOOR") || it.artist.startsWith("Kelmitt") })
    }

    private fun row(id: String, artist: String, title: String, day: LocalDate, presaved: Boolean = false) =
        UpcomingReleaseEntity(id, "", artist, title, AppleReleases.epochOf(day), presaved = presaved)

    @Test
    fun `an Apple card keeps the user's presave and gives way to another source's card of the same release`() {
        val release = AppleReleases.parseLookup(fixture("itunes_lookup_recent_albums_mx.json"))!!.single { it.appleId == "6826405056" }
        val previous = row("apple:6826405056", "2 Chainz", "Playaz Only Live Once", release.date, presaved = true)
        val card = AppleReleases.upcomingRow(release, "UCx", previous)
        assertEquals("apple:6826405056", card.id)
        assertTrue(card.presaved)
        assertEquals(release.date, AppleReleases.dayOf(card))
        assertNull(card.youtubeBrowseId)

        val spotify = row("4abc", "2 Chainz", "Playaz Only Live Once", release.date)
        val other = row("apple:1", "Post Malone", "Stoney (10 Year Anniversary)", LocalDate.of(2026, 12, 11))
        assertEquals(listOf(spotify, other), AppleReleases.visibleUpcoming(listOf(card, spotify, other), today))
    }

    @Test
    fun `a «No disponible aún» card stays while the radar still searches YouTube Music for it`() {
        val fresh = row("apple:2", "Marcos Witt", "Es Navidad", today.minusDays(ReleaseRadarRetention.LOOKUP_RETRY_DAYS))
        val stale = row("apple:3", "Marcos Witt", "Otro", today.minusDays(ReleaseRadarRetention.LOOKUP_RETRY_DAYS + 1))
        val spotifyPast = row("5", "X", "Y", today.minusDays(30))
        assertEquals(listOf(fresh, spotifyPast), AppleReleases.visibleUpcoming(listOf(fresh, stale, spotifyPast), today))
    }
}
