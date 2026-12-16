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
        crossfadeOn: Boolean = true,
        djOn: Boolean = true,
        fidelity: Boolean = false,
        video: Boolean = false,
        casting: Boolean = false,
        listenTogether: Boolean = false,
        remote: Boolean = false,
        crossfading: Boolean = false,
        audible: Boolean = true,
        worthFading: Boolean = true,
    ) = ManualDjTransition.shouldTransition(
        changesSong, crossfadeOn, djOn, fidelity, video, casting, listenTogether, remote, crossfading, audible, worthFading,
    )

    @Test
    fun `a manual change to another song transitions, every gate keeps today's behaviour`() {
        assertTrue(gate())
        assertFalse("restart of the same song", gate(changesSong = false))
        assertFalse("crossfade off: the DJ switch is not reachable", gate(crossfadeOn = false))
        assertFalse("«Transición DJ» off: plain fade-in", gate(djOn = false))
        assertFalse("row 902: Fidelity never fades", gate(fidelity = true))
        assertFalse(gate(video = true))
        assertFalse(gate(casting = true))
        assertFalse(gate(listenTogether = true))
        assertFalse(gate(remote = true))
        assertFalse("a running crossfade owns the volume", gate(crossfading = true))
        assertFalse("paused or buffering", gate(audible = false))
        assertFalse("muted", gate(worthFading = false))
    }

    @Test
    fun `short fade-out to silence, then the usual fade-in and a longer high-pass`() {
        assertTrue(ManualDjTransition.FADE_OUT_MS in 250L..500L)
        assertTrue(ManualDjTransition.FADE_IN_MS > ManualFadeIn.RAMP_MS)
        assertEquals(1f, ManualDjTransition.fadeOutGain(0L), 1e-6f)
        assertEquals(0f, ManualDjTransition.fadeOutGain(ManualDjTransition.FADE_OUT_MS), 1e-6f)
        var last = 1f
        var t = 0L
        while (t <= ManualDjTransition.FADE_OUT_MS) {
            val g = ManualDjTransition.fadeOutGain(t)
            assertTrue(g <= last)
            last = g
            t += ManualDjTransition.STEP_MS
        }
        assertEquals(1f, ManualDjTransition.lowPassProgress(ManualDjTransition.FADE_OUT_MS), 0f)
        // Never from silence (ManualFadeIn.FLOOR), full by the end of ManualFadeIn's ramp, full while the filter keeps opening.
        assertEquals(ManualFadeIn.stepGain(1), ManualDjTransition.fadeInGain(ManualDjTransition.STEP_MS), 1e-6f)
        assertEquals(1f, ManualDjTransition.fadeInGain(ManualFadeIn.RAMP_MS), 1e-6f)
        assertEquals(1f, ManualDjTransition.fadeInGain(ManualDjTransition.FADE_IN_MS), 1e-6f)
        assertEquals(1f, ManualDjTransition.highPassProgress(ManualDjTransition.FADE_IN_MS), 0f)
        assertTrue(ManualDjTransition.highPassProgress(ManualFadeIn.RAMP_MS) < 1f)
    }

    @Test
    fun `the pending skip runs only if nothing else changed the song meanwhile`() {
        assertTrue(ManualDjTransition.runsPendingChange(samePlayer = true, sameSong = true))
        assertFalse("a crossfade swapped players", ManualDjTransition.runsPendingChange(samePlayer = false, sameSong = true))
        assertFalse("another door changed the song", ManualDjTransition.runsPendingChange(samePlayer = true, sameSong = false))
    }

    @Test
    fun `one player, filters released, volume always given back`() {
        val engine = main("playback/ManualDjTransitionEngine.kt")
        assertFalse("no second player per skip (rule 7)", engine.contains("createExoPlayer"))
        assertTrue(engine.contains("crossfadeOn = crossfadeEnabled && !highPerformanceModeHint,"))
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
