package iad1tya.echo.music.ui.newui

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import iad1tya.echo.music.LocalPlayerConnection
import iad1tya.echo.music.constants.AppThemePresetKey
import iad1tya.echo.music.constants.AuraNewDesignDefault
import iad1tya.echo.music.constants.AuraNewDesignKey
import iad1tya.echo.music.constants.DynamicThemeKey
import iad1tya.echo.music.constants.PureBlackKey
import iad1tya.echo.music.constants.LiquidGlassGlobalEnabledKey
import iad1tya.echo.music.constants.SelectedThemeColorKey
import iad1tya.echo.music.constants.ThumbnailCornerRadiusKey
import iad1tya.echo.music.extensions.metadata
import iad1tya.echo.music.models.MediaMetadata
import iad1tya.echo.music.ui.component.ColorPickerConversions
import iad1tya.echo.music.ui.component.LocalLyricsFontFamily
import iad1tya.echo.music.ui.component.LocalLyricsInk
import iad1tya.echo.music.ui.theme.AppFontFamily
import iad1tya.echo.music.ui.theme.CustomThemeRoles
import iad1tya.echo.music.ui.theme.DefaultThemeColor
import iad1tya.echo.music.ui.theme.ThemePreset
import iad1tya.echo.music.ui.theme.contrastRatio
import iad1tya.echo.music.ui.theme.effectiveAuraGround
import iad1tya.echo.music.ui.theme.ensureLegibleOn
import iad1tya.echo.music.ui.theme.rememberCustomThemeRoles
import iad1tya.echo.music.ui.utils.listCoverUrl
import iad1tya.echo.music.ui.utils.rememberIsTvOrCar
import iad1tya.echo.music.utils.PrefsBridge
import iad1tya.echo.music.utils.isWindowBlurSupported
import iad1tya.echo.music.utils.rememberEnumPreference
import iad1tya.echo.music.utils.rememberPreference
import kotlinx.coroutines.delay

/**
 * The "Interfaz nueva" palette, transcribed 1:1 from the reference render
 * (`8-DISENO-REAL-con-iconos.html`, `:root` custom properties).
 *
 * Three accents and one ground. NOTHING else is a brand colour: the gradient play button is the only
 * full-colour element on a screen, everything else is white at a low alpha over [Ground].
 *
 * Screen agents: never hard-code a hex. Use these values or the derived helpers below, so a palette
 * tweak lands everywhere at once.
 *
 * ## THE THREE ACCENTS AND THE GROUND ARE NO LONGER CONSTANTS (0.6.147)
 * They were, and that was the owner's original complaint coming back through the side door: he picks
 * one of the 46 swatches (or types a hex, or leaves the dynamic artwork/wallpaper accent on), the ~89
 * classic screens and every dialog repaint, and the redesign stayed a fixed teal because ~143 call
 * sites read `AuraPalette.Teal` / `.Blue` / `.Violet` from this object. The same shape of bug hid
 * AMOLED: `PureBlackKey` moved `colorScheme.surface` to black while the new screens kept painting
 * [Ground] (`#060A12`), so dragging the queue up went pure black and dragging it back down brought the
 * blue-black ground back, in one gesture.
 *
 * Both are fixed HERE, in one file, rather than at 143 call sites:
 *  · [Teal] / [Blue] / [Violet] and everything derived from them read [accent], a snapshot-backed value.
 *  · [Ground] / [GroundRaised] read [pureBlackGround], likewise.
 *  · [AuraPaletteSync] resolves both ONCE per theme change and writes them. It is called from
 *    every host in `NewUiHosts.kt` (so each screen has them before it composes), from the root of
 *    `MainActivity` and from the shell (`AuraNavigationBar`, `AuraMiniPlayer`).
 *
 * Because the reads happen inside composition and inside draw lambdas, a theme change repaints every
 * surface with no per-frame work and no call-site edits.
 */
object AuraPalette {

    // ── The literals of the render. Private: they are the FALLBACK, not the value. ────────────────

    /** `--teal:#3FE7CE` — the render's primary accent. */
    private val BrandTeal = Color(0xFF3FE7CE)

    /** `--blue:#2FA6F0` — the render's middle gradient stop. */
    private val BrandBlue = Color(0xFF2FA6F0)

    /** `--violet:#6A5BFF` — the render's end gradient stop. */
    private val BrandViolet = Color(0xFF6A5BFF)

    /**
     * `--deep:#060A12` — the ground. Blue-biased near-black, deliberately NOT pure black: the ambient
     * bloom needs something to sit on. Do not swap this for [Color.Black] — except through AMOLED,
     * which is the user asking for exactly that (see [pureBlackGround]).
     */
    private val BrandGround = Color(0xFF060A12)

    /** Slightly lifted ground used by the merged player menu sheet (`background:#080D18` in the render). */
    private val BrandGroundRaised = Color(0xFF080D18)

    /** `color:#EAF2FF` — shipped foreground on [BrandGround]. */
    private val BrandOnGround = Color(0xFFEAF2FF)

    /** Knob colour of a switch and the ink INSIDE the gradient play button (`#061018`). */
    private val BrandOnAccent = Color(0xFF061018)

    /**
     * AMOLED's raised ground. NOT [Color.Black]: the mini-player pill and the player menu sheet stand
     * ON the ground and would disappear into it. Six levels of grey is the smallest lift that still
     * leaves an OLED pixel effectively off.
     */
    private val AmoledGroundRaised = Color(0xFF060606)

    // ── Resolved state. Written only by [AuraPaletteSync]. ────────────────────────────────────────

    /** The three accents in force, plus everything derived from them, resolved once per theme change. */
    private var accent by mutableStateOf(AuraAccent.Brand)

    /** True while "Negro puro (AMOLED)" is on, which is the only thing that moves the ground past overrides. */
    private var pureBlackGround by mutableStateOf(false)

    /**
     * Per-role overrides from Tema ▸ Personalizar roles. [CustomThemeRoles.None] keeps every getter
     * on the shipped literals (flag-off / never customized).
     */
    private var roleOverrides by mutableStateOf(CustomThemeRoles.None)

    /**
     * Soft ink derived from the now-playing cover (same extraction as the ambient bloom). Null when
     * nothing is playing or the cover has not resolved — then [BrandOnGround] ships. User role
     * overrides still win in [OnGround].
     */
    private var artworkInk by mutableStateOf<Color?>(null)

    /**
     * Owner 2026-10-06: *"la veo muy oscura… que los colores animados que generan las portadas sean más
     * notables"*. The ground tinted with the now-playing cover's hue ([auraArtworkGround]) — a deep colour
     * about twice as light as [BrandGround] instead of the same blue-black for every song. Null when
     * nothing is playing, with AMOLED, or with a custom Fondo: then the ground is exactly what shipped.
     */
    private var artworkGround by mutableStateOf<Color?>(null)

    /**
     * Owner 2026-10-09 (*"que sea más vasto"*): the BOTTOM tone of the two-tone cover ground — the cover's
     * second colour at the same perceptual lightness as [artworkGround], so text contrast is the same top
     * and bottom. Null = a flat ground (no cover, AMOLED, custom Fondo).
     */
    private var artworkGroundBottom by mutableStateOf<Color?>(null)

    /** The cover's light-carrying colours, each ≥ 3:1 on the ground, for the timeline gradient. */
    private var coverSpectrum by mutableStateOf<List<Color>?>(null)

    /** Row 1022: [artworkGround] is the new design's flat TIDAL-like ground of the song playing. */
    private var flatCoverGround by mutableStateOf(false)

    /** Row 1028: the song playing's flat tone, the player's own ground ([PlayerGround]); null outside the new design's flat ground. */
    private var playerGroundTarget by mutableStateOf<Color?>(null)

    /** Row 1028: a second ground the same ink and text steps must read on — the split player pane beside a page. */
    private var paneGround by mutableStateOf<Color?>(null)

    /**
     * Row 1028 (2nd review): the ground the PAGES paint ([PageGround]) — the page's own flat tone, else the song's, else BitChord's
     * black — which stays put while the player shows over or beside the page; null outside the new design's flat ground.
     */
    private var pageGroundTarget by mutableStateOf<Color?>(null)

    /**
     * Row 1028 (2nd review): the player is on screen (its sheet not collapsed, or the split pane beside a page) — the palette is
     * then the song's. Read (unobserved) only by [apply] to cut (not ease) the switch: the copies of [AuraPaletteSync] all pass
     * the same value, so only the first apply after the switch sees the change.
     */
    private var playerShownNow by mutableStateOf(false)

    // Row 1028: on the new design's flat ground the accents ease with the ground (one [AuraAccent] per transition step, never
    // per frame). Only [apply] and [stepGroundTransition] touch them; snapshot state, so a discarded composition discards them too.
    private var accentTarget by mutableStateOf(AuraAccent.Brand)
    private var fromAccent by mutableStateOf<AuraAccent?>(null)

    // ── Track-change transition (owner 2026-10-09) ──────────────────────────────────────────────────
    // The lobes always dissolved over ~1 s on a track change, but the flat ground and the cover-tinted ink
    // JUMPED — a full-screen colour cut under a slow dissolve. Now they ease too: [apply] samples what is
    // on screen ("from") and [stepGroundTransition] walks [transition] 0→1 in [GROUND_TRANSITION_STEPS]
    // quantised steps: every step is ONE snapshot write, so the screens that read these colours recompose at
    // most 16 times per track change, never per frame (row 1047: only the player's ground, read while drawing,
    // follows [drawTransition] on every frame of the ease).
    private var fromGround by mutableStateOf(BrandGround)
    private var fromGroundBottom by mutableStateOf(BrandGround)
    private var fromGroundRaised by mutableStateOf(BrandGroundRaised)
    private var fromInk by mutableStateOf(BrandOnGround)
    private var fromScreenBloom by mutableFloatStateOf(1f)
    private var fromCoverGlass by mutableStateOf<Color?>(null)
    private var fromPlayerGround by mutableStateOf(BrandGround)
    private var fromPageGround by mutableStateOf(BrandGround)
    private var textAlphaTarget by mutableStateOf(AuraTextAlphas.Default)
    private var fromTextAlphas by mutableStateOf(AuraTextAlphas.Default)
    private var transition by mutableFloatStateOf(1f)
    private var transitionStartMs = TRANSITION_NOT_STARTED

    /**
     * Row 1047 (owner 2026-12-09, «no es fluido, se ven los cuadros por segundo»): the same ease, not quantised, advanced on
     * every frame while it runs. Read only while drawing ([PlayerGroundDrawn]): it redraws the player's ground, never
     * recomposes; at rest nothing reads a frame.
     */
    private var drawTransition by mutableFloatStateOf(1f)

    /**
     * "Radio de esquina de la miniatura" ([ThumbnailCornerRadiusKey]) resolved into the two shapes the
     * redesign cuts its covers with. Held as the finished shapes, not as the multiplier: they are read
     * from composition bodies and from `.clip(…)` chains on every row of every list.
     */
    private var corners by mutableStateOf(AuraCoverCorners.Render)

