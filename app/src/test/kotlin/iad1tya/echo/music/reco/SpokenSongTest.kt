package iad1tya.echo.music.reco

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Row 2192: which search result a voice request names, and the queue it starts. */
class SpokenSongTest {
    private val songs = listOf(
        "Mi Dios (con Marcos Witt)" to listOf("Otro Cantante"),
        "Tu Fidelidad" to listOf("Marcos Witt"),
        "Renuévame" to listOf("Marcos Witt"),
        "Puerto de la Paz" to listOf("Jose \"Papo\" Rivera"),
        "Renuévame" to listOf("Coro Kids"),
        "Salsa Cristiana" to listOf("Varios"),
        "Te Alabo" to listOf("Funky"),
        "Funky Music" to listOf("DJ"),
    )

    private fun said(query: String) = SpokenSong.indexOf(query, songs, { it.first }, { it.second })

    @Test
    fun `a singer, a song or both are found`() {
        assertEquals(1, said("Marcos Witt"))
        assertEquals(1, said("pon canciones de marcos witt"))
        assertEquals(2, said("Renuévame de Marcos Witt"))
        assertEquals(2, said("renuevame"))
        assertEquals(3, said("Papo Rivera"))
        assertEquals(3, said("puerto de la paz"))
        assertEquals(6, said("Funky"))
    }

    @Test
    fun `a genre or a mood names nobody`() {
        listOf("salsa cristiana", "música para correr", "música", "algo alegre", "").forEach { assertNull(it, said(it)) }
    }

    @Test
    fun `the queue is that song and its singer's others, nobody else's`() {
        assertEquals(listOf("Renuévame", "Tu Fidelidad"), SpokenSong.queueFrom(2, songs) { it.second }.map { it.first })
    }
}
