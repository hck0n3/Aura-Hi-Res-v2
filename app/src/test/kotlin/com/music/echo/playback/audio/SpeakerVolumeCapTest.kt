package iad1tya.echo.music.playback.audio

import android.media.AudioDeviceInfo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.log10

/**
 * Row 1229 — the maths of the phone-speaker cap: which index is «80 %», how many dB come off above it (exactly the
 * platform's own dB between the two indices, never a guess), and that at or below it nothing changes.
 */
class SpeakerVolumeCapTest {

    @Test
    fun `the 80 percent index is the highest whose position is at most 80 percent`() {
        assertEquals(80, SpeakerVolumeCap.CAP_PERCENT)
        assertEquals(12, SpeakerVolumeCap.capIndex(0, 15)) // 12/15 = 80 % exactly
        assertEquals(12, SpeakerVolumeCap.capIndex(0, 16)) // 12/16 = 75 %; 13/16 = 81.25 % is over
        assertEquals(20, SpeakerVolumeCap.capIndex(0, 25))
        assertEquals(24, SpeakerVolumeCap.capIndex(0, 30))
        assertEquals(120, SpeakerVolumeCap.capIndex(0, 150))
        assertEquals(13, SpeakerVolumeCap.capIndex(1, 16)) // 1 + floor(15 · 0.8) = 13
        // Brute force over every range: the rule, stated as a position.
        for (min in 0..3) for (max in min + 1..200) {
            val cap = SpeakerVolumeCap.capIndex(min, max)
            assertTrue("$min..$max → $cap", (cap - min) * 100 <= 80 * (max - min))
            assertTrue("$min..$max → $cap is not the highest", (cap + 1 - min) * 100 > 80 * (max - min))
        }
        // An empty or inverted range cuts nothing (no index is above the max).
        assertEquals(0, SpeakerVolumeCap.capIndex(0, 0))
        assertEquals(3, SpeakerVolumeCap.capIndex(5, 3))
    }

    @Test
    fun `above the 80 percent index the cut is the platform's own dB difference`() {
        // e.g. a speaker curve that reads -5.5 dB at index 12 and 0 dB at 15.
        assertEquals(5.5, SpeakerVolumeCap.attenuationDb(15, 12, 0.0, -5.5), 1e-12)
        assertEquals(2.0, SpeakerVolumeCap.attenuationDb(13, 12, -3.5, -5.5), 1e-12)
        // So the level the system applies plus the cut is the 80 % level, at every index above it.
        val curve = doubleArrayOf(-60.0, -40.0, -30.0, -24.0, -19.0, -15.0, -12.0, -10.0, -8.0, -6.5, -5.5, -4.0, -3.0, -2.0, -1.0, 0.0)
        val cap = SpeakerVolumeCap.capIndex(0, 15)
        for (i in cap + 1..15) {
            assertEquals(curve[cap], curve[i] - SpeakerVolumeCap.attenuationDb(i, cap, curve[i], curve[cap]), 1e-12)
        }
    }

    @Test
    fun `at or below the 80 percent index nothing changes`() {
        assertEquals(0.0, SpeakerVolumeCap.attenuationDb(12, 12, -5.5, -5.5), 0.0)
        assertEquals(0.0, SpeakerVolumeCap.attenuationDb(3, 12, -30.0, -5.5), 0.0)
        assertEquals(1f, SpeakerVolumeCap.gainFor(0.0), 0f)
    }

    @Test
    fun `no figure, no cut - never a guessed value`() {
        assertEquals(0.0, SpeakerVolumeCap.attenuationDb(15, 12, null, -5.5), 0.0)
        assertEquals(0.0, SpeakerVolumeCap.attenuationDb(15, 12, 0.0, null), 0.0)
        // A muted 80 % index reads -infinity: no cut rather than silence.
        assertEquals(0.0, SpeakerVolumeCap.attenuationDb(1, 0, -50.0, Double.NEGATIVE_INFINITY), 0.0)
        assertEquals(0.0, SpeakerVolumeCap.attenuationDb(15, 12, Double.NaN, -5.5), 0.0)
        // A flat (fixed-volume) curve, or one that does not rise: nothing to take off, never a boost.
        assertEquals(0.0, SpeakerVolumeCap.attenuationDb(15, 12, 0.0, 0.0), 0.0)
        assertEquals(0.0, SpeakerVolumeCap.attenuationDb(15, 12, -6.0, -5.5), 0.0)
    }

    @Test
    fun `the gain is the cut in linear terms and never above 1`() {
        assertEquals(-5.5, 20 * log10(SpeakerVolumeCap.gainFor(5.5).toDouble()), 1e-5)
        assertEquals(0.5011872f, SpeakerVolumeCap.gainFor(6.0), 1e-6f)
        assertEquals(1f, SpeakerVolumeCap.gainFor(-3.0), 0f)
        assertEquals(1f, SpeakerVolumeCap.gainFor(Double.NaN), 0f)
        assertEquals(1f, SpeakerVolumeCap.gainFor(Double.POSITIVE_INFINITY), 0f)
        for (db in 0..120) {
            val g = SpeakerVolumeCap.gainFor(db.toDouble())
            assertTrue("$db dB → $g", g in 0f..1f)
        }
        assertEquals(1f, SpeakerVolumeCap.sanitize(Float.NaN), 0f)
        assertEquals(1f, SpeakerVolumeCap.sanitize(1.7f), 0f)
        assertEquals(0f, SpeakerVolumeCap.sanitize(-0.2f), 0f)
        assertEquals(0.5f, SpeakerVolumeCap.sanitize(0.5f), 0f)
        assertEquals(5.5, SpeakerVolumeCap.roundedDb(5.4987), 0.0)
    }