    /**
     * Applied as a plain (idempotent) write from [AuraPaletteSync], which composes BEFORE the surfaces
     * that read these — so a theme change lands within the same composition pass instead of one frame
     * later. Writing only on a real change is what keeps it from looping.
     */
    internal fun apply(
        next: AuraAccent,
        pureBlack: Boolean,
        coverCorners: AuraCoverCorners,
        roles: CustomThemeRoles = CustomThemeRoles.None,
        artworkInk: Color? = null,
        artworkGround: Color? = null,
        artworkGroundBottom: Color? = null,
        spectrum: List<Color>? = null,
        /** True from [AuraPaletteSync]: ease ground + ink to the new cover instead of cutting. */
        animate: Boolean = false,
        flatGround: Boolean = false,
        /** Row 1028: the song playing's flat tone ([PlayerGround]); null = the player paints [Ground]. */
        playerGround: Color? = null,
        /** Row 1028: a second ground the ink and the text steps must also read on (the split player pane beside a page). */
        besideGround: Color? = null,
        /**
         * Row 1028 (2nd review): the player is on screen, so this apply carries the song's palette. Its switch is CUT, one write,
         * not eased: an ease would recolour the whole app 16 times during the sheet's drag, and the open player would show the
         * page's accents for a second on the song's ground.
         */
        playerShown: Boolean = false,
        /** Row 1028 (2nd review): the pages' own ground ([PageGround]); null = they paint [Ground]. */
        pageGround: Color? = null,
    ) {
        val switched = Snapshot.withoutReadObservation { playerShownNow } != playerShown
        if (switched) playerShownNow = playerShown
        val ease = animate && !switched
        if (pureBlackGround != pureBlack) pureBlackGround = pureBlack
        if (corners != coverCorners) corners = coverCorners
        if (roleOverrides != roles) roleOverrides = roles
        if (coverSpectrum != spectrum) coverSpectrum = spectrum
        val groundMoves = this.artworkInk != artworkInk ||
            this.artworkGround != artworkGround ||
            this.artworkGroundBottom != artworkGroundBottom ||
            flatCoverGround != flatGround ||
            playerGroundTarget != playerGround ||
            paneGround != besideGround ||
            pageGroundTarget != pageGround
        // Row 1028: on the flat ground the accents ease with the ground they come from (page tone ↔ song tone ↔ black);
        // anywhere else, and for a change of theme alone, they move at once as before.
        if (ease && groundMoves && flatGround && (accentTarget != next || fromAccent != null)) {
            fromAccent = Snapshot.withoutReadObservation { accent }
            accentTarget = next
        } else if (accentTarget != next || (fromAccent != null && !ease)) {
            fromAccent = null
            accentTarget = next
            accent = next
        }
        if (groundMoves) {
            if (ease) {
                // Sample what is on screen NOW — mid-transition included, so a fast skip never jumps.
                // Without read observation: the caller is a composition, which must not subscribe to the
                // transition it is starting.
                Snapshot.withoutReadObservation {
                    // Row 1065 (review 2): on the flat new design from what is DRAWN ([GroundDrawn]), like the page's and the
                    // player's grounds below, so a skip mid-fade never jumps the overlays back a step against them.
                    val drawn = if (pageGroundTarget != null) drawTransition else transition
                    val ground = eased(fromGround, groundTarget, drawn)
                    val bottom = eased(fromGroundBottom, groundBottomTarget, drawn)
                    val raised = eased(fromGroundRaised, groundRaisedTarget)
                    val ink = eased(fromInk, inkTarget)
                    val bloom = ScreenBloom
                    // Row 1022: the glass eases only across a switch between the flat ground and the previous recipe
                    // (or while such an ease is still running); never with the previous design alone.
                    val glass = if (flatCoverGround != flatGround || (fromCoverGlass != null && transition < 1f)) {
                        // No cover glass yet: the chrome's own fallback, the raised ground (AuraGlass.shellGlassTint).
                        CoverGlassTint ?: raised
                    } else {
                        null
                    }
                    // Row 1296: before the split cards' darkening, which is drawn over the ease, not part of it.
                    val player = playerGroundEased
                    val page = pageGroundEased
                    fromGround = ground
                    fromGroundBottom = bottom
                    fromGroundRaised = raised
                    fromInk = ink
                    fromPlayerGround = player
                    fromPageGround = page
                    val alphas = textAlphas
                    fromScreenBloom = bloom
                    fromCoverGlass = glass
                    fromTextAlphas = alphas
                }
                transitionStartMs = TRANSITION_NOT_STARTED
                transition = 0f
                drawTransition = 0f
            }
            this.artworkInk = artworkInk
            this.artworkGround = artworkGround
            this.artworkGroundBottom = artworkGroundBottom
            flatCoverGround = flatGround
            playerGroundTarget = playerGround
            paneGround = besideGround
            pageGroundTarget = pageGround
            if (!ease) fromCoverGlass = null
            // Row 1022: once per change, off the previous design entirely (Default there, the literals of row 341).
            val alphas = if (flatGround && artworkGround != null) {
                flatTextAlphasOn(roles.onBackground ?: artworkInk ?: BrandOnGround, artworkGround)
                    .atLeast(besideGround?.let { flatTextAlphasOn(roles.onBackground ?: artworkInk ?: BrandOnGround, it) })
            } else {
                AuraTextAlphas.Default
            }
            if (textAlphaTarget != alphas) textAlphaTarget = alphas
            if (!ease && fromTextAlphas != alphas) fromTextAlphas = alphas
        }
        // A direct (non-animated) apply — tests, [reset], the player showing or hiding — always lands on the target, even
        // mid-transition.
        if (!ease && transition < 1f) transition = 1f
        if (!ease && drawTransition < 1f) drawTransition = 1f
    }

    /**
     * Advances the track-change transition to [nowMs] (uptime). Returns true once it has finished. Driven
     * by [AuraPaletteSync] once per frame while it runs; idempotent, so several syncs composed at
     * once (gate, nav bar, mini player) can all drive it without speeding it up.
     */
    internal fun stepGroundTransition(nowMs: Long): Boolean {
        if (transition >= 1f) return true
        if (transitionStartMs == TRANSITION_NOT_STARTED) transitionStartMs = nowMs
        val smooth = groundTransitionEase(nowMs - transitionStartMs)
        if (smooth > drawTransition) drawTransition = smooth
        val next = groundTransitionProgress(nowMs - transitionStartMs)
        if (next > transition) {
            transition = next
            fromAccent?.let { from ->
                accent = if (next >= 1f) accentTarget else AuraAccent.mix(from, accentTarget, next)
                if (next >= 1f) fromAccent = null
            }
        }
        return next >= 1f
    }

    /**
     * Row 1028: the ground of the full-screen player and its queue — the song playing's flat tone, eased like [Ground], even
     * while the page beside it (split pane) or under it wears its own; [Ground] itself outside the new design's flat ground.
     */
    val PlayerGround: Color
        get() = playerGroundTarget?.let { eased(fromPlayerGround, it) } ?: Ground

    /** Row 1047: [PlayerGround] on the unquantised ease — for draw-phase reads only (each frame of the ease is one redraw). */
    val PlayerGroundDrawn: Color
        get() = splitCardTone(playerGroundEased)

    /** Row 1296: [PlayerGroundDrawn] without the split cards' darkening — what a new ease starts from. */
    private val playerGroundEased: Color
        get() = playerGroundTarget?.let { eased(fromPlayerGround, it, drawTransition) } ?: Ground

    /**
     * Row 1028 (2nd review): the ground of the pages ([auraGroundFill] and the detail pages' own plates and scrims) — the page's
     * flat tone (else the song's, else BitChord's black), eased like [Ground] on a change of page or song, and left where it is
     * when the player shows over or beside the page (only the palette switches to the song's then). [Ground] itself outside the
     * new design's flat ground.
     */
    val PageGround: Color
        get() = pageGroundTarget?.let { eased(fromPageGround, it) } ?: Ground

    /** Row 1065: [PageGround] on the unquantised ease, like [PlayerGroundDrawn] — for the screens' fill, read only while drawing. */
    val PageGroundDrawn: Color
        get() = splitCardTone(pageGroundEased)

    /** Row 1296: [PageGroundDrawn] without the split cards' darkening — what a new ease starts from. */
    private val pageGroundEased: Color
        get() = pageGroundTarget?.let { eased(fromPageGround, it, drawTransition) } ?: PageGround

    /**
     * Row 1296 (owner 2026-12-14, unfolded foldable / tablet, «Opción 2»): how far the split player's two cards show, 0..1 — set
     * by [AuraSplitCardsFrame] while it is composed, null otherwise (phone, TV, car, the full-screen wide player). Read only by
     * the draw-phase grounds ([PageGroundDrawn], [PlayerGroundDrawn], [GroundDrawn]): the two cards' grounds then darken with
     * the frame, a redraw per frame of the sheet's flip, nothing at rest and nothing recomposed.
     */
    internal var splitCardsShown by mutableStateOf<(() -> Float)?>(null)

    /** [tone] darkened as the split cards show ([auraSplitCardTone]); unchanged off the new design's deep ground. */
    private fun splitCardTone(tone: Color): Color {
        val shown = splitCardsShown ?: return tone
        return if (flatCoverGround) auraSplitCardTone(tone, shown()) else tone
    }

    /** The bottom tone of the pages' ground: [PageGround] on the (flat) new design, else [GroundBottom]. */
    val PageGroundBottom: Color
        get() = if (pageGroundTarget != null) PageGround else GroundBottom

    private val groundTarget: Color get() = artworkGround ?: BrandGround
    private val groundBottomTarget: Color get() = artworkGroundBottom ?: groundTarget
    private val groundRaisedTarget: Color
        get() = artworkGround?.let {
            // Row 1028: on BitChord's black there is nothing darker — AMOLED's lift, for the same reason as AMOLED's.
            if (flatCoverGround && it == BitChordPageBlack) AmoledGroundRaised
            // Row 1022: the flat ground is lighter, so its raised step goes DOWN — the ink, ≥ 4.5:1 on the ground, keeps it here.
            else if (flatCoverGround) Color.Black.copy(alpha = FLAT_RAISED_SHADE).compositeOver(it)
            else Color.White.copy(alpha = 0.04f).compositeOver(it)
        } ?: BrandGroundRaised
    private val inkTarget: Color get() = artworkInk ?: BrandOnGround

    /** [to] once the transition is over; until then the Oklab mix (Compose's [lerp]) from [from]. */
    private fun eased(from: Color, to: Color, p: Float = transition): Color {
        return when {
            p >= 1f -> to
            p <= 0f -> from
            else -> lerp(from, to, p)
        }
    }

    /** Test / process hook: back to the shipped literals. */
    internal fun reset() = apply(
        AuraAccent.Brand,
        pureBlack = false,
        coverCorners = AuraCoverCorners.Render,
        roles = CustomThemeRoles.None,
        artworkInk = null,
        artworkGround = null,
        artworkGroundBottom = null,
        spectrum = null,
    )

    // ── Accents ───────────────────────────────────────────────────────────────────────────────────

    /** Primary accent: active states, hi-res badges, the "ON" side of a switch. */
    val Teal: Color get() = accent.primary

    /** Middle stop of every gradient; the radio/secondary accent. */
    val Blue: Color get() = accent.secondary

    /** Infinite-radio marker and the end stop of every gradient. */
    val Violet: Color get() = accent.tertiary

    // ── Ground ────────────────────────────────────────────────────────────────────────────────────

    /**
     * The ground every new screen paints. Pure black while AMOLED is on (wins over a custom background).
     * Else the user's Fondo override, else the brand deep.
     */
    val Ground: Color
        get() = when {
            pureBlackGround -> Color.Black
            roleOverrides.background != null -> roleOverrides.background!!
            // The cover ground (or the brand deep), eased on a track change.
            else -> eased(fromGround, groundTarget)
        }

    /**
     * Row 1065 (review): [Ground] on the unquantised ease on the new design's flat ground (exactly [Ground] anywhere else) — for
     * draw-phase reads only, like [PageGroundDrawn].
     */
    val GroundDrawn: Color
        get() = splitCardTone(groundEased)

    /** Row 1296: [GroundDrawn] without the split cards' darkening. */
    private val groundEased: Color
        get() = if (pageGroundTarget != null) eased(fromGround, groundTarget, drawTransition) else Ground

