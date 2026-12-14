package iad1tya.echo.music.playback

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Row 1260 — «Algunas canciones en la transición estilo DJ tienen un mínimo espacio de silencio, no todas». Source
 * guard for the four causes: the tail memory is kept on disk, the true-silence tier gets its own near-end window
 * (row 208's quiet tier is not touched), a rebuffer of the incoming no longer pauses the outgoing, a SOURCE_UPDATE no
 * longer throws the preloaded incoming away, the next fade is armed at the swap, and each transition leaves one
 * diagnosable line (ids and numbers only).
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
    fun `the tail memory is written when it changes and loaded once at start`() {
        val store = fn("internal fun MusicService.storeTailHint(")
        assertTrue(store.contains("tailSilenceHintMs.remove(mediaId) != null"))
        assertTrue(store.contains("tailSilenceHintMs.put(mediaId, hintMs) != hintMs"))
        assertTrue(store.contains("if (changed) persistTailSilenceHints()"))
        assertTrue("same bound as before", store.contains("if (tailSilenceHintMs.size > 400) tailSilenceHintMs.clear()"))
        val persist = fn("internal fun MusicService.persistTailSilenceHints() {")
        assertTrue("never over the saved memory before it is loaded", persist.contains("if (!tailSilenceHintsLoaded) return"))
        assertTrue(persist.contains("scope.launch(tailSilenceHintWriteDispatcher)"))
        assertTrue(service.contains("internal val tailSilenceHintWriteDispatcher = Dispatchers.IO.limitedParallelism(1)"))
        val load = fn("internal fun MusicService.loadTailSilenceHints() {")
        assertTrue(load.contains("withContext(Dispatchers.IO)"))
        assertTrue("a value learnt live wins", load.contains("tailSilenceHintMs.putIfAbsent(id, ms)"))
        assertTrue(service.contains("loadPersistedSongUrlCache()\n        loadTailSilenceHints() // row 1260"))
    }

    @Test
    fun `the silence tier gets 1_5s inside the last fade plus 6s, re-armed on every schedule`() {
        assertEquals(6_000L, CrossfadePlanning.SILENCE_TIER_EXTRA_WINDOW_MS)
        assertEquals(1_500L, CrossfadePlanning.SILENCE_TIER_NEAR_END_MIN_MS)
        val detector = source("app/src/main/kotlin/com/music/echo/playback/audio/SilenceDetectorAudioProcessor.kt")
        assertTrue("the default run is unchanged", detector.contains("const val DEFAULT_TAIL_MIN_SILENCE_US = 3_500_000L"))
        assertTrue(detector.contains("var tailMinSilenceDurationUs: Long = DEFAULT_TAIL_MIN_SILENCE_US"))
        val schedule = fn("internal fun MusicService.scheduleCrossfade() {")
        val reset = schedule.indexOf("it.tailMinSilenceDurationUs = SilenceDetectorAudioProcessor.DEFAULT_TAIL_MIN_SILENCE_US")
        val lower = schedule.indexOf("proc.tailMinSilenceDurationUs = nearEndThresholdUs")
        assertTrue("reset first, lowered only in the window", reset in 0 until lower)
        assertTrue(schedule.contains("crossfadeTailArmJob = scope.launch {\n            delay(windowDelayMs)"))
        assertTrue(schedule.contains("if (proc.isCurrentlySilent()) onTailSilenceDetected()"))
        // A shorter near-end run fires but is never learnt into the (persisted) tail memory.
        val handler = fn("internal fun MusicService.onTailSilenceDetected() {")
        assertTrue(handler.contains("if (silentNow && proc.silenceDurationUs() >= SilenceDetectorAudioProcessor.DEFAULT_TAIL_MIN_SILENCE_US) {"))
        // Row 208 untouched: the quiet tier still only fires inside the fade window.
        assertEquals(0L, CrossfadePlanning.QUIET_TIER_EXTRA_WINDOW_MS)
    }

    @Test
    fun `a rebuffer of the incoming does not pause the outgoing, a real pause still does`() {
        val swap = fn("internal fun MusicService.performCrossfadeSwap() {")
        val listener = swap.substringAfter("player.addListener(object : Player.Listener {").substringBefore("    })")
        assertTrue(listener.contains("} else if (!CrossfadePlanning.isTransientIncomingStall("))
        assertTrue(listener.contains("playWhenReady = player.playWhenReady,"))
        assertTrue(listener.contains("suppressed = player.playbackSuppressionReason != Player.PLAYBACK_SUPPRESSION_REASON_NONE,"))
        val pause = listener.indexOf("fadingPlayer?.pause()")
        assertTrue(pause > listener.indexOf("isTransientIncomingStall("))
        assertTrue("resumes only what it paused", listener.contains("if (outPausedAtMs != 0L) {\n                        fadingPlayer?.play()"))
        assertTrue(listener.contains("traceCrossfade(\"out-paused-by-in\", \"state=\${player.playbackState} pwr="))
        assertTrue(listener.contains("traceCrossfade(\"out-resumed\", \"pausedMs="))
        assertTrue("still detaches after the fade", listener.contains("player.removeListener(this)"))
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
