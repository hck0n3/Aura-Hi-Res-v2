package iad1tya.echo.music.lyrics

import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Row 1210 (review, owner 2026-12-14: «LA PRIORIDAD SEA [lrc.red] Y LOS DEMÁS DE RESPALDO, PERO LOS DE RESPALDO QUE SEAN
 * PRIMERO LOS DE LETRA POR LETRA»): fake providers on real, short delays (kotlinx-coroutines-test is not a dependency of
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
}
