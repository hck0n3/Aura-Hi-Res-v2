package iad1tya.echo.music.ui

import iad1tya.echo.music.ui.newui.AuraPageMotion
import iad1tya.echo.music.ui.newui.auraPageMotion
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Row 1024: BitChord's page motion in the new design — which move is a tab swap and which a pushed page. */
class AuraPageMotionTest {
    private val tabs = listOf("home", "novedades", "library", "search")

    @Test
    fun `off, the app keeps its slide`() {
        assertNull(auraPageMotion(false, tabs, "home", "library"))
        assertNull(auraPageMotion(false, tabs, "home", "album/x"))
    }

    @Test
    fun `two tabs of the bar swap without animation`() {
        assertEquals(AuraPageMotion.TabSwap, auraPageMotion(true, tabs, "home", "library"))
        assertEquals(AuraPageMotion.TabSwap, auraPageMotion(true, tabs, "search", "home"))
    }

    @Test
    fun `a pushed page, or going back from one, fades`() {
        assertEquals(AuraPageMotion.PageFade, auraPageMotion(true, tabs, "home", "album/{albumId}"))
        assertEquals(AuraPageMotion.PageFade, auraPageMotion(true, tabs, "artist/{artistId}", "home"))
        assertEquals(AuraPageMotion.PageFade, auraPageMotion(true, tabs, null, "home"))
    }
}
