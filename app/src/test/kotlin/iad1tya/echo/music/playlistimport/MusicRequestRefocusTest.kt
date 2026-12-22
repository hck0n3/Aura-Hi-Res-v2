package iad1tya.echo.music.playlistimport

import iad1tya.echo.music.models.MediaMetadata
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
            MusicRequestFocus.Familiar, songs, knowsEveryone, { it.id in played }, { if (it.id == "7") 2.0 else 1.0 }, oneArtist = true,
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
        assertEquals("David meece", musicRequestRefocus(last, working = false, focus = MusicRequestFocus.Discover))
        assertNull(musicRequestRefocus(last, working = false, focus = MusicRequestFocus.All))
        assertNull(musicRequestRefocus(last, working = true, focus = MusicRequestFocus.Discover))
        assertNull(musicRequestRefocus(null, working = false, focus = MusicRequestFocus.Discover))
    }

    @Test
    fun `every filter selector asks again, and the song playing goes on`() {
        val sheet = File("src/main/kotlin/com/music/echo/ui/newui/AuraMusicRequest.kt").readText()
        val portada = File("src/main/kotlin/com/music/echo/ui/newui/AuraMusicRequestPortada.kt").readText()
        val tv = File("src/main/kotlin/com/music/echo/ui/tv/TvMusicRequest.kt").readText()
        for (s in listOf(sheet, portada, tv)) assertTrue(s.contains("musicRequestRefocus(last, working,"))
        assertTrue(sheet.contains("if (searching && !keepCurrent) {"))
        assertTrue(sheet.contains("val current = playerConnection.player.currentMediaItem?.takeIf { result.keepCurrent }"))
        assertTrue(sheet.contains("position = if (current != null) playerConnection.player.currentPosition else 0L,"))
        val vm = File("src/main/kotlin/com/music/echo/viewmodels/MusicRequestViewModel.kt").readText()
        assertTrue(vm.contains("val refocus = _last.value?.let { it.typed == typed.trim() && it.focus != focus } == true"))
        assertTrue(vm.contains("MusicRequestUiState.Ready(produced.name, firstSongs, contextId, keepCurrent = refocus)"))
    }

    @Test
    fun `one artist reads the songs everywhere, and its catalogue backs both the filter and the second option`() {
        val vm = File("src/main/kotlin/com/music/echo/viewmodels/MusicRequestViewModel.kt").readText()
        assertTrue(vm.contains("MusicRequestFocusFilter.select(focus, pool, isFamiliar, isPlayed, familiarity, oneArtist)"))
        assertTrue(vm.contains("AiPlaylistGenerator.lockedArtistSongs("))
        assertTrue(vm.contains("isFamiliar, isPlayed, familiarity, oneArtist)"))
        assertTrue(vm.contains("args.isFamiliar, args.isPlayed, args.familiarity, args.oneArtist).songs"))
        assertTrue(vm.contains("AiPlaylistGenerator.alternateFallback("))
        assertTrue(vm.contains("if (focus == MusicRequestFocus.All) emptySet() else {\n                runCatching {\n                    database.recentPlayedTitleArtists"))
    }

    @Test
    fun `the radio behind the second option keeps only what is proven to fit a checkable request`() {
        val gen = File("src/main/kotlin/com/music/echo/playlistimport/AiPlaylistGenerator.kt").readText()
        val body = gen.substringAfter("suspend fun alternateFallback(").substringBefore("\n    /** The exits every route")
        assertTrue(body.contains("if (lock != null) return lockedArtistSongs(database, context, prompt, lock)"))
        assertTrue(body.contains("radio.filter { it.id in o.confirmedIds }"))
        assertTrue(body.contains("if (context == null) return emptyList()"))
        assertTrue(body.contains("return finished(database, context, prompt, checked)"))
    }
}
