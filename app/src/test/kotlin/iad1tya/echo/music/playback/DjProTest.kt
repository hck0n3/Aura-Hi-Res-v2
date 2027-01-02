package iad1tya.echo.music.playback

import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.exoplayer.source.SinglePeriodTimeline
import iad1tya.echo.music.playback.audio.CrossfadeDjFilterAudioProcessor
import iad1tya.echo.music.playback.audio.DjBeatAnalysis
import iad1tya.echo.music.playback.audio.DjLive
import iad1tya.echo.music.playback.audio.DjLiveKind
import iad1tya.echo.music.playback.audio.DjMono
import iad1tya.echo.music.playback.audio.DjOutStyle
import iad1tya.echo.music.playback.audio.DjRhythm
import iad1tya.echo.music.playback.audio.DjSections
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.floor
import kotlin.math.log10
import kotlin.math.pow
import kotlin.math.sin

/** Row 2370 («DJ Pro»): the same songs and the same results as in Aura for PC (`crates/player/src/dj`), and how it is wired. */
class DjProTest {

    // ------------------------------------------------------------------ where a song changes

    /** Beats of 0.5 s from 0.2 s on, [db] loud, with the bass on every fourth from the one numbered [first]. */
    private fun bands(secs: Int = 90, first: Int = 0, db: (Double) -> Float): DjSections.Bands {
        fun one(bass: Boolean) = FloatArray(secs * 100) { hop ->
            val t = hop / 100.0
            val on = floor((t - 0.19 - first * 0.5) / 0.5).mod(4.0) == 0.0
            db(t) - ((t - 0.2).mod(0.5) * 40.0).toFloat() - if (bass && !on) 9f else 0f
        }
        return DjSections.Bands(one(false), one(true), one(false), 10.0)
    }

    private val beat = DjBeatAnalysis.Beat(120.0, 200.0, false, 5.0)

    @Test
    fun `row 2391 - the bars are counted from the beat with the bass`() {
        for (first in 0..3) {
            val song = bands(40, first) { -12f }
            val found = DjSections.count(song, beat)
            assertTrue(found.bar && found.bpm == 120.0)
            assertEquals("$first", 0.0, (found.firstBeatMs - 200.0 - first * 500.0 + 1.0).mod(2_000.0) - 1.0, 1.0)
            assertEquals("a fast song at half its beat", 120.0, DjSections.count(song, DjBeatAnalysis.Beat(240.0, 200.0, false, 5.0)).bpm, 0.0)
        }
    }

    @Test
    fun `row 2391 - and from where the chords change, when the bass does not tell`() {
        // Four beats of one chord and four of another, from the third beat on; every beat sounds alike.
        val rate = 44_100
        val samples = ByteBuffer.allocateDirect(40 * rate * 2).order(ByteOrder.nativeOrder())
        repeat(40 * rate) { i ->
            val t = i / rate.toDouble()
            val low = floor((t - 0.2 - 1.0) / 2.0).toInt() % 2 == 0
            val notes = if (low) listOf(261.6, 329.6, 392.0) else listOf(349.2, 440.0, 523.3)
            samples.putShort((notes.sumOf { sin(2 * PI * it * t) } / 4 * 32_767).toInt().toShort())
        }
        samples.flip()
        val mono = DjMono().apply { feed(samples, isFloat = false, channels = 1, sampleRate = rate) }
        val flat = bands(40) { -12f }
        val song = DjSections.Bands(flat.all, flat.all, flat.high, 10.0, mono)
        assertEquals(1_200.0, DjSections.count(song, beat).firstBeatMs, 1.0)
    }

    @Test
    fun `a song takes off where its strong part begins`() {
        val song = bands(first = 2) { t -> if (t in 9.2..41.199) -24f else -12f }
        val onBeat = DjSections.takeoff(song, DjSections.count(song, beat))!!
        assertEquals(41_200.0, onBeat.ms, 1.0)
        assertEquals(120.0, onBeat.bpm, 0.0)
        val free = DjSections.takeoff(song, null)!!
        assertEquals(41_200.0, free.ms, 600.0)
        assertEquals(0.0, free.bpm, 0.0)
    }

    @Test
    fun `row 2419 - a song takes off soon after its own rhythm has begun`() {
        for (begins in listOf(0.0, 9.2, 25.2, 41.2)) {
            val song = bands(first = 2) { t -> if (t < begins - 0.001) -30f else -12f }
            for (b in listOf(DjSections.count(song, beat), null)) {
                val after = DjSections.takeoff(song, b)!!.ms / 1_000.0 - begins
                assertTrue("$begins: $after", after in DjSections.TAKEOFF_AFTER - 1.0..DjSections.TAKEOFF_AFTER + 9.0)
            }
        }
    }

    @Test
    fun `a song leaves when a phrase ends`() {
        val song = bands { t -> if (t >= 80.2) -40f else if (((t - 0.2) / 16.0).toInt() % 2 == 1) -10f else -15f }
        val exit = DjSections.exit(song, DjSections.count(song, beat))!!
        assertEquals(80_200.0, exit.solidMs, 1.0)
        assertEquals(120.0, exit.bpm, 0.0)
        assertTrue("${exit.phraseMs}", (exit.phraseMs - 80_200.0).mod(8_000.0) < 1.0)
    }

    @Test
    fun `row 2391 - an end without a clear beat may keep the tempo of the other`() {
        val song = bands { -12f }
        assertEquals(false to true, DjSections.agree(song, 120.0, song, 0.0))
        assertEquals(true to false, DjSections.agree(song, 0.0, song, 120.0))
        assertEquals("another tempo", false to false, DjSections.agree(song, 97.0, song, 0.0))
        // Read at two thirds of it: the clearer one is right.
        assertEquals(false to true, DjSections.agree(song, 120.0, song, 80.0))
        assertEquals("two tempos of its own", false to false, DjSections.agree(song, 120.0, song, 100.0))
    }

    // ------------------------------------------------------------------ the plan

    private fun song(bpm: Double, exitMs: Long = 5_000L, takeMs: Long = 50_000L) = DjTrackFactsStore.Facts(
        durationMs = 200_000L, relTailMs = 2_000L, solidZ = 4_000L, exitZ = exitMs, exitBpmZ = bpm, takeA = takeMs, takeBpmA = bpm,
    )

    private fun plan(
        out: DjTrackFactsStore.Facts = song(120.0),
        inc: DjTrackFactsStore.Facts = song(125.0),
        nowMs: Double = 10_000.0,
        nextMs: Double = 180_000.0,
        matchable: Boolean = true,
    ) = DjProPlanning.plan("a", "b", nowMs, 200_000.0, nextMs, out, inc, matchable)

