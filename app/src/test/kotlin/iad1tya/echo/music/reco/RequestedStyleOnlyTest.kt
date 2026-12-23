package iad1tya.echo.music.reco

import iad1tya.echo.music.playlistimport.MusicRequestIntent
import iad1tya.echo.music.playlistimport.MusicRequestStyleGate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Row 2194 (owner 2026-12-23): «pedí country cristiano y está sonando una ranchera cristiana. O sea, después de 3 rolas de country».
 * The titles are what YouTube Music answered that day to the searches the queue makes.
 */
class RequestedStyleOnlyTest {
    private fun query(style: String, christian: Boolean = true) =
        requireNotNull(StyleContinuity.searchQuery(style, TitleLanguage.ES, christian))

    @Test
    fun `a list YouTube returned for another music never proves the style asked`() {
        val answers = mapOf(
            "country" to listOf("Country Cristiano", "El MEJOR country cristiano en español", "Músicas Cristianas Country 2026"),
            "norteno" to listOf("Norteño cristiano", "MIX DE NORTEÑO CRISTIANO"),
            "corridos" to listOf("CORRIDOS CRISTIANOS", "SALMOS EN CORRIDOS CRISTIANOS"),
            "vallenato" to listOf("VALLENATO CRISTIANO 2026 | Éxitos y Clásicos (Vallenatos 2025 - 2026)"),
            "bachata" to listOf("Bachata Cristiana - Bachata Mix - Música Cristiana"),
            "bolero" to listOf("Boleros Cristianos del Camino Angosto"),
            "banda" to listOf("Banda Sinaloense Cristiana"),
        )
        val strangers = listOf(
            "Himnos Rancheros", "Música Cristiana", "Presenting Marco Barrientos", "Merengue Mix", "Carne Asada Mix", "Canciones para Papá",
            "Éxitos De Los '70s", "Clásicos de regional mexicano",
        )
        for ((style, own) in answers) {
            own.forEach { assertTrue("$style: $it", StyleContinuity.listAnswers(it, query(style))) }
            (strangers + answers.filterKeys { it != style }.values.flatten())
                .forEach { assertFalse("$style: $it", StyleContinuity.listAnswers(it, query(style))) }
        }
        assertFalse("two musics", StyleContinuity.listAnswers("CORRIDOS CRISTIANOS CON BANDA SINALOENSE", query("corridos")))
        assertFalse("the faith too", StyleContinuity.listAnswers("Bachata Romántica", query("bachata")))
        assertTrue(StyleContinuity.listAnswers("Bachata Romántica", query("bachata", christian = false)))
        assertTrue("«disco» is an album here", StyleContinuity.listAnswers("El mejor disco de salsa", query("salsa", christian = false)))
        assertFalse(StyleContinuity.listAnswers("Drill / Trap cristiano en español 2025", query("trap")))
        assertTrue("when no list is of it alone", StyleContinuity.listAnswers("Drill / Trap cristiano en español 2025", query("trap"), withOthers = true))
        assertFalse(StyleContinuity.listAnswers("Himnos Rancheros", query("trap"), withOthers = true))
        assertTrue("no style known: only the faith", StyleContinuity.listAnswers("Música Cristiana", "música cristiana"))
        assertFalse(StyleContinuity.listAnswers("Merengue Mix", "música cristiana"))
    }

    @Test
    fun `every style's own search names that style`() {
        for (s in MusicStyle.ALL) for (christian in listOf(true, false)) {
            val q = StyleContinuity.searchQuery(s.id, TitleLanguage.ES, christian) ?: continue
            assertTrue("${s.id}: $q", StyleContinuity.listAnswers(q, q))
        }
    }

