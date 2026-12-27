package iad1tya.echo.music.playback

import iad1tya.echo.music.playback.DjGenreTable.GenreClass
import iad1tya.echo.music.playback.DjStylePicker.Tier
import iad1tya.echo.music.playback.audio.DjOutStyle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

/**
 * Row 1588 (owner, 2.0.76-beta5: «que tenga una buena lógica a la hora de aplicar los efectos de DJ… que nunca cansen» and
 * «puede identificar en qué tipo de música meter los efectos»): the style picker and the genre table, pure.
 */
class DjStylePickerTest {

    private fun run(picker: DjStylePicker, n: Int, eligible: Set<DjOutStyle>, roll: Boolean = true, energetic: Boolean = false) =
        (0 until n).map {
            picker.next(eligible, hardEnding = false, manual = false, nowMs = it * 200_000L, loopRollPossible = roll, energetic = energetic)
        }

    @Test
    fun `two hundred reggaeton transitions never repeat, keep the cooldowns and stay mostly plain`() {
        for (seed in listOf(1, 7, 42, 2026)) {
            val picks = run(DjStylePicker(Random(seed)), 200, DjGenreTable.eligible(GenreClass.ENERGETIC, GenreClass.ENERGETIC), energetic = true)
            for (i in 1 until picks.size) assertNotEquals("seed $seed at $i", picks[i - 1], picks[i])
            fun gaps(match: (DjOutStyle) -> Boolean) = picks.indices.filter { match(picks[it]) }.zipWithNext { a, b -> b - a }
            assertTrue("tape stop ${DjStylePicker.TAPE_STOP_GAP} apart", gaps { it == DjOutStyle.TAPE_STOP }.all { it >= DjStylePicker.TAPE_STOP_GAP })
            assertTrue("loop roll ${DjStylePicker.LOOP_ROLL_GAP} apart", gaps { it == DjOutStyle.LOOP_ROLL }.all { it >= DjStylePicker.LOOP_ROLL_GAP })
            assertTrue("any show ${DjStylePicker.SHOW_GAP} apart", gaps { DjStylePicker.tierOf(it) == Tier.SHOW }.all { it >= DjStylePicker.SHOW_GAP })
            for (i in DjStylePicker.MAX_NON_BASE_RUN until picks.size) {
                val run = picks.subList(i - DjStylePicker.MAX_NON_BASE_RUN, i + 1)
                assertTrue("never more than ${DjStylePicker.MAX_NON_BASE_RUN} non-plain in a row (seed $seed at $i)", run.any { DjStylePicker.tierOf(it) == Tier.BASE })
            }
            val show = picks.count { DjStylePicker.tierOf(it) == Tier.SHOW } / 200.0
            val base = picks.count { DjStylePicker.tierOf(it) == Tier.BASE } / 200.0
            // Row 1598 (owner: «más seguido, con criterio»): the showy ones about 1 transition in 7, still mostly plain.
            assertTrue("show share $show (seed $seed)", show in 0.05..0.22)
            // Row 1602 (owner, beta 6: «siento los efectos muy repetitivos»): the plain ones about half, no longer most.
            assertTrue("base share $base (seed $seed)", base in 0.3..0.55)
            assertEquals("every style shows up (seed $seed)", DjOutStyle.values().toSet(), picks.toSet())
        }
    }

    @Test
    fun `fifty ballads never get a showy effect nor the thin high-pass`() {
        val picks = run(DjStylePicker(Random(5)), 50, DjGenreTable.eligible(GenreClass.SOFT, GenreClass.SOFT))
        assertTrue(picks.none { DjStylePicker.tierOf(it) == Tier.SHOW })
        assertTrue(picks.none { it == DjOutStyle.HIGH_PASS })
        for (i in 1 until picks.size) assertNotEquals(picks[i - 1], picks[i])
    }

