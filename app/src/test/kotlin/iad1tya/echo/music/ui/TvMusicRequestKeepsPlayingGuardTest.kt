package iad1tya.echo.music.ui

import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Registry row 2286 (owner 2026-12-26: «cuando pido musica en android tv hay cortes feos», and he chose «Sigue sonando y se mezcla»):
 * on the TV what plays goes on while «Pedir música» searches and cross-fades into the requested list, «Transición DJ» on or off.
 */
class TvMusicRequestKeepsPlayingGuardTest {
    private val root: File by lazy {
        generateSequence(File("").absoluteFile) { it.parentFile }
            .firstOrNull { File(it, "settings.gradle.kts").isFile } ?: error("repo root not found")
    }

    private fun main(path: String) =
        File(root, "app/src/main/kotlin/com/music/echo/$path").also { assertTrue("$path se movió", it.isFile) }.readText()

    @Test
    fun `on the TV the search does not pause what plays and the list comes in over it`() {
        val card = main("ui/newui/AuraMusicRequest.kt")
            .substringAfter("fun AuraMusicRequestCard(").substringBefore("private fun AuraMusicRequestSheet(")
        val keep = card.substringAfter("val keepCurrent = ").substringBefore("LaunchedEffect(searching) {")
        assertTrue(keep.contains("(tv && searching && playerConnection.service.requestedListMixesIn())"))
        assertTrue(card.contains("if (tv && current == null) {\n            playerConnection.playRequestedList(queue)"))
        val page = main("ui/tv/TvMusicRequest.kt")
        assertTrue(page.contains("playerConnection?.playRequestedList("))
        assertFalse("every song of the TV page starts through the same door", page.contains("playerConnection?.playQueue("))
    }

    @Test
    fun `a requested list overlaps two players with the DJ transition off, and a video keeps its one player`() {
        val engine = main("playback/ManualDjTransitionEngine.kt")
        val mixes = engine.substringAfter("internal fun MusicService.requestedListMixesIn(): Boolean").substringBefore("\n)\n")
        assertTrue(mixes.contains("djOn = true,") && mixes.contains("video = false,") && mixes.contains("fidelity = fidelityModeHint,"))
        val play = engine.substringAfter("internal fun MusicService.playRequestedList(").substringBefore("\n}\n")
        assertTrue(play.contains("requested = true,") && play.contains("newQueue = true,") && play.contains("if (!mixed) start()"))
        assertTrue(
            "a video still getting in step never takes over mid fade (row 2284)",
            play.indexOf("teardownInstantVideoSwap(\"requested list\")") in 0 until play.indexOf("tryManualDjChange("),
        )
        assertTrue("a pause while the last blend ends is kept", play.contains("playRequestedList(queue, playWhenReady && player.playWhenReady)"))
        val entry = engine.substringAfter("internal fun MusicService.tryManualDjChange(").substringBefore("lateinit var self: Job")
        assertTrue(entry.contains("djOn = crossfadeDjHint || requested,"))
        assertTrue("no DJ filter with the DJ transition off", entry.contains("playerDjFilters[p].takeIf { crossfadeDjHint }"))
        val overlap = main("playback/ManualCrossfadeEngine.kt")
            .substringAfter("internal fun MusicService.tryManualCrossfade(").substringBefore("\n}\n")
        assertTrue(overlap.contains("if (_videoMode.value) return false"))
    }

    @Test
    fun `the dictation of the TV page fades the music out and back in`() {
        val card = main("ui/newui/AuraMusicRequest.kt")
        assertTrue(card.contains("playerConnection.service.softFocusChanges = sheetOpen || searching"))
        assertTrue(card.contains("onDispose { playerConnection.service.softFocusChanges = false }"))
        val focus = main("playback/MusicService.kt")
            .substringAfter("private fun handleAudioFocusChange(").substringBefore("private fun requestAudioFocus()")
        assertTrue(focus.contains("if (softFocusChanges && (player.isPlaying || fadingPlayer?.isPlaying == true)) fadeOutThenPauseForFocus()"))
        assertTrue("only when really paused: a song held behind a loading list never dips", focus.contains("if (softFocusChanges && !fidelityModeHint && !player.playWhenReady) {"))
        val silent = focus.indexOf("focusDuckLevel = 0f")
        assertTrue("silent before it plays, then up", silent in 0 until focus.indexOf("player.play()"))
        assertTrue(focus.contains("focusDuckJob = scope.launch { glideFocusDuck(focusDuckGain) }"))
    }
}
