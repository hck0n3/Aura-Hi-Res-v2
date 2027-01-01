package iad1tya.echo.music.playback

import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Row 1470 — the professional «Transición DJ» (owner, 2026-12-16): wiring, as a source guard. What makes each part
 * reach the speaker, and the limits it keeps (only with «Transición DJ» on, measured once per song, not under
 * battery saver / heat / low-end).
 */
class DjMixWiringGuardTest {

    private val root: File by lazy {
        generateSequence(File("").absoluteFile) { it.parentFile }
            .firstOrNull { File(it, "settings.gradle.kts").isFile } ?: error("repo root not found")
    }

    private fun source(path: String): String =
        File(root, path).also { assertTrue("$path moved: update this test", it.isFile) }.readText()

    private val engine by lazy { source("app/src/main/kotlin/com/music/echo/playback/CrossfadeEngine.kt") }
    private val dj by lazy { source("app/src/main/kotlin/com/music/echo/playback/DjMixEngine.kt") }
    private val service by lazy { source("app/src/main/kotlin/com/music/echo/playback/MusicService.kt") }
    private val processor by lazy { source("app/src/main/kotlin/com/music/echo/playback/audio/CrossfadeDjFilterAudioProcessor.kt") }

    private fun fn(text: String, signature: String): String = text.substringAfter(signature).substringBefore("\n}\n")

    @Test
    fun `punto 1 - the incoming starts past a measured digital lead silence, measured once, before it decodes`() {
        assertTrue(service.contains("internal val djMix = DjMixState()"))
        val prepare = fn(engine, "internal fun MusicService.prepareSecondaryPlayer(targetIndex: Int) {")
        val start = prepare.indexOf("val djStartMs = djMixIncomingStartMs(incomingId, items.getOrNull(targetIndex)?.metadata?.duration) // row 1480")
        val seek = prepare.indexOf("sec.seekTo(targetIndex, djStartMs)")
        val arm = prepare.indexOf("djMixOnPrepareSecondary(sec, incomingId, djStartMs)")
        assertTrue(start in 0 until seek && seek < arm && arm < prepare.indexOf("sec.prepare()"))
        val startFn = fn(dj, "private fun MusicService.djMixLeadSkipMs(incomingId: String?, itemSeconds: Int?): Long {")
        assertTrue("only with «Transición DJ» on", startFn.contains("if (incomingId == null || !djMixActive() || inListenRoom) return 0L"))
        val armFn = fn(dj, "internal fun MusicService.djMixOnPrepareSecondary(sec: Player, incomingId: String?, startMs: Long) {")
        assertTrue("measured once", armFn.contains("val needLead = startMs == 0L && (known?.leadMs ?: -1L) < 0L"))
        assertTrue("measured once (row 1474)", armFn.contains("val needBeats = (known?.bpmA ?: -1.0) < 0.0"))
        assertTrue(armFn.contains("if (!needLead && !needBeats && !needFormat) return"))
        assertTrue(armFn.contains("if (!djAnalysisAllowed()) return"))
        assertTrue(armFn.contains("probe.arm(DjAudioProbe.Mode.INTRO, withBeats = needBeats)"))
        assertTrue(dj.contains("internal fun MusicService.djMixActive(): Boolean = crossfadeDjHint && !fidelityModeHint"))
    }

