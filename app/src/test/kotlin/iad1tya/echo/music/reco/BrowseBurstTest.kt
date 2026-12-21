package iad1tya.echo.music.reco

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Row 1905 (owner 2026-12-21: «Probar canciones no es lo mismo que “no me gusta”», with his numbers). */
class BrowseBurstTest {
    private val tracker: BrowseBurst.Tracker get() = BrowseBurst.Tracker()

    private fun BrowseBurst.Tracker.skip(id: String, ms: Long) = onEnded(id, userSkip = true, natural = false, heardMs = ms, neutral = false)

    @Test
    fun `from the third quick skip in a row he is browsing, and the song he stops at counts double`() {
        val t = tracker
        assertEquals(BrowseBurst.Kind.NORMAL, t.skip("a", 3_000))
        assertEquals(BrowseBurst.Kind.NORMAL, t.skip("b", 9_999))
        assertEquals(BrowseBurst.Kind.BURST_SKIP, t.skip("c", 2_000))
        assertEquals(BrowseBurst.Kind.BURST_SKIP, t.skip("d", 0))
        assertEquals(BrowseBurst.Kind.STOP, t.onEnded("e", userSkip = false, natural = true, heardMs = 200_000, neutral = false))
        // After the stop, a new run starts from zero.
        assertEquals(BrowseBurst.Kind.NORMAL, t.skip("f", 1_000))
    }

    @Test
    fun `a skip of 10 s or more is not a try and ends the run`() {
        val t = tracker
        t.skip("a", 1_000); t.skip("b", 1_000)
        assertEquals(BrowseBurst.Kind.NORMAL, t.skip("c", BrowseBurst.TRY_MS))
        assertEquals(BrowseBurst.Kind.NORMAL, t.skip("d", 1_000))
        assertEquals(BrowseBurst.Kind.NORMAL, t.skip("e", 1_000))
        assertEquals(BrowseBurst.Kind.BURST_SKIP, t.skip("f", 1_000))
    }

    @Test
    fun `the app's own moves, Previous and a new list say nothing either way`() {
        val t = tracker
        t.skip("a", 1_000); t.skip("b", 1_000)
        assertEquals(BrowseBurst.Kind.NORMAL, t.onEnded("x", userSkip = false, natural = false, heardMs = 2_000, neutral = true))
        assertEquals(BrowseBurst.Kind.BURST_SKIP, t.skip("c", 1_000))
        // A song heard 30 s before a new list was chosen ends the run.
        assertEquals(BrowseBurst.Kind.NORMAL, t.onEnded("y", userSkip = false, natural = false, heardMs = 40_000, neutral = true))
        assertEquals(BrowseBurst.Kind.NORMAL, t.skip("d", 1_000))
    }

    @Test
    fun `every learner of the same song change reads the same run, in any order`() {
        val t = tracker
        t.skip("a", 1_000); t.skip("b", 1_000)
        assertEquals(2, t.streakBefore("c"))
        assertEquals(BrowseBurst.Kind.BURST_SKIP, t.skip("c", 1_000))
        // Read after it was counted (the long-term skip log may run after the song change): still what it was before it.
        assertEquals(2, t.streakBefore("c"))
        // Counted once only.
        assertEquals(BrowseBurst.Kind.BURST_SKIP, t.skip("c", 1_000))
        assertEquals(3, t.streakBefore("d"))
        assertEquals(BrowseBurst.Kind.BURST_SKIP, t.countedKind("c"))
        assertEquals(null, t.countedKind("d"))
    }

    @Test
    fun `a song change that was not counted lets the same song count again`() {
        val t = tracker
        t.skip("a", 1_000); t.skip("b", 1_000); t.skip("x", 1_000)
        t.forget()
        // «x» again after a change that was not counted: a new try, not the old one.
        assertEquals(BrowseBurst.Kind.BURST_SKIP, t.skip("x", 1_000))
        assertEquals(4, t.streakBefore("y"))
    }

    @Test
    fun `half weight keeps every second try, the model steps half and double`() {
        assertTrue(BrowseBurst.keepsHalf(2))
        assertTrue(!BrowseBurst.keepsHalf(3))
        assertTrue(BrowseBurst.keepsHalf(4))
        assertEquals(0.5, BrowseBurst.weightOf(BrowseBurst.Kind.BURST_SKIP), 0.0)
        assertEquals(2.0, BrowseBurst.weightOf(BrowseBurst.Kind.STOP), 0.0)
        assertEquals(1.0, BrowseBurst.weightOf(BrowseBurst.Kind.NORMAL), 0.0)
        val x = QueueModel.features(mapOf(QueueModel.Feature.TASTE to 1.0))
        val full = QueueModel.trained(QueueModel.empty(), x, heard = false)
        val half = QueueModel.trained(QueueModel.empty(), x, heard = false, weight = 0.5)
        val i = QueueModel.Feature.TASTE.ordinal
        assertEquals(full.weights[i] / 2, half.weights[i], 1e-12)
    }

