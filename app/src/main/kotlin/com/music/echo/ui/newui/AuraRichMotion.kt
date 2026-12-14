package iad1tya.echo.music.ui.newui

import androidx.compose.animation.core.Spring
import androidx.compose.runtime.compositionLocalOf

/**
 * Rows 1298-1304 (owner 2026-12-14, «Todo lo anterior + listas»: the cover that grows into a page's header, the press sink,
 * the staggered entrance of lists, the mini player's cover growing into the player). The ONE switch for that motion: off
 * with the performance mode (row 395), the system's «Quitar animaciones» or the battery saver (row 771), on the TV shell and
 * on a TV / car head unit — and then each of those surfaces is exactly what it was before those rows.
 * Read ONCE by MainActivity and handed down (row 1098: never one reader per card). False outside that provider.
 */
val LocalAuraRichMotion = compositionLocalOf { false }

/** Pure, for test: see [LocalAuraRichMotion]. */
fun auraRichMotion(lean: Boolean, reducedMotion: Boolean, tvOrCar: Boolean): Boolean = !lean && !reducedMotion && !tvOrCar

/** The values of rows 1298-1304, in one place so they can be tuned once the owner has seen them on a device. */
object AuraRichMotionValues {
    /** Row 1298: the cover's flight into the header — the tapped open of the player sheet's stiffness (row 1159), no bounce. */
    const val HERO_STIFFNESS = Spring.StiffnessMedium

    /**
     * …and a card's click opens a flight only for the page that appears within this long after it (ms): that page is composed on
     * the next frame or a few later on a slow phone; a click that opened nothing is not taken by a page opened later otherwise.
     */
    const val HERO_PRESS_VALID_MS = 1000L

    /** Row 1300: how far a pressed card or button sinks — 4 % of its size… */
    const val PRESS_SINK_FRACTION = 0.04f

    /** …and at most this on its long side (dp), so a full-width row only gives a little. Spring: [AuraMotion.press]. */
    const val PRESS_SINK_MAX_DP = 6f

    /** Row 1302: the wait between one row of a page's entrance and the next (ms)… */
    const val STAGGER_STEP_MS = 30L

    /** …for this many rows at most (the last one starts 210 ms after the first)… */
    const val STAGGER_MAX_ITEMS = 8

    /** …each rising this far (dp) while it fades in… */
    const val STAGGER_RISE_DP = 12f

    /** …on this spring, no bounce. */
    const val STAGGER_STIFFNESS = Spring.StiffnessMedium

    /**
     * Row 1304: the mini's cover flies into the player only if its picture is on screen while the sheet is still within this
     * fraction of an end; a picture that comes later leaves that gesture with the fade (no cover popping in half way).
     */
    const val MINI_HERO_ARM_EDGE = 0.1f

    /** …and that picture is asked at this size (px): sharp at the player's size, the real cover takes over when it lands. */
    const val MINI_HERO_DECODE_PX = 544
}
