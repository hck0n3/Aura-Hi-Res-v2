package iad1tya.echo.music.playback

import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Registry row 2134 (owner 2026-12-23): the unknown singers of a Christian search are looked up before they are judged, a late answer
 * takes them out of the queue, and the coarse list filter yields to the style the songs are known to have.
 */
class QueueNeverDriftsWiringTest {
    private fun source(path: String): String {
        val root = generateSequence(File("").absoluteFile) { it.parentFile }
            .firstOrNull { File(it, "settings.gradle.kts").isFile } ?: error("could not locate the repository root")
        return File(root, "app/src/main/kotlin/com/music/echo/$path").readText()
    }

    private val gate by lazy { source("playback/ExactStyleGate.kt") }

    @Test
    fun `unknown singers are asked about before the search's songs are judged`() {
        val admit = gate.substringAfter("suspend fun admit(").substringBefore("return fresh.size")
        val ask = admit.indexOf("if (faithSource && lane.christian) askFoundFaith(fresh)")
        assertTrue(ask >= 0 && ask < admit.indexOf("judged.add(judge(mi, fromSearch, searchFaith, genericSearch))"))
        val lookup = gate.substringAfter("suspend fun askFoundFaith(").substringBefore("// Row 503: a Christian context may still SEARCH")
        assertTrue(lookup.contains("GenreCache.enrich(service, names, onlyWifi = true, reserved = true)"))
        assertTrue("one bounded wait", lookup.contains("withTimeoutOrNull(faithWaitLeft) { asking.join() }"))
        assertTrue("judged with the answer", lookup.contains("faithSources = iad1tya.echo.music.reco.ArtistFaith.stored(service, genres)"))
        assertTrue("never while the music waits", gate.contains("var faithWaitLeft = if (resumeAfterSeed || advanceIntoRadioRequested) 0L"))
    }

    @Test
    fun `a late answer takes the secular singer out, and only that`() {
        assertTrue(gate.contains("if (lane.christian) dropQueuedRevokedFaith(generation, ownArtists, keptIds)"))
        val late = gate.substringAfter("if (faithLate) scope.launch").substringBefore("st.writeFor(generation)")
        assertTrue("what iTunes' budget left out is asked again", late.contains("GenreCache.enrich(service, left, onlyWifi = true, reserved = true)"))
        assertTrue(gate.contains("if (!inTime || left.isNotEmpty()) faithLate = true"))
        val drop = gate.substringAfter("private suspend fun MusicService.dropQueuedRevokedFaith(").substringBefore("\n}\n")
        assertTrue("waits for the batch to land", drop.contains(".mediaId in batch }"))
        assertTrue(drop.contains("ArtistFaith.searchVouchRevoked("))
        assertTrue(drop.contains("!t.artists.any { it.trim().lowercase() in ownArtists }"))
        assertTrue(drop.contains("GenreLane.laneOf(t.text) != GenreLane.CHRISTIAN"))
        assertTrue(drop.contains("!isQueuedByHand(it.mediaId)"))
        assertTrue(drop.contains("spareNext = isCrossfading || fadingPlayer != null || secondaryPlayer != null"))
        assertTrue("never left empty", drop.contains("startRadioSeamlessly()") && drop.contains("maybeLoadMoreQueuePages("))
    }

    @Test
    fun `a title counts once and the log says where the style came from`() {
        assertTrue(gate.contains("ArtistStyleMemory.learn(service, observations, evidence)"))
        assertTrue(gate.contains("ArtistStyleMemory.learn(this, said.map { name to it.first }, said.map { it.second })"))
        val log = gate.substringAfter("\"STYLE_GATE style seed: %s\"").substringBefore("\n    )")
        assertTrue(log.contains("styleSource(it)"))
        assertFalse("never a name or a title", log.contains(".primary") || log.contains(".text"))
    }

    @Test
    fun `the list filter yields to the known style`() {
        val engine = source("playback/RadioContinuationEngine.kt")
        assertTrue(engine.contains("CollectionContinuation.labelHidesStyle(it, listTitleStyle, exactStylesOf(pool))"))
    }
}
