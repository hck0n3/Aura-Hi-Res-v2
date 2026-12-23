package iad1tya.echo.music.playback

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Registry row 2135 (owner 2026-12-23): «antes… también me salía lo que había reconocido en tiempo real y para corregir la cola manual».
 * «Siguiendo: …» shows from the start of an album or list, not only once the smart queue judged its first batch.
 */
class StyleFollowAlwaysShownGuardTest {
    private fun source(path: String): String {
        val root = generateSequence(File("").absoluteFile) { it.parentFile }
            .firstOrNull { File(it, "settings.gradle.kts").isFile } ?: error("could not locate the repository root")
        return File(root, "app/src/main/kotlin/com/music/echo/$path").readText()
    }

    private val gate by lazy { source("playback/ExactStyleGate.kt") }

    @Test
    fun `the queue shows what is recognised before the first batch, and asks for it`() {
        val queue = source("ui/newui/AuraQueue.kt")
        assertTrue(queue.contains("follow = styleFollow ?: styleFollowPreview,"))
        assertTrue(queue.contains("if (styleFollow == null && !isListenTogetherGuest) playerConnection.refreshStylePreview()"))
    }

    @Test
    fun `a correction made before the first batch is shown at once`() {
        assertTrue(gate.substringAfter("internal fun MusicService.setExactStyleOverride(").substringBefore("\n}\n").contains("refreshStylePreview()"))
        assertTrue(gate.substringAfter("internal fun MusicService.rebuildQueueForFaith(").substringBefore("\n}\n").contains("refreshStylePreview()"))
        val preview = gate.substringAfter("internal fun MusicService.refreshStylePreview()").substringBefore("\n}\n")
        // Row 999: not under a chip or a mood; rule 7: a sample, never the whole list.
        assertTrue(preview.contains("if (st.chipSteered || activeMoodParams != null)") && preview.contains("i % step == 0"))
        // The coarse filter before the gate does not undo the correction.
        assertTrue(source("playback/RadioContinuationEngine.kt").contains("exactStyle.override != null || it == setOf("))
        assertTrue(preview.contains("val override = st.override") && preview.contains("st.faithOverride ?:"))
    }

    @Test
    fun `the preview is only for the screen and starts clean with each queue`() {
        assertTrue(gate.substringAfter("fun resetForNewQueue()").substringBefore("gatedIds.clear()").contains("followPreview.value = null"))
        // Declared once and filled once; every other mention only clears it: no batch reads it.
        assertEquals(Regex("followPreview\\.value").findAll(gate).count(), Regex("followPreview\\.value = ").findAll(gate).count())
        assertEquals(2, Regex("followPreview(?=\\.value = StyleContinuity| = Mutable)").findAll(gate).count())
    }
}