    @Test
    fun `punto 1 - the music end is measured before the fade and joins the tail memory at the end of the fade`() {
        val schedule = fn(engine, "internal fun MusicService.scheduleCrossfade() {")
        assertTrue(schedule.contains("    djMixOnSchedule(targetMediaId, delayMs) // row 1470"))
        val armFn = fn(dj, "internal fun MusicService.djMixOnSchedule(currentId: String?, triggerDelayMs: Long) {")
        assertTrue("never on each play", armFn.contains("TailSilenceHintStore.durationMatches(known.durationMs, p.duration)) return"))
        assertTrue(armFn.contains("if (!djAnalysisAllowed()) return@launch"))
        assertTrue(armFn.contains("probe.arm(DjAudioProbe.Mode.TAIL, withBeats = !beatsKnown)"))
        val cleanup = fn(engine, "internal fun MusicService.cleanupCrossfade() {")
        assertTrue(cleanup.contains("val trailingUs = djMixOnRetire(fp, playerSilenceProcessors[fp]?.trailingSilenceUsOrNegative() ?: -1L) // row 1470"))
        assertTrue(cleanup.indexOf("djMixOnRetire(") < cleanup.indexOf("storeTailHint(fp.currentMediaItem?.mediaId"))
        // The probe reads the input in place in both routes, ends with the stream and forgets a seeked song.
        assertTrue(processor.contains("if (probe.wants()) probe.feed(inputBuffer, isFloat, channels, format.sampleRate, floatSource = isFloat && !from16Bit)"))
        assertTrue(processor.contains("override fun onQueueEndOfStream() {\n        probe.onEndOfStream()"))
        assertTrue(processor.contains("probe.onFlush()"))
        val allowed = fn(dj, "internal fun MusicService.djAnalysisAllowed(): Boolean {")
        for (gate in listOf("highPerformanceModeHint", "isPowerSaveMode", "THERMAL_STATUS_SEVERE", "DeviceTier.LOW")) {
            assertTrue(gate, allowed.contains(gate))
        }
    }

    @Test
    fun `punto 2 - the bass swap runs with the DJ sweep on both sides, the incoming held back from its first sample`() {
        val prepare = fn(engine, "internal fun MusicService.prepareSecondaryPlayer(targetIndex: Int) {")
        val arm = prepare.indexOf("playerDjFilters[sec]?.bassShelf(DjMixCurves.incomingBassShelfDb(0f))")
        assertTrue(arm > prepare.indexOf("playerDjFilters[sec]?.sweep(CrossfadeDjFilterAudioProcessor.FilterType.HIGH_PASS"))
        assertTrue("before it decodes", arm < prepare.indexOf("sec.setMediaItems("))
        val outSide = engine.substringAfter("if (djOn) {\n                    djOut?.sweep(").substringBefore("}")
        assertTrue(outSide.contains("djOut?.bassShelf(DjMixCurves.outgoingBassShelfDb(shape?.bassProgress(fxOutP) ?: fxOutP)) // row 1471: bass swap"))
        val inSide = engine.substringAfter("if (!djInReleased) {").substringBefore("}")
        assertTrue(inSide.contains("djIn?.bassShelf(DjMixCurves.incomingBassShelfDb(shape?.bassProgress(fxInP) ?: fxInP)) // row 1471: bass swap"))
        // Row 1502: a held manual change plans its mix when the new song sounds (djMixManualFadePlan); a natural one at the swap.
        assertTrue(engine.contains("    var djFade = if (outHeld) DjFadePlan() else djMixOnFadeStart(djOn)"))
        // A sweep that starts from off (a manual DJ change, row 1307) never inherits a crossfade's bass cut.
        val fromOff = processor.substringAfter("fun sweep(type: FilterType, cutoff: Float) {").substringBefore("cutoffHz = cutoff")
        assertTrue(fromOff.contains("if (filterType == FilterType.OFF) {"))
        assertTrue(fromOff.contains("bassShelfDb = 0f // row 1471"))
        assertTrue(processor.contains("private const val STATE_PER_CHANNEL = 16"))
    }

    @Test
    fun `punto 3 - a louder incoming song is trimmed in the fade loop only when Volumen seguro does not level them`() {
        // Row 1478: only while the incoming song is the one the blend planned (a skip or seek on it releases the trim).
        assertTrue(engine.contains("player.volume = startVolume * fadeIn * xfHeadroom * sleepFadeGain * (if (djInReleased) 1f else djFade.incomingGain(inP)) // rows 1472, 1478"))
        // Row 1582 (owner: «siempre mezclada con la anterior»): the outgoing side gets only the ramp from a cut fade, never the DJ trim.
        assertTrue("the outgoing side is untouched", engine.contains("fp?.volume = startVolume * fadeOut * xfHeadroom * sleepFadeGain * outRamp\n"))
        val start = fn(dj, "internal fun MusicService.djMixOnFadeStart(djOn: Boolean): DjFadePlan {")
        assertTrue("DJ off: a plain fade", start.substringBefore("val outId").contains("return DjFadePlan()"))
        assertTrue(start.contains("val (trimDb, dropDb) = djMixLevels(outId, inId)"))
        val levels = fn(dj, "private fun MusicService.djMixLevels(outId: String?, inId: String?): Pair<Float, Float> {")
        assertTrue(levels.contains("levelled = safeVolumeEnabledHint,"))
        assertTrue(levels.contains("unknownDb = iad1tya.echo.music.eq.audio.DEFAULT_UNKNOWN_LOUDNESS_DB,"))
        // Row 2422: only in a mix of «DJ Pro» does the outgoing side go down to a softer song.
        assertTrue(engine.contains("(if (live != null) djFade.outgoingGain(outP) else 1f) // row 2422"))
    }

