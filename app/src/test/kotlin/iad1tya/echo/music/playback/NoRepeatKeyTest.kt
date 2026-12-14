package iad1tya.echo.music.playback

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * Bloquea la regla de la cola inteligente del dueño (2026-10-17): *"no debe repetir ninguna canción en la
 * misma cola ni en el listado álbum o EP o cualquier canción que se haya escuchado antes"*. La misma
 * canción llega con ids distintos (álbum, vídeo oficial, remasterizada, "feat."); la clave tiene que
 * verlas como una sola — y NO fundir grabaciones realmente distintas (en vivo, remix, acústica).
 */
class NoRepeatKeyTest {

    private fun key(title: String, artist: String? = "Artist") = NoRepeatKey.of(title, artist)

    @Test
    fun `el empaquetado no crea otra cancion`() {
        val base = key("Hello")
        assertEquals(base, key("Hello (Official Video)"))
        assertEquals(base, key("Hello [Remastered 2011]"))
        assertEquals(base, key("Hello - Remastered 2011"))
        assertEquals(base, key("Hello - Single Version"))
        assertEquals(base, key("Hello - Radio Edit"))
        assertEquals(base, key("Hello (feat. Someone)"))
        assertEquals(base, key("Hello feat. Someone"))
        assertEquals(base, key("HELLO"))
    }

    @Test
    fun `acentos y artista Topic o VEVO son lo mismo`() {
        assertEquals(key("Café", "Beyoncé"), key("Cafe", "Beyonce"))
        assertEquals(key("Hello", "Adele"), key("Hello", "Adele - Topic"))
        assertEquals(key("Hello", "Adele"), key("Hello", "AdeleVEVO"))
    }

    @Test
    fun `grabaciones distintas siguen siendo distintas`() {
        val base = key("Hello")
        assertNotEquals(base, key("Hello (Live)"))
        assertNotEquals(base, key("Hello - Live at Wembley"))
        assertNotEquals(base, key("Hello (Acoustic)"))
        assertNotEquals(base, key("Hello (Remix)"))
        assertNotEquals(base, key("Hello - Instrumental"))
    }

    @Test
    fun `otra cancion u otro artista no se funde`() {
        assertNotEquals(key("Hello"), key("Hello Again"))
        assertNotEquals(key("Hello", "Adele"), key("Hello", "Lionel Richie"))
        assertNotEquals(key("Un - Dos"), key("Un"))
    }

    private fun queueKey(title: String, artist: String? = "Artist") = NoRepeatKey.queueOf(title, artist)

    @Test
    fun `en la cola, en vivo, acustica o remix es la misma cancion (dueno 2026-12-08)`() {
        val base = queueKey("Hello")
        assertEquals(base, queueKey("Hello (Live)"))
        assertEquals(base, queueKey("Hello (En Vivo)"))
        assertEquals(base, queueKey("Hello - Live at Wembley"))
        assertEquals(base, queueKey("Hello (Acústico)"))
        assertEquals(base, queueKey("Hello [Remix]"))
        assertEquals(base, queueKey("Hello (Official Video)"))
        assertNotEquals(base, queueKey("Hello (Karaoke)"))
        assertNotEquals(queueKey("Live Forever"), queueKey("Forever"))
        assertNotEquals(queueKey("Un - Dos"), queueKey("Un"))
    }

    @Test
    fun `en la cola, el prefijo del artista, VEVO con espacios y los creditos juntos son lo mismo`() {
        assertEquals(queueKey("Hello", "Bad Bunny"), queueKey("Hello", "BadBunnyVEVO"))
        assertEquals(queueKey("Hello", "Adele"), queueKey("Adele - Hello (Letra)", "Adele"))
        assertEquals(queueKey("Hello", "Adele"), queueKey("Hello", "Adele & Someone"))
        assertEquals(queueKey("Hello", "Adele"), queueKey("Hello", "Adele, Someone"))
        assertNotEquals(queueKey("Hello", "Adele"), queueKey("Hello", "Lionel Richie"))
    }

    /** Row 1220 (owner 2026-12-14, «Solo en Descubrir»): the key that tells a live or remix version apart from its original. */
    @Test
    fun `en Descubrir, en vivo y remix son otra cancion, acustica y el empaquetado no`() {
        val base = queueKey("Hello")
        for (version in listOf("Hello (Live)", "Hello (En Vivo)", "Hello (Ao Vivo)", "Hello - Live at Wembley", "Hello [Remix]", "Hello - Remix")) {
            val v = NoRepeatKey.versionOrNull(version, "Artist")
            assertNotEquals(version, null, v)
            assertNotEquals(version, base, v)
            assertEquals("the queue key itself is unchanged: $version", base, queueKey(version))
        }
        assertNull(NoRepeatKey.versionOrNull("Hello", "Artist"))
        assertNull(NoRepeatKey.versionOrNull("Hello (Acústico)", "Artist"))
        assertNull(NoRepeatKey.versionOrNull("Hello (Official Video)", "Artist"))
        assertNull(NoRepeatKey.versionOrNull("Adele - Hello (Letra)", "Adele"))
        // the same live version in two uploads is still one song
        assertEquals(NoRepeatKey.versionOrNull("Hello (Live)", "Artist"), NoRepeatKey.versionOrNull("Hello (Live) [Official Video]", "Artist"))
        assertEquals(NoRepeatKey.versionOrNull("Hello (Live)", "Artist"), NoRepeatKey.versionOrNull("Artist - Hello (Live)", "ArtistVEVO"))
        assertNotEquals(NoRepeatKey.versionOrNull("Hello (Live)", "Artist"), NoRepeatKey.versionOrNull("Hello (Remix)", "Artist"))
    }

    /** Row 1220, review 2026-12-14: the version is ONLY its marker, or the same live performance would come back in Descubrir. */
    @Test
    fun `en Descubrir, el mismo en vivo o remix con otra etiqueta sigue siendo uno`() {
        val live = NoRepeatKey.versionOrNull("Hello (Live)", "Artist")
        for (same in listOf("Hello (Official Live Video)", "Hello (Live Video)", "Hello (En Vivo Oficial)", "Hello (En Vivo)", "Hello (Ao Vivo)", "Hello - Live at Wembley")) {
            assertEquals(same, live, NoRepeatKey.versionOrNull(same, "Artist"))
        }
        val remix = NoRepeatKey.versionOrNull("Hello (Remix)", "Artist")
        assertEquals(remix, NoRepeatKey.versionOrNull("Hello (Official Remix)", "Artist"))
        // Conservative: a remixer's name is dropped, every remix of the song is one version (never a repeat).
        assertEquals(remix, NoRepeatKey.versionOrNull("Hello (Tiësto Remix)", "Artist"))
        // a live remix is its own version
        assertNotEquals(live, NoRepeatKey.versionOrNull("Hello (Live) [Remix]", "Artist"))
        assertNotEquals(remix, NoRepeatKey.versionOrNull("Hello (Live) [Remix]", "Artist"))
        // Conocidas / Equilibrado: the queue key folds all of them into the original, as before
        for (t in listOf("Hello (Official Live Video)", "Hello (En Vivo Oficial)", "Hello (Official Remix)", "Hello (Tiësto Remix)", "Hello (Live) [Remix]")) {
            assertEquals(t, queueKey("Hello"), queueKey(t))
        }
    }
}
