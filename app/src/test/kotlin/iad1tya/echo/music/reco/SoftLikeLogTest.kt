package iad1tya.echo.music.reco

import java.nio.file.Files
import java.time.ZoneId
import java.time.ZoneOffset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Registry row 1675 — the soft-like log: once a day per song, bounded, and the replay / volume rules. */
class SoftLikeLogTest {
    private val utc: ZoneId = ZoneOffset.UTC
    private val dayMs = 86_400_000L
    private val noon = 20_000L * dayMs + dayMs / 2

    private fun entry(song: String, atMs: Long = noon, source: SoftLikeLog.Source = SoftLikeLog.Source.SHARE) =
        SoftLikeLog.Entry(song, "UC$song", "Artista $song", atMs, source)

    private val free = SoftLikeLog.PlayerFacts(appMovedOn = false, historyPaused = false, listenTogetherGuest = false, castingOrMirror = false)

    @Test
    fun `the same song counts once a day, another day or another song counts again`() {
        val one = SoftLikeLog.appended(emptyList(), entry("a"), utc)
        assertEquals(1, one.size)
        assertEquals(one, SoftLikeLog.appended(one, entry("a", noon + 3_600_000L, SoftLikeLog.Source.LYRICS), utc))
        assertEquals(2, SoftLikeLog.appended(one, entry("a", noon + dayMs), utc).size)
        assertEquals(2, SoftLikeLog.appended(one, entry("b"), utc).size)
    }

    @Test
    fun `the log is bounded, the oldest dropped first`() {
        var log = emptyList<SoftLikeLog.Entry>()
        repeat(7) { log = SoftLikeLog.appended(log, entry("s$it"), utc, cap = 5) }
        assertEquals(listOf("s2", "s3", "s4", "s5", "s6"), log.map { it.songId })
    }

    @Test
    fun `an entry survives the file, a broken line does not`() {
        val e = entry("x\ty", source = SoftLikeLog.Source.VOLUME)
        val back = SoftLikeLog.decode(SoftLikeLog.encode(e))!!
        assertEquals("x y", back.songId)
        assertEquals(SoftLikeLog.Source.VOLUME, back.source)
        assertEquals(e.atMs, back.atMs)
        assertNull(SoftLikeLog.decode("only\tthree\tparts"))
        assertNull(SoftLikeLog.decode("s\t\t\t123\tnot-a-source"))
        assertNull(SoftLikeLog.decode("s\t\t\tsoon\tshare"))
    }

    @Test
    fun `append writes once a day per song and clear forgets`() {
        val dir = Files.createTempDirectory("softlike").toFile()
        val file = java.io.File(dir, SoftLikeLog.FILE_NAME)
        assertTrue(SoftLikeLog.append(file, entry("a"), utc))
        assertFalse(SoftLikeLog.append(file, entry("a", noon + 60_000L), utc))
        assertTrue(SoftLikeLog.append(file, entry("b"), utc))
        assertEquals(listOf("a", "b"), SoftLikeLog.read(file).map { it.songId })
        SoftLikeLog.clear(file)
        assertTrue(SoftLikeLog.read(file).isEmpty())
        dir.deleteRecursively()
    }

    @Test
    fun `one song of an action counts, a bulk copy does not`() {
        assertEquals("a", SoftLikeLog.singleSong(listOf("a")))
        assertEquals("a", SoftLikeLog.singleSong(listOf("a", "a", "")))
        assertNull(SoftLikeLog.singleSong(listOf("a", "b")))
        assertNull(SoftLikeLog.singleSong(emptyList()))
    }

    @Test
    fun `a replay is a repeat-one loop or a seek back to the start after 30 s of the same song`() {
        assertTrue(SoftLikeLog.isUserReplay(repeatLoop = true, sameSong = true, fromMs = 0, toMs = 0, facts = free))
        assertTrue(SoftLikeLog.isUserReplay(false, sameSong = true, fromMs = 30_000, toMs = 0, facts = free))
        assertTrue(SoftLikeLog.isUserReplay(false, sameSong = true, fromMs = 95_000, toMs = 1_000, facts = free))
        assertFalse("under 30 s heard", SoftLikeLog.isUserReplay(false, true, fromMs = 29_999, toMs = 0, facts = free))
        assertFalse("a seek to the middle", SoftLikeLog.isUserReplay(false, true, fromMs = 90_000, toMs = 40_000, facts = free))
        assertFalse("another song", SoftLikeLog.isUserReplay(false, sameSong = false, fromMs = 90_000, toMs = 0, facts = free))
        for (f in listOf(free.copy(appMovedOn = true), free.copy(historyPaused = true), free.copy(listenTogetherGuest = true), free.copy(castingOrMirror = true))) {
            assertFalse(f.toString(), SoftLikeLog.isUserReplay(true, true, 0, 0, f))
            assertFalse(f.toString(), SoftLikeLog.isUserReplay(false, true, 90_000, 0, f))
        }
    }

    @Test
    fun `volume up while a song plays counts once, never down, muted, paused, unknown or right after an output change`() {
        fun raise(previous: Int = 5, volume: Int = 6, muted: Boolean = false, playing: Boolean = true, sinceOutput: Long = 60_000L, counted: Boolean = false, facts: SoftLikeLog.PlayerFacts = free, positionMs: Long = 45_000L) =
            SoftLikeLog.isUserVolumeRaise(previous, volume, muted, playing, sinceOutput, counted, facts, positionMs)
        assertTrue(raise())
        // Row 1901 (registro31): a raise in the song's first 30 s sets the level, it is no like.
        assertFalse("first seconds of the song", raise(positionMs = 1_500L))
        assertFalse("just under 30 s", raise(positionMs = SoftLikeLog.VOLUME_MIN_HEARD_MS - 1))
        assertTrue("from 30 s", raise(positionMs = SoftLikeLog.VOLUME_MIN_HEARD_MS))
        assertFalse("down", raise(volume = 4))
        assertFalse("same", raise(volume = 5))
        assertFalse("unknown previous", raise(previous = -1))
        assertFalse("un-muting (Android reads 0 while muted)", raise(previous = 0, volume = 7))
        assertFalse("muted", raise(muted = true))
        assertFalse("paused", raise(playing = false))
        assertFalse("already counted for this song", raise(counted = true))
        assertFalse("new output's own level", raise(sinceOutput = SoftLikeLog.VOLUME_AFTER_OUTPUT_CHANGE_MS - 1))
        assertFalse("listen together guest", raise(facts = free.copy(listenTogetherGuest = true)))
    }
}
