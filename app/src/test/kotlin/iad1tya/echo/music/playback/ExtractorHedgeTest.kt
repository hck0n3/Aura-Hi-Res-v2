package iad1tya.echo.music.playback

import com.music.innertube.ExtractorHedge
import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Registry row 1057 (owner 2026-12-09: «alguna canciones tardan 5 segundos en iniciar»). With PipePipe silent until its own
 * 5 s loading timeout, BraveNewPipe only started afterwards. The hedge starts it next to a PipePipe that has not answered in
 * time; the first non-empty answer wins, the other is interrupted, and a PipePipe that answers in time works as before.
 */
class ExtractorHedgeTest {

    private val pool = Executors.newCachedThreadPool()
    private val hedge = ExtractorHedge(pool)

    @After
    fun tearDown() {
        pool.shutdownNow()
    }

    /** Blocks like a stuck extraction until interrupted; records that it was. */
    private fun stuck(interrupted: AtomicBoolean): List<Int> =
        try {
            Thread.sleep(10_000)
            listOf(-1)
        } catch (e: InterruptedException) {
            interrupted.set(true)
            emptyList()
        }

    @Test
    fun `a primary that answers in time never starts the fallback`() {
        val fallbackCalls = AtomicInteger()
        val out = hedge.race(200, mayHedge = { true }, primary = { listOf(1) }, fallback = { fallbackCalls.incrementAndGet(); listOf(2) })
        assertEquals(listOf(1), out.streams)
        assertFalse(out.fromFallback)
        assertFalse(out.fallbackRan)
        assertEquals(0, fallbackCalls.get())
    }

    @Test
    fun `a primary that fails fast leaves the fallback to the caller, as before`() {
        val fallbackCalls = AtomicInteger()
        val out = hedge.race(200, mayHedge = { true }, primary = { emptyList() }, fallback = { fallbackCalls.incrementAndGet(); listOf(2) })
        assertTrue(out.streams.isEmpty())
        assertFalse(out.fallbackRan)
        assertEquals(0, fallbackCalls.get())
    }

