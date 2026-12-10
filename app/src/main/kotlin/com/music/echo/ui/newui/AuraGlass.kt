package iad1tya.echo.music.ui.newui

import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import coil3.request.allowHardware
import coil3.request.crossfade
import iad1tya.echo.music.constants.LiquidGlassGlobalEnabledKey
import iad1tya.echo.music.utils.PrefsBridge
import iad1tya.echo.music.utils.isLocalMediaId
import dev.chrisbanes.haze.HazeProgressive
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.HazeStyle
import dev.chrisbanes.haze.HazeTint
import dev.chrisbanes.haze.haze
import dev.chrisbanes.haze.hazeChild
import iad1tya.echo.music.LocalPlayerConnection
import iad1tya.echo.music.ui.component.LocalGlassEffectConfig
import iad1tya.echo.music.utils.isLocalMediaId
import java.util.concurrent.CopyOnWriteArraySet

/**
 * REAL glass for the new shell — the 2026 premium surface (owner-approved package "A1").
 *
 * ## What this is, and what it deliberately is NOT
 * The shell's chrome (nav bar + mini pill) has been opaque on [AuraPalette.Ground] since the redesign.
 * The "liquid glass" the owner rejected TWICE was a different thing: the CLASSIC mini's
 * `LIQUID_GLASS` style (MiniPlayerBackgroundStyleKey) — a full backdrop-SAMPLING shader with drifting
 * speculars, written unrequested by the 0.6.127 migration. [AuraGlass] does not resurrect that: it
 * uses haze's `hazeChild` with the render's OWN film language (SurfaceFill alpha + hairline +
 * GroundRaised tint), so the result reads as the design's frosted pill, now with the REAL content
 * behind it — which is exactly what the reference render's `.mi` pill asks for.
 *
 * ## Thermal / battery contract (AuraBloom.kt's rule, applied to glass)
 * `hazeChild` samples the hazeSource layer ONCE per frame the chrome is visible — that is the cost,
 * and it is why this file exists instead of sprinkling `Modifier.hazeChild` anywhere:
 *  · ONLY the two always-visible chrome surfaces opt in (nav bar, mini pill). Neither scrolls, so
 *    the sampled content is usually static while idle — the cheap case in haze's own benchmarks.
 *  · No glass on scrolling lists, lyrics, or per-frame animated surfaces (the +29–45% frame-time
 *    cases in haze's published numbers). Content scrolls BEHIND the bar; the bar itself never does.
 *  · The style pins `blurRadius = 18.dp` (below haze's 20.dp default) and `noise = 0.12` — subtle,
 *    not a showcase.
 *  · API gating: haze's RenderEffect path is a no-op below API 31 on Android 12- devices; the
 *    `fallbackTint` below keeps the bar legible there instead of silently transparent.
 */

/** The single haze source for the shell chrome. Provided by MainActivity's content Box. */
val LocalShellHazeState = staticCompositionLocalOf<HazeState?> { null }

/**
 * THE PLAYER'S OWN HAZE SOURCE (owner directive 2026-08-31: "la transparencia tiene que ver la
 * parte de atrás DEL REPRODUCTOR, no la de inicio — no tiene lógica"). The expanded player draws
 * OVER the NavHost in its own sheet layer, so an overlay menu opened FROM the player must sample
 * THE PLAYER, not the shell's NavHost source (which leaves Home visible behind the glass — the
 * "no logic" the owner saw). MainActivity publishes this local when the player sheet is up;
 * overlay hosts (menu, quick-search) read it with [LocalOverlayHazeState] — player source first,
 * shell source as fallback for menus opened over normal screens.
 */
val LocalPlayerSheetHazeState = staticCompositionLocalOf<HazeState?> { null }

/**
 * What the floating overlay surfaces (menu, quick-search) should sample: the player's own source
 * when it is expanded ([LocalPlayerSheetHazeState]), else the shell's NavHost source. Read this —
 * never LocalShellHazeState directly — inside overlay hosts.
 */
