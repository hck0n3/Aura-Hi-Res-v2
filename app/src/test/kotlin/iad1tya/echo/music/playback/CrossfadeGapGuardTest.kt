package iad1tya.echo.music.playback

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Row 1260 — «Algunas canciones en la transición estilo DJ tienen un mínimo espacio de silencio, no todas». Source
 * guard for the four causes: the tail memory is kept on disk (used only on the duration it was learnt on), a rebuffer
 * of the incoming no longer pauses the outgoing while every real pause still does, a SOURCE_UPDATE no longer throws
 * the preloaded incoming away, the next fade is armed at the swap and again after the fade, and each transition leaves
 * one diagnosable line (ids and numbers only). Part 1b (a near-end window for the true-silence tier) was removed in
 * review — it could bury real endings (row 208) — and a test here pins that the detector and the tiers are as before.
 */
class CrossfadeGapGuardTest {

    private val root: File by lazy {
        generateSequence(File("").absoluteFile) { it.parentFile }
            .firstOrNull { File(it, "settings.gradle.kts").isFile } ?: error("repo root not found")
    }

    private fun source(path: String): String =
        File(root, path).also { assertTrue("$path moved: update this test", it.isFile) }.readText()

    private val engine by lazy { source("app/src/main/kotlin/com/music/echo/playback/CrossfadeEngine.kt") }
    private val service by lazy { source("app/src/main/kotlin/com/music/echo/playback/MusicService.kt") }

    private fun fn(signature: String): String = engine.substringAfter(signature).substringBefore("\n}\n")

    @Test
    fun `the tail memory is written when it changes, loaded once at start, and only used on its own duration`() {
        val store = fn("internal fun MusicService.storeTailHint(")
        assertTrue(store.contains("tailSilenceHintMs.remove(mediaId) != null"))
        assertTrue(store.contains("tailSilenceHintDurationMs.remove(mediaId)"))
        assertTrue(store.contains("val durationChanged = tailSilenceHintDurationMs.put(mediaId, durationMs) != durationMs"))
        assertTrue(store.contains("(tailSilenceHintMs.put(mediaId, hintMs) != hintMs) || durationChanged"))
        assertTrue(store.contains("if (changed) persistTailSilenceHints()"))
        assertTrue("same bound as before", store.contains("if (tailSilenceHintMs.size > 400) {"))
        val persist = fn("internal fun MusicService.persistTailSilenceHints() {")
        assertTrue("never over the saved memory before it is loaded", persist.contains("if (!tailSilenceHintsLoaded) return"))
        assertTrue(persist.contains("scope.launch(tailSilenceHintWriteDispatcher)"))
        assertTrue(persist.contains("snapshot[id] = TailSilenceHintStore.Hint(ms, dur)"))
        assertTrue(service.contains("internal val tailSilenceHintWriteDispatcher = Dispatchers.IO.limitedParallelism(1)"))
        val load = fn("internal fun MusicService.loadTailSilenceHints() {")
        assertTrue(load.contains("withContext(Dispatchers.IO)"))
        assertTrue("a value learnt live wins", load.contains("if (tailSilenceHintMs.containsKey(id)) continue"))
        assertTrue(load.contains("tailSilenceHintDurationMs[id] = hint.durationMs"))
        assertTrue(service.contains("loadPersistedSongUrlCache()\n        loadTailSilenceHints() // row 1260"))
        // Review M4: another version of the same id (another duration) never gets the hint.
        val schedule = fn("internal fun MusicService.scheduleCrossfade() {")
        assertTrue(schedule.contains("TailSilenceHintStore.durationMatches(tailSilenceHintDurationMs[it], player.duration)"))
        // Review 2, M1: the waveform kept in WaveSeekStore draws the tail flat only on the same duration as well.
        val wave = source("app/src/main/kotlin/com/music/echo/playback/waveseek/WaveSeekRuntime.kt")
            .substringAfter("private fun keep(").substringBefore("\n    }\n")
        assertTrue(wave.contains("TailSilenceHintStore.durationMatches(service.tailSilenceHintDurationMs[mediaId], durationMs)"))
        assertFalse("no unchecked read", wave.contains("val tailMs = service.tailSilenceHintMs[mediaId] ?: 0L"))
    }

