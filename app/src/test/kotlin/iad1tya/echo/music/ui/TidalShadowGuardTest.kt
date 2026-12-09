package iad1tya.echo.music.ui

import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Registry 1034 (owner 2026-12-09, «solo deja el nuevo sombreado de TIDAL… lo quiero exacto», three screenshots): the cover,
 * the video card and the artist photos wear the two-layer shadow measured on those screenshots, not the platform elevation.
 */
class TidalShadowGuardTest {
    private val root: File by lazy {
        generateSequence(File("").absoluteFile) { it.parentFile }
            .firstOrNull { File(it, "settings.gradle.kts").isFile } ?: error("repo root not found")
    }

    private fun main(path: String): String =
        File(root, "app/src/main/kotlin/com/music/echo/$path").also { assertTrue("$path se movió", it.isFile) }.readText()

    @Test
    fun `the measured layers stay as measured`() {
        val shadow = main("ui/newui/TidalShadow.kt")
        assertTrue(shadow.contains("TidalShadowLayer(alpha = 0.22f, sigma = 2.dp, dropY = 0.dp),\n    TidalShadowLayer(alpha = 0.16f, sigma = 8.dp, dropY = 4.dp),"))
        assertTrue(shadow.contains("TidalShadowLayer(alpha = 0.10f, sigma = 1.dp, dropY = 0.dp),\n    TidalShadowLayer(alpha = 0.25f, sigma = 2.dp, dropY = 6.dp),"))
        assertTrue("sigma back to the mask-blur radius", shadow.contains("radius = ((sigma - 0.2.dp) / 0.57735f).coerceAtLeast(0.5.dp),"))
        assertTrue("no mask blur before Android 9, and only rounded shapes (not the rotating clover)", shadow.contains("if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P || shape !is RoundedCornerShape) return fallback()"))
        assertTrue("stable elements, own layer: nothing re-records the blur", shadow.contains("shapeProviders.getOrPut(shape)") && shadow.contains("layers.fold(this.graphicsLayer())") && shadow.contains("shadow = layer.shadowBlock"))
    }

    @Test
    fun `the cover, the video card and the artist photos wear it`() {
        val thumb = main("ui/player/Thumbnail.kt")
        assertTrue(thumb.contains("this.tidalShadow(shape, TidalCoverShadow) {"))
        val parts = main("ui/newui/AuraNewDesignPlayerParts.kt")
        assertTrue(parts.contains("Modifier.tidalShadow(CircleShape, TidalArtistPhotoShadow) { shadow(TidalPlayerMetrics.ArtistShadow, CircleShape) }"))
        assertTrue(main("ui/newui/AuraPlayer.kt").contains(".then(if (newDesignVideoCard) Modifier.tidalCoverLift(videoCardShape) else Modifier)"))
    }
}
