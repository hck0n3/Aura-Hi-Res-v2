package iad1tya.echo.music.playback

import iad1tya.echo.music.playback.audio.DjOutStyle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import kotlin.random.Random

/**
 * Review 2026-12-21 of the «Transición DJ»: the memory of the last effects ([DjStylePicker]) lived in memory only, so
 * every restart of the app wiped it and the first transitions could repeat what had just sounded. It is saved after each
 * pick and taken back once, before the first pick of the new run.
 */
class DjStyleMemoryTest {

    private fun pick(p: DjStylePicker, eligible: Set<DjOutStyle>, at: Long = 0L) =
        p.next(eligible, hardEnding = false, manual = false, nowMs = at, loopRollPossible = false)

    @Test
    fun `after a restart the previous effect is still never repeated`() {
        val before = DjStylePicker(Random(1))
        assertEquals(DjOutStyle.LOW_PASS, pick(before, setOf(DjOutStyle.LOW_PASS)))
        for (seed in 0 until 50) {
            val after = DjStylePicker(Random(seed))
            assertTrue(after.restore(before.encode()))
            assertEquals(DjOutStyle.LOW_PASS, after.last)
            assertEquals("seed $seed", DjOutStyle.CLEAN, pick(after, setOf(DjOutStyle.LOW_PASS, DjOutStyle.CLEAN)))
        }
    }

    @Test
    fun `after a restart the tape stop keeps its cooldown`() {
        val before = DjStylePicker(Random(1))
        assertEquals(DjOutStyle.TAPE_STOP, pick(before, setOf(DjOutStyle.TAPE_STOP)))
        val eligible = setOf(DjOutStyle.TAPE_STOP, DjOutStyle.LOW_PASS, DjOutStyle.CLEAN, DjOutStyle.HIGH_PASS)
        for (seed in 0 until 50) {
            val after = DjStylePicker(Random(seed))
            assertTrue(after.restore(before.encode()))
            val picks = (1 until DjStylePicker.TAPE_STOP_GAP).map { pick(after, eligible, it * 200_000L) }
            assertFalse("seed $seed: $picks", DjOutStyle.TAPE_STOP in picks)
        }
        // Without the memory a fresh picker may open with it: the saved memory is what keeps it away.
        val fresh = (0 until 200).count { seed -> pick(DjStylePicker(Random(seed)), eligible) == DjOutStyle.TAPE_STOP }
        assertTrue("fresh pickers open with a tape stop sometimes ($fresh of 200)", fresh > 0)
    }

    @Test
    fun `the last six effects survive in order and a long session keeps working after the restore`() {
        val all = DjGenreTable.eligible(DjGenreTable.GenreClass.ENERGETIC, DjGenreTable.GenreClass.ENERGETIC)
        val before = DjStylePicker(Random(7))
        repeat(40) { pick(before, all, it * 200_000L) }
        val after = DjStylePicker(Random(8))
        assertTrue(after.restore(before.encode()))
        fun field(line: String, key: String) = line.split('\t').first { it.startsWith("$key=") }
        fun agoSet(line: String) = field(line, "ago").substringAfter('=').split(',').toSet()
        for (key in listOf("hist", "show")) assertEquals(key, field(before.encode(), key), field(after.encode(), key))
        assertEquals(agoSet(before.encode()), agoSet(after.encode()))
        assertEquals(before.last, after.last)
        val picks = (0 until 100).map { pick(after, all, it * 200_000L) }
        assertTrue(after.last != null)
        for (i in 1 until picks.size) assertTrue(picks[i - 1] != picks[i])
        val line = after.encode()
        assertTrue(line, line.startsWith("v=1\thist="))
        assertEquals(DjStylePicker.HISTORY, line.substringAfter("hist=").substringBefore('\t').split(',').size)
    }

    @Test
    fun `a memory is only taken before the first pick, and bad text is ignored`() {
        val p = DjStylePicker(Random(2))
        pick(p, setOf(DjOutStyle.CLEAN))
        assertFalse(p.restore("v=1\thist=lowpass\tago=lowpass:1\tshow=3"))
        assertEquals(DjOutStyle.CLEAN, p.last)
        val q = DjStylePicker(Random(2))
        assertFalse(q.restore(""))
        assertFalse(q.restore("garbage\thist=nope,also-nope\tago=x:y,tapestop:-4,tapestop:99999\tshow=abc"))
        assertEquals(null, q.last)
        assertEquals(DjOutStyle.ECHO, pick(q, setOf(DjOutStyle.ECHO)))
    }

    private fun main(path: String): String {
        val candidates = listOf(File("src/main/kotlin/com/music/echo/$path"), File("app/src/main/kotlin/com/music/echo/$path"))
        return candidates.first { it.isFile }.readText()
    }

    @Test
    fun `the engine takes the memory back at load and saves it after every pick`() {
        val dj = main("playback/DjMixEngine.kt")
        val load = dj.substringAfter("internal fun MusicService.djMixEnsureLoaded() {").substringBefore("\n}\n")
        assertTrue(load.contains("GuestProfile.dir(filesDir).resolve(DjStylePicker.MEMORY_FILE)"))
        assertTrue(load.contains("djMix.styles.restore(it)"))
        assertEquals("both pickers (automatic and manual) save", 2, Regex("djMix\\.styles\\.next\\(").findAll(dj).count())
        for (start in listOf("internal fun MusicService.djMixOnFadeStart(", "internal fun MusicService.djMixManualFadePlan(")) {
            val body = dj.substringAfter(start).substringBefore("\n}\n")
            val pickAt = body.indexOf("djMix.styles.next(")
            val saveAt = body.indexOf("djMixSaveStyles()")
            assertTrue("$start saves after its pick", pickAt >= 0 && saveAt > pickAt)
        }
        val save = dj.substringAfter("private fun MusicService.djMixSaveStyles() {").substringBefore("\n}\n")
        assertTrue("single-lane writer, through a temporary file", save.contains("scope.launch(djMix.writeDispatcher)") && save.contains(".tmp"))
    }
}
