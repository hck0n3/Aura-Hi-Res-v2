package iad1tya.echo.music.ui.tv

import java.io.File
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Owner 2026-12-08 («a los 5 segundos se oculte todo y quede el mini reproductor animado con el título; al pulsar el mando vuelve a
 * aparecer todo»): the video chrome of the TV player.
 */
class TvVideoChromeTest {

    private val root: File = generateSequence(File("").absoluteFile) { it.parentFile }
        .firstOrNull { File(it, "settings.gradle.kts").isFile } ?: error("repo root not found")

    private fun main(path: String) = File(root, "app/src/main/kotlin/com/music/echo/$path").readText()

    @After
    fun tearDown() = TvVideoChrome.reset()

    @Test
    fun `it hides only over a playing video with nothing on top, the player open`() {
        assertTrue(tvVideoChromeArmed(videoShown = true, playing = true, playerOpen = true, overlayOpen = false))
        assertFalse(tvVideoChromeArmed(videoShown = false, playing = true, playerOpen = true, overlayOpen = false))
        assertFalse(tvVideoChromeArmed(videoShown = true, playing = false, playerOpen = true, overlayOpen = false))
        assertFalse(tvVideoChromeArmed(videoShown = true, playing = true, playerOpen = false, overlayOpen = false))
        assertFalse(tvVideoChromeArmed(videoShown = true, playing = true, playerOpen = true, overlayOpen = true))
        assertFalse("a tap could not bring it back", tvVideoChromeArmed(true, true, true, overlayOpen = false, touchscreen = true))
    }

    @Test
    fun `a held key does nothing more than the first press, and play-pause still pauses`() {
        val right = 22 // KEYCODE_DPAD_RIGHT
        TvVideoChrome.hidden = true
        assertTrue(TvVideoChrome.onKey(right, down = true))
        assertTrue("its auto-repeats are swallowed too", TvVideoChrome.onKey(right, down = true, repeat = true))
        assertTrue(TvVideoChrome.onKey(right, down = false))
        val playPause = 85 // KEYCODE_MEDIA_PLAY_PAUSE
        TvVideoChrome.hidden = true
        assertFalse("shown, and the key still does its job", TvVideoChrome.onKey(playPause, down = true))
        assertFalse(TvVideoChrome.hidden)
        assertFalse(TvVideoChrome.onKey(playPause, down = false))
    }

    @Test
    fun `the first key only brings the chrome back, press and release, and the next ones act`() {
        val ok = 23 // KEYCODE_DPAD_CENTER
        val before = TvVideoChrome.presses.intValue
        TvVideoChrome.hidden = true
        assertTrue("the press that shows is consumed", TvVideoChrome.onKey(ok, down = true))
        assertFalse(TvVideoChrome.hidden)
        assertTrue("and its release", TvVideoChrome.onKey(ok, down = false))
        assertFalse("the next press reaches the button", TvVideoChrome.onKey(ok, down = true))
        assertFalse(TvVideoChrome.onKey(ok, down = false))
        assertEquals("every press restarts the wait", before + 2, TvVideoChrome.presses.intValue)
    }

    @Test
    fun `the wait is 5 seconds, the controls are only faded, and both the player and the bar see the keys`() {
        assertEquals(5_000L, TvVideoChrome.HIDE_AFTER_MS)
        val player = main("ui/tv/TvNowPlaying.kt")
        assertTrue(player.contains(".tvVideoChromeKeys()"))
        assertTrue(player.contains("if (TvVideoChrome.hidden) BackHandler { TvVideoChrome.show() }"))
        assertTrue(player.contains(".graphicsLayer { alpha = chromeAlpha.value }"))
        assertFalse("never a per-frame loop", player.contains("while (TvVideoChrome"))
        val shell = main("ui/tv/TvShell.kt")
        assertTrue(shell.contains("modifier = Modifier.tvVideoChromeKeys()"))
        // Owner 2026-12-17: the chip reads the same with the player open or the video controls hidden.
        assertTrue(shell.contains("TvNowPlayingChip(onClick = onNowPlayingClick)"))
        assertTrue("«Suscripción Pro» over the player keeps it", shell.contains("TvVideoChrome.shellOverlayOpen = showSubscribe || showMenu"))
    }

    @Test
    fun `row 2261, the title card shows at the bottom left only over a video with its controls hidden`() {
        val player = main("ui/tv/TvNowPlaying.kt")
        val call = player.substringAfter("if (showVideo && meta != null) {").substringBefore("if (infoOpen && meta != null) {")
        assertTrue(call.contains("TvVideoTitleCard("))
        assertTrue(call.contains(".align(Alignment.BottomStart)"))
        assertTrue("it fades in as the controls fade out", call.contains(".graphicsLayer { alpha = 1f - chromeAlpha.value }"))
        assertEquals("drawn in one place, under showVideo", 2, Regex("""TvVideoTitleCard\(""").findAll(player).count())
        // It never takes the remote.
        val card = player.substringAfter("private fun TvVideoTitleCard(").substringBefore("private val TvVideoTitleCardWidth")
        assertFalse("owner 2026-12-26: the title is never cut", card.contains("maxLines") || card.contains("Ellipsis"))
        assertTrue("a long title makes it grow", card.contains(".heightIn(min = TvVideoTitleShadeHeight)"))
        assertFalse(card.contains("clickable") || card.contains("focusable") || card.contains("focusRequester"))
        // The top chip leaves with the bar: the title is never on screen twice.
        assertTrue(main("ui/tv/TvShell.kt").contains("Box(contentAlignment = Alignment.CenterStart, modifier = Modifier.graphicsLayer { alpha = chromeAlpha.value }) {"))
    }
}
