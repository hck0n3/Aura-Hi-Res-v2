package iad1tya.echo.music.playback

import iad1tya.echo.music.playback.audio.DjFlavor
import iad1tya.echo.music.playback.audio.DjMixCurves
import iad1tya.echo.music.playback.audio.DjOutStyle
import iad1tya.echo.music.playback.audio.DjReverb
import java.io.File
import kotlin.math.abs
import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Registry row 2100 (owner 2026-12-22, «verifica los efectos de las transiciones DJ, porque los siento repetitivos»): every style
 * sounded the same each time. Each transition now plays its style in one of three flavours, never the one it had the last time.
 */
class DjFlavorTest {
    private val root: File = generateSequence(File("").absoluteFile) { it.parentFile }
        .first { File(it, "settings.gradle.kts").isFile }

    private fun main(path: String) = File(root, "app/src/main/kotlin/com/music/echo/$path").readText()

    @Test
    fun `the standard flavour is the sound before row 2100`() {
        assertEquals(DjMixCurves.ECHO_FEEDBACK, DjFlavor.STANDARD.echoFeedback, 0f)
        assertEquals(DjReverb.FEEDBACK, DjFlavor.STANDARD.reverbFeedback, 0f)
        assertEquals(DjMixCurves.TAPE_STOP_MS, DjFlavor.tapeStopMs(DjFlavor.STANDARD))
        assertEquals(DjMixPlanning.ECHO_FIXED_MS, DjMixPlanning.echoDelayMs(0f, DjFlavor.STANDARD.echoBeats))
        assertEquals(375, DjMixPlanning.echoDelayMs(120f, DjFlavor.STANDARD.echoBeats))
        assertEquals(3, DjFlavor.ALL.distinct().size)
    }

    @Test
    fun `each flavour sounds different, within the effect's safe range`() {
        val delaysKnown = DjFlavor.ALL.map { DjMixPlanning.echoDelayMs(120f, it.echoBeats) }
        assertEquals(listOf(250, 375, 500), delaysKnown)
        val delaysUnknown = DjFlavor.ALL.map { DjMixPlanning.echoDelayMs(0f, it.echoBeats) }
        assertEquals(3, delaysUnknown.distinct().size)
        for (f in DjFlavor.ALL) {
            assertTrue(f.echoFeedback in 0.2f..0.6f) // each repeat quieter than the one before
            assertTrue(f.reverbFeedback in 0.75f..0.9f)
            assertTrue(DjFlavor.tapeStopMs(f) in 1_800..3_300) // row 2313: twice as long as before
            for (bpm in listOf(0f, 60f, 90f, 128f, 175f, 200f)) {
                assertTrue(DjMixPlanning.echoDelayMs(bpm, f.echoBeats) in DjMixCurves.ECHO_MIN_MS..DjMixCurves.ECHO_MAX_MS)
            }
        }
    }

    @Test
    fun `every brake fits what is left of the fade`() {
        assertEquals(3_040, DjFlavor.tapeStopMs(DjFlavor.fit(DjFlavor.WIDE, 8_000L))) // all that is left
        assertEquals(1_140, DjFlavor.tapeStopMs(DjFlavor.fit(DjFlavor.WIDE, 4_000L)))
        assertEquals("rows 2318 and 2359: a longer brake in a long mix, never the 8 s it was", listOf(2_400, 3_200, 4_320), DjFlavor.ALL.map { DjFlavor.tapeStopMs(DjFlavor.fit(it, 16_000L)) })
        // Review: where the rest of the fade leaves no more than the standard brake, the long one would sound just like it, so it
        // plays the short brake instead (still a different sound from the standard one).
        for (fade in listOf(1_000L, 2_000L, 4_000L)) {
            assertEquals("$fade", DjFlavor.fit(DjFlavor.TIGHT, fade).tapeStopScale, DjFlavor.fit(DjFlavor.WIDE, fade).tapeStopScale, 0f)
            for (f in DjFlavor.ALL) assertTrue("$fade", DjFlavor.tapeStopMs(DjFlavor.fit(f, fade)) <= (1f - DjMixCurves.TAPE_STOP_AT) * fade + 1f)
        }
        assertTrue(DjFlavor.tapeStopMs(DjFlavor.fit(DjFlavor.WIDE, 7_000L)) > DjMixCurves.TAPE_STOP_MS)
        assertEquals(DjFlavor.TIGHT, DjFlavor.fit(DjFlavor.TIGHT, 7_000L))
        assertEquals(DjFlavor.STANDARD, DjFlavor.fit(DjFlavor.STANDARD, 7_000L))
    }

