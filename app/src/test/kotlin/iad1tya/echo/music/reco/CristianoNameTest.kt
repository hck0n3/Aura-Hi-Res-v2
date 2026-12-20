package iad1tya.echo.music.reco

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Row 1725 (owner 2026-12-20, «Evita los nombres como cristiano y cristiano ronaldo»; «cuando hay espacios con el nombre de Cristiano
 * espacio Ronaldo me lo toma como cristiano»): «Cristiano» as a person is not the faith; «rap cristiano» still is.
 */
class CristianoNameTest {
    @Test
    fun `cristiano as a name is not the faith`() {
        for (t in listOf("Cristiano Ronaldo", "Siuuu (Cristiano Ronaldo)", "Como Cristiano Ronaldo", "CRISTIANO RONALDO - Trap",
            "Zé Neto & Cristiano", "feat. Cristiano", "Cristiano")) {
            assertNull(t, GenreLane.laneOf(t))
            assertTrue(t, GenreLane.namesCristiano(t))
        }
    }

    @Test
    fun `cristiano after a music word is still the faith`() {
        for (t in listOf("Rap Cristiano", "Soy Cristiano", "Reggaeton Cristiano Mix", "Cristiano rap", "Rap Cristiano Vol. 2", "Música cristiana")) {
            assertEquals(t, GenreLane.CHRISTIAN, GenreLane.laneOf(t))
            assertFalse(t, GenreLane.namesCristiano(t))
        }
    }
}