    @Test
    fun `the old song leaves at the end of a phrase and the new one takes off there`() {
        // Bars of 2 s; phrases end 5 s before the end and every 8 s: the one that leaves it over nearest to 20 s before its end (row 2400).
        val p = plan()!!
        assertEquals(159_000.0, p.startMs, 1e-6)
        assertEquals(24_000.0, p.fadeMs, 1e-6)
        assertEquals(DjLive(6.0, 6.0), p.live)
        assertEquals(0.96, p.ratio!!, 1e-9)
        assertEquals(50_000.0, p.inStartMs + 12_000.0 * p.ratio, 1e-6)
        assertEquals(p.startMs + 12_000.0, p.leaveMs, 1e-6)
    }

    @Test
    fun `row 2391 - the two ends of a song agree on its bars`() {
        // Three bars into a phrase of its start.
        val f = song(120.0, exitMs = 4_000L, takeMs = 38_000L)
        fun end(f: DjTrackFactsStore.Facts) = DjProPlanning.counted(f, 200_000.0).second!!.anchorMs
        assertEquals(190_000.0, end(f), 1e-6)
        // One that only keeps the tempo of the other takes its bars.
        assertEquals(38_000.0, end(f.copy(exitBpmZ = 0.0, keptZ = 1)), 1e-6)
        assertNull(DjProPlanning.counted(f.copy(exitBpmZ = 0.0), 200_000.0).second)
        assertEquals(38_000.0, DjProPlanning.counted(f.copy(takeBpmA = 0.0, keptA = 1), 200_000.0).first!!.anchorMs, 1e-6)
    }

    @Test
    fun `row 2371 - without its measures the new song comes in at its second 30`() {
        val none = DjTrackFactsStore.Facts()
        val p = plan(out = none, inc = none, nextMs = 0.0)!!
        assertEquals(156_000.0, p.startMs, 1e-6)
        assertEquals(24_000.0, p.fadeMs, 1e-6)
        assertEquals(30_000.0, p.inStartMs, 1e-6)
        assertNull(p.ratio)
        assertNotNull("nothing strong in it", plan(inc = song(125.0).copy(takeA = -2L)))
        // With only the beat of both ends known, they meet on a bar.
        val out = DjTrackFactsStore.Facts(durationMs = 200_000L, bpmZ = 120.0, beatZ = 500L, barZ = 1)
        val met = plan(out = out, inc = DjTrackFactsStore.Facts(bpmA = 125.0, beatA = 100L, barA = 1))!!
        assertEquals(24_000.0, met.fadeMs, 1e-6)
        assertTrue(met.inStartMs in 29_000.0..31_000.0)
        val bars = (met.takeoffMs - 100.0) / 1_920.0
        assertEquals(Math.rint(bars), bars, 1e-6)
    }

    @Test
    fun `row 2371 - after a jump near the end the mix is as short as it takes`() {
        val none = DjTrackFactsStore.Facts()
        var last = 25_000.0
        for (now in listOf(165_000.0, 172_000.0, 178_000.0, 184_000.0, 188_000.0)) {
            val p = plan(nowMs = now)!!
            assertTrue(p.startMs >= now + DjProPlanning.READY_MS && p.startMs + p.fadeMs <= 198_001.0)
            assertTrue(p.fadeMs <= last && p.inStartMs > 30_000.0)
            last = p.fadeMs
            assertEquals(30_000.0, plan(out = none, inc = none, nowMs = now, nextMs = 0.0)!!.inStartMs, 1e-6)
        }
        assertNull("the last seconds are for the usual mix", plan(nowMs = 193_000.0))
        assertTrue("a short song gives up less", plan(nextMs = 100_000.0)!!.inStartMs in 20_000.0..30_000.0)
        assertNull(plan(nextMs = 55_000.0))
    }

    @Test
    fun `row 2419 - a song strong from its first seconds waits for a later phrase, not for second 30`() {
        val p = plan(inc = song(125.0, takeMs = 3_000L))!!
        assertTrue("${p.inStartMs}", p.inStartMs in 0.0..7_680.0)
        assertEquals("a phrase of it", 0.0, (p.takeoffMs - 3_000.0).mod(7_680.0), 1e-6)
        val apart = plan(inc = song(90.0, takeMs = 3_000L))!!
        assertNull(apart.ratio)
        assertTrue("${apart.inStartMs}", apart.inStartMs in 0.0..2_000.0)
        assertTrue(DjProPlanning.manualEnterMs(song(120.0, takeMs = 3_000L), 200_000.0, 24_000.0)!! in 0.0..2_000.0)
    }

    @Test
    fun `row 2422 - the leaving song goes down to a softer one, little by little, before they change hands`() {
        fun db(louder: Double, levelled: Boolean = false) = DjMixPlanning.incomingTrimDb(null, null, levelled, 7.0, louderDb = louder)
        assertEquals(-3.5f, db(3.5), 1e-4f)
        assertEquals(0f, db(-3.5), 0f)
        assertEquals(-6f, db(12.0), 0f)
        assertEquals("every song at one loudness already", 0f, db(6.0, levelled = true), 0f)
        val live = DjProMix(DjLive(6.0, 6.0), 0.0, 0.0)
        val plan = DjFadePlan(outgoingDropDb = -6f, live = live)
        assertEquals(1f, plan.outgoingGain(0f), 0f)
        assertEquals(0.501f, plan.outgoingGain(0.4f), 1e-3f)
        for (i in 1..240) assertTrue(20 * kotlin.math.log10(plan.outgoingGain((i - 1) / 240f) / plan.outgoingGain(i / 240f)) in 0f..0.11f)
        assertEquals("only DJ Pro", 1f, DjFadePlan(outgoingDropDb = -6f).outgoingGain(1f), 0f)
    }

    @Test
    fun `row 2422 - loudness is told as an ear hears it`() {
        fun tone(hz: Double, gain: Double): DjMono {
            val rate = 44_100
            val samples = ByteBuffer.allocateDirect(30 * rate * 2).order(ByteOrder.nativeOrder())
            repeat(30 * rate) { samples.putShort((sin(2 * PI * hz * it / rate) * gain * 32_767).toInt().toShort()) }
            samples.flip()
            return DjMono().apply { feed(samples, isFloat = false, channels = 1, sampleRate = rate) }
        }
        assertEquals(-20.0, tone(997.0, 0.1).loudness(2_000.0), 0.2)
        assertEquals(-6.0, tone(997.0, 0.5).loudness(0.0), 0.2)
        assertTrue(tone(40.0, 0.5).loudness(0.0) < -9.0)
        assertEquals("too little of it", 0.0, tone(997.0, 0.5).loudness(25_000.0), 0.0)
    }

