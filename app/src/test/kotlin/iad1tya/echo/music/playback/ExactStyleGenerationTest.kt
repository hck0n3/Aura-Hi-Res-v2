package iad1tya.echo.music.playback

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Owner 2026-12-08 («cambia de golpe a un género que nada que ver»): the smart queue's style state belongs to ONE queue. The family the
 * tapped song's radio locked survives its list landing, and a gate still working for a queue the user left writes nothing.
 */
class ExactStyleGenerationTest {
    private val root: File = generateSequence(File("").absoluteFile) { it.parentFile }
        .firstOrNull { File(it, "settings.gradle.kts").isFile } ?: error("repo root not found")

    private fun main(path: String): String = File(root, "app/src/main/kotlin/com/music/echo/$path").readText()

    @Test
    fun `a gate of a queue the user left writes nothing into the new one`() {
        var queueGeneration = 1
        val st = ExactStyleState { queueGeneration }
        st.resetForNewQueue() // queue A
        queueGeneration = 2
        st.resetForNewQueue() // the user taps B before A's gate finishes
        assertNull(st.writeFor(1) { st.lockedFamilies = setOf("tropical") })
        assertNull(st.lockedFamilies)
        assertEquals(Unit, st.writeFor(2) { st.lockedFamilies = setOf("urbano") })
        assertEquals(setOf("urbano"), st.lockedFamilies)
    }

    @Test
    fun `the lock the queue's own gate wrote survives its list landing`() {
        var queueGeneration = 5
        val st = ExactStyleState { queueGeneration }
        st.resetForNewQueue()
        st.writeFor(5) { st.lockedFamilies = setOf("urbano") }
        // A generation bump that starts no new queue (the offline swap) still writes, and keeps the lock.
        queueGeneration = 6
        st.writeFor(6) { if (st.lockedFamilies.isNullOrEmpty()) st.lockedFamilies = setOf("tropical") }
        assertEquals(setOf("urbano"), st.lockedFamilies)
        val playQueue = main("playback/MusicService.kt").substringAfter("fun playQueue(").substringBefore("\n    fun ")
        assertEquals("one reset per playQueue, before its list loads", 1, Regex("exactStyle\\.resetForNewQueue\\(\\)").findAll(playQueue).count())
        assertTrue(playQueue.indexOf("exactStyle.resetForNewQueue()") < playQueue.indexOf("generation = myGeneration,"))
    }

    @Test
    fun `every write of the gate is the caller's queue's`() {
        val gate = main("playback/ExactStyleGate.kt")
        assertTrue(gate.contains("st.writeFor(generation) { if (stable != null && st.lockedStyles == null) st.lockedStyles = stable }"))
        assertTrue(gate.contains("st.writeFor(generation) { if (st.lockedFamilies.isNullOrEmpty() && chosen.isNotEmpty()) st.lockedFamilies = chosen }"))
        assertTrue(gate.contains("if (!languageOnly && !styleFree) st.writeFor(generation) { st.laneFamilies = lane.families }"))
        assertTrue(gate.contains("if (!styleFree) st.writeFor(generation) {\n        st.follow.value = StyleContinuity.Follow("))
        assertTrue(gate.contains("st.writeFor(generation) {\n        if (st.gatedIds.size > GATED_IDS_CAP) st.gatedIds.clear()"))
        assertTrue(gate.contains("synchronized(this) { generation = currentGeneration() }"))
        val chip = main("playback/MusicService.kt").substringAfter("fun selectAutoplayChip(chip: AutoplayChip) {").substringBefore("\n    }\n")
        assertTrue(chip.indexOf("queueGeneration != chipGeneration) return@launch") in 0 until chip.indexOf("exactStyle.chipSteered = true"))
        // The chip belongs to the queue it was tapped on, not to the one there after its wait for an in-flight seed.
        assertTrue(chip.indexOf("val chipGeneration = queueGeneration") in 0 until chip.indexOf("scope.launch(SilentHandler)"))
        assertTrue(chip.contains("if (radioSeedInFlight || queueGeneration != chipGeneration) {"))
        // An abandoned chip undoes its steer unless a new queue already reset it (a bump without reset: the offline switch).
        assertTrue(chip.contains("if (exactStyle.generation > chipGeneration) return"))
        // Every path that leaves the chip unapplied (empty gate, nothing to append, stale, an exception) undoes it, once, in finally.
        assertTrue(chip.indexOf("undoSteer = ::restoreSteer") in 0 until chip.indexOf("exactStyle.chipSteered = true"))
        assertTrue(chip.contains("if (!applied) {\n                    undoSteer?.invoke()"))
        assertEquals(1, Regex("restoreSteer\\(\\)").findAll(chip).count())
        // The automix top-up does not vote the queue's family while the tapped song's own list is still loading.
        val topUp = main("playback/MusicService.kt").substringAfter("private fun topUpAutomixThroughGate(").substringBefore("\n    }\n")
        assertTrue(topUp.contains("initialLoadPendingGeneration == queueGeneration) return"))
        // The lane fill writes for the caller's queue, never for whatever queue is current when it runs.
        assertTrue(gate.contains("laneFillPage(seedArtists) { relatedOk(it) }"))
        assertTrue(gate.contains("service.laneFillPage(generation, artists, ok)"))
        val fill = gate.substringAfter("private suspend fun MusicService.laneFillPage(").substringBefore("\n}\n")
        assertTrue(fill.contains("    generation: Int,\n") && !fill.contains("st.generation"))
    }
}
