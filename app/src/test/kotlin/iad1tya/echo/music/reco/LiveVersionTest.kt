package iad1tya.echo.music.reco

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Owner 2026-12-18: live or studio, and the infinite queue follows what is being played. */
class LiveVersionTest {

    @Test
    fun `live recordings are told by their title or album, an English live only where it names a version`() {
        assertTrue(LiveVersion.isLive("Vivir Mi Vida (En Vivo)", null))
        assertTrue(LiveVersion.isLive("Hello - Live at the BBC", null))
        assertTrue(LiveVersion.isLive("Ai Se Eu Te Pego - Ao Vivo", null))
        assertTrue(LiveVersion.isLive("Song", "Live at Wembley"))
        assertTrue(LiveVersion.isLive("Rayando el Sol", "MTV Unplugged"))
        assertTrue(LiveVersion.isLive("Tema [Live]", null))
        assertFalse(LiveVersion.isLive("Live Your Life", null))
        assertFalse(LiveVersion.isLive("Live and Let Die", "Red Rose Speedway"))
        assertFalse(LiveVersion.isLive("Vivo", "Vida"))
        assertFalse(LiveVersion.isLive("Despacito", null))
        assertFalse(LiveVersion.isLive("Oasis - Live Forever", null))
        assertFalse(LiveVersion.isLive("Doll Parts", "Live Through This"))
        assertTrue(LiveVersion.isLive("Tu Amor (Directo)", null))
        assertTrue(LiveVersion.isLive("Song - Live", null))
    }

    @Test
    fun `the last songs played decide the mode`() {
        assertNull(LiveVersion.modeOf(emptyList()))
        assertEquals(LiveVersion.Mode.STUDIO, LiveVersion.modeOf(listOf(false)))
        assertEquals(LiveVersion.Mode.LIVE, LiveVersion.modeOf(listOf(true)))
        assertEquals(LiveVersion.Mode.LIVE, LiveVersion.modeOf(listOf(false, true, true)))
        assertEquals(LiveVersion.Mode.STUDIO, LiveVersion.modeOf(listOf(true, true, true, false, false)))
    }

    @Test
    fun `studio keeps no live song, live keeps only live ones when there are enough`() {
        val songs = listOf("a" to false, "b" to true, "c" to false, "d" to true)
        val live: (Pair<String, Boolean>) -> Boolean = { it.second }
        assertEquals(listOf("a", "c"), LiveVersion.keep(LiveVersion.Mode.STUDIO, songs, live).map { it.first })
        assertEquals(listOf("b", "d"), LiveVersion.keep(LiveVersion.Mode.LIVE, songs, live).map { it.first })
        assertEquals("one live song is not enough to follow", listOf("a", "b", "c"),
            LiveVersion.keep(LiveVersion.Mode.LIVE, songs.take(3), live).map { it.first })
        assertEquals(songs, LiveVersion.keep(null, songs, live))
    }
}
