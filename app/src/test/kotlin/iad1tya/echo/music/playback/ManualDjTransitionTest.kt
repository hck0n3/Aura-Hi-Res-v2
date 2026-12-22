package iad1tya.echo.music.playback

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Registry row 1307 (owner 2026-12-16: «QUE CUANDO CAMBIE DE CANCIÓN NO ENTRE DE GOLPE SINO QUE SIEMPRE HAGA LA
 * TRANSICIÓN DE DJ»): every manual change to another song gets a short «Transición DJ» on the same player. The timing
 * and the gates, and every door that changes the song by hand going through the one entry point.
 */
class ManualDjTransitionTest {
    private val root: File by lazy {
        generateSequence(File("").absoluteFile) { it.parentFile }
            .firstOrNull { File(it, "settings.gradle.kts").isFile } ?: error("repo root not found")
    }

    private fun main(path: String) =
        File(root, "app/src/main/kotlin/com/music/echo/$path").also { assertTrue("$path moved: update this test", it.isFile) }.readText()

    private fun gate(
        changesSong: Boolean = true,
        djOn: Boolean = true,
        fidelity: Boolean = false,
        video: Boolean = false,
        casting: Boolean = false,
        listenTogether: Boolean = false,
        remote: Boolean = false,
        crossfading: Boolean = false,
        worthFading: Boolean = true,
    ) = ManualDjTransition.shouldTransition(
        changesSong, djOn, fidelity, video, casting, listenTogether, remote, crossfading, worthFading,
    )

    @Test
    fun `a manual change to another song transitions, every gate keeps today's behaviour`() {
        assertTrue(gate())
        assertFalse("restart of the same song", gate(changesSong = false))
        assertFalse("«Transición DJ» off: plain fade-in", gate(djOn = false))
        assertFalse("row 902: Fidelity never fades", gate(fidelity = true))
        assertFalse(gate(video = true))
        assertFalse(gate(casting = true))
        assertFalse(gate(listenTogether = true))
        assertFalse(gate(remote = true))
        assertFalse("a running crossfade owns the volume", gate(crossfading = true))
        // Row 1360 (owner order, beta 2.0.76-beta1): a paused or loading song still gets the fade-in, only no fade-out.
        assertTrue(ManualDjTransition.fadesOut(audible = true))
        assertFalse(ManualDjTransition.fadesOut(audible = false))
        assertFalse("muted", gate(worthFading = false))
    }

    @Test
    fun `row 1360 - the volume holds while the sink plays out the unfiltered audio, then fades as the low-pass is heard`() {
        // media3 1.11.1 default PCM AudioTrack buffer: what is heard was filtered this long before.
        assertEquals(500L, ManualDjTransition.SINK_LATENCY_MS)
        assertTrue("the heard fade-out is longer than the old 350 ms", ManualDjTransition.FADE_OUT_MS > 350L)
        assertEquals(ManualDjTransition.SINK_LATENCY_MS + ManualDjTransition.FADE_OUT_MS, ManualDjTransition.OUT_TOTAL_MS)
        assertEquals(1f, ManualDjTransition.fadeOutGain(0L), 1e-6f)
        assertEquals("held while the sink drains", 1f, ManualDjTransition.fadeOutGain(ManualDjTransition.SINK_LATENCY_MS), 1e-6f)
        assertEquals(0f, ManualDjTransition.fadeOutGain(ManualDjTransition.OUT_TOTAL_MS), 1e-6f)
        // The low-pass heard at a moment is the one set SINK_LATENCY_MS earlier: it tracks the heard volume fade.
        val half = ManualDjTransition.SINK_LATENCY_MS + ManualDjTransition.FADE_OUT_MS / 2
        assertEquals(0.5f, ManualDjTransition.lowPassProgress(half - ManualDjTransition.SINK_LATENCY_MS), 1e-6f)
        assertTrue(ManualDjTransition.fadeOutGain(half) in 0.6f..0.8f)
        var last = 1f
        var t = 0L
        while (t <= ManualDjTransition.OUT_TOTAL_MS) {
            val g = ManualDjTransition.fadeOutGain(t)
            assertTrue(g <= last)
            last = g
            t += ManualDjTransition.STEP_MS
        }
        assertEquals(1f, ManualDjTransition.lowPassProgress(ManualDjTransition.FADE_OUT_MS), 0f)
        // Row 1360: the new song rises from silence (not from ManualFadeIn's −12 dB step), over longer than the old ramp.
        assertTrue(ManualDjTransition.FADE_IN_MS > ManualFadeIn.RAMP_MS)
        assertTrue(ManualDjTransition.fadeInGain(ManualDjTransition.STEP_MS) < ManualFadeIn.FLOOR)
        assertTrue(ManualDjTransition.fadeInGain(ManualFadeIn.RAMP_MS) < 1f)
        assertEquals(1f, ManualDjTransition.fadeInGain(ManualDjTransition.FADE_IN_MS), 1e-6f)
        assertEquals(1f, ManualDjTransition.highPassProgress(ManualDjTransition.FADE_IN_MS), 0f)
        assertTrue(ManualDjTransition.highPassProgress(ManualFadeIn.RAMP_MS) < 1f)
    }

