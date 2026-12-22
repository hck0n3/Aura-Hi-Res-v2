package iad1tya.echo.music.playlistimport

import iad1tya.echo.music.models.MediaMetadata
import iad1tya.echo.music.ui.newui.musicRequestChipFixed
import iad1tya.echo.music.ui.newui.musicRequestRefocus
import iad1tya.echo.music.viewmodels.LastMusicRequest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Owner 2026-12-22: «si después de pedir música toco el filtro… la lista tiene que volver a recargarse en base a lo que cambié»;
 * «tiene que funcionar, no tiene que ser placebo»; «que tenga la capacidad de darme las dos opciones siempre». His screen was
 * «David meece» with «Descubrir»: the filter let every song through because he knows the artist.
 */
class MusicRequestRefocusTest {

    private fun song(id: String, artist: String = "David Meece", title: String = "t$id") = MediaMetadata(
        id = id,
        title = title,
        artists = listOf(MediaMetadata.Artist(id = null, name = artist)),
        duration = 180,
    )

    private val knowsEveryone: (MediaMetadata) -> Boolean = { true }

    @Test
    fun `with one artist Descubrir keeps the songs never played, not the same list`() {
        val songs = (1..8).map { song("$it") }
        val played = setOf("1", "2", "3")
        val out = MusicRequestFocusFilter.select(MusicRequestFocus.Discover, songs, knowsEveryone, { it.id in played }, oneArtist = true)
        assertEquals((4..8).map { "$it" }, out.songs.map { it.id })
        assertFalse(out.relaxed)
        // Before: the artist is known, so nothing was «new» and the whole list came back unchanged.
        val before = MusicRequestFocusFilter.select(MusicRequestFocus.Discover, songs, knowsEveryone, { it.id in played })
        assertEquals(songs, before.songs)
        assertTrue(before.relaxed)
    }

    @Test
    fun `with one artist Conocido keeps the songs already played, the most familiar first`() {
        val songs = (1..8).map { song("$it") }
        val played = setOf("2", "5", "6", "7")
        val out = MusicRequestFocusFilter.select(
            MusicRequestFocus.Familiar, songs, knowsEveryone, { it.id in played }, oneArtist = true, familiarity = { if (it.id == "7") 2.0 else 1.0 },
        )
        assertEquals(listOf("7", "2", "5", "6"), out.songs.map { it.id })
        assertFalse(out.relaxed)
    }

    @Test
    fun `the three filters give three different lists for one artist`() {
        val songs = (1..10).map { song("$it") }
        val played = setOf("1", "2", "3", "4", "5")
        fun pick(f: MusicRequestFocus) =
            MusicRequestFocusFilter.select(f, songs, knowsEveryone, { it.id in played }, oneArtist = true).songs.map { it.id }
        val all = pick(MusicRequestFocus.All)
        val familiar = pick(MusicRequestFocus.Familiar)
        val discover = pick(MusicRequestFocus.Discover)
        assertTrue(all != familiar && all != discover && familiar != discover)
        assertTrue(familiar.none { it in discover })
    }

    @Test
    fun `the second option never repeats a song of the first, not even under another id`() {
        val first = listOf(song("a", title = "God Holds The Future"), song("b", title = "Love One Another"))
        val more = listOf(
            song("a"), // same id
            song("x", title = "God Holds The Future"), // same song, another upload
            song("c", title = "We Are the Reason"),
            song("d", title = "We Are the Reason"), // twice in the new list
            song("e", title = "One Small Child"),
        )
        assertEquals(listOf("c", "e"), MusicRequestFocusFilter.distinctFrom(first, more).map { it.id })
    }

    @Test
    fun `changing the filter under a result asks the same request again`() {
        val last = LastMusicRequest("David meece", listOf(song("1")), "MR:1", fillRunning = false, focus = MusicRequestFocus.All, typed = "David meece")
        assertEquals("David meece", musicRequestRefocus(last, working = false, focus = MusicRequestFocus.Discover, field = ""))
        assertEquals("David meece", musicRequestRefocus(last, working = false, focus = MusicRequestFocus.Discover, field = "David meece "))
        assertNull(musicRequestRefocus(last, working = false, focus = MusicRequestFocus.All, field = ""))
        assertNull(musicRequestRefocus(last, working = true, focus = MusicRequestFocus.Discover, field = ""))
        assertNull(musicRequestRefocus(null, working = false, focus = MusicRequestFocus.Discover, field = ""))
        // Another request being typed: the chip only sets the filter for it.
        assertNull(musicRequestRefocus(last, working = false, focus = MusicRequestFocus.Discover, field = "salsa"))
    }

