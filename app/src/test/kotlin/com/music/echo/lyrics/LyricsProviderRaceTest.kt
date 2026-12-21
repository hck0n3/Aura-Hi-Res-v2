package iad1tya.echo.music.lyrics

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Row 1210 (review, owner 2026-12-14: «LA PRIORIDAD SEA [lrc.red] Y LOS DEMÁS DE RESPALDO, PERO LOS DE RESPALDO QUE SEAN
 * PRIMERO LOS DE LETRA POR LETRA»; row 1790, 2026-12-21: SimpMusic first, then lrc.red): fake providers on real, short delays (kotlinx-coroutines-test is not a dependency of
 * this project), with wide margins against the times that matter.
 */
class LyricsProviderRaceTest {
    private val word = "[00:01.000]<00:01.000>Hello <00:01.500>world\n[00:03.000]<00:03.000>again"
    private val line = "[00:01.00]Hello world\n[00:03.00]Again"
    private val plain = "Hello world\nAgain"

    private fun entry(
        delayMs: Long,
        lyrics: String?,
        priority: Boolean = false,
        wordCapable: Boolean = false,
        lazy: Boolean = false,
        onAsked: () -> Unit = {},
    ) = LyricsProviderRace.Entry(priority = priority, wordCapable = wordCapable, lazy = lazy) {
        onAsked()
        delay(delayMs)
        lyrics?.let { Result.success(it) } ?: Result.failure(IllegalStateException("Lyrics unavailable"))
    }

    private fun race(entries: List<LyricsProviderRace.Entry>, huntMs: Long): Pair<LyricsProviderRace.Pick?, Long> = runBlocking {
        val start = System.nanoTime()
        val pick = LyricsProviderRace.pick(entries, huntMs)
        pick to (System.nanoTime() - start) / 1_000_000
    }

    @Test
    fun `the kinds are told apart`() = runBlocking {
        assertEquals(LyricsProviderRace.Kind.WORD, LyricsProviderRace.kindOf(word))
        assertEquals(LyricsProviderRace.Kind.LINE, LyricsProviderRace.kindOf(line))
        assertEquals(LyricsProviderRace.Kind.PLAIN, LyricsProviderRace.kindOf(plain))
        assertEquals(LyricsProviderRace.Kind.PLAIN, LyricsProviderRace.kindOf("[Verse 1]\nHello"))
    }

    @Test
    fun `lrc red line-timed wins at once even though a backup has word-timed lyrics`() {
        // The backup's word-timed lyrics are in first; lrc.red still wins as soon as it answers, with no hunt wait.
        val (pick, ms) = race(
            listOf(
                entry(60, line, priority = true, wordCapable = true),
                entry(5, word, wordCapable = true),
                entry(10_000, word, wordCapable = true),
            ),
            huntMs = 3_000,
        )
        assertEquals(LyricsProviderRace.Pick(0, line), pick)
        assertTrue("took $ms ms", ms < 1_500)
    }

    @Test
    fun `with lrc red empty, a fast later word-timed backup beats a slow early one by the deadline`() {
        val (pick, ms) = race(
            listOf(
                entry(5, null, priority = true, wordCapable = true),
                entry(10_000, word, wordCapable = true), // hangs (BetterLyrics)
                entry(60, word, wordCapable = true), // answers fast (YouLyPlus)
                entry(20, line), // LrcLib
            ),
            huntMs = 400,
        )
        assertEquals(LyricsProviderRace.Pick(2, word), pick)
        // The deadline starts at the first displayable answer (~20 ms): never later than it, plus slack.
        assertTrue("took $ms ms", ms < 400 + 800)
    }

    @Test
    fun `a line-timed backup returns as soon as every word-capable provider answered empty`() {
        val (pick, ms) = race(
            listOf(
                entry(5, null, priority = true, wordCapable = true),
                entry(40, null, wordCapable = true),
                entry(10, line), // LrcLib
                entry(10_000, line), // KuGou, slow: it cannot give word timings, so it is not waited for
            ),
            huntMs = 4_500,
        )
        assertEquals(LyricsProviderRace.Pick(2, line), pick)
        assertTrue("took $ms ms", ms < 1_500)
    }

    @Test
    fun `the started tail's word-capable provider is waited for, not cancelled`() {
        var unisonAsked = false
        val (pick, ms) = race(
            listOf(
                entry(5, null, priority = true, wordCapable = true),
                entry(10, null, wordCapable = true),
                entry(10, line, lazy = true), // Netease
                entry(100, word, wordCapable = true, lazy = true), // Paxsenix
                entry(10_000, line, lazy = true, onAsked = { unisonAsked = true }), // Unison
            ),
            huntMs = 3_000,
        )
        assertEquals(LyricsProviderRace.Pick(3, word), pick)
        assertTrue("the tail starts together", unisonAsked)
        assertTrue("took $ms ms", ms < 1_500)
    }

    @Test
    fun `the lazy tail is not started once something displayable is in hand`() {
        var tailAsked = false
        val (pick, _) = race(
            listOf(
                entry(5, null, priority = true, wordCapable = true),
                entry(10, line),
                entry(10, word, wordCapable = true, lazy = true, onAsked = { tailAsked = true }),
            ),
            huntMs = 1_000,
        )
        assertEquals(LyricsProviderRace.Pick(1, line), pick)
        assertFalse(tailAsked)
    }

