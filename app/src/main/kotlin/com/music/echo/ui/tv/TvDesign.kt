package iad1tya.echo.music.ui.tv

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.layout
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import iad1tya.echo.music.license.LicenseLogic
import iad1tya.echo.music.ui.screens.Screens
import iad1tya.echo.music.ui.theme.AppFontFamily

// ──────────────────────────────────────────────────────────────────────────────────────────────────
// The TV shell, rebuilt in the style of Spotify on Google TV (owner 2026-12-03: «la que está ahorita en modo TV elimínala y
// reconstrúyela al estilo de Spotify de Google TV»). Everything in this package composes ONLY when the TV form is active
// (`rememberIsTvShell()`: a real Android TV in «Automático», or «Tipo de aparato» = TV); phones, foldables, tablets and car
// head units never reach it.
//
// No Spotify branding (owner decision 2): a flat dark grey ground, the focused item's artwork faded behind, white focus
// outlines, and Aura's own accent ([iad1tya.echo.music.ui.newui.AuraPalette.Teal]) on the big play button. No blur, no glass
// and nothing sampled per frame (AGENTS rule 7: TV GPUs are weak).
// ──────────────────────────────────────────────────────────────────────────────────────────────────

/** Flat colours of the TV shell. The ground is a dark grey, not the phone's near-black (the reference photos). */
internal object TvColors {
    val Ground = Color(0xFF262626)
    val GroundRaised = Color(0xFF3A3A3A)
    val OnGround = Color.White
    val OnGroundMuted = Color(0xFFB3B3B3)
    val OnFocus = Color(0xFF121212)
    val FocusOutline = Color.White
}

internal object TvSpacing {
    /** Side margin of every TV screen: TVs cut the picture edges (overscan), so nothing sits closer than this. */
    val Edge: Dp = 48.dp
    val ShelfGap: Dp = 20.dp
    val CardGap: Dp = 18.dp
}

internal object TvShapes {
    val Card = RoundedCornerShape(6.dp)
    val Pill = RoundedCornerShape(50)
}

internal object TvType {
    val Hero = TextStyle(fontFamily = AppFontFamily, fontWeight = FontWeight.Bold, fontSize = 40.sp, lineHeight = 46.sp)
    val Title = TextStyle(fontFamily = AppFontFamily, fontWeight = FontWeight.Bold, fontSize = 30.sp, lineHeight = 36.sp)
    val Shelf = TextStyle(fontFamily = AppFontFamily, fontWeight = FontWeight.Bold, fontSize = 20.sp, lineHeight = 26.sp)
    val CardTitle = TextStyle(fontFamily = AppFontFamily, fontWeight = FontWeight.SemiBold, fontSize = 15.sp, lineHeight = 20.sp)
    val CardSubtitle = TextStyle(fontFamily = AppFontFamily, fontWeight = FontWeight.Normal, fontSize = 13.sp, lineHeight = 17.sp)
    val Body = TextStyle(fontFamily = AppFontFamily, fontWeight = FontWeight.Medium, fontSize = 15.sp, lineHeight = 21.sp)
    val Label = TextStyle(fontFamily = AppFontFamily, fontWeight = FontWeight.SemiBold, fontSize = 15.sp, lineHeight = 20.sp)
    val Time = TextStyle(fontFamily = AppFontFamily, fontWeight = FontWeight.Medium, fontSize = 13.sp, lineHeight = 16.sp)
}

/** Height the top bar takes over every TV screen; the screens are laid out below it. */
internal val TvTopBarHeight: Dp = 76.dp

/** Square card of a shelf (Inicio, Novedades, artist, search results). */
internal val TvCardWidth: Dp = 150.dp

/** Pixels asked for a card's artwork: the card is ~150 dp, ~300 px on a 1080p TV (density 2). */
internal const val TV_CARD_DECODE_PX = 320

/** Pixels asked for the faded backdrop and the big covers (album, player). Faded and on a TV: no need for more. */
internal const val TV_BACKDROP_DECODE_PX = 720

/** How long a focused card must stay focused before the backdrop follows it: scrolling a shelf never reloads per card. */
internal const val TV_BACKDROP_DEBOUNCE_MS = 150L

