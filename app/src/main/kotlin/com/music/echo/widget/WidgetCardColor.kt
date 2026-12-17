package iad1tya.echo.music.widget

import kotlin.math.abs
import kotlin.math.pow

/**
 * Option C «Editorial» (owner 2026-12-16): the music widgets' card is a solid dark colour taken from the playing cover.
 * [fromSeed] keeps the cover colour's hue and turns it into a deep, slightly muted shade that white (and the cream ink)
 * text stays readable on: at least [MIN_WHITE_CONTRAST] against white. Pure arithmetic, no Android types, so the JVM tests
 * pin it; it runs once per cover on a full render, never on the 1 Hz tick.
 */
internal object WidgetCardColor {

    /** WCAG AAA for normal text: the card is always this dark at least. */
    const val MIN_WHITE_CONTRAST = 7.0

    private const val CARD_LIGHTNESS = 0.16
    private const val MAX_SATURATION = 0.62

    fun fromSeed(seed: Int): Int {
        val r = (seed shr 16 and 0xFF) / 255.0
        val g = (seed shr 8 and 0xFF) / 255.0
        val b = (seed and 0xFF) / 255.0
        val max = maxOf(r, g, b)
        val min = minOf(r, g, b)
        val l = (max + min) / 2
        val d = max - min
        val s = if (d == 0.0) 0.0 else d / (1 - abs(2 * l - 1))
        val h = when {
            d == 0.0 -> 0.0
            max == r -> 60 * (((g - b) / d).mod(6.0))
            max == g -> 60 * ((b - r) / d + 2)
            else -> 60 * ((r - g) / d + 4)
        }
        val sat = s.coerceAtMost(MAX_SATURATION)
        var lightness = CARD_LIGHTNESS
        var card = hsl(h, sat, lightness)
        // 0.16 is already dark enough for every hue at this saturation; the loop only guards the arithmetic.
        while (contrastWithWhite(card) < MIN_WHITE_CONTRAST && lightness > 0.02) {
            lightness -= 0.02
            card = hsl(h, sat, lightness)
        }
        return card
    }

    fun contrastWithWhite(color: Int): Double = 1.05 / (luminance(color) + 0.05)

    fun luminance(color: Int): Double {
        fun channel(c: Int): Double {
            val v = c / 255.0
            return if (v <= 0.03928) v / 12.92 else ((v + 0.055) / 1.055).pow(2.4)
        }
        return 0.2126 * channel(color shr 16 and 0xFF) + 0.7152 * channel(color shr 8 and 0xFF) +
            0.0722 * channel(color and 0xFF)
    }

    private fun hsl(h: Double, s: Double, l: Double): Int {
        val c = (1 - abs(2 * l - 1)) * s
        val x = c * (1 - abs((h / 60).mod(2.0) - 1))
        val m = l - c / 2
        val (r1, g1, b1) = when {
            h < 60 -> Triple(c, x, 0.0)
            h < 120 -> Triple(x, c, 0.0)
            h < 180 -> Triple(0.0, c, x)
            h < 240 -> Triple(0.0, x, c)
            h < 300 -> Triple(x, 0.0, c)
            else -> Triple(c, 0.0, x)
        }
        fun to255(v: Double) = ((v + m) * 255).toInt().coerceIn(0, 255)
        return (0xFF shl 24) or (to255(r1) shl 16) or (to255(g1) shl 8) or to255(b1)
    }
}