    @Test
    fun `the deepest room stays bounded and dies away`() {
        val rate = 48_000
        val r = DjReverb(rate, 2).apply { feedback = DjFlavor.WIDE.reverbFeedback; latch() }
        val noise = Random(3)
        var peak = 0f
        repeat(rate) { for (c in 0 until 2) peak = maxOf(peak, abs(r.process(c, noise.nextFloat() * 2f - 1f))) }
        assertTrue("bounded: $peak", peak in 0.05f..3f)
        repeat(rate * 10) { for (c in 0 until 2) r.process(c, 0f) }
        var late = 0f
        repeat(rate / 10) { for (c in 0 until 2) late = maxOf(late, abs(r.process(c, 0f))) }
        assertTrue("gone after seconds: $late", late < 1e-3f)
    }

    @Test
    fun `a style never plays the flavour it had the last time, and each one comes up`() {
        val picker = DjStylePicker(Random(7))
        for (style in listOf(DjOutStyle.ECHO, DjOutStyle.LOW_PASS_ECHO, DjOutStyle.REVERB, DjOutStyle.TAPE_STOP, DjOutStyle.TAPE_ECHO)) {
            var prev: DjFlavor? = null
            val seen = HashSet<DjFlavor>()
            repeat(60) {
                val f = picker.flavorFor(style)
                assertNotEquals(prev, f)
                prev = f
                seen += f
            }
            assertEquals(DjFlavor.ALL.toSet(), seen)
        }
        for (style in listOf(DjOutStyle.LOW_PASS, DjOutStyle.HIGH_PASS, DjOutStyle.CLEAN, DjOutStyle.LOOP_ROLL)) {
            assertEquals(DjFlavor.STANDARD, picker.flavorFor(style))
        }
    }

    @Test
    fun `an echo never repeats the delay it had the last time, even where a slow tempo clamps it`() {
        val picker = DjStylePicker(Random(11))
        for (bpm in listOf(0f, 60f, 62f, 70f, 80f, 120f, 175f, 200f)) {
            var prevMs = -1
            repeat(40) {
                val ms = DjMixPlanning.echoDelayMs(bpm, picker.flavorFor(DjOutStyle.ECHO, bpm).echoBeats)
                if (prevMs > 0) assertTrue("$bpm: $prevMs then $ms", maxOf(ms, prevMs).toFloat() / minOf(ms, prevMs) >= DjFlavor.SOUND_ALIKE)
                prevMs = ms
            }
        }
    }

    @Test
    fun `the next echo or brake never sounds like the one played last, whatever the tempo or the fade`() {
        // Review: WIDE at 120 BPM played 500 ms; at 90 BPM STANDARD is 500 ms too, so it must not come next.
        for (seed in 0 until 40) {
            val p = DjStylePicker(Random(seed))
            var f = p.flavorFor(DjOutStyle.ECHO, 120f)
            while (f != DjFlavor.WIDE) f = p.flavorFor(DjOutStyle.ECHO, 120f)
            assertNotEquals("seed $seed", 500, DjMixPlanning.echoDelayMs(90f, p.flavorFor(DjOutStyle.ECHO, 90f).echoBeats))
        }
        // Review: in a short fade the long brake is cut to the short one; the next brake differs from the one heard.
        val p = DjStylePicker(Random(3))
        for (fade in listOf(2_000L, 2_500L, 8_000L, 3_000L, 10_000L)) {
            var prevMs = -1
            repeat(30) {
                val ms = DjFlavor.tapeStopMs(DjFlavor.fit(p.flavorFor(DjOutStyle.TAPE_STOP, fadeOutMs = fade), fade))
                if (prevMs > 0) assertTrue("$fade: $prevMs then $ms", maxOf(ms, prevMs).toFloat() / minOf(ms, prevMs) >= DjFlavor.SOUND_ALIKE)
                prevMs = ms
            }
        }
    }

