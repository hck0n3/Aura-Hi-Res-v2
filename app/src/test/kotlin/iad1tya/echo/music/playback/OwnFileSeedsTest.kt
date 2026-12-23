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
    fun `a namesake or another artist is never a seed`() {
        val song = wanted("Renuévame", "Marcos Witt")
        val secular = hit("secular", "Renuévame", "Otro Cantante")
        val sameName = hit("name", "Gracias", "Marcos Witt")
        assertNull(OwnFileSeeds.pick(song, listOf(secular, sameName)))
        assertNull(OwnFileSeeds.pick(song, listOf(hit("gone", "Renuévame", "Marcos Witt", unavailable = true))))
        assertEquals("only the very last source may guess, by the artist's name", "name", OwnFileSeeds.guess(song, listOf(secular, sameName))?.id)
        assertNull(OwnFileSeeds.guess(song, listOf(secular)))
    }

    @Test
    fun `a file with no artist tag is read from its name`() {
        val named = OwnFileSeeds.named(file("f", "03 - Marcos Witt - Renuévame", unknown), unknown)
        assertEquals("Renuévame", named.title)
        assertEquals("Marcos Witt", named.artists.single().name)
        assertEquals("f", named.id)
        val tagged = file("f", "Uno - Dos", "Marcos Witt")
        assertEquals("tags win over the file's name", tagged, OwnFileSeeds.named(tagged, unknown))
        assertNull(OwnFileSeeds.wanted(file("f", "03 - Renuévame", unknown), unknown))
        assertNull(OwnFileSeeds.wanted(file("f", "Track 01", unknown), unknown))
    }

    @Test
    fun `each batch looks up the playing file and a few not answered yet, one per artist first`() {
        val pool = (1..8).map { file("own:$it", "Song $it", "A") } + file("own:9", "Song 9", "B") + file("yt", "Song", "C")
        fun ask(answered: Set<String>, unspent: Int, playing: String = "yt") =
            OwnFileSeeds.toLookUp(file(playing, "x", "A"), pool, { it.startsWith("own:") }, { it in answered }, unspent, Random(3)).map { it.id }
        val first = ask(emptySet(), 0)
        assertEquals(OwnFileSeeds.PER_ROUND, first.toSet().size)
        assertTrue("both artists of the folder", "own:9" in first)
        assertFalse("a YouTube song needs no lookup", "yt" in first)
        assertTrue("nothing asked twice", ask(first.toSet(), 0).none { it in first })
        assertEquals("seeds still to be used: only what is missing", 2, ask(emptySet(), 3).size)
        assertTrue(ask(emptySet(), OwnFileSeeds.PER_ROUND).isEmpty())
        assertEquals("own:8", ask(emptySet(), 0, playing = "own:8").first())
        assertEquals(listOf("own:8"), ask(emptySet(), OwnFileSeeds.PER_ROUND, playing = "own:8"))
    }

    @Test
    fun `a title that is still the file's name says the song`() {
        assertEquals("Al Corazon", wanted("Baby_Nory_-_Al_Corazon", "Baby Nory").title)
        assertEquals("Con Calma", wanted("01. Baby Nory Feat Alex Zurdo - Con Calma", "Baby Nory").title)
        assertEquals("Al Corazón", wanted("Al Corazón - Baby Nory (Video Oficial)", "Baby Nory").title)
        assertEquals("a real title stays", "Uno - Dos", wanted("Uno - Dos", "Baby Nory").title)
        assertEquals("same", OwnFileSeeds.pick(wanted("Baby_Nory_-_Al_Corazon", "Baby Nory"), listOf(hit("same", "Al Corazón", "Baby Nory")))?.id)
        assertEquals("Baby Nory", OwnFileSeeds.named(file("f", "Baby_Nory_-_Al_Corazon", unknown), unknown).artists.single().name)
    }

    @Test
    fun `the file and its streaming copy are one song for the no-repeat memory`() {
        fun key(title: String, artist: String = "Baby Nory") = OwnFileSeeds.asSong(file("own:1", title, artist), unknown).let { NoRepeatKey.queueOf(it.title, it.artists.first().name) }
        val song = NoRepeatKey.queueOf("Al Corazón", "Baby Nory")
        listOf(
            "Baby_Nory_-_Al_Corazon", "01 - Al Corazon", "01. Al Corazon", "Al Corazon - Baby Nory", "Baby Nory Feat Ale - Al Corazon",
            "Baby Nory Al Corazon", "Baby Nory - Al Corazon", "Al_Corazon", "Al Corazon - Baby Nory (Video Oficial)",
            "Al Corazon - Baby Nory Feat Ale", "Baby_Nory__Noriel_-_Al_Corazon",
        ).forEach { assertEquals(it, song, key(it)) }
        assertEquals("a song named after its singer keeps its name", "barak|barak", key("Barak", "Barak"))
        assertTrue(key("24/7") != key("7"))
        assertEquals("a number is a name too", key("505"), key("505 - Live at the Royal Albert Hall"))
        assertEquals("track 12, not a song named 12", key("Al Corazon En Vivo"), key("12 - Al Corazon En Vivo"))
        assertEquals("a streaming title is never read as a file", "505|babynory", NoRepeatKey.queueOf("505 - Live", "Baby Nory"))
        val service = main("MusicService.kt")
        assertEquals("both keys", 2, service.split("val md = metadata?.let { asSong(it) } ?: return null").size - 1)
        assertTrue(service.contains("if (m?.id?.isLocalMediaId() == true) mi.dedupKeyOrNull() else it"))
    }

    @Test
    fun `own files of one singer go on with that singer, found on YouTube or not`() {
        fun singer(playing: MediaMetadata, pool: List<MediaMetadata>, any: Boolean = false) =
            OwnFileSeeds.singer(playing, pool, { it.startsWith("own:") }, unknown, any)
        val nory = file("own:1", "Baby_Nory__Noriel_Tema", "Baby Nory")
        val dile = nory.copy(id = "own:2", artists = listOf("Niko Eme", "El Leo Pa", "BABY NORY").map { MediaMetadata.Artist("LA$it", it) })
        val other = file("own:3", "Otra", "Marcos Witt")
        assertEquals("Baby Nory", singer(nory, listOf(nory)))
        assertEquals("the list was not kept", "Baby Nory", singer(nory, emptyList()))
        assertEquals("the singer every song shares", "Baby Nory", singer(nory, listOf(nory, dile)))
        assertEquals("BABY NORY", singer(dile, listOf(nory, dile)))
        assertEquals("a song the queue added changes nothing", "Baby Nory", singer(file("yt", "x", "Otro"), listOf(nory)))
        assertEquals("Baby Nory", singer(nory.copy(artists = listOf(MediaMetadata.Artist("LA", "Baby_Nory Feat. Alex Zurdo"))), emptyList()))
        assertNull("a compilation's label is nobody", singer(nory.copy(artists = listOf(MediaMetadata.Artist("LA", "Various Artists"))), emptyList(), any = true))
        assertNull("a mixed folder keeps its mix", singer(other, listOf(nory, dile, other)))
        assertEquals("until nothing else is found", "Marcos Witt", singer(other, listOf(nory, dile, other), any = true))
        assertNull(singer(file("yt", "x", "Otro"), emptyList()))
        assertNull(singer(file("own:4", "Track 01", unknown), emptyList(), any = true))
    }

    @Test
    fun `the queue of a cloud song asks for its singer before it may stop`() {
        val engine = main("RadioContinuationEngine.kt")
        val context = engine.substringAfter("suspend fun tryContextRadio()").substringBefore("}.getOrElse")
        assertTrue("one song too", context.indexOf("if (tryOwnFileSinger()) return") in 0 until context.indexOf("if (radioSeedPool.size <= 1)"))
        val source = engine.substringAfter("suspend fun tryOwnFileSinger(").substringBefore("}.getOrElse")
        assertTrue("his own files first", source.indexOf("var landed = land(own)") in 0 until source.indexOf("ownFileSingerSongs("))
        assertTrue("through the gate, never straight to the player", source.contains(".any { appendSeed(it, fill = false) }"))
        assertTrue("a radio keeps its song", source.contains("(radioSeedPool.isEmpty() && radioAnchorId != null)"))
        val files = main("OwnFileSeeds.kt").substringAfter("suspend fun MusicService.ownFilesOf(").substringBefore("\n}\n")
        assertTrue("no song of a disconnected cloud", files.contains("r in unasked || CloudStreams.answers(r) == true"))
        assertTrue("a cloud nobody asked gives two at most", files.contains("sure.ifEmpty { unsure.take(UNPROVEN_FILES) }"))
        val cloud = File("src/main/kotlin/com/music/echo/cloud/CloudStreams.kt").readText()
        assertTrue(cloud.contains("if (it == CloudFailure.RECONNECT || it == CloudFailure.DENIED) answering[record.remote] = false"))
        assertTrue("a page found by name alone never judges the singer", main("OwnFileSeeds.kt").contains("CloudStreamingLink.artistId(name)?.also { state.pages[key] = it }"))
        assertTrue("a respelled singer keeps the page", main("OwnFileSeeds.kt").contains("channels[RelatedRelevance.fold(artist.name)]"))
        assertTrue(engine.indexOf("tryOwnFileSinger(any = true)") in 0 until engine.indexOf("R.string.smart_queue_no_new_songs"))
    }

    private fun main(path: String) = File("src/main/kotlin/com/music/echo/playback/$path").readText()

    @Test
    fun `the engine seeds from the folder and never from a song it added`() {
        val engine = main("RadioContinuationEngine.kt")
        val context = engine.substringAfter("suspend fun tryContextRadio()").substringBefore("}.getOrElse")
        assertTrue(context.indexOf("prepareOwnFileSeeds(currentMediaMetadata, seedGeneration)") in 0 until context.indexOf("if (radioSeedPool.size <= 1)"))
        assertTrue(context.contains("ytId(): String? = radioSeedIdOf(id)"))
        val fallback = engine.substringAfter("fun collectionFallbackSeed(): String? {").substringBefore("suspend fun tryRadio()")
        assertTrue(fallback.contains("collection = collectionSeeds,"))
        // Also a one-song folder with no match: nothing, never the filler playing now.
        assertTrue(fallback.contains("if (radioAnchorId == null && collectionSeeds.size <= 1 && radioSeedPool.any { it.id.isLocalMediaId() }) {\n                return collectionSeeds.firstOrNull()\n"))
        // The unchecked first answer no longer seeds an own file; a guess is left to the last source, behind the gate.
        val seed = engine.substringAfter("val seedVideoId: String? =").substringBefore("val artistText")
        assertTrue(seed.contains("} else if (currentMediaId.isLocalMediaId()) {\n                radioSeedIdOf(currentMediaId)\n"))
        assertEquals(2, engine.split("ownFileSeeds.guesses").size)
        val last = engine.substringAfter("suspend fun tryYouTubeAutoplay(level: Int)").substringBefore("}.getOrElse")
        assertTrue("a sure song of the folder before the guess", last.contains("radioSeed = collectionFallbackSeed() ?: ownFileSeeds.guesses[currentMediaId]"))
    }

    @Test
    fun `faith, style and language are judged against the user's own songs`() {
        val engine = main("RadioContinuationEngine.kt")
        // One file: it is the anchor from the start, so the gate never measures against a filler.
        assertTrue(main("MusicService.kt").contains("radioSeedPool.singleOrNull()?.takeIf { it.id.isLocalMediaId() }"))
        assertTrue(engine.contains("anchor = radioAnchorMetadata ?: currentMediaMetadata,"))
        assertTrue("the next pages too", main("MusicService.kt").contains("val anchorMeta = radioAnchorMetadata\n"))
        // The artist's page is studied through the channel the lookup found; the files' tags carry none.
        val gate = main("ExactStyleGate.kt")
        assertTrue(gate.contains("seedArtists = pool.mapNotNull { it.artists.firstOrNull()?.let(ownFileSeeds::withChannel) }"))
        assertTrue(gate.contains("seedArtists = anchor.artists.map(ownFileSeeds::withChannel)"))
        // A file named «Artist - Title» is judged by that artist in every collection the gate reads.
        assertEquals(4, main("MusicService.kt").split("ownFilesNamed(").size)
        val study = gate.substringAfter("internal fun MusicService.startSeedArtistStudy(").substringBefore("\n}\n")
        assertEquals(3, study.split("let(ownFileSeeds::withChannel)").size)
        val state = OwnFileSeedState().apply { channels["marcos witt"] = "UC1" }
        assertEquals("UC1", state.withChannel(MediaMetadata.Artist("LAx", "Marcos Witt")).id)
        assertEquals("LAy", state.withChannel(MediaMetadata.Artist("LAy", "Otro")).id)
        // The channel comes only from the same song, never from a namesake; and the YouTube copy of a song just heard is never «new».
        val seeds = main("OwnFileSeeds.kt")
        assertTrue(seeds.indexOf("state.channels[") in seeds.indexOf("if (same != null)") until seeds.indexOf("OwnFileSeeds.guess(wanted"))
        assertTrue(seeds.contains("sessionPlayedIds.addAll(own.mapNotNull { radioSeedIdOf(it.id) })"))
        // Nothing found here reaches the player by itself: the ids are seeds, and every song goes through appendSeed's gate.
        assertFalse(main("OwnFileSeeds.kt").contains("addMediaItem"))
    }
}
