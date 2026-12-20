package iad1tya.echo.music.playback

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.File

/**
 * Row 1722 (owner 2026-12-20: «Has que el registro registre toda la parte inteligente para medirlo todo como se debe»): each song
 * that sounds, each batch's way through the filters, repeats and a summary every 10 songs; counts and song ids only.
 */
class QueueTraceTest {
    @Before
    fun reset() = QueueTrace.resetForTest()

    @Test
    fun `gaps, ends and the funnel line`() {
        assertEquals(1, QueueTrace.gapOf(listOf("a", "b"), "b"))
        assertEquals(2, QueueTrace.gapOf(listOf("a", "b"), "a"))
        assertNull(QueueTrace.gapOf(listOf("a"), "c"))
        assertNull(QueueTrace.gapOf(listOf("a"), null))
        assertEquals(QueueTrace.End.FULL, QueueTrace.endOf(natural = true, userSkip = false, heardMs = 200_000, earlyMs = 30_000))
        assertEquals(QueueTrace.End.SKIP, QueueTrace.endOf(natural = false, userSkip = true, heardMs = 5_000, earlyMs = 30_000))
        assertEquals(QueueTrace.End.NEXT, QueueTrace.endOf(natural = false, userSkip = true, heardMs = 90_000, earlyMs = 30_000))
        assertEquals(QueueTrace.End.MOVED, QueueTrace.endOf(natural = false, userSkip = false, heardMs = 5_000, earlyMs = 30_000))
        val funnel = QueueTrace.Funnel()
        funnel.step("page", 20)
        funnel.step("style", 4)
        assertEquals("page=20 style=4", funnel.toString())
    }

    @Test
    fun `repeats and a summary every 10 songs`() {
        val sources = QueueTrace.Source.values()
        var summary: String? = null
        for (i in 0 until QueueTrace.SUMMARY_EVERY) {
            val id = "trace-song-$i"
            val repeat = QueueTrace.repeatOf(id, "trace-artist")
            if (i > 0) assertEquals("artist@1", repeat)
            summary = QueueTrace.noteEnded(id, "trace-artist", sources[i % 2], QueueTrace.End.FULL, repeat)
            if (i < QueueTrace.SUMMARY_EVERY - 1) assertNull(summary)
        }
        val line = summary!!
        assertTrue(line, line.startsWith("songs=10 aura=5/0 yt=5/0 lib=0/0 user=0/0 songRepeat=0 artistRepeat=9"))
        assertEquals("song@1", QueueTrace.repeatOf("trace-song-9", "x"))
        assertEquals(1, QueueTrace.artistsSoon(listOf("trace-artist", "other", null)))
        assertEquals(2, QueueTrace.artistsSoon(listOf("trace-artist", "now-playing"), playingNow = "now-playing"))
    }

    @Test
    fun `a list the user chose does not count as the queue repeating an artist`() {
        var summary: String? = null
        for (i in 0 until QueueTrace.SUMMARY_EVERY) {
            val repeat = QueueTrace.repeatOf("user-song-$i", "album-artist")
            summary = QueueTrace.noteEnded("user-song-$i", "album-artist", QueueTrace.Source.USER, QueueTrace.End.FULL, repeat)
        }
        assertTrue(summary!!, summary.contains("user=10/0 songRepeat=0 artistRepeat=0"))
    }

    @Test
    fun `wired into the song change, the batch append, the page's filters and the style`() {
        val root = generateSequence(File("").absoluteFile) { it.parentFile }.first { File(it, "app/src/main").isDirectory }
        val src = { p: String -> File(root, "app/src/main/kotlin/com/music/echo/$p").readText() }
        val listen = src("playback/ListenLearning.kt")
        assertTrue(listen.contains("if (allowed) traceEnded(ended, heardMs, reason, appMovedOn, endedSmart, endedLift, endedReason, endedShuffled)"))
        assertTrue(listen.contains("\"QUEUE_SONG id=%s src=%s batch=%s pos=%s why=%s end=%s heard=%ds shuffle=%b rep=%s\""))
        val service = src("playback/MusicService.kt")
        assertTrue(service.contains("\"QUEUE_BATCH added=%d aura=%d yt=%d artistSoon=%d ahead=%d\""))
        assertTrue(service.contains("if (styleGateQueue) Timber.tag(TAG).i(\"QUEUE_FUNNEL site=pagination %s\", funnel)"))
        for (step in listOf("page", "withAura", "notDisliked", "lane", "unheard", "style", "ordered")) {
            assertTrue(step, service.contains("funnel.step(\"$step\", next.size)"))
        }
        assertTrue(src("playback/ExactStyleGate.kt").contains("QueueTrace.noteStyleChange()"))
        // Review: learned styles are written as «new» (row 1670), a page's outcome is written, a local song's path never is.
        assertTrue(src("playback/ExactStyleGate.kt").contains("before.applied.map { MusicStyle.logId(it) }"))
        assertTrue(service.contains("\"QUEUE_FUNNEL_END appended=%d stale=%b\""))
        assertTrue(listen.contains("if (ended.id.isLocalMediaId()) \"local\" else ended.id"))
        assertTrue(service.contains("player.currentMediaItem?.mediaId?.let { notRecommendedSkipped.add(it) }"))
        // One line per song for the lyrics providers that had nothing.
        val lyrics = src("lyrics/LyricsHelper.kt")
        assertTrue(lyrics.contains("\"Lyrics providers with nothing for this song: %d (%s) found=%b\""))
        assertFalse(lyrics.contains("\"Lyrics provider %s returned no lyrics (%s)\""))
    }
}