    @Test
    fun `only the phone's own speaker counts as a speaker route`() {
        assertTrue(SpeakerVolumeCap.isPhoneSpeaker(AudioDeviceInfo.TYPE_BUILTIN_SPEAKER))
        assertTrue(SpeakerVolumeCap.isPhoneSpeaker(AudioDeviceInfo.TYPE_BUILTIN_SPEAKER_SAFE))
        for (type in listOf(
            AudioDeviceInfo.TYPE_BLUETOOTH_A2DP, AudioDeviceInfo.TYPE_BLUETOOTH_SCO, AudioDeviceInfo.TYPE_BLE_SPEAKER,
            AudioDeviceInfo.TYPE_WIRED_HEADPHONES, AudioDeviceInfo.TYPE_USB_DEVICE, AudioDeviceInfo.TYPE_HDMI,
            AudioDeviceInfo.TYPE_BUILTIN_EARPIECE, AudioDeviceInfo.TYPE_HEARING_AID,
        )) {
            assertFalse("$type", SpeakerVolumeCap.isPhoneSpeaker(type))
        }
    }

    @Test
    fun `the system's index is measured only when the system route is the speaker too, else the loudest one`() {
        // Review 2: STREAM_MUSIC's index belongs to the system route's device; with Aura forced onto the speaker while
        // Bluetooth holds the system route, the speaker is taken at its max index, so it can never pass 80 %.
        assertEquals(9, SpeakerVolumeCap.speakerIndex(systemIndex = 9, maxIndex = 15, systemRouteIsSpeaker = true))
        assertEquals(15, SpeakerVolumeCap.speakerIndex(systemIndex = 9, maxIndex = 15, systemRouteIsSpeaker = false))
        assertEquals(15, SpeakerVolumeCap.speakerIndex(systemIndex = 0, maxIndex = 15, systemRouteIsSpeaker = false))
        // At that worst-case index the cut is the full dB(max) - dB(idx80) of the speaker's own curve.
        val cap = SpeakerVolumeCap.capIndex(0, 15)
        val index = SpeakerVolumeCap.speakerIndex(systemIndex = 3, maxIndex = 15, systemRouteIsSpeaker = false)
        assertEquals(6.0, SpeakerVolumeCap.attenuationDb(index, cap, 0.0, -6.0), 1e-9)
    }

    @Test
    fun `the players outside the sink read a sane gain`() {
        SpeakerVolumeCap.publishGain(0.5f)
        assertEquals(0.5f, SpeakerVolumeCap.gain.value, 0f)
        SpeakerVolumeCap.publishGain(Float.NaN)
        assertEquals(1f, SpeakerVolumeCap.gain.value, 0f)
        SpeakerVolumeCap.publishGain(2f)
        assertEquals(1f, SpeakerVolumeCap.gain.value, 0f)
        SpeakerVolumeCap.publishGain(1f)
    }

    @Test
    fun `the sink volume is the player's volume times the cap, every writer included`() {
        val v = SpeakerVolumeCap.SinkVolume()
        assertEquals(1f, v.onRequested(1f), 0f)
        // Not cutting: the player's own volume passes exactly (fades, mute, slider unchanged).
        assertNull(v.onTick(1f, 1_000))
        assertEquals(0.37f, v.onRequested(0.37f), 0f)
        assertEquals(0f, v.onRequested(0f), 0f)
        // The track about to play: straight to the cap.
        v.onRequested(0.8f)
        assertEquals(0.4f, v.onStart(0.5f)!!, 1e-6f)
        assertNull("unchanged cap: nothing to re-apply", v.onStart(0.5f))
        // A crossfade step or a fade writes player.volume: the cap rides on it.
        assertEquals(0.15f, v.onRequested(0.3f), 1e-6f)
        assertNull(v.onTick(0.5f, 2_000))
        // NaN or above 1 never makes it louder than the player asked for.
        val w = SpeakerVolumeCap.SinkVolume()
        w.onRequested(0.6f)
        assertNull(w.onStart(Float.NaN))
        assertNull(w.onStart(2f))
    }

    @Test
    fun `while playing the cap moves at most full scale per ramp time, then holds`() {
        val v = SpeakerVolumeCap.SinkVolume()
        v.onRequested(1f)
        assertNull(v.onTick(1f, 0)) // first call: clock starts, nothing to change
        // A volume step above 80 %: the cap goes from 1 to 0.71 (3 dB) on 10 ms ticks.
        var now = 0L
        var last = 1f
        val seen = ArrayList<Float>()
        repeat(20) {
            now += 10
            v.onTick(0.71f, now)?.let { seen += it }
        }
        for (x in seen) {
            assertTrue("never a jump: $last → $x", last - x <= 10f / SpeakerVolumeCap.RAMP_MS + 1e-6f)
            last = x
        }
        assertEquals(0.71f, seen.last(), 1e-6f)
        // 0.29 of full scale at 0.2 per 10 ms: there in two ticks, ~15 ms of ramp.
        assertEquals(2, seen.size)
        // Back up the same way, never above the player's own volume.
        seen.clear()
        repeat(20) {
            now += 10
            v.onTick(1f, now)?.let { seen += it }
        }
        assertTrue(seen.all { it <= 1f })
        assertEquals(1f, seen.last(), 0f)
        // Many calls in the same millisecond (the renderer re-offering a buffer) do not speed the ramp up.
        val f = SpeakerVolumeCap.SinkVolume()
        f.onTick(1f, 0)
        assertEquals(0.8f, f.onTick(0.25f, 10)!!, 1e-6f)
        repeat(100) { assertNull(f.onTick(0.25f, 10)) }
        // A long gap (paused, no calls) is at most one ramp's worth.
        assertEquals(0.25f, f.onTick(0.25f, 60_000)!!, 1e-6f)
    }
}
