package iad1tya.echo.music.reco

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Row 2191 (owner 2026-12-23: «que la cola nunca varíe de secular a cristiana, de cristiana a secular»): the faith of the singer the
 * queue started from, with the texts YouTube Music showed for them that day.
 */
class SeedArtistFaithTest {
    private val papo = "José “Papo” Rivera tiene 40 años sirviendo a través de la música, posee una singular voz y lleva su talento a varios " +
        "países en donde hoy es reconocido como uno de los mejores exponentes de música en el género de la salsa, y en sus letras; vemos " +
        "como edifica generaciones y glorifica a Jesucristo.\nHa grabado sus propias producciones musicales."

    @Test
    fun `a page that says the music is for God is Christian`() {
        assertTrue(SeedArtistStudy.christianBio(papo))
        assertFalse(SeedArtistStudy.secularBio(papo, emptyList()))
        assertTrue(SeedArtistStudy.christianBio("The band writes songs glorifying God."))
        assertTrue(SeedArtistStudy.christianBio("Un grupo que exalta al Señor."))
    }

    @Test
    fun `a secular page that thanks God or names a person stays secular`() {
        listOf(
            "Al Green is an American singer known for soul hits. He later recorded gospel music.",
            "Es un cantante de salsa. Gracias a Dios llegó el éxito.",
            "Es un cantante que adora a su madre y a Jesusa.",
            "Es un compositor alabado al señor presidente por su obra.",
            "Es un cantante de reguetón. Desde 2022 dedica su música a glorificar a Dios.",
            "Christian Nodal es un cantante mexicano de música regional.",
        ).forEach { assertFalse(it, SeedArtistStudy.christianBio(it)) }
    }

    // The first lines of 87 artists' pages of every genre were read on 2026-12-23; these are the ones a rule got wrong or nearly.
    @Test
    fun `real pages of many genres are read right`() {
        listOf(
            "Nacido en Texas y criado en México, Marcos Witt se forjó como músico cristiano desde su juventud. Dedicado a liderar adoración, Witt " +
                "impulsó la música cristiana contemporánea desde 1986.",
            "Stryper es una banda estadounidense de glam y heavy metal basado en una temática cristiana.",
            "Manny Montes es un cantante puertorriqueño de reguetón y rap cristiano.",
        ).forEach { assertTrue(it, SeedArtistStudy.christianBio(it)) }
        listOf(
            "Sam Cooke, fue un cantante estadounidense de música góspel, rhythm and blues, soul y pop.",
            "El reverendo Al Green, es un cantante y compositor. Sus interpretaciones pertenecen a los géneros góspel y soul.",
            "Nacida en Memphis, comenzó cantando música gospel en la iglesia. Tras dejar su grupo gospel, triunfó con el soul.",
            "Nacida en Lima, empezó como cantante cristiana y triunfó con la cumbia.",
            "Daddy Yankee, es un cantante de reguetón. En 2023 anunció su retiro para predicar y exaltar a Cristo.",
        ).forEach { assertFalse(it, SeedArtistStudy.christianBio(it)) }
    }

    @Test
    fun `a page that sings to God further down is unknown, never secular`() {
        assertFalse(SeedArtistStudy.secularBio("Es un cantante puertorriqueño. Con su música glorifica a Dios.", listOf("Flow")))
        assertTrue(SeedArtistStudy.secularBio("Es un cantante puertorriqueño. Gracias a Dios llegó el éxito.", listOf("Flow")))
    }

    @Test
    fun `two own titles that name Christian music prove it, one does not`() {
        fun labels(vararg titles: String) = SeedArtistStudy.christianLabels(titles.map { it to null })
        assertTrue(labels("Vacío, vacío", "Salsa cristiana", "Clamo A Ti (Lyric Video) #SalsaCristiana", "Loco #Salsa"))
        assertFalse("the same title twice is one", labels("Salsa cristiana", "Salsa Cristiana (En Vivo)"))
        assertFalse("one album is one", SeedArtistStudy.christianLabels(listOf("A" to "Salsa Cristiana", "B" to "Salsa Cristiana")))
        assertTrue("in brackets too", labels("Levántate (Salsa Cristiana)", "Clamo a Ti [Música Cristiana]"))
        assertFalse(labels("Suavemente", "Pintame", "Tu Sonrisa"))
        assertFalse(labels("Christian Nodal: Botella", "Cristiano Ronaldo Rap", "Pop Christian"))
    }

    private fun known(faith: Boolean?) = ArtistFaith.FaithEvidence(musicBrainz = faith)
    private val hint = ArtistFaith.FaithEvidence(itunesAlbums = false)
    private val unknown = ArtistFaith.FaithEvidence()

    @Test
    fun `the neighbours decide only together`() {
        assertEquals(true, ArtistFaith.ofCircle(List(4) { known(true) } + List(4) { hint } + unknown))
        assertNull("two are not enough", ArtistFaith.ofCircle(List(2) { known(true) } + List(3) { unknown }))
        assertNull("a mixed circle", ArtistFaith.ofCircle(List(3) { known(true) } + List(3) { known(false) }))
        assertNull("too few of a long list", ArtistFaith.ofCircle(List(3) { known(true) } + List(7) { unknown }))
        assertEquals(false, ArtistFaith.ofCircle(List(2) { hint } + known(false) + unknown))
        assertNull("ordinary iTunes genres alone are only hints", ArtistFaith.ofCircle(List(5) { hint }))
        assertNull(ArtistFaith.ofCircle(emptyList()))
    }

    private val genres = mapOf(
        "josé \"papo\" rivera" to "Salsa y Tropical", "ezequiel colón" to "Salsa y Tropical", "puchi colón" to "Christian & Gospel",
        "willie colón" to "Salsa y Tropical",
    )
    private val names = listOf("José \"Papo\" Rivera", "Ezequiel Colón", "Puchi Colón", "Willie Colón", "Desconocido")

    private fun kept(genres: Map<String, String>): List<String> {
        val anchor = GenreLane.anchorOf(genres, names[0], "Puerto de la Paz", "Levantate Ya")
        return names.drop(1).filter { GenreLane.keeps(anchor, genres, it, "Canción") }
    }

    @Test
    fun `the Christian salsa of his radio stays and the secular leaves`() {
        assertEquals("before: iTunes alone turned the Christian one away", listOf("Ezequiel Colón", "Willie Colón", "Desconocido"), kept(genres))
        val sources = ArtistFaith.Sources(itunesAlbums = genres, studyChristian = mapOf("josé \"papo\" rivera" to true, "ezequiel colón" to true))
        val lane = ArtistFaith.laneGenres(genres, sources, emptyMap(), names.drop(1), names[0])
        assertEquals(listOf("Ezequiel Colón", "Puchi Colón", "Desconocido"), kept(lane))
        assertEquals("his own genre is not lost", "tropical", GenreLane.styleOfTrack(lane, "Ezequiel Colón", "Canción")?.lowercase())
    }

    @Test
    fun `nothing changes for a secular queue`() {
        val sources = ArtistFaith.Sources(itunesAlbums = genres)
        assertSame(genres, ArtistFaith.laneGenres(genres, sources, emptyMap(), listOf("Willie Colón", "Desconocido"), "Willie Colón"))
    }
}