    @Test
    fun `the chip is compared with the chip it was asked with, and words that fix the filter are never asked again`() {
        // «algo diferente» is Discover whatever the chip: the result says Discover, the chip was All.
        val fixed = LastMusicRequest(
            "x", listOf(song("1")), "MR:1", fillRunning = false, focus = MusicRequestFocus.Discover, typed = "algo diferente",
            chip = MusicRequestFocus.All, fixedFocus = true,
        )
        assertNull(musicRequestRefocus(fixed, working = false, focus = MusicRequestFocus.Familiar, field = ""))
        // ...and its chip does not move over that list; with another request typed it sets the filter for it.
        assertTrue(musicRequestChipFixed(fixed, working = false, field = ""))
        assertFalse(musicRequestChipFixed(fixed, working = false, field = "salsa"))
        // A filter that relaxed still counts as the one asked: going back to it asks nothing.
        val asked = LastMusicRequest(
            "x", listOf(song("1")), "MR:1", fillRunning = false, focus = MusicRequestFocus.Discover, typed = "David meece",
            chip = MusicRequestFocus.Discover,
        )
        assertNull(musicRequestRefocus(asked, working = false, focus = MusicRequestFocus.Discover, field = ""))
        assertEquals("David meece", musicRequestRefocus(asked, working = false, focus = MusicRequestFocus.All, field = ""))
    }

    @Test
    fun `every filter selector asks again, also after a search, and the song playing goes on only in its own list`() {
        val sheet = File("src/main/kotlin/com/music/echo/ui/newui/AuraMusicRequest.kt").readText()
        val portada = File("src/main/kotlin/com/music/echo/ui/newui/AuraMusicRequestPortada.kt").readText()
        val tv = File("src/main/kotlin/com/music/echo/ui/tv/TvMusicRequest.kt").readText()
        for (s in listOf(sheet, portada, tv)) {
            // Every tap marks the filter: one that lands before the search shows as Working is asked when it ends.
            assertTrue(s.contains("refocusAfter = true\n") && !s.contains("if (working) refocusAfter = true"))
            assertTrue(s.contains("musicRequestRefocus(last, working, "))
            assertTrue(s.contains("musicRequestRefocus(last, false, mode, prompt)"))
            assertTrue(s.contains("if (!working && refocusAfter) {"))
            // Only over a list that arrived: Cancelar and a request that found nothing ask nothing again.
            assertTrue(s.contains("if (state !is MusicRequestUiState.Ready) {"))
            assertTrue(s.contains("musicRequestChipFixed(last, false, prompt)) mode = last?.chip ?: mode\n                return@LaunchedEffect"))
            assertTrue(s.contains("musicRequestChipFixed(last, working, prompt)) mode = "))
            assertTrue(s.contains("var mode by rememberSaveable { mutableStateOf(last?.chip ?: MusicRequestFocus.All) }"))
        }
        assertTrue(sheet.contains("if (searching && !keepCurrent) {"))
        assertTrue(sheet.contains("?.replaces?.let { musicRequestPlaysList(it, playerConnection.service.currentQueue.contextId) } == true"))
        assertTrue(sheet.contains("?.takeIf { result.replaces?.let { musicRequestPlaysList(it, playerConnection.service.currentQueue.contextId) } == true }"))
        assertTrue(sheet.contains("viewModel.keptAtHead(result.contextId, kept)"))
        assertTrue(sheet.contains("MusicRequestFocusFilter.distinctFrom(listOf(kept), result.songs)"))
        assertTrue(sheet.contains("position = if (current != null) playerConnection.player.currentPosition else 0L,"))
        // A paused song stays paused: the paused state reaches the load itself (a pause() after playQueue is undone by its load).
        // Through PlayerConnection.playQueue (its PLAY_QUEUE log line, row 1594, and every gate of a list started from a screen).
        assertTrue(sheet.contains("playerConnection.playQueue(queue, playWhenReady = current == null || playerConnection.player.playWhenReady)"))
        assertFalse(sheet.contains("playerConnection.service.playQueue("))
        assertFalse(sheet.contains("if (wasPaused) playerConnection.player.pause()"))
        val vm = File("src/main/kotlin/com/music/echo/viewmodels/MusicRequestViewModel.kt").readText()
        assertTrue(vm.contains("val replaces = previous?.takeIf { refined != null || (it.typed == asked && it.chip != focus) }?.contextId"))
        assertTrue(vm.contains("MusicRequestUiState.Ready(produced.name, firstSongs, contextId, replaces = replaces)"))
        assertTrue(vm.contains("chip = chip, fixedFocus = personal != null,"))
        // The song kept at the head never comes back with the background fill.
        assertTrue(vm.contains("MusicRequestFocusFilter.distinctFrom(alreadyPlaying + listOfNotNull(kept), fuller?.songs.orEmpty()"))
    }