    @Test
    fun `an act nothing is known about says its music in its name`() {
        assertEquals("corridos", MusicStyle.fromArtistName("Corridos Del Rey"))
        assertEquals("country", MusicStyle.fromArtistName("Country Cristiano YT"))
        assertEquals("ranchera", MusicStyle.fromArtistName("Mariachi de Dios"))
        for (name in listOf("Banda MS", "La Sonora Dinamita", "Alientto Musical", "The Rock Band")) assertNull(name, MusicStyle.fromArtistName(name))

        val intent = MusicRequestIntent.parse("country cristiano")
        assertEquals(setOf("country"), intent.styles)
        val cands = listOf("COUNTRY PARA DIOS" to "ok", "CORRIDOS DE FE" to "off", "Alientto Musical" to "listed", "Batallando Con Fé" to "unknown")
            .map { (artist, id) -> MusicRequestStyleGate.Cand(id, "Padre nuestro", null, listOf(artist)) }
        val o = MusicRequestStyleGate.judgeWithFallback(intent, cands, setOf("listed", "off"), emptySet(), MusicRequestStyleGate.Knowledge.EMPTY, 25)
        assertEquals(listOf("ok", "listed"), o.keptIds)
    }

    @Test
    fun `a list full of other styles does not vouch for its unknown songs`() {
        val country = setOf("country")
        assertTrue(StyleContinuity.listIsMixed(listOf("ranchera", "norteno", "corridos", "country", null, null), country))
        assertFalse(StyleContinuity.listIsMixed(listOf("country", "country", "country", "ranchera", "norteno", "banda"), country))
        assertFalse("too little known", StyleContinuity.listIsMixed(listOf("ranchera", null, null), country))
        assertFalse("a parent is no stranger", StyleContinuity.listIsMixed(listOf("corridos", "corridos", "corridos"), setOf("tumbados")))
    }

    @Test
    fun `the queue that continues a request only trusts such lists`() {
        val gate = File("src/main/kotlin/com/music/echo/playback/ExactStyleGate.kt").readText()
        assertTrue(gate.contains("found.filter { StyleContinuity.listAnswers(it.title, query) }"))
        assertTrue("a loose song proves nothing when there are lists", gate.contains("val proven = asked && !st.playlistsFound && (st.searchQuery != query || st.searchContinuation == null)"))
        assertTrue(gate.contains("val fromSearch = vouchedList && !denied"))
        assertTrue("not even by a singer of the request's own list", gate.contains("ownArtist = !denied && t.artists.any") && gate.contains("mi.mediaId !in deniedIds && mi.trackText()"))
        assertTrue("the lists come round before the style is exhausted", gate.contains("st.unread.firstOrNull()?.let"))
        assertTrue("the deeper search counts too", gate.contains("items.filter { it.mediaId in st.continuationFill.listed }"))
        assertTrue("with its singers' faith looked up", gate.contains("if (faith) askFoundFaith(deeper)"))
        assertTrue("nor is its singer taught the style", gate.contains("impliedStyle.takeIf { requested != null && vouched && !gateTarget.christian }"))
        val memory = File("src/main/kotlin/com/music/echo/reco/ArtistStyleMemory.kt").readText()
        assertTrue("what was taught wrong is corrected once", memory.contains("in 2..3) {") && ArtistStyleMemory.SCHEMA_VERSION == 4)
    }