    @Test
    fun `part 1b was dropped - the silence detector and the tail tiers are as before row 1260`() {
        val detector = source("app/src/main/kotlin/com/music/echo/playback/audio/SilenceDetectorAudioProcessor.kt")
        assertTrue(detector.contains("var tailMinSilenceDurationUs: Long = 3_500_000L"))
        assertFalse(detector.contains("DEFAULT_TAIL_MIN_SILENCE_US"))
        assertFalse("nothing changes the detector's run at runtime", engine.contains("tailMinSilenceDurationUs"))
        assertFalse(engine.contains("crossfadeTailArmJob = scope.launch"))
        val handler = fn("internal fun MusicService.onTailSilenceDetected() {")
        assertTrue(handler.contains("    if (silentNow) {\n        val dur = player.duration"))
        val planning = source("app/src/main/kotlin/com/music/echo/playback/CrossfadePlanning.kt")
        assertFalse(planning.contains("SILENCE_TIER"))
        // Row 208 untouched: the quiet tier still only fires inside the fade window.
        assertEquals(0L, CrossfadePlanning.QUIET_TIER_EXTRA_WINDOW_MS)
    }

    @Test
    fun `a rebuffer of the incoming does not pause the outgoing, any real pause still does`() {
        val swap = fn("internal fun MusicService.performCrossfadeSwap() {")
        val listener = swap.substringAfter("player.addListener(object : Player.Listener {").substringBefore("\n    })")
        assertTrue(listener.contains("} else if (!CrossfadePlanning.isTransientIncomingStall("))
        assertTrue(listener.contains("playWhenReady = player.playWhenReady,"))
        assertTrue(listener.contains("suppressed = player.playbackSuppressionReason != Player.PLAYBACK_SUPPRESSION_REASON_NONE,"))
        // Review D2: a pause / focus loss / suppression / error DURING a rebuffer fires no isPlaying event.
        for (cb in listOf(
            "override fun onIsPlayingChanged(isPlaying: Boolean) = mirror()",
            "override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) = mirror()",
            "override fun onPlaybackSuppressionReasonChanged(playbackSuppressionReason: Int) = mirror()",
            "override fun onPlaybackStateChanged(playbackState: Int) = mirror()",
        )) {
            assertTrue(cb, listener.contains(cb))
        }
        val pause = listener.indexOf("fadingPlayer?.pause()")
        assertTrue(pause > listener.indexOf("isTransientIncomingStall("))
        // Review M5: marked only while the outgoing still means to play (not parked at the end of its item).
        assertTrue(listener.contains("if (fadingPlayer?.playWhenReady == true) {\n                    markCrossfadeOutPaused()\n                    fadingPlayer?.pause()"))
        val mark = fn("internal fun MusicService.markCrossfadeOutPaused() {")
        assertTrue(mark.contains("if (isCrossfading && fp.playWhenReady && crossfadeOutPausedAtMs == 0L) {"))
        assertTrue("resumes only what was paused for it", listener.contains("if (crossfadeOutPausedAtMs != 0L) {\n                    fadingPlayer?.play()"))
        assertTrue(listener.contains("traceCrossfade(\"out-paused-by-in\", \"state=\${player.playbackState} pwr="))
        assertTrue(listener.contains("traceCrossfade(\"out-resumed\", \"pausedMs="))
        assertTrue("still detaches after the fade", listener.contains("player.removeListener(this)"))
        // The sleep timer and a refused foreground start pause the outgoing directly: they mark it too.
        assertTrue(service.contains("markCrossfadeOutPaused() // row 1260: resumes with the incoming\n        fadingPlayer?.let { runCatching { it.pause() } }"))
        assertTrue(service.contains("markCrossfadeOutPaused() // row 1260: resumes with the incoming\n                    fadingPlayer?.pause()"))
        assertTrue(swap.contains("crossfadeOutPausedAtMs = 0L\n    player.addListener(object : Player.Listener {"))
        assertTrue(fn("internal fun MusicService.cleanupCrossfade() {").contains("crossfadeOutPausedAtMs = 0L // row 1260"))
    }