    @Test
    fun `punto 5 - an outgoing song measured to end abruptly leaves on an echo, only with the DJ sweep`() {
        val outSide = engine.substringAfter("if (djOn) {\n                    djOut?.sweep(").substringBefore("}")
        assertTrue(outSide.contains("if (djFade.echoDelayMs > 0) djOut?.echo(DjMixCurves.echoOutAmount(fxOutP, shaped = shape != null), djFade.echoDelayMs) // row 1473: echo-out"))
        val inSide = engine.substringAfter("if (!djInReleased) {").substringBefore("}")
        assertTrue("never on the incoming song", !inSide.contains("echo("))
        val start = fn(dj, "internal fun MusicService.djMixOnFadeStart(djOn: Boolean): DjFadePlan {")
        assertTrue(start.contains("outFacts.hard == 1"))
        assertTrue(start.contains("TailSilenceHintStore.durationMatches(outFacts.durationMs, fadingPlayer?.duration ?: 0L)"))
        // Row 1587: the echo now comes with the chosen style; an abrupt ending (hard) prefers an echo style (row 1619).
        // Row 1588: the style comes from the picker, by the two songs' genres (DjStylePickerTest pins the echo rule).
        assertTrue(start.contains("val style = djMix.styles.next(\n        eligible = djMixPlayable(DjGenreTable.withEffect(DjGenreTable.eligible(outCls, inCls))), // rows 2231, 2312\n        hardEnding = hard,"))
        assertTrue(start.contains("val echoMs = if (style.echo) DjMixPlanning.echoDelayMs("))
        assertTrue(start.contains("echoDelayMs = echoMs,\n        style = style,"))
        // Learned with the music end, once per song.
        assertTrue(dj.contains("old.copy(relTailMs = r.relativeTailMs, hard = r.hardEnding)"))
        // A sweep that starts from off (the incoming player, a manual DJ change) never inherits an echo; a flush never
        // repeats the audio from before it.
        val fromOff = processor.substringAfter("fun sweep(type: FilterType, cutoff: Float) {").substringBefore("cutoffHz = cutoff")
        assertTrue(fromOff.contains("echoAmount = 0f // row 1473"))
        assertTrue(fn(processor, "override fun onFlush(streamMetadata: AudioProcessor.StreamMetadata) {").contains("echoMix = 0.0"))
    }

