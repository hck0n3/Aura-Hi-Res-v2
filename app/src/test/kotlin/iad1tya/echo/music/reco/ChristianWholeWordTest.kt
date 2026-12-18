package iad1tya.echo.music.reco

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Owner (2026-12-17): a secular salsa seed showed «Siguiendo: Salsa · cristiana». Approved fixes: «Palabras completas» (a Christian
 * marker never matches inside another word) and «Solo con otra señal» (aleluya / hallelujah / tu presencia alone prove nothing).
 */
class ChristianWholeWordTest {

    @Test
    fun `a marker inside another word is not Christian`() {
        assertNull(GenreLane.laneOf("Adiós es lo que queda"))
        assertNull(GenreLane.laneOf("Salmón"))
        assertNull(GenreLane.laneOf("Cristopher"))
    }

    @Test
    fun `whole words, plurals and stems still are`() {
        assertEquals(GenreLane.CHRISTIAN, GenreLane.laneOf("Salmo 23"))
        assertEquals(GenreLane.CHRISTIAN, GenreLane.laneOf("Salmos"))
        assertEquals(GenreLane.CHRISTIAN, GenreLane.laneOf("Dios es bueno"))
        assertEquals(GenreLane.CHRISTIAN, GenreLane.laneOf("Salsa cristiana"))
        assertEquals(GenreLane.CHRISTIAN, GenreLane.laneOf("Música evangélica"))
        assertEquals(GenreLane.CHRISTIAN, GenreLane.laneOf("Jesús es mi rey"))
    }

    @Test
    fun `derived words of an unambiguous stem are Christian, and the look-alikes still are not`() {
        assertEquals(GenreLane.CHRISTIAN, GenreLane.laneOf("El salmista"))
        assertEquals(GenreLane.CHRISTIAN, GenreLane.laneOf("Salmistas de Sion"))
        assertEquals(GenreLane.CHRISTIAN, GenreLane.laneOf("Worshipping You"))
        assertEquals(GenreLane.CHRISTIAN, GenreLane.laneOf("Worshipers"))
        assertNull(GenreLane.laneOf("Salmón"))
        assertNull(GenreLane.laneOf("Adiós es lo que queda"))
        assertNull(GenreLane.laneOf("Cristopher"))
        assertNull(GenreLane.laneOf("Evangeline"))
        assertNull(GenreLane.laneOf("Psalmist"))
    }

    @Test
    fun `an ambiguous word counts only with another Christian signal`() {
        assertNull(GenreLane.laneOf("Aleluya"))
        assertNull(GenreLane.laneOf("Hallelujah"))
        assertNull(GenreLane.laneOf("En tu presencia"))
        assertEquals(GenreLane.CHRISTIAN, GenreLane.laneOf("Aleluya, Cristo vive"))
        // Row 1654 (owner 2026-12-18, changes the two «Adorador…» lines above, row 1616 review): a love song's adoration proves nothing.
        assertNull(GenreLane.laneOf("Adoradores en espíritu"))
        assertNull(GenreLane.laneOf("Adoradora"))
        assertNull(GenreLane.laneOf("Mi adoración"))
        assertNull(GenreLane.laneOf("Adoracion"))
        assertNull(GenreLane.laneOf("Tu adorador"))
        assertEquals(GenreLane.CHRISTIAN, GenreLane.laneOf("Adoradores de Cristo"))
        assertEquals(GenreLane.CHRISTIAN, GenreLane.laneOf("Adoración a Jesús"))
        assertEquals(GenreLane.CHRISTIAN, GenreLane.laneOf("Merengue de Adoración a Cristo"))
    }

    @Test
    fun `a queue title that only names an artist does not make the queue Christian`() {
        assertFalse(SeedArtistStudy.ownWordsChristian("Éxitos de Christian Nodal"))
        assertTrue(SeedArtistStudy.ownWordsChristian("Éxitos de salsa cristiana"))
        val gate = File("src/main/kotlin/com/music/echo/playback/ExactStyleGate.kt").readText()
        val body = gate.substringAfter("fun MusicService.radioSeedTitleIsChristian(): Boolean {").substringBefore("\n}\n")
        assertTrue(body.contains("SeedArtistStudy.ownWordsChristian(title)"))
        assertFalse(body.contains("GenreLane.laneOf(title)"))
    }
}