    @Test
    fun `only a playlist change invalidates the preloaded incoming`() {
        val timeline = service.substringAfter("override fun onTimelineChanged(timeline: androidx.media3.common.Timeline, reason: Int) {")
            .substringBefore("\n    }\n")
        assertTrue(timeline.contains("if (reason == Player.TIMELINE_CHANGE_REASON_PLAYLIST_CHANGED) timelineVersion++"))
        assertEquals("one writer of the counter", 1, Regex("""timelineVersion\+\+""").findAll(service).count())
        // The adversarial-round check itself stays: a changed version still drops the preload.
        assertTrue(engine.contains("timelineVersionUnchanged = secondaryTimelineVersion == timelineVersion,"))
        assertEquals("timeline", CrossfadePlanning.preloadDropReason("a", false, "a", false, true, false, 200_000L, 5_000L, false))
    }

    @Test
    fun `the next fade is armed at the end of the swap, after the stale jobs are cancelled`() {
        val begin = fn("internal fun MusicService.beginCrossfadeSwap(")
        val cancels = begin.indexOf("tailQuietRecheckJob = null")
        val arm = begin.lastIndexOf("scheduleCrossfade()")
        assertTrue(cancels in 0 until arm)
        assertTrue("it is the last statement", begin.substring(arm).trim() == "scheduleCrossfade()")
        // Review D1: and again once the fade is over, so a row-903 verdict that landed during the fade is applied.
        val swap = fn("internal fun MusicService.performCrossfadeSwap() {")
        val fin = swap.substringAfter("runCatching { cleanupCrossfade() }")
        assertTrue(fin.contains("if (isActive) runCatching { scheduleCrossfade() }"))
        // Row 903's own guard pin stays as it was.
        assertTrue(engine.contains("if (verdict && !isCrossfading) scheduleCrossfade()"))
    }

    @Test
    fun `one diagnosable line per transition, ids and numbers only`() {
        val begin = fn("internal fun MusicService.beginCrossfadeSwap(")
        val swapOk = begin.substringAfter("traceCrossfade(\n        \"swap-ok\",").substringBefore("\n    )\n")
        for (field in listOf("in=", "via=", "waitedMs=", "outLeftMs=", "durOutMs=", "durInMs=", "inBufMs=", "outSr=", "inSr=", "dj=")) {
            assertTrue(field, swapOk.contains(field))
        }
        assertTrue(swapOk.contains("id = fp?.currentMediaItem?.mediaId ?: \"?\","))
        assertEquals("a single swap-ok line", 1, Regex("""traceCrossfade\(\s*"swap-ok"""").findAll(engine).count())
        val schedule = fn("internal fun MusicService.scheduleCrossfade() {")
        assertTrue(schedule.contains("traceCrossfade(\"armed\", \"delayMs=\$delayMs preloadInMs=\$preloadDelay durMs=\${player.duration} hintMs=\$tailHint\")"))
        assertTrue("once per song and player", schedule.contains("if (armKey != lastArmedTraceKey) {"))
        assertTrue(schedule.contains("traceCrossfade(\"preload-drop\", \"why=\$dropReason tlReason=\$lastTimelineChangeReason toTriggerMs=\$toTriggerMs\")"))
        assertTrue(service.contains("Timber.tag(TAG).i(\"SPONSORBLOCK_SKIP id=%s fromMs=%d toMs=%d xfade=%d\", player.currentMediaItem?.mediaId, pos, safeTarget, if (isCrossfading) 1 else 0)"))
        // Rule 4: no metadata, no URL in the swap line.
        for (word in listOf("title", "artist", "metadata", "localConfiguration")) {
            assertFalse(word, swapOk.contains(word))
        }
    }
}
