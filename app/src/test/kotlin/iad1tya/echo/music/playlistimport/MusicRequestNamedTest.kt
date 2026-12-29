package iad1tya.echo.music.playlistimport

import com.music.innertube.models.Artist
import com.music.innertube.models.ArtistItem
import com.music.innertube.models.SongItem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Row 2354. Same cases as `request/named.rs` of Aura for PC. */
class MusicRequestNamedTest {
    private fun song(title: String, vararg artists: String) =
        SongItem(id = title, title = title, artists = artists.map { Artist(name = it, id = null) }, thumbnail = "")

    private fun at(asked: String, found: List<SongItem>, exactly: Boolean = true): Int? =
        MusicRequestNamed.find(asked, found, exactly)?.let { hit -> found.indexOfFirst { it === hit } }

    /** What YouTube Music answered on 2026-12-29, the official one moved down. */
    private val despacito = listOf(
        song("Échame La Culpa", "Luis Fonsi", "Demi Lovato"),
        song("Despacito", "Kezayal"),
        song("Luis Fonsi & Daddy Yankee Despacito", "ASTIYAN"),
        song("Despacito", "Luis Fonsi Tribute Band"),
        song("Despacito (Versión Banda)", "Luis Fonsi", "Banda Clave Nueva"),
        song("Despacito (Remix) (con Justin Bieber)", "Luis Fonsi", "Daddy Yankee"),
        song("Despacito", "Luis Fonsi", "Daddy Yankee"),
        song("Despacito", "Luis Fonsi"),
    )

    @Test
    fun `the official song goes before every other one with its name`() {
        for (asked in listOf(
            "Despacito de Luis Fonsi", "pon Despacito de Luis Fonsi", "ponme la canción despacito luis fonsi", "luis fonsi despacito",
            "Despacito de Luis Fonsi y Daddy Yankee", "despacito fonsi", "Despacito oficial de Luis Fonsi",
        )) {
            assertEquals(asked, 6, at(asked, despacito))
        }
        assertEquals(5, at("despacito remix luis fonsi", despacito))
        assertEquals(null, at("Despacito de Luis Fonsi", despacito.take(3), exactly = false))
    }

    @Test
    fun `the same recording goes before another one`() {
        val found = listOf(
            song("Yesterday", "Made famous by The Beatles"),
            song("Yesterday (Take 1)", "The Beatles"),
            song("Yesterday (Remastered 2009)", "The Beatles"),
        )
        assertEquals(2, at("Yesterday the beatles", found))
        assertEquals(null, at("Yesterday the beatles", found.take(2)))
        assertEquals(1, at("Yesterday the beatles", found.take(2), exactly = false))
        assertEquals(null, MusicRequestNamed.corrected("Yesterday the beatles", found.take(2)))
    }

    @Test
    fun `titles with words of a style or a refusal are titles`() {
        for ((asked, title, artist) in listOf(
            Triple("Bachata Rosa de Juan Luis Guerra", "Bachata Rosa", "Juan Luis Guerra"),
            Triple("La Bachata de Manuel Turizo", "La Bachata", "Manuel Turizo"),
            Triple("Sin Pijama de Becky G", "Sin Pijama", "Becky G"),
            Triple("No Me Doy Por Vencido de Luis Fonsi", "No Me Doy Por Vencido", "Luis Fonsi"),
            Triple("feliz navidad de josé feliciano", "Feliz Navidad", "José Feliciano"),
            Triple("Lento de Julieta Venegas", "Lento", "Julieta Venegas"),
            Triple("perdon nicky jam", "El Perdón", "Nicky Jam"),
            Triple("un año sebastian yatra", "Un Año", "Sebastián Yatra"),
            Triple("la mejor versión de mí natti natasha", "La Mejor Versión de Mi", "Natti Natasha"),
            Triple("bohemian rhapsody by queen", "Bohemian Rhapsody", "Queen"),
        )) {
            assertEquals(asked, 0, at(asked, listOf(song(title, artist))))
        }
    }

    @Test
    fun `asking for an artist's music is not asking for a song`() {
        for ((asked, title, artist) in listOf(
            Triple("reggaeton de J Balvin", "Reggaeton", "J Balvin"),
            Triple("lo mejor de Luis Miguel", "Lo Mejor", "Luis Miguel"),
            Triple("musica de Queen", "Música", "Queen"),
            Triple("Luis Miguel", "Luis Miguel", "Luis Miguel"),
            Triple("salsa para bailar de Marc Anthony", "Bailar", "Marc Anthony"),
            Triple("canciones de amor de Marc Anthony", "Amor", "Marc Anthony"),
            Triple("parecido a Bad Bunny", "Baticano", "Bad Bunny"),
        )) {
            assertEquals(asked, null, at(asked, listOf(song(title, artist)), exactly = false))
        }
    }

    @Test
    fun `what was misheard is written as the song is`() {
        assertEquals("Despacito de Luis Fonsi", MusicRequestNamed.corrected("despasito de luis fonci", despacito))
        assertEquals(null, MusicRequestNamed.corrected("Despacito de Luis Fonsi", despacito))
        assertEquals(null, MusicRequestNamed.corrected("música para dormir", despacito))
        val romeo = listOf(ArtistItem(id = "UC1", title = "Romeo Santos", thumbnail = null, shuffleEndpoint = null, radioEndpoint = null))
        assertEquals("Romeo Santos", MusicRequestNamed.corrected("romeo zantos", romeo))
        assertEquals(null, MusicRequestNamed.corrected("romeo zantos para bailar", romeo))
        assertEquals(null, MusicRequestNamed.corrected("romeo santos", romeo))
    }

    @Test
    fun `a suggestion has what was typed`() {
        assertFalse(MusicRequestNamed.covers("Despacito de Luis", despacito[0]))
        assertTrue(MusicRequestNamed.covers("Despacito de Lui", despacito[6]))
        assertFalse(MusicRequestNamed.covers("Despaci Luis", despacito[6]))
    }

    @Test
    fun `what joins the names is not looked up`() {
        assertEquals(listOf("despacito luis fonsi", "despacito"), MusicRequestNamed.lookups("pon Despacito de Luis Fonsi"))
        assertEquals(listOf("un ano sebastian yatra", "un ano"), MusicRequestNamed.lookups("la canción Un Año de Sebastián Yatra"))
        assertEquals(listOf("la bachata manuel turizo", "la bachata"), MusicRequestNamed.lookups("La Bachata de Manuel Turizo"))
        assertEquals(listOf("perdon nicky jam"), MusicRequestNamed.lookups("perdon nicky jam"))
        assertTrue(MusicRequestNamed.lookups("Despacito").isEmpty())
    }
}
