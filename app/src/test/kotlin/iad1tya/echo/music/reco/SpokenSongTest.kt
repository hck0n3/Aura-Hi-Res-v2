package iad1tya.echo.music.reco

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Row 2192: which search result a voice request names, and the queue it starts. */
class SpokenSongTest {
    private val songs = listOf(
        "Mi Dios" to listOf("Otro Cantante", "Marcos Witt"),
        "Tu Fidelidad" to listOf("Marcos Witt"),
        "Renuévame" to listOf("Marcos Witt"),
        "Puerto de la Paz" to listOf("Jose \"Papo\" Rivera"),
        "Renuévame" to listOf("Coro Kids"),
        "Te Alabo" to listOf("Funky"),
        "Tu Amor Es Mi Canción" to listOf("Salsa Cristiana"),
        "Fiesta" to listOf("Grupo La Cumbia"),
        "Música Para Dormir" to listOf("Musica Relajante"),
        "Dios" to listOf("RAP CRISTIANO"),
        "Amor" to listOf("Juan Gabriel"),
        "Amor Eterno" to listOf("Juan Gabriel"),
        "Hello" to listOf("Adele"),
        "Ular Berbisa" to listOf("Hello"),
        "Sin Ti" to listOf("Redimi2"),
        "Ahora" to listOf("Alex Zurdo"),
        "Rosas" to listOf("La Oreja de Van Gogh"),
        "Tu Postura" to listOf("Banda MS de Sergio Lizárraga"),
        "Y Llegaste Tú" to listOf("Banda El Recodo de Cruz Lizárraga"),
        "Duerme" to listOf("Cuna"),
        "Azúcar" to listOf("El Gran Combo de Puerto Rico"),
        "Colombia" to listOf("Gran Combo de Colombia"),
        "Santo" to listOf("Cantantes De Dios"),
        "Génesis" to listOf("Cantemos la Biblia"),
        "Calle" to listOf("LOS DEL BARRIO"),
        "Lluvia" to listOf("Relaxing Music"),
    )

    private fun said(query: String, from: List<Pair<String, List<String>>> = songs) = SpokenSong.find(query, from, { it.first }, { it.second })

    @Test
    fun `a singer, a song or both are found`() {
        mapOf(
            "Marcos Witt" to 1, "pon canciones de marcos witt" to 1, "lo mejor de Marcos Witt" to 1, "quiero escuchar a Marcos Witt" to 1,
            "mix de Marcos Witt en vivo" to 1, "música cristiana de Marcos Witt" to 1, "best of Marcos Witt" to 1,
            "Renuévame de Marcos Witt" to 2, "renuevame" to 2, "Papo Rivera" to 3, "puerto de la paz" to 3, "Funky" to 5,
            "Amor Eterno Juan Gabriel" to 11, "La Oreja de Van Gogh" to 16, "pon la Banda MS" to 17, "Banda El Recodo" to 18, "El Gran Combo de Puerto Rico" to 20,
        ).forEach { (query, at) -> assertEquals(query, at, said(query)?.index) }
    }

    @Test
    fun `a genre or a mood names nobody, even when a singer is called that`() {
        listOf(
            "salsa cristiana", "cumbia", "rap cristiano", "música relajante", "música para dormir", "música para correr", "música", "algo alegre",
            "música de los 80", "canciones de cuna", "canciones de Dios", "música de Colombia", "salsa de Puerto Rico", "canciones de la Biblia", "música de barrio", "música de México", "relaxing music", "",
        ).forEach { assertNull(it, said(it)) }
    }

    @Test
    fun `the search's first answer wins between a title and a singer of the same name`() {
        assertEquals(12, said("Hello")?.index)
    }

    @Test
    fun `the singer named is the one followed, also as a guest`() {
        assertEquals(SpokenSong.Named(0, "Marcos Witt"), said("Marcos Witt", songs.take(1)))
        assertEquals(SpokenSong.Named(0, "Marcos Witt"), said("Mi Dios Marcos Witt"))
    }

    @Test
    fun `two singers give the song they share, else the first said`() {
        assertEquals("Alex Zurdo", said("Alex Zurdo y Redimi2")?.singer)
        assertEquals(songs.size, said("Alex Zurdo y Redimi2", songs + ("Juntos" to listOf("Redimi2", "Alex Zurdo")))?.index)
    }

    @Test
    fun `with nothing more to ask for, the queue is that song and its singer's others`() {
        assertEquals(listOf("Renuévame", "Mi Dios", "Tu Fidelidad"), SpokenSong.queueFrom(2, "Marcos Witt", songs) { it.second }.map { it.first })
    }
}
