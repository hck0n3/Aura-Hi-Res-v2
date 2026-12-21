package iad1tya.echo.music.playlistimport

import iad1tya.echo.music.api.AiPlaylistConstraints
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Owner 2026-12-21: «revisa la inteligencia y el motor de pedir música, para que cada vez sea más inteligente, preciso y exacto y
 * pueda entender más contexto». Each case below was a wrong reading of a real request before this change.
 */
class MusicRequestContextTest {

    @Test
    fun `a theme after musica de or canciones de is never an artist`() {
        for (prompt in listOf(
            "canciones de cuna", "música de fondo", "música de piano", "música de relajación", "música de iglesia",
            "canciones de fe", "música de avivamiento", "música de júbilo", "música de guerra espiritual",
            "música de adoración profunda", "canciones de esperanza", "música de películas", "canciones de Disney",
            "música de Cristo", "canciones de Dios", "música de café", "canciones de cuna cristianas",
        )) {
            assertNull(prompt, AiPlaylistConstraints.extractSoloArtist(prompt))
        }
    }

    @Test
    fun `a real name that starts with a theme word is still an artist`() {
        assertEquals("Selena", AiPlaylistConstraints.extractSoloArtist("canciones de Selena"))
        assertEquals("Marcos Witt", AiPlaylistConstraints.extractSoloArtist("canciones de Marcos Witt"))
        assertEquals("Café Tacvba", AiPlaylistConstraints.extractSoloArtist("música de Café Tacvba"))
        assertEquals("Fe de Ratas", AiPlaylistConstraints.extractSoloArtist("canciones de Fe de Ratas"))
        assertEquals("Victoria Justice", AiPlaylistConstraints.extractSoloArtist("canciones de Victoria Justice"))
        assertEquals("Jesús Adrián Romero", AiPlaylistConstraints.extractSoloArtist("canciones de Jesús Adrián Romero"))
    }

    @Test
    fun `prayer, hymns and God ask for the faith`() {
        for (prompt in listOf(
            "música para orar", "piano para orar", "himnos antiguos", "quiero música para la presencia de Dios",
            "canciones para Dios", "alabar a Dios", "música del Espíritu Santo", "música de guerra espiritual", "música de oración",
            "música devocional", "himnario",
        )) {
            val intent = MusicRequestIntent.parse(prompt, 2026)
            assertTrue(prompt, intent.christian)
            assertTrue(prompt, intent.checkable)
        }
    }

    @Test
    fun `a title or a name that says God is not a request for the faith`() {
        assertFalse(MusicRequestIntent.parse("la mano de dios", 2026).christian)
        assertFalse(MusicRequestIntent.parse("canciones de Gloria Trevi", 2026).christian)
        assertFalse(MusicRequestIntent.parse("himno nacional de méxico", 2026).christian)
        assertFalse(MusicRequestIntent.parse("himnos que no sean cristianos", 2026).christian)
        // Review 2026-12-21: «himnos» are anthems too.
        assertFalse(MusicRequestIntent.parse("himnos nacionales del mundo", 2026).christian)
        assertFalse(MusicRequestIntent.parse("himnos del rock en español", 2026).christian)
        assertFalse(MusicRequestIntent.parse("pon La Oración de Andrea Bocelli", 2026).christian)
        // A secular list title never proves the faith through the request-only phrases.
        assertFalse(MusicRequestIntent.playlistMatches("Himnos del Rock", "rock", christian = true))
    }

    @Test
    fun `most played and most famous are the best of`() {
        assertTrue(MusicRequestIntent.parse("lo más escuchado de Bad Bunny", 2026).best)
        assertTrue(MusicRequestIntent.parse("las más famosas de Romeo Santos", 2026).best)
        assertTrue(MusicRequestIntent.parse("las más sonadas de 2025", 2026).best)
        assertFalse(MusicRequestIntent.parse("salsa para bailar", 2026).best)
    }

    @Test
    fun `old right after a style, also past the faith word`() {
        assertEquals(MusicRequestIntent.Era.OLD, MusicRequestIntent.parse("merengue cristiano viejito", 2026).era)
        assertEquals(MusicRequestIntent.Era.OLD, MusicRequestIntent.parse("rock clásico en inglés", 2026).era)
        assertEquals(MusicRequestIntent.Era.OLD, MusicRequestIntent.parse("salsa clásica", 2026).era)
        assertNull(MusicRequestIntent.parse("música clásica", 2026).era)
        assertNull(MusicRequestIntent.parse("pon El Viejito", 2026).era)
    }

