package iad1tya.echo.music.ui.player

import iad1tya.echo.music.ui.utils.resize
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Owner 2026-12-02 («en la más alta calidad posible») and 2026-12-05 (low-end devices): the player cover asks for the 2048 px
 * rendition only where the window can draw more than 1200 px; elsewhere the 1200 px one already has more pixels than the cover
 * can show. Data Saver and Lean mode keep their own sizes, and the prewarm asks for the cover's own file.
 */
class PlayerCoverRenditionTest {
    private val art = "https://lh3.googleusercontent.com/abc123=w1200-h1200-p-l90-rj"

    @Test
    fun `a window up to 1200 px asks for 1200 px and a larger one for 2048 px`() {
        assertEquals(1200, playerCoverPx(dataSaver = false, lean = false, windowMinSidePx = 720f))
        assertEquals(1200, playerCoverPx(dataSaver = false, lean = false, windowMinSidePx = 1080f))
        assertEquals(1200, playerCoverPx(dataSaver = false, lean = false, windowMinSidePx = 1200f))
        assertEquals(2048, playerCoverPx(dataSaver = false, lean = false, windowMinSidePx = 1201f))
        assertEquals(2048, playerCoverPx(dataSaver = false, lean = false, windowMinSidePx = 1440f))
        assertEquals(2048, playerCoverPx(dataSaver = false, lean = false, windowMinSidePx = Float.MAX_VALUE))
    }

    @Test
    fun `the rendition never has fewer pixels than the window can draw, up to the 2048 px ceiling`() {
        for (px in listOf(320f, 720f, 1080f, 1199.9f, 1200f, 1200.1f, 1440f, 1968f, 2048f, 2160f)) {
            val rendition = playerCoverPx(dataSaver = false, lean = false, windowMinSidePx = px)
            assertTrue("$px", rendition.toFloat() >= minOf(px, 2048f))
        }
    }

    @Test
    fun `Data Saver and Lean mode keep their sizes whatever the window`() {
        for (px in listOf(720f, 1080f, 1968f)) {
            assertEquals(544, playerCoverPx(dataSaver = true, lean = false, windowMinSidePx = px))
            assertEquals(544, playerCoverPx(dataSaver = true, lean = true, windowMinSidePx = px))
            assertEquals(800, playerCoverPx(dataSaver = false, lean = true, windowMinSidePx = px))
        }
    }

    @Test
    fun `the cover url keeps the owner's quality and the old Data Saver and Lean urls`() {
        assertEquals(
            "https://lh3.googleusercontent.com/abc123=w1200-h1200-p-l95-rj",
            playerCoverUrl(art, dataSaver = false, lean = false, windowMinSidePx = 1080f),
        )
        assertEquals(
            "https://lh3.googleusercontent.com/abc123=w2048-h2048-p-l95-rj",
            playerCoverUrl(art, dataSaver = false, lean = false, windowMinSidePx = 1968f),
        )
        assertEquals(art.resize(544, 544), playerCoverUrl(art, dataSaver = true, lean = false, windowMinSidePx = 1968f))
        assertEquals(art.resize(800, 800), playerCoverUrl(art, dataSaver = false, lean = true, windowMinSidePx = 1968f))
        // A video cover is not a sized Google image: it stays on the guaranteed hqdefault here, as before.
        assertEquals(
            "https://i.ytimg.com/vi/x/hqdefault.jpg",
            playerCoverUrl("https://i.ytimg.com/vi/x/sddefault.jpg", dataSaver = false, lean = false, windowMinSidePx = 1080f),
        )
    }
}
