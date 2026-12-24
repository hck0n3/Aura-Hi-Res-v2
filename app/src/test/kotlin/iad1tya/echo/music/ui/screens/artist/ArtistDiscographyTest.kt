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
    fun row1262_fifthReviewRedone_theExplicitEditionOnTheSameScoreAndOneDiscPerRelease() {
        val clean = album("CLEAN", "X", 2023, artist = "Lauren Daigle")
        val explicit = album("EXPLICIT", "X", 2023, artist = "Lauren Daigle", explicit = true)
        val other = album("LUC", "Look Up Child", 2018, artist = "Lauren Daigle")
        val tie: (AlbumItem) -> Int = { 2_013 }
        // B (row 486): a clean «X» and the explicit «X» of the same year with the same score — the explicit one, in either order.
        assertEquals(listOf("EXPLICIT", "LUC"), ArtistDiscography.dedupe(listOf(clean, other, explicit), tie).map { it.id })
        assertEquals(listOf("EXPLICIT", "LUC"), ArtistDiscography.dedupe(listOf(explicit, other, clean), tie).map { it.id })
        assertEquals(listOf("EXPLICIT", "LUC"), ArtistDiscography.dedupeReleases(listOf(clean, other, explicit), tie).map { it.id })
        assertEquals(listOf("EXPLICIT", "LUC"), ArtistDiscography.dedupeReleases(listOf(explicit, other, clean), tie).map { it.id })
        // Row 1039: a higher score always wins — an explicit bundle of 8 clips never over the clean album (failing with 14 songs or
        // passing, 2 014), in either order.
        val bundle = album("XBUNDLE", "X", 2023, artist = "Lauren Daigle", explicit = true)
        for (full in listOf(14, 2_014)) {
            val score: (AlbumItem) -> Int = { if (it.browseId == "XBUNDLE") 8 else full }
            assertEquals(listOf("CLEAN", "LUC"), ArtistDiscography.dedupe(listOf(bundle, other, clean), score).map { it.id })
            assertEquals(listOf("CLEAN", "LUC"), ArtistDiscography.dedupe(listOf(clean, other, bundle), score).map { it.id })
            assertEquals(listOf("CLEAN", "LUC"), ArtistDiscography.dedupeReleases(listOf(bundle, other, clean), score).map { it.id })
            assertEquals(listOf("CLEAN", "LUC"), ArtistDiscography.dedupeReleases(listOf(clean, other, bundle), score).map { it.id })
        }
        fun ids(out: List<List<com.music.innertube.models.YTItem>>) = out.map { shelf -> shelf.map { it.id } }
        // Row 612: «Último lanzamiento» (pinned before any score, from «Álbumes») shows the edition «Álbumes» keeps — the disc once, the
        // explicit one; and the complete album for a pinned bundle (row 1039).
        assertEquals(listOf(listOf("EXPLICIT"), listOf("LUC")), ids(ArtistDiscography.shelves(listOf(listOf(clean), listOf(clean, other, explicit)), tie)))
        val bundleScore: (AlbumItem) -> Int = { if (it.browseId == "XBUNDLE") 8 else 2_014 }
        assertEquals(listOf(listOf("CLEAN"), listOf("LUC")), ids(ArtistDiscography.shelves(listOf(listOf(bundle), listOf(bundle, other, clean)), bundleScore)))
        // The same album only: Billie Eilish's single «Happier Than Ever» (2021) and her album of that title and year — on the artist page
        // neither names an artist — stay two discs here, each on its shelf. Row 1786 (owner 2026-12-24, «Solo el álbum, una vez»): the page
        // takes the single away before this ([ArtistExtraSources.withoutSinglesNamedAsAlbums], ArtistReleaseNamedOnceTest).
        val single = AlbumItem(browseId = "SINGLE", playlistId = "OLAK_S", title = "Happier Than Ever", artists = null, year = 2021, thumbnail = "")
        val lp = AlbumItem(browseId = "LP", playlistId = "OLAK_L", title = "Happier Than Ever", artists = null, year = 2021, thumbnail = "", explicit = true)
        val scored: (AlbumItem) -> Int = { if (it.browseId == "LP") 2_016 else 1_000 }
        assertEquals(
            listOf(listOf("SINGLE"), listOf("LP"), listOf("LUC")),
            ids(ArtistDiscography.shelves(listOf(listOf(single), listOf(lp), listOf(single, other)), scored)),
        )
        // Without a score (TV, «Más de este artista»): as before (row 612's first).
        assertEquals(listOf(listOf("CLEAN"), listOf("LUC")), ids(ArtistDiscography.shelves(listOf(listOf(clean), listOf(clean, other, explicit)))))
        assertEquals(listOf("CLEAN", "LUC"), ArtistDiscography.dedupe(listOf(clean, other, explicit)).map { it.id })

        // withBetter never takes the mark away: an explicit tile opening an edition with none (a list's materialized album, an album
        // page: neither sets one) keeps its «E»; a clean tile opening the explicit edition gets it.
        val editions = iad1tya.echo.music.viewmodels.AlbumEditions
        val materialized = album("MATERIALIZED", "X", 2023, artist = "Lauren Daigle")
        assertEquals(true, (editions.withBetter(listOf(bundle), mapOf("XBUNDLE" to materialized)).single() as AlbumItem).explicit)
        val cleanBundle = album("BUNDLE", "X", 2023, artist = "Lauren Daigle")
        val drawn = editions.withBetter(listOf(clean, cleanBundle, other), mapOf("BUNDLE" to explicit))
        assertEquals(listOf("CLEAN", "EXPLICIT", "LUC"), drawn.map { it.id })
        assertEquals(true, (drawn[1] as AlbumItem).explicit)
        assertEquals(listOf("EXPLICIT", "LUC"), ArtistDiscography.dedupe(drawn, tie).map { it.id })
        assertEquals(false, (editions.withBetter(listOf(cleanBundle), mapOf("BUNDLE" to materialized)).single() as AlbumItem).explicit)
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
