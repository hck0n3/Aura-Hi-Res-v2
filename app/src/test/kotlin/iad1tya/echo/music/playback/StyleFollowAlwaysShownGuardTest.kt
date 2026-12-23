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
        assertTrue(preview.contains("val override = st.override") && preview.contains("st.faithOverride ?:"))
    }

    @Test
    fun `the preview is only for the screen and starts clean with each queue`() {
        assertTrue(gate.substringAfter("fun resetForNewQueue()").substringBefore("gatedIds.clear()").contains("followPreview.value = null"))
        // Declared, cleared and written: no batch reads it.
        assertEquals(3, Regex("followPreview(?=\\.value| = Mutable)").findAll(gate).count())
    }
}
