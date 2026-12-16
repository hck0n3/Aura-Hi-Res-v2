package iad1tya.echo.music.ui.newui

import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Registry row 1380: the mini player and the player read only the playing song's share of DownloadUtil.liveProgress
 * (a map republished every 500 ms while any download runs), and do not rebuild Room / download flows on every
 * recomposition.
 */
class DownloadTickRecomposeGuardTest {
    private val root: File by lazy {
        generateSequence(File("").absoluteFile) { it.parentFile }
            .firstOrNull { File(it, "settings.gradle.kts").isFile } ?: error("repo root not found")
    }

    private fun main(path: String) = File(root, "app/src/main/kotlin/com/music/echo/$path").readText()

    @Test
    fun `the mini player reads its own song's percent through derivedStateOf`() {
        val mini = main("ui/newui/AuraShell.kt")
            .substringAfter("fun AuraMiniPlayer(")
            .substringBefore("val offlineNotice by")
        assertTrue(mini.contains("remember(downloadUtil, miniSongId) { downloadUtil.getDownload(miniSongId ?: \"\") }"))
        assertTrue(mini.contains("derivedStateOf { miniSongId?.let { liveDownloadProgress.value[it] } }"))
        assertFalse(mini.contains("liveDownloadProgress["))
        assertFalse(mini.contains("val liveDownloadProgress by"))
    }

    @Test
    fun `the player remembers its flows and derives the heart's percent`() {
        val player = main("ui/newui/AuraPlayer.kt")
        assertTrue(player.contains("remember(database, mediaMetadata?.id) { database.format(mediaMetadata?.id) }"))
        assertTrue(player.contains("remember(downloadUtil, mediaMetadata?.id) { downloadUtil.getDownload(mediaMetadata?.id ?: \"\") }"))
        assertTrue(player.contains("derivedStateOf { heartSongId?.let { liveDownloadProgressState.value[it] } }"))
        assertFalse(player.contains("livePercent = heartSongId?.let { liveDownloadProgress[it] }"))
    }

    @Test
    fun `the shell keeps one event-count query`() {
        assertTrue(main("MainActivity.kt").contains("remember(database) { database.eventCount() }.collectAsState(initial = 0)"))
    }
}