    @Test
    fun `a silent primary is hedged, the fallback wins and the primary is marked lost but never interrupted`() {
        val primaryInterrupted = AtomicBoolean(false)
        val primarySawLost = AtomicBoolean(false)
        val primaryStopped = CountDownLatch(1)
        val started = System.nanoTime()
        val out = hedge.race(
            100,
            mayHedge = { true },
            primary = { lost ->
                // Stands in for PipePipe still inside the app's cipher decoder: an interrupt here is the defect.
                try {
                    Thread.sleep(800)
                } catch (e: InterruptedException) {
                    primaryInterrupted.set(true)
                }
                primarySawLost.set(lost())
                primaryStopped.countDown()
                listOf(-1)
            },
            fallback = { listOf(2) },
        )
        val tookMs = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - started)
        assertEquals(listOf(2), out.streams)
        assertTrue(out.fromFallback)
        assertTrue(out.fallbackRan)
        assertTrue("did not wait for the slow primary: ${tookMs}ms", tookMs < 800)
        assertTrue("the losing primary finishes on its own", primaryStopped.await(3, TimeUnit.SECONDS))
        assertFalse("the losing primary is never interrupted", primaryInterrupted.get())
        assertTrue("it knows it lost, so it stays out of the log and the breaker", primarySawLost.get())
    }

    @Test
    fun `the waiting thread interrupted never interrupts the primary`() {
        val primaryInterrupted = AtomicBoolean(false)
        val primaryStopped = CountDownLatch(1)
        val waiter = Thread {
            runCatching {
                hedge.race(5_000, mayHedge = { true }, primary = {
                    try { Thread.sleep(600) } catch (e: InterruptedException) { primaryInterrupted.set(true) }
                    primaryStopped.countDown()
                    listOf(1)
                }, fallback = { listOf(2) })
            }
        }
        waiter.start()
        Thread.sleep(100)
        waiter.interrupt()
        assertTrue(primaryStopped.await(3, TimeUnit.SECONDS))
        assertFalse(primaryInterrupted.get())
    }

    @Test
    fun `a hedged primary that answers first wins and the fallback is interrupted and marked lost`() {
        val fallbackInterrupted = AtomicBoolean(false)
        val fallbackSawLost = AtomicBoolean(false)
        val fallbackStopped = CountDownLatch(1)
        val out = hedge.race(
            50,
            mayHedge = { true },
            primary = { Thread.sleep(300); listOf(1) },
            fallback = { lost -> stuck(fallbackInterrupted).also { fallbackSawLost.set(lost()); fallbackStopped.countDown() } },
        )
        assertEquals(listOf(1), out.streams)
        assertFalse(out.fromFallback)
        assertTrue(out.fallbackRan)
        assertTrue("the losing fallback stops", fallbackStopped.await(2, TimeUnit.SECONDS))
        assertTrue(fallbackInterrupted.get())
        assertTrue("its failure stays out of the log", fallbackSawLost.get())
    }

    @Test
    fun `an unwanted extraction is never hedged and waits for the primary as before`() {
        val fallbackCalls = AtomicInteger()
        val out = hedge.race(50, mayHedge = { false }, primary = { Thread.sleep(300); listOf(1) }, fallback = { fallbackCalls.incrementAndGet(); listOf(2) })
        assertEquals(listOf(1), out.streams)
        assertFalse(out.fallbackRan)
        assertEquals(0, fallbackCalls.get())
    }

    @Test
    fun `an empty fallback waits for the primary, and both empty is reported so the fallback is not run twice`() {
        val late = hedge.race(50, mayHedge = { true }, primary = { Thread.sleep(300); listOf(1) }, fallback = { emptyList() })
        assertEquals(listOf(1), late.streams)
        assertFalse(late.fromFallback)

        val none = hedge.race<Int>(50, mayHedge = { true }, primary = { Thread.sleep(300); emptyList() }, fallback = { emptyList() })
        assertTrue(none.streams.isEmpty())
        assertTrue(none.fallbackRan)
    }

    @Test
    fun `a primary that throws counts as empty`() {
        val fast = hedge.race(200, mayHedge = { true }, primary = { error("boom") }, fallback = { listOf(2) })
        assertTrue(fast.streams.isEmpty())
        assertFalse(fast.fallbackRan)

        val hedged = hedge.race(50, mayHedge = { true }, primary = { Thread.sleep(200); error("boom") }, fallback = { Thread.sleep(400); listOf(2) })
        assertEquals(listOf(2), hedged.streams)
        assertTrue(hedged.fromFallback)
    }

    @Test
    fun `NewPipe wires the hedge without weakening row 983 or HALLAZGO-042`() {
        val root = generateSequence(File("").absoluteFile) { it.parentFile }.first { File(it, "settings.gradle.kts").isFile }
        val np = File(root, "innertube/src/main/kotlin/com/music/innertube/pages/NewPipe.kt").readText()
        val player = np.substringAfter("fun newPipePlayer(videoId: String, stillWanted: () -> Boolean = { true })")
            .substringBefore("\n    }\n")
        assertTrue("the hedge delay is the documented 1.7 s", np.contains("internal const val PIPEPIPE_HEDGE_AFTER_MS = 1_700L"))
        // Breaker skip still comes first: an open breaker goes straight to BraveNewPipe, with no hedge.
        assertTrue(player.indexOf("pipePipeBreaker.shouldSkip(") in 0 until player.indexOf("extractorHedge.race("))
        // Only a wanted extraction is hedged, and a hedged BraveNewPipe that lost or was dropped logs nothing.
        assertTrue(player.contains("mayHedge = stillWanted,"))
        assertTrue(player.contains("BraveNewPipeExtractor.newPipePlayer(videoId, stillWanted = { stillWanted() && !lost() })"))
        // PipePipe's outcome still feeds the breaker and the failure log, only while wanted.
        assertTrue(player.contains("if (stillWanted()) pipePipeBreaker.recordResult(streams.isNotEmpty(), System.currentTimeMillis())"))
        assertTrue(player.contains("if (stillWanted()) timber.log.Timber.tag(\"RESOLVE_CIPHER\").e("))
        // The sequential fallback is not run a second time after the hedge already ran it.
        val sequential = player.indexOf("BraveNewPipeExtractor.newPipePlayer(videoId)\n")
        assertTrue(player.indexOf("if (braveAlreadyTried) return emptyList()") in 0 until sequential)
        assertTrue(player.indexOf("if (!stillWanted()) return emptyList()") in 0 until sequential)

        val brave = File(root, "innertube/src/main/kotlin/com/music/innertube/pages/BraveNewPipe.kt").readText()
        assertTrue(brave.contains("if (stillWanted()) timber.log.Timber.tag(\"RESOLVE_CIPHER\").e(\n                \"braveNewPipePlayer failed"))

        // A losing BraveNewPipe is interrupted; the primary (PipePipe, which runs the app's cipher decoder on its thread)
        // is never cancelled in any form — only marked lost — and a lost PipePipe failure stays out of the log and breaker.
        val race = File(root, "innertube/src/main/kotlin/com/music/innertube/pages/ExtractorHedge.kt").readText()
        assertTrue("the losing fallback is interrupted", race.contains("it.cancel(true)"))
        assertFalse("the primary is never cancelled", race.contains("first.cancel("))
        assertEquals("one cancel in the whole race: the fallback's", 1, Regex("""\.cancel\(""").findAll(race).count())
        assertTrue(race.contains("if (!first.isDone) primaryLost.set(true)"))
        val catchLost = player.indexOf("if (lost()) return@race emptyList()")
        assertTrue(catchLost in 0 until player.indexOf("if (stillWanted()) timber.log.Timber.tag(\"RESOLVE_CIPHER\").e("))
        // A PipePipe that lost the race records nothing in the breaker, success or failure: only real verdicts count.
        val record = player.indexOf("if (stillWanted()) pipePipeBreaker.recordResult(")
        assertTrue(player.indexOf("if (lost()) return@race streams") in catchLost until record)
        assertEquals("one breaker record", 1, Regex("""pipePipeBreaker\.recordResult\(""").findAll(player).count())
    }
}