/** Crossfade of the backdrop when it does change. */
internal const val TV_BACKDROP_FADE_MS = 400

/** Focused cards, chips and buttons grow a little, like the reference (drawn as a layer scale, never a re-layout). */
internal const val TV_FOCUS_SCALE = 1.08f
internal const val TV_FOCUS_ANIM_MS = 120

/**
 * The five destinations of the top bar, in the owner's order (decision 1, 2026-12-03): Inicio · Buscar · Novedades ·
 * Tu biblioteca · Juntos. Ajustes and the account live behind the avatar.
 */
internal val TvTopBarTabs: List<Screens> = listOf(
    Screens.Home,
    Screens.Search,
    Screens.Novedades,
    Screens.Library,
    Screens.ListenTogether,
)

/**
 * The tab order the screen transitions read their direction from (`MainActivity`'s NavHost): the TV top bar's own order in
 * the TV shell, the phone bar's ([phoneOrder]) everywhere else. Pure, for test.
 */
internal fun tvTabTransitionOrder(tvShell: Boolean, phoneOrder: List<Screens>): List<Screens> =
    if (tvShell) TvTopBarTabs else phoneOrder

/** A tab is lit on its own route and on any route below it (`library/...`). Pure, for test. */
internal fun tvTabSelected(currentRoute: String?, tabRoute: String): Boolean =
    currentRoute != null && (currentRoute == tabRoute || currentRoute.startsWith("$tabRoute/"))

/**
 * The «Suscripción Pro» pill of the top bar shows ONLY in demo mode (owner decision 2). Reads the licence state the gate
 * already resolved; never changes it. Pure, for test.
 */
internal fun tvShowsProPill(requireSubscription: Boolean, lastState: LicenseLogic.AppState?): Boolean =
    requireSubscription && lastState == LicenseLogic.AppState.DEMO

/** Remaining time of the player's «-mm:ss» label. Never negative, and 0 while the duration is unknown. Pure, for test. */
internal fun tvRemainingMs(positionMs: Long, durationMs: Long): Long =
    if (durationMs <= 0L) 0L else (durationMs - positionMs.coerceIn(0L, durationMs))

/** Progress of the player's bar, 0..1. Pure, for test. */
internal fun tvProgressFraction(positionMs: Long, durationMs: Long): Float =
    if (durationMs <= 0L) 0f else (positionMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f)

/** A focused element's pop: a layer scale read at draw time, so a focus move never re-lays out a row. */
@Composable
internal fun Modifier.tvFocusScale(focused: Boolean, scale: Float = TV_FOCUS_SCALE): Modifier {
    val s by animateFloatAsState(
        targetValue = if (focused) scale else 1f,
        animationSpec = tween(TV_FOCUS_ANIM_MS),
        label = "tvFocusScale",
    )
    return this.graphicsLayer {
        scaleX = s
        scaleY = s
    }
}

/**
 * Lets a screen's backdrop run up under the top bar (the reference's artwork reaches the top of the screen) while the
 * screen itself is laid out below it: measured [TvTopBarHeight] taller and placed that much higher.
 */
internal fun Modifier.tvBleedUnderTopBar(): Modifier = this.layout { measurable, constraints ->
    val extra = TvTopBarHeight.roundToPx()
    val height = if (constraints.hasBoundedHeight) constraints.maxHeight + extra else constraints.maxHeight
    val placeable = measurable.measure(constraints.copy(minHeight = height, maxHeight = height))
    layout(placeable.width, (placeable.height - extra).coerceAtLeast(0)) {
        placeable.place(0, -extra)
    }
}

/**
 * The page's dark grey ground, painted from the top of the screen: over the page AND up under the top bar. The screens are laid
 * out below the bar, so a page that only painted its own box left the window's darker colour under the bar — a band with a
 * hard edge, cut at the backdrop's left side (the owner's photos 2026-12-03: «los cortes en el fondo»). One draw call, no
 * layer.
 */
internal fun Modifier.tvGround(): Modifier = this.drawBehind {
    val bar = TvTopBarHeight.toPx()
    drawRect(color = TvColors.Ground, topLeft = Offset(0f, -bar), size = Size(size.width, size.height + bar))
}
