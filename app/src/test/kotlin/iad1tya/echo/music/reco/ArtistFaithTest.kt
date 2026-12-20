package iad1tya.echo.music.reco

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Owner 2026-12-17: every source votes on an artist's faith; strong sources in conflict leave it unknown. */
class ArtistFaithTest {
    private fun e(
        albums: Boolean? = null,
        artist: Boolean? = null,
        study: Boolean? = null,
        mb: Boolean? = null,
        lastFm: Boolean? = null,
    ) = ArtistFaith.FaithEvidence(albums, artist, study, mb, lastFm)

    @Test
    fun `nothing known is unknown, never secular`() {
        assertNull(ArtistFaith.vote(e()))
    }

    @Test
    fun `one strong source decides alone`() {
        assertEquals(true, ArtistFaith.vote(e(albums = true)))
        assertEquals(true, ArtistFaith.vote(e(artist = true)))
        assertEquals(true, ArtistFaith.vote(e(study = true)))
        assertEquals(true, ArtistFaith.vote(e(mb = true)))
        assertEquals(false, ArtistFaith.vote(e(albums = false)))
        assertEquals(false, ArtistFaith.vote(e(artist = false)))
        assertEquals(false, ArtistFaith.vote(e(study = false)))
        assertEquals(false, ArtistFaith.vote(e(mb = false)))
    }

    @Test
    fun `strong sources that agree keep their answer`() {
        assertEquals(true, ArtistFaith.vote(e(albums = true, artist = true, study = true, mb = true)))
        assertEquals(false, ArtistFaith.vote(e(albums = false, artist = false, mb = false)))
    }

    @Test
    fun `strong sources in conflict are unknown (owner 2026-12-17)`() {
        assertNull(ArtistFaith.vote(e(albums = true, artist = true, study = false)))
        assertTrue(ArtistFaith.strongConflict(e(albums = true, study = false)))
        assertNull("Last.fm does not break a strong tie", ArtistFaith.vote(e(albums = true, mb = false, lastFm = true)))
        assertFalse(ArtistFaith.strongConflict(e(albums = true, lastFm = false)))
    }

    @Test
    fun `an ordinary iTunes genre is only a hint of secular (row 1720, owner 2026-12-20)`() {
        // iTunes files Christian rap under «Hip-Hop/Rap»: MusicBrainz or the artist's own page saying Christian decides.
        assertEquals(true, ArtistFaith.vote(e(albums = false, mb = true)))
        assertEquals(true, ArtistFaith.vote(e(albums = false, artist = false, study = true)))
        assertFalse(ArtistFaith.strongConflict(e(albums = false, mb = true)))
        // The album majority says Christian, the artist's own iTunes record says «Salsa y Tropical».
        assertEquals(true, ArtistFaith.vote(e(albums = true, artist = false)))
        // Alone, it still says secular; against the stored Last.fm answer (medium too), nothing.
        assertEquals(false, ArtistFaith.vote(e(albums = false)))
        assertNull(ArtistFaith.vote(e(albums = false, lastFm = true)))
    }

    @Test
    fun `a medium source never outvotes a strong one`() {
        assertEquals("strong Christian beats medium secular", true, ArtistFaith.vote(e(albums = true, lastFm = false)))
        assertNull("secular only when nothing says Christian", ArtistFaith.vote(e(albums = false, lastFm = true)))
    }

    @Test
    fun `with no strong source the stored Last_fm answer decides alone (rows 365, 554)`() {
        assertEquals(true, ArtistFaith.vote(e(lastFm = true)))
        assertEquals(false, ArtistFaith.vote(e(lastFm = false)))
    }

    @Test
    fun `an iTunes genre says the faith only when it names it or a secular genre`() {
        assertEquals(true, ArtistFaith.fromGenre("Christian & Gospel"))
        assertEquals(true, ArtistFaith.fromGenre("Praise & Worship"))
        assertEquals(true, ArtistFaith.fromGenre("Música cristiana"))
        assertEquals(false, ArtistFaith.fromGenre("Salsa y Tropical"))
        assertEquals(false, ArtistFaith.fromGenre("Latin"))
        assertNull(ArtistFaith.fromGenre(null))
        assertNull(ArtistFaith.fromGenre(" "))
    }