    @Test
    fun `row 2371 - a song asked for by hand comes in under way`() {
        assertEquals(30_000.0, DjProPlanning.manualEnterMs(null, 200_000.0, 10_000.0)!!, 1e-6)
        assertEquals("its strong part lands where the songs change hands", 38_000.0, DjProPlanning.manualEnterMs(song(120.0), 200_000.0, 24_000.0)!!, 1e-3)
        assertEquals(20_000.0, DjProPlanning.manualEnterMs(song(120.0), 80_000.0, 10_000.0)!!, 1e-6)
        assertNull(DjProPlanning.manualEnterMs(null, 0.0, 10_000.0))
        assertNull(DjProPlanning.manualEnterMs(song(120.0), 55_000.0, 10_000.0))
    }

    @Test
    fun `beats that cannot meet - nothing is stretched, and still at the end of a phrase`() {
        for (p in listOf(plan(inc = song(90.0))!!, plan(matchable = false)!!)) {
            assertNull(p.ratio)
            assertTrue(p.live.apart)
            assertEquals(159_000.0, p.startMs, 1e-6)
            assertEquals(24_000.0, p.fadeMs, 1e-6)
            assertEquals(38_000.0, p.inStartMs, 1e-6)
        }
    }

    @Test
    fun `the tempo goes back over eight bars`() {
        assertEquals(16_000L, DjProPlanning.easeStepMs(1.01, 2_000.0))
        assertEquals(4_000L, DjProPlanning.easeStepMs(0.93, 2_000.0))
    }

    // ------------------------------------------------------------------ how it is mixed (row 2391)

    private val styles = listOf(DjOutStyle.LOW_PASS, DjOutStyle.SPACE, DjOutStyle.CURTAIN, DjOutStyle.WAVE)

    @Test
    fun `row 2411 - a mix is about 24 seconds long whatever the tempo`() {
        for (bpm in 70..140) {
            val bar = 240_000.0 / bpm
            assertEquals("$bpm", 24_000.0, DjLive.of(bar).bars * bar, bar / 4 + 1.0)
            assertEquals("$bpm", 13_000.0, DjLive.brief(bar).bars * bar, bar / 4 + 1.0)
        }
        assertEquals(DjLive(6.0, 6.0), DjLive.of(2_000.0))
        assertEquals(DjLive(4.0, 5.0), DjLive.of(2_600.0))
    }

    @Test
    fun `row 2391 - both go into the effect together, and it is over little by little`() {
        val mix = DjLive(6.0, 6.0)
        for (i in 0..50) {
            val v = -6.0 + i / 10.0 * 1.14
            assertEquals(mix.effect(v, leaves = true), mix.effect(v, leaves = false), 0.001)
        }
        assertEquals(1.0, mix.effect(5.9, leaves = true), 0.001)
        // Row 2395 («que todos los efectos entren graduales y salgan graduales»): in no moment does most of it come, or go.
        for (kind in DjLiveKind.entries) for (m in listOf(mix, DjProPlanning.manual(24_000.0)).map { it.copy(kind = kind) }) {
            val quarter = 0.25
            var v = -m.before
            while (v < m.after) {
                for (leaves in listOf(true, false)) assertEquals("$kind $v", m.effect(v, leaves), m.effect(v + quarter, leaves), if (v < 0.0) 0.26 else 0.24)
                v += 0.05
            }
        }
        assertEquals(0.0, mix.effect(5.95, leaves = false), 0.001)
        assertTrue("not all at once", mix.effect(4.2, leaves = false) in 0.2..0.4)
    }

    @Test
    fun `row 2391 - the volumes move little by little, and both fit in the speakers`() {
        for (style in styles) for (kind in DjLiveKind.entries) for (mix in listOf(DjLive(6.0, 6.0), DjLive(3.0, 2.5), DjProPlanning.manual(24_000.0)).map { it.copy(kind = kind) }) {
            fun at(p: Float, leaves: Boolean) = mix.gain(style, p, leaves) * CrossfadeMath.overlapHeadroom(mix.sum(style, p), 0f, 1f)
            assertEquals(0f, at(0f, false), 0f)
            assertEquals(1f, at(0f, true), 0.001f)
            assertEquals(0f, at(1f, true), 0f)
            assertEquals(1f, at(1f, false), 0.001f)
            assertEquals("alone", 1f, mix.sum(style, 1f, outGone = true), 0.001f)
            // The new song is heard well before it takes over.
            assertTrue("$style", mix.gain(style, (0.6 * mix.before / mix.bars).toFloat(), false) > 0.65f)
            for (i in 1..500) for (leaves in listOf(true, false)) {
                // On the beat of the change the bass of the new one comes in, and room is made for it at once.
                val change = kotlin.math.abs(mix.v(i / 500.0)) < 0.06
                assertEquals("$style $mix at $i", at((i - 1) / 500f, leaves), at(i / 500f, leaves), if (!change) 0.04f else if (kind == DjLiveKind.OWN) 0.06f else 0.07f)
            }
        }
    }

    /** How loud a tone of [hz] of a song comes out of its filter at bar [v] of a mix with bars of 2 s, in dB. */
    private fun through(hz: Double, v: Double, leaves: Boolean, style: DjOutStyle = DjOutStyle.CURTAIN, apart: Boolean = false, side: Double = 1.0, kind: DjLiveKind = DjLiveKind.OWN): Double {
        val filter = CrossfadeDjFilterAudioProcessor { true }
        filter.configure(AudioProcessor.AudioFormat(48_000, 2, C.ENCODING_PCM_FLOAT))
        filter.flush(AudioProcessor.StreamMetadata.DEFAULT)
        filter.sweep(CrossfadeDjFilterAudioProcessor.FilterType.LOW_PASS, 300f) // not heard any more
        val live = DjLive(5.0, 3.5, apart, kind)
        filter.live(live, style, leaves, startMediaMs = 40_000.0, barMediaMs = 2_000.0, heardMediaMs = (40_000 + (v + 5.0) * 2_000).toLong() - 1_750, aheadMs = 500.0)
        val frames = 72_000 // it takes over in the first second (row 2395)
        val input = ByteBuffer.allocateDirect(frames * 8).order(ByteOrder.nativeOrder())
        repeat(frames) { i -> val x = (0.1 * sin(2 * PI * hz * i / 48_000)).toFloat(); input.putFloat(x); input.putFloat((x * side).toFloat()) }
        input.flip()
        filter.queueInput(input)
        val out = filter.output
        var power = 0.0
        val from = 60_000 - 2_400
        for (i in from until from + 4_800) power += out.getFloat(i * 8).toDouble().pow(2)
        return 10 * log10(power / 4_800 / (0.1 * 0.1 / 2)) - 20 * log10(maxOf(1.0, 10.0.pow(live.levelDb(style, v, leaves) / 20)))
    }

