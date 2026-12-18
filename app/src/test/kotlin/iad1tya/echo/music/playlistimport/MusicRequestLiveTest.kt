package iad1tya.echo.music.playlistimport

import iad1tya.echo.music.models.MediaMetadata
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** Owner 2026-12-18 (a user asked for nothing live and got more live): «Pedir música» reads «en vivo» and its refusals. */
class MusicRequestLiveTest {

    private fun song(id: String, title: String, album: String? = null) = MediaMetadata(
        id = id,
        title = title,
        artists = listOf(MediaMetadata.Artist(id = null, name = "A")),
        duration = 180,
        album = album?.let { MediaMetadata.Album(id = "al$id", title = it) },
    )

    @Test
    fun `refusing live is read however it is said, and its words leave the search`() {
        assertEquals(MusicRequestLive.Pref.NO_LIVE, MusicRequestLive.preference("no quiero nada en vivo"))
        assertEquals("música", MusicRequestLive.searchPrompt("no quiero nada en vivo"))
        assertEquals(MusicRequestLive.Pref.NO_LIVE, MusicRequestLive.preference("pon salsa pero nada en vivo"))
        assertEquals("pon salsa", MusicRequestLive.searchPrompt("pon salsa pero nada en vivo"))
        assertEquals("bachata", MusicRequestLive.searchPrompt("bachata sin canciones en vivo"))
        assertEquals(MusicRequestLive.Pref.NO_LIVE, MusicRequestLive.preference("música que no sea en vivo"))
        assertEquals(MusicRequestLive.Pref.NO_LIVE, MusicRequestLive.preference("merengue versiones de estudio"))
        assertEquals("merengue", MusicRequestLive.searchPrompt("merengue versiones de estudio"))
        assertEquals(MusicRequestLive.Pref.NO_LIVE, MusicRequestLive.preference("rock nada de vivo"))
    }

    @Test
    fun `every way of saying no is read, a no after the live words too`() {
        for (p in listOf(
            "salsa ninguna en vivo", "merengue en vivo no", "bachata, en vivo tampoco", "rock en vivo para nada",
            "pon salsa y que no haya nada en vivo", "evita las canciones en vivo", "odio las versiones en vivo",
            "don't play live songs", "rock but no live songs", "pop without live versions",
        )) assertEquals(p, MusicRequestLive.Pref.NO_LIVE, MusicRequestLive.preference(p))
        assertEquals("salsa", MusicRequestLive.searchPrompt("salsa en vivo no"))
        assertEquals("pon salsa", MusicRequestLive.searchPrompt("pon salsa y que no haya nada en vivo"))
        assertEquals("bachata", MusicRequestLive.searchPrompt("bachata, en vivo tampoco"))
    }

    @Test
    fun `a negation of something else is not a refusal of live, and titles stay as said`() {
        assertEquals(MusicRequestLive.Pref.LIVE, MusicRequestLive.preference("sin reggaeton salsa en vivo"))
        assertEquals("sin reggaeton salsa en vivo", MusicRequestLive.searchPrompt("sin reggaeton salsa en vivo"))
        assertNull(MusicRequestLive.preference("pon Ya No Vivo Por Vivir"))
        assertNull(MusicRequestLive.preference("pon Sin Ti No Vivo"))
        assertNull(MusicRequestLive.preference("Concierto de Aranjuez"))
        assertNull(MusicRequestLive.preference("Oasis Live Forever"))
        assertEquals(MusicRequestLive.Pref.LIVE, MusicRequestLive.preference("pon Jamás en vivo"))
        assertEquals(MusicRequestLive.Pref.LIVE, MusicRequestLive.preference("salsa en vivo no solo de Marc Anthony"))
        assertEquals(MusicRequestLive.Pref.LIVE, MusicRequestLive.preference("nada de eso quiero canciones en vivo"))
    }

    @Test
    fun `asking for live keeps the words, titles are not read as a wish`() {
        assertEquals(MusicRequestLive.Pref.LIVE, MusicRequestLive.preference("salsa en vivo"))
        assertEquals("salsa en vivo", MusicRequestLive.searchPrompt("salsa en vivo"))
        assertEquals(MusicRequestLive.Pref.LIVE, MusicRequestLive.preference("quiero canciones en vivo y nada de reggaeton"))
        assertEquals(MusicRequestLive.Pref.LIVE, MusicRequestLive.preference("rock live"))
        assertNull(MusicRequestLive.preference("pon Vivo de Luis Fonsi"))
        assertNull(MusicRequestLive.preference("pon Live and Let Die"))
        assertNull("study music is not studio", MusicRequestLive.preference("música de estudio"))
        assertNull(MusicRequestLive.preference("salsa romántica"))
    }

    @Test
    fun `no live drops every live recording, live keeps only them when there are enough`() {
        val list = listOf(song("1", "Uno"), song("2", "Dos (En Vivo)"), song("3", "Tres", "Live at Wembley"), song("4", "Cuatro"))
        assertEquals(listOf("1", "4"), MusicRequestLive.apply(MusicRequestLive.Pref.NO_LIVE, list).map { it.id })
        assertEquals(listOf("2", "3"), MusicRequestLive.apply(MusicRequestLive.Pref.LIVE, list).map { it.id })
        // Owner 2026-12-18 («que todas las respuestas sean asertivas a lo que pido»): live only, never studio as filler.
        assertEquals(listOf("2"), MusicRequestLive.apply(MusicRequestLive.Pref.LIVE, list.filter { it.id != "3" }).map { it.id })
        assertEquals(list, MusicRequestLive.apply(null, list))
    }

    @Test
    fun `the request and the infinite queue are wired`() {
        val root = generateSequence(File("").absoluteFile) { it.parentFile }.first { File(it, "app/src/main").isDirectory }
        val gen = File(root, "app/src/main/kotlin/com/music/echo/playlistimport/AiPlaylistGenerator.kt").readText()
        assertTrue(gen.contains("database, MusicRequestLive.searchPrompt(prompt), count,"))
        assertTrue(gen.contains("val kept = MusicRequestLive.apply(live, voiced)"))
        val svc = File(root, "app/src/main/kotlin/com/music/echo/playback/MusicService.kt").readText()
        assertTrue(svc.contains("if (trackChanged && mediaItem != null) noteLiveListen(mediaItem)"))
        assertTrue(svc.contains("val liveMode = if (strictNoRepeat) iad1tya.echo.music.reco.LiveVersion.modeOf(recentLiveListens) else null"))
        assertTrue(svc.contains("val kept = iad1tya.echo.music.reco.LiveVersion.keep(liveMode, all) { it.isLiveRecording() }"))
        assertTrue(svc.contains("recentLiveListens = emptyList() // Row 1692"))
        assertTrue(svc.contains("val tappedMode = if (laneStatus.items[split - 1].isLiveRecording())"))
    }
}
