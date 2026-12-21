package iad1tya.echo.music.playback

import com.music.innertube.models.Artist
import com.music.innertube.models.SongItem
import iad1tya.echo.music.models.MediaMetadata
import java.io.File
import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Row 1990 (owner 2026-12-21): the infinite queue goes on after a folder or an album of the user's cloud, without drifting. */
class OwnFileSeedsTest {
    private val unknown = "Unknown artist"

    private fun file(id: String, title: String, artist: String, duration: Int = 200) =
        MediaMetadata(id = id, title = title, artists = listOf(MediaMetadata.Artist("LA$artist", artist)), duration = duration)

    private fun hit(id: String, title: String, artist: String, duration: Int? = 200, unavailable: Boolean = false) =
        SongItem(id = id, title = title, artists = listOf(Artist(artist, "UC$artist")), duration = duration, thumbnail = "", unavailable = unavailable)

    private fun wanted(title: String, artist: String, duration: Int = 200) = OwnFileSeeds.wanted(file("f", title, artist, duration), unknown)!!

    @Test
    fun `the same song is the seed, the closest length first`() {
        val found = listOf(hit("other", "Otra", "Marcos Witt"), hit("long", "Renuévame", "Marcos Witt", 320), hit("same", "Renuevame (Remastered)", "Marcos Witt", 203))
        assertEquals("same", OwnFileSeeds.pick(wanted("Renuévame", "Marcos Witt"), found)?.id)
        assertEquals("a file with no length still finds it", "long", OwnFileSeeds.pick(wanted("Renuévame", "Marcos Witt", 0), found)?.id)
    }

    @Test
    fun `without the song another one by the same artist serves, never another artist's`() {
        val secular = hit("secular", "Renuévame", "Otro Cantante")
        assertEquals("his", OwnFileSeeds.pick(wanted("Renuévame", "Marcos Witt"), listOf(secular, hit("his", "Gracias", "Marcos Witt")))?.id)
        assertNull(OwnFileSeeds.pick(wanted("Renuévame", "Marcos Witt"), listOf(secular)))
        assertNull(OwnFileSeeds.pick(wanted("Renuévame", "Marcos Witt"), listOf(hit("gone", "Renuévame", "Marcos Witt", unavailable = true))))
    }

    @Test
    fun `a file with no artist tag is read from its name, or not looked up`() {
        val named = OwnFileSeeds.wanted(file("f", "03 - Marcos Witt - Renuévame", unknown), unknown)
        assertEquals("Marcos Witt" to "Renuévame", named?.artist to named?.title)
        assertNull(OwnFileSeeds.wanted(file("f", "03 - Renuévame", unknown), unknown))
        assertNull(OwnFileSeeds.wanted(file("f", "Track 01", unknown), unknown))
    }

    @Test
    fun `each batch looks up a few songs not answered yet, one per artist first`() {
        val pool = (1..8).map { file("own:$it", "Song $it", "A") } + file("own:9", "Song 9", "B") + file("yt", "Song", "C")
        fun ask(answered: Set<String>, unspent: Int) =
            OwnFileSeeds.toLookUp(pool, { it.startsWith("own:") }, { it in answered }, unspent, Random(3)).map { it.id }
        val first = ask(emptySet(), 0)
        assertEquals(OwnFileSeeds.PER_ROUND, first.toSet().size)
        assertTrue("both artists of the folder", "own:9" in first)
        assertFalse("a YouTube song needs no lookup", "yt" in first)
        assertTrue("nothing asked twice", ask(first.toSet(), 0).none { it in first })
        assertEquals("seeds still to be used: only what is missing", 2, ask(emptySet(), 3).size)
        assertTrue(ask(emptySet(), OwnFileSeeds.PER_ROUND).isEmpty())
    }

    private fun main(path: String) = File("src/main/kotlin/com/music/echo/playback/$path").readText()

    @Test
    fun `the engine seeds from the folder and never from a song it added`() {
        val engine = main("RadioContinuationEngine.kt")
        val context = engine.substringAfter("suspend fun tryContextRadio()").substringBefore("}.getOrElse")
        assertTrue(context.indexOf("prepareOwnFileSeeds(seedGeneration)") in 0 until context.indexOf("if (radioSeedPool.size <= 1)"))
        assertTrue(context.contains("ytId(): String? = radioSeedIdOf(id)"))
        val fallback = engine.substringAfter("fun collectionFallbackSeed(): String? {").substringBefore("suspend fun tryRadio()")
        assertTrue(fallback.contains("collection = collectionSeeds,"))
        assertTrue(fallback.contains("return collectionSeeds.firstOrNull() ?: seedVideoId.takeIf { radioSeedPool.any { it.id == currentMediaId } }"))
    }

    @Test
    fun `faith, style and language are judged against the user's own songs`() {
        val engine = main("RadioContinuationEngine.kt")
        // One file: it is the anchor from the start, so the gate never measures against a filler.
        assertTrue(main("MusicService.kt").contains("radioSeedPool.singleOrNull()?.takeIf { it.id.isLocalMediaId() }"))
        assertTrue(engine.contains("anchor = radioAnchorMetadata ?: currentMediaMetadata,"))
        // The artist's page is studied through the channel the lookup found; the files' tags carry none.
        val study = main("ExactStyleGate.kt").substringAfter("internal fun MusicService.startSeedArtistStudy(").substringBefore("\n}\n")
        assertEquals(3, study.split("let(ownFileSeeds::withChannel)").size)
        val state = OwnFileSeedState().apply { channels["marcos witt"] = "UC1" }
        assertEquals("UC1", state.withChannel(MediaMetadata.Artist("LAx", "Marcos Witt")).id)
        assertEquals("LAy", state.withChannel(MediaMetadata.Artist("LAy", "Otro")).id)
        // Nothing found here reaches the player by itself: the ids are seeds, and every song goes through appendSeed's gate.
        assertFalse(main("OwnFileSeeds.kt").contains("addMediaItem"))
    }
}
