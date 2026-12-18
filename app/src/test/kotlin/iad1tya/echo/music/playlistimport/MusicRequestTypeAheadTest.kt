package iad1tya.echo.music.playlistimport

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Owner 2026-12-18: «Pedir música» suggests artists and songs for the name being typed, then lets the context follow. */
class MusicRequestTypeAheadTest {
    private fun frag(text: String, picked: Int = 0) = MusicRequestTypeAhead.fragment(text, picked)?.text

    @Test
    fun `the name after the last joining word is the one typed`() {
        assertEquals("David Me", frag("música en vivo de David Me"))
        assertEquals("marc an", frag("salsa de marc an"))
        assertEquals("rome", frag("algo como rome"))
        assertEquals("Prince Ro", frag("Romeo y Prince Ro"))
        assertEquals("marc an", frag("marc an"))
        assertEquals("redimi", frag("pon redimi"))
    }

    @Test
    fun `nothing while the last word is closed or too short, or a long phrase has no name in it`() {
        assertNull(frag(""))
        assertNull(frag("salsa de marc "))
        assertNull(frag("salsa de m"))
        assertNull(frag("algo tranquilo para estudiar"))
        assertNull(frag("pon canciones"))
    }

    @Test
    fun `after a pick the context typed is left alone until a new joining word`() {
        val picked = "salsa de Marc Anthony "
        assertNull(frag(picked + "en vivo", picked.length))
        assertNull(frag(picked + "para bailar", picked.length))
        assertEquals("Romeo", frag(picked + "y Romeo", picked.length))
    }

    @Test
    fun `a pick replaces the typed name and leaves a space for the context`() {
        val text = "música en vivo de david me"
        val f = MusicRequestTypeAhead.fragment(text, 0)!!
        assertEquals("música en vivo de David Meece ", MusicRequestTypeAhead.insert(text, f, "David Meece"))
    }
}