    @Test
    fun `punto 4 - beat matching plans the trigger, stretches the incoming before it is prepared, never in the fade loop`() {
        assertTrue(engine.contains("    val delayMs = djMixAlignedDelayMs(CrossfadePlanning.triggerDelayMs(triggerTime, player.currentPosition)) // row 1474"))
        val prepare = fn(engine, "internal fun MusicService.prepareSecondaryPlayer(targetIndex: Int) {")
        val params = prepare.indexOf("sec.playbackParameters = djMixIncomingParameters(incomingId, djStartMs, player.playbackParameters) // row 1474")
        assertTrue("set before the player is prepared", params > 0 && params < prepare.indexOf("sec.prepare()"))
        // Only on top of the user's own 1.0 tempo, never in a Listen Together room, never under «Modo Fidelidad»,
        // never under battery saver / heat / low-end, only within ±8 %, and never with a changed pitch.
        val plan = fn(dj, "internal fun MusicService.djMixAlignedDelayMs(delayMs: Long): Long {")
        for (gate in listOf(
            "if (!djMixActive() || delayMs < MIN_ALIGN_DELAY_MS) return delayMs",
            "if (p.playbackParameters != PlaybackParameters.DEFAULT || inListenRoom) return delayMs",
            "val ratio = DjBeatPlanning.stretchRatio(out.bpmZ, inc.bpmA, both) ?: return delayMs",
            "if (!djBeatAllowed()) return delayMs",
        )) {
            assertTrue(gate, plan.contains(gate))
        }
        val incoming = fn(dj, "internal fun MusicService.djMixIncomingParameters(")
        assertTrue(incoming.contains("PlaybackParameters(plan.ratio.toFloat(), 1f)"))
        assertTrue("a stretch it set is never carried as the user's (row 1482)", incoming.contains("val base = djUserPlaybackParameters(user)"))
        val tempo = fn(dj, "private fun MusicService.djMixStartTempo(outId: String?, inId: String?, leadMs: Long = 0L) {")
        assertTrue(tempo.contains("val params = PlaybackParameters(if (abs(speed - 1.0) < 1e-4) 1f else speed.toFloat(), 1f)"))
        assertTrue("back to 1.0 on a song change", tempo.contains("override fun onMediaItemTransition("))
        assertTrue(tempo.contains("val next = DjBeatPlanning.easeStep(inP.playbackParameters.speed)"))
        assertTrue(fn(dj, "internal fun MusicService.djMixOnFadeStart(djOn: Boolean): DjFadePlan {").contains("djMixStartTempo(outId, inId, leadMs) // row 1474"))
        // Measured once per song: a drain mid-song (any speed change) is not the song's end.
        assertTrue(dj.contains("if (armed.mode == DjAudioProbe.Mode.TAIL && r.measuredMs < armed.expectMinMs) return"))
        // The DJ filter goes on through the drain media3 makes for each speed change.
        val flush = fn(processor, "override fun onFlush(streamMetadata: AudioProcessor.StreamMetadata) {")
        assertTrue(flush.contains("if (continues) return"))
    }

    @Test
    fun `row 1475 - the engine's speed changes never clear a learned silent tail`() {
        val retire = fn(dj, "internal fun MusicService.djMixOnRetire(fp: Player, trailingUs: Long): Long {")
        assertTrue(retire.contains("val speedDrained = id != null && djMix.speedChanged.remove(fp) == id"))
        assertTrue(retire.contains("if (DjMixPlanning.drainedTrailing(speedDrained, trailingUs, f?.relTailMs ?: -1L)) -1L else trailingUs"))
        // Checked before the DJ switch: a stretch from before it was turned off still drained the chain.
        assertTrue(retire.indexOf("drainedTrailing(") < retire.indexOf("if (!djMixActive() || f == null || id == null) return trailing"))
        assertTrue(fn(dj, "private fun MusicService.djMixStartTempo(outId: String?, inId: String?, leadMs: Long = 0L) {").contains("djMix.speedChanged[inP] = plan.inId // row 1475"))
        // Only a non-negative reading reaches the tail memory (-1 = nothing to store).
        assertTrue(fn(engine, "internal fun MusicService.cleanupCrossfade() {").contains("if (trailingUs >= 0) {"))
    }

    @Test
    fun `row 1476 - a music-end measure shorter than the learned tail never replaces it`() {
        val retire = fn(dj, "internal fun MusicService.djMixOnRetire(fp: Player, trailingUs: Long): Long {")
        assertTrue(retire.contains("?.takeIf { TailSilenceHintStore.durationMatches(tailSilenceHintDurationMs[id], fp.duration) } ?: 0L"))
        assertTrue(retire.contains("return DjMixPlanning.anchoredTailUs(trailing, f.relTailMs, storedHintMs)"))
    }

