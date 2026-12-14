package iad1tya.echo.music.viewmodels

import com.music.innertube.models.AlbumItem
import com.music.innertube.models.Artist
import com.music.innertube.models.YTItem
import com.music.innertube.pages.ArtistSection
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Owner 2026-12-03: «Más de este artista» at the end of the album page — the artist's own releases, newest first, never this album. */
class AlbumMoreFromArtistTest {

    private val artistId = "UCartist"

    private fun album(id: String, title: String, year: Int?, artists: List<Artist>? = null) =
        AlbumItem(browseId = id, playlistId = "PL$id", title = title, artists = artists, year = year, thumbnail = "")

    private fun section(title: String, vararg items: YTItem) = ArtistSection(title = title, items = items.toList(), moreEndpoint = null)

    private val guest: (String) -> Boolean = { it.contains("Aparece", ignoreCase = true) }

    @Test
    fun `the artist's albums and singles, newest first, page order inside a year, no year last`() {
        val sections = listOf(
            section("Álbumes", album("a1", "Uno", 2019), album("a2", "Dos", 2023), album("a3", "Sin año", null)),
            section("Sencillos", album("s1", "Tres", 2023), album("s2", "Cuatro", 2025)),
        )
        val shown = AlbumMoreFromArtist.releases(sections, artistId, "zz", null, guest)
        assertEquals(listOf("s2", "a2", "s1", "a1", "a3"), shown.map { it.id })
    }

    @Test
    fun `the open album is left out, by id or as the same release under another id`() {
        val current = album("cur", "Nadie Sabe", 2023, listOf(Artist("Bad Bunny", artistId)))
        val sections = listOf(
            section("Álbumes", album("cur", "Nadie Sabe", 2023), album("cur2", "Nadie sabe!", 2023), album("other", "Otro", 2022)),
        )
        val shown = AlbumMoreFromArtist.releases(sections, artistId, "cur", current, guest)
        assertEquals(listOf("other"), shown.map { it.id })
    }

    @Test
    fun `guest shelves and other artists' albums are not the artist's releases`() {
        val sections = listOf(
            section("Álbumes", album("own", "Propio", 2024)),
            section("Aparece en", album("guest", "Colaboración", 2025)),
            section("Más", album("theirs", "De otro", 2025, listOf(Artist("Otro", "UCother"))), album("mine", "Mío", 2020, listOf(Artist("Yo", artistId)))),
        )
        val shown = AlbumMoreFromArtist.releases(sections, artistId, "zz", null, guest)
        assertEquals(listOf("own", "mine"), shown.map { it.id })
    }

    @Test
    fun `row 1039 - an album with a better edition shows that edition, and the open one is still left out`() {
        val real = album("real", "Lauren Daigle", 2023)
        val sections = listOf(section("Álbumes", album("clips", "Lauren Daigle", 2023), album("old", "Look Up Child", 2018)))
        val better = mapOf("clips" to real)
        assertEquals(listOf("real", "old"), AlbumMoreFromArtist.releases(sections, artistId, "zz", null, guest, better = better).map { it.id })
        assertEquals(listOf("old"), AlbumMoreFromArtist.releases(sections, artistId, "real", real, guest, better = better).map { it.id })
    }

    @Test
    fun `row 1262 - an explicit album shown as its better edition keeps its E, as on the artist page`() {
        // The edition kept for it carries no mark (read from its own page or materialized from a list: neither sets one).
        val real = album("real", "Lauren Daigle", 2023)
        val clips = album("clips", "Lauren Daigle", 2023).copy(explicit = true)
        val sections = listOf(section("Álbumes", clips, album("old", "Look Up Child", 2018)))
        val shown = AlbumMoreFromArtist.releases(sections, artistId, "zz", null, guest, better = mapOf("clips" to real))
        assertEquals(listOf("real", "old"), shown.map { it.id })
        assertEquals(true, shown.first().explicit)
        // The same rule as AlbumEditions.withBetter: never taken away, and an explicit edition gives a clean tile its own.
        assertEquals(true, (AlbumEditions.withBetter(listOf(clips), mapOf("clips" to real)).single() as AlbumItem).explicit)
        val explicitReal = real.copy(explicit = true)
        val cleanClips = album("clips", "Lauren Daigle", 2023)
        val cleanSections = listOf(section("Álbumes", cleanClips))
        assertEquals(true, AlbumMoreFromArtist.releases(cleanSections, artistId, "zz", null, guest, better = mapOf("clips" to explicitReal)).single().explicit)
        assertEquals(false, AlbumMoreFromArtist.releases(cleanSections, artistId, "zz", null, guest, better = mapOf("clips" to real)).single().explicit)
        // Without a better edition, nothing changes.
        assertEquals(true, AlbumMoreFromArtist.releases(listOf(section("Álbumes", clips)), artistId, "zz", null, guest).single().explicit)
    }

    @Test
    fun `each release once and at most the limit`() {
        val many = (1..20).map { album("x$it", "Disco $it", 2000 + it) }
        val sections = listOf(section("Álbumes", *many.toTypedArray()), section("Sencillos", album("x20", "Disco 20", 2020)))
        val shown = AlbumMoreFromArtist.releases(sections, artistId, "zz", null, guest)
        assertEquals(AlbumMoreFromArtist.LIMIT, shown.size)
        assertEquals("x20", shown.first().id)
        assertEquals(shown.size, shown.distinctBy { it.id }.size)
    }

    @Test
    fun `the discography is the first album-only shelf that is not a guest one`() {
        val song = com.music.innertube.models.SongItem(id = "v", title = "Canción", artists = emptyList(), thumbnail = "")
        val sections = listOf(
            section("Canciones", song),
            section("Aparece en", album("g", "G", 2025)),
            section("Álbumes", album("a", "A", 2024)),
            section("Sencillos", album("s", "S", 2025)),
        )
        val found = AlbumMoreFromArtist.discographySection(sections, guest)
        assertEquals(2, found?.index)
        assertEquals("Álbumes", found?.value?.title)
        assertNull(AlbumMoreFromArtist.discographySection(listOf(section("Canciones", song)), guest))
    }
}