    @Test
    fun `prayer, the morning, mothers and the mood lift are moments`() {
        fun concepts(prompt: String): List<String> =
            MusicRequestMoods.conceptsFor(prompt, MusicRequestQuery.build(prompt))
        assertTrue(concepts("música para orar").contains("oracion"))
        assertTrue(concepts("canciones para mi mamá").contains("madre"))
        assertTrue(concepts("canciones para el día del padre").contains("padre"))
        assertTrue(concepts("algo para despertar").contains("morning"))
        assertTrue(concepts("canciones que me levanten el ánimo").contains("feel good"))
        // Review 2026-12-21: «estado de ánimo» names no mood, and a title is not a moment.
        assertFalse(concepts("algo triste para mi estado de ánimo").contains("feel good"))
        assertTrue(MusicRequestQuery.residualBeyondCategory("pon Buenos Días Amor").contains("buenos dias"))
        assertTrue(MusicRequestQuery.build("música para orar").preferPlaylists)
    }

    @Test
    fun `the name to confirm leaves out the praise words before it`() {
        assertEquals("romeo santos", MusicRequestQuery.nameResidual("mas famosas romeo santos"))
        assertEquals("j balvin", MusicRequestQuery.nameResidual("mejores j balvin"))
        assertEquals("marco antonio solis", MusicRequestQuery.nameResidual("grandes marco antonio solis"))
        assertEquals("luis miguel", MusicRequestQuery.nameResidual("luis miguel"))
    }

    @Test
    fun `the search confirms and probes the name without its praise words, after the whole residual`() {
        val gen = File("src/main/kotlin/com/music/echo/playlistimport/AiPlaylistGenerator.kt").readText()
        assertTrue(gen.contains("val artistName = MusicRequestQuery.nameResidual(artistResidual)"))
        assertTrue(gen.contains("?: artistName.takeIf { it != artistResidual }?.let { MusicRequestArtist.confirm(it, candidateArtists) }"))
        assertTrue(gen.contains("probe(artistResidual)\n                    ?: artistName.takeIf"))
    }

    @Test
    fun `Jesus opening the name of the artist asked for is that artist, not the faith`() {
        val navarro = MusicRequestIntent.parse("canciones de Jesús Navarro", 2026)
        assertFalse(navarro.christian)
        assertTrue(navarro.faithFromName)
        assertFalse(MusicRequestIntent.parse("música de Jesús Ortiz Paz", 2026).christian)
        for (prompt in listOf("pon Jesús Navarro", "lo mejor de Jesús Navarro", "baladas de Jesús Navarro", "Jesús Navarro")) {
            assertFalse(prompt, MusicRequestIntent.parse(prompt, 2026).christian)
        }
        // Everything else keeps the existing rule: «Jesús» names the faith (review 2026-12-21: devotional words, faith words after
        // the name, and an untyped capital never count as a surname).
        for (prompt in listOf(
            "canciones de Jesús", "Jesús es mi rey", "alabanzas a Jesús", "salsa cristiana de Jesús Navarro", "canciones de Jesús amado",
            "canciones de Jesús Misericordioso", "música de Jesús nuestro Señor", "canciones de Jesús Adrián Romero cristianas",
            "solo Jesús Adrián Romero worship", "canciones de jesus navarro",
        )) {
            assertTrue(prompt, MusicRequestIntent.parse(prompt, 2026).christian)
            assertFalse(prompt, MusicRequestIntent.parse(prompt, 2026).faithFromName)
        }
        assertFalse(MusicRequestIntent.parse("Christian Nodal", 2026).faithFromName)
        val gate = File("src/main/kotlin/com/music/echo/playback/ExactStyleGate.kt").readText()
        val body = gate.substringAfter("fun MusicService.radioSeedTitleIsChristian(): Boolean {").substringBefore("\n}\n")
        assertTrue(body.contains("if (intent?.faithFromName == true) return false"))
    }

    @Test
    fun `a typed request for the faith keeps its queue Christian`() {
        val gate = File("src/main/kotlin/com/music/echo/playback/ExactStyleGate.kt").readText()
        val body = gate.substringAfter("fun MusicService.radioSeedTitleIsChristian(): Boolean {").substringBefore("\n}\n")
        assertTrue(body.contains("SeedArtistStudy.ownWordsChristian(title) || intent?.christian == true"))
    }
}