    @Test
    fun `no grid no loop roll, rapid skipping stays plain and an abrupt ending prefers an echo`() {
        val all = DjGenreTable.eligible(GenreClass.ENERGETIC, GenreClass.ENERGETIC)
        assertTrue(run(DjStylePicker(Random(3)), 200, all, roll = false).none { it == DjOutStyle.LOOP_ROLL })
        val p = DjStylePicker(Random(9))
        p.next(all, hardEnding = false, manual = true, nowMs = 0L, loopRollPossible = false)
        for (i in 1..50) {
            val s = p.next(all, hardEnding = false, manual = true, nowMs = i * 5_000L, loopRollPossible = false)
            assertEquals("skip $i", Tier.BASE, DjStylePicker.tierOf(s))
        }
        // Row 1619 (owner 2026-12-17, «Eco solo más probable»; was «always an echo», row 1473): an abrupt ending weighs the
        // echo styles x3. First transition of 1000 fresh pickers, with the styles of row 2312: about 37 % echo with an abrupt
        // ending (6.0 of 16.4 in weight), about 16 % without (2.0 of 12.4) — clearly more often, and not always.
        assertEquals(3.0, DjStylePicker.HARD_ENDING_ECHO_FACTOR, 0.0)
        fun echoShare(hard: Boolean) = (0 until 1000).count {
            DjStylePicker(Random(it)).next(all, hardEnding = hard, manual = false, nowMs = 0L, loopRollPossible = true).echo
        } / 1000.0
        val hardShare = echoShare(hard = true)
        val plainShare = echoShare(hard = false)
        assertTrue("an abrupt ending echoes often: $hardShare", hardShare in 0.30..0.45)
        assertTrue("clearly more often than without: $hardShare vs $plainShare", hardShare > plainShare + 0.15)
        // The recent-styles memory still rotates a run of abrupt endings: never the same style twice in a row.
        val h = DjStylePicker(Random(11))
        val hardRun = (0 until 100).map { h.next(all, hardEnding = true, manual = false, nowMs = it * 200_000L, loopRollPossible = true) }
        for (i in 1 until hardRun.size) assertNotEquals(hardRun[i - 1], hardRun[i])
        assertTrue("echoes and other styles both come up", hardRun.any { it.echo } && hardRun.any { !it.echo })
        // Where the genres allow no echo style, an abrupt ending no longer forces one.
        assertEquals(DjOutStyle.CLEAN, DjStylePicker(Random(1)).next(setOf(DjOutStyle.CLEAN), true, false, 0L, false))
    }

    @Test
    fun `the clean mix is rarer on energetic songs`() {
        val all = DjGenreTable.eligible(GenreClass.ENERGETIC, GenreClass.ENERGETIC)
        val calm = run(DjStylePicker(Random(4)), 2_000, all).count { it == DjOutStyle.CLEAN }
        val busy = run(DjStylePicker(Random(4)), 2_000, all, energetic = true).count { it == DjOutStyle.CLEAN }
        assertTrue("$busy < $calm", busy < calm)
    }

    @Test
    fun `the genre table sorts the families and keeps the conservative set when they differ`() {
        assertEquals(GenreClass.ENERGETIC, DjGenreTable.classOf("reggaeton", "urbano"))
        assertEquals(GenreClass.ENERGETIC, DjGenreTable.classOf(null, "electronica"))
        assertEquals(GenreClass.ENERGETIC, DjGenreTable.classOf("merengue", "tropical"))
        assertEquals(GenreClass.SOFT, DjGenreTable.classOf("balada", "pop"))
        assertEquals(GenreClass.SOFT, DjGenreTable.classOf("bachata", "tropical"))
        assertEquals(GenreClass.SOFT, DjGenreTable.classOf(null, "worship"))
        assertEquals(GenreClass.ROCK, DjGenreTable.classOf("metal", "rock"))
        assertEquals(GenreClass.UNKNOWN, DjGenreTable.classOf(null, null))
        assertEquals(GenreClass.UNKNOWN, DjGenreTable.classOf("pop", "pop"))

        val showy = setOf(DjOutStyle.TAPE_STOP, DjOutStyle.LOOP_ROLL, DjOutStyle.RISER, DjOutStyle.BACKSPIN)
        val sways = setOf(DjOutStyle.RADIO, DjOutStyle.JET, DjOutStyle.PAN) // row 2312: they suit any music
        assertEquals(DjOutStyle.values().toSet(), DjGenreTable.eligible(GenreClass.ENERGETIC, GenreClass.ENERGETIC))
        for (c in GenreClass.values()) {
            if (c != GenreClass.ENERGETIC) assertTrue("$c: no showy effect", DjGenreTable.ELIGIBLE.getValue(c).intersect(showy).isEmpty())
        }
        assertEquals(
            setOf(DjOutStyle.CLEAN, DjOutStyle.LOW_PASS, DjOutStyle.REVERB, DjOutStyle.ECHO) + sways,
            DjGenreTable.eligible(GenreClass.ENERGETIC, GenreClass.SOFT),
        )
        assertEquals(setOf(DjOutStyle.LOW_PASS, DjOutStyle.REVERB, DjOutStyle.ECHO) + sways, DjGenreTable.eligible(GenreClass.ROCK, GenreClass.SOFT))
        assertFalse(DjOutStyle.CLEAN in DjGenreTable.eligible(GenreClass.ROCK, GenreClass.ROCK))
    }