    /** His registro31 (2.0.79-beta2): every song's end and seconds heard, in order. */
    private val registro31 =
            "next:40 skip:6 skip:19 skip:7 skip:6 skip:22 skip:3 skip:24 next:56 skip:19 skip:2 skip:5 skip:17 " +
            "skip:6 skip:14 next:58 skip:6 skip:8 skip:4 skip:17 skip:4 skip:2 skip:3 skip:5 skip:10 skip:4 " +
            "skip:1 skip:6 skip:9 skip:6 skip:3 skip:2 skip:4 skip:7 skip:3 skip:23 skip:3 skip:6 moved:51 " +
            "moved:3 moved:3 moved:48 skip:18 skip:3 skip:2 skip:3 skip:2 skip:9 skip:10 skip:6 skip:2 skip:21 " +
            "skip:4 skip:1 skip:1 skip:2 skip:0 skip:3 skip:3 skip:2 skip:3 skip:4 skip:15 skip:2 skip:2 skip:6 " +
            "skip:2 skip:2 moved:142 moved:36 skip:7 skip:5 skip:1 moved:99 skip:18 skip:4 next:257 skip:4 skip:2 " +
            "skip:5 skip:4 skip:4 next:246 skip:1 skip:4 skip:13 skip:2 skip:17 skip:8 skip:1 skip:17 skip:5 " +
            "skip:12 skip:5 skip:4 skip:5 skip:8 skip:6 skip:2 skip:10 skip:4 skip:3 skip:6 skip:3 skip:4 skip:1 " +
            "skip:4 skip:3 skip:5 skip:5 skip:4 skip:1 "

    @Test
    fun `his registro31 - 43 of his 100 skips were trying songs out`() {
        val t = tracker
        var burst = 0
        var stop = 0
        var tries = 0
        registro31.split(' ').filter { it.isNotBlank() }.forEachIndexed { i, e ->
            val (end, s) = e.split(':')
            val ms = s.toLong() * 1000
            if (BrowseBurst.isTry(end == "skip" || end == "next", ms)) tries++
            when (
                t.onEnded("song$i", userSkip = end == "skip" || end == "next", natural = end == "full", heardMs = ms, neutral = end == "moved")
            ) {
                BrowseBurst.Kind.BURST_SKIP -> burst++
                BrowseBurst.Kind.STOP -> stop++
                BrowseBurst.Kind.NORMAL -> Unit
            }
        }
        assertEquals(81, tries)
        assertEquals(43, burst)
        assertEquals(1, stop)
    }

    @Test
    fun `wired where it lasts, never where it lasts only this queue`() {
        val root = generateSequence(File("").absoluteFile) { it.parentFile }.first { File(it, "settings.gradle.kts").isFile }
        fun main(p: String) = File(root, "app/src/main/kotlin/com/music/echo/$p").readText()
        val learn = main("playback/ListenLearning.kt")
        assertTrue(learn.indexOf("val kind = if (!allowed) BrowseBurst.Kind.NORMAL else s.burst.onEnded(") in 0 until learn.indexOf("if (allowed) traceEnded("))
        assertTrue(learn.contains("repeat(times) { RouteTaste.record("))
        assertTrue(learn.contains("repeat(times) { SoundStore.recordTaste("))
        assertTrue(learn.contains("QueueModel.learn(this@learnListening, features, hit, weight)"))
        assertTrue(learn.contains("if (allowed && kind == BrowseBurst.Kind.BURST_SKIP) QueueTrace.noteBrowse()"))
        // The measures (hit counts, the queue's arms) stay plain counts.
        assertTrue(learn.contains("QueueHitStats.record(this@learnListening, hit, endedLift?.flags ?: 0, endedReason)"))
        val gate = main("playback/ExactStyleGate.kt")
        assertTrue(gate.contains("if (keepsMemory && !browsing) scope.launch(Dispatchers.IO) { iad1tya.echo.music.reco.ContinuationSkipMemory.recordSkip("))
        // This queue's own memories (row 1672 and the artist moving down now) never read the burst.
        val hook = gate.substringAfter("internal fun MusicService.exactStyleOnTransition(").substringBefore("if (previous == null || previous.id == newItem?.mediaId || previous.id !in st.gatedIds) return")
        assertTrue(!hook.contains("BrowseBurst"))
        assertTrue(hook.contains("if (st.quickSkips.record(previous.artists.firstOrNull()?.name))"))
        val service = main("playback/MusicService.kt")
        val quick = service.substringAfter("private fun recordQuickSkip(").substringBefore("scope.launch(Dispatchers.IO)")
        assertTrue(quick.contains("!iad1tya.echo.music.reco.BrowseBurst.keepsHalf(burstBefore)"))
        assertTrue(quick.contains("val burstKind = burst.countedKind(old.mediaId) ?: if (listenLearning.current?.id == old.mediaId) {"))
        assertTrue(learn.contains("if (ended == null || !allowed) s.burst.forget()"))
        assertTrue(main("playback/QueueTrace.kt").contains("browse=\${n(\"browse\")}"))
    }
}
