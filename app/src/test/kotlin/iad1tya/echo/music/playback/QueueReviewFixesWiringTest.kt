package iad1tya.echo.music.playback

import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Registry rows 1681/1682, fresh-eyes review (2026-12-18): the wiring of the five fixes, pinned in source like the other guards.
 */
class QueueReviewFixesWiringTest {
    private val root: File by lazy {
        generateSequence(File("").absoluteFile) { it.parentFile }
            .firstOrNull { File(it, "settings.gradle.kts").isFile } ?: error("repo root not found")
    }

    private fun main(path: String) =
        File(root, "app/src/main/kotlin/com/music/echo/$path").also { assertTrue("$path se movió", it.isFile) }.readText()

    private val service by lazy { main("playback/MusicService.kt") }
    private val ordered by lazy {
        service.substringAfter("internal suspend fun List<MediaItem>.orderedByTaste(").substringBefore("// Artist spacing and the exploration quota moved")
    }

    @Test
    fun `a song never measured takes its artist's typical tempo, read once from what was measured`() {
        val pass = ordered.substringAfter("val energyTempos = queued?.tempos.orEmpty()").substringBefore("// No fresh candidates left?")
        assertTrue(pass.contains("val artistTempo = artistTypicalTempos(energyTempos)"))
        assertTrue(pass.contains("energyTempos[mi.mediaId] ?: QueueEnergy.artistKey(mi.metadata?.artists?.firstOrNull()?.name)?.let { artistTempo[it] }"))
        val typical = service.substringAfter("private suspend fun artistTypicalTempos(").substringBefore("\n    }\n")
        assertTrue(typical.contains("artistTempoCache?.takeIf { it.first == tempos }?.let { return it.second }"))
        assertTrue(typical.contains("withContext(Dispatchers.IO) { database.syncSongRows(tempos.keys.toList()) }"))
        assertTrue(typical.contains("QueueEnergy.artistTempos("))
        assertFalse("nothing logged", typical.contains("Timber"))
        // the saved measures load on every song change, «Transición DJ» on or off (the probe is on every player)
        val dj = main("playback/DjMixEngine.kt").substringAfter("internal fun MusicService.djMixOnMainTransition(").substringBefore("\n}\n")
        assertTrue(dj.indexOf("djMixEnsureLoaded()") < dj.indexOf("if (id == null || !djMixActive()"))
    }

    @Test
    fun `the energy pass never crosses the sunk songs`() {
        val pass = ordered.substringAfter("val energyTempos = queued?.tempos.orEmpty()").substringBefore("// No fresh candidates left?")
        assertTrue(pass.contains("sunk = { mi -> mi.metadata?.id?.let { it in deprioritized } == true },"))
        val energy = main("playback/QueueEnergy.kt")
        assertTrue(energy.contains("if ((a..b).any { sunkFlags[order[it]] != sunkFlags[ia] }) continue"))
    }

    @Test
    fun `te gusta only for the primary artist he really plays, never held back by genre or faith`() {
        val block = ordered.substringAfter("// Row 1681: what decided this song").substringBefore("Triple(mi, orderKey, heard)")
        val liked = block.substringAfter("val likedArtist = ").substringBefore("batchReasons[mi.mediaId] = ")
        assertTrue(liked.contains("m.artists.firstOrNull()?.name?.takeIf { primary ->"))
        assertTrue(liked.contains("!offGenre && QueueReason.likedEnough("))
        assertTrue(liked.contains("artistVariants(primary).maxOfOrNull(p::artistWeight)"))
        assertFalse("not any artist of the song", liked.contains("isKnownArtist"))
        val taste = main("reco/AffinityEngine.kt").substringAfter("fun artistWeight(name: String): Double {").substringBefore("\n    }\n")
        assertTrue(taste.contains("artistWeightByName[name.lowercase()]"))
        assertFalse("no genre or lane bonus", taste.contains("genreScore") || taste.contains("laneFits"))
    }

    @Test
    fun `the chain reasons speak of what was playing`() {
        val es = File(root, "app/src/main/res/values-es/echo_strings.xml").readText()
        assertTrue(es.contains("<string name=\"queue_reason_chain_song\">Sueles ponerla después de lo que estaba sonando</string>"))
        assertTrue(es.contains("<string name=\"queue_reason_chain_artist\">Sueles poner a %1\$s después de lo que estaba sonando</string>"))
        val en = File(root, "app/src/main/res/values/echo_strings.xml").readText()
        assertTrue(en.contains("<string name=\"queue_reason_chain_song\">You often play it after what was playing</string>"))
        assertTrue(en.contains("<string name=\"queue_reason_chain_artist\">You often play %1\$s after what was playing</string>"))
    }

    @Test
    fun `the offline swap keeps the reasons of the queue that goes on`() {
        val swap = service.substringAfter("private fun applyOfflineSwap(").substringBefore("\n    }\n")
        assertTrue(swap.contains("val reasonsKept = queueReasonsGeneration == queueGeneration"))
        assertTrue(swap.indexOf("val reasonsKept") < swap.indexOf("queueGeneration++"))
        assertTrue(swap.contains("if (reasonsKept) queueReasonsGeneration = queueGeneration"))
        val tail = service.substringAfter("internal fun rememberSmartTail(").substringBefore("\n    }\n")
        assertTrue(tail.contains("if (queueReasonsGeneration != queueGeneration) {\n            _queueReasons.value = emptyMap() // Row 1681"))
    }
}