val LocalOverlayHazeState = staticCompositionLocalOf<HazeState?> { null }

/**
 * Publisher side of [LocalShellScrollActive].
 *
 * SYNCHRONOUS STATE (row 196, BETA-026 recurrence): the bus used to be pull-only
 * (`isActive()` polled every 50ms by each chrome surface) and that window was MORTAL — a short
 * flick produces 1–3 scroll frames, and ONE full-screen 18dp RenderEffect pass over the
 * re-recorded NavHost source layer is enough to sig-11 the One UI 8.5 RenderThread. So the
 * aggregated result now lives in ONE global [androidx.compose.runtime.MutableState]:
 * [ScrollStateBusReporter] writes it during composition (reactively — see there) and every
 * consumer — nav bar, mini pill, global top bar, and the haze SOURCE Box in MainActivity —
 * reads it as ordinary Compose state. The drag-in edge propagates in the SAME frame, zero
 * coroutines, zero polling.
 *
 * The provider set is still kept for registry/lifecycle bookkeeping (who is composed), but it
 * is no longer the read path: [active] is.
 */
object ShellScrollBus {
    private val states = CopyOnWriteArraySet<() -> Boolean>()

    /** The single source of truth: true while ANY composed screen scrollable is mid-gesture/fling. */
    val active = androidx.compose.runtime.mutableStateOf(false)

    fun register(provider: () -> Boolean) {
        states.add(provider)
    }

    fun unregister(provider: () -> Boolean) {
        states.remove(provider)
    }

    /**
     * Aggregates one reporter's live read with every OTHER registered provider. Called from
     * [ScrollStateBusReporter]'s composition — and reading the other providers' state-reading
     * lambdas there subscribes that composition to THEIR scroll states too, which is what keeps
     * the aggregate self-healing with zero polling: any other composed screen's scroll edge
     * recomposes this trivial reporter and rewrites the one global state.
     */
    fun publish(scrolling: Boolean) {
        active.value = scrolling || states.any { it() }
    }

    /** Legacy read kept for compatibility — the state IS the bus now. */
    fun isActive(): Boolean = active.value

    /** Re-aggregate from the providers that remain composed — called after one leaves composition. */
    fun recompute() {
        active.value = states.any { it() }
    }
}

/**
 * The colour of the shell chrome's glass. Row 341 (owner 2026-10-07): with a cover playing the frost carries
 * the cover's colour ([AuraPalette.CoverGlassTint]); with none it is the raised ground it always was. The chrome
 * paints this same colour when it has no glass to draw (owner 2026-12-02), so it keeps its tint either way.
 */
val shellGlassTint: Color
    // Row 1023: in the new design the glass no longer follows the cover — BitChord's fixed container.
    get() = if (AuraFixedGlass.on) AuraFixedGlass.Container else AuraPalette.CoverGlassTint ?: AuraPalette.GroundRaised

/**
 * What the shell's liquid glass (nav capsule, mini pill, wide capsule) sits on, as a 0..1 luminance for
 * [iad1tya.echo.music.ui.component.liquidGlassInteractive]'s `backgroundLuminance` (owner 2026-12-02, «cristal
 * como Apple»: the glass lightens/darkens with the content). Battery rule (AGENTS 7): NOTHING is sampled — it
 * is the luminance of [AuraPalette.GroundBottom], the bottom tone of the ground the screens paint behind the
 * chrome, which the palette already derives ONCE per song from the artwork. Quantized to 0.05 steps inside
 * `derivedStateOf`, so the ~1 s eased ground change on a new track recomposes the glass a few times, not
 * every step, and a steady song never recomposes it.
 */