    /** Row 1065 (review 2): [GroundDrawn] differs from [Ground] (the new design's flat ground) — elsewhere a plain fill is kept. */
    val GroundDrawnPerFrame: Boolean get() = pageGroundTarget != null

    /**
     * The bottom tone of the two-tone ground. Equal to [Ground] whenever the ground is flat (AMOLED, a
     * custom Fondo, no cover). Only the full-screen grounds ([auraScreenBackground], the player's
     * [AuraGroundLayer]) paint the gradient; everything else keeps the flat [Ground].
     */
    val GroundBottom: Color
        get() = when {
            pureBlackGround -> Color.Black
            roleOverrides.background != null -> roleOverrides.background!!
            else -> eased(fromGroundBottom, groundBottomTarget)
        }

    /**
     * Row 1022: the new design paints the song playing's flat TIDAL-like ground ([AuraFlatGround]) on every screen, the player's
     * own ground: the screens then draw no bloom ([auraScreenBackground]). False with the previous design, on TV / car, with
     * nothing playing, AMOLED or a custom Fondo.
     */
    val FlatGround: Boolean get() = flatCoverGround

    /**
     * How much of their bloom the screens draw ([auraScreenBackground]): 1, or 0 while [FlatGround] — eased with the ground's
     * own 1 s transition (the same 16 steps), so the lobes fade out instead of vanishing. Always 1 with the previous design.
     */
    val ScreenBloom: Float
        get() {
            val to = if (flatCoverGround) 0f else 1f
            if (fromScreenBloom == to) return to
            val p = transition
            return when {
                p >= 1f -> to
                p <= 0f -> fromScreenBloom
                else -> fromScreenBloom + (to - fromScreenBloom) * p
            }
        }

    /** The lifted ground of the mini pill and the merged player menu sheet. */
    val GroundRaised: Color
        get() = when {
            pureBlackGround -> AmoledGroundRaised
            roleOverrides.surface != null -> roleOverrides.surface!!
            roleOverrides.background != null ->
                Color.White.copy(alpha = 0.04f).compositeOver(roleOverrides.background!!)
            else -> eased(fromGroundRaised, groundRaisedTarget)
        }

    /** Foreground text/icon colour on [Ground]. Cover-tinted while a track's artwork is resolved. */
    val OnGround: Color
        get() = roleOverrides.onBackground ?: eased(fromInk, inkTarget)

    /**
     * The colours of the player's timeline gradient (owner 2026-10-09: *"la barra de tiempo… con las
     * combinaciones de colores de la portada"*): every light-carrying colour of the cover (up to five hues
     * plus its white), each ≥ 3:1 on the ground; the accent trio when the cover has a single colour or no
     * cover is resolved. Never empty.
     */
    val ProgressSpectrum: List<Color>
        get() = coverSpectrum?.takeIf { it.size >= 2 } ?: accent.progressStops

    /** Knob colour of a switch and the ink INSIDE the gradient play button. */
    val OnAccent: Color
        get() = roleOverrides.onPrimary ?: BrandOnAccent

    // ── Derived, non-negotiable alpha steps ────────────────────────────────────────────────────────
    /** Secondary text (artist names): `.a { opacity:.55 }`, or a full override when set. */
    val OnGroundMuted: Color
        get() = roleOverrides.onSurfaceVariant ?: OnGround.copy(alpha = textAlphas.muted)

    /** Technical data / section labels: `opacity:.5` and `.42`. */
    // Text steps raised 2026-10-07 (row 341) with the lighter, more colourful cover ground: measured over
    // every cover hue with the cover-tinted ink, ghost ≥ 4.6:1, faint ≥ 4.7:1, muted ≥ 5.1:1, nav ≥ 6.6:1.
    val OnGroundFaint: Color get() = OnGround.copy(alpha = textAlphas.faint)

    /**
     * The faintest step that is still allowed to carry TEXT.
     *
     * The render's `.42` was transcribed literally and it does not survive Android's contrast floor:
     * `#EAF2FF` at 42 % over [Ground] composites to ~3.7:1, and every site that uses this step draws
     * text at 11–12 sp, which needs 4.5:1. `.48` composites to ~4.55:1 on the same ground, so the step
     * stays visibly below [OnGroundFaint] while clearing AA. Do not take it back down.
     */
    val OnGroundGhost: Color get() = OnGround.copy(alpha = textAlphas.ghost)

    /**
     * Row 1022: the three secondary-text steps. [AuraTextAlphas.Default] (the row 341 literals above) except on the new
     * design's flat ground, which is lighter: there each step is lifted just enough to keep row 341's ≥ 4.5:1
     * ([flatTextAlphasOn], once per track), eased with the ground's own transition. The player sets TIDAL's levels locally.
     */
    private val textAlphas: AuraTextAlphas
        get() {
            val to = textAlphaTarget
            val from = fromTextAlphas
            if (from == to) return to
            val p = transition
            return when {
                p >= 1f -> to
                p <= 0f -> from
                else -> AuraTextAlphas(
                    muted = from.muted + (to.muted - from.muted) * p,
                    faint = from.faint + (to.faint - from.faint) * p,
                    ghost = from.ghost + (to.ghost - from.ghost) * p,
                )
            }
        }

    /**
     * An UNSELECTED bottom-nav cell — glyph and label together.
     *
     * Deliberately NOT [OnGroundGhost]: the ghost step is for tertiary data you may or may not read,
     * whereas three of the four nav cells are the app's primary navigation and were reading as
     * disabled ("está tan transparente que no se define nada"). At 62 % this composites to ~7:1 on
     * [Ground], which is roughly where the classic toolbar's `onSurfaceVariant` sits, so the redesign
     * stops looking dimmer than the bar it replaced.
     *
     * It is a step of [OnGround], NOT of the accent, which is why the accent work above cannot move it:
     * it reads ~7:1 on `#060A12` and better still on AMOLED's pure black, for every one of the 46
     * swatches, because no swatch is a term in it.
     */
    val NavInactive: Color get() = OnGround.copy(alpha = 0.68f)

    /**
     * The pill that slides behind the SELECTED nav cell. The accent at a low alpha so the ground still
     * reads through it — the render marks the active cell with colour, and the pill is the motion that
     * carries that colour from one cell to the next.
     */
    val NavIndicator: Color get() = accent.navIndicator

    /**
     * The lyrics' ink (owner 2026-10-15: *"las letras no coinciden con su color de la portada"*): the
     * cover-driven accent ([Teal] — already clamped to ≥ 4.5:1 on the ground) lifted a little toward
     * white so the sung line stays the brightest thing on the screen while keeping the cover's hue.
     * Read from composition only; the lyrics' own dimmer steps are alpha steps of this colour.
     */
    val LyricsInk: Color get() = lerp(Teal, Color.White, 0.18f)

    /** Inactive transport icons: `opacity:.3`. Drag handles live here too. */
    val OnGroundDisabled: Color get() = OnGround.copy(alpha = 0.30f)

    /** Card / chip fill: `rgba(255,255,255,.07)`. */
    val SurfaceFill = Color.White.copy(alpha = 0.07f)

    /**
     * Row 1131 (owner 2026-12-13, «C · Profundo con textura»): the fill of a CONTENT card on the new design's deep ground — the
     * page's tone lifted like the mock's cards (`rgba(150,195,235,.13)` over `#2f5f86`: +[CARD_TINT_LIFT] per channel at
     * [CARD_TINT_ALPHA]), a few points lighter than the ground and in its tone; [SurfaceFill] anywhere else (previous design,
     * TV / car, AMOLED, a custom Fondo). Floating glass, the mini, the bar and the menus / sheets keep [SurfaceFill].
     */
    val CardFill: Color
        get() = if (flatCoverGround) auraToneLift(PageGround, CARD_TINT_LIFT).copy(alpha = CARD_TINT_ALPHA) else SurfaceFill

    /**
     * [SurfaceFill] for a control that FLOATS over other content instead of sitting on the ground.
     *
     * ## Why this exists
     * The render's `rgba(255,255,255,.07)` is 7 % white over the page body, and in the render nothing
     * is ever stacked under it. On Android two situations break that assumption and both have now been
     * reported by the owner as the same symptom — "está tan transparente que no se define nada":
     *  · the mini-player pill, because `BottomSheet` does not compose its ground slot while collapsed,
     *    so the 7 % landed straight on the NavHost (fixed in `AuraMiniPlayer` with an opaque base);
     *  · Biblioteca's three floating actions, which DO have `auraScreenBackground` under them but are
     *    drawn ABOVE the scrolling list, so what is actually behind the glass is a grid of album
     *    covers. 7 % white over a bright cover is not a surface at all: the cover reads through the
     *    label.
     *
     * ## Why it is opaque and not a blur
     * The owner asked for the buttons to be "borrosos" so their content can be read. A live backdrop
     * blur is precisely what the thermal contract forbids (it samples and blurs the frame under the
     * control on every frame, for as long as the control is on screen). Compositing the render's own
     * film onto an opaque base costs nothing, and it is *more* legible than a blur, not less: the
     * label lands at ~14.8:1 over this plate (`#EAF2FF` on `#191E28`) — a blurred bright cover would
     * still leave a light backdrop under light text.
     *
     * The base is [GroundRaised] rather than [Ground] so a floating control reads one step ABOVE the
     * screen it floats over instead of punching a hole in it, which is the same base
     * `AuraMiniPlayer` already stands on.
     *
     * Wherever a `SurfaceFill` control DOES have the ground directly behind it (every card, chip, sort
     * pill and search field inside a list) keep using [SurfaceFill]: on the ground the two are within
     * one step of each other and the film is the render's.
     *
     * A `Color` is an inline value class, so this getter allocates nothing on the heap.
     */
    //
    // ## THE MINI-PLAYER PLATE (owner directive 2026-09-14)
    // "el estilo aura es el estilo que tiene el mini reproductor". Measured on the owner's phone the
    // mini pill reads #0A0F19 (its GroundRaised glass) while every dialog, menu and sheet read
    // #191E28 — the full 7 % film made them a lighter, greyer panel. The plate is now the pill's own
    // material: GroundRaised with a whisper of film, still opaque (legibility above covers holds) and
    // still separated from the screen by the [SurfaceLine] hairline every floating surface draws.
    //
    // COVER TINT (owner 2026-09-14: "tienen que cambiar de color según la portada, así como lo hace la
    // app"): a whisper of the cover-driven accent ([Teal] follows the artwork via AuraPaletteSync), the
    // same warmth the pill picks up from the bloomed screen it blurs.
    //
    // COVER COLOUR, AT THE BARS' STRENGTH (owner 2026-10-18: «el color de las ventanas flotantes se parece en nada a la
    // mezcla de colores que está haciendo la portada… siempre me interesan que sean de cristal semitransparente»). The
    // sheets/menus paint this plate UNDER their glass, and where the glass cannot sample (a descendant of the haze
    // source) the plate is all there is: 7 % of the accent over a near-black raised ground is invisible, which is the
    // exact failure the bars had before row 417. While a cover plays the plate is now the bars' own tint
    // ([CoverGlassTint], dark by construction so the ink keeps ≥ 4.5:1); with none, the old plate. The sheets' glass
    // tint (`shellGlassStyle`) is that same colour, so plate and glass agree instead of fighting.
    val FloatingFill: Color
        // Row 1023: BitChord's charcoal in the new design (not inside the open player).
        get() = (if (AuraFixedGlass.windowsOn) AuraFixedGlass.WindowFill else CoverGlassTint)
            ?: Teal.copy(alpha = 0.07f).compositeOver(Color.White.copy(alpha = 0.025f).compositeOver(GroundRaised))

