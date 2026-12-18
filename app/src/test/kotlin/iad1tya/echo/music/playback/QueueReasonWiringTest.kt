package iad1tya.echo.music.playback

import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Registry row 1681 — «¿Por qué suena esta?»: the reason is taken from the terms that ordered the song, travels with the batch
 * into the queue only for the infinite queue's own songs, is dropped for what the user queues, and is drawn under the song in
 * both queue lists (sheet, wide pane; the TV opens the same sheet). Never logged. Pinned in source, like the other guard tests.
 */
class QueueReasonWiringTest {
    private val root: File by lazy {
        generateSequence(File("").absoluteFile) { it.parentFile }
            .firstOrNull { File(it, "settings.gradle.kts").isFile } ?: error("repo root not found")
    }

    private fun main(path: String) =
        File(root, "app/src/main/kotlin/com/music/echo/$path").also { assertTrue("$path se movió", it.isFile) }.readText()

    @Test
    fun `the reason comes from the same terms that ordered the smart batch`() {
        val service = main("playback/MusicService.kt")
        val ordered = service.substringAfter("internal suspend fun List<MediaItem>.orderedByTaste(").substringBefore("// Artist spacing and the exploration quota moved")
        val block = ordered.substringAfter("// Row 1681: what decided this song").substringBefore("Triple(mi, orderKey, heard)")
        assertTrue(block.contains("if (strictNoRepeat && m != null && mi.mediaId.isNotEmpty())"))
        assertTrue(block.contains("if (chainLift <= 0.0) null else"))
        assertTrue(block.contains("chainSong = chainLift > 0.0 && m.id in chained.songs"))
        assertTrue(block.contains("if (keepOrder || offFaith || p == null || taste <= 0.0) null else"))
        assertTrue(block.contains("discover = focus == SmartQueueFocus.DISCOVER"))
        // only the songs the batch returns wait for their append
        assertTrue(ordered.contains("unheard.forEach { mi -> batchReasons[mi.mediaId]?.let { smartReasonPending[mi.mediaId] = it } }"))
        assertTrue(ordered.contains("if (smartReasonPending.size > PERSISTED_NO_REPEAT_LIMIT) smartReasonPending.clear()"))
    }

    @Test
    fun `only the infinite queue's appended songs carry one, per queue and capped`() {
        val service = main("playback/MusicService.kt")
        val tail = service.substringAfter("internal fun rememberSmartTail(").substringBefore("\n    }\n")
        assertTrue(tail.contains("_queueReasons.value = emptyMap() // Row 1681"))
        assertTrue(tail.contains("smartReasonPending.remove(mi.mediaId)"))
        assertTrue(tail.contains("if (next.size > QueueReason.CAP)"))
        val queued = service.substringAfter("private fun rememberQueuedItems(").substringBefore("\n    }\n")
        assertTrue(queued.contains("forgetQueueReasons(items.map { it.mediaId })"))
        val playQueue = service.substringAfter("    fun playQueue(").substringBefore("\n    fun ")
        assertTrue(playQueue.contains("_autoplayChips.value = emptyList()\n        _queueReasons.value = emptyMap()"))
        assertFalse("never logged", Regex("Timber[^\\n]*(queueReason|QueueReason|batchReasons|smartReasonPending)").containsMatchIn(service))
    }

    @Test
    fun `both queue lists draw it as one small line under the song`() {
        val queue = main("ui/newui/AuraQueue.kt")
        assertTrue(queue.contains("val queueReasons by playerConnection.service.queueReasons.collectAsState()"))
        assertTrue(Regex("note = auraQueueReasonText\\(queueReasons\\[window\\.mediaItem\\.mediaId]\\)").findAll(queue).count() == 2)
        val text = queue.substringAfter("private fun auraQueueReasonText(").substringBefore("\n}\n")
        for (res in listOf("queue_reason_chain_song", "queue_reason_chain_artist", "queue_reason_liked_artist", "queue_reason_discover", "queue_reason_similar")) {
            assertTrue(res, text.contains("R.string.$res"))
        }
        val row = main("ui/newui/AuraPrimitives.kt").substringAfter("fun AuraRow(").substringBefore("\n}\n")
        assertTrue(row.contains("note: String? = null,"))
        assertTrue(row.contains("if (note != null) {"))
        assertTrue(row.substringAfter("if (note != null) {").contains("maxLines = 1,"))
        for (loc in listOf("values", "values-es")) {
            val res = File(root, "app/src/main/res/$loc/echo_strings.xml").readText()
            assertTrue(loc, res.contains("name=\"queue_reason_liked_artist\""))
            assertTrue(loc, res.contains("name=\"queue_reason_similar\""))
        }
    }
}
