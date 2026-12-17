package iad1tya.echo.music.reco

import iad1tya.echo.music.reco.StyleContinuity.Fence
import org.junit.Assert.assertEquals
import org.junit.Test

/** The «Siguiendo» label says what the last batch was really held to, not the exact style it came in without. */
class StyleFollowFenceTest {

    @Test
    fun `an exact batch and a queue still learning its style keep the usual label`() {
        assertEquals(Fence.STYLE, StyleContinuity.fenceOf(gateOff = false, stylesEnforced = true, stylesKnown = true, familyFenced = true))
        // Style unknown but the gate judges (language, family, faith): «Detectando…», as before.
        assertEquals(Fence.STYLE, StyleContinuity.fenceOf(gateOff = false, stylesEnforced = false, stylesKnown = false, familyFenced = true))
    }

    @Test
    fun `the relaxed round says its family, or no style when no family fenced it`() {
        assertEquals(Fence.FAMILY, StyleContinuity.fenceOf(gateOff = false, stylesEnforced = false, stylesKnown = true, familyFenced = true))
        assertEquals(Fence.NONE, StyleContinuity.fenceOf(gateOff = false, stylesEnforced = false, stylesKnown = true, familyFenced = false))
    }

    @Test
    fun `a gate that stood down says no style instead of detecting for ever`() {
        assertEquals(Fence.NONE, StyleContinuity.fenceOf(gateOff = true, stylesEnforced = false, stylesKnown = false, familyFenced = false))
    }

    @Test
    fun `a follow built without it is the exact one`() {
        assertEquals(Fence.STYLE, StyleContinuity.Follow(emptyList(), emptyList(), christian = false, language = null, override = null).fence)
    }
}