    @Test
    fun `the brake heard in the fade is the one the next is told apart from`() {
        for (seed in 0 until 20) {
            val p = DjStylePicker(Random(seed))
            p.flavorFor(DjOutStyle.TAPE_STOP, fadeOutMs = 10_000L)
            p.heardBrake(1_800) // the fade that played was short: the short brake was heard
            val next = DjFlavor.tapeStopMs(DjFlavor.fit(p.flavorFor(DjOutStyle.TAPE_STOP, fadeOutMs = 10_000L), 10_000L))
            assertNotEquals("seed $seed", 1_800, next)
        }
        val engine = main("playback/CrossfadeEngine.kt")
        assertTrue(engine.contains("djMix.styles.heardBrake(DjFlavor.tapeStopMs(DjFlavor.fit(djFade.flavor, durOut))) // row 2100 review: the brake as heard"))
    }

    @Test
    fun `the last flavour of each style survives a restart`() {
        val before = DjStylePicker(Random(5))
        before.next(setOf(DjOutStyle.ECHO), hardEnding = false, manual = false, nowMs = 0L, loopRollPossible = false)
        val echo = before.flavorFor(DjOutStyle.ECHO)
        val stop = before.flavorFor(DjOutStyle.TAPE_STOP)
        val line = before.encode()
        assertTrue(line, line.contains("\tflav="))
        assertTrue(line, line.contains("\tsnd="))
        for (seed in 0 until 30) {
            val after = DjStylePicker(Random(seed))
            assertTrue(after.restore(line))
            assertNotEquals("seed $seed", echo, after.flavorFor(DjOutStyle.ECHO))
            assertNotEquals("seed $seed", stop, after.flavorFor(DjOutStyle.TAPE_STOP))
        }
        // An old line without flavours, unknown names and bad indexes are skipped.
        assertTrue(DjStylePicker().restore("v=1\thist=echo\tago=echo:1\tshow=5"))
        val odd = DjStylePicker()
        assertTrue(!odd.restore("v=1\tflav=nope:1,echo:9,echo:x,lowpass:0"))
    }

    @Test
    fun `the flavour reaches the effects and is logged`() {
        val dj = main("playback/DjMixEngine.kt")
        assertEquals(2, Regex("""val flavor = djMix\.styles\.flavorFor\(style, bpm = outBpm, fadeOutMs = (crossfadeDurationOf\(fadingPlayer\)|manualCrossfadeMs)\.toLong\(\)\) // row 2100""").findAll(dj).count())
        assertEquals("each fade: the echo's delay and the tape's (row 2317)", 4, Regex("""DjMixPlanning\.echoDelayMs\(bpm = outBpm, beats = flavor\.echoBeats\)""").findAll(dj).count())
        assertTrue(dj.contains("flavor = flavor,\n        leadMs = leadMs,\n    )"))
        assertTrue(dj.contains("style = style, flavor = flavor)"))
        assertEquals(2, Regex("""flavor=\$\{iad1tya\.echo\.music\.playback\.audio\.DjFlavor\.ALL\.indexOf\(flavor\)\}""").findAll(dj).count())

        val engine = main("playback/CrossfadeEngine.kt")
        assertTrue(engine.contains("if (djOn) djOut?.flavor(DjFlavor.fit(djFade.flavor, durOut)) // row 2100: before the effects read it\n                if (djOn) {\n                    djOut?.sweep("))

        val p = main("playback/audio/CrossfadeDjFilterAudioProcessor.kt")
        assertTrue(p.contains("echoLine[at] = (echoMix * w + echoFeedback * damped).toFloat()"))
        assertTrue(p.contains("echoFeedback = flavor.echoFeedback.toDouble() // row 2100: read once per block"))
        assertTrue(p.contains("reverbFx?.feedback = flavor.reverbFeedback // row 2100"))
        assertTrue(p.contains("val ms = if (durationMs == DjMixCurves.TAPE_STOP_MS) DjFlavor.tapeStopMs(flavor) else durationMs"))
        val stop = p.substringAfter("    fun stop() {").substringBefore("\n    }\n")
        assertTrue(stop.contains("flavor = DjFlavor.STANDARD"))
        val reset = p.substringAfter("override fun onReset() {").substringBefore("\n    }\n")
        assertTrue(reset.contains("flavor = DjFlavor.STANDARD"))
        assertTrue(main("playback/audio/DjFx.kt").contains("line[at] = input + s * roomFeedback"))
        assertTrue(p.contains("rv?.latch() // row 2100: the reverb's room, once per block"))
    }
}
