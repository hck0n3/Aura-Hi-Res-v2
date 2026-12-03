package iad1tya.echo.music.ui.newui

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Owner (2026-10-04): "cuando miro el último lanzamiento tiene una canción que nada que ver con el último
 * lanzamiento real del artista" — the artist had just released a new album.
 */
class ArtistLatestReleaseTest {

    private fun album(title: String, year: Int?, pos: Int, date: String? = null) =
        ArtistLatestRelease.Candidate(title, year, shelfRank = 4, shelfPosition = pos, guestShelf = false, releaseDate = date)

    private fun single(title: String, year: Int?, pos: Int, date: String? = null) =
        ArtistLatestRelease.Candidate(title, year, shelfRank = 7, shelfPosition = pos, guestShelf = false, releaseDate = date)

    private fun guest(title: String, year: Int?, pos: Int) =
        ArtistLatestRelease.Candidate(title, year, shelfRank = 10, shelfPosition = pos, guestShelf = true)

    @Test
    fun sameYearTieIsNotBrokenAlphabetically() {
        // Old rule: max(year) then max(title) → "Zafiro" (a single) beat the brand-new album "Amanecer".
        val candidates = listOf(
            album("Amanecer", 2026, 0),
            album("Viejo disco", 2023, 1),
            single("Zafiro", 2026, 0),
            single("Otra", 2026, 1),
        )
        // Without dates: shelf order decides, albums before singles on a tie of position.
        assertEquals(0, ArtistLatestRelease.pick(candidates))
    }

    @Test
    fun guestAppearancesNeverWin() {
        val candidates = listOf(
            album("Mi disco", 2025, 0),
            guest("Colaboración ajena", 2026, 0),
        )
        assertEquals(0, ArtistLatestRelease.pick(candidates))
    }

    @Test
    fun newerYearWinsOverShelfOrder() {
        val candidates = listOf(
            album("Disco 2024", 2024, 0),
            single("Sencillo 2026", 2026, 0),
        )
        assertEquals(1, ArtistLatestRelease.pick(candidates))
    }

    @Test
    fun itunesDateBreaksTheTieBetweenAlbumAndSingle() {
        val candidates = listOf(
            album("Enero", 2026, 0, date = "2026-01-10T08:00:00Z"),
            single("Octubre", 2026, 0, date = "2026-10-03T07:00:00Z"),
        )
        assertEquals(1, ArtistLatestRelease.pick(candidates, itunesNewest = "2026-10-03T07:00:00Z"))
    }

    @Test
    fun undatedTopCardWinsWhenItunesKnowsSomethingNewerThanEveryMatch() {
        // The new album's YouTube title did not match iTunes' spelling, so it has no date; iTunes still says
        // its newest release is today — the dated older single must not win.
        val candidates = listOf(
            album("Nuevo Álbum (Deluxe Edition) [YT spelling]", 2026, 0),
            single("Sencillo de marzo", 2026, 0, date = "2026-03-01T08:00:00Z"),
        )
        assertEquals(0, ArtistLatestRelease.pick(candidates, itunesNewest = "2026-10-04T07:00:00Z"))
    }

    @Test
    fun datedReleaseWinsWhenItIsTheNewestItunesKnows() {
        val candidates = listOf(
            album("Disco de enero", 2026, 0),
            single("Sencillo de hoy", 2026, 0, date = "2026-10-04T07:00:00Z"),
        )
        assertEquals(1, ArtistLatestRelease.pick(candidates, itunesNewest = "2026-10-04T07:00:00Z"))
    }

    @Test
    fun onlyGuestShelvesMeansNoPin() {
        assertNull(ArtistLatestRelease.pick(listOf(guest("Ajeno", 2026, 0))))
    }

    @Test
    fun dateIndexKeepsSinglesApartFromAlbumsWithTheSameTitle() {
        // "X - Single" (March) and the album "X" (October) share one normalized key.
        val index = ArtistLatestRelease.DateIndex.build(
            listOf(
                Triple("x", true, "2026-03-01T08:00:00Z"),
                Triple("x", false, "2026-10-01T08:00:00Z"),
                Triple("x", false, "2026-10-05T08:00:00Z"), // a store that listed it late
            ),
        )
        assertEquals("2026-10-01T08:00:00Z", index.dateOf("x", fromSinglesShelf = false))
        assertEquals("2026-03-01T08:00:00Z", index.dateOf("x", fromSinglesShelf = true))
        // Newest comes from the EARLIEST date per release, not from the late re-listing.
        assertEquals("2026-10-01T08:00:00Z", index.newest)
    }

    // ── Owner 2026-12-03, round 3: «El último lanzamiento de cada artista, lo compare de YouTube Music, Apple Music y Spotify Music y que
    // ponga el que tiene la fecha más reciente» (replaces round 2's «el que diga Apple», which kept Apple's card on a same-day tie and
    // when Apple's date was unknown). Dates from real answers of 2026-12-03: Apple's from its iTunes lookups, Spotify's from its artist
    // pages. ──

    private fun resource(path: String) = requireNotNull(javaClass.getResource(path)) { "missing fixture $path" }.readText()

    /** The date the artist page reads for an Apple release ([iad1tya.echo.music.viewmodels.ArtistListResolver.appleRelease]). */
    private fun appleDate(lookup: String) =
        ArtistLatestRelease.Dated(iad1tya.echo.music.utils.AppleMusicArtistPage.parseReleaseLookup(resource("/apple_music/$lookup"))?.releaseDate, null)

