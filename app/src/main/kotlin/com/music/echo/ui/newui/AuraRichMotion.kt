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
     * fraction of the pill's end; a picture that comes later leaves that gesture with the fade (no cover popping in half way).
     * Review: the pill fades as 1 − 4 × progress ([iad1tya.echo.music.ui.component.BottomSheetVisuals.miniAlpha]); at 0.0125 it is
     * still 95 % opaque, so the opaque flying cover takes over from it with no visible step. A tap gets there: the sheet composes
     * the player two frames before its spring starts ([iad1tya.echo.music.ui.component.BottomSheetState.contentWarm]) and the
     * spring's first frame is still its start.
     */
    const val MINI_HERO_ARM_EDGE = 0.0125f

    /**
     * …and of the player's end: the flying cover is composed only once the sheet leaves its expanded rest, and the close's spring
     * (StiffnessMedium, no bounce: 1 − (1 + ωt)·e^(−ωt) of its way, ω = √1500 ≈ 38.7/s) is 4.2 % down after one 120 Hz frame and
     * 13.7 % after one 60 Hz frame (or two at 120 Hz). Up to here the player's content is still opaque (it fades below 0.4) and
     * the flight starts on the artwork itself ([auraMiniHeroReach]), so a picture on screen within that first 16.7 ms flies.
     */
    const val MINI_HERO_ARM_EDGE_PLAYER = 0.14f

    /**
     * …and that picture is the list rendition (544 px) — the very request the player's prewarm puts in the memory cache for the
     * playing song (`listCoverUrl()`, Thumbnail.kt), so on a close it is usually there on the first frame. Sharp enough in the
     * air; the real cover takes over when it lands.
     */
    const val MINI_HERO_DECODE_PX = iad1tya.echo.music.ui.utils.COVER_LIST_BUCKET
}