    @Test
    fun `the pending skip runs only if nothing else changed the song meanwhile`() {
        assertTrue(ManualDjTransition.runsPendingChange(samePlayer = true, sameSong = true))
        assertFalse("a crossfade swapped players", ManualDjTransition.runsPendingChange(samePlayer = false, sameSong = true))
        assertFalse("another door changed the song", ManualDjTransition.runsPendingChange(samePlayer = true, sameSong = false))
        // Row 1361: a list the user started always starts.
        assertTrue(ManualDjTransition.runsPendingChange(samePlayer = false, sameSong = false, newQueue = true))
    }

    @Test
    fun `one player, filters released, volume always given back`() {
        val engine = main("playback/ManualDjTransitionEngine.kt")
        // Row 1500 (owner order, 2.0.76-beta2): the two-player overlap lives in ManualCrossfadeEngine.kt; this one-player
        // engine still builds none (ManualCrossfadeGuardTest pins the overlap).
        assertFalse("the one-player DJ change builds no player", engine.contains("createExoPlayer"))
        // Row 1360: only the user's DJ switch, not «Transición suave» / «Alto rendimiento» / «Ahorro de datos».
        assertFalse(engine.contains("crossfadeEnabled"))
        assertFalse(engine.contains("highPerformanceModeHint"))
        assertTrue(engine.contains("djOn = crossfadeDjHint,"))
        assertTrue(engine.contains("fidelity = fidelityModeHint,"))
        assertTrue(engine.contains("crossfading = isCrossfading,"))
        assertTrue("a newer change commits the pending one first", engine.contains("if (commitPendingManualChange()) return false"))
        val fin = engine.substringAfter("} finally {").substringBefore("manualDjJob = self")
        assertTrue(fin.contains("if (current && !isCrossfading) filter?.stop()"))
        assertTrue(fin.contains("ManualFadeIn.finalVolume("))
        assertTrue("the sleep timer and the plain fade-in leave it alone", engine.contains("manualFadeInJob = self"))
        // The new song starts high-passed from its first sample: the filter is set before the seek's flush.
        val run = engine.substringAfter("private fun MusicService.runManualChange(")
        assertTrue(run.indexOf("FilterType.HIGH_PASS") in 0 until run.indexOf("action()"))
        val fade = main("playback/CrossfadeEngine.kt").substringAfter("internal fun MusicService.fadeInOnManualChange() {")
        assertTrue(fade.trimStart().startsWith("if (manualDjJob?.isActive == true) return"))
    }

    @Test
    fun `rows 1340-1344 - silent until the new song loads, decisions after the pending skip, no crossfade on top, queue row by identity`() {
        // 1340: the fade-in waits far longer than ManualFadeIn's 1.2 s, silent, so an unbuffered song never starts at 100 %.
        assertTrue(ManualDjTransition.MAX_LOAD_WAIT_MS > ManualFadeIn.MAX_SILENT_WAIT_MS)
        assertTrue(ManualDjTransition.keepsWaitingForSong(waitedMs = ManualFadeIn.MAX_SILENT_WAIT_MS, audible = false))
        assertFalse(ManualDjTransition.keepsWaitingForSong(waitedMs = 0L, audible = true))
        assertFalse(ManualDjTransition.keepsWaitingForSong(waitedMs = ManualDjTransition.MAX_LOAD_WAIT_MS, audible = false))
        val engine = main("playback/ManualDjTransitionEngine.kt")
        assertTrue(engine.contains("ManualDjTransition.keepsWaitingForSong("))
        assertFalse(engine.contains("ManualFadeIn.shouldKeepWaiting("))
        // 1341: next / previous decide after a pending skip ran.
        assertTrue(engine.contains("internal fun MusicService.commitPendingManualChange(): Boolean"))
        val next = main("playback/PlayerConnection.kt").substringAfter("fun seekToNextOrStartRadio() {")
        assertTrue(next.indexOf("service.commitPendingManualChange()") in 0 until next.indexOf("if (player.hasNextMediaItem())"))
        val service = main("playback/MusicService.kt")
        assertTrue(service.substringAfter("fun seekToSongBeforeQueue(restartsPastThreshold: Boolean): Boolean {").trimStart()
            .startsWith("commitPendingManualChange()"))
        val sync = main("devicesync/DeviceSyncEngine.kt").substringAfter("\"next\" -> onMain {")
        assertTrue(sync.indexOf("service.commitPendingManualChange()") in 0 until sync.indexOf("p.hasNextMediaItem()"))
        // 1342: no crossfade starts while a manual skip is fading the song out.
        val crossfade = main("playback/CrossfadeEngine.kt")
        assertTrue(crossfade.substringAfter("internal fun MusicService.startCrossfade() {").contains("if (manualDjPending != null) return"))
        assertTrue(crossfade.substringAfter("internal fun MusicService.beginCrossfadeSwap(").substringBefore("performCrossfadeSwap()")
            .contains("if (manualDjPending != null) return"))
        // 1343: the queue row is found again by its window uid when the skip runs.
        val row = engine.substringAfter("internal fun MusicService.seekToItemManually(index: Int) {").substringBefore("/**")
        assertTrue(row.contains(".uid == tapped"))
        assertFalse(row.contains("player.seekToDefaultPosition(index)"))
        // 1344: «No me gusta» (here and synced) skips through the same entry.
        val dislike = service.substringAfter("fun dislikeCurrentSong() {").substringBefore("fun toggleDislikeCurrentSong()")
        assertTrue(dislike.contains("seekToNextSongManually()"))
        assertFalse(dislike.contains("player.seekToNext()"))
        val synced = service.substringAfter("private fun watchSyncedDislikes() {").substringBefore("fun toggleStartRadio()")
        assertTrue(synced.contains("if (skipCurrent) seekToNextSongManually()"))
    }

