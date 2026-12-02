package iad1tya.echo.music.playback

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Owner 2026-12-02: «la cola inteligente … debe evaluar género, artista, año y religión o si es secular». */
class SmartQueueEraAndFaithTest {

    @Test
    fun aContextOfOneEraKeepsItsYearsWidenedByTheMargin() {
        val era = contextEraOf(listOf(1984, 1986, 1987, 1990), minKnown = 3)!!
        assertEquals(1976, era.from)
        assertEquals(1998, era.to)
    }

    @Test
    fun oneOddYearIsTrimmedAndAContextOfEveryDecadeHasNoEra() {
        // ten years: the outer tenth on each side goes, so one 2020 reissue does not stretch an 80s context
        val era = contextEraOf(listOf(1980, 1981, 1982, 1983, 1984, 1985, 1986, 1987, 1988, 2020), minKnown = 3)!!
        assertEquals(1981 - 8, era.from)
        assertEquals(1988 + 8, era.to)
        assertNull(contextEraOf(listOf(1970, 1985, 2000, 2020), minKnown = 3))
    }

    @Test
    fun tooFewKnownYearsSayNothing() {
        assertNull(contextEraOf(listOf(1990, 1991), minKnown = 3))
        assertNull(contextEraOf(emptyList(), minKnown = 1))
        assertEquals(1997, contextEraOf(listOf(2005), minKnown = 1)!!.from)
    }

    private val gate by lazy { File("src/main/kotlin/com/music/echo/playback/ExactStyleGate.kt").readText() }

    @Test
    fun aSecularContextRejectsProvablyChristianSongsButNeverItsOwnArtists() {
        val secular = gate.substringAfter("val secularContext =").substringBefore("val contextEra")
        assertTrue(secular.contains("requested == null && !gateTarget.christian"))
        assertTrue("most of the batch Christian means the context is not secular", secular.contains("* 2 < items.size"))
        assertTrue(gate.contains("(secularContext && christianEvidence(t) && !t.artists.any { it.trim().lowercase() in ownArtists })"))
    }

    @Test
    fun theEraOnlyRemovesKnownYearsOutsideItAndNeverStarvesTheQueue() {
        val era = gate.substringAfter("if (contextEra != null) {").substringBefore("// Row 655")
        assertTrue(era.contains("?.let { it !in contextEra } == true"))
        assertTrue(era.contains("artists.none { it.trim().lowercase() in ownArtists }"))
        assertTrue(era.contains("remaining >= minOf(minMatches, StyleContinuity.ENOUGH_TO_DROP_UNKNOWN)"))
        // a request («Pedir música») and an explicit style switch keep their own rules
        assertTrue(gate.contains("val contextEra = if (requested != null || override != null || languageOnly || gateTarget.era != null) null"))
    }
}