    /** His log 37: «La Nueva tribu country cristiano» holds a hundred songs of a singer with country songs and corridos. */
    @Test
    fun `a list alone does not vouch for a singer of several musics`() {
        val said = StyleContinuity.saidStyles(
            listOf(
                "Alientto Musical" to listOf("Tierra distinta, mismo DIOS", "Country LATAM Stories"),
                "Alientto Musical" to listOf("Diez Huellas En El Camino", "El corrido de mi vida Pasada"),
                "Musica Viva" to listOf("DIGNO ES EL CORDERO | Country Worship Song 2026", null),
                "Nadie" to listOf("Salmo 23", null),
            ),
            setOf("country"),
        )
        assertEquals(setOf("country", "corridos"), said.getValue("alientto musical").keys)
        fun cand(id: String, title: String, artist: String, album: String? = null) = MusicRequestStyleGate.Cand(id, title, album, listOf(artist))
        fun ask(request: String, cands: List<MusicRequestStyleGate.Cand>) = MusicRequestStyleGate.judgeWithFallback(
            MusicRequestIntent.parse(request), cands, cands.map { it.id }.toSet(), emptySet(), MusicRequestStyleGate.Knowledge.EMPTY, 25, said,
        )
        val mixed = cand("ranchera", "Cuando DIOS me hablo en el campo", "Alientto Musical", "El cielo trae mi respaldo")
        val says = cand("says", "Tierra distinta, mismo DIOS", "Alientto Musical", "Country LATAM Stories")
        val worship = cand("worship", "DIGNO ES EL CORDERO | Country Worship Song 2026", "Musica Viva")
        assertEquals("a worship song in the style asked is of the style", listOf("worship"), ask("country cristiano", listOf(worship)).keptIds)
        val sameSinger = cand("same", "Mi Rey", "Musica Viva")
        val alone = (1..9).map { cand("alone$it", "Salmo $it", "Nadie") }
        val all = listOf(mixed) + alone + says + sameSinger
        val o = ask("country cristiano", all)
        assertFalse("the ranchera never plays", "ranchera" in o.keptIds)
        assertTrue(o.keptIds.containsAll(listOf("says", "same")))
        assertEquals("a singer nobody knows keeps the list's word", 9, o.keptIds.count { it.startsWith("alone") })
        assertEquals(setOf("salsa"), MusicRequestIntent.parse("salsa cristiana").styles)
        assertTrue("other musics too", ask("salsa cristiana", listOf(says, mixed) + alone).keptIds.all { it.startsWith("alone") })

        fun denied(style: String, vararg said: Pair<String, Int>) = StyleContinuity.listDenied(
            setOf(style), "Nadie", "Salmo 23", null, null, MusicStyle.GenreInfo(null, null), said.associate { (s, n) -> s to (1..n).map { "$s $it" }.toSet() },
        )
        assertTrue(denied("merengue", "bachata" to 2))
        assertFalse("one odd title is no evidence («Métele Dembow» of a reggaeton singer)", denied("reggaeton", "dembow" to 1, "rap" to 1))
        assertFalse("the same singer has both, and the list says which", denied("merengue", "merengue" to 1, "bachata" to 3))
        assertTrue(denied("country", "country" to 3, "corridos" to 1))
        assertTrue("his singer, with every list read", denied("country", "country" to 10, "corridos" to 1, "sierreno" to 1))
        assertFalse(
            "a group named after the music asked",
            StyleContinuity.listDenied(
                setOf("rap"), "Apóstoles del Rap", "Salmo 23", null, null, MusicStyle.GenreInfo(null, null),
                mapOf("rap" to setOf("a", "b"), "corridos" to setOf("c")),
            ),
        )
        assertFalse("gospel is the faith, not another music", denied("country", "country" to 48, "gospel" to 6))
        assertFalse("a norteño group with one bolero", denied("norteno", "norteno" to 20, "bolero" to 1))
        assertFalse("worship is no other music", denied("salsa", "salsa" to 1, "worship" to 9))
        assertFalse(denied("tumbados", "corridos" to 5))
        val ballad = StyleContinuity.saidStyles(listOf("V" to listOf("Así (Versión Balada)", null), "V" to listOf("Otra", "Salsa Viva"), "V" to listOf("Más", "Salsa Viva")), setOf("salsa"))
        assertEquals("a version tag says nothing and an album counts once", mapOf("salsa" to 1), ballad.getValue("v").mapValues { it.value.size })
    }

    @Test
    fun `what a past request taught against the singer's genre is forgotten`() {
        val memory = mapOf("a" to mapOf("country" to 9), "b" to mapOf("country" to 9), "c" to mapOf("salsa" to 9))
        assertEquals(setOf("b"), ArtistStyleMemory.migrated(memory, { artist, _ -> artist == "a" }) { it == "c" }.keys)
    }

    @Test
    fun `the request reads the lists' singers before judging`() {
        val source = File("src/main/kotlin/com/music/echo/playlistimport/AiPlaylistGenerator.kt").readText()
        assertTrue(source.contains("listSongs += songs"))
        assertTrue(source.contains("said = iad1tya.echo.music.reco.StyleContinuity.saidStyles("))
        assertTrue("one list does not fill it", source.contains("if (requireChristian) POOL_TARGET / (PLAYLISTS_USED + 1) else order.size"))
    }
}