    @Test
    fun `row 2391 - the bass changes hands on the first beat of the phrase`() {
        assertEquals("the old one keeps it", 0.0, through(60.0, -2.6, true, DjOutStyle.LOW_PASS), 1.5)
        assertTrue("and then lets it go", through(60.0, -0.1, true, DjOutStyle.LOW_PASS) < -18.0)
        assertTrue("the new one waits", through(60.0, -0.4, false, DjOutStyle.LOW_PASS) < -18.0)
        assertEquals("and has it", 0.0, through(60.0, 0.4, false, DjOutStyle.LOW_PASS), 1.5)
    }

    @Test
    fun `row 2391 - each effect does its part to both songs, and leaves the new one as it is`() {
        for (leaves in listOf(true, false)) {
            assertTrue(through(9_000.0, -0.6, leaves, DjOutStyle.LOW_PASS) < -6.0)
            assertTrue(through(9_000.0, -0.6, leaves, DjOutStyle.WAVE) < -3.5)
            val middle = through(3_000.0, -0.6, leaves)
            val sides = through(3_000.0, -0.6, leaves, side = -1.0)
            assertTrue("$middle $sides", sides - middle > 8.0)
        }
        for (style in styles) for (hz in listOf(60.0, 1_300.0, 9_000.0)) assertEquals("$style $hz", 0.0, through(hz, 3.47, false, style), 0.3)
        assertTrue("without its drums", through(9_000.0, -1.0, false, apart = true) < -15.0)
        assertEquals("and with them", 0.0, through(9_000.0, 3.47, false, apart = true), 0.3)
    }

    /** «No se escucha casi nada y a los 5 segundos ya entra casi de un solo la otra»: for two seconds neither of them had its bass. */
    @Test
    fun `row 2409 - two songs whose beats cannot meet leave no hole between them`() {
        val both = (-12..12).map { it / 8.0 }.map { v -> listOf(true, false).sumOf { 10.0.pow(through(60.0, v, it, DjOutStyle.LOW_PASS, apart = true) / 10) } }
        assertTrue("$both", both.all { 10 * log10(it) > -6.0 })
        assertTrue("and the old one lets it go", through(60.0, 0.6, true, DjOutStyle.LOW_PASS, apart = true) < -18.0)
    }

    @Test
    fun `row 2409 - a change by hand is as long as any other mix`() {
        assertEquals(DjLive(6.0, 6.0), DjProPlanning.manual(DjProPlanning.MIN_MANUAL_MS.toDouble()))
        assertEquals("row 2413", DjLive(3.25, 3.25), DjProPlanning.manual(DjProPlanning.MIN_MANUAL_BRIEF_MS.toDouble()))
    }

    /** «Más tiempo de mezcla con las canciones al mismo volumen»; the one that leaves fades away after that, and the effect goes last. */
    @Test
    fun `row 2411 - both songs are equally loud for most of the mix before one of them goes`() {
        for (kind in listOf(DjLiveKind.OWN, DjLiveKind.SLOW, DjLiveKind.ECHO)) {
            val mix = DjLive(6.0, 6.0, kind = kind)
            val even = (0 until 240).count { i ->
                val (old, new) = listOf(true, false).map { mix.levelDb(DjOutStyle.LOW_PASS, i / 20.0 - 6.0, it) }
                kotlin.math.abs(old - new) < 3.0 && minOf(old, new) > -1.0
            } / 10.0
            assertTrue("$kind $even", even >= 8.0)
            val gone = ((6.0 + 0.62 * 6.0) / 12.0).toFloat()
            assertEquals(0f, mix.gain(DjOutStyle.LOW_PASS, gone + 0.001f, leaves = true), 0f)
            assertTrue("$kind", kind == DjLiveKind.ECHO || mix.effect(0.62 * 6.0, leaves = false) > 0.3)
        }
    }

    /** «En las de merengue escuché relajo»: every beat in its place, and one tambora two beats off the other. */
    @Test
    fun `row 2425 - the drums of the new song fall on those of the old one`() {
        val one = "b153d1d2b238f192c174a2f27737b1e1f1a7b0747837a1e1"
        assertEquals(0, DjRhythm.turn(one, one, bars = true))
        assertEquals(2, DjRhythm.turn(one, DjRhythm.turned(one, 2), bars = true))
        assertEquals("a beat off is not half a bar", 0, DjRhythm.turn(one, DjRhythm.turned(one, 1), bars = true))
        assertEquals(3, DjRhythm.turn(one, DjRhythm.turned(one, 1), bars = false))
        assertNull("the same from any beat", DjRhythm.turn("f000".repeat(12), "f000".repeat(12), bars = false))
        assertNull(DjRhythm.turn(one, "", bars = true))
        // At the end of a song.
        fun planned(turned: Int, halves: Boolean = true) = DjProPlanning.plan(
            "a", "b", 10_000.0, 200_000.0, 180_000.0,
            song(120.0).copy(leavesZ = one), song(125.0).copy(takesA = DjRhythm.turned(one, turned)), true, halves = halves,
        )!!
        assertEquals(planned(0).startMs, planned(2).startMs, 1e-6)
        assertEquals(planned(0).takeoffMs + 2 * 480.0, planned(2).takeoffMs, 1e-6)
        assertEquals(planned(0).inStartMs + 2 * 480.0, planned(2).inStartMs, 1e-6)
        assertEquals("their bars are known for sure", planned(0).takeoffMs, planned(2, halves = false).takeoffMs, 1e-6)
        // A fast merengue is counted at half its speed, and half a bar of it is one beat.
        fun fast(turned: Int, merengue: Boolean) = DjProPlanning.plan(
            "a", "b", 10_000.0, 200_000.0, 180_000.0,
            song(75.0).copy(leavesZ = one), song(75.0).copy(takesA = DjRhythm.turned(one, turned)), true, oneDrum = merengue, halves = true,
        )!!.takeoffMs
        assertEquals(fast(0, true) + 3 * 800.0, fast(1, true), 1e-6)
        assertEquals(fast(0, false), fast(1, false), 1e-6)
        // By hand.
        fun heard(at: Double, bar: Boolean, turned: Int) = DjBeatPlanning.Pulse(at, 500.0, bar, DjRhythm.turned(one, turned))
        fun skip(bar: Boolean, turned: Int, halves: Boolean = true): Double {
            val (a, b) = DjBeatPlanning.onDrums(heard(100_000.0, true, 0), heard(30_000.0, bar, turned), 1.0, halves)
            return DjBeatPlanning.skipToBeatMs(a, 104_000.0, b, 30_000.0, 1.0, mostMs = 60_000.0)
        }
        assertEquals(0.0, skip(true, 0), 1e-6)
        assertEquals(1_000.0, skip(true, 2), 1e-6)
        assertEquals(1_500.0, skip(false, 1), 1e-6)
        assertEquals(0.0, skip(true, 2, halves = false), 1e-6)
        assertEquals(1_500.0, skip(false, 1, halves = false), 1e-6)
        // What is known of a song is told from the beat it is asked about.
        val f = song(120.0).copy(takesA = one)
        val at = DjBeatPlanning.pulse(f, 0L, f.takeA.toDouble())!!
        assertEquals(DjRhythm.turned(one, Math.round((at.anchorMs - f.takeA) / at.beatMs).toInt()), at.figure)
    }