    @Test
    fun `plain text waits, within the deadline, for a timed result`() {
        val (pick, ms) = race(
            listOf(
                entry(5, plain),
                entry(80, line),
                entry(10_000, line),
            ),
            huntMs = 400,
        )
        assertEquals(LyricsProviderRace.Pick(1, line), pick)
        assertTrue("took $ms ms", ms < 400 + 800)
    }

    @Test
    fun `nothing anywhere is null, after the tail`() {
        var tailAsked = false
        val (pick, _) = race(
            listOf(
                entry(5, null, priority = true),
                entry(5, null),
                entry(5, null, lazy = true, onAsked = { tailAsked = true }),
            ),
            huntMs = 1_000,
        )
        assertNull(pick)
        assertTrue(tailAsked)
    }

    @Test
    fun `a slow lrc red is awaited past the hunt deadline and beats a quick plain backup`() {
        // Review 2: lrc.red's search + TTML requests take ~5 s on mobile; a plain YouTube Music text at 0.5 s used to start
        // the deadline and win, and the shown lyrics are saved for good.
        val (pick, ms) = race(
            listOf(
                entry(5_200, word, priority = true, wordCapable = true),
                entry(500, plain), // YouTubeMusic
            ),
            huntMs = 4_500,
        )
        assertEquals(LyricsProviderRace.Pick(0, word), pick)
        assertTrue("took $ms ms", ms in 5_100..7_500)
    }

    // Row 1790 (owner 2026-12-21: «de primero a SimpMusic y luego los demás de mejor a inferior»).
    @Test
    fun `SimpMusic timed lyrics beat a quicker lrc red, both priority`() {
        val (pick, _) = race(
            listOf(
                entry(400, line, priority = true, wordCapable = true), // SimpMusic
                entry(20, word, priority = true, wordCapable = true), // lrc.red
                entry(5, plain), // YouTubeMusic
            ),
            huntMs = 100,
        )
        assertEquals(LyricsProviderRace.Pick(0, line), pick)
    }

    @Test
    fun `with SimpMusic empty a slow lrc red still beats a quick plain backup`() {
        val (pick, ms) = race(
            listOf(
                entry(50, null, priority = true, wordCapable = true), // SimpMusic, nothing
                entry(1_500, word, priority = true, wordCapable = true), // lrc.red
                entry(20, plain), // YouTubeMusic
            ),
            huntMs = 300,
        )
        assertEquals(LyricsProviderRace.Pick(1, word), pick)
        assertTrue("took $ms ms", ms in 1_400..4_000)
    }

    @Test
    fun `lrc red dragged below the head is a normal backup ranked by position`() {
        // The user put YouLyPlus first: both give word timings, so the order decides, however fast lrc.red is.
        val (byPosition, _) = race(
            listOf(
                entry(300, word, wordCapable = true), // YouLyPlus, first by the user's drag
                entry(20, word, wordCapable = true), // lrc.red, not priority
            ),
            huntMs = 3_000,
        )
        assertEquals(LyricsProviderRace.Pick(0, word), byPosition)
        // And its line-timed lyrics no longer win at once: a later word-timed backup beats them.
        val (byKind, _) = race(
            listOf(
                entry(5, null, wordCapable = true), // YouLyPlus, empty
                entry(20, line, wordCapable = true), // lrc.red, not priority
                entry(100, word, wordCapable = true), // BetterLyrics
            ),
            huntMs = 3_000,
        )
        assertEquals(LyricsProviderRace.Pick(2, word), byKind)
    }

    @Test
    fun `between two line-timed backups the earlier in the order wins, within the deadline`() {
        // Default order: LrcLib is 5th, KuGou 6th. KuGou answers first; LrcLib, ahead of it, is still waited for.
        fun order(lrcLibMs: Long) = listOf(
            entry(5, null, priority = true, wordCapable = true), // SimpMusic (row 1790)
            entry(5, null, priority = true, wordCapable = true), // lrc.red
            entry(5, null, wordCapable = true), // BetterLyrics
            entry(5, null, wordCapable = true), // YouLyPlus
            entry(5, null, wordCapable = true), // Limusic
            entry(lrcLibMs, line), // LrcLib
            entry(20, "[00:02.00]KuGou\n[00:04.00]Line"), // KuGou
        )
        val (inTime, fast) = race(order(lrcLibMs = 200), huntMs = 3_000)
        assertEquals(5, inTime?.index)
        assertTrue("took $fast ms", fast < 1_500)
        // LrcLib hangs: KuGou is shown at the deadline, not later.
        val (late, ms) = race(order(lrcLibMs = 10_000), huntMs = 400)
        assertEquals(6, late?.index)
        assertTrue("took $ms ms", ms < 400 + 800)
    }

    @Test(timeout = 10_000)
    fun `a provider ending in its own cancellation counts as no answer, not a hang`() {
        // A provider's inner withTimeout escaping it is a CancellationException while the race is still running.
        val cancelled = LyricsProviderRace.Entry(priority = true, wordCapable = true, lazy = false) {
            delay(10)
            throw CancellationException("provider's own timeout")
        }
        val (pick, ms) = race(listOf(cancelled, entry(20, line)), huntMs = 3_000)
        assertEquals(LyricsProviderRace.Pick(1, line), pick)
        assertTrue("took $ms ms", ms < 1_500)
    }
}
