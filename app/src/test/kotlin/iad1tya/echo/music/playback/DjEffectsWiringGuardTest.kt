package iad1tya.echo.music.playback

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Row 1588 (reverb wash, tape stop, loop roll, picked by genre): what must stay wired for the effects to reach the user,
 * and what must never run where it costs battery or breaks the hi-res chain. Source-reading guards.
 */
class DjEffectsWiringGuardTest {

    private val root: File by lazy {
        generateSequence(File("").absoluteFile) { it.parentFile }
            .firstOrNull { File(it, "settings.gradle.kts").isFile } ?: error("repo root not found")
    }

    private fun source(path: String): String =
        File(root, path).also { assertTrue("$path moved: update this test", it.isFile) }.readText()

    private val engine by lazy { source("app/src/main/kotlin/com/music/echo/playback/CrossfadeEngine.kt") }
    private val dj by lazy { source("app/src/main/kotlin/com/music/echo/playback/DjMixEngine.kt") }
    private val processor by lazy { source("app/src/main/kotlin/com/music/echo/playback/audio/CrossfadeDjFilterAudioProcessor.kt") }
    private val manualOnePlayer by lazy { source("app/src/main/kotlin/com/music/echo/playback/ManualDjTransitionEngine.kt") }

    private fun fn(text: String, signature: String): String = text.substringAfter(signature).substringBefore("\n}\n")

    @Test
    fun `the fade loop hands each effect to the outgoing filter, once, never while a manual change holds`() {
        val loop = engine.substringAfter("if (djOn) {\n                    djOut?.sweep(").substringBefore("if (!djInReleased) {")
        assertTrue(loop.contains("if (djFade.style == DjOutStyle.REVERB) djOut?.reverb(DjMixCurves.reverbOutAmount(fxOutP))"))
        assertTrue(loop.contains("if (!djFxFired && !outHeld && djFade.style == DjOutStyle.TAPE_STOP && fxOutP >= DjMixCurves.TAPE_STOP_AT) {"))
        assertTrue(loop.contains("djOut?.brake(DjMixCurves.TAPE_STOP_MS, djMixOutSpeed())"))
        assertTrue(loop.contains("if (!djFxFired && !outHeld && djFade.style == DjOutStyle.LOOP_ROLL && djFade.rollStartMs >= 0.0) {"))
        assertTrue(loop.contains("djOut?.roll((djFade.rollStartMs * 1_000.0).toLong(), djFade.rollBeatMs, (fp?.currentPosition ?: 0L) * 1_000L)"))
        // The tape stop is the DJ filter's own varispeed, never the player's speed (rows 1474/1475/1479).
        assertFalse(loop.contains("playbackParameters"))
        // The manual one-player path (ManualDjTransitionEngine) never gets the showy effects.
        assertFalse(manualOnePlayer.contains(".brake("))
        assertFalse(manualOnePlayer.contains(".roll("))
        assertFalse(manualOnePlayer.contains(".reverb("))
    }

    @Test
    fun `the picker gets both songs' genres, the grid decides the loop roll and the log says which`() {
        val auto = fn(dj, "internal fun MusicService.djMixOnFadeStart(djOn: Boolean): DjFadePlan {")
        assertTrue(auto.contains("loopRollPossible = rollMs >= 0.0,"))
        assertTrue(auto.contains("manual = false,"))
        assertTrue(auto.contains("style=\${style.log} fam=\${outCls.log}+\${inCls.log}"))
        val manual = fn(dj, "internal fun MusicService.djMixManualFadePlan(djOn: Boolean, tailReached: Boolean): DjFadePlan {")
        assertTrue(manual.contains("manual = true,"))
        assertTrue(manual.contains("loopRollPossible = false,"))
        assertTrue(manual.contains("style=\${style.log} fam=\${outCls.log}+\${inCls.log}"))
        // Genres: read once per song off the main thread, never on the spot at a transition (no network either).
        val learn = fn(dj, "private fun MusicService.djMixLearnGenres(p: Player) {")
        assertTrue(learn.contains("withContext(Dispatchers.IO)"))
        assertFalse(learn.contains("YouTube") || learn.contains("lookupArtist") || learn.contains("traceCrossfade") || learn.contains("Timber"))
        assertTrue(fn(dj, "internal fun MusicService.djMixGenreOf(id: String?): DjGenreTable.GenreClass =").contains("?: DjGenreTable.GenreClass.UNKNOWN"))
        assertTrue(dj.contains("DjGenreTable.fromMeasuredTempo(it.bpmZ, it.bpmA) } // row 1598"))
        assertTrue(dj.contains("if (djMixActive()) djMixLearnGenres(p) // row 1588"))
        val roll = fn(dj, "private fun MusicService.djMixLoopRollStartMs(f: DjTrackFactsStore.Facts?, fadeMs: Long): Double {")
        assertTrue(roll.contains("if (fp.playbackParameters != PlaybackParameters.DEFAULT) return -1.0"))
        assertTrue(roll.contains("TailSilenceHintStore.durationMatches(f.durationMs, dur)"))
    }

    @Test
    fun `the processor builds the effects on the main thread only, drops them on stop and reset and knows its clock`() {
        val queue = processor.substringAfter("override fun queueInput(inputBuffer: ByteBuffer) {").substringBefore("override fun onFlush(")
        assertFalse("no allocation on the audio thread", queue.contains("DjReverb(") || queue.contains("DjVarispeed."))
        assertTrue(fn(processor, "    fun reverb(amount: Float) {").contains("reverbFx = DjReverb(f.sampleRate, f.channelCount)"))
        val stop = processor.substringAfter("    fun stop() {").substringBefore("\n    }\n")
        assertTrue(stop.contains("reverbFx = null") && stop.contains("varispeed = null"))
        val reset = processor.substringAfter("override fun onReset() {").substringBefore("\n    }\n")
        assertTrue(reset.contains("reverbFx = null") && reset.contains("varispeed = null"))
        val fromOff = processor.substringAfter("fun sweep(type: FilterType, cutoff: Float) {").substringBefore("cutoffHz = cutoff")
        assertTrue("a new sweep never inherits an old reverb or replay", fromOff.contains("reverbAmount = 0f") && fromOff.contains("varispeed = null"))
        // The float route flushes without the player's timeline: no clock there, so no loop roll.
        assertTrue(processor.contains("streamTimeKnown = !streamMetadata.timeline.isEmpty"))
        assertTrue(queue.contains("vs.place(if (streamTimeKnown) streamStartUs + firstFrame * 1_000_000L / format.sampleRate else null)"))
    }
}