    @Test
    fun `a song that does not fit the filter never fills a one-artist queue`() {
        val played = setOf("p1", "p2")
        val isPlayed: (MediaMetadata) -> Boolean = { it.id in played }
        val known: (MediaMetadata) -> Boolean = { true }
        assertTrue(MusicRequestFocusFilter.fits(MusicRequestFocus.Discover, song("n1"), known, isPlayed, oneArtist = true))
        assertFalse(MusicRequestFocusFilter.fits(MusicRequestFocus.Discover, song("p1"), known, isPlayed, oneArtist = true))
        assertTrue(MusicRequestFocusFilter.fits(MusicRequestFocus.Familiar, song("p1"), known, isPlayed, oneArtist = true))
        assertFalse(MusicRequestFocusFilter.fits(MusicRequestFocus.Familiar, song("n1"), known, isPlayed, oneArtist = true))
        val vm = File("src/main/kotlin/com/music/echo/viewmodels/MusicRequestViewModel.kt").readText()
        val fill = vm.substringAfter("private suspend fun fillInBackground(").substringBefore("fun reset()")
        assertTrue(fill.contains("val strict = oneArtist && focus != MusicRequestFocus.All"))
        assertTrue(fill.contains(".filter { !strict || MusicRequestFocusFilter.fits(focus, it, isFamiliar, isPlayed, oneArtist) }"))
        assertTrue(fill.contains("AiPlaylistGenerator.lockedArtistSongs(database, context, prompt, lock)"))
    }

    @Test
    fun `one artist reads the songs everywhere, and its catalogue backs both the filter and the second option`() {
        val vm = File("src/main/kotlin/com/music/echo/viewmodels/MusicRequestViewModel.kt").readText()
        assertTrue(vm.contains("MusicRequestFocusFilter.select(focus, pool, isFamiliar, isPlayed, oneArtist, familiarity)"))
        assertTrue(vm.contains("AiPlaylistGenerator.lockedArtistSongs("))
        assertTrue(vm.contains("args.isFamiliar, args.isPlayed, args.oneArtist, args.familiarity).songs"))
        assertTrue(vm.contains("AiPlaylistGenerator.alternateFallback("))
        assertTrue(vm.contains("if (oneArtist) iad1tya.echo.music.playlistimport.MusicRequestRecents.markServed(firstSongs.map { it.id })"))
        assertTrue(vm.contains("val playedKeysJob = async {\n                runCatching {\n                    database.recentPlayedTitleArtists"))
    }

    @Test
    fun `the catalogue and the radio stay bounded and keep only what is proven to fit`() {
        val gen = File("src/main/kotlin/com/music/echo/playlistimport/AiPlaylistGenerator.kt").readText()
        val locked = gen.substringAfter("suspend fun lockedArtistSongs(").substringBefore("suspend fun alternateFallback(")
        assertTrue(locked.contains("if (intent.eraRange != null || intent.year != null || intent.era != null) return emptyList()"))
        assertTrue(locked.contains("withTimeoutOrNull(ALTERNATE_SOURCE_BUDGET_MS) { iad1tya.echo.music.playback.requestArtistCatalogue(lock) }"))
        assertTrue(locked.contains("MusicRequestIntent.mentionsExcluded(intent,"))
        assertTrue(locked.contains(".sortedBy { MusicRequestRecents.isRecent(it.id) }"))
        val body = gen.substringAfter("suspend fun alternateFallback(").substringBefore("\n    /** The exits every route")
        assertTrue(body.contains("if (lock != null) return lockedArtistSongs(database, context, prompt, lock)"))
        assertTrue(body.contains("if (intent.eraRange != null || intent.year != null || intent.era != null) return emptyList()"))
        assertTrue(body.contains("withTimeoutOrNull(ALTERNATE_SOURCE_BUDGET_MS) {"))
        assertTrue(body.contains("mm.id in o.confirmedIds && ("))
        assertTrue(body.contains("!intent.christian ||"))
        assertTrue(body.contains("GenreLane.isChristianGenre(it)"))
        assertTrue(body.contains("if (context == null) return emptyList()"))
        assertTrue(body.contains("return finished(database, context, prompt, checked)"))
    }
}