@Composable
fun rememberShellBackdropLuminance(): Float {
    val backdrop = remember {
        // Only ever UP from the neutral 0.5: the grounds are dark by construction, and below 0.5 the glass would drop
        // its blur and tint over bright scrolling covers — the bar's titles and icons must stay legible (row 341).
        androidx.compose.runtime.derivedStateOf { maxOf(0.5f, quantizeGlassLuminance(AuraPalette.GroundBottom.luminance())) }
    }
    return backdrop.value
}

/** Pure, for test: 0..1 in 0.05 steps. */
internal fun quantizeGlassLuminance(luminance: Float): Float =
    kotlin.math.round(luminance.coerceIn(0f, 1f) * 20f) / 20f

/**
 * The shell chrome's glass style: the render's frosted film — GroundRaised tinted over a modest
 * blur, with the design's hairline kept by the caller. `fallbackTint` = the same opaque
 * GroundRaised, so sub-API-31 devices see today's bar, not a hole.
 *
 * The tint sits at 0.85 (owner directive 2026-08-31: "esa transparencia sea un poco más oscura de
 * acuerdo la apariencia de la nueva interfaz") — darker than the 0.72 the chrome shipped since
 * the first glass commit, matching the new UI's darker chrome language.
 */
@Composable
fun shellGlassStyle(): HazeStyle {
    // Row 1023: BitChord's bars (haze-materials' regular over its container) in the new design.
    if (AuraFixedGlass.on) return auraFixedHazeStyle()
    val tint = shellGlassTint
    return HazeStyle(
        backgroundColor = tint,
        blurRadius = 18.dp,
        noiseFactor = 0.12f,
        tints = listOf(HazeTint(tint.copy(alpha = 0.85f))),
        fallbackTint = HazeTint(tint),
    )
}

/**
 * The glass of the floating WINDOWS (sheets, menus, dialogs): the cover GROUND the whole app is painted with
 * ([AuraPalette.WindowGlassTint]) at [AuraPalette.WindowGlassAlpha] over a wide [FLOATING_WINDOW_BLUR_DP] blur, so the screen
 * behind — the cover's bloom — reads through them in the app's own colour and the blur removes the detail that would fight
 * the text. The bars keep [shellGlassStyle] untouched. High-performance mode swaps the wide blur for a cheap one and a firmer
 * tint.
 */
@Composable
fun floatingWindowGlassStyle(): HazeStyle {
    // Row 1046: every window wears the player menu's glass, its tint included (the ground of the screen behind), never a fixed one.
    val tint = AuraPalette.WindowGlassTint
    val lean = iad1tya.echo.music.utils.rememberLeanMode()
    val alpha = if (lean) maxOf(AuraPalette.WindowGlassAlpha, FLOATING_WINDOW_LEAN_ALPHA) else AuraPalette.WindowGlassAlpha
    return HazeStyle(
        backgroundColor = tint,
        blurRadius = if (lean) 8.dp else FLOATING_WINDOW_BLUR_DP.dp,
        noiseFactor = 0.12f,
        tints = listOf(HazeTint(tint.copy(alpha = alpha))),
        // No blur available (some One UI builds): still translucent, the screen shows through a sharp window.
        fallbackTint = HazeTint(AuraPalette.FloatingWindowPlate),
    )
}

/**
 * [shellGlass] for the floating windows: same node, the window style. Row 1063: sampled at a third (outside the player), haze
 * draws its noise in that small layer and scales it up into ~9 px squares — the grain the owner saw on «Pedir música» — so
 * that path draws no noise and is as smooth as the player menu's full-scale glass.
 */
@Composable
fun Modifier.floatingWindowGlass(state: HazeState?): Modifier {
    if (state == null) return this
    if (AuraFixedGlass.windowGlassOn) return auraFixedHaze(state, floatingWindowGlassStyle().copy(noiseFactor = 0f))
    return hazeChild(state = state, style = floatingWindowGlassStyle())
}

/**
 * Marks the CONTENT that the shell chrome samples. Put it on the Box that hosts the scaffold body —
 * NOT on the nav bar. Null-safe: when no source is provided (e.g. a preview) this is a no-op.
 */
