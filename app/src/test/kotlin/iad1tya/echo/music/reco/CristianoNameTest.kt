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
            "Zé Neto & Cristiano", "Zé Neto e Cristiano", "Luan y Cristiano", "feat. Cristiano", "Cristiano",
            "Luan Santana Cristiano Araújo", "como cristiano\u00A0ronaldo")) {
            assertNull(t, GenreLane.laneOf(t))
            assertTrue(t, GenreLane.namesCristiano(t))
        }
    }

    @Test
    fun `cristiano after a music word is still the faith`() {
        for (t in listOf("Rap Cristiano", "Soy Cristiano", "Reggaeton Cristiano Mix", "Cristiano rap", "Rap Cristiano Vol. 2", "Música cristiana",
            "Cristiano de corazón", "Cristiano 2024", "Alabanza (cristiano)")) {
            assertEquals(t, GenreLane.CHRISTIAN, GenreLane.laneOf(t))
            assertFalse(t, GenreLane.namesCristiano(t))
        }
    }

    @Test
    fun `a typed request keeps «cristiano» as the faith unless it names a person in full`() {
        assertEquals("cristiano para orar", GenreLane.withoutCristianoFullName("cristiano para orar"))
        assertFalse(GenreLane.withoutCristianoFullName("como cristiano ronaldo").contains("cristiano"))
    }
}