    /** Spotify's latest release of the artist page, dated as the view model passes it. */
    private fun spotifyDate(overview: String): ArtistLatestRelease.Dated {
        val union = Json.parseToJsonElement(resource("/spotify/$overview")).jsonObject["data"]!!.jsonObject["artistUnion"]!!.jsonObject
        val release = requireNotNull(iad1tya.echo.music.spotify.SpotifyArtistInfo.parseOverview(union, "x", "x")?.latestRelease)
        return ArtistLatestRelease.Dated(release.releaseDate ?: release.year?.toString(), release.year)
    }

    private fun youTube(date: String?, year: Int?) = ArtistLatestRelease.Dated(date, year)

    @Test
    fun spotifysNewestReleaseWins() {
        // Bad Bunny: YouTube Music's pick «DeBÍ TiRAR MáS FOToS» (iTunes: 2025-01-05), Apple's page has no «Latest Release» card, Spotify's
        // newest is the single «Super Bowl LX Halftime Show (Live)» (2026-02-08).
        val deBi = appleDate("itunes_lookup_1787022393_mx.json")
        assertEquals("2025-01-05T08:00:00Z", deBi.date)
        assertEquals(
            ArtistLatestRelease.Source.SPOTIFY,
            ArtistLatestRelease.newestSource(youTube(deBi.date, 2025), apple = null, spotify = spotifyDate("artist_overview_bad_bunny.json")),
        )
    }

    @Test
    fun applesNewestReleaseWins() {
        // Miel San Marcos: YouTube Music's «Miel San Marcos 25 Años» (2026-09-30) against Apple's «Nada Es Imposible (Deluxe Edition) -
        // Single» (2026-11-27); Spotify's page did not answer.
        val apple = appleDate("itunes_lookup_nada_es_imposible_us.json")
        assertEquals("2026-11-27T08:00:00Z", apple.date)
        assertEquals(ArtistLatestRelease.Source.APPLE_MUSIC, ArtistLatestRelease.newestSource(youTube("2026-09-30T07:00:00Z", 2026), apple, null))
        // Spotify's «Nada Es Imposible (Live)» is of the same day: a tie, which Apple takes before Spotify.
        assertEquals(
            ArtistLatestRelease.Source.APPLE_MUSIC,
            ArtistLatestRelease.newestSource(youTube("2026-09-30T07:00:00Z", 2026), apple, spotifyDate("artist_overview_miel_san_marcos.json")),
        )
        assertEquals("no YouTube Music pick at all", ArtistLatestRelease.Source.APPLE_MUSIC, ArtistLatestRelease.newestSource(null, apple, null))
    }

    @Test
    fun youTubeMusicsNewestReleaseWins() {
        // A YouTube Music release iTunes dates a day after Apple's and Spotify's (Miel San Marcos, 2026-11-27) keeps the card.
        assertEquals(
            ArtistLatestRelease.Source.YOUTUBE_MUSIC,
            ArtistLatestRelease.newestSource(
                youTube("2026-11-28T08:00:00Z", 2026),
                appleDate("itunes_lookup_nada_es_imposible_us.json"),
                spotifyDate("artist_overview_miel_san_marcos.json"),
            ),
        )
        assertEquals(
            "no date on YouTube Music's side: a later year still tells",
            ArtistLatestRelease.Source.YOUTUBE_MUSIC,
            ArtistLatestRelease.newestSource(youTube(null, 2027), appleDate("itunes_lookup_nada_es_imposible_us.json"), null),
        )
    }

    @Test
    fun aSameDayTieGoesToYouTubeMusic() {
        // Juanes, 2026-12-01: YouTube Music's «Moster Inc.» (dated by iTunes), Apple's «Moster Inc. - Single» and Spotify's «Moster Inc.».
        val apple = appleDate("itunes_lookup_moster_inc_mx.json")
        val spotify = spotifyDate("artist_overview_juanes.json")
        assertEquals("2026-12-01T08:00:00Z", apple.date)
        assertEquals("2026-12-01", spotify.date)
        assertEquals(ArtistLatestRelease.Source.YOUTUBE_MUSIC, ArtistLatestRelease.newestSource(youTube(apple.date, 2026), apple, spotify))
        assertEquals("Apple before Spotify", ArtistLatestRelease.Source.APPLE_MUSIC, ArtistLatestRelease.newestSource(null, apple, spotify))
    }

    @Test
    fun anUnknownDateNeverWinsOverAKnownOne() {
        val apple = appleDate("itunes_lookup_nada_es_imposible_us.json")
        val unknown = ArtistLatestRelease.Dated(null, null)
        assertEquals(
            "Apple's lookup failed (no date, a built tile with no year)",
            ArtistLatestRelease.Source.YOUTUBE_MUSIC,
            ArtistLatestRelease.newestSource(youTube("2026-09-30T07:00:00Z", 2026), unknown, null),
        )
        assertEquals(ArtistLatestRelease.Source.SPOTIFY, ArtistLatestRelease.newestSource(unknown, unknown, spotifyDate("artist_overview_juanes.json")))
        assertEquals("only the year on YouTube Music's side, Apple knows the day", ArtistLatestRelease.Source.APPLE_MUSIC, ArtistLatestRelease.newestSource(youTube(null, 2026), apple, null))
        // Spotify's «P.A.R.C.E. (Deluxe Version)» is dated to the year only (2010): an album of that year with a known day is newer.
        val yearOnly = ArtistLatestRelease.Dated("2010", 2010)
        assertTrue(ArtistLatestRelease.isNewer(ArtistLatestRelease.Dated("2010-11-23T08:00:00Z", 2010), yearOnly))
        assertFalse(ArtistLatestRelease.isNewer(yearOnly, ArtistLatestRelease.Dated("2010-11-23T08:00:00Z", 2010)))
        assertFalse(ArtistLatestRelease.isNewer(unknown, unknown))
        assertNull(ArtistLatestRelease.newestSource(null, null, null))
    }
}
