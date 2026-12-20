package iad1tya.echo.music.ui

import iad1tya.echo.music.ui.newui.auraLikeHeartSecondFill
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Registry row 1713 (owner 2026-12-20): «cuando toco el corazón quiero que se llene de inmediato, pero cuando la canción esté
 * descargando o descargada se rellene de otro relleno». The tap fills the heart at once; the download has its own fill on top.
 */
class LikeHeartFillTest {
    private val root: File by lazy {
        generateSequence(File("").absoluteFile) { it.parentFile }
            .firstOrNull { File(it, "settings.gradle.kts").isFile } ?: error("repo root not found")
    }

    private fun main(path: String): String =
        File(root, "app/src/main/kotlin/com/music/echo/$path").also { assertTrue("$path se movió", it.isFile) }.readText()

    @Test
    fun `the download's own fill rises with the progress and covers the heart once downloaded`() {
        assertEquals(0f, auraLikeHeartSecondFill(downloadFill = null, downloaded = false), 0f)
        assertEquals(0.4f, auraLikeHeartSecondFill(downloadFill = 0.4f, downloaded = false), 0f)
        assertEquals(1f, auraLikeHeartSecondFill(downloadFill = null, downloaded = true), 0f)
        assertEquals(1f, auraLikeHeartSecondFill(downloadFill = 3f, downloaded = false), 0f)
    }

    @Test
    fun `a tap fills the heart at once, the download never empties it, every heart says when it is downloaded`() {
        val prim = main("ui/newui/AuraPrimitives.kt")
        val heart = prim.substringAfter("fun AuraLikeHeartButton(").substringBefore("internal fun auraLikeHeartSecondFill(")
        assertTrue(heart.contains("var tapped by remember(songId) { mutableStateOf<Boolean?>(null) }"))
        // fresh review: dropped once the store says the same (no flicker on a double tap), or after a while if it never does
        assertTrue(heart.contains("if (tapped == liked) tapped = null else { delay(LIKE_TAP_HOLD_MS); tapped = null }"))
        // fresh review: the download's fill only on a liked heart, so taking the like away empties it at once
        assertTrue(heart.contains("val second = if (shownLiked) auraLikeHeartSecondFill(downloadFill = downloadFill, downloaded = downloaded) else 0f"))
        assertTrue(heart.contains("val fill = if (shownLiked) 1f else 0f"))
        assertTrue(heart.contains("val tappedClick = { tapped = !shownLiked; onClick() }"))
        assertTrue(heart.contains("action = tappedClick,") && heart.contains("onClick = tappedClick,"))
        val player = main("ui/newui/AuraPlayer.kt")
        assertEquals(2, Regex("downloaded = download\\?\\.state == Download\\.STATE_COMPLETED,\\s+songId = mediaMetadata\\?\\.id,").findAll(player).count())
        assertTrue(main("ui/newui/AuraShell.kt").contains("downloaded = miniDownload?.state == Download.STATE_COMPLETED,\n                        songId = miniSongId,"))
    }
}
