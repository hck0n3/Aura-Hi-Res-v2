package iad1tya.echo.music.reco

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Row 1720 (owner 2026-12-20: the queue took a Christian rap seed for secular; chose «Género de iTunes como pista débil», with
 * «Aura estudia la letra y los títulos del artista con el que empiezas»).
 */
class SeedLyricsFaithTest {
    private val praise = "Cristo vive en mí, aleluya. Jesús es el Rey de reyes, mi Salvador, aleluya."
    private val love = "Dios mío, te adoro, mi amor, no me dejes, Dios, te adoro esta noche."

    @Test
    fun `a song of faith says it several times, «Dios» and «te adoro» never count`() {
        assertTrue(SeedArtistStudy.christianLyric(praise))
        assertFalse(SeedArtistStudy.christianLyric(love))
        assertFalse("one mention is not enough", SeedArtistStudy.christianLyric("Gracias a Jesús por esta noche"))
        // Review: a chorus repeating one ambiguous word, or a first name, never does (rows 1616, 1654, 1661).
        assertFalse(SeedArtistStudy.christianLyric("Hallelujah, hallelujah, hallelujah, hallelujah, hallelujah"))
        assertFalse(SeedArtistStudy.christianLyric("Jesús Malverde, el señor, mi señor, Jesús, Jesús, El Salvador"))
        // Accented whole words.
        assertTrue(SeedArtistStudy.christianLyric("Jehová es mi pastor, alabaré su nombre, Jehová, alabaré"))
        assertFalse("not a whole word", SeedArtistStudy.christianLyric("cristobal cristobalito evangelios calvarios"))
    }

    @Test
    fun `two songs of faith, and half of those read, prove the artist`() {
        assertTrue(SeedArtistStudy.christianLyrics(listOf(praise, praise, love)))
        assertFalse("one song", SeedArtistStudy.christianLyrics(listOf(praise, love)))
        assertFalse("less than half", SeedArtistStudy.christianLyrics(listOf(praise, praise, love, love, love)))
        assertFalse(SeedArtistStudy.christianLyrics(emptyList()))
    }

    @Test
    fun `the ordinary iTunes genre is medium and the seed study reads the lyrics on the phone`() {
        val root = generateSequence(File("").absoluteFile) { it.parentFile }.first { File(it, "app/src/main").isDirectory }
        val src = { p: String -> File(root, "app/src/main/kotlin/com/music/echo/$p").readText() }
        val faith = src("reco/ArtistFaith.kt")
        assertTrue(faith.contains("listOf(itunesAlbums?.takeIf { it }, itunesArtist?.takeIf { it }, study, musicBrainz)"))
        assertTrue(faith.contains("listOf(lastFm, itunesAlbums?.takeIf { !it }, itunesArtist?.takeIf { !it })"))
        val gate = src("playback/ExactStyleGate.kt")
        assertTrue(gate.contains("database.artistLyrics(browseId)"))
        assertTrue(gate.contains("iad1tya.echo.music.reco.SeedArtistStudy.christianLyrics(lyrics)"))
        assertTrue(src("db/DatabaseDao.kt").contains("suspend fun artistLyrics(artistId: String, limit: Int = 12): List<String>"))
        // Review: «not found» rows are no lyrics; an artist known only by its iTunes genre is asked to MusicBrainz.
        assertTrue(src("db/DatabaseDao.kt").contains("AND lyrics.lyrics != 'LYRICS_NOT_FOUND' LIMIT :limit"))
        assertTrue(gate.contains("(iad1tya.echo.music.reco.ArtistFaith.vote(evidence) == null || iad1tya.echo.music.reco.ArtistFaith.onlyHints(evidence))"))
        // Once, every seed artist is studied again under the lyrics rule.
        assertTrue(src("reco/SeedArtistStudy.kt").contains("private const val LYRICS_RULE = \"#lyrics_rule_v1\""))
    }
}