    /**
     * The tint of the chrome's GLASS — nav bar, mini pill, and the Liquid Glass of the player — while a
     * cover is playing, or null with no cover resolved (each caller then keeps the tint it shipped with).
     *
     * Owner 2026-10-07: *"que el liquid glass del reproductor y la barra de abajo… también se adapten a
     * los colores de la portada"*. It used to be a fixed `#121212` (Liquid Glass) or the plain raised
     * ground (shell glass), i.e. a grey-black film over every song. Now it is the cover's own dark
     * ground plus a tenth of its accent: the same colour family as the screen it floats over.
     *
     * Owner 2026-10-18: *"las barras de cristal líquido donde tenemos el mini reproductor y la exploración no
     * cambian de color según la portada"*. The first cut mixed 10 % of the (bright, AA-on-dark) accent into the
     * ground: a near-black film that no eye could tell from the plain one. Now the tint is the accent's HUE
     * darkened to a deep, saturated shade ([COVER_GLASS_VALUE]) mixed in at [COVER_GLASS_MIX]: clearly the cover's
     * colour, yet dark — so the nav labels keep their ≥ 4.5:1 (AuraAppearanceTest pins it over every hue). A grey
     * cover stays grey: saturation is never invented.
     *
     * Row 1022: with the new design's flat ground ([FlatGround]) the chrome is that same flat colour, same hue, no saturated
     * shade — darkened ([flatGlassTintOf]) under the same ceiling as before (rows 341/417: nav labels ≥ 4.5:1, the Liquid
     * Glass darkening layer stays dark). Switching between the two eases with the ground's own 1 s transition.
     */
    val CoverGlassTint: Color?
        get() {
            val target = coverGlassTarget ?: return null
            val from = fromCoverGlass ?: return target
            return eased(from, target)
        }

    private val coverGlassTarget: Color?
        get() = if (artworkInk == null || roleOverrides.surface != null) null
        else if (flatCoverGround) flatGlassTintOf(WindowGlassTint, NavInactive)
        else coverGlassTintOf(Teal, GroundRaised, mutedInk = OnGroundMuted)

    /**
     * Frosted overlay plate (dialogs / sheets / menus).
     *
     * Same chromatic ground as the Aura screens, plus a whisper of the now-playing [Teal]
     * (cover-driven via [AuraPaletteSync]) so the plate tracks the album wash instead of sitting
     * as a black slab on a blue-black / cover-tinted UI. Real alpha so the blurred UI behind
     * shows through ([AuraFloatingSurface] / [AuraDialogWindowEffects]). Not a flat Material card.
     *
     * Alpha is deliberately lower than the old 0.62 black fill — that read as a second, darker
     * tone. Text stays [OnGround] (already contrast-walked to ≥ 4.5:1 against [Ground]).
     *
     * ## Opaque fallback (HALLAZGO-034) — now owner-overridable (2026-08-29)
     * The alpha only makes sense with real blur behind the window. Samsung disables window blur
     * at the framework level (`config_windowBlurEnabled=false`: `setBackgroundBlurRadius` /
     * `FLAG_BLUR_BEHIND` are silent no-ops there), so the 0.34 plate landed on a sharp,
     * unblurred window and every dialog / sheet / menu read as transparent on the owner's S26
     * Ultra. When [isWindowBlurSupported] is false the plate is composited onto [Ground]
     * instead — an opaque tinted slab, same recipe as [FloatingFill]. Every frost consumer
     * ([AuraFloatingSurface], `auraFloatingContainerColor`, the direct readers) inherits the
     * fallback from this single getter.
     *
     * ## FORCED mode (owner directive 2026-08-29, S26 Ultra/One UI 8.5 report)
     * "todo lo que tiene que ser translúcido no lo es, todo lo contrario, color sólido" — the
     * owner wants the translucent look ON Samsung too, and the A1 shell glass proved the in-app
     * pipeline (nav bar + mini pill) renders real translucency there. With the Liquid Glass
     * master switch ON, a no-blur OEM keeps the TRUE translucent plate (alpha 0.34) instead of
     * the opaque slab: the sharp content behind is the look the owner asked for, deliberately
     * accepted legibility trade-off and all. With the switch OFF (or before the first DataStore
     * emission — dialogs don't open in the first frame of a cold start), the HALLAZGO-034 opaque
     * fallback stays exactly as it was.
     */
    //
    // ## THE ACCOUNT-MENU PLATE, EVERYWHERE (owner directive 2026-09-13)
    // "todo el estilo de las transparencias de las ventanas flotantes sea como el [menú de cuenta]…
    // la que tenemos actualmente me sale transparente en los Galaxy y no me gusta". The account
    // flyout (SettingDialoge → AuraInWindowDialog) paints [FloatingFill] under its glass — a solid
    // raised plate that reads as a surface on ANY device. Every frost consumer (dialog windows,
    // bottom sheets, menus, dropdowns) now returns that same plate, so no floating surface can
    // read as a see-through hole on a no-blur OEM, glass switch or not.
    val FrostFill: Color
        get() = FloatingWindowFill

    /**
     * The tint of the floating WINDOWS (bottom sheets, menus, dialogs, the account flyout) — owner 2026-10-19:
     * *«los colores de las transparencias de las ventanas flotantes siguen sin coincidir con la apariencia del programa… que se
     * vayan cambiando al mismo color, lo más transparentes posible, y que se distinga bien lo que se lee con el blur»*.
     *
     * Why the earlier tint did not match: it was the cover accent's HUE darkened to a saturated shade (the bars' recipe,
     * built so the nav labels hold 4.5:1), while the screen behind a window is painted with the cover GROUND — the same
     * low-chroma, lightness-0.22 colour every Aura screen uses ([GroundRaised] is that ground lifted by 4 % white). A saturated
     * dark green over a muted dark green screen is a visibly different green. So the window tint is now that very ground,
     * [FLOATING_WINDOW_VEIL] darker (a floor of black for the worst backdrops), painted at [FLOATING_WINDOW_GLASS_ALPHA]
     * over a [FLOATING_WINDOW_BLUR_DP] blur: what shows through is the app's own cover colour. A custom surface colour of the
     * user's is used as it is, never darkened.
     */
    val WindowGlassTint: Color
        // Row 1046: in the new design the user's own surface colour wins over AMOLED's raised ground here (rows 1023/1041).
        get() = (AuraFixedGlass.surfaceOverride ?: GroundRaised).let { ground ->
            // Straight sRGB scaling (not an Oklab lerp): the same arithmetic the contrast sweep and the test use.
            if (roleOverrides.surface != null) {
                ground
            } else {
                val keep = 1f - FLOATING_WINDOW_VEIL
                Color(ground.red * keep, ground.green * keep, ground.blue * keep, ground.alpha)
            }
        }

    /** How much of [WindowGlassTint] the window glass paints: a user's own surface colour keeps the old, firmer 0.85. */
    val WindowGlassAlpha: Float
        get() = if (roleOverrides.surface != null) 0.85f else FLOATING_WINDOW_GLASS_ALPHA

    /** The opaque form of [WindowGlassTint] (what the Material containers and the chips on a window use). */
    val FloatingWindowFill: Color
        get() = if (AuraFixedGlass.windowsOn) AuraFixedGlass.WindowFill else WindowGlassTint

    /**
     * The plate UNDER a floating window's glass, translucent. Owner 2026-10-19 (One UI 9): *«las ventanas flotantes dejaron
     * de ser transparentes»*. Where the glass cannot sample (a descendant of the haze source, a Material sheet, or a system
     * whose blur is off) this plate is ALL the window is, and an opaque one reads as a solid slab. At
     * [FLOATING_WINDOW_PLATE_ALPHA] the screen behind stays visible there too.
     */
    val FloatingWindowPlate: Color
        // Row 1046: every window takes the player menu's plate, its tint included.
        get() = WindowGlassTint.copy(alpha = if (roleOverrides.surface != null) 0.92f else FLOATING_WINDOW_PLATE_ALPHA)
            .let { if (solidWindows) it.copy(alpha = 1f) else it }

    /** Owner 2026-12-31: the TV's windows are solid. It has no blur, and a see-through one cannot be read from the sofa. */
    var solidWindows by mutableStateOf(false)

    /** [WindowGlassTint] while a cover is resolved; null otherwise (kept for callers that asked "is there a cover tint?"). */
    val CoverWindowTint: Color?
        get() = if (artworkInk == null || roleOverrides.surface != null) null else WindowGlassTint

    /**
     * Card / chip hairline: `rgba(255,255,255,.10)`, or the user's Bordes colour.
     *
     * It stays the hairline of a [FloatingFill] control too, and it does not get weaker there: on the
     * ground the render's own pairing separates fill from edge by only 1.08:1, whereas 10 % white over
     * the opaque plate is 1.36:1 — a *more* defined edge than the one the render draws, so there is no
     * second "floating" line value to keep in step with this one.
     */
    val SurfaceLine: Color
        get() = roleOverrides.outline ?: Color.White.copy(alpha = 0.10f)

    /**
     * Apple Music's cover FRAME LINE (owner 2026-10-15, Apple Music screenshot, measured pixel by pixel: ~1.7 px of
     * rgb ≈ 70-83 on black, i.e. ≈ 28-32 % white, sitting OUTSIDE the art with the cover one pixel smaller inside it).
     *
     * An OPAQUE neutral — the ink at 28 % composited over the ground — and not a translucent white: a translucent line
     * painted over a bright cover is invisible (it was: «las orillas… no se ven como las de Apple Music todavía»), an
     * opaque one reads on any art, light or dark. A user outline colour, when set, replaces the ink.
     */
    val ArtworkRing: Color
        // 0.28 → 0.46 / 0.32 → 0.5 (owner 2026-10-18: «la línea de la orilla la quiero un poco más brillante, como
        // Apple Music, que se nota más»): the same opaque neutral, brighter, so the frame reads on dark AND mid-tone art.
        get() = (roleOverrides.outline?.copy(alpha = 0.5f) ?: OnGround.copy(alpha = 0.46f)).compositeOver(Ground)

    /**
     * Hairline on album / playlist / video / artist artwork — Apple Music's thin cover edge.
     * Slightly stronger than [SurfaceLine] so it reads on a photograph, not only on chrome.
     */
    val ArtworkEdge: Color
        get() = roleOverrides.outline?.copy(
            alpha = (roleOverrides.outline!!.alpha * 1.6f).coerceIn(0.12f, 0.28f),
        ) ?: Color.White.copy(alpha = 0.16f)

    /** Section separators (nav bar top, engine status bar top). */
    val Divider: Color
        get() = roleOverrides.outline?.copy(
            alpha = (roleOverrides.outline!!.alpha * 0.9f).coerceIn(0.05f, 1f),
        ) ?: Color.White.copy(alpha = 0.09f)

    /** Empty progress track. */
    val TrackEmpty: Color
        get() = roleOverrides.outline?.copy(
            alpha = (roleOverrides.outline!!.alpha * 1.15f).coerceIn(0.08f, 1f),
        ) ?: Color.White.copy(alpha = 0.13f)

    /** "SONANDO" row highlight: fill `rgba(accent,.10)` + border `rgba(accent,.25)`. */
    val NowPlayingFill: Color get() = accent.nowPlayingFill
    val NowPlayingLine: Color get() = accent.nowPlayingLine

    /** "Interfaz nueva" callout card: fill `rgba(122,92,255,.12)` + border `rgba(122,92,255,.30)`. */
    val BetaFill = Color(0xFF7A5CFF).copy(alpha = 0.12f)
    val BetaLine = Color(0xFF7A5CFF).copy(alpha = 0.30f)

