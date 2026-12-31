package iad1tya.echo.music.ui.player

import iad1tya.echo.music.canvas.CanvasArtwork
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Registry 2385 (owner 2026-12-31): the song's animated cover, its cover in high quality, then its artist's picture, moving or not. */
class AnimatedCoverOrderTest {
    private val loop = "https://mvod.itunes.apple.com/a.m3u8"
    private val ofSong = CanvasArtwork(name = "Volver", artist = "A", albumName = "Volver", animated = loop)
    private val ofArtist = CanvasArtwork(artist = "A", animated = loop, videoUrl = loop)
    private val cover = "https://lh3.googleusercontent.com/a=w544-h544"
    private val frame = "https://i.ytimg.com/vi/abcdefghijk/hqdefault.jpg"

    @Test
    fun `the song's own loop goes over anything`() {
        assertTrue(canvasMayCover(ofSong, cover, VideoSongCover.None))
        assertTrue(canvasMayCover(ofSong, frame, VideoSongCover.Found(cover)))
    }

    @Test
    fun `the artist's loop never covers the song's cover`() {
        assertFalse(canvasMayCover(ofArtist, cover, VideoSongCover.None))
        assertFalse(canvasMayCover(ofArtist, frame, VideoSongCover.Found(cover)))
        assertFalse("not while it is looked for", canvasMayCover(ofArtist, frame, VideoSongCover.Searching))
    }

    @Test
    fun `it stands in for a cover nobody has`() {
        assertTrue(canvasMayCover(ofArtist, frame, VideoSongCover.Found(cover, ofArtist = true)))
        assertTrue(canvasMayCover(ofArtist, frame, VideoSongCover.None))
        assertTrue(canvasMayCover(ofArtist, null, VideoSongCover.None))
    }
}
