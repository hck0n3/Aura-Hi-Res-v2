package iad1tya.echo.music.ui.screens.artist

import com.music.innertube.models.AlbumItem
import com.music.innertube.models.Artist
import com.music.innertube.models.PlaylistItem
import com.music.innertube.models.SongItem
import org.junit.Assert.assertEquals
import org.junit.Test

/** Row 612: the same release listed twice under different ids appears once. */
class ArtistDiscographyTest {
    private fun album(id: String, title: String, year: Int?, artist: String = "Luis Miguel", explicit: Boolean = false) =
        AlbumItem(
            browseId = id, playlistId = "OLAK_$id", title = title, artists = listOf(Artist(artist, "UC1")),
            year = year, thumbnail = "", explicit = explicit,
        )

    @Test
    fun cleanAndExplicitEditionsOfOneReleaseCollapseKeepingTheFirstInPlace() {
        val out = ArtistDiscography.dedupe(
            listOf(album("A", "Romances", 1997), album("B", "Aries", 1993), album("C", "ROMANCES", 1997, explicit = true)),
        )
        assertEquals(listOf("A", "B"), out.map { it.id })
    }

    @Test
    fun row1039_twoEditionsOfOneTitleAndYearShowTheBetterOneInTheFirstsPlace() {
        // Lauren Daigle: YouTube Music lists her 8-clip bundle as «Lauren Daigle» (2023) before her 23-song album of that title.
        val bundle = album("BUNDLE", "Lauren Daigle", 2023, artist = "Lauren Daigle")
        val real = album("REAL", "Lauren Daigle", 2023, artist = "Lauren Daigle")
        val other = album("LUC", "Look Up Child", 2018, artist = "Lauren Daigle")
        val rank = mapOf("BUNDLE" to 8, "REAL" to 2_023)
        val out = ArtistDiscography.dedupe(listOf(bundle, other, real)) { rank[it.browseId] ?: 1_000 }
        assertEquals(listOf("REAL", "LUC"), out.map { it.id })
        // No rank (TV, the old design) or a tie: the first, as before.
        assertEquals(listOf("BUNDLE", "LUC"), ArtistDiscography.dedupe(listOf(bundle, other, real)).map { it.id })
        assertEquals(listOf("BUNDLE", "LUC"), ArtistDiscography.dedupe(listOf(bundle, other, real)) { 1 }.map { it.id })
        // On the shelves too.
        assertEquals(listOf(listOf("REAL", "LUC")), ArtistDiscography.shelves(listOf(listOf(bundle, other, real))) { rank[it.browseId] ?: 1_000 }.map { s -> s.map { it.id } })
        // And in «Ver todos», whose list goes through dedupeReleases.
        assertEquals(listOf("REAL", "LUC"), ArtistDiscography.dedupeReleases(listOf(bundle, other, real)) { rank[it.browseId] ?: 1_000 }.map { it.id })
        assertEquals(listOf("BUNDLE", "LUC"), ArtistDiscography.dedupeReleases(listOf(bundle, other, real)).map { it.id })
    }

    @Test
    fun accentsPunctuationAndSpacingDoNotMakeANewRelease() {
        val out = ArtistDiscography.dedupe(listOf(album("A", "Mi Música", 2000), album("B", "mi  musica!", 2000)))
        assertEquals(1, out.size)
    }

    @Test
    fun aDeluxeEditionAnotherYearOrAnotherArtistIsADifferentRelease() {
        val out = ArtistDiscography.dedupe(
            listOf(
                album("A", "Romances", 1997),
                album("B", "Romances (Deluxe)", 1997),
                album("C", "Romances", 2017),
                album("D", "Romances", 1997, artist = "Otro"),
            ),
        )
        assertEquals(listOf("A", "B", "C", "D"), out.map { it.id })
    }

    @Test
    fun anAlbumThatNamesNoArtistIsTheSameReleaseAsOneThatDoes() {
        // The artist page lists its own albums without artists; the same release found by a search carries them.
        val page = AlbumItem(browseId = "A", playlistId = "OLAK_A", title = "Romances", artists = null, year = 1997, thumbnail = "")
        val out = ArtistDiscography.dedupe(listOf(page, album("B", "Romances", 1997), album("C", "Aries", 1993)))
        assertEquals(listOf("A", "C"), out.map { it.id })
        assertEquals(listOf("B"), ArtistDiscography.dedupe(listOf(album("B", "Romances", 1997), page)).map { it.id })
    }

    @Test
    fun aShelfDoesNotDrawWhatAnEarlierShelfShows() {
        val latest = album("L", "Nuevo", 2026)
        val out = ArtistDiscography.shelves(
            listOf(
                listOf(latest),
                listOf(latest, album("A", "Romances", 1997)),
                listOf(album("A", "Romances", 1997), album("S", "Sencillo", 2020)),
            ),
        )
        assertEquals(listOf(listOf("L"), listOf("A"), listOf("S")), out.map { shelf -> shelf.map { it.id } })
    }