    /**
     * Status red (owner 2026-12-02, «Escaneo de música local»): a failure and a «no permitido» label. Seed: the app's own
     * dark-scheme `error` ([StatusRedSeed], MuestreoPalette). Like the accents and the cover ink, walked by [ensureLegibleOn]
     * to ≥ 4.5:1 (text) on the [Ground] in force — cover-tinted, AMOLED or a custom Fondo. The seed already clears it on the
     * shipped ground, so a read is one contrast test; only a few status labels read it, never per frame.
     */
    val StatusRed: Color get() = ensureLegibleOn(StatusRedSeed, Ground, STATUS_MIN_TEXT_CONTRAST)

    /** Status tag fill + border, the [NowPlayingFill] / [NowPlayingLine] recipe (`.10` / `.25`) in [StatusRed]. */
    val StatusRedFill: Color get() = StatusRed.copy(alpha = 0.10f)
    val StatusRedLine: Color get() = StatusRed.copy(alpha = 0.25f)

    private val StatusRedSeed = Color(0xFFFF7A85)
    private const val STATUS_MIN_TEXT_CONTRAST = 4.5f

    // ── Brushes ───────────────────────────────────────────────────────────────────────────────────
    /**
     * `linear-gradient(140deg, teal, blue 55%, violet)` — the play button. The ONLY saturated fill on
     * a screen; do not reuse it for decoration.
     *
     * Built once per accent inside [AuraAccent], never per read: this getter is called from a
     * composition body on every player recomposition, and a `Brush` is a heap allocation.
     */
    val PlayButtonGradient: Brush get() = accent.playButtonGradient

    // The render's `linear-gradient(90deg, teal, blue 60%, violet)` progress fill is intentionally
    // absent: the timeline is the shared `PlayerProgressSlider` (four user-selectable styles), which
    // takes flat SliderColors — see AuraPlayer.auraSliderColors, which tints it with Teal/TrackEmpty.

    /**
     * `.cv { linear-gradient(145deg, teal, blue 45%, violet) }` — artwork placeholder while a cover
     * loads or when there is none. Variants exist in the render (teal→violet, violet→teal, …); use
     * [coverPlaceholder] with a stable seed so a given track always gets the same one.
     */
    val CoverPlaceholder: Brush get() = accent.coverPlaceholder

    /**
     * Deterministic artwork placeholder. [seed] should be the media id (or any stable per-item string)
     * so the same row keeps the same colours across scrolls and process deaths.
     */
    fun coverPlaceholder(seed: String?): Brush {
        val variants = accent.coverVariants
        val index = ((seed?.hashCode() ?: 0) and 0x7FFFFFFF) % variants.size
        return variants[index]
    }

    // ── Cover corner radius ───────────────────────────────────────────────────────────────────────

    /**
     * "Radio de esquina de la miniatura" (Ajustes ▸ Apariencia ▸ Reproductor), as the redesign's radii.
     *
     * The setting stores a raw float, 0..45, default 3. The classic player renders it as
     * `RoundedCornerShape((pref * 2).dp)` (Thumbnail.kt:172) — taking that mapping literally here would
     * have re-cut every cover in the redesign from the render's 11 dp to 6 dp for a user who never
     * touched the control, i.e. changed the design to honour a default. So the stored value is applied
     * as a RATIO of the shipped default instead: `pref / 3`. At 3 these are exactly the render's 11 dp
     * and 20 dp; 0 is square; large values saturate because `RoundedCornerShape` clamps a radius to half
     * the box, which is a circle — the same thing 45 does to the classic player's artwork.
     */
    val coverCorners: AuraCoverCorners get() = corners
}

/**
 * The redesign's two cover radii, already cut into shapes.
 *
 * Read through `AuraShapes.Artwork` / `AuraShapes.PlayerArtwork`, which is where every cover in the new
 * UI — and, through `Items.AuraItemSkin`, every list-row thumbnail — takes its
 * shape from. Built once per settings change so the getters hand back an existing object instead of
 * allocating a `RoundedCornerShape` on every row of every list.
 */
@Immutable
class AuraCoverCorners(val scale: Float) {
    /**
     * Artwork in a list row — render `border-radius:8px` ×1.4 = 11 dp at the default.
     *
     * CAPPED, and the cap is load-bearing. `RoundedCornerShape` silently clamps a radius to HALF the
     * box, so the smallest artwork the app draws (48 dp rows) turns into a perfect circle from 24 dp up
     * — which the preference reaches at 7 of 10 (11 × 7/3 ≈ 26 dp). The user asking for "more rounded"
     * is not asking for circles. 16 dp keeps a visible corner on a 48 dp thumbnail (a third of the box) and
     * still reads as fully rounded at the top of the scale.
     */
    val row: RoundedCornerShape = RoundedCornerShape((11f * scale).coerceAtMost(16f).dp)

    /**
     * Player artwork — render `border-radius:14px` ×1.4 = 20 dp at the default.
     *
     * Capped for the same reason, but far higher: the player cover is never smaller than ~280 dp, so it
     * cannot round to a circle. The ceiling exists only so the top of the scale stays a rounded square
     * rather than a lozenge.
     */
    val player: RoundedCornerShape = RoundedCornerShape((20f * scale).coerceAtMost(44f).dp)

    /**
     * Artwork in a grid / shelf / row — Apple Music's way: the radius GROWS WITH THE COVER instead of being one fixed
     * number. Measured on the owner's Apple Music screenshot: ≈ 3.5 dp on a 44 dp thumbnail, ≈ 8.5 dp on a 182 dp
     * tile. The fixed 11 dp of [row] is right for the tile and turned a 48 dp list thumbnail into a pill.
     * Scaled by the same "Radio de esquina" control as the other two.
     */
    val artwork: Shape = AuraArtworkShape(scale)

    override fun equals(other: Any?): Boolean = other is AuraCoverCorners && scale == other.scale
    override fun hashCode(): Int = scale.hashCode()

    companion object {
        /** The render's own radii, i.e. the shipped default of 3. */
        val Render = AuraCoverCorners(1f)
    }
}

/**
 * Hands the lyrics view the now-playing cover's ink ([AuraPalette.LyricsInk]). Wrap every Aura call of
 * `InlineLyricsView` in it: the lyrics composable itself lives in the shared `ui/component/Lyrics.kt`
 * and falls back to white / theme primary when nobody provides one. [playerFace] (the new design's player, row 1047):
 * every lyrics style is drawn in the player's own face ([AppFontFamily]).
 */
@Composable
fun AuraLyricsInk(playerFace: Boolean = false, content: @Composable () -> Unit) {
    CompositionLocalProvider(
        LocalLyricsInk provides AuraPalette.LyricsInk,
        LocalLyricsFontFamily provides if (playerFace) AppFontFamily else LocalLyricsFontFamily.current,
        content = content,
    )
}

/**
 * The three accents in force plus every value derived from them, computed ONCE per theme change.
 *
 * Immutable and cached on purpose: [AuraPalette.PlayButtonGradient] and [AuraPalette.coverPlaceholder]
 * are read from composition bodies (the player recomposes on every position tick), so building a
 * `Brush` inside the getter would be a per-recomposition allocation on the hottest screen in the app.
 */
@Immutable
class AuraAccent(
    val primary: Color,
    val secondary: Color,
    val tertiary: Color,
) {
    val navIndicator: Color = primary.copy(alpha = 0.12f)

    /** The trio as gradient stops, built once (read from a draw lambda on every timeline frame). */
    val progressStops: List<Color> = listOf(primary, secondary, tertiary)
    val nowPlayingFill: Color = primary.copy(alpha = 0.10f)
    val nowPlayingLine: Color = primary.copy(alpha = 0.25f)

    val playButtonGradient: Brush = Brush.linearGradient(
        colorStops = arrayOf(0f to primary, 0.55f to secondary, 1f to tertiary),
    )

    // Owner 2026-12-22 (cloud songs without a cover: a plain white square): the new design's ink accent is white, and a gradient of
    // whites reads as a broken picture. Only near-white stops are taken down; a coloured accent paints as always.
    private val coverStops: List<Color> = listOf(primary, secondary, tertiary).map { if (it.luminance() > 0.75f) lerp(it, Color.Black, 0.72f) else it }

    val coverPlaceholder: Brush = Brush.linearGradient(
        colorStops = arrayOf(0f to coverStops[0], 0.45f to coverStops[1], 1f to coverStops[2]),
    )

    val coverVariants: List<Brush> = listOf(
        Brush.linearGradient(coverStops),
        Brush.linearGradient(listOf(coverStops[1], coverStops[2])),
        Brush.linearGradient(listOf(coverStops[2], coverStops[0])),
        Brush.linearGradient(listOf(coverStops[0], coverStops[1])),
        Brush.linearGradient(listOf(coverStops[1], coverStops[0])),
    )

    override fun equals(other: Any?): Boolean = other is AuraAccent &&
        primary == other.primary && secondary == other.secondary && tertiary == other.tertiary

    override fun hashCode(): Int =
        (primary.hashCode() * 31 + secondary.hashCode()) * 31 + tertiary.hashCode()

    companion object {
        /** The render's own trio. Used whenever the user has not chosen an accent — see [AuraPaletteSync]. */
        val Brand = AuraAccent(
            primary = Color(0xFF3FE7CE),
            secondary = Color(0xFF2FA6F0),
            tertiary = Color(0xFF6A5BFF),
        )

        /**
         * The render's hue spacing, measured off its own three literals: teal 170°, blue 203°,
         * violet 246°. The trio is rebuilt around the USER'S hue by rotating by the same two offsets,
         * so a red accent gives red → orange → amber and a blue one gives blue → indigo → violet: the
         * gradient keeps the render's shape, only its position on the wheel moves.
         */
        private const val SECONDARY_HUE_OFFSET = 33f
        private const val TERTIARY_HUE_OFFSET = 76f

        /**
         * Body text is the binding constraint, not decoration: the accent carries 11–12 sp technical
         * type ("◆ HI-RES", the codec chips, "SONANDO", the queue's radio caption), which WCAG 2.1 puts
         * at 4.5:1 — above the 3.0 the theme's own [ensureLegibleOn] defaults to for large text and
         * graphical objects.
         */
        private const val MIN_TEXT_CONTRAST = 4.5f

        /**
         * Builds the trio from the accent the app is actually wearing, clamped against the ground the
         * redesign is actually painting.
         *
         * **The contrast guarantee, and why it holds for all 46 swatches plus any typed hex.**
         * [ensureLegibleOn] keeps the hue and the saturation and walks the HSV *value* until the pair
         * clears [MIN_TEXT_CONTRAST]; on a near-black ground that means "lighten until readable", and it
         * sweeps the whole 0..1 range, so the dark tier (Rojo oscuro `#7F0000`, Azul marino `#0A2352`,
         * Carbón `#23272B`) comes back as a legible light tint of the same hue instead of a swatch that
         * cannot be read. If value alone cannot get there — only possible for a pick that is already
         * near-white, i.e. Marfil `#F2EDE3`, which passes on the first test anyway — it falls back to
         * `onColorFor(ground)`, white on this ground, which is readable by construction. There is no
         * path out of this function that returns a colour below 4.5:1 on [ground].
         *
         * The hue-rotated stops are clamped INDEPENDENTLY rather than inheriting the primary's value:
         * hue moves luminance a long way at a fixed value (a yellow is ~4× a blue), so a trio clamped
         * only on its first member would ship two illegible stops.
         */
        fun from(seed: Color, ground: Color): AuraAccent {
            val (hue, saturation, value) = ColorPickerConversions.colorToHsv(seed)
            fun stop(offset: Float) = ensureLegibleOn(
                color = ColorPickerConversions.hsvToColor(hue + offset, saturation, value),
                against = ground,
                minRatio = MIN_TEXT_CONTRAST,
            )
            return AuraAccent(
                primary = ensureLegibleOn(seed, ground, MIN_TEXT_CONTRAST),
                secondary = stop(SECONDARY_HUE_OFFSET),
                tertiary = stop(TERTIARY_HUE_OFFSET),
            )
        }

        /**
         * The trio for a now-playing cover (row 341, owner 2026-10-07: "reflejar el color de las
         * portadas exacto"): the cover's OWN second and third colours ([CoverColors]) instead of hues
         * rotated off the first, each clamped to the same 4.5:1 as [from]. A single-hue cover has no
         * second colour to show, so its missing stops fall back to [from]'s rotation, as before.
         */
        fun fromCover(seed: Color, second: Color?, third: Color?, ground: Color): AuraAccent {
            val rotated = from(seed, ground)
            return AuraAccent(
                primary = rotated.primary,
                secondary = second?.let { ensureLegibleOn(it, ground, MIN_TEXT_CONTRAST) } ?: rotated.secondary,
                tertiary = third?.let { ensureLegibleOn(it, ground, MIN_TEXT_CONTRAST) } ?: rotated.tertiary,
            )
        }

        /**
         * Row 1028: the new design's accents outside the open player — the flat TIDAL tone ([AuraFlatGround]) itself, walked
         * like [from] to ≥ [MIN_TEXT_CONTRAST] on the ground, as all three stops: no colour the flat tone does not have (no
         * rotated hues, no second cover colour), so the gradients become that one tone.
         */
        fun fromFlatTone(tone: Color, ground: Color): AuraAccent {
            val accent = ensureLegibleOn(tone, ground, MIN_TEXT_CONTRAST)
            return AuraAccent(primary = accent, secondary = accent, tertiary = accent)
        }

        /** Row 1028: one step of the accents' ease ([progress] 0 = [from], 1 = [to]), the Oklab mix the ground uses. */
        fun mix(from: AuraAccent, to: AuraAccent, progress: Float): AuraAccent = AuraAccent(
            primary = lerp(from.primary, to.primary, progress),
            secondary = lerp(from.secondary, to.secondary, progress),
            tertiary = lerp(from.tertiary, to.tertiary, progress),
        )
    }
}

