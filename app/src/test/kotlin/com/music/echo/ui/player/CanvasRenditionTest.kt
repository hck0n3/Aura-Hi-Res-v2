package iad1tya.echo.music.ui.player

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Row 1181: an animated cover plays ONE rendition of its HLS ladder — H.264 before HEVC Main 10, then the narrowest
 * that covers the loop on screen (width AND height: it is drawn zoomed to fill) — instead of the top of the ladder (Apple's reaches ~2048×2732 10-bit at ~20 Mbps).
 * Weak tiers and metered networks keep their 1280 cap (HALLAZGO-037). The ladder below is synthetic, shaped like the
 * one SimpMusic documents (H.264 and HEVC interleaved; bitrate does not follow resolution).
 */
class CanvasRenditionTest {

    private val master = "https://example.invalid/canvas/master.m3u8?token=a/b"

    private val ladder = """
        #EXTM3U
        #EXT-X-STREAM-INF:AVERAGE-BANDWIDTH=1516000,BANDWIDTH=1800000,CODECS="avc1.64001f",RESOLUTION=486x648,FRAME-RATE=30
        v486.m3u8
        #EXT-X-STREAM-INF:AVERAGE-BANDWIDTH=1494000,BANDWIDTH=1700000,CODECS="avc1.64001f",RESOLUTION=664x886
        /abs/v664.m3u8
        #EXT-X-STREAM-INF:AVERAGE-BANDWIDTH=900000,BANDWIDTH=1000000,CODECS="hvc1.2.4.L90.b0",RESOLUTION=830x1106
        h830.m3u8
        #EXT-X-STREAM-INF:AVERAGE-BANDWIDTH=2600000,BANDWIDTH=3000000,CODECS="avc1.640028",RESOLUTION=1080x1440
        https://cdn.example.invalid/v1080.m3u8
        #EXT-X-STREAM-INF:AVERAGE-BANDWIDTH=2500000,BANDWIDTH=2900000,CODECS="avc1.640028",RESOLUTION=1080x1440
        v1080b.m3u8
        #EXT-X-STREAM-INF:AVERAGE-BANDWIDTH=20000000,BANDWIDTH=24000000,CODECS="hvc1.2.4.L153.b0",RESOLUTION=2048x2732
        h2048.m3u8
        #EXT-X-I-FRAME-STREAM-INF:BANDWIDTH=100000,CODECS="avc1.64001f",RESOLUTION=486x648,URI="iframe.m3u8"
        #EXT-X-STREAM-INF:BANDWIDTH=500000,RESOLUTION=320x426
        nocodecs.m3u8
    """.trimIndent()

    private val variants = parseCanvasHlsVariants(ladder, master)

    @Test
    fun `parses playable variants only, resolving relative and absolute uris`() {
        assertEquals(6, variants.size)
        assertEquals("https://example.invalid/canvas/v486.m3u8", variants[0].uri)
        assertEquals("https://example.invalid/abs/v664.m3u8", variants[1].uri)
        assertEquals("https://cdn.example.invalid/v1080.m3u8", variants[3].uri)
        assertEquals(1_516_000, variants[0].bandwidth) // AVERAGE-BANDWIDTH wins
    }

    @Test
    fun `H264 before HEVC, then the narrowest that covers the width, cheapest of a tie`() {
        assertEquals(664, variants.pickCanvasRendition(600, 600)!!.width) // not the cheaper 10-bit HEVC 830
        val phone = variants.pickCanvasRendition(1080, 1080)!!
        assertEquals("https://example.invalid/canvas/v1080b.m3u8", phone.uri) // same width, lower bitrate
        assertTrue("never the 20 Mbps 10-bit top", phone.isH264)
    }

    @Test
    fun `wider than every H264 rendition takes the largest H264, never the HEVC top`() {
        assertEquals(1080, variants.pickCanvasRendition(1600, 1600)!!.width)
    }

    @Test
    fun `the loop is drawn zoomed to fill, so the rendition must cover the height too`() {
        // Review of row 1181: by width alone a tall 600x1200 view took 664x886, upscaled 1.35x by the zoom.
        assertEquals(1080, variants.pickCanvasRendition(600, 1200)!!.width)
        // A full-screen 1080x2400 loop on a 3:4 ladder needs 1800x2400 (= max(1080, 2400 x 3/4) wide), not 1080x1440.
        val tall = parseCanvasHlsVariants(
            "#EXT-X-STREAM-INF:BANDWIDTH=3,CODECS=\"avc1\",RESOLUTION=1080x1440\na.m3u8\n" +
                "#EXT-X-STREAM-INF:BANDWIDTH=5,CODECS=\"avc1\",RESOLUTION=1440x1920\nb.m3u8\n" +
                "#EXT-X-STREAM-INF:BANDWIDTH=8,CODECS=\"avc1\",RESOLUTION=1800x2400\nc.m3u8\n" +
                "#EXT-X-STREAM-INF:BANDWIDTH=9,CODECS=\"avc1\",RESOLUTION=2048x2732\nd.m3u8",
            master,
        )
        assertEquals(1800, tall.pickCanvasRendition(1080, 2400)!!.width)
        assertEquals(1080, tall.pickCanvasRendition(1080, 1080)!!.width)
    }

    @Test
    fun `the weak-tier and metered cap still holds`() {
        assertEquals(664, variants.pickCanvasRendition(1080, 1080, maxDimension = 1280)!!.width)
        val tooBig = parseCanvasHlsVariants(
            "#EXT-X-STREAM-INF:BANDWIDTH=9,CODECS=\"avc1\",RESOLUTION=1440x1920\nbig.m3u8\n" +
                "#EXT-X-STREAM-INF:BANDWIDTH=8,CODECS=\"avc1\",RESOLUTION=1300x1730\nless.m3u8",
            master,
        )
        assertEquals("none fits: the narrowest", 1300, tooBig.pickCanvasRendition(1080, 1080, maxDimension = 1280)!!.width)
    }

    @Test
    fun `HEVC-only ladders still play, a media playlist keeps the master`() {
        val hevc = parseCanvasHlsVariants(
            "#EXT-X-STREAM-INF:BANDWIDTH=9,CODECS=\"hvc1.2\",RESOLUTION=800x800\na.m3u8",
            master,
        )
        assertEquals(800, hevc.pickCanvasRendition(1080, 1080)!!.width)
        assertNull(parseCanvasHlsVariants("#EXTM3U\n#EXTINF:6.0,\nseg0.mp4", master).pickCanvasRendition(1080, 1080))
    }

    @Test
    fun `the loop player plays the chosen rendition through the canvas cache`() {
        val root = generateSequence(File("").absoluteFile) { it.parentFile }
            .first { File(it, "settings.gradle.kts").isFile }
        val player = File(root, "app/src/main/kotlin/com/music/echo/ui/player/CanvasArtworkPlayer.kt").readText()
        assertTrue(player.contains("readCanvasPlaylist(cacheDataSourceFactory, normalized)"))
        assertTrue(player.contains("?.pickCanvasRendition(viewPx.width, viewPx.height, maxDim)"))
        assertTrue(player.contains("if (canvasCapResolution(lowTier, networkMetered)) CANVAS_CAPPED_MAX_DIM else null"))
        assertTrue(player.contains(".setUri(playUrl)"))
        assertTrue(player.contains("onSizeChanged { viewSizePx = it }"))
        // HALLAZGO-037 is untouched.
        assertTrue(player.contains(".setForceHighestSupportedBitrate(canvasForceHighestBitrate(isHighTier, networkMetered))"))
        assertTrue(player.contains("tsBuilder.setMaxVideoSize(1280, 1280)"))
    }
}
