package iad1tya.echo.music.playback

import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Registry row 1500 (owner, 2.0.76-beta2, crossfade 6 s + «Transición DJ»: «Siempre hay cortes cuando cambio de una canción a
 * otra … solo la cambie si ya tiene algo precargado, para que la transición se cumpla como algo que nunca se acaba»): a manual
 * change while a song sounds keeps that song playing on its player while the new one loads on a second one (the natural
 * crossfade's), and the DJ crossfade runs once the new song sounds. Gates, the hold, and the wiring that keeps the manual
 * bookkeeping on media3's own SEEK / PLAYLIST_CHANGED transition.
 */
class ManualCrossfadeGuardTest {
    private val root: File by lazy {
        generateSequence(File("").absoluteFile) { it.parentFile }
            .firstOrNull { File(it, "settings.gradle.kts").isFile } ?: error("repo root not found")
    }

    private fun main(path: String) =
        File(root, "app/src/main/kotlin/com/music/echo/$path").also { assertTrue("$path moved: update this test", it.isFile) }.readText()

    private fun gate(
        audible: Boolean = true,
        crossfadeOn: Boolean = true,
        highPerformance: Boolean = false,
        online: Boolean = true,
        manualFadeRunning: Boolean = false,
        songAtOnce: Boolean = true,
    ) = ManualDjTransition.overlapsPlayers(audible, crossfadeOn, highPerformance, online, manualFadeRunning, songAtOnce)

    @Test
    fun `two players only when a song sounds and the crossfade can run, else the one-player change of row 1360`() {
        assertTrue(gate())
        assertFalse("paused or loading: nothing to keep playing", gate(audible = false))
        assertFalse("«Transición suave» off (also under «Ahorro de datos»)", gate(crossfadeOn = false))
        assertFalse("«Alto rendimiento»: one decoder", gate(highPerformance = true))
        assertFalse("offline: as before", gate(online = false))
        assertFalse("a one-player DJ change still owns the volume", gate(manualFadeRunning = true))
        assertFalse("a new list without its song at once loads first (row 1361)", gate(songAtOnce = false))
    }

    @Test
    fun `the old song is held until the new one sounds, an idle new song still meant to play does not pause it`() {
        assertFalse(ManualDjTransition.releasesHeldOutgoing(incomingPlayedMs = 0L, heldMs = 5_000L))
        assertTrue(ManualDjTransition.releasesHeldOutgoing(incomingPlayedMs = 40L, heldMs = 200L))
        assertTrue("a wait nobody will finish ends", ManualDjTransition.releasesHeldOutgoing(0L, ManualDjTransition.MAX_LOAD_WAIT_MS))
        assertTrue(ManualDjTransition.holdsThroughIncomingIdle(held = true, playWhenReady = true, playbackState = ManualDjTransition.STATE_IDLE))
        assertFalse("a real pause pauses both", ManualDjTransition.holdsThroughIncomingIdle(true, false, ManualDjTransition.STATE_IDLE))
        assertFalse("not held: the natural crossfade as before", ManualDjTransition.holdsThroughIncomingIdle(false, true, ManualDjTransition.STATE_IDLE))
        assertFalse(ManualDjTransition.holdsThroughIncomingIdle(true, true, 4 /* STATE_ENDED */))
    }

    @Test
    fun `the entry tries the overlap only for a song that sounds, before the one-player fade`() {
        val engine = main("playback/ManualDjTransitionEngine.kt")
        val entry = engine.substringAfter("internal fun MusicService.tryManualDjChange(").substringBefore("lateinit var self: Job")
        val overlap = entry.indexOf("if (fadesOut && tryManualCrossfade(newQueue = newQueue, songAtOnce = songAtOnce, action = action)) return true")
        assertTrue(overlap > entry.indexOf("val fadesOut = ManualDjTransition.fadesOut("))
        assertTrue(overlap < entry.indexOf("manualDjJob?.cancel()"))
        assertTrue("after every gate of row 1307", overlap > entry.indexOf("if (!allowed) return false"))
        val queue = engine.substringAfter("internal fun MusicService.playQueueManually(queue: Queue) {").substringBefore("\n}\n")
        assertTrue(queue.contains("songAtOnce = queue.preloadItem != null,"))
        // The copy has the same order but other window uids: a queue row falls back to its index only there.
        val row = engine.substringAfter("internal fun MusicService.seekToItemManually(index: Int) {").substringBefore("/**")
        assertTrue(row.contains("?: index.takeIf { player !== tappedOn && isCrossfading && it in 0 until timeline.windowCount }"))
    }

    @Test
    fun `the change runs on the new live player, so media3 reports it to the service as the manual change it is`() {
        val xf = main("playback/ManualCrossfadeEngine.kt")
        val entry = xf.substringAfter("internal fun MusicService.tryManualCrossfade(").substringBefore("\n}\n")
        assertTrue(entry.contains("crossfadeOn = crossfadeEnabled,"))
        assertTrue(entry.contains("highPerformance = highPerformanceModeHint,"))
        assertTrue(entry.contains("MemoryReport.REARM_PERCENT"))
        assertTrue(entry.contains("teardownInstantVideoSwap(\"manual crossfade preparing\")"))
        val hold = entry.indexOf("manualCrossfadeHold = true")
        val swap = entry.indexOf("performCrossfadeSwap()")
        val act = entry.indexOf("runCatching { action() }")
        assertTrue(entry.indexOf("secondaryPlayer = incoming") in 0 until hold)
        assertTrue(hold in 0 until swap)
        assertTrue("the change after the service listens to the new player", swap in 0 until act)
        assertTrue("a skip loads what it landed on; a new list prepares itself",
            entry.indexOf("if (!newQueue && player === incoming && incoming.playbackState == Player.STATE_IDLE && incoming.mediaItemCount > 0) incoming.prepare()") > act)
        // The new player is a copy at the song and position that play now, not prepared, meant to play.
        val build = xf.substringAfter("private fun MusicService.buildManualIncomingPlayer(out: ExoPlayer): ExoPlayer {")
        assertTrue(build.contains("sec.setMediaItems(items, out.currentMediaItemIndex, out.currentPosition)"))
        assertTrue(build.contains("sec.volume = 0f"))
        assertTrue(build.contains("sec.playWhenReady = true"))
        assertFalse("nothing loads before the change", build.contains("prepare()"))
        assertFalse("never registered on the service before the swap", build.contains("addListener"))
        assertTrue(build.contains("djUserPlaybackParameters(out.playbackParameters)"))
    }

    @Test
    fun `the swap holds the old song, unfiltered, until the new one sounds, and the natural crossfade is unchanged`() {
        val engine = main("playback/CrossfadeEngine.kt")
        val swap = engine.substringAfter("internal fun MusicService.performCrossfadeSwap() {")
        assertTrue(swap.contains("var outHeld = manualCrossfadeHold\n    manualCrossfadeHold = false"))
        assertTrue(swap.contains("if (fp?.isPlaying == true && !outHeld) outElapsed += dt"))
        assertTrue(swap.contains("if (outHeld && ManualDjTransition.releasesHeldOutgoing(incomingPlayedMs = inElapsed, heldMs = safety)) {"))
        assertTrue(swap.contains(") && !ManualDjTransition.holdsThroughIncomingIdle(outHeld, player.playWhenReady, player.playbackState) // row 1500"))
        assertTrue("the change's own transition does not end the incoming sweep", swap.contains("if (djInReleased || outHeld) return"))
        // The natural crossfade never sets the flag.
        assertFalse(engine.contains("manualCrossfadeHold = true"))
        assertTrue(main("playback/MusicService.kt").contains("internal var manualCrossfadeHold = false"))
    }
}