fun Modifier.shellHazeSource(state: HazeState?): Modifier =
    if (state == null) this else haze(state)

/**
 * The chrome's glass, ALWAYS SAMPLING (owner directive 2026-08-31: "si me desplazo se desactiva
 * y eso no tiene que ser así" — the chrome must never lose its transparency during scrolls).
 *
 * EVIDENCE THIS IS SAFE NOW (row 196's history): the sig-11 never came from the chrome — the
 * owner's stable vc975 ran nav bar + pill sampling through every scroll for WEEKS without a
 * single native crash; the crashes arrived with the DETAIL bars (hazeChild DESCENDANTS of the
 * source, haze#276's forbidden pattern) and died with them (row 196) + the 1.0.2→1.7.2 upgrade
 * (the Samsung shader fix, #528). The freeze was defense-in-depth while the root cause was
 * uncertain; with haze 1.7.2 this is exactly the pattern SimpMusic runs in production (its one
 * persistent glass surface samples over scrolling lists). The chrome does not ride the scroll bus.
 */
@Composable
fun Modifier.shellGlass(state: HazeState?): Modifier {
    if (state == null) return this
    val style = shellGlassStyle()
    if (AuraFixedGlass.on) return auraFixedHaze(state, style)
    return hazeChild(state = state, style = style)
}

/**
 * Detail-bar glass (title bars over scrolling content — registry row 196). Same haze recipe as the
 * shell chrome, PLUS two safeguards the nav bar never needed:
 *
 * 1. PROGRESSIVE BLUR: the bar fades from blurred at its base to clear at its top, the iOS/Samsung
 *    title-bar look. This is not cosmetic: on One UI 8.5 the owner saw "transparency without blur"
 *    — the bar was sampling, but the 18dp uniform blur read as a flat tint over album-art colors.
 *    The progressive gradient makes the blur VISIBLE and cuts the sampled area (upper rows barely
 *    blur), which also lowers the per-frame sampling cost on the render thread.
 * 2. Masked to the bar's own bounds: the detail bar sits INSIDE the haze-source Box, over content
 *    that scrolls under it. Bounding the effect keeps the sampled layer allocation small and
 *    bounded (the nav bar's cost, not "the whole screen every frame").
 *
 * Null-safe like [shellGlass]: no source → caller's opaque fallback.
 */
@Composable
fun Modifier.detailShellGlass(state: HazeState?): Modifier {
    if (state == null) return this
    val style = shellGlassStyle()
    return hazeChild(
        state = state,
        style = style,
    ) {
        progressive = HazeProgressive.verticalGradient(
            startIntensity = 1f,
            endIntensity = 0.55f,
        )
    }
}

/**
 * Publishes a scroll state to the [ShellScrollBus] while composed — screens put it next to their Lazy lists.
 *
 * SYNCHRONOUS WRITE (row 196, BETA-026 recurrence): the reporter no longer merely registers the
 * lambda for a 50ms poll to find — it writes the aggregate DURING COMPOSITION. This works and is
 * reactive because the call-sites pass lambdas that READ COMPOSE STATE (`{ listState.isScrollInProgress }`):
 * calling `isScrolling()` in the body of this composable subscribes this composition to
 * `isScrollInProgress`, so the moment the gesture starts, `isScrollInProgress` flips true, THIS
 * composable recomposes (it is the only thing that does — the lambda is otherwise a cheap read),
 * and [ShellScrollBus.active] is set true IN THE SAME FRAME the scroll does. Every consumer
 * reading [ShellScrollBus.active] (nav bar, mini pill, global top bar, the haze source Box)
 * recomposes in that same frame pass. The old 50ms poll needed 1–3 scroll frames to notice a
 * flick — and ONE frame of an 18dp RenderEffect over the re-recorded NavHost layer is the sig-11.
 */