/**
 * Resolves the redesign's accent, ground and cover radius from the user's Apariencia settings and
 * publishes them to [AuraPalette].
 *
 * ## Once per theme change, never per composable and never per frame
 * The only work is one `remember` keyed on (the accent the app is wearing, the ground, the
 * "has the user chosen anything?" verdict) — so the HSV walk in [AuraAccent.from] runs on a theme
 * change and on nothing else. [AuraPalette.apply] then writes global snapshot state, so all ~143 call
 * sites see one resolution rather than each doing its own. The write is idempotent, so composing this
 * from several places at once (the gate, the nav bar, the mini player) costs a comparison.
 *
 * ## Where the accent comes from
 * [MaterialTheme.colorScheme] `primary` — i.e. whatever the app's own theme engine produced, so the
 * swatch, the typed hex, "Intensidad del color", the named preset and the dynamic artwork/wallpaper
 * accent all arrive already resolved. There is deliberately no second copy of that engine here; a
 * second copy is how the two halves of the app drifted apart in the first place.
 *
 * ## When it does NOT follow
 * When the user has chosen nothing at all — the stored accent is still the sentinel, no preset is
 * active and the dynamic theme is off — the app's own scheme is generated from [DefaultThemeColor], a
 * red the user never asked for. In that one state the redesign keeps its shipped teal/blue/violet,
 * which is what "keep the fixed values as the fallback" means. In every other state it follows, so the
 * six new screens and the ~89 classic ones are the same colour.
 */
@Composable
fun AuraPaletteSync() {
    val scheme = MaterialTheme.colorScheme
    val context = LocalContext.current
    val pureBlack by rememberPreference(PureBlackKey, defaultValue = false)
    val selectedThemeColorInt by rememberPreference(
        SelectedThemeColorKey,
        defaultValue = DefaultThemeColor.toArgb(),
    )
    val themePreset by rememberEnumPreference(AppThemePresetKey, defaultValue = ThemePreset.NONE)
    val dynamicTheme by rememberPreference(DynamicThemeKey, defaultValue = true)
    val cornerRadius by rememberPreference(ThumbnailCornerRadiusKey, defaultValue = 3f)
    val customRoles = rememberCustomThemeRoles()

    // Now-playing cover seed (same Palette pass as the ambient bloom). When present it drives Teal /
    // Blue / Violet AND a soft OnGround tint so Inicio titles, chips and play buttons move with the
    // wash — not only the background gradients.
    val playerConnection = LocalPlayerConnection.current
    val nowPlayingState = if (playerConnection != null) {
        playerConnection.mediaMetadata.collectAsState()
    } else {
        remember { mutableStateOf<MediaMetadata?>(null) }
    }
    val nowPlaying by nowPlayingState
    // Row 1022 (owner 2026-12-09): with the new design (not on TV / car) the whole app wears the player's colours — the song
    // playing's flat TIDAL-like ground, whatever screen is shown. Off: exactly the previous colours (row 360 included).
    val newDesignOn by rememberPreference(AuraNewDesignKey, AuraNewDesignDefault)
    val isTvOrCar = rememberIsTvOrCar()
    val flatNewDesign = newDesignOn && !isTvOrCar
    SideEffect { AuraBloomCache.flatGroundWanted = flatNewDesign }
    // Row 1023: and its glass and bars are BitChord's; a «Superficie / paneles» colour of the user's only replaces the
    // fixed tint. Plain idempotent writes during composition (like [AuraPalette.apply] below), not a SideEffect: the bar
    // and the mini run this first, so their first frame on a cold start already reads the right value.
    if (AuraFixedGlass.on != flatNewDesign) AuraFixedGlass.on = flatNewDesign
    val fixedSurface = if (flatNewDesign) customRoles.surface else null
    if (AuraFixedGlass.surfaceOverride != fixedSurface) AuraFixedGlass.surfaceOverride = fixedSurface
    // The extraction of the cover the flat ground comes from (redone once if it was extracted before the switch was on).
    val playingId = nowPlaying?.id
    val playingUrl = nowPlaying?.thumbnailUrl?.listCoverUrl()
    // Row 1028 (owner 2026-12-09): a page with its own cover (artist, album, EP, single, playlist — [AuraCoverFocusEffect],
    // [AuraPageGround]) wears THAT cover's flat tone whatever plays; elsewhere the song playing's; with neither, BitChord's
    // black. 2nd review: the PALETTE (ink, accents, timeline, raised step) is the song's whenever the player is on screen —
    // sheet not collapsed, or the split pane — so the player, its queue, its menu and its lyrics always wear the song, from
    // the first frame, also beside a page.
    // Owner 2026-12-11: browsing an album / playlist / EP / artist keeps THAT page's colours even while something else plays;
    // Inicio and the fullscreen player keep the playing song's. (Row 1065 had made a loaded song paint every screen.)
    val pageCover = if (flatNewDesign) AuraCoverFocus.screen?.takeIf { it.page } else null
    val flatKey = pageCover?.key ?: playingId
    val flatUrl = pageCover?.url ?: playingUrl
    val flatEntry = rememberAuraFlatEntry(AURA_FLAT_PAGE, flatKey, flatUrl, flatNewDesign)
    // The song playing's own, for the player's ground (the same entry as [flatEntry] whenever no page wears its own).
    val songFlatEntry = rememberAuraFlatEntry(AURA_FLAT_SONG, playingId, playingUrl, flatNewDesign)
    // Row 1028: the new design never goes back to the previous colours — with no flat colour to show it is BitChord's black.
    // Only what the user chose over it (AMOLED, a custom Fondo) still wins, with the previous rules.
    val flatInForce = flatNewDesign && !pureBlack && customRoles.background == null
    val playerShown = flatInForce && (AuraCoverFocus.playerCoversPage || AuraCoverFocus.playerBesidePage)
    // Fila 360 — a screen with its own cover (album, playlist, single, artist) drives the colours while it is
    // shown; Inicio and the open player follow the song playing (see AuraCoverFocus).
    val focus = if (flatInForce) null else AuraCoverFocus.active
    val mediaId = focus?.key ?: nowPlaying?.id
    val thumbnailUrl = focus?.url ?: nowPlaying?.thumbnailUrl?.listCoverUrl()
    var gaveUp by remember(mediaId, thumbnailUrl) { mutableStateOf(false) }
    LaunchedEffect(mediaId, thumbnailUrl) {
        val id = mediaId
        val url = thumbnailUrl
        if (id.isNullOrEmpty() || url.isNullOrEmpty()) return@LaunchedEffect
        AuraBloomCache.ensure(context, id, url)
        if (AuraBloomCache.entry(id) == null) {
            delay(AURA_COVER_HOLD_MS)
            if (AuraBloomCache.entry(id) == null) gaveUp = true
        }
    }
    // Owner 2026-10-15: the NEXT song's cover is resolved while this one plays, so its colours exist the
    // moment it starts (no wait, no stale tint) — one 100 px decode per track change, already cached by
    // Coil when the queue or the notification showed that cover. Only the song-following case: a screen
    // with its own cover (album, playlist) has no "next".
    val player = playerConnection?.player
    LaunchedEffect(nowPlaying?.id, focus == null) {
        if (focus != null || player == null) return@LaunchedEffect
        val next = player.nextMediaItemIndex
        if (next == androidx.media3.common.C.INDEX_UNSET || next >= player.mediaItemCount) return@LaunchedEffect
        val upcoming = player.getMediaItemAt(next).metadata ?: return@LaunchedEffect
        val url = upcoming.thumbnailUrl?.listCoverUrl()
        if (upcoming.id.isEmpty() || url.isNullOrEmpty()) return@LaunchedEffect
        AuraBloomCache.ensure(context, upcoming.id, url)
    }
    val cachedEntry = AuraBloomCache.entry(mediaId)
    // Same rule as [rememberAuraBloomFromUrl]: while THIS cover is still being resolved, keep the colours
    // that were on screen instead of dropping to the brand palette and only then moving to the cover's.
    val heldEntry = remember { arrayOfNulls<AuraBloomEntry>(1) }
    if (cachedEntry != null) heldEntry[0] = cachedEntry
    val wantsCover = !mediaId.isNullOrEmpty() && !thumbnailUrl.isNullOrEmpty()
    val artworkEntry = if (flatInForce) (if (playerShown) songFlatEntry else flatEntry) else cachedEntry ?: if (wantsCover && !gaveUp) heldEntry[0] else null
    val artworkSeed = artworkEntry?.accentSeed

    val followsUser = selectedThemeColorInt != DefaultThemeColor.toArgb() ||
        themePreset != ThemePreset.NONE ||
        dynamicTheme

    // The ground the accent is measured against is the one that will be PAINTED, AMOLED + custom Fondo
    // included — measuring against `#060A12` and then drawing on another canvas would understate contrast.
    // Owner 2026-10-06 — the cover-tinted ground (see [auraArtworkGround]). Only where nothing the user
    // chose already decides the ground: AMOLED and a custom Fondo keep winning, exactly as before.
    // Owner 2026-10-09: the ground is the cover's own mix ([AuraCoverMix]) — near-black when the cover is
    // mostly black, two-toned with its second colour — instead of only the main colour's hue.
    val artworkGround = remember(artworkEntry, pureBlack, customRoles.background, flatInForce) {
        val entry = artworkEntry
        if (flatInForce && entry == null) BitChordPageBlack
        else if (entry == null || pureBlack || customRoles.background != null) null
        else if (flatInForce) entry.flatGround ?: Color(AuraFlatGround.FALLBACK_ARGB)
        else entry.ground ?: auraArtworkGround(entry.accentSeed)
    }
    val artworkGroundBottom = remember(artworkEntry, artworkGround, flatInForce) {
        if (artworkGround == null || flatInForce) artworkGround else artworkEntry?.groundBottom ?: artworkGround
    }
    val paintedGround = artworkGround ?: customRoles.effectiveAuraGround(pureBlack, fallback = scheme.surface)
    // Text and accents are measured against the LIGHTER of the two ground tones: light ink on a dark
    // ground has its worst contrast on the lighter one, so the guarantee holds over the whole gradient.
    val screenGround = if (artworkGroundBottom != null && artworkGroundBottom.luminance() > paintedGround.luminance()) {
        artworkGroundBottom
    } else {
        paintedGround
    }
    // Row 1028: the player's ground is the song playing's flat tone; beside a page (split pane) the one ink, the accents and the
    // text steps are measured on the lighter of the two grounds — the song's and the page's — so they read on both.
    val playerGround = if (flatInForce) songFlatEntry?.flatGround ?: BitChordPageBlack else null
    val pageGround = if (flatInForce) flatEntry?.flatGround ?: BitChordPageBlack else null
    val besideGround = if (AuraCoverFocus.playerBesidePage) pageGround else null
    val ground = if (besideGround != null && besideGround.luminance() > screenGround.luminance()) besideGround else screenGround
    // Row 1028 (owner 2026-12-09, «ya no quiero nada de los anteriores colores»): in the new design the accents, the ink and the
    // timeline always come from the flat tone in force (the song's while the player shows, else the page's, else the song's),
    // never from the cover's previous colours.
    val flatTone = if (flatInForce) artworkEntry?.flatGround else null
    val resolved = remember(followsUser, scheme.primary, ground, artworkEntry, flatTone) {
        when {
            flatTone != null -> AuraAccent.fromFlatTone(flatTone, ground)
            artworkEntry != null -> AuraAccent.fromCover(
                seed = artworkEntry.accentSeed,
                second = artworkEntry.coverSecondary,
                third = artworkEntry.coverTertiary,
                ground = ground,
            )
            followsUser -> AuraAccent.from(scheme.primary, ground)
            else -> AuraAccent.Brand
        }
    }
    val inkSeed = flatTone ?: artworkSeed
    val artworkInk = remember(inkSeed, ground) {
        val seed = inkSeed ?: return@remember null
        val (hue, saturation, _) = ColorPickerConversions.colorToHsv(seed)
        // Soft tint of the cover hue at high value — still reads as "white text", not a neon label. A grey
        // seed (black-and-white cover) has hue 0 by convention: tinting it would paint pink text.
        val tint = if (saturation <= 0.05f) 0f else 0.10f
        ensureLegibleOn(
            color = ColorPickerConversions.hsvToColor(hue, tint, 0.96f),
            against = ground,
            minRatio = 4.5f,
        )
    }
    // The timeline gradient: the cover's colours, each brought to ≥ 3:1 (WCAG 1.4.11, a graphical object)
    // on the ground. Once per track, like everything else here.
    val spectrum = remember(artworkEntry, ground, flatTone) {
        if (flatTone != null) return@remember null
        artworkEntry?.spectrum?.takeIf { it.isNotEmpty() }?.map {
            ensureLegibleOn(it, ground, PROGRESS_MIN_CONTRAST)
        }
    }
    // Drives the ground/ink ease of [AuraPalette.apply]: one step per frame for one second per track change (row 1047: the
    // player's ground is drawn on every frame of it, the composed colours still change 16 times), and it ends by itself.
    LaunchedEffect(artworkGround, artworkGroundBottom, artworkInk, flatInForce, playerGround, besideGround, pageGround, resolved) {
        while (!AuraPalette.stepGroundTransition(android.os.SystemClock.uptimeMillis())) {
            withFrameMillis { }
        }
    }
    // 3 is the shipped default of ThumbnailCornerRadiusKey and 1.0 the identity multiplier, so a user
    // who never touched the control gets the render's radii to the pixel.
    val scale = (cornerRadius / 3f).coerceAtLeast(0f)
    val corners = remember(scale) {
        if (scale == 1f) AuraCoverCorners.Render else AuraCoverCorners(scale)
    }

    AuraPalette.apply(
        next = resolved,
        pureBlack = pureBlack,
        coverCorners = corners,
        roles = customRoles,
        artworkInk = artworkInk,
        artworkGround = artworkGround,
        artworkGroundBottom = artworkGroundBottom,
        spectrum = spectrum,
        animate = true,
        flatGround = flatInForce,
        playerGround = playerGround,
        besideGround = besideGround,
        playerShown = playerShown,
        pageGround = pageGround,
    )
}