    @Test
    fun `row 1477 - the transition after a stretched one is planned again once the tempo is back at 1`() {
        val tempo = fn(dj, "private fun MusicService.djMixStartTempo(outId: String?, inId: String?, leadMs: Long = 0L) {")
        val reschedule = tempo.indexOf("if (eased && inP === player && !isCrossfading) runCatching { scheduleCrossfade() }")
        assertTrue(reschedule > tempo.indexOf("val next = DjBeatPlanning.easeStep(inP.playbackParameters.speed)"))
        assertTrue(tempo.contains("if (next == 1f) {\n                    eased = true"))
        // The planner still plans nothing while a tempo other than 1.0 plays.
        assertTrue(fn(dj, "internal fun MusicService.djMixAlignedDelayMs(delayMs: Long): Long {").contains("if (p.playbackParameters != PlaybackParameters.DEFAULT || inListenRoom) return delayMs"))
    }

    @Test
    fun `row 1479 - a hi-res or float-route song, or 32-bit processing, is never stretched`() {
        val plan = fn(dj, "internal fun MusicService.djMixAlignedDelayMs(delayMs: Long): Long {")
        assertTrue(plan.contains("if (!DjMixPlanning.stretchAllowedFormat(inc.hiResA, float32ProcessingOn)) return delayMs // row 1479"))
        assertTrue(fn(dj, "internal fun MusicService.djMixIncomingParameters(").contains("if (!djMixActive() || inListenRoom || float32ProcessingOn) return base // row 1479"))
        assertTrue(dj.contains("it.copy(hiResA = if (r.floatInput || r.sampleRate > 48_000) 1 else 0)"))
        assertTrue(service.contains("internal val float32ProcessingOn: Boolean get() = float32ProcessingHint"))
    }

    @Test
    fun `row 2406 - with a DJ mix on, 32-bit processing leaves the 16-bit songs where their speed can be moved`() {
        assertTrue(service.contains("internal val float32ProcessingOn: Boolean get() = float32ProcessingHint && !crossfadeDjHint"))
        val gate = service.substringAfter("val float16Allowed: () -> Boolean = {").substringBefore("}.getOrDefault(true)")
        assertTrue(gate.contains("!crossfadeDjHint &&"))
        // One that began on the float route before the DJ mix was turned on is no hi-res, and its speed is left alone.
        assertTrue(service.contains("djFilter.from16Bit = takeover16"))
        assertTrue(dj.contains("playerDjFilters[it]?.onFloat == true"))
        // A song known from before is read again only for what is missing.
        assertTrue(dj.contains("(it?.loudA ?: -1L) >= 0L && (it?.hiResA ?: -1) >= 0 }) return false"))
    }

    @Test
    fun `row 1480 - the lead skip applies only to the stream it was measured on, never in a Listen Together room`() {
        val skip = fn(dj, "private fun MusicService.djMixLeadSkipMs(incomingId: String?, itemSeconds: Int?): Long {")
        assertTrue(skip.contains("if (!DjMixPlanning.sameStream(f.durationMs, itemSeconds)) return 0L"))
        assertTrue(skip.contains("inListenRoom"))
        assertTrue(fn(dj, "internal fun MusicService.djMixIncomingStartMs(incomingId: String?, itemSeconds: Int?): Long {").contains("djMixLeadSkipMs(incomingId, itemSeconds)"))
        // The beat planner starts the song at the same point the preparation will.
        assertTrue(fn(dj, "internal fun MusicService.djMixAlignedDelayMs(delayMs: Long): Long {").contains("val inStart = djMixLeadSkipMs(inId, p.getMediaItemAt(index).metadata?.duration) // row 1480"))
    }

    @Test
    fun `row 1481 - a late incoming player is not beat-matched, and an offset too large to pull in drops the stretch`() {
        val swap = fn(engine, "internal fun MusicService.beginCrossfadeSwap(")
        assertTrue(swap.indexOf("djMix.swapVia = via // row 1481") in 0 until swap.indexOf("performCrossfadeSwap()"))
        val tempo = fn(dj, "private fun MusicService.djMixStartTempo(outId: String?, inId: String?, leadMs: Long = 0L) {")
        assertTrue(tempo.contains("val onTime = djMix.swapVia == \"preloaded\""))
        assertTrue(tempo.contains("if (plan == null || !onTime || (!stretched && plan.ratio != 1.0) || outP == null) {"))
        assertTrue(tempo.contains("} else if (aligned == 0) {"))
        assertTrue(tempo.substringAfter("} else if (aligned == 0) {").substringBefore("}").contains("set(1.0)"))
    }