    @Test
    fun `rows 2425, 2426 - two merengues are together for long, and no two songs with the drums of both`() {
        val nobody = DjGenreTable.Kind(null, null)
        fun tropical(style: String?) = DjGenreTable.Kind(style, "tropical")
        val heard = song(126.0).copy(latinA = 0.7, latinZ = 0.5)
        val club = song(126.0).copy(latinA = 0.0, latinZ = 0.0)
        val merengue = tropical("merengue")
        for ((a, b) in listOf(merengue to merengue, merengue to nobody, nobody to nobody, tropical(null) to merengue)) {
            assertTrue("$a $b", DjRhythm.oneDrum(heard, a, heard, b) && !DjRhythm.brief(heard, a, heard, b))
        }
        for (other in listOf(tropical("salsa"), tropical("bachata"), DjGenreTable.Kind(null, "urbano"))) {
            assertTrue("$other", !DjRhythm.oneDrum(heard, merengue, heard, other) && DjRhythm.brief(heard, merengue, heard, other))
        }
        assertFalse("nothing was chosen for them", DjRhythm.oneDrum(heard, tropical("bachata"), heard, tropical("bachata")))
        assertFalse(DjRhythm.oneDrum(club, nobody, club, nobody) || DjRhythm.oneDrum(null, nobody, null, nobody))
        assertFalse("known to be", DjRhythm.brief(heard, merengue, club, merengue))
        assertTrue("no speed suits both", DjRhythm.brief(heard, merengue, song(90.0).copy(latinA = 0.7), merengue))
        assertTrue("nobody hears a merengue", DjRhythm.brief(club, merengue, club, nobody))
        for ((f, kind, halves) in listOf(Triple(heard, nobody, true), Triple(null, nobody, true), Triple(club, merengue, true), Triple(club, nobody, false), Triple(heard, DjGenreTable.Kind(null, "urbano"), false))) {
            assertEquals(halves, DjRhythm.byHalves(heard, merengue, f, kind))
        }
        val dj = main("kotlin/com/music/echo/playback/DjMixEngine.kt")
        assertEquals("row 2426: in every mix", 2, Regex("copy\\(apart = true ").findAll(dj).count())
    }

    /** «Dónde va el efecto en la transición»: over the last phrase of the song that goes, and on that one alone. */
    @Test
    fun `row 2423 - each effect has its moment`() {
        for (kind in DjLiveKind.entries) {
            val mix = DjLive(6.0, 6.0, kind = kind)
            val shared = kind == DjLiveKind.OWN || kind == DjLiveKind.SLOW
            for (i in 0..120) { val v = i / 10.0 - 6.0; if (!shared) assertEquals("$kind $v", 0.0, mix.effect(v, leaves = false), 0.0) }
            assertEquals("$kind", 0.0, mix.effect(-4.3, leaves = true), 0.01)
            if (shared) assertTrue("both endings stay", mix.effect(3.0, leaves = false) > 0.5)
        }
        val swirl = DjLive(6.0, 6.0, kind = DjLiveKind.SWIRL)
        assertEquals(0.0, swirl.effect(-2.0, leaves = true), 0.0)
        assertEquals(0.75, swirl.effect(-0.1, leaves = true), 0.01)
        val echo = DjLive(6.0, 6.0, kind = DjLiveKind.ECHO)
        assertEquals("not before its last two beats", 0.0, echo.sent(-0.5), 0.0)
        assertEquals(0.6, echo.sent(0.0), 0.001)
    }

    /** The old song as its filter leaves it in a mix of 5 and 4 bars of 2 s that began 11 s ago, for ten more seconds; noise, as music is. */
    private fun left(kind: DjLiveKind, echoMs: Double): (Double) -> Double {
        val filter = CrossfadeDjFilterAudioProcessor { true }
        filter.configure(AudioProcessor.AudioFormat(48_000, 2, C.ENCODING_PCM_FLOAT))
        filter.flush(AudioProcessor.StreamMetadata.DEFAULT)
        filter.sweep(CrossfadeDjFilterAudioProcessor.FilterType.LOW_PASS, 300f)
        assertTrue(filter.live(DjLive(5.0, 4.0, kind = kind), DjOutStyle.LOW_PASS, leaves = true, startMediaMs = 40_000.0, barMediaMs = 2_000.0, heardMediaMs = 49_000, aheadMs = 0.0, echoMs = echoMs))
        val frames = 48_000 * 10
        val noise = java.util.Random(7)
        val input = ByteBuffer.allocateDirect(frames * 8).order(ByteOrder.nativeOrder())
        repeat(frames) { val x = (0.1 * noise.nextGaussian()).toFloat(); input.putFloat(x); input.putFloat(x) }
        input.flip()
        filter.queueInput(input)
        val out = filter.output
        return { secs -> val at = (secs * 48_000).toInt(); 10 * log10((at until at + 9_600).sumOf { out.getFloat(it * 8).toDouble().pow(2) } / 9_600 + 1e-12) }
    }

    @Test
    fun `rows 2412 and 2414 - the old song fades away in a soft echo that goes with it`() {
        // The change is a second in, and the song is gone 5 s later.
        val echo = left(DjLiveKind.ECHO, 375.0)
        val none = left(DjLiveKind.ECHO, 0.0)
        assertTrue("${none(5.0)} ${echo(5.0)}", echo(5.0) > none(5.0) + 3.0)
        // Left by itself it was too much: never near what the song was, and hardly there when it is gone.
        for (at in listOf(3.0, 4.0, 5.0, 6.2)) assertTrue("$at ${none(0.5)} ${echo(at)}", echo(at) < none(0.5) - 3.0)
        assertTrue("${echo(5.0)} ${echo(7.5)}", echo(7.5) < echo(5.0) - 15.0)
        // Its player stays up while its filter lets the song go, and takes the echo down right after.
        val mix = DjLive(5.0, 4.0, kind = DjLiveKind.ECHO)
        assertEquals(1f, mix.echoGain((5f + 0.4f * 4f) / 9f), 0.001f)
        assertEquals(0f, mix.echoGain((5f + 0.8f * 4f) / 9f), 0.001f)
        // Three quarters of a beat of the old song, or of the mix when it is not known.
        assertEquals(375.0, DjProPlanning.echoMs(2_000.0, 500.0), 1e-9)
        assertEquals(450.0, DjProPlanning.echoMs(2_000.0, 600.0), 1e-9)
        assertEquals("a fast one is counted at half", 600.0, DjProPlanning.echoMs(2_000.0, 400.0), 1e-9)
        assertEquals(375.0, DjProPlanning.echoMs(2_000.0, 0.0), 1e-9)
    }

