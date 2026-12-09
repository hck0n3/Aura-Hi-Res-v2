package iad1tya.echo.music.ui.newui

import androidx.compose.ui.graphics.Color
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Row 1022 — what [AuraPalette] does with the new design's flat ground: the ground is flat, the screens' bloom fades out with
 * the ground's own 1 s ease (and back in), the chrome's glass is a step of that same colour, and without it nothing changes.
 */
class AuraFlatGroundPaletteTest {

    @After
    fun restorePalette() {
        AuraPalette.reset()
    }

    private val flat = Color(0xFF597284)
    private val ink = Color.White

    @Test
    fun `the previous design never fades the bloom and keeps its glass`() {
        assertEquals(1f, AuraPalette.ScreenBloom, 0f)
        assertNull(AuraPalette.CoverGlassTint)
        AuraPalette.apply(AuraAccent.Brand, false, AuraCoverCorners.Render, artworkInk = ink, artworkGround = flat, animate = true)
        AuraPalette.stepGroundTransition(1_000L)
        AuraPalette.stepGroundTransition(1_000L + GROUND_TRANSITION_MS)
        assertFalse(AuraPalette.FlatGround)
        assertEquals(1f, AuraPalette.ScreenBloom, 0f)
        assertEquals(coverGlassTintOf(AuraPalette.Teal, AuraPalette.GroundRaised, mutedInk = AuraPalette.OnGroundMuted), AuraPalette.CoverGlassTint)
    }

    @Test
    fun `the flat ground fades the bloom out with the ground's ease, then back in`() {
        AuraPalette.apply(
            AuraAccent.Brand, false, AuraCoverCorners.Render,
            artworkInk = ink, artworkGround = flat, artworkGroundBottom = flat, animate = true, flatGround = true,
        )
        assertTrue(AuraPalette.FlatGround)
        assertEquals("no cut at the instant of the change", 1f, AuraPalette.ScreenBloom, 0f)
        val t0 = 5_000L
        AuraPalette.stepGroundTransition(t0)
        var previous = 1f
        var sawInBetween = false
        for (ms in 62L until GROUND_TRANSITION_MS step 62L) {
            AuraPalette.stepGroundTransition(t0 + ms)
            val bloom = AuraPalette.ScreenBloom
            assertTrue("monotonic at $ms ms", bloom <= previous)
            if (bloom > 0f && bloom < 1f) sawInBetween = true
            previous = bloom
        }
        assertTrue(sawInBetween)
        assertTrue(AuraPalette.stepGroundTransition(t0 + GROUND_TRANSITION_MS))
        assertEquals(0f, AuraPalette.ScreenBloom, 0f)
        assertEquals(flat, AuraPalette.Ground)
        assertEquals(AuraPalette.Ground, AuraPalette.GroundBottom)
        assertEquals("the chrome is a step of the same flat colour", AuraPalette.WindowGlassTint, AuraPalette.CoverGlassTint)

        // Nothing playing any more: the bloom comes back with the same ease.
        AuraPalette.apply(AuraAccent.Brand, false, AuraCoverCorners.Render, animate = true)
        assertFalse(AuraPalette.FlatGround)
        assertEquals(0f, AuraPalette.ScreenBloom, 0f)
        AuraPalette.stepGroundTransition(t0 * 2)
        AuraPalette.stepGroundTransition(t0 * 2 + GROUND_TRANSITION_MS)
        assertEquals(1f, AuraPalette.ScreenBloom, 0f)
    }
}
