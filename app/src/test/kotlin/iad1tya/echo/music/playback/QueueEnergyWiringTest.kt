package iad1tya.echo.music.playback

import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Registry row 1682 — «Cola con energía suave»: the pass runs last, only on the infinite queue's own batches, after the artist
 * spacing, with tempos already stored (no new measuring), captured on the player thread; the log carries counts only.
 */
class QueueEnergyWiringTest {
    private val root: File by lazy {
        generateSequence(File("").absoluteFile) { it.parentFile }
            .firstOrNull { File(it, "settings.gradle.kts").isFile } ?: error("repo root not found")
    }

    private fun main(path: String) =
        File(root, "app/src/main/kotlin/com/music/echo/$path").also { assertTrue("$path se movió", it.isFile) }.readText()

    @Test
    fun `only the infinite queue's own batches, after every ordering rule`() {
        val service = main("playback/MusicService.kt")
        val ordered = service.substringAfter("internal suspend fun List<MediaItem>.orderedByTaste(").substringBefore("// Artist spacing and the exploration quota moved")
        assertTrue(ordered.contains("RadioQueueShaping.spacedByArtist(rankedUnheard, queued?.tailArtists.orEmpty())"))
        val pass = ordered.substringAfter("val energyTempos = queued?.tempos.orEmpty()").substringBefore("// No fresh candidates left?")
        assertTrue(pass.contains("if (strictNoRepeat && !keepOrder && !usePattern && energyTempos.isNotEmpty())"))
        assertTrue(pass.contains("items = shaped,"))
        assertTrue(pass.contains("leadingArtists = queued?.tailArtists.orEmpty(),"))
        assertTrue(pass.contains("QueueEnergy.isNight(java.time.LocalTime.now().hour)"))
        assertTrue(pass.contains("\"QUEUE energy reordered=%d known=%d night=%b\", smooth.moved, smooth.known, night"))
        assertTrue(pass.contains("} else {\n            shaped\n        }"))
        // the spacing pass runs first, the energy pass on what it returns; the no-repeat stamps and the return use the result
        assertTrue(ordered.indexOf("val shaped = if (usePattern") < ordered.indexOf("val unheard = if (strictNoRepeat && !keepOrder && !usePattern"))
        assertTrue(ordered.contains("return if (unheard.isNotEmpty() || strictNoRepeat) unheard else heardTail"))
    }

    @Test
    fun `row 1710 - without any measured tempo the same pass runs on the genre class, read off the main thread`() {
        val service = main("playback/MusicService.kt")
        val ordered = service.substringAfter("internal suspend fun List<MediaItem>.orderedByTaste(").substringBefore("// Artist spacing and the exploration quota moved")
        assertTrue(ordered.contains("withContext(Dispatchers.IO) { genreClassesOf(this@MusicService,"))
        val pass = ordered.substringAfter("val energyTempos = queued?.tempos.orEmpty()").substringBefore("// No fresh candidates left?")
        val byClass = pass.substringAfter("}.let { list ->")
        assertTrue(byClass.contains("val batchTempos = if (!strictNoRepeat || keepOrder || usePattern || candidateClasses.isEmpty()) Int.MAX_VALUE else {"))
        // fresh review: decided on this batch's songs, never on the whole stored tempo file (kept even with «Transición DJ» off)
        assertTrue(byClass.contains("energyTempos[mi.mediaId] != null ||"))
        assertTrue(byClass.contains("if (batchTempos >= 2) list else {"))
        assertTrue(byClass.contains("tempoOf = { mi -> QueueEnergy.classStep(candidateClasses[mi.mediaId]) },"))
        assertTrue(byClass.contains("\"QUEUE energy-class reordered=%d known=%d night=%b\", byClass.moved, byClass.known, night"))
        // the moment lift reads the class too
        assertTrue(ordered.contains("candidateClasses[mi.mediaId]) *"))
        assertTrue(ordered.contains("candidateClasses[mi.mediaId],\n                        ),"))
        val dj = main("playback/DjMixEngine.kt")
        assertTrue(dj.contains("runCatching { genreClassesOf(this@djMixLearnGenres, wanted) }.getOrNull()"))
    }

    @Test
    fun `tempos are the ones already stored, read on the player thread`() {
        val service = main("playback/MusicService.kt")
        val snap = service.substringAfter("internal fun liveQueueSnapshot(").substringBefore("\n    }\n")
        assertTrue(snap.contains("if (djMix.factsLoaded) for ((id, f) in djMix.facts) QueueEnergy.tempoOf(f.bpmA, f.bpmZ)?.let { tempos[id] = it }"))
        assertTrue(snap.contains("return LiveQueueSnapshot(ids, keys, tailArtists, tailId, tempos)"))
        val energy = main("playback/QueueEnergy.kt")
        for (forbidden in listOf("DjAudioProbe", "DjBeatAnalysis", "Timber", "arm(")) assertFalse(forbidden, energy.contains(forbidden))
        assertTrue(energy.contains("if (abs(ia - b) > MAX_SHIFT || abs(ib - a) > MAX_SHIFT) continue"))
        assertTrue(energy.contains("spaced.first <= baseSpacing.first && spaced.second <= baseSpacing.second"))
    }
}