    /** Each as the «Transición DJ» plays it, on the old song alone. */
    @Test
    fun `row 2418 - the whole effects of the DJ transition`() {
        for (style in DjGenreTable.CHOSEN_PRO) {
            fun at(hz: Double, v: Double, leaves: Boolean = true, side: Double = 1.0) = through(hz, v, leaves, style, side = side, kind = DjLiveKind.CLASSIC)
            assertEquals("$style: as it is at first", 0.0, at(400.0, -2.2), 1.0)
            assertEquals("$style: the new one is heard as it is", 0.0, at(7_000.0, -0.3, leaves = false), 0.3)
            when (style) {
                DjOutStyle.CURTAIN -> assertTrue("its middle goes and its sides stay", at(1_000.0, 0.8, side = -1.0) > at(1_000.0, 0.8) + 3.0)
                else -> assertTrue("$style ${at(400.0, 0.3)} ${at(7_000.0, 0.3)}", at(400.0, 0.3) > at(7_000.0, 0.3) + 6.0)
            }
        }
        assertEquals(DjLiveKind.CLASSIC, DjLive(6.0, 6.0, kind = DjLiveKind.CLASSIC).withRoom(24_000.0).kind)
        assertEquals("a jump near the end", DjLiveKind.OWN, DjLive(2.0, 1.0, kind = DjLiveKind.CLASSIC).withRoom(6_000.0).kind)
        val dj = main("kotlin/com/music/echo/playback/DjMixEngine.kt")
        assertEquals("both mixes go by turns", 2, Regex("pro = crossfadeDjProHint, // row 2418").findAll(dj).count())
        assertEquals(2, Regex("echoes = echoes\\)\\.withRoom\\(").findAll(dj).count())
        val air = DjLive(3.0, 3.5, kind = DjLiveKind.AIR, echoes = true)
        assertTrue("a short mix always has the echo", air.rings && !air.copy(echoes = false).rings)
    }

    @Test
    fun `row 2413 - two rhythms that do not go together are mixed only for a moment`() {
        fun kind(style: String?, family: String?) = DjGenreTable.Kind(style, family)
        val none = kind(null, null)
        val salsa = kind("salsa", "tropical")
        val bachata = kind("bachata", "tropical")
        val reggaeton = kind("reggaeton", "urbano")
        for ((a, b) in listOf(salsa to salsa, none to salsa, bachata to salsa, bachata to reggaeton, kind("merengue", "tropical") to none)) assertTrue("$a $b", a.brief(b) && b.brief(a))
        for ((a, b) in listOf(bachata to bachata, reggaeton to kind("trap", "urbano"), none to reggaeton, none to none)) assertTrue("$a $b", !a.brief(b) && !b.brief(a))
        val far = DjProPlanning.plan("a", "b", 10_000.0, 200_000.0, 180_000.0, song(120.0), song(90.0), true, brief = true)!!
        assertEquals(DjLive(3.0, 3.5, apart = true), far.live)
        assertEquals(DjLive(3.0, 3.5), DjProPlanning.plan("a", "b", 10_000.0, 200_000.0, 180_000.0, song(120.0), song(125.0), true, brief = true)!!.live)
        val blank = DjTrackFactsStore.Facts()
        assertEquals(13_000.0, DjProPlanning.plan("a", "b", 0.0, 200_000.0, 0.0, blank, blank, true, brief = true)!!.fadeMs, 1e-6)
    }

    /** «Quisiera que fueran un poco más notables»: a phone's speaker has next to no sides, and the curtain was nothing but that. */
    @Test
    fun `row 2407 - each effect is heard where there are no sides`() {
        for (leaves in listOf(true, false)) for (style in listOf(DjOutStyle.LOW_PASS, DjOutStyle.CURTAIN, DjOutStyle.WAVE)) {
            val darker = through(400.0, -0.3, leaves, style) - through(7_000.0, -0.3, leaves, style)
            assertTrue("$style $darker", darker > 1.5)
        }
        // And the old one goes further in as it is lost.
        for (style in listOf(DjOutStyle.LOW_PASS, DjOutStyle.CURTAIN, DjOutStyle.WAVE)) {
            val darker = through(400.0, 1.4, true, style) - through(7_000.0, 1.4, true, style)
            assertTrue("$style $darker", darker > 3.5)
        }
    }

    @Test
    fun `row 2394 - DJ Pro goes through all of its effects, one after the other`() {
        val turns = (0 until DjLiveKind.TURNS).map(DjLiveKind::ofTurn)
        for (kind in DjLiveKind.entries - DjLiveKind.CLASSIC) assertEquals("$kind", 2, turns.count { it.first == kind })
        // Row 2418: «todos los mismos efectos que tiene el DJ normal … más los que ya tenemos».
        for (style in DjGenreTable.CHOSEN_PRO) assertEquals("$style", 2, turns.count { it == DjLiveKind.CLASSIC to style })
        // «Que no se sienta repetitivo»: nor are two short mixes in a row, nor the last and the first. Air and swirl are not by the style.
        fun heard(kind: DjLiveKind, style: DjOutStyle) = if (kind == DjLiveKind.AIR || kind == DjLiveKind.SWIRL) kind else style
        for (n in turns.indices) {
            val (a, b) = turns[n] to turns[(n + 1) % turns.size]
            assertTrue("$a $b", a.first != b.first && heard(a.first, a.second) != heard(b.first, b.second))
            assertTrue("$a $b", heard(a.first.inBrief, a.second) != heard(b.first.inBrief, b.second))
        }
        for (leaves in listOf(true, false)) {
            val light = through(3_000.0, -0.3, leaves, kind = DjLiveKind.AIR) - through(400.0, -0.3, leaves, kind = DjLiveKind.AIR)
            assertTrue("only the old one without its body: $light", if (leaves) light > 3.0 else light < 3.0)
            // The hole goes by 400 Hz and away from it.
            val round = (0..8).map { through(400.0, -1.6 + it * 0.2, leaves, kind = DjLiveKind.SWIRL) }
            if (leaves) assertTrue("$round", round.max() - round.min() > 3.0)
        }
        for (kind in DjLiveKind.entries) for (hz in listOf(60.0, 1_300.0, 9_000.0)) {
            assertEquals("$kind $hz", 0.0, through(hz, 3.47, false, DjOutStyle.LOW_PASS, kind = kind), 0.3)
        }
        // The new song lets go of it little by little, and always before the mix is over.
        assertTrue(DjLive(6.0, 6.0, kind = DjLiveKind.SLOW).effect(4.2, false) > DjLive(6.0, 6.0).effect(4.2, false) + 0.2)
        for (after in listOf(0.3, 0.6, 0.75, 1.0, 1.5, 3.5)) for (more in listOf(0.0, 0.5)) assertEquals(0.0, DjLive(3.0, after, kind = DjLiveKind.SLOW).effect(after + more, false), 0.01)
        // It goes on where it was after a restart.
        val chosen = setOf(DjOutStyle.LOW_PASS, DjOutStyle.SPACE, DjOutStyle.CURTAIN, DjOutStyle.WAVE)
        fun DjStylePicker.pick() = next(chosen, hardEnding = false, manual = false, nowMs = 0L, loopRollPossible = false, pro = true).let { turn }
        val before = DjStylePicker()
        assertEquals(listOf(0, 1), List(2) { before.pick() })
        val later = DjStylePicker()
        later.restore(before.encode())
        assertEquals(listOf(2, 3, 4, 5), List(4) { later.pick() })
        // Soft music keeps more of itself.
        assertTrue(DjLive(5.0, 3.5, kind = DjLiveKind.AIR, gentle = true).levelDb(DjOutStyle.LOW_PASS, -2.5, true) < DjLive(5.0, 3.5, kind = DjLiveKind.AIR).levelDb(DjOutStyle.LOW_PASS, -2.5, true))
    }