    @Test
    fun `a loop roll starts on the outgoing grid inside the fade, or not at all`() {
        // 120 BPM (500 ms), last beat 300 ms before a 200 s end, fade of 8 s starting at 191 s: 0.45 of it is 194.6 s.
        val b = DjMixPlanning.loopRollStartMs(positionMs = 191_000L, durOutMs = 8_000L, anchorMs = 199_700.0, beatMs = 500.0, durationMs = 200_000L)
        assertEquals(194_700.0, b!!, 0.001)
        // No room left for the beat and its repeats before the end.
        assertEquals(null, DjMixPlanning.loopRollStartMs(198_500L, 2_000L, 199_700.0, 500.0, 200_000L))
        // A grid too far from the end it was measured at.
        assertEquals(null, DjMixPlanning.loopRollStartMs(100_000L, 8_000L, 199_700.0, 500.0, 200_000L))
        assertEquals(null, DjMixPlanning.loopRollStartMs(191_000L, 8_000L, 199_700.0, 0.0, 200_000L))
    }

    @Test
    fun `row 1598 - a measured fast tempo counts as energetic and an unknown new song does not narrow the set`() {
        assertEquals(GenreClass.ENERGETIC, DjGenreTable.fromMeasuredTempo(126.0, null))
        assertEquals(GenreClass.ENERGETIC, DjGenreTable.fromMeasuredTempo(-1.0, 128.0))
        assertEquals(GenreClass.ENERGETIC, DjGenreTable.fromMeasuredTempo(127.0, 128.0))
        assertEquals("quiet pop around 96 stays unknown", GenreClass.UNKNOWN, DjGenreTable.fromMeasuredTempo(96.0, null))
        assertEquals("readings that disagree", GenreClass.UNKNOWN, DjGenreTable.fromMeasuredTempo(64.0, 128.0))
        assertEquals(GenreClass.UNKNOWN, DjGenreTable.fromMeasuredTempo(72.0, null))
        assertEquals(GenreClass.UNKNOWN, DjGenreTable.fromMeasuredTempo(0.0, -1.0))
        assertEquals(GenreClass.UNKNOWN, DjGenreTable.fromMeasuredTempo(null, null))
        assertEquals(DjOutStyle.values().toSet(), DjGenreTable.eligible(GenreClass.ENERGETIC, GenreClass.UNKNOWN))
        assertFalse(DjOutStyle.TAPE_STOP in DjGenreTable.eligible(GenreClass.UNKNOWN, GenreClass.UNKNOWN))
        assertFalse(DjOutStyle.TAPE_STOP in DjGenreTable.eligible(GenreClass.SOFT, GenreClass.UNKNOWN))
        assertEquals(10_000L, DjStylePicker.RAPID_MANUAL_MS)
    }

    @Test
    fun `row 1602 - songs of unknown genre get the whole plain set, each about as often, never the showy ones`() {
        val unknown = DjGenreTable.eligible(GenreClass.UNKNOWN, GenreClass.UNKNOWN)
        assertTrue(DjOutStyle.LOW_PASS_ECHO in unknown)
        for (seed in listOf(1, 7, 42)) {
            val picks = run(DjStylePicker(Random(seed)), 600, unknown)
            assertTrue(picks.none { DjStylePicker.tierOf(it) == Tier.SHOW })
            for (style in unknown) {
                val share = picks.count { it == style } / 600.0
                assertTrue("$style share $share (seed $seed)", share in 0.06..0.20)
            }
        }
    }

    @Test
    fun `row 2312 - no effect takes over any kind of music and the last ones never come back`() {
        for (c in GenreClass.values()) {
            val styles = DjGenreTable.withEffect(DjGenreTable.eligible(c, c))
            assertTrue("$c has ${styles.size}", styles.size >= 6)
            for (seed in listOf(1, 7, 42, 2026)) {
                val picks = run(DjStylePicker(Random(seed)), 1_200, styles, energetic = c == GenreClass.ENERGETIC)
                assertEquals("$c: every effect plays", styles, picks.toSet())
                assertTrue("$c: always an effect", DjOutStyle.CLEAN !in picks)
                // Before, on soft music: low-pass 35 %, echo 33 %, reverb 32 %; elsewhere two plain filters took 43 to 47 %.
                val most = picks.groupingBy { it }.eachCount().maxBy { it.value }
                assertTrue("$c: ${most.key} takes ${most.value / 1_200.0}", most.value / 1_200.0 <= 0.21)
                val apart = if (c == GenreClass.ENERGETIC) 3 else 2
                for (i in picks.indices) for (back in 1..apart) {
                    if (i >= back) assertNotEquals("$c, seed $seed at $i, $back before", picks[i - back], picks[i])
                }
            }
        }
    }

    @Test
    fun `row 2312 - a short fade never gets the riser nor the backspin`() {
        val all = DjGenreTable.eligible(GenreClass.ENERGETIC, GenreClass.ENERGETIC)
        val p = DjStylePicker(Random(8))
        val picks = (0 until 400).map { p.next(all, false, false, it * 200_000L, loopRollPossible = true, fadeMs = 3_900L) }
        assertTrue(picks.none { it == DjOutStyle.RISER || it == DjOutStyle.BACKSPIN })
    }
}
