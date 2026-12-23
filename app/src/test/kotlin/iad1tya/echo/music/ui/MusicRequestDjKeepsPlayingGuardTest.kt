package iad1tya.echo.music.ui

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Registry row 2102 (owner 2026-12-23: «cuando utilizo pedir música y la transición de DJ está activada y le doy Play en buscar me
 * pausa la música; cuando esté la transición DJ nada la tiene que pausar hasta que haga la transición de lo que viene»). Pedir
 * música paused the song while it searched (row 471), so the list then came in over silence and the DJ mix (rows 1361, 1500)
 * had no song to mix out of. With the DJ transition on, the song goes on and the list comes in with the mix; with it off, row
 * 471's pause stays.
 */
class MusicRequestDjKeepsPlayingGuardTest {
    private val root: File by lazy {
        generateSequence(File("").absoluteFile) { it.parentFile }
            .firstOrNull { File(it, "settings.gradle.kts").isFile } ?: error("repo root not found")
    }

    private fun main(path: String) =
        File(root, "app/src/main/kotlin/com/music/echo/$path").also { assertTrue("$path se movió", it.isFile) }.readText()

    @Test
    fun `with the DJ transition on, the search does not pause what plays and the list comes in with the mix`() {
        val ui = main("ui/newui/AuraMusicRequest.kt")
        val card = ui.substringAfter("fun AuraMusicRequestCard(").substringBefore("private fun AuraMusicRequestSheet(")
        assertTrue(card.contains("(searching && playerConnection.service.newListMixesIn())"))
        // The keep decision is the one gate in front of the pause (row 471 stays for the DJ transition off).
        val keep = card.substringAfter("val keepCurrent = ").substringBefore("\n    LaunchedEffect(searching) {")
        assertTrue(keep, keep.contains("== true ||\n        (searching && playerConnection.service.newListMixesIn())"))
        assertTrue(card.contains("LaunchedEffect(searching) {\n        if (searching && !keepCurrent) {"))
        assertEquals(1, Regex("""playerConnection\.player\.pause\(\)""").findAll(card).count())
        // The list starts playing through the door that mixes it in over the song that sounds.
        assertTrue(card.contains("playerConnection.playQueue(queue, playWhenReady = current == null || playerConnection.player.playWhenReady)"))
        assertTrue(main("playback/PlayerConnection.kt").contains("service.playQueueManually(queue, playWhenReady) // row 1361"))
    }

    @Test
    fun `the DJ check is the same one a new list is mixed in by`() {
        val engine = main("playback/ManualDjTransitionEngine.kt")
        val fn = engine.substringAfter("internal fun MusicService.newListMixesIn(): Boolean = ManualDjTransition.shouldTransition(").substringBefore("\n)\n")
        for (part in listOf(
            "changesSong = player.mediaItemCount > 0,",
            "djOn = crossfadeDjHint,",
            "fidelity = fidelityModeHint,",
            "video = _videoMode.value,",
            "casting = castConnectionHandler?.isCasting?.value == true,",
            "listenTogether = inListenRoom,",
            "remote = iad1tya.echo.music.devicesync.RemotePlayback.active,",
            "crossfading = false,",
            "worthFading = playerVolumeInitialized && ManualFadeIn.worthFading(isMuted.value, playerVolume.value),",
        )) assertTrue(part, fn.contains(part))
        // playQueueManually: a new list while the song sounds overlaps the two players (rows 1500/1501).
        val play = engine.substringAfter("internal fun MusicService.playQueueManually(").substringBefore("\n}\n")
        assertTrue(play.contains("newQueue = true,"))
    }
}
