package iad1tya.echo.music.reco

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** Answers as labs.api.listenbrainz.org gave them on 2026-12-20 (trimmed). */
class ListenBrainzTracksTest {
    @Test
    fun `only this very song by this very artist is taken from the search, not its covers`() {
        val body = """[{"recording_name":"Ella Baila Sola","recording_mbid":"38c6","artist_credit_name":"Peso Pluma"},""" +
            """{"recording_name":"Ella baila sola","recording_mbid":"7bd7","artist_credit_name":"Eslabón Armado × Peso Pluma"},""" +
            """{"recording_name":"Ella Baila Sola (8-Bit Eslabon Armado & Peso Pluma Emulation)","recording_mbid":"be08","artist_credit_name":"8-Bit Arcade"},""" +
            """{"recording_name":"Ella Baila Sola (piano Rendition of Eslabon Armado, Peso Pluma)","recording_mbid":"19d5","artist_credit_name":"The Lullabeats"}]"""
        assertEquals(listOf("38c6", "7bd7"), ListenBrainzTracks.pickMbids(body, "Peso Pluma", "Ella Baila Sola"))
        assertEquals(listOf("7bd7"), ListenBrainzTracks.pickMbids(body, "Eslabon Armado", "Ella baila sola"))
        assertEquals(emptyList<String>(), ListenBrainzTracks.pickMbids(body, "Pluma Peso", "Ella Baila Sola"))
        assertNull(ListenBrainzTracks.pickMbids("<html>400</html>", "Peso Pluma", "Ella Baila Sola"))
    }

    @Test
    fun `similar songs come in the answer's order, without repeats, and a broken answer is a failure`() {
        val body = """[{"recording_name":"Darte un beso","artist_credit_name":"Prince Royce","score":71},""" +
            """{"recording_name":"Bailando","artist_credit_name":"Enrique Iglesias feat. Descemer Bueno & Gente de Zona","score":44},""" +
            """{"recording_name":"Darte Un Beso","artist_credit_name":"Prince Royce","score":10},{"recording_name":"","artist_credit_name":"X"}]"""
        val tracks = ListenBrainzTracks.parseSimilar(body)!!
        assertEquals(listOf("Darte un beso", "Bailando"), tracks.map { it.title })
        assertEquals(emptyList<ListenBrainzTracks.Track>(), ListenBrainzTracks.parseSimilar("[]"))
        assertNull(ListenBrainzTracks.parseSimilar("""{"code":429}"""))
    }

    @Test
    fun `a credit names an artist only by whole words, accents and case aside`() {
        assertTrue(ListenBrainzTracks.creditNames("Enrique Iglesias feat. Descemer Bueno & Gente de Zona", "Gente De Zona"))
        assertTrue(ListenBrainzTracks.creditNames("Eslabón Armado × Peso Pluma", "eslabon armado"))
        assertFalse(ListenBrainzTracks.creditNames("Prince Royce", "Prince"+"ss"))
        assertFalse(ListenBrainzTracks.creditNames("Aventura", "Ventura"))
        assertEquals("propuesta indecente", ListenBrainzTracks.norm("Propuesta Indecente (Remastered)"))
    }

    @Test
    fun `Aura's half asks for the anchor's similar songs, other artists only, and weaves them with similar artists`() {
        val own = src("playback/AuraOwnCandidates.kt")
        assertTrue(own.contains("ListenBrainzTracks.similarTo(seeds.first(), seedTitle)"))
        assertTrue(own.contains("seeds.none { ListenBrainzTracks.creditNames(t.artist, it) }"))
        assertTrue(own.contains("AuraCandidates.interleave(trackSongs, byArtist) { it.mediaId }.take(target)"))
        assertTrue("the anchor is the song whose artists the batch follows", own.contains("listOfNotNull(radioAnchorMetadata, player.currentMetadata)"))
        assertTrue("the list goes on past its first songs", own.contains("eligibleTracks().filter { it.key !in AuraOwnState.songByTrack }.take(TRACK_SEARCHES)"))
        assertTrue("off the main thread", own.contains("withContext(Dispatchers.IO) { auraOwnSongs(seeds, seedTitle, theirs, wait, stats) }"))
        val service = src("playback/MusicService.kt")
        assertTrue("a tapped song's woven songs count as Aura's", service.contains("smartLiftFlags[mi.mediaId] = SmartLift(auraBit, 0L, -1, 0, false)") && service.contains("if (queue.isSongRadio) initialStatus.items.forEach { mi ->"))
    }

