package iad1tya.echo.music.playlistimport

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * Dueño (2026-10-18): que de «Pedir música» se pueda quitar del historial una petición ya completada, por
 * separado. Lo que NO puede pasar: que quitar una arrastre las demás, o que la lista observable por la hoja
 * se quede con la entrada quitada.
 */
class MusicRequestHistoryTest {

    @Before
    fun fresh() = MusicRequestHistory.clear()

    @Test
    fun `quitar una entrada no toca las demas`() {
        MusicRequestHistory.record("para estudiar")
        MusicRequestHistory.record("salsa de los 80")
        MusicRequestHistory.record("parecido a Redimi2")

        MusicRequestHistory.remove("salsa de los 80")

        assertEquals(listOf("parecido a Redimi2", "para estudiar"), MusicRequestHistory.recentPrompts())
    }

    @Test
    fun `quitar ignora mayusculas y espacios`() {
        MusicRequestHistory.record("Para Estudiar")
        MusicRequestHistory.remove("  para estudiar ")
        assertTrue(MusicRequestHistory.recentPrompts().isEmpty())
    }

    @Test
    fun `la lista observable sigue a los cambios`() {
        MusicRequestHistory.record("uno")
        MusicRequestHistory.record("dos")
        assertEquals(listOf("dos", "uno"), MusicRequestHistory.prompts.value)

        MusicRequestHistory.remove("dos")
        assertEquals(listOf("uno"), MusicRequestHistory.prompts.value)

        MusicRequestHistory.clear()
        assertTrue(MusicRequestHistory.prompts.value.isEmpty())
    }

    @Test
    fun `quitar algo que no esta no rompe nada`() {
        MusicRequestHistory.record("uno")
        MusicRequestHistory.remove("otra")
        assertEquals(listOf("uno"), MusicRequestHistory.recentPrompts())
    }

    // Fila 2225 (dueño 2026-12-24): tarjetas con las portadas de lo pedido, acumulativas, y «Deshacer» al quitar una.
    @Test
    fun `cada peticion guarda hasta cuatro portadas y se van con ella`() {
        MusicRequestHistory.record("boleros cristianos")
        MusicRequestHistory.recordCovers("Boleros Cristianos ", listOf("a", "b", "", "b", "c", "d", "e"))
        assertEquals(listOf("a", "b", "c", "d"), MusicRequestHistory.covers.value["boleros cristianos"])
        // Sin portadas no se borran las que ya tenía; para algo que no está en el historial no se guarda nada.
        MusicRequestHistory.recordCovers("boleros cristianos", emptyList())
        assertEquals(4, MusicRequestHistory.covers.value["boleros cristianos"]!!.size)
        MusicRequestHistory.recordCovers("otra", listOf("x"))
        assertEquals(null, MusicRequestHistory.covers.value["otra"])
        MusicRequestHistory.remove("boleros cristianos")
        assertTrue(MusicRequestHistory.covers.value.isEmpty())
    }

    @Test
    fun `el historial acumula muchas mas que seis`() {
        for (i in 1..40) MusicRequestHistory.record("peticion $i")
        assertEquals(MusicRequestHistory.MAX_ENTRIES, MusicRequestHistory.recentPrompts().size)
        assertTrue(MusicRequestHistory.MAX_ENTRIES >= 30)
        assertEquals("peticion 40", MusicRequestHistory.recentPrompts().first())
    }

    @Test
    fun `deshacer devuelve la peticion a su puesto con sus portadas`() {
        MusicRequestHistory.record("uno")
        MusicRequestHistory.record("dos")
        MusicRequestHistory.record("tres")
        MusicRequestHistory.recordCovers("dos", listOf("p1"))
        val entry = MusicRequestHistory.entry("dos")!!
        MusicRequestHistory.remove("dos")
        MusicRequestHistory.restore(entry)
        assertEquals(listOf("tres", "dos", "uno"), MusicRequestHistory.recentPrompts())
        assertEquals(listOf("p1"), MusicRequestHistory.covers.value["dos"])
        // Pedida otra vez antes de deshacer: no sale dos veces.
        MusicRequestHistory.remove("dos")
        MusicRequestHistory.record("dos")
        MusicRequestHistory.restore(entry)
        assertEquals(listOf("dos", "tres", "uno"), MusicRequestHistory.recentPrompts())
    }
}
