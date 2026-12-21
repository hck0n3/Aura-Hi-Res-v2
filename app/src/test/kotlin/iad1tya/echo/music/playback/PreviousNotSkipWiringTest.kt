package iad1tya.echo.music.playback

import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Registry row 1902 (registro31): «Anterior» a second into a song counted as that song's early skip — its artist demoted in the
 * queue and, for a song the queue added, kept out of the next 30 days. Going back is read as a change of list by every learner.
 */
class PreviousNotSkipWiringTest {
    private val root: File = generateSequence(File("").absoluteFile) { it.parentFile }
        .first { File(it, "settings.gradle.kts").isFile }

    private val service = File(root, "app/src/main/kotlin/com/music/echo/playback/MusicService.kt").readText()

    @Test
    fun `going back to the song before teaches no skip`() {
        val transition = service.substringAfter("override fun onMediaItemTransition(").substringBefore("WaveSeekRuntime.onMediaItemTransition(")
        assertTrue(transition.contains("val learnReason = if (reason == Player.MEDIA_ITEM_TRANSITION_REASON_SEEK && wentBackFrom(previousMediaId)) {"))
        assertTrue(transition.contains("Player.MEDIA_ITEM_TRANSITION_REASON_PLAYLIST_CHANGED\n        } else reason"))
        assertTrue(transition.contains("if (learnAppMoved) Player.MEDIA_ITEM_TRANSITION_REASON_PLAYLIST_CHANGED else learnReason,"))
        assertTrue(transition.substringAfter("learnListening(").substringBefore("\n        )\n").contains("learnReason,"))
        assertTrue(transition.indexOf("val learnReason") < transition.indexOf("exactStyleOnTransition("))
        val back = service.substringAfter("private fun wentBackFrom(endedId: String?): Boolean {").substringBefore("\n    }\n")
        assertTrue(back.contains("idAt(player.nextMediaItemIndex) == endedId && idAt(player.previousMediaItemIndex) != endedId"))
    }

    @Test
    fun `undoing a held manual change points the learners back at the old song and forgives its skip on Anterior`() {
        val xf = File(root, "app/src/main/kotlin/com/music/echo/playback/ManualCrossfadeEngine.kt").readText()
        val back = xf.substringAfter("internal fun MusicService.revertManualCrossfade(why: String): Boolean {").substringBefore("\n}\n")
        assertTrue(back.contains("exactStyleOnTransition(item, Player.MEDIA_ITEM_TRANSITION_REASON_PLAYLIST_CHANGED)"))
        assertTrue(back.contains("learnListening(item, Player.MEDIA_ITEM_TRANSITION_REASON_PLAYLIST_CHANGED, allowed = false, appMovedOn = true)"))
        assertTrue(back.indexOf("currentPlayingMediaId = back.currentMediaItem?.mediaId") < back.indexOf("learnListening(item"))
        val forgive = back.substringAfter("if (why.startsWith(\"previous\") || why == \"song-before-queue\") {").substringBefore("\n    }\n")
        assertTrue(forgive.contains("exactStyle.quickSkips.forgive(artist)"))
        assertTrue(forgive.contains("ContinuationSkipMemory.forgive(this@revertManualCrossfade, key)"))
    }
}
