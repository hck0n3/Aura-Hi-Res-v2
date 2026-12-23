package iad1tya.echo.music.playback

import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Registry row 2201 (owner 2026-12-23: «cuando esté la transición DJ nada la tiene que pausar hasta que haga la transición de lo que
 * viene»): a list asked for by voice (Assistant, Android Auto) or picked on another device replaced the queue at once through media3,
 * cutting the song that sounded. With «Transición DJ» on and a song sounding, the service now mixes it in through the same door as a
 * list started in the app, and media3 is told to leave it alone.
 */
class ExternalQueueDjMixGuardTest {
    private val root: File = generateSequence(File("").absoluteFile) { it.parentFile }.first { File(it, "settings.gradle.kts").isFile }

    private fun main(path: String) = File(root, "app/src/main/kotlin/com/music/echo/$path").readText()

    @Test
    fun `an external list over a sounding song comes in through the DJ door, adopted right before it is set`() {
        val engine = main("playback/ManualDjTransitionEngine.kt")
        val fn = engine.substringAfter("internal fun MusicService.mixExternalQueueIn(").substringBefore("\n}\n")
        // Only where a list from the app would be mixed in too, and only over a song that sounds.
        assertTrue(fn.contains("if (!newListMixesIn() || !ManualFadeIn.audible(ready = player.playbackState == Player.STATE_READY, playWhenReady = player.playWhenReady)) {\n        return false"))
        assertTrue(fn.contains("manualSongChange(changesSong = { player.mediaItemCount > 0 }, newQueue = true) {"))
        val action = fn.substringAfter("newQueue = true) {")
        // The adoption (adoptExternalQueue) and then what media3 would have done, on the player that holds the change.
        assertTrue(action.indexOf("adopt()") in 0 until action.indexOf(".setMediaItems("))
        assertTrue(action.contains("val p = player"))
        assertTrue(action.contains("if (startIndex == C.INDEX_UNSET) p.setMediaItems(items, true) else p.setMediaItems(items, startIndex, startPositionMs)"))
        assertTrue(action.contains("if (p.playbackState == Player.STATE_IDLE) p.prepare() else if (p.playbackState == Player.STATE_ENDED) p.seekToDefaultPosition()"))
        assertTrue(action.indexOf("val pausedMeanwhile = !p.playWhenReady") in 0 until action.indexOf(".setMediaItems("))
        assertTrue(action.contains("if (!pausedMeanwhile) p.play()"))
        assertTrue(action.contains("manualHold?.takeIf { it.incoming === p }?.undoable = false"))
        val revert = main("playback/ManualCrossfadeEngine.kt").substringAfter("internal fun MusicService.revertManualCrossfade(why: String): Boolean {")
        assertTrue(revert.substringBefore("manualHold = null").contains("if (!hold.undoable) return false // row 2201"))
        assertTrue(fn.indexOf("return true") > fn.indexOf("manualSongChange("))
    }

    @Test
    fun `media3 does not set a list the DJ transition already took, and sets every other one as before`() {
        val cb = main("playback/MediaLibrarySessionCallback.kt")
        val set = cb.substringAfter("override fun onSetMediaItems(").substringBefore("private fun drawableUri(")
        val mix = set.indexOf("mixedIn = service.mixExternalQueueIn(resolved.mediaItems, resolved.startIndex, resolved.startPositionMs, adopt)")
        assertTrue(mix > set.indexOf("val adopt = { service.adoptExternalQueue("))
        assertTrue(set.indexOf("if (!mixedIn) adopt()") > mix)
        // A cancelled future: media3's legacy stub ignores it (handleMediaRequest's onFailure does nothing), its own stub reports «skipped».
        val cancel = set.indexOf("if (mixedIn) throw java.util.concurrent.CancellationException(")
        assertTrue(cancel > mix && cancel < set.indexOf("RemotePlayback.grantLocalStart()"))
    }
}
