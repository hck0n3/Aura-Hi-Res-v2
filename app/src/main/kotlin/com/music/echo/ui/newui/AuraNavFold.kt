/*
 * Row 1027 (owner 2026-12-09): «el mini reproductor y la barra de abajo exactamente igual al de BitChord, clonarlo hasta con sus
 * mismos iconos y comportamiento» — the glass bar folds on scroll.
 * Adapted from kushagrasinghx/BitChord@06b6585 (GPL-3.0): MainActivity.kt (`nestedScroll(navBarScroll)` on the pages) and
 * GlassNavBar.kt, which drives the vendored ui/components/floatingtabbar/FloatingTabBar.kt — FloatingTabBar v1.0.1 by Elyes
 * Mansour (https://github.com/elyesmansour/compose-floating-tab-bar), licensed under the Apache License, Version 2.0
 * (http://www.apache.org/licenses/LICENSE-2.0): its FloatingTabBarScrollConnection (OnScrollDown, 50 dp threshold) is
 * rewritten below as a shared object.
 */
package iad1tya.echo.music.ui.newui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import iad1tya.echo.music.constants.MiniPlayerHeight

/**
 * Whether the new design's glass bar is folded into BitChord's one row (selected tab circle, the now playing pill, the Buscar
 * circle). Snapshot state flipped by [AuraNavFoldScrollConnection] at most once per [AURA_NAV_FOLD_THRESHOLD] of scroll in
 * one direction, never per frame; its readers (the bar, the mini, the player sheet's rest in MainActivity) recompose on a flip.
 */
object AuraNavFold {
    /** The page scrolled down far enough: BitChord's `isInline`. */
    var inline by mutableStateOf(false)
        private set

    /**
     * Written by MainActivity: the new design on a phone (not wide, not TV / car) with the bottom bar shown (row 1045: every
     * page but the full-window ones, Ajustes included; row 1051: Buscar and its results too). Off, the bar is the expanded one
     * (as in beta5) and a later fold starts from expanded.
     */
    var allowed: Boolean
        get() = allowedState
        set(value) {
            if (allowedState == value) return
            allowedState = value
            if (!value) expand()
        }
    private var allowedState by mutableStateOf(false)

    /**
     * Written by MainActivity (before the player sheet's rest reads it): the bar is BitChord's GlassNavBar (row 1051: always on
     * the new design's phone on API 31+, whatever the Liquid Glass switches say, but not with the Modo alto rendimiento on). Off, nothing folds, so a later fold starts
     * from expanded (no stale fold appears when it is turned on).
     */
    var glassBar: Boolean
        get() = glassBarState
        set(value) {
            if (glassBarState == value) return
            glassBarState = value
            if (!value) expand()
        }
    private var glassBarState by mutableStateOf(false)

    /** Written by MainActivity: something is loaded, so the now playing pill sits between the two circles. */
    var hasMini by mutableStateOf(false)

    /** The bar and the mini are folded into one row. */
    val folded: Boolean get() = inline && allowed && glassBar

    /** The scroll accumulated in the current direction, in px (the connection's; only read on the main thread). */
    internal var accumulated = 0f

    /** BitChord's `expand()`: the inline tab was tapped, or folding is no longer allowed. */
    fun expand() {
        inline = false
        accumulated = 0f
    }

    internal fun fold() {
        inline = true
        accumulated = 0f
    }
}

/** BitChord's scroll threshold (`rememberFloatingTabBarScrollConnection(scrollThreshold = 50.dp)`). */
internal val AURA_NAV_FOLD_THRESHOLD: Dp = 50.dp

/**
 * Review 4: the narrowest window the bar folds in, so the folded mini's 48 dp play box is never squeezed. The folded pill is the
 * width less two sides of 28 + 48 + 14 dp (180); inside it, 12 dp before the cover, the 16:9 video cover at 48 dp (row 1045's
 * 64 dp mini: 85.33), the Cast glyph (18), the play box (48) and three 8 dp gaps: 367.33 dp before the title gets any. The
 * title ellipsizes in what is left. Narrower windows keep the expanded bar (as in beta5).
 */
internal val AURA_NAV_FOLD_MIN_WIDTH: Dp = 368.dp

/**
 * BitChord's `FloatingTabBarScrollConnection` with `OnScrollDown`: the scroll is accumulated in one direction (reset when it
 * turns), 50 dp down folds the bar and 50 dp up unfolds it. It consumes nothing. While folding is not allowed, or the bar has
 * no glass, it only resets.
 */
class AuraNavFoldScrollConnection(private val thresholdPx: Float) : NestedScrollConnection {
    override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
        // Review 3: without the glass bar nothing can fold, so `inline` never flips (no recomposition of the shell for it).
        if (!AuraNavFold.allowed || !AuraNavFold.glassBar) {
            AuraNavFold.accumulated = 0f
            return Offset.Zero
        }
        val delta = available.y
        val accumulated = AuraNavFold.accumulated
        AuraNavFold.accumulated =
            if ((accumulated > 0f && delta < 0f) || (accumulated < 0f && delta > 0f)) delta else accumulated + delta
        if (AuraNavFold.accumulated <= -thresholdPx && !AuraNavFold.inline) {
            AuraNavFold.fold()
        } else if (AuraNavFold.accumulated >= thresholdPx && AuraNavFold.inline) {
            AuraNavFold.expand()
        }
        return Offset.Zero
    }
}

/**
 * How far above the bottom bar's band the player sheet rests in the new design on a phone (MainActivity adds it over the bar's
 * height): BitChord's 8 dp between the mini and the bar. Row 1045: the mini fills its whole 64 dp slot (glass bar or not), so the
 * slot ends [AURA_NEW_DESIGN_MINI_GAP] above the band, whose capsule starts 1 dp in; folded, the slot IS the band and the pill
 * sits between the two circles.
 */
internal fun auraNewDesignMiniRest(folded: Boolean): Dp = when {
    folded -> 0.dp
    else -> MiniPlayerHeight + AURA_NEW_DESIGN_MINI_GAP
}

/** Row 1045: the 7 dp between the 64 dp mini's slot and the bar's band; MainActivity adds it to the pages' bottom inset too. */
internal val AURA_NEW_DESIGN_MINI_GAP: Dp = 7.dp

/** The connection MainActivity puts on the pages' container, so every page's scroll reaches it. */
@Composable
fun rememberAuraNavFoldScrollConnection(): AuraNavFoldScrollConnection {
    val thresholdPx = with(LocalDensity.current) { AURA_NAV_FOLD_THRESHOLD.toPx() }
    return remember(thresholdPx) { AuraNavFoldScrollConnection(thresholdPx) }
}