    @Test
    fun `row 1482 - a stretch the DJ engine set is never remembered or shown as the user's tempo`() {
        val user = fn(dj, "fun MusicService.djUserPlaybackParameters(params: PlaybackParameters): PlaybackParameters {")
        assertTrue(user.contains("return if (owned != null && params == owned) PlaybackParameters.DEFAULT else params"))
        assertTrue(fn(dj, "internal fun MusicService.djMixIncomingParameters(").contains("val base = djUserPlaybackParameters(user)"))
        assertTrue(service.contains("playbackParametersBeforeFidelity = player.playbackParameters.let { djUserPlaybackParameters(it) } // row 1482"))
        val bridge = source("app/src/main/kotlin/com/music/echo/listentogether/ListenTogetherPlaybackBridge.kt")
        assertTrue(bridge.contains("?: (serviceFlow.value?.djUserPlaybackParameters(player.playbackParameters) ?: player.playbackParameters).speed"))
        val menu = source("app/src/main/kotlin/com/music/echo/ui/menu/PlayerMenu.kt")
        assertTrue(menu.contains("mutableFloatStateOf(playerConnection.service.djUserPlaybackParameters(playerConnection.player.playbackParameters).speed)"))
    }

    @Test
    fun `row 1483 - the way back to 1 starts once the outgoing beat is no longer heard`() {
        val tempo = fn(dj, "private fun MusicService.djMixStartTempo(outId: String?, inId: String?, leadMs: Long = 0L) {")
        val wait = tempo.indexOf("while (isCrossfading && fadingPlayer === outP && outP.volume >= DjBeatPlanning.EASE_START_OUT_VOLUME * outStartVolume) delay(250L)")
        assertTrue(wait > 0 && wait < tempo.indexOf("val next = DjBeatPlanning.easeStep(inP.playbackParameters.speed)"))
        assertTrue(tempo.contains("delay(DjBeatPlanning.EASE_STEP_MS)"))
    }

    @Test
    fun `row 1484 - the echo line is sized at the flush, never allocated on the audio path`() {
        val start = processor.substringAfter("private fun startEcho(channels: Int, sampleRate: Int): Boolean {").substringBefore("\n    }\n")
        assertTrue(!start.contains("FloatArray(") && !start.contains("DoubleArray("))
        assertTrue(start.contains("if (echoLine.size != maxFrames * channels || echoDamp.size != channels) return false"))
        val flush = processor.substringAfter("override fun onFlush(streamMetadata: AudioProcessor.StreamMetadata) {").substringBefore("\n    }\n")
        assertTrue(flush.contains("if (echoLine.size != line) echoLine = FloatArray(line)"))
        val render = processor.substringAfter("override fun queueInput(inputBuffer: ByteBuffer) {").substringBefore("\n    }\n")
        assertTrue(!render.contains("echoLine = "))
    }

    @Test
    fun `row 1485 - a full memory drops its least recently used song, never everything`() {
        assertTrue(dj.contains("object : LinkedHashMap<String, DjTrackFactsStore.Facts>(64, 0.75f, true) {"))
        assertTrue(dj.contains("size > MAX_FACTS"))
        assertTrue(!dj.contains("djMix.facts.clear()"))
        assertTrue(fn(dj, "internal fun MusicService.djMixPut(id: String, f: DjTrackFactsStore.Facts) {").contains("val snapshot = LinkedHashMap(djMix.facts)"))
    }

    @Test
    fun `a song measured while stretched does not learn its format, and the ease waits relative to the fade's start volume`() {
        val engine = File(root, "app/src/main/kotlin/com/music/echo/playback/DjMixEngine.kt").readText()
        assertTrue(engine.contains("if (r.sampleRate > 0 && armed.learnFormat) it.copy(hiResA ="))
        assertTrue(engine.contains("learnFormat = sec.playbackParameters == PlaybackParameters.DEFAULT, // row 1486"))
        assertTrue(engine.contains("val outStartVolume = outP?.volume ?: 1f"))
    }
}
