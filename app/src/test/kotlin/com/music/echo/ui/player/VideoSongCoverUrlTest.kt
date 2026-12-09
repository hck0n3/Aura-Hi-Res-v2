package iad1tya.echo.music.ui.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Registry 1036: which art counts as «only a frame of the video», and which album cover or artist photo may replace it (only one
 * the player can ask for at its own size, so the cover never loses quality). Real URL shapes.
 */
class VideoSongCoverUrlTest {
    private val frame = "https://i.ytimg.com/vi/dQw4w9WgXcQ/sddefault.jpg"
    private val albumArt = "https://lh3.googleusercontent.com/abc123=w544-h544-l90-rj"
    private val artistHeader = "https://lh3.googleusercontent.com/hdr456=w2880-h1200-p-l90-rj"
    private val fixedAvatar = "https://yt3.ggpht.com/tok789=s88-c-k-c0x00ffffff-no-rj"
    private val yt3Avatar = "https://yt3.googleusercontent.com/tok789=s900-c-k-c0x00ffffff-no-rj"

    @Test
    fun `a YouTube video image is a frame, album art is not`() {
        assertTrue(isVideoFrameCover(frame))
        assertTrue(isVideoFrameCover("https://img.youtube.com/vi/dQw4w9WgXcQ/hqdefault.jpg"))
        assertFalse(isVideoFrameCover(albumArt))
        assertFalse(isVideoFrameCover(fixedAvatar))
        assertFalse(isVideoFrameCover(null))
    }

    @Test
    fun `only a Google image the player can size replaces the frame`() {
        assertTrue(isSizableCover(albumArt))
        assertTrue(isSizableCover(artistHeader))
        assertTrue(isSizableCover("https://lh3.googleusercontent.com/abc123"))
        assertFalse("a fixed-size avatar would be smaller than the frame", isSizableCover(fixedAvatar))
        assertFalse(isSizableCover(yt3Avatar))
        assertFalse("a frame is never a replacement", isSizableCover(frame))
        // What the player then asks for: its own size, at its own quality.
        assertEquals("https://lh3.googleusercontent.com/hdr456=w1200-h1200-p-l95-rj", playerCoverUrl(artistHeader, dataSaver = false, lean = false, windowMinSidePx = 1080f))
    }
}