    @Test
    fun `rows 1360-1361 - a paused song only gets the fade-in, a new list from a screen gets the transition and loads first`() {
        val engine = main("playback/ManualDjTransitionEngine.kt")
        val entry = engine.substringAfter("internal fun MusicService.tryManualDjChange(").substringBefore("lateinit var self: Job")
        assertTrue(entry.contains("if (fadesOut) {\n        manualDjPending = action\n    } else {"))
        assertTrue("silent before the change runs at once", entry.indexOf("p.volume = 0f") in 0 until entry.indexOf("runManualChange(action)"))
        assertTrue(engine.contains("ManualDjTransition.keepsWaitingForQueue(waitedMs = waited, landed = landed())"))
        assertTrue(engine.contains("newQueue = newQueue,"))
        val queue = engine.substringAfter("internal fun MusicService.playQueueManually(queue: Queue, playWhenReady: Boolean = true) {").substringBefore("\n}\n")
        assertTrue(queue.contains("newQueue = true,"))
        assertTrue(queue.contains("landed = { queue.preloadItem != null || initialLoadPendingGeneration != generation },"))
        assertTrue(queue.indexOf("playQueue(queue, playWhenReady = playWhenReady && !(playingAtTap && !player.playWhenReady))") in 0 until queue.indexOf("generation = queueGeneration"))
        val connection = main("playback/PlayerConnection.kt").substringAfter("fun playQueue(queue: Queue, playWhenReady: Boolean = true) {").substringBefore("\n    }\n")
        assertTrue(connection.contains("service.playQueueManually(queue, playWhenReady) // row 1361"))
        assertFalse(connection.contains("service.playQueue(queue)"))
        assertTrue(ManualDjTransition.keepsWaitingForQueue(waitedMs = 0L, landed = false))
        assertFalse(ManualDjTransition.keepsWaitingForQueue(waitedMs = 0L, landed = true))
        assertFalse(ManualDjTransition.keepsWaitingForQueue(waitedMs = ManualDjTransition.MAX_LOAD_WAIT_MS, landed = false))
    }

    @Test
    fun `every manual door goes through the entry point`() {
        val connection = main("playback/PlayerConnection.kt")
        assertTrue(connection.contains("service.seekToNextSongManually() // row 1307"))
        assertTrue(connection.contains("if (!songBeforeQueue) service.seekToPreviousSongManually() // row 1307"))
        assertTrue(connection.contains("service.seekToPreviousItemManually() // row 1307"))
        val service = main("playback/MusicService.kt")
        assertTrue(service.contains("if (!routeWidgetTransport(ExternalTransportPolicy.Kind.NEXT)) seekToNextSongManually() // row 1307"))
        assertTrue(service.contains("if (!routeWidgetTransport(ExternalTransportPolicy.Kind.PREVIOUS)) seekToPreviousSongManually() // row 1307"))
        assertTrue(service.contains("manualSongChange({ true }) { player.seekToDefaultPosition(0) } // row 1307"))
        val cb = main("playback/MediaLibrarySessionCallback.kt").substringAfter("override fun onPlayerCommandRequest(")
        val door = cb.indexOf("service.tryExternalManualDjChange(playerCommand)")
        assertTrue("after the remote / guest routing and row 988", door > cb.indexOf("service.seekToSongBeforeQueue("))
        assertTrue(door < cb.indexOf("if (PHANTOM_PLAY_VETO_ENABLED &&"))
        val queue = main("ui/newui/AuraQueue.kt")
        assertTrue(queue.contains("playerConnection.service.seekToItemManually(window.firstPeriodIndex) // row 1307"))
        for (path in listOf("ui/newui/AuraShell.kt", "ui/screens/ambient/AmbientModeScreen.kt")) {
            assertFalse(path, main(path).contains("nextOrLocal { playerConnection.player.seekToNext() }"))
        }
        assertTrue(main("devicesync/DeviceSyncEngine.kt").contains("service.seekToNextSongManually() else armPendingNext(p)"))
    }
}