    @Test
    fun `row 1712 - a stored answer reads back, tabs and line breaks in names never break it`() {
        val tracks = listOf(ListenBrainzTracks.Track("Juan\tLuis", "Ojalá\nque llueva"), ListenBrainzTracks.Track("Aventura", "Obsesión"))
        val back = ListenBrainzTracks.decode(ListenBrainzTracks.encode(42L, tracks))!!
        assertEquals(42L, back.first)
        assertEquals(listOf(ListenBrainzTracks.Track("Juan Luis", "Ojalá que llueva"), tracks[1]), back.second)
        assertEquals(42L to emptyList<ListenBrainzTracks.Track>(), ListenBrainzTracks.decode(ListenBrainzTracks.encode(42L, emptyList())))
        assertNull(ListenBrainzTracks.decode("not a time"))
    }

    @Test
    fun `row 1712 - the queue reads the phone first, asks ListenBrainz only once, and the store is history`() {
        val own = src("playback/AuraOwnCandidates.kt")
        val ask = own.substringAfter("val clearedBefore = ListenBrainzTracks.clears")
        assertTrue(ask.contains("ListenBrainzTracks.stored(this@auraOwnSongs, anchorKey) { !paused && ListenBrainzTracks.clears == clearedBefore }"))
        assertTrue(ask.contains("val found = kept ?: ListenBrainzTracks.similarTo(seeds.first(), seedTitle)"))
        // fresh review: never paused history, never an empty answer, nothing kept after a clear that ran meanwhile
        assertTrue(ask.contains("if (kept == null && !found.isNullOrEmpty() && ListenBrainzTracks.clears == clearedBefore && !paused) {"))
        assertTrue(ask.contains("runCatching { ListenBrainzTracks.store(this@auraOwnSongs, anchorKey, found) }"))
        assertTrue(ask.contains("if (ListenBrainzTracks.clears == clearedBefore) synchronized(AuraOwnState) {"))
        assertTrue(ask.contains("if (ListenBrainzTracks.clears == clearedBefore) {\n                            synchronized(AuraOwnState) { AuraOwnState.songByTrack[t.key]"))
        assertTrue(src("reco/ListenBrainzTracks.kt").contains("iad1tya.echo.music.playback.AuraOwnState.clearSimilar()"))
        assertTrue(own.contains("similarByAnchor.clear()"))
        assertTrue("inside the IO search", own.substringBefore("val kept = runCatching").contains("searches += scope.launch(Dispatchers.IO + SilentHandler) {"))
        val tracks = src("reco/ListenBrainzTracks.kt")
        assertTrue("guest mode keeps its own", tracks.contains("iad1tya.echo.music.utils.GuestProfile.prefsName(PREFS), Context.MODE_PRIVATE,"))
        assertTrue(src("ui/screens/settings/PrivacySettings.kt").contains("iad1tya.echo.music.reco.ListenBrainzTracks.clear(context)"))
        assertTrue("listenbrainz_similar_tracks" in iad1tya.echo.music.backup.LearnedBackup.PREFS)
    }

    private fun src(path: String): String {
        val root = generateSequence(File("").absoluteFile) { it.parentFile }.first { File(it, "app/src/main").isDirectory }
        return File(root, "app/src/main/kotlin/com/music/echo/$path").readText()
    }
}
