package iad1tya.echo.music.ui

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Row 1970: the owner's image is Aura's cover, whole and sharp, while a song's own loads slowly or when it has none. */
class AuraBrandCoverGuardTest {
    private val main = File("src/main")
    private fun kt(path: String) = File(main, "kotlin/com/music/echo/$path").readText()

    /** Width and height of a baseline JPEG, from its SOF0 segment. */
    private fun jpegSize(bytes: ByteArray): Pair<Int, Int> {
        fun u16(at: Int) = ((bytes[at].toInt() and 0xFF) shl 8) or (bytes[at + 1].toInt() and 0xFF)
        var at = 2
        while ((bytes[at + 1].toInt() and 0xFF) !in 0xC0..0xC2) at += 2 + u16(at + 2)
        return u16(at + 7) to u16(at + 5)
    }

    @Test
    fun `the player's cover is the owner's file at its full size`() {
        assertEquals(2048 to 2048, jpegSize(File(main, "res/drawable-nodpi/aura_cover.jpg").readBytes()))
        assertTrue(File(main, "res/drawable-nodpi/aura_cover_small.webp").isFile)
    }

    @Test
    fun `the old cut-out logo is gone from every place`() {
        assertFalse(File(main, "res/drawable/ic_launcher_nobg.png").exists())
        val users = File(main, "kotlin").walkTopDown().filter { it.extension == "kt" && it.readText().contains("ic_launcher_nobg") }
        assertEquals(emptyList<String>(), users.map { it.name }.toList())
    }

    @Test
    fun `the full player shows it when slow or missing and keeps asking for the real one`() {
        val image = kt("ui/player/Thumbnail.kt").substringAfter("private fun ThumbnailImage(").substringBefore("/** How many songs ahead")
        assertTrue(image.contains("missing = firstUrl == null || failedEpoch != null,"))
        assertTrue("under the real cover, never over it", image.indexOf("AuraBrandCover(") in 0 until image.indexOf("AsyncImage("))
        val wait = "timedRetries = if (awaitAuraCoverRetry("
        assertTrue(image.contains(wait))
        assertTrue("the mini and the queue too", kt("ui/newui/AuraContent.kt").contains(wait))
        val retry = kt("ui/newui/AuraBrandCover.kt").substringAfter("suspend fun awaitAuraCoverRetry(")
        assertTrue("a new or validated network", retry.contains("e != epoch || g != gains"))
        assertTrue("the timed retries are bounded", retry.contains("if (timed >= AURA_COVER_TIMED_RETRIES) return"))
    }

    @Test
    fun `the mini player, the queue and the TV show it too, and a quick cover never flashes it`() {
        assertTrue(kt("ui/newui/AuraShell.kt").contains("brandWhenMissing = mediaMetadata != null,"))
        assertEquals("beside the lyrics, over them, before a video", 3, kt("ui/newui/AuraPlayer.kt").split("brandWhenMissing = ").size - 1)
        assertTrue(kt("ui/newui/AuraLyricsScreen.kt").contains("brandWhenMissing = true,"))
        assertTrue(kt("ui/newui/AuraQueue.kt").contains("brandWhenMissing = seed != null,"))
        assertTrue(kt("ui/tv/TvNowPlaying.kt").contains("brandWhenMissing = true,"))
        val due = kt("ui/newui/AuraBrandCover.kt")
        assertTrue(due.contains("delay(AURA_BRAND_COVER_DELAY_MS)"))
        assertTrue(due.contains("return missing || (shown && !(drawn && (covered || fadeMs == 0L)))"))
    }
}