    @Test
    fun `row 2391 - the filter follows the clock of the song`() {
        // The stream starts at second 48: a bar before the change. The bass comes back a bar later.
        val filter = CrossfadeDjFilterAudioProcessor { true }
        filter.configure(AudioProcessor.AudioFormat(48_000, 1, C.ENCODING_PCM_16BIT))
        val timeline = SinglePeriodTimeline(200_000_000L, true, false, false, null, MediaItem.EMPTY)
        filter.flush(AudioProcessor.StreamMetadata.DEFAULT.buildUpon().setTimeline(timeline).setPositionOffsetUs(48_000_000L).build())
        filter.sweep(CrossfadeDjFilterAudioProcessor.FilterType.HIGH_PASS, 400f)
        filter.live(DjLive(5.0, 3.5), DjOutStyle.LOW_PASS, leaves = false, startMediaMs = 40_000.0, barMediaMs = 2_000.0, heardMediaMs = 47_600, aheadMs = 500.0)
        val input = ByteBuffer.allocateDirect(4 * 48_000 * 2).order(ByteOrder.nativeOrder())
        repeat(4 * 48_000) { i -> input.putShort((3_000 * sin(2 * PI * 60 * i / 48_000)).toInt().toShort()) }
        input.flip()
        filter.queueInput(input)
        val out = filter.output
        fun level(fromMs: Int) = (fromMs * 48 until (fromMs + 100) * 48).maxOf { out.getShort(it * 2).toInt() }
        assertTrue("${level(1_400)}", level(1_400) < 600)
        assertTrue("${level(2_150)}", level(2_150) > 2_500)
    }

    // ------------------------------------------------------------------ what is kept and fetched

    @Test
    fun `the measures survive the file and older files read as not measured`() {
        val f = song(123.4567).copy(keptA = 1)
        assertEquals(f, DjTrackFactsStore.decode(DjTrackFactsStore.encode(mapOf("x" to f)))["x"])
        val old = DjTrackFactsStore.decode("x\tdur=200000\tlead=0\tbpmA=120.0000\ttakeA=5\ttakeBpmA=90\tsolidZ=7\texitZ=9\texitBpmZ=90\tbv=3")["x"]!!
        assertEquals(-1L, old.takeA)
        assertEquals(-1L, old.solidZ)
        assertEquals("row 2391: counted in an older way, measured again", 0.0, old.exitBpmZ, 0.0)
    }

    @Test
    fun `the next song's head reaches what is measured, only with DJ Pro`() {
        val stream = HeadPrefetchPlanning.Stream("r1.googlevideo.com", "251", 4_000_000L, true, seconds = 200.0)
        fun bytes(pro: Boolean, s: HeadPrefetchPlanning.Stream = stream) =
            HeadPrefetchPlanning.targets(listOf("a", "b"), isLocalMediaId = { false }, pro = pro) { s }.map { it.bytes }
        assertEquals(listOf(HeadPrefetchPlanning.NEXT_HEAD_BYTES, HeadPrefetchPlanning.NEXT_HEAD_BYTES / 2), bytes(false))
        assertEquals(listOf(1_920_000L, HeadPrefetchPlanning.NEXT_HEAD_BYTES / 2), bytes(true))
        assertEquals("a short song is not mixed that way", HeadPrefetchPlanning.NEXT_HEAD_BYTES, bytes(true, stream.copy(seconds = 100.0)).first())
        assertEquals("«En caché» tells it from a song", HeadPrefetchPlanning.PRO_HEAD_BYTES, HeadPrefetchPlanning.mostOf(HeadPrefetchPlanning.markerFor(1_920_000L)))
        assertEquals(HeadPrefetchPlanning.NEXT_HEAD_BYTES, HeadPrefetchPlanning.mostOf(HeadPrefetchPlanning.markerFor(HeadPrefetchPlanning.NEXT_HEAD_BYTES)))
    }

    // ------------------------------------------------------------------ wiring (guardian)

    private val root = generateSequence(File("").absoluteFile) { it.parentFile }.first { File(it, "settings.gradle.kts").isFile }
    private fun main(path: String) = File(root, "app/src/main/$path").readText().replace("\r\n", "\n")

    @Test
    fun `row 2399 - it is only in the betas, and who had it on hears the DJ transition meanwhile`() {
        assertTrue(iad1tya.echo.music.constants.djProOfferedIn("2.0.81-beta12"))
        assertTrue(!iad1tya.echo.music.constants.djProOfferedIn("2.0.81"))
        val service = main("kotlin/com/music/echo/playback/MusicService.kt")
        assertTrue(service.contains("(it[iad1tya.echo.music.constants.CrossfadeDjProKey] ?: false) && iad1tya.echo.music.constants.DJ_PRO_OFFERED }"))
        assertTrue(service.contains("(it[iad1tya.echo.music.constants.CrossfadeDjTransitionKey] ?: false) || (it[iad1tya.echo.music.constants.CrossfadeDjProKey] ?: false) }"))
        // Nowhere to be seen: Ajustes, its search, the speaker, the DJ window of the TV and its button.
        val settings = main("kotlin/com/music/echo/ui/screens/settings/PlayerSettings.kt")
        val speaker = main("kotlin/com/music/echo/ui/newui/AuraPlayerMenu.kt")
        val tv = main("kotlin/com/music/echo/ui/tv/TvDjMenu.kt")
        assertTrue(settings.contains("if (iad1tya.echo.music.constants.DJ_PRO_OFFERED) add(Material3SettingsItem("))
        assertTrue(settings.contains("(crossfadeDjSaved || crossfadeDjProSaved) && !crossfadeDjPro"))
        assertTrue(speaker.contains("if (iad1tya.echo.music.constants.DJ_PRO_OFFERED) row("))
        assertTrue(speaker.contains("(djSaved || djProSaved) && !djPro"))
        assertTrue(tv.contains("if (DJ_PRO_OFFERED) TvDjRow(stringResource(R.string.crossfade_dj_pro)") && tv.contains("(djSaved || djProSaved) && !djPro"))
        assertTrue(main("kotlin/com/music/echo/ui/tv/TvNowPlaying.kt").contains("TvDjButton(transition = djTransition || djProSaved,"))
        assertTrue(main("kotlin/com/music/echo/ui/screens/settings/SearchableSettings.kt").contains("DJ_PRO_OFFERED || it.first !in djPro"))
        assertTrue(main("kotlin/com/music/echo/ui/newui/AuraPlayer.kt").contains("DJ_PRO_OFFERED) R.string.crossfade_dj_speaker_hint else R.string.crossfade_dj_speaker_hint_one"))
    }