    @Test
    fun `evidence reads every stored source by the artist key`() {
        val sources = ArtistFaith.Sources(
            itunesAlbums = mapOf("marcos witt" to "Christian & Gospel", "elvis crespo" to "Tropical"),
            itunesArtist = mapOf("elvis crespo" to "Salsa y Tropical"),
            studyChristian = mapOf("redimi2" to true),
            studySecular = mapOf("elvis crespo" to true),
            musicBrainz = mapOf("marcos witt" to true, "salsero" to true),
        )
        assertEquals(true, ArtistFaith.of(sources, emptyMap(), " Marcos Witt "))
        assertEquals(false, ArtistFaith.of(sources, emptyMap(), "Elvis Crespo"))
        assertEquals(true, ArtistFaith.of(sources, emptyMap(), "Redimi2"))
        assertNull("not known anywhere", ArtistFaith.of(sources, emptyMap(), "Nadie"))
        assertNull(ArtistFaith.of(sources, emptyMap(), null))
        val conflict = sources.copy(itunesAlbums = sources.itunesAlbums + ("salsero" to "Salsa y Tropical"))
        // Row 1720 (owner 2026-12-20): an ordinary iTunes genre is only a hint; MusicBrainz saying Christian decides.
        assertEquals("iTunes «Salsa» against MusicBrainz «christian»", true, ArtistFaith.of(conflict, emptyMap(), "Salsero"))
        assertEquals(true, ArtistFaith.of(ArtistFaith.Sources(), mapOf("petra" to true), "Petra"))
    }

    @Test
    fun `a name is never a source (row 41)`() {
        assertNull(ArtistFaith.of(ArtistFaith.Sources(), emptyMap(), "Christian Nodal"))
        assertNull(ArtistFaith.of(ArtistFaith.Sources(), emptyMap(), "Cristian Castro"))
    }
    @Test
    fun `the seed's sources are written as flags, never as names or genres (row 1671)`() {
        assertEquals("c", ArtistFaith.flag(true))
        assertEquals("s", ArtistFaith.flag(false))
        assertEquals("-", ArtistFaith.flag(null))
        // The shared log of 2026-12-18: iTunes and MusicBrainz say secular, nothing else is known.
        assertEquals(
            "itunesAlbums=s itunesArtist=- study=- musicBrainz=s lastFm=-",
            ArtistFaith.sourceFlags(e(albums = false, mb = false)),
        )
        assertEquals(
            "itunesAlbums=c itunesArtist=s study=c musicBrainz=- lastFm=s",
            ArtistFaith.sourceFlags(e(albums = true, artist = false, study = true, lastFm = false)),
        )
        assertEquals("itunesAlbums=- itunesArtist=- study=- musicBrainz=- lastFm=-", ArtistFaith.sourceFlags(e()))
    }

    // Row 1725 (owner 2026-12-20, «Recordar tu corrección»): the user's own word on the artist decides alone, over every source.
    @Test
    fun `the user's remembered word outranks every stored source`() {
        assertEquals(true, ArtistFaith.vote(e(albums = false, mb = false).copy(user = true)))
        assertEquals(false, ArtistFaith.vote(e(albums = true, study = true).copy(user = false)))
        assertFalse(ArtistFaith.onlyHints(e(albums = false).copy(user = true)))
        val sources = ArtistFaith.Sources(itunesAlbums = mapOf("artista" to "Hip-Hop/Rap"), user = mapOf("artista" to true))
        assertEquals(true, ArtistFaith.of(sources, emptyMap(), "Artista"))
        assertEquals(false, ArtistFaith.of(sources.copy(user = emptyMap()), emptyMap(), "Artista"))
    }
}
