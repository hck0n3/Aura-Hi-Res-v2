package iad1tya.echo.music.playback

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Row 2301 (owner 2026-12-26, TV): «cuando casi va por la mitad se para hasta que vuelve a descargar la otra parte». */
class VideoLinkRefreshTest {
    private fun link(sig: String, itag: Int = 137, clen: Long? = 60_000_000, lmt: String = "17") =
        "https://r1.googlevideo.com/videoplayback?itag=$itag&lmt=$lmt&sig=$sig" + (clen?.let { "&clen=$it" } ?: "")

    @Test
    fun `a refused link is replaced by a fresh one of the same file, asked once`() {
        var asked = 0
        val links = VideoLinkRefresh { id, itag -> asked++; assertEquals("abc" to 137, id to itag); link("B") }
        assertEquals("no refusal, no request", link("A"), links.linkFor(link("A"), "abc"))
        assertEquals(0, asked)
        assertTrue(links.refused(link("A")))
        assertEquals(link("B"), links.linkFor(link("A"), "abc"))
        assertEquals("a later read of the item goes on with the fresh link", link("B"), links.linkFor(link("A"), "abc"))
        assertEquals(1, asked)
    }

    @Test
    fun `a replacement refused in turn is replaced too`() {
        val answers = ArrayDeque(listOf(link("B"), link("B"), link("C")))
        val links = VideoLinkRefresh { _, _ -> answers.removeFirst() }
        links.refused(link("A"))
        assertEquals(link("B"), links.linkFor(link("A"), "abc"))
        links.refused(link("A"))
        assertNull("the very link just refused is no answer", links.linkFor(link("A"), "abc"))
        assertFalse("so the load fails instead of asking again", links.refused(link("A")))
        assertTrue("a later play of the item looks again", links.refused(link("A")))
        assertEquals(link("C"), links.linkFor(link("A"), "abc"))
    }

    @Test
    fun `never another file, whose bytes would be spliced into the middle of this one`() {
        for (other in listOf(null, link("B", itag = 136), link("B", clen = 1), link("B", lmt = "18"), link("B", clen = null))) {
            val links = VideoLinkRefresh { _, _ -> other }
            links.refused(link("A"))
            assertNull(links.linkFor(link("A"), "abc"))
            assertFalse("one search, then fatal", links.refused(link("A")))
        }
    }

    @Test
    fun `a link that does not name its file keeps the fatal path`() {
        val links = VideoLinkRefresh { _, _ -> error("never asked") }
        assertFalse("a disk copy", links.refused("https://listen-cache.googlevideo.com/videoplayback?itag=137"))
        assertFalse(links.refused("content://media/1"))
        assertEquals("content://media/1", links.linkFor("content://media/1", "abc"))
    }

    @Test
    fun `both halves of a video refresh a refused link in place`() {
        val root = generateSequence(File("").absoluteFile) { it.parentFile }.first { File(it, "settings.gradle.kts").isFile }
        val playback = File(root, "app/src/main/kotlin/com/music/echo/playback")
        val service = File(playback, "MusicService.kt").readText()
        val factory = service.substringAfter("private fun createMediaSourceFactory()").substringBefore("return object")
        assertTrue(factory.contains(".setLoadErrorHandlingPolicy(VideoLoadErrorPolicy(videoLinkRefresh))"))
        assertFalse("the audio half is no longer left out", factory.contains("startsWith(\"yt-video-\")"))
        assertTrue(File(playback, "StreamLoadErrorPolicy.kt").readText().contains("dataSpec.key?.removePrefix(\"yt-video-\")"))
        val source = service.substringAfter("private val videoDataSourceFactory").substringBefore("private val warmedVideoUrls")
        assertTrue(source.contains("videoLinkRefresh.linkFor(itemUrl, videoId)"))
        val resolver = File(playback, "StreamResolution.kt").readText().substringAfter("deadLinkItags.remove(mediaId)")
        assertTrue(
            "a refused sound half names its link, or it would cost the video a healthy format",
            resolver.substringBefore("val format = nonNullPlayback.format").contains("dataSpec.withUri(nonNullPlayback.streamUrl.toUri())"),
        )
    }
}