    @Test
    fun aShelfLeftWithNothingKeepsItsItems() {
        val only = album("L", "Nuevo", 2026)
        val out = ArtistDiscography.shelves(listOf(listOf(only), listOf(only), emptyList()))
        assertEquals(listOf(listOf("L"), listOf("L"), emptyList()), out.map { shelf -> shelf.map { it.id } })
    }

    @Test
    fun theSameIdIsStillRemoved() {
        assertEquals(1, ArtistDiscography.dedupe(listOf(album("A", "X", 1), album("A", "X", 1))).size)
    }

    private fun song(id: String, title: String, vararg artists: String) =
        SongItem(id = id, title = title, artists = artists.map { Artist(it, "UC_$it") }, thumbnail = "")

    @Test
    fun missingSongsAreOnlyTheArtistsOwnAndNotAlreadyListed() {
        val listed = listOf(song("1", "La Incondicional", "Luis Miguel"))
        val found = listOf(
            song("1", "La Incondicional", "Luis Miguel"),            // same id
            song("9", "la incondicional!", "Luis Miguel"),           // same title and artist, other id
            song("2", "Sol, Arena y Mar", "Luis Miguel"),            // new, his
            song("3", "Cover de Hasta Que Te Conocí", "Otro"),       // someone else's
            song("4", "Por Debajo de la Mesa", "Luis Miguel", "Ana"), // his, with a guest
        )
        val out = ArtistDiscography.missingSongs(listed, found, "Luis Miguel")
        assertEquals(listOf("2", "4"), out.map { it.id })
    }

    @Test
    fun missingSongsAreBounded() {
        val found = (1..100).map { song("s$it", "Song $it", "X") }
        assertEquals(60, ArtistDiscography.missingSongs(emptyList(), found, "X").size)
    }

    @Test
    fun songsVideosAndPlaylistsAreNeverDropped() {
        // Row 621: beta 12 dropped EVERY non-album item (the artist's videos vanished).
        val songs = listOf(song("1", "A", "X"), song("2", "B", "X"), song("3", "C", "X"))
        assertEquals(listOf("1", "2", "3"), ArtistDiscography.dedupe(songs).map { it.id })
        val mixed = listOf<com.music.innertube.models.YTItem>(song("1", "A", "X"), album("A1", "Alb", 2000), song("2", "B", "X"))
        assertEquals(listOf("1", "A1", "2"), ArtistDiscography.dedupe(mixed).map { it.id })
    }

    @Test
    fun aRepeatedSongIdIsStillRemoved() {
        assertEquals(1, ArtistDiscography.dedupe(listOf(song("1", "A", "X"), song("1", "A", "X"))).size)
    }

    @Test
    fun aShelfNeverDrawsTheSameIdTwice() {
        // Row 932: the TV artist page keys each shelf's cards by id, so a repeat inside one shelf would crash it.
        val a = song("1", "A", "X")
        val out = ArtistDiscography.shelves(
            listOf(
                listOf(a, song("2", "B", "X"), a),
                listOf(a, a),
                listOf(album("A", "Romances", 1997), album("A", "Romances", 1997), song("3", "C", "X"), song("3", "C", "X")),
            ),
        )
        assertEquals(listOf(listOf("1", "2"), listOf("1"), listOf("A", "3")), out.map { shelf -> shelf.map { it.id } })
        out.forEach { shelf -> assertEquals(shelf.size, shelf.map { it.id }.toSet().size) }
    }

    // ── dedupeReleases: an artist's own «Ver todos» (owner 2026-12-08, «hasta 4 álbumes repetidos») ──

    private fun list(id: String, title: String) =
        PlaylistItem(id = id, title = title, author = Artist("Fan", "UC9"), songCountText = null, thumbnail = "", playEndpoint = null, shuffleEndpoint = null, radioEndpoint = null)

    @Test
    fun aReleaseListedAgainWithoutAYearOrAsAListIsShownOnce() {
        val out = ArtistDiscography.dedupeReleases(
            listOf(album("A", "Lenguaje de Amor", 2003), album("B", "Lenguaje de amor", null), list("PL1", "Lenguaje de Amor"), album("C", "Otro", 2005)),
        )
        assertEquals(listOf("A", "C"), out.map { it.id })
    }

    @Test
    fun selfTitledAlbumsOfDifferentYearsStayApart() {
        val out = ArtistDiscography.dedupeReleases(
            listOf(album("A", "Chayanne", 1987, "Chayanne"), album("B", "Chayanne", 1988, "Chayanne"), album("C", "Chayanne", 1988, "Chayanne")),
        )
        assertEquals(listOf("A", "B"), out.map { it.id })
    }

    @Test
    fun aListListedFirstDoesNotTakeThePlaceOfTheDatedAlbums() {
        val out = ArtistDiscography.dedupeReleases(
            listOf(list("PL1", "Chayanne"), album("A", "Chayanne", 1987, "Chayanne"), album("B", "Chayanne", 1988, "Chayanne")),
        )
        assertEquals(listOf("A", "B"), out.map { it.id })
    }
}
