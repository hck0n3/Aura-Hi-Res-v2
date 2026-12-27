package iad1tya.echo.music.localmedia

import iad1tya.echo.music.localmedia.OwnTrack.Named
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Rows 2323 and 2324: the copies of a song, and the lists that fill themselves. */
class OwnMusicTest {
    private val day = 86_400_000L
    private val now = 1_000 * day

    private fun song(
        id: String, title: String = id, artist: String = "Celia Cruz", seconds: Int = 200, mime: String = "audio/mpeg", kbps: Int = 192,
        genre: String? = null, year: Int? = null, added: Long = 0, liked: Boolean = false, plays: Int = 0, last: Long = 0,
    ) = OwnTrack(
        id, title, listOf(Named("a:$artist", artist)), seconds, year, mime, seconds * kbps * 125L,
        genre?.let { listOf(Named(foldName(it), it)) }.orEmpty(), added, liked, plays, last,
    )

    @Test
    fun `copies are found however they are written, best one first`() {
        val found = songsTwice(
            listOf(
                song("mp3", "La Vida Es Un Carnaval", kbps = 320),
                song("flac", "la vida es un carnaval", mime = "audio/flac", kbps = 900, seconds = 202),
                song("video", "Celia Cruz - La Vida es un Carnaval (Video Oficial)", kbps = 128),
                song("live", "La Vida Es Un Carnaval (En Vivo)"),
                song("long", "La Vida Es Un Carnaval", seconds = 260),
                song("other", "La Vida Es Un Carnaval", artist = "Otro"),
                song("unknown", "La Vida Es Un Carnaval", seconds = 0),
            ),
        )
        assertEquals(listOf(listOf("flac", "mp3", "video")), found.map { g -> g.map { it.id } })
    }

    @Test
    fun `accents and other alphabets`() {
        assertEquals(1, songsTwice(listOf(song("1", "Canción"), song("2", "CANCION"))).size)
        assertEquals(1, songsTwice(listOf(song("1", "東京"), song("2", "東京"))).size)
        assertEquals(0, songsTwice(listOf(song("1", "???"), song("2", "!!!"))).size)
    }

    @Test
    fun `quality as it is told`() {
        assertEquals("MP3 320", song("a", kbps = 326).quality)
        assertEquals("FLAC", song("a", mime = "audio/flac", kbps = 900).quality)
        assertEquals("Hi-Res FLAC", song("a", mime = "audio/x-flac", kbps = 2800).quality)
        assertEquals("AAC 256", song("a", mime = "audio/mp4", kbps = 258).quality)
    }

    private val library = listOf(
        song("salsa-flac", genre = "Salsa", mime = "audio/flac", kbps = 900, year = 1998, liked = true, plays = 9, last = now - day),
        song("salsa-mp3", genre = "Salsa", year = 2005, plays = 1, last = now - 400 * day),
        song("merengue", genre = "Merengue", mime = "audio/flac", kbps = 3000, artist = "Juan Luis Guerra", added = now - 3 * day),
    )

    private fun fits(vararg rules: AutoRule) = songsRuledBy(library, rules.toList(), now).map { it.id }

    @Test
    fun `two of a kind are either, different kinds are all`() {
        val salsa = AutoRule.Genre("salsa", "Salsa")
        assertEquals(listOf("salsa-flac", "salsa-mp3"), fits(salsa))
        assertEquals(3, fits(salsa, AutoRule.Genre("merengue")).size)
        assertEquals(listOf("salsa-flac"), fits(salsa, AutoRule.Sound("FLAC")))
        assertEquals(listOf("salsa-flac", "merengue"), fits(AutoRule.Sound("lossless")))
        assertEquals(listOf("merengue"), fits(AutoRule.Sound("hires")))
        assertEquals(listOf("salsa-flac"), fits(AutoRule.Years(1990, 1999)))
        assertEquals(listOf("merengue"), fits(AutoRule.Added(7)))
        assertEquals(listOf("merengue"), fits(AutoRule.Artist("gone", "juan luis guerra")))
        assertEquals(3, fits().size)
    }

    @Test
    fun `what was done with a song counts whole`() {
        fun done(vararg what: AutoDone) = fits(*what.map { AutoRule.Done(it) }.toTypedArray())
        assertEquals(listOf("salsa-flac"), done(AutoDone.LIKED))
        assertEquals(listOf("salsa-flac"), done(AutoDone.OFTEN))
        assertEquals(listOf("merengue"), done(AutoDone.NEVER))
        assertEquals(listOf("salsa-flac"), done(AutoDone.LATELY))
        assertEquals(listOf("salsa-mp3"), done(AutoDone.FORGOTTEN))
        assertEquals(emptyList<String>(), done(AutoDone.LIKED, AutoDone.FORGOTTEN))
    }

    @Test
    fun `kept as Aura PC keeps them, and a later version's lists are not lost`() {
        val list = AutoList(
            "1", "local", "Salsa en FLAC",
            listOf(AutoRule.Genre("salsa", "Salsa"), AutoRule.Sound("FLAC"), AutoRule.Done(AutoDone.LIKED), AutoRule.Years(1990, 1999), AutoRule.Added(30)),
        )
        val stored = AutoLists.with(null, list)
        assertTrue(stored, stored.contains("""{"by":"sound","is":"FLAC"}"""))
        assertTrue(stored, stored.contains("""{"by":"done","what":"liked"}"""))
        assertEquals(listOf(list), AutoLists.read(stored))

        val later = """[{"id":"9","source":"local","title":"x","rules":[{"by":"mood","is":"happy"}]},${stored.removePrefix("[")}"""
        assertEquals(listOf("1"), AutoLists.read(later).map { it.id })
        val changed = AutoLists.with(later, list.copy(title = "Otra"))
        assertEquals("Otra", AutoLists.read(changed).single().title)
        assertTrue(changed.contains("mood"))
        assertFalse(AutoLists.without(changed, "1").contains("Otra"))
        assertEquals(emptyList<AutoList>(), AutoLists.read("not json"))
    }
}
