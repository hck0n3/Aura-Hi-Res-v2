package iad1tya.echo.music.playback

import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import iad1tya.echo.music.playback.audio.CrossfadeDjFilterAudioProcessor
import iad1tya.echo.music.playback.audio.DjBeatAnalysis
import iad1tya.echo.music.playback.audio.DjHandover
import iad1tya.echo.music.playback.audio.DjMixCurves
import iad1tya.echo.music.playback.audio.DjMixShape
import iad1tya.echo.music.playback.audio.DjOutStyle
import iad1tya.echo.music.playback.audio.DjOutStyles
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
import kotlin.math.log10
import kotlin.math.pow
import kotlin.math.sin

/** Row 2370 («DJ Pro»): the same songs and the same results as in Aura for PC (`crates/player/src/dj`), and how it is wired. */
class DjProTest {

    // ------------------------------------------------------------------ where a song changes

    /** Beats of 0.5 s from 0.2 s on, [db] loud. */
    private fun bands(db: (Double) -> Float): DjSections.Bands {
        val one = FloatArray(9_000) { hop ->
            val t = hop / 100.0
            db(t) - ((t - 0.2).mod(0.5) * 40.0).toFloat()
        }
        return DjSections.Bands(one, one, one, 10.0)
    }

    private fun beat(bar: Boolean) = DjBeatAnalysis.Beat(120.0, 200.0, bar, 5.0)

    @Test
    fun `a song takes off where its strong part begins`() {
        val song = bands { t -> if (t in 17.2..41.199 || t < 9.2) -24f else -12f }
        val onBeat = DjSections.takeoff(song, beat(false))!!
        assertEquals(41_200.0, onBeat.ms, 1.0)
        assertEquals(120.0, onBeat.bpm, 0.0)
        val free = DjSections.takeoff(song, null)!!
        assertEquals(41_200.0, free.ms, 600.0)
        assertEquals(0.0, free.bpm, 0.0)
    }

    @Test
    fun `a song leaves when a phrase ends`() {
        val song = bands { t -> if (t >= 80.2) -40f else if (((t - 0.2) / 16.0).toInt() % 2 == 1) -10f else -15f }
        val exit = DjSections.exit(song, beat(true))!!
        assertEquals(80_200.0, exit.solidMs, 1.0)
        assertEquals(120.0, exit.bpm, 0.0)
        assertTrue("${exit.phraseMs}", (exit.phraseMs - 80_200.0).mod(8_000.0) < 1.0)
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
        club: Boolean = false,
        matchable: Boolean = true,
    ) = DjProPlanning.plan("a", "b", nowMs, 200_000.0, nextMs, out, inc, club, matchable)

    @Test
    fun `the old song leaves at the end of a phrase and the new one takes off there`() {
        val p = plan()!!
        assertEquals(171_000.0, p.startMs, 1e-6)
        assertEquals(24_000.0, p.fadeMs, 1e-6)
        assertEquals(50_000.0, p.inStartMs + 16_000.0 * p.ratio!!, 1e-6)
        assertEquals(p.startMs + 16_000.0, p.leaveMs, 1e-6)
        assertEquals(16f / 24f, p.handover.at, 1e-6f)
        val club = plan(club = true)!!
        assertEquals(159_000.0, club.startMs, 1e-6)
        assertEquals(32_000.0, club.fadeMs, 1e-6)
        assertTrue(club.handover.blend)
    }