    @Test
    fun `it is off by default, never at once with the DJ transition, and acts on a change by hand`() {
        val service = main("kotlin/com/music/echo/playback/MusicService.kt")
        val pro = main("kotlin/com/music/echo/playback/DjProEngine.kt")
        val dj = main("kotlin/com/music/echo/playback/DjMixEngine.kt")
        val engine = main("kotlin/com/music/echo/playback/CrossfadeEngine.kt")
        assertTrue(service.contains("it[iad1tya.echo.music.constants.CrossfadeDjProKey] ?: false"))
        assertTrue(service.contains("@Volatile internal var crossfadeDjProHint: Boolean = false"))
        assertTrue(pro.contains("fun MusicService.djMixProOn(): Boolean = crossfadeDjProHint && djMixActive()"))
        for (gate in listOf("!djMixProOn()", "inListenRoom", "_videoMode.value", "p.playbackParameters != PlaybackParameters.DEFAULT")) {
            assertTrue(gate, pro.substringAfter("fun MusicService.djMixProNow()").substringBefore("\n}\n").contains(gate))
        }
        // Row 2371: a change by hand too, but the song gone back to starts at its beginning.
        assertTrue(dj.substringAfter("fun MusicService.djMixManualFadePlan(").substringBefore("\n}\n").contains("djMix.manualPro == inId"))
        // Row 2412: its player fades the echo only when the filter fades the song, and never in a hurry. Row 2413: what each song is.
        assertTrue(engine.contains("if (live == null || !djEchoes || outHeld) songOut"))
        assertTrue(engine.contains("outgoingCurveGain = songOut,"))
        assertEquals(1, Regex("val \\(kind, echoes\\) = djMixKind\\(outId, inId\\)").findAll(dj).count())
        assertEquals("row 2416: by hand, as long as it was given", 1, Regex("val \\(kind, echoes\\) = djMixKind\\(outId, inId, manual = true\\)").findAll(dj).count())
        assertTrue(pro.contains("brief = djMixBrief(outId, next.mediaId)") && pro.contains("djMix.manualMs = if (djMixBrief(fromId, item.mediaId))"))
        val manual = main("kotlin/com/music/echo/playback/ManualCrossfadeEngine.kt")
        assertTrue(manual.contains("djMixProEnter(incoming, fromId, wentBack = incoming.currentMediaItemIndex == back)"))
        assertTrue(pro.contains("|| wentBack || item.mediaId == fromId || !djMixProSong(item)) return"))
        // What was heard of it, not where it is: «Anterior» goes back and a quick skip counts (rows 988, 1505, 720, 1675).
        assertTrue(pro.contains("djMix.cameIn = item.mediaId to at") && pro.contains("djMix.cameIn = plan.inId to"))
        assertTrue(service.contains("reason == Player.MEDIA_ITEM_TRANSITION_REASON_REPEAT) djMix.cameIn = null"))
        val change = main("kotlin/com/music/echo/playback/ManualDjTransitionEngine.kt")
        assertEquals(2, Regex("djMixHeardMs\\(\\) <= player.maxSeekToPreviousPosition \\}").findAll(change).count())
        // A long session is heard whole, and a fade-out nobody measured still starts the mix early.
        assertTrue(pro.contains("> DjProPlanning.MAX_SONG_MS / 1_000L) return false"))
        assertTrue(engine.contains("djMixProOf(proId) != null && (djMix.facts[proId]?.solidZ ?: -1L) >= 0L) return"))
        // Planned before its length is read, and again once nothing is prepared any more.
        val schedule = engine.substringAfter("internal fun MusicService.scheduleCrossfade() {").substringBefore("\n}\n")
        assertEquals(2, Regex("djMixPlanPro\\(\\)").findAll(schedule).count())
        assertTrue(schedule.indexOf("djMixPlanPro()") < schedule.indexOf("crossfadeDuration"))
        // The speed, a room or a song on repeat changed since: the usual mix, in its time. And the old song waits whole.
        val start = engine.substringAfter("internal fun MusicService.startCrossfade() {").substringBefore("\n}\n")
        assertTrue(start.indexOf("djMixProStale(") in 0 until start.indexOf("prepareSecondaryPlayer("))
        val early = engine.substringAfter("internal fun MusicService.startEarlyOutgoingFade(").substringBefore("\n}\n")
        assertTrue(early.indexOf("pos < holdUntilMs") in 0 until early.indexOf("earlyOutProgress +="))
        assertTrue(service.contains("playbackParameters != PlaybackParameters.DEFAULT && djMixProOf(player.currentMediaItem?.mediaId) != null) scheduleCrossfade()"))
        // An incoming player far into its song is only for the mix it was prepared for.
        assertTrue(dj.contains("(djMix.preparedPro != null && djMix.preparedPro !== djMix.pro)"))
        val settings = main("kotlin/com/music/echo/ui/screens/settings/PlayerSettings.kt")
        assertTrue(settings.contains("iad1tya.echo.music.constants.CrossfadeDjProKey,\n        defaultValue = false"))
        // Row 2371: one on, the other off, wherever they are switched; and it mixes whatever «Transición suave» says.
        val speaker = main("kotlin/com/music/echo/ui/newui/AuraPlayerMenu.kt")
        assertTrue(speaker.contains("{ on -> saveDj(on); saveDjPro(false) }") && speaker.contains("{ on -> saveDjPro(on); saveDj(false) }"))
        assertTrue(settings.contains("{ on -> saveCrossfadeDj(on); saveCrossfadeDjPro(false) }"))
        assertTrue(settings.contains("{ on -> saveCrossfadeDjPro(on); saveCrossfadeDj(false) }"))
        assertTrue(service.contains("((prefs[CrossfadeEnabledKey] ?: false) || (prefs[iad1tya.echo.music.constants.CrossfadeDjProKey] ?: false)) &&"))
    }
}
