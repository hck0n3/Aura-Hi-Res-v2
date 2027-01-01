package iad1tya.echo.music.playback

import iad1tya.echo.music.playback.DjGenreTable.GenreClass
import iad1tya.echo.music.playback.DjStylePicker.Tier
import iad1tya.echo.music.playback.audio.DjOutStyle
import iad1tya.echo.music.playback.audio.DjTail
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

    /** Row 2313: the picker works over every style; [DjGenreTable.CHOSEN] is what the app gives it. */
    private val every = DjOutStyle.values().toSet()

    private fun run(picker: DjStylePicker, n: Int, eligible: Set<DjOutStyle>, roll: Boolean = true, energetic: Boolean = false) =
        (0 until n).map {
            picker.next(eligible, hardEnding = false, manual = false, nowMs = it * 200_000L, loopRollPossible = roll, energetic = energetic)
        }

    @Test
    fun `two hundred reggaeton transitions never repeat, keep the cooldowns and stay mostly plain`() {
        for (seed in listOf(1, 7, 42, 2026)) {
            val picks = run(DjStylePicker(Random(seed)), 200, every, energetic = true)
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
            // Row 2317: with six showy styles of twenty-one, all weighing the same, about 1 transition in 4.
            assertTrue("show share $show (seed $seed)", show in 0.15..0.35)
            // Row 1602 (owner, beta 6: «siento los efectos muy repetitivos»): the plain ones about half, no longer most.
            assertTrue("base share $base (seed $seed)", base in 0.3..0.55)
            assertEquals("every style shows up (seed $seed)", DjOutStyle.values().toSet(), picks.toSet())
        }
    }

    @Test
    fun `rows 2313 to 2360 - every kind of music plays only the effects the owner chose, all of them, evenly`() {
        val chosen = setOf(DjOutStyle.LOW_PASS, DjOutStyle.SPACE, DjOutStyle.CURTAIN, DjOutStyle.WAVE, DjOutStyle.AIR, DjOutStyle.SWIRL) // row 2398
        for (out in GenreClass.values()) for (inc in GenreClass.values()) {
            assertEquals("$out+$inc", chosen, DjGenreTable.withEffect(DjGenreTable.eligible(out, inc)))
        }
        for (seed in listOf(1, 7, 42, 2026)) {
            val picks = run(DjStylePicker(Random(seed)), 1_200, chosen, energetic = true)
            for (style in chosen) {
                val share = picks.count { it == style } / 1_200.0
                assertTrue("$style $share (seed $seed)", share in 0.11..0.23)
            }
            for (i in 1 until picks.size) assertNotEquals("seed $seed at $i", picks[i - 1], picks[i])
        }
        // Row 2360 («solo escucho dos transiciones»): skipping fast goes through all of them too.
        val p = DjStylePicker(Random(4))
        val quick = (0 until 40).map { p.next(chosen, hardEnding = false, manual = true, nowMs = it * 1_000L, loopRollPossible = false) }
        for (i in 1 until quick.size) assertNotEquals("$i", quick[i - 1], quick[i])
        for (i in 2 until quick.size) assertEquals("at $i: $quick", 3, quick.subList(i - 2, i + 1).toSet().size)
        for (i in 0..quick.size - 24) assertEquals("at $i: $quick", chosen, quick.subList(i, i + 24).toSet())
        assertTrue("no turntable stop while skipping: $quick", quick.drop(1).none { DjStylePicker.tierOf(it) == Tier.SHOW })
    }

    @Test
    fun `no grid no loop roll, rapid skipping plays no turntable stop and an abrupt ending prefers an echo`() {
        val all = every
        assertTrue(run(DjStylePicker(Random(3)), 200, all, roll = false).none { it == DjOutStyle.LOOP_ROLL })
        val p = DjStylePicker(Random(9))
        p.next(all, hardEnding = false, manual = true, nowMs = 0L, loopRollPossible = false)
        for (i in 1..50) {
            val s = p.next(all, hardEnding = false, manual = true, nowMs = i * 5_000L, loopRollPossible = false)
            assertNotEquals("skip $i", Tier.SHOW, DjStylePicker.tierOf(s))
        }
        // Row 1619 (owner 2026-12-17, «Eco solo más probable»; was «always an echo», row 1473): an abrupt ending weighs the
        // echo styles x3. First transition of 1000 fresh pickers, with the styles of row 2317: about 29 % echo with an abrupt
        // ending (6 of 21 in weight), about 12 % without (2 of 17) — clearly more often, and not always.
        assertEquals(3.0, DjStylePicker.HARD_ENDING_ECHO_FACTOR, 0.0)
        fun echoShare(hard: Boolean) = (0 until 1000).count {
            DjStylePicker(Random(it)).next(all, hardEnding = hard, manual = false, nowMs = 0L, loopRollPossible = true).echo
        } / 1000.0
        val hardShare = echoShare(hard = true)
        val plainShare = echoShare(hard = false)
        assertTrue("an abrupt ending echoes often: $hardShare", hardShare in 0.22..0.36)
        assertTrue("clearly more often than without: $hardShare vs $plainShare", hardShare > plainShare + 0.1)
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
        val all = every
        val calm = run(DjStylePicker(Random(4)), 2_000, all).count { it == DjOutStyle.CLEAN }
        val busy = run(DjStylePicker(Random(4)), 2_000, all, energetic = true).count { it == DjOutStyle.CLEAN }
        assertTrue("$busy < $calm", busy < calm)
    }

    @Test
    fun `the genre table sorts the families`() {
        assertEquals(GenreClass.ENERGETIC, DjGenreTable.classOf("reggaeton", "urbano"))
        assertEquals(GenreClass.ENERGETIC, DjGenreTable.classOf(null, "electronica"))
        assertEquals(GenreClass.ENERGETIC, DjGenreTable.classOf("merengue", "tropical"))
        assertEquals(GenreClass.SOFT, DjGenreTable.classOf("balada", "pop"))
        assertEquals(GenreClass.SOFT, DjGenreTable.classOf("bachata", "tropical"))
        assertEquals(GenreClass.SOFT, DjGenreTable.classOf(null, "worship"))
        assertEquals(GenreClass.ROCK, DjGenreTable.classOf("metal", "rock"))
        assertEquals(GenreClass.UNKNOWN, DjGenreTable.classOf(null, null))
        assertEquals(GenreClass.UNKNOWN, DjGenreTable.classOf("pop", "pop"))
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
    fun `row 1598 - a measured fast tempo counts as energetic`() {
        assertEquals(GenreClass.ENERGETIC, DjGenreTable.fromMeasuredTempo(126.0, null))
        assertEquals(GenreClass.ENERGETIC, DjGenreTable.fromMeasuredTempo(-1.0, 128.0))
        assertEquals(GenreClass.ENERGETIC, DjGenreTable.fromMeasuredTempo(127.0, 128.0))
        assertEquals("quiet pop around 96 stays unknown", GenreClass.UNKNOWN, DjGenreTable.fromMeasuredTempo(96.0, null))
        assertEquals("readings that disagree", GenreClass.UNKNOWN, DjGenreTable.fromMeasuredTempo(64.0, 128.0))
        assertEquals(GenreClass.UNKNOWN, DjGenreTable.fromMeasuredTempo(72.0, null))
        assertEquals(GenreClass.UNKNOWN, DjGenreTable.fromMeasuredTempo(0.0, -1.0))
        assertEquals(GenreClass.UNKNOWN, DjGenreTable.fromMeasuredTempo(null, null))
        assertEquals(10_000L, DjStylePicker.RAPID_MANUAL_MS)
    }

    @Test
    fun `row 2312 - a short fade never gets an effect that needs time`() {
        val all = every
        val p = DjStylePicker(Random(8))
        val picks = (0 until 400).map { p.next(all, false, false, it * 200_000L, loopRollPossible = true, fadeMs = 3_900L) }
        assertTrue(picks.none { it == DjOutStyle.RISER || it == DjOutStyle.BACKSPIN || it in DjTail.STYLES })
    }
}
