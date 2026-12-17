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
    fun theEraRanksAndNeverExcludes() {
        assertEquals(0, eraTier(0, outside = false))
        assertEquals(1, eraTier(0, outside = true))
        assertEquals(2, eraTier(1, outside = true))
        assertEquals(iad1tya.echo.music.reco.ContextLane.MAX_TIER, eraTier(3, outside = true))
        assertNull("an excluded song stays excluded, the era never brings one in", eraTier(null, outside = true))
    }

    private val gate by lazy { File("src/main/kotlin/com/music/echo/playback/ExactStyleGate.kt").readText() }

    @Test
    fun aSecularContextRejectsOnlyProvablyChristianSongsNeverByTheArtistsName() {
        val proven = gate.substringAfter("fun provenChristian(t: TrackText): Boolean =").substringBefore("val contextFaith")
        // the cut must land on the function's end, or the checks below read the rest of the file (owner 2026-12-16)
        assertTrue(proven.length in 1..1000)
        // row 41: «Christian Nodal», «Cristian Castro», «(feat. Christian Nodal)» — no name or title word proves anything here
        assertFalse(proven.contains("laneOfTrack"))
        assertFalse(proven.contains("laneOf("))
        assertTrue(proven.contains("christianTags"))
        assertTrue(gate.contains("(secularContext && provenChristian(t) && !t.artists.any { it.trim().lowercase() in ownArtists })"))
        // the context decides once (rows 503/554/580): a Christian context is never secular; a provably Christian batch stands it down
        assertTrue(gate.contains("if (contextFaith) st.faithSeen = true"))
        // owner 2026-12-16 (row 41): a collection's twentieth counts proven Christian songs, never an artist's name
        assertTrue(gate.contains("poolTexts.count { provenChristian(it) } * 20 >= poolTexts.size"))
        assertTrue(gate.contains("items.count { provenChristian(it.trackText()) } * 2 >= items.size"))
        assertTrue(gate.contains("val secularContext = requested == null && !st.faithSeen"))
    }

    private val service by lazy { File("src/main/kotlin/com/music/echo/playback/MusicService.kt").readText() }

    /** Owner 2026-12-16 (Elvis Crespo → música cristiana, row 309): the taste order never lifts a song against the seed's faith. */
    @Test
    fun theTasteOrderGivesNoLiftToASongProvenAgainstTheSeedsFaith() {
        // the gate records the seed's faith once known (a request keeps its own rules); a new queue forgets it
        assertTrue(gate.contains("st.seedFaith = if (st.faithSeen) true else if (seedSecular || seedPageSecular) false else st.seedFaith"))
        assertTrue(gate.contains("        seedFaith = null\n"))
        // proven only — never a name or a title word on the Christian side (row 41); unknown faith marks nothing (row 999)
        val helper = gate.substringAfter("internal suspend fun MusicService.faithMismatchIds(").substringBefore("\n}\n")
        assertTrue(helper.contains("val seedChristian = exactStyle.seedFaith ?: return emptySet()"))
        val proven = helper.substringAfter("val proven =").substringBefore("val mismatch")
        assertFalse(proven.contains("laneOf"))
        // every lift stands down for such a song, demotions stay, nothing is dropped
        assertTrue(service.contains("val faithOff = if (keepOrder) emptySet<String>() else faithMismatchIds(filtered)"))
        assertTrue(service.contains("val pull = TailRerank.pull(taste, coRel).let { if (offFaith) it.coerceAtMost(0.0) else it }"))
        assertTrue(service.contains("if (m == null || offGenre || offFaith) 0 else"))
        assertTrue(service.contains("if (focus == SmartQueueFocus.DISCOVER || offGenre || offFaith) it.coerceAtMost(0.0) else it"))
    }

    /** Owner 2026-12-16 (row 309): a failed lookup of the seed artist's genre is asked once more per queue, never in a loop. */
    @Test
    fun theSeedArtistsFailedGenreLookupIsAskedOnceMorePerQueue() {
        val cache = File("src/main/kotlin/com/music/echo/reco/GenreCache.kt").readText()
        // review 2026-12-16: only when the network preference allows it, and the mark stays unless an answer came
        assertTrue(cache.contains("if (key !in failedThisSession || !mayUseNetwork(context)) return"))
        assertTrue(cache.contains("if (!has(context, key)) failedThisSession.add(key)"))
        // the batch that saw it fail only notes it; the next one asks; none after that
        assertTrue(gate.contains("!st.seedGenreRetry.compareAndSet(0, 1)"))
        assertTrue(gate.contains("if (st.seedGenreRetry.compareAndSet(1, 2)) {"))
        assertTrue(gate.contains("GenreCache.retryFailed(service, seedName)"))
        assertTrue(gate.contains("        seedGenreRetry.set(0)\n"))
    }

    @Test
    fun theEraIsDecidedOnceFromDistinctAlbumsAndOnlyRanks() {
        assertTrue(gate.contains("st.lockedEra = contextEraOf(years, minKnown)"))
        assertTrue(gate.contains("context.distinctBy { it.album?.id }"))
        assertTrue(gate.contains("if (eraLeads) eraTier(t, outsideEra(i)) else t"))
        assertTrue("the era only leads when the batch has enough same-era songs", gate.contains("inEraProven >= ERA_MIN_IN_ERA"))
        assertTrue(gate.contains("val contextEra = if (requested != null || override != null || languageOnly || gateTarget.era != null) null"))
        assertTrue("no album is asked for with Data Saver on", gate.contains("if (!st.eraDecided && !dataSaver)"))
    }
}