/**
 * Row 1028: the flat-ground entry of the cover [key] / [url] for [role] (the page's or the song's), extracted once and cached
 * ([AuraBloomCache.ensureFlat]); while a new cover resolves the previous one holds, and after [AURA_COVER_HOLD_MS] without it,
 * null. Null outside the new design ([enabled]). Review of row 1028: the hold and the give-up live in [AuraFlatHold], ONE per
 * role for every [AuraPaletteSync] copy (shell, bar, mini, player, queue…), so a copy composed later never paints a different
 * colour than the others while a cover resolves.
 */
@Composable
private fun rememberAuraFlatEntry(role: String, key: String?, url: String?, enabled: Boolean): AuraBloomEntry? {
    val context = LocalContext.current
    val flatSource = AuraBloomCache.entry(key)
    val cover = if (key.isNullOrEmpty() || url.isNullOrEmpty()) null else "$key\n$url"
    LaunchedEffect(key, url, enabled, flatSource != null && flatSource.flatGround == null, flatSource?.flatGround != null) {
        if (!enabled || key.isNullOrEmpty() || url.isNullOrEmpty() || cover == null) return@LaunchedEffect
        AuraBloomCache.ensureFlat(context, key, url)
        if (AuraBloomCache.entry(key)?.flatGround != null) {
            // Row 1065 (review 2): the give-up is lifted only by an attempt that worked (back online, another copy's extraction
            // landed), never by one more copy composing — that showed the song's colour over a page for 4 s, then the page's.
            AuraFlatHold.retry(role, cover)
        } else if (!AuraFlatHold.gaveUpOn(role, cover)) {
            delay(AURA_COVER_HOLD_MS)
            if (AuraBloomCache.entry(key)?.flatGround == null) AuraFlatHold.giveUp(role, cover)
        }
    }
    return if (enabled) AuraFlatHold.resolve(role, cover, flatSource) else null
}

/**
 * Review of row 1028: the held flat entry and the give-up of each role ([AURA_FLAT_PAGE], [AURA_FLAT_SONG]), shared by every
 * [AuraPaletteSync] copy instead of one `remember` per copy. The held entry is a plain field written during composition (as
 * before, never read as state: the cache's own snapshot map is what recomposes); the give-up is snapshot state, written by an
 * effect 4 s after a cover failed, so every copy recomposes onto the same null.
 */
internal object AuraFlatHold {
    private val held = HashMap<String, AuraBloomEntry>()
    private val gaveUp = androidx.compose.runtime.mutableStateMapOf<String, String>()

    /** [cover] (key + url) of [role] did not resolve in time. */
    fun giveUp(role: String, cover: String?) {
        if (cover != null && gaveUp[role] != cover) gaveUp[role] = cover
    }

    /** Row 1065 (review): [cover] of [role] did not resolve in time (read as state). */
    fun gaveUpOn(role: String, cover: String): Boolean = gaveUp[role] == cover

    /** An attempt at [cover] worked after all (row 1065 review 2: only then, not on a copy composing): its give-up is lifted. */
    fun retry(role: String, cover: String?) {
        if (cover != null && gaveUp[role] == cover) gaveUp.remove(role)
    }

    /** [source] when its flat colour is ready, else the role's previous one while [cover] resolves; null with no cover / given up. */
    @Synchronized
    fun resolve(role: String, cover: String?, source: AuraBloomEntry?): AuraBloomEntry? {
        if (cover == null || gaveUp[role] == cover) {
            held.remove(role)
            return null
        }
        if (source?.flatGround != null) {
            held[role] = source
            return source
        }
        return held[role]
    }

    /** Test hook. */
    @Synchronized
    internal fun reset() {
        held.clear()
        gaveUp.clear()
    }
}

/** Role of the page's flat entry in [AuraFlatHold] (the page's own cover, else the song's — what the screens wear). */
internal const val AURA_FLAT_PAGE = "page"

/** Role of the song playing's flat entry in [AuraFlatHold] (what the player wears). */
internal const val AURA_FLAT_SONG = "song"

/** Duration of the ground/ink ease on a track change — the feel of the lobes' ~1 s dissolve. */
internal const val GROUND_TRANSITION_MS = 1_000L

/** Quantised steps of that ease: each one is a single snapshot write. */
internal const val GROUND_TRANSITION_STEPS = 16

private const val TRANSITION_NOT_STARTED = Long.MIN_VALUE

/** WCAG 1.4.11 (graphical objects): the timeline's colours against the ground. */
internal const val PROGRESS_MIN_CONTRAST = 3f

/**
 * Progress 0..1 of the ground/ink ease [elapsedMs] after it started: ease-out cubic (fast start, soft
 * landing, like the lobes' no-bounce spring), quantised to [GROUND_TRANSITION_STEPS] so it costs at most
 * that many writes. Pure, for test.
 */
internal fun groundTransitionProgress(elapsedMs: Long): Float =
    (kotlin.math.floor(groundTransitionEase(elapsedMs) * GROUND_TRANSITION_STEPS) / GROUND_TRANSITION_STEPS).coerceIn(0f, 1f)

/** Row 1047: the same ease-out cubic, not quantised — what the player's ground draws ([AuraPalette.PlayerGroundDrawn]). Pure, for test. */
internal fun groundTransitionEase(elapsedMs: Long): Float {
    if (elapsedMs <= 0L) return 0f
    if (elapsedMs >= GROUND_TRANSITION_MS) return 1f
    val t = elapsedMs.toFloat() / GROUND_TRANSITION_MS
    return 1f - (1f - t) * (1f - t) * (1f - t)
}

/**
 * Owner 2026-10-06 (*"la veo muy oscura"*) and 2026-10-07 (*"un poco más claro y más colorido"*): the
 * cover's hue as the ground, so every song paints its own colour instead of one blue-black. An achromatic
 * (black-and-white) cover keeps zero chroma: a neutral charcoal, never an invented hue.
 *
 * Owner 2026-10-09 — PERCEPTUAL now: one Oklab lightness ([AuraCoverMix.GROUND_L] 0.22) for every hue,
 * chroma ≤ 0.05. The old HSV value 0.18 painted a yellow ground at L ≈ 0.30 and a blue one at L ≈ 0.21 —
 * "lighter" meant "yellower". Measured against the cover-tinted ink [AuraPaletteSync] uses, over every hue:
 * full ink ≥ 12.5:1 and every text step ≥ AA 4.5:1 (AuraAppearanceTest pins it).
 *
 * This is the single-colour ground (fallback). The full cover mix — near-black when the cover is mostly
 * black, two-toned with its second colour — is [AuraCoverMix.groundFor], carried by [AuraBloomEntry.ground].
 */
fun auraArtworkGround(seed: Color): Color = Color(AuraCoverMix.colouredGroundArgb(seed.toArgb()))

/** Brightness (HSV value) of the cover-coloured glass: deep enough that light labels stay AA on it. */
internal const val COVER_GLASS_VALUE = 0.30f