    @Test
    fun `row 2371 - without its measures the new song comes in at its second 30`() {
        val none = DjTrackFactsStore.Facts()
        val p = plan(out = none, inc = none, nextMs = 0.0)!!
        assertEquals(187_750.0, p.startMs, 1e-6)
        assertEquals(12_000.0, p.fadeMs, 1e-6)
        assertEquals(30_000.0, p.inStartMs, 1e-6)
        assertNull(p.ratio)
        assertNotNull("nothing strong in it", plan(inc = song(125.0).copy(takeA = -2L)))
        // With only the beat of both ends known, they meet on a bar.
        val out = DjTrackFactsStore.Facts(durationMs = 200_000L, bpmZ = 120.0, beatZ = 500L, barZ = 1)
        val met = plan(out = out, inc = DjTrackFactsStore.Facts(bpmA = 125.0, beatA = 100L, barA = 1))!!
        assertEquals(175_500.0, met.startMs, 1e-6)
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
    fun `row 2371 - a song asked for by hand comes in under way`() {
        assertEquals(30_000.0, DjProPlanning.manualEnterMs(null, 200_000.0, 10_000.0)!!, 1e-6)
        assertEquals("its strong part lands where the songs change hands", 46_000.0, DjProPlanning.manualEnterMs(song(120.0), 200_000.0, 10_000.0)!!, 1e-3)
        assertEquals(20_000.0, DjProPlanning.manualEnterMs(song(120.0), 80_000.0, 10_000.0)!!, 1e-6)
        assertNull(DjProPlanning.manualEnterMs(null, 0.0, 10_000.0))
        assertNull(DjProPlanning.manualEnterMs(song(120.0), 55_000.0, 10_000.0))
    }

    @Test
    fun `beats that cannot meet are together for less, and nothing is stretched`() {
        for (p in listOf(plan(inc = song(90.0))!!, plan(matchable = false)!!)) {
            assertNull(p.ratio)
            assertEquals(12_000.0, p.fadeMs, 1e-6)
            assertEquals(42_000.0, p.inStartMs, 1e-6)
        }
    }

    @Test
    fun `the tempo goes back over half a minute`() {
        assertEquals(30_000L, DjProPlanning.easeStepMs(1.01))
        assertEquals(7_500L, DjProPlanning.easeStepMs(0.93))
    }

    // ------------------------------------------------------------------ the volumes

    private val handover = DjHandover(at = 2f / 3f, bar = 1f / 12f, blend = false)

    @Test
    fun `the new song comes in by parts and is whole as the other one leaves`() {
        for (style in listOf(DjOutStyle.LOW_PASS, DjOutStyle.SPACE, DjOutStyle.CURTAIN, DjOutStyle.WAVE)) {
            val s = DjFadePlan(style = style, pro = handover).shape(24_000L, 24_000L, 0L)!!
            assertEquals("its highs first", DjMixShape.PRO_ONLY_HIGHS_DB, s.voiceDb(0.05f), 0.01f)
            assertEquals("then its middle", -3.5f, s.voiceDb(0.8f * handover.at), 0.6f)
            // Row 2390 (owner 2026-12-31: «no se nota que entra con la transición, se nota después»): it is there from a third of the mix on.
            for ((p, least) in listOf(0.33f to -7.5f, 0.5f to -4.5f)) {
                val heard = s.voiceDb(p) + 20f * kotlin.math.log10(s.inGain(p) / s.outGain(p))
                assertTrue("$style at $p: $heard", heard in least..1f)
            }
            assertEquals(0f, s.voiceDb(handover.at + handover.bar), 0.001f)
            assertEquals("both alike where they change hands", 0.71f, s.outGain(handover.at), 0.03f)
            assertEquals(0f, s.outGain(1f), 0.001f)
            assertEquals(1f, s.inGain(handover.at + handover.bar), 0.001f)
            // One bass at a time: that of the old one is gone where that of the new one comes in.
            for (i in 0..100) {
                val p = i / 100f
                val old = 1f - DjMixCurves.bassSwapShare(s.bassProgress(p, leaves = true))
                val new = DjMixCurves.bassSwapShare(s.bassProgress(p))
                assertTrue("$style at $p: $old and $new", minOf(old, new) < 0.25f)
            }
            assertEquals(0f, s.roomDb(0f), 0f)
            assertEquals(DjMixShape.ROOM_DB, s.roomDb(handover.at), 0.001f)
        }
    }

    @Test
    fun `a song whose beat cannot meet waits without its drums, and is heard`() {
        for (style in listOf(DjOutStyle.LOW_PASS, DjOutStyle.SPACE, DjOutStyle.CURTAIN, DjOutStyle.WAVE)) {
            val s = DjFadePlan(style = style, pro = handover, apart = true).shape(12_000L, 12_000L, 0L)!!
            assertEquals(DjMixShape.PRO_NO_DRUMS_HZ, s.apartCutoffHz(0.4f), 1f)
            assertEquals("not its middle as well", -2f, s.voiceDb(0.1f), 0.01f)
            assertEquals("no room for highs that are not there", 0f, s.roomDb(0.5f), 0f)
            assertEquals(0f, s.voiceDb(handover.at + handover.bar), 0.001f)
        }
    }

    @Test
    fun `a usual mix is what it was`() {
        val s = DjFadePlan(style = DjOutStyle.LOW_PASS).shape(16_000L, 16_000L, 0L)!!
        assertNull(s.pro)
        assertEquals(0.5f, s.fx(0.5f), 0f)
        assertEquals(0f, s.roomDb(0.7f), 0f)
        assertEquals(s.bassProgress(0.4f), s.bassProgress(0.4f, leaves = true), 0f)
        assertEquals(DjMixShape.VOICE_CUT_DB, s.voiceDb(0f), 0f)
        assertEquals(0.3f, s.inFx(DjOutStyle.WAVE, 0.3f), 0f)
    }

    @Test
    fun `row 2390 - the new song comes out of the water during the mix, not after it`() {
        val s = DjFadePlan(style = DjOutStyle.WAVE, pro = handover).shape(24_000L, 24_000L, 0L)!!
        val hz = { p: Float -> DjOutStyles.incomingCutoffHz(DjOutStyle.WAVE, s.inFx(DjOutStyle.WAVE, p)) }
        assertEquals(900f, hz(0.1f), 1f)
        assertTrue(hz(1f / 3f) > 9_000f)
        assertEquals(hz(1f), hz(0.8f * handover.at), 1f)
    }

    /** How loud a tone of [hz] comes out of the filter with the highs [roomDb] down, in dB. */
    private fun through(hz: Double, roomDb: Float): Double {
        val filter = CrossfadeDjFilterAudioProcessor { true }
        filter.configure(AudioProcessor.AudioFormat(48_000, 2, C.ENCODING_PCM_FLOAT))
        filter.flush(AudioProcessor.StreamMetadata.DEFAULT)
        filter.sweep(CrossfadeDjFilterAudioProcessor.FilterType.HIGH_PASS, 20f)
        filter.room(roomDb)
        val frames = 48_000
        val input = ByteBuffer.allocateDirect(frames * 8).order(ByteOrder.nativeOrder())
        repeat(frames) { i -> val x = (0.3 * sin(2 * PI * hz * i / 48_000)).toFloat(); input.putFloat(x); input.putFloat(x) }
        input.flip()
        filter.queueInput(input)
        val out = filter.output
        var power = 0.0
        for (i in frames / 2 until frames) power += out.getFloat(i * 8).toDouble().pow(2)
        return 10 * log10(power / (frames / 2) / (0.3 * 0.3 / 2))
    }

    @Test
    fun `the old song's highs step back and nothing else does`() {
        assertEquals(0.0, through(200.0, DjMixShape.ROOM_DB), 0.1)
        assertEquals(-5.0, through(14_000.0, DjMixShape.ROOM_DB), 0.5)
        assertEquals(0.0, through(14_000.0, 0f), 0.05)
    }

    // ------------------------------------------------------------------ what is kept and fetched

    @Test
    fun `the measures survive the file and older files read as not measured`() {
        val f = song(123.4567)
        assertEquals(f, DjTrackFactsStore.decode(DjTrackFactsStore.encode(mapOf("x" to f)))["x"])
        val old = DjTrackFactsStore.decode("x\tdur=200000\tlead=0\tbpmA=120.0000\tbv=3")["x"]!!
        assertEquals(-1L, old.takeA)
        assertEquals(-1L, old.solidZ)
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
