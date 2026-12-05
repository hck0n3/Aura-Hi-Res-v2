package iad1tya.echo.music.playlistimport

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * Owner (2026-12-05): «la función de pedir música sin IA… quiero que actúe como si tuviera IA activada». A request about the
 * LISTENER («lo que más escucho», «algo diferente») is answered from the phone's own history, not searched as a song title.
 */
class MusicRequestPersonalTest {

    @Test
    fun `what the listener plays most is a personal request`() {
        assertEquals(MusicRequestPersonal.Kind.MOST_PLAYED, MusicRequestPersonal.parse("pon lo que más escucho"))
        assertEquals(MusicRequestPersonal.Kind.MOST_PLAYED, MusicRequestPersonal.parse("mis favoritas"))
        assertEquals(MusicRequestPersonal.Kind.MOST_PLAYED, MusicRequestPersonal.parse("my favorites"))
    }

    @Test
    fun `something different or never heard is a discover request`() {
        assertEquals(MusicRequestPersonal.Kind.DISCOVER, MusicRequestPersonal.parse("algo diferente a lo que siempre escucho"))
        assertEquals(MusicRequestPersonal.Kind.DISCOVER, MusicRequestPersonal.parse("algo que no haya escuchado"))
        assertEquals(MusicRequestPersonal.Kind.DISCOVER, MusicRequestPersonal.parse("sorpréndeme"))
    }

    @Test
    fun `a request that asks for anything else stays an ordinary request`() {
        // A style, an artist, or «the most listened» in general: the usual ladder answers, not the history.
        assertNull(MusicRequestPersonal.parse("mis favoritas de salsa"))
        assertNull(MusicRequestPersonal.parse("algo diferente de Juanes"))
        assertNull(MusicRequestPersonal.parse("pon la que más me gusta de Shakira"))
        assertNull(MusicRequestPersonal.parse("lo más escuchado"))
        assertNull(MusicRequestPersonal.parse("salsa para bailar"))
    }
}
