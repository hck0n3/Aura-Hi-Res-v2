package iad1tya.echo.music.eq

import iad1tya.echo.music.eq.data.EqConstants
import iad1tya.echo.music.eq.data.FactoryPreset
import iad1tya.echo.music.eq.data.eqFactoryPresetMatch
import iad1tya.echo.music.eq.data.isRetiredPresetCurve
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Owner 2026-12-01: «Aura Universal Pro», with the exact gain, Q and preamp he dictated. */
class UniversalProPresetTest {
    private val pro = FactoryPreset.AURA_UNIVERSAL_PRO

    @Test
    fun `gains, Q and preamp are the owner's exact values`() {
        assertEquals("Aura Universal Pro", pro.displayName)
        assertEquals(listOf(2.0f, 2.0f, 0f, -1.0f, -1.0f, 0f, 1.0f, 1.0f, 0.8f, 2.0f), pro.gains.toList())
        assertEquals(listOf(1.10f, 1.40f, 1.40f, 1.30f, 1.50f, 1.40f, 1.50f, 1.60f, 1.80f, 0.90f), pro.qs!!.toList())
        assertEquals(2.0f, pro.preamp!!, 0f)
        assertTrue(pro.description.startsWith("Perfil universal todo terreno"))
    }

    @Test
    fun `every value fits the EQ's ranges and band layout`() {
        assertEquals(EqConstants.BAND_COUNT, pro.gains.size)
        assertEquals(EqConstants.BAND_COUNT, pro.qs!!.size)
        pro.gains.forEach { assertTrue(it in EqConstants.GAIN_MIN..EqConstants.GAIN_MAX) }
        pro.qs!!.forEach { assertTrue(it.toDouble() in 0.3..10.0) }
        assertTrue(pro.preamp!! in EqConstants.PREAMP_MIN..EqConstants.PREAMP_MAX)
    }

    @Test
    fun `it selects its own chip, is not retired, and older presets keep no Q or preamp`() {
        assertEquals(pro, eqFactoryPresetMatch(pro.gains.copyOf()))
        assertFalse(isRetiredPresetCurve(pro.gains.copyOf()))
        FactoryPreset.entries.filter { it != pro }.forEach {
            assertEquals(it.name, null, it.qs)
            assertEquals(it.name, null, it.preamp)
        }
        assertNotNull(pro.qs)
    }
}
