package iad1tya.echo.music.playback

import iad1tya.echo.music.playback.SessionMoment.Moment
import iad1tya.echo.music.playback.SessionMoment.Pace
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Registry row 1690 — «Detectar el momento»: the pure rule, its hysteresis and the user's choice. */
class SessionMomentTest {
    private val day = 11
    private val evening = 22

    private fun SessionMoment.Tracker.songs(n: Int, pace: Pace?, heard: Boolean = true, hour: Int = day, speaker: Boolean = false, startMs: Long = 0L) {
        repeat(n) { onSong(pace, heard, hour, speaker, startMs + it * 1_000L) }
    }

    @Test
    fun `the pace comes from the genre class first, then the tempo, nothing known is no vote`() {
        assertEquals(Pace.FAST, SessionMoment.paceOf(DjGenreTable.GenreClass.ENERGETIC, 92.0)) // reggaetón
        assertEquals(Pace.CALM, SessionMoment.paceOf(DjGenreTable.GenreClass.SOFT, 130.0))
        assertEquals(Pace.FAST, SessionMoment.paceOf(null, 128.0))
        assertEquals(Pace.CALM, SessionMoment.paceOf(DjGenreTable.GenreClass.UNKNOWN, 85.0))
        assertNull(SessionMoment.paceOf(DjGenreTable.GenreClass.ROCK, 110.0))
        assertNull(SessionMoment.paceOf(null, null))
        assertNull(SessionMoment.paceOf(null, 0.0))
    }

    @Test
    fun `needs several consistent songs to enter, never one`() {
        val t = SessionMoment.Tracker()
        t.songs(3, Pace.FAST)
        assertNull(t.moment)
        t.onSong(Pace.FAST, true, day, false, 10_000L)
        assertEquals(Moment.EXERCISE, t.moment)
        assertEquals(false, t.active.value?.chosen)
    }

    @Test
    fun `skips alone never start a moment, but a skipped slow song votes fast`() {
        val t = SessionMoment.Tracker()
        t.songs(5, Pace.CALM, heard = false)
        assertNull("skips of slow songs are fast votes, none heard", t.moment)
        t.onSong(Pace.FAST, true, day, false, 10_000L)
        t.onSong(Pace.FAST, true, day, false, 11_000L)
        assertEquals(Moment.EXERCISE, t.moment)
    }

    @Test
    fun `the kind is chosen on entering, by the hour and the output`() {
        assertEquals(Moment.PARTY, SessionMoment.kindOf(Pace.FAST, evening, speaker = true))
        assertEquals(Moment.EXERCISE, SessionMoment.kindOf(Pace.FAST, evening, speaker = false))
        assertEquals(Moment.EXERCISE, SessionMoment.kindOf(Pace.FAST, day, speaker = true))
        assertEquals(Moment.FOCUS, SessionMoment.kindOf(Pace.CALM, day, speaker = false))
        assertEquals(Moment.RELAX, SessionMoment.kindOf(Pace.CALM, 23, speaker = true))
    }

    @Test
    fun `hysteresis - it does not flip per song, it leaves after several contrary songs`() {
        val t = SessionMoment.Tracker()
        t.songs(4, Pace.FAST)
        assertEquals(Moment.EXERCISE, t.moment)
        t.songs(3, Pace.CALM, startMs = 10_000L)
        assertEquals("three slow songs do not end it", Moment.EXERCISE, t.moment)
        t.onSong(Pace.CALM, true, day, false, 20_000L)
        assertEquals("four of the last six do", Moment.FOCUS, t.moment)
        t.onSong(Pace.FAST, true, day, false, 21_000L)
        assertEquals(Moment.FOCUS, t.moment)
    }

    @Test
    fun `unknown pace songs neither enter nor leave`() {
        val t = SessionMoment.Tracker()
        t.songs(4, Pace.CALM)
        t.songs(10, null, startMs = 10_000L)
        assertEquals(Moment.FOCUS, t.moment)
    }

    @Test
    fun `a choice sticks for the session, removing stops detection, a long pause starts over`() {
        val t = SessionMoment.Tracker()
        t.choose(Moment.PARTY, 0L)
        assertEquals(SessionMoment.Active(Moment.PARTY, chosen = true), t.active.value)
        t.songs(6, Pace.CALM, startMs = 1_000L)
        assertEquals(Moment.PARTY, t.moment)
        t.choose(null, 10_000L)
        t.songs(6, Pace.FAST, startMs = 11_000L)
        assertNull("removed: no detection this session", t.moment)
        val later = 17_000L + SessionMoment.SESSION_GAP_MS + 1L
        t.songs(4, Pace.FAST, startMs = later)
        assertEquals("a new session detects again", Moment.EXERCISE, t.moment)
    }

    @Test
    fun `fit lifts only what matches, unknown tempo gets nothing`() {
        assertEquals(1.0, SessionMoment.fit(Moment.EXERCISE, 128.0), 0.0)
        assertEquals(0.0, SessionMoment.fit(Moment.EXERCISE, 90.0), 0.0)
        assertEquals(1.0, SessionMoment.fit(Moment.FOCUS, 80.0), 0.0)
        assertEquals(0.0, SessionMoment.fit(Moment.RELAX, 130.0), 0.0)
        assertEquals(0.0, SessionMoment.fit(Moment.PARTY, null), 0.0)
        assertTrue(SessionMoment.fit(Moment.PARTY, 125.0) * SessionMoment.QUEUE_RANKS <= TailRerank.PULL_CAP)
        // Review: a calm moment does not lift a reggaetón-band tempo.
        assertEquals(0.0, SessionMoment.fit(Moment.FOCUS, 95.0), 0.0)
    }

    @Test
    fun `row 1710 - the genre class decides without any tempo, as the pace reads a song`() {
        val e = DjGenreTable.GenreClass.ENERGETIC
        val s = DjGenreTable.GenreClass.SOFT
        assertEquals(1.0, SessionMoment.fit(Moment.EXERCISE, null, e), 0.0)
        assertEquals(1.0, SessionMoment.fit(Moment.PARTY, null, e), 0.0)
        assertEquals(0.0, SessionMoment.fit(Moment.FOCUS, null, e), 0.0)
        assertEquals(1.0, SessionMoment.fit(Moment.RELAX, null, s), 0.0)
        assertEquals(0.0, SessionMoment.fit(Moment.EXERCISE, null, s), 0.0)
        // reggaetón is energetic at ~95 BPM: the class wins over the tempo, as paceOf reads it
        assertEquals(1.0, SessionMoment.fit(Moment.EXERCISE, 95.0, e), 0.0)
        // rock and unknown fall back to the tempo
        assertEquals(1.0, SessionMoment.fit(Moment.EXERCISE, 128.0, DjGenreTable.GenreClass.ROCK), 0.0)
        assertEquals(0.0, SessionMoment.fit(Moment.EXERCISE, null, DjGenreTable.GenreClass.UNKNOWN), 0.0)
    }

    @Test
    fun `a song starting after a long pause ends the old moment before its queue batch`() {
        val t = SessionMoment.Tracker()
        t.choose(Moment.PARTY, 0L)
        t.touch(SessionMoment.SESSION_GAP_MS + 1L)
        assertNull(t.moment)
    }
}
