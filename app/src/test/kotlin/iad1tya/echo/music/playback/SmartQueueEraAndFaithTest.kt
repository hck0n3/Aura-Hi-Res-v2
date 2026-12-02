package iad1tya.echo.music.playback

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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

    @Test
    fun aReissueSaysNothingAboutWhenTheSongIsFrom() {
        assertNull(songEraYear("Thriller 25 Super Deluxe Edition", 2008))
        assertNull(songEraYear("Romance (Remastered)", 2012))
        assertEquals(1982, songEraYear("Thriller", 1982))
        assertNull(songEraYear("Thriller", null))
    }

    @Test
    fun theFarthestLeaveFirstAndTheQueueNeverRunsDry() {
        // 8 playable, 7 outside the era: all but the floor's worth may go, the farthest first
        val outside = listOf(1 to 3, 2 to 20, 3 to 9, 4 to 1, 5 to 15, 6 to 2, 7 to 30)
        assertEquals(listOf(7, 2, 5, 3, 1, 6), eraDropOrder(outside, playable = 8, floor = 2))
        // already at the floor: nothing leaves
        assertTrue(eraDropOrder(listOf(0 to 5), playable = 2, floor = 2).isEmpty())
    }

    private val gate by lazy { File("src/main/kotlin/com/music/echo/playback/ExactStyleGate.kt").readText() }

    @Test
    fun aSecularContextRejectsOnlyProvablyChristianSongsNeverByTheArtistsName() {
        val proven = gate.substringAfter("fun provenChristian(t: TrackText): Boolean =").substringBefore("val faithInView")
        // row 41: «Christian Nodal», «Cristian Castro» — the artist's NAME never proves anything here
        assertTrue(proven.contains("GenreLane.laneOf(t.text)"))
        assertFalse(proven.contains("laneOfTrack"))
        assertTrue(gate.contains("(secularContext && provenChristian(t) && !t.artists.any { it.trim().lowercase() in ownArtists })"))
        // once the queue showed any faith it is never secular again (rows 503/554)
        assertTrue(gate.contains("if (faithInView) st.faithSeen = true"))
        assertTrue(gate.contains("val secularContext = requested == null && !st.faithSeen"))
    }

    @Test
    fun theEraIsDecidedOnceAndTheFillDoesNotCountWhatItWillDrop() {
        assertTrue(gate.contains("st.lockedEra = contextEraOf(years, minKnown)"))
        assertTrue(gate.contains("&& !outsideEra(i)"))
        assertTrue(gate.contains("eraDropOrder(outside, playable.size, minOf(minMatches, StyleContinuity.ENOUGH_TO_DROP_UNKNOWN))"))
        assertTrue(gate.contains("val contextEra = if (requested != null || override != null || languageOnly || gateTarget.era != null) null"))
        assertTrue("no album is asked for with Data Saver on", gate.contains("if (!st.eraDecided && !dataSaver)"))
    }
}