@Composable
fun ScrollStateBusReporter(isScrolling: () -> Boolean) {
    // Read in the composition body: with a `{ listState.isScrollInProgress }` lambda this
    // subscribes to the scroll state itself — the write below is not a one-shot, it re-runs on
    // every gesture edge. Screen call-sites must keep passing state-reading lambdas (they all do).
    val scrolling = isScrolling()
    ShellScrollBus.publish(scrolling)
    // Keyed on Unit, NOT on isScrolling: the call-sites pass a fresh lambda instance on every
    // screen recomposition (the literal `{ listState.isScrollInProgress }` captures listState),
    // so keying on the lambda would unregister/re-register the provider on EVERY screen
    // recomposition — and the dispose-side recompute() below would briefly drop this provider
    // from the aggregate MID-GESTURE, un-freezing the chrome while the source still mutates.
    // Unit ties register/unregister to the reporter's real composition lifetime (enter/leave),
    // which is the only moment the set's membership — and therefore the aggregate — truly changes.
    DisposableEffect(Unit) {
        ShellScrollBus.register(isScrolling)
        // Leaving composition: this reporter's provider must stop counting. Re-aggregate from
        // the remaining registered providers — the ones still composed — so the bus never stays
        // stuck true after the scrolling screen goes away (e.g. navigating away mid-fling).
        onDispose {
            ShellScrollBus.unregister(isScrolling)
            ShellScrollBus.recompute()
        }
    }
}

// ── Floating action buttons: the mini player's cover-blur skin (owner directive 2026-08-30) ───────
//
// "los BOTONES FLOTANTES los quiero con el mismo blur que le pusiste al mini reproductor" — the
// owner is asking for the pill's own technique, NOT for a new haze surface. The mini pill's
// "Desenfoque" is the CURRENT TRACK'S COVER, decoded once at 128×128 and blurred once with the
// NATIVE `Modifier.blur(30.dp)` under a frost tint (AuraShell.kt → AuraGroundLayer /
// AuraCoverGround). That technique works on every OEM — it is the same `Modifier.blur` the
// expanded player's covers use — and its cost is one static bitmap per track, zero per-frame work.
//
// ## Why this lives in AuraGlass.kt but does NOT touch haze
// Registry row 196 forbids adding hazeChild surfaces while the native sig-11 audit is open: every
// additional sampler multiplies the re-recorded source layer's cost on One UI 8.5. This skin never
// calls haze/hazeSource/hazeChild — it paints its OWN backdrop (the cover), so there is nothing to
// sample. A FAB is also 52–56 dp against the pill's full width: sampling the screen behind a
// floating button would be the most expensive blur in the app for the least visible one.
//
// ## Thermal contract (AGENTS rule 7)
// ONE 128×128 decode per track — byte for byte the request `AuraCoverGround` makes
// (AuraPlayer.kt:2419: `.size(128, 128).allowHardware(false).crossfade(false)`), so it shares the
// same Coil memory-cache slot the pill and the bloom already fill: for a track whose ground has
// resolved, this costs NO decode at all. The blur rasterizes once per bitmap; a static image under
// `Modifier.blur` does not re-run the RenderEffect on frames where nothing invalidates it, and a
// FAB neither scrolls nor animates per frame. No animation is attached to the skin — the buttons
// keep exactly the motion they already had.

/*
 * RETIRED 2026-08-31 (owner's final direction): the cover-blur skins (AuraFabCoverSkin + the
 * cover plates) are gone — the owner chose REAL liquid glass for the FABs (the shell glass: same
 * haze source the nav bar samples, no-flicker row-196 contract) and the translucent frost for
 * the menus. This block stays only as the tombstone; the functions below were the cover-skin
 * resolver chain (fabBlurSkinActive / currentFabCoverUrl / fabBlurSkinOn / FabSkinBlur /
 * FabSkinTint / AuraFabCoverSkin) and were removed with their tests (AuraFabCoverSkinTest).
 */

