package iad1tya.echo.music.ui.screens

import org.junit.Assert.assertEquals
import org.junit.Test

/** Owner, 2026-12-12: Radio showed many stations "sin portada" — a logo that loads blank must not leave an empty square. */
class RadioLogoInkTest {
    private fun pixels(count: Int, fill: Int, ink: Int = 0, inkCount: Int = 0) = IntArray(count) { if (it < inkCount) ink else fill }

    @Test fun darkLogoGoesOnThePlate() =
        assertEquals(RadioLogoInk.DARK, radioLogoInk(pixels(576, 0x00000000, 0xFF0A2A6B.toInt(), 60)))

    @Test fun darkTextOnAWhiteSquareGoesOnThePlate() =
        assertEquals(RadioLogoInk.DARK, radioLogoInk(pixels(576, 0xFFFFFFFF.toInt(), 0xFF202020.toInt(), 40)))

    @Test fun whiteLogoOnClearStaysOnItsColour() =
        assertEquals(RadioLogoInk.LIGHT, radioLogoInk(pixels(576, 0x00000000, 0xFFFFFFFF.toInt(), 120)))

    @Test fun fullyClearPictureIsEmpty() =
        assertEquals(RadioLogoInk.EMPTY, radioLogoInk(pixels(576, 0x00000000)))

    @Test fun plainWhiteSquareIsEmpty() =
        assertEquals(RadioLogoInk.EMPTY, radioLogoInk(pixels(576, 0xFFFFFFFF.toInt())))

    @Test fun noPixelsIsEmpty() = assertEquals(RadioLogoInk.EMPTY, radioLogoInk(IntArray(0)))
}