/** How much of that deep shade replaces the plain raised ground. */
internal const val COVER_GLASS_MIX = 0.84f

/**
 * A cover with any colour at all gets at least this saturation in the glass: the accent is lightened to stay AA on the
 * dark ground, and lightening washes the saturation out (a pale yellow accent is nearly grey), which left some covers'
 * glass indistinguishable from the plain one. A grey cover (saturation below [COVER_GLASS_GREY_BELOW]) stays grey.
 */
internal const val COVER_GLASS_MIN_SATURATION = 0.80f
internal const val COVER_GLASS_GREY_BELOW = 0.12f

/**
 * The glass is never lighter than this (relative luminance). HSV value is not lightness: at the same value a green or a
 * yellow is several times brighter than a blue, and the nav labels ([AuraPalette.NavInactive]) keep ≥ 4.5:1 only while
 * the glass under them stays this dark (AuraAppearanceTest walks every hue). Bright hues are darkened until they fit.
 */
internal const val COVER_GLASS_MAX_LUMINANCE = 0.034f

/**
 * How much of [AuraPalette.WindowGlassTint] the floating windows' glass paints (the rest is the blurred screen behind it): 0.85
 * left 15 % of the screen, i.e. a near-black slab; 0.58 lets the cover's own colours show through.
 */
internal const val FLOATING_WINDOW_GLASS_ALPHA = 0.58f

/** The plate under the glass (and the glass' own no-blur fallback) is this opaque: never a solid slab. */
internal const val FLOATING_WINDOW_PLATE_ALPHA = 0.72f

/** How much darker than [AuraPalette.GroundRaised] the window tint is: the floor that keeps the ink readable over a mid bloom. */
internal const val FLOATING_WINDOW_VEIL = 0.15f

/**
 * Row 1022: how much black the new design's flat ground takes for its raised step ([AuraPalette.GroundRaised]: the pill, the
 * player's merged menu). Darker, not lighter: the ink is walked to ≥ 4.5:1 on the ground, so it keeps it on a darker step.
 */
internal const val FLAT_RAISED_SHADE = 0.08f

/**
 * Row 1028: the new design's ground with nothing playing and no page of its own — BitChord's page colour (its dark scheme's
 * `background`, `chromePageColor` outside a detail page). Adapted from kushagrasinghx/BitChord@06b6585 (GPL-3.0):
 * app/src/main/java/com/music/bitchord/ui/theme/Theme.kt (`DarkColors.background = Color.Black`).
 */
internal val BitChordPageBlack = Color(0xFF000000)

/** Row 1131: the mock's tonal card — its tint is the tone +101/255 per channel, painted at 13 %. */
internal const val CARD_TINT_LIFT = 101f / 255f
internal const val CARD_TINT_ALPHA = 0.13f

/**
 * Row 1131: [tone] lifted by [lift] on each sRGB channel (capped at 1) — lighter in the SAME hue and chroma, the way mock18 lifts
 * its cards and its light from the cover's tone. Opaque.
 */
internal fun auraToneLift(tone: Color, lift: Float): Color = Color(
    red = (tone.red + lift).coerceAtMost(1f),
    green = (tone.green + lift).coerceAtMost(1f),
    blue = (tone.blue + lift).coerceAtMost(1f),
)

/** The alpha of the three secondary-text steps over [AuraPalette.OnGround] (row 341: muted 0.58, faint 0.55, ghost 0.54). */
@Immutable
internal data class AuraTextAlphas(val muted: Float, val faint: Float, val ghost: Float) {
    /** Row 1028: each step at least [other]'s, so the text reads on both grounds. */
    fun atLeast(other: AuraTextAlphas?): AuraTextAlphas =
        if (other == null) this else AuraTextAlphas(maxOf(muted, other.muted), maxOf(faint, other.faint), maxOf(ghost, other.ghost))

    companion object {
        val Default = AuraTextAlphas(muted = 0.58f, faint = 0.55f, ghost = 0.54f)
    }
}

/** Row 341's floor for text on the ground (WCAG AA), kept by the secondary steps on the flat ground too. */
internal const val FLAT_TEXT_MIN_CONTRAST = 4.5f

/**
 * Row 1022: the secondary-text alphas for [ink] on the new design's flat [ground] — each of [AuraTextAlphas.Default] raised in
 * 0.01 steps, never lowered, until it reads ≥ [FLAT_TEXT_MIN_CONTRAST] on [ground] (at most 1: the ink itself, ≥ 4.5:1 by
 * construction). [AuraPalette.GroundRaised] and the floating windows are darker than the ground there, so they read better still.
 */
internal fun flatTextAlphasOn(ink: Color, ground: Color): AuraTextAlphas {
    fun lift(base: Float): Float {
        var alpha = base
        while (alpha < 1f && contrastRatio(ink.copy(alpha = alpha).compositeOver(ground), ground) < FLAT_TEXT_MIN_CONTRAST) {
            alpha = minOf(1f, alpha + 0.01f)
        }
        return alpha
    }
    val d = AuraTextAlphas.Default
    return AuraTextAlphas(muted = lift(d.muted), faint = lift(d.faint), ghost = lift(d.ghost))
}

/**
 * Row 1022: the chrome's glass on the new design's flat ground — [base] (the flat colour's window tint) darkened in plain sRGB
 * steps, so its hue and saturation stay the flat colour's, until it is under [COVER_GLASS_MAX_LUMINANCE] and [navInk] (the
 * unselected nav labels) reads ≥ [COVER_GLASS_MIN_MUTED_CONTRAST] on it: the same ceiling rows 341/417 hold for the cover glass.
 */
internal fun flatGlassTintOf(base: Color, navInk: Color): Color {
    var glass = base
    var steps = 0
    fun navTooFaint(): Boolean =
        navInk.luminance() > glass.luminance() &&
            contrastRatio(navInk.compositeOver(glass), glass) < COVER_GLASS_MIN_MUTED_CONTRAST
    while ((glass.luminance() > COVER_GLASS_MAX_LUMINANCE || navTooFaint()) && steps++ < 48) {
        glass = Color(glass.red * 0.92f, glass.green * 0.92f, glass.blue * 0.92f, glass.alpha)
    }
    return glass
}

/** Blur of the window glass, in dp (the bars use 18): wide enough that the detail behind stops competing with the text. */
internal const val FLOATING_WINDOW_BLUR_DP = 28f

/** High-performance mode: no wide blur, the glass is this firm instead (the screen shows through less, reads like the plate). */
internal const val FLOATING_WINDOW_LEAN_ALPHA = 0.90f

/** The secondary ink (58 % of the cover-tinted ink) keeps at least this contrast on the glass; WCAG AA is 4.5. */
internal const val COVER_GLASS_MIN_MUTED_CONTRAST = 4.5f

/**
 * The glass tint for a cover whose accent is [accent], over the chrome's plain [ground]: the accent's hue and
 * saturation (a little boosted) at a fixed dark value, blended with the ground. Pure, so a test can walk every hue.
 */
internal fun coverGlassTintOf(
    accent: Color,
    ground: Color,
    mutedInk: Color? = null,
    // The floating windows are painted at [translucency] over a screen, so their ink is judged on the plate AS SEEN: the
    // tint at that alpha over [behind]. The default (opaque, nothing behind) is the bars' original rule.
    translucency: Float = 1f,
    behind: Color? = null,
    minSaturation: Float = COVER_GLASS_MIN_SATURATION,
): Color {
    val (hue, saturation, _) = iad1tya.echo.music.ui.component.ColorPickerConversions.colorToHsv(accent)
    val tintedSaturation = if (saturation < COVER_GLASS_GREY_BELOW) {
        saturation
    } else {
        maxOf(saturation * 1.15f, minSaturation).coerceAtMost(1f)
    }
    fun glassAt(value: Float): Color =
        iad1tya.echo.music.ui.component.ColorPickerConversions.hsvToColor(hue, tintedSaturation, value)
            .copy(alpha = COVER_GLASS_MIX)
            .compositeOver(ground)
    var value = COVER_GLASS_VALUE
    var glass = glassAt(value)
    var steps = 0
    // The floating windows paint THIS colour as their plate, so the secondary ink (artist names, subtitles) must clear
    // the text bar on it too — enforced here, on the real ink, instead of hoping a hue sweep covers every cover ground.
    fun seen(): Color = if (behind == null) glass else glass.copy(alpha = translucency).compositeOver(behind)
    fun inkTooFaint(): Boolean =
        // Darkening only helps LIGHT ink; a dark custom ink on a dark glass is the theme's call, not ours.
        mutedInk != null && mutedInk.luminance() > seen().luminance() &&
            contrastRatio(mutedInk.compositeOver(seen()), seen()) < COVER_GLASS_MIN_MUTED_CONTRAST
    while ((glass.luminance() > COVER_GLASS_MAX_LUMINANCE || inkTooFaint()) && steps++ < 24) {
        value *= 0.92f
        glass = glassAt(value)
    }
    return glass
}

/**
 * The three blurred radial gradients that sit behind every new screen. Held as data (not as a [Brush])
 * precisely so it can be computed ONCE PER TRACK and cached — see [AuraBloomCache].
 */
@Immutable
data class AuraBloomColors(
    /** `radial-gradient(44% 38% at 26% 20%, rgba(63,231,206,.32))`. */
    val topLeft: Color,
    /** `radial-gradient(48% 42% at 82% 16%, rgba(122,92,255,.30))`. */
    val topRight: Color,
    /** `radial-gradient(52% 38% at 50% 50%, rgba(47,166,240,.24))`. */
    val center: Color,
    /**
     * Owner 2026-10-09: the two LOWER lobes, so the cover's colours reach the whole screen instead of the
     * top two thirds. Transparent = not drawn at all (the brand bloom keeps the render's three lobes).
     */
    val bottomLeft: Color = Color.Transparent,
    val bottomRight: Color = Color.Transparent,
) {
    companion object {
        /**
         * The render's own bloom, in the accent the user chose. Used whenever a track has no extracted
         * colours (and on every screen with no now-playing context at all).
         *
         * A getter, not a `val`: it is built from [AuraPalette]'s accents, which move with the theme.
         * Equality is structural, so [AuraBloomCache] and `rememberAuraBloom`'s `LaunchedEffect` key
         * still compare two brands as equal.
         */
        val Brand: AuraBloomColors
            get() = AuraBloomColors(
                topLeft = AuraPalette.Teal.copy(alpha = 0.32f),
                topRight = AuraPalette.Violet.copy(alpha = 0.30f),
                center = AuraPalette.Blue.copy(alpha = 0.24f),
            )
    }
}

/**
 * Corner radius, in dp, of an artwork frame whose shorter side is [sideDp]: a straight line through Apple Music's
 * two measured points (≈ 3.5 dp at 44 dp, ≈ 8.5 dp at 182 dp), kept between 3 and 14 dp, times the user's [scale],
 * and never more than half the side. Pure, for test.
 */
fun auraArtworkCornerDp(sideDp: Float, scale: Float = 1f): Float =
    ((2.1f + 0.035f * sideDp).coerceIn(3f, 14f) * scale).coerceIn(0f, (sideDp / 2f).coerceAtLeast(0f))

/** [auraArtworkCornerDp] as a [Shape]: the radius is computed from the frame it is asked to outline. */
@Immutable
class AuraArtworkShape(private val scale: Float) : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline {
        val px = density.density
        val radius = auraArtworkCornerDp(minOf(size.width, size.height) / px, scale) * px
        return Outline.Rounded(RoundRect(0f, 0f, size.width, size.height, CornerRadius(radius)))
    }

    override fun equals(other: Any?): Boolean = other is AuraArtworkShape && scale == other.scale
    override fun hashCode(): Int = scale.hashCode()
}
