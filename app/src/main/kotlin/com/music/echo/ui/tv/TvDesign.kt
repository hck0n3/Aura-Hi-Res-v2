package iad1tya.echo.music.ui.tv

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.ui.graphics.lerp
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.gestures.BringIntoViewSpec
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.layout
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.Density
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalContext
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.music.innertube.utils.parseCookieString
import iad1tya.echo.music.ui.player.PlayingSongCover
import iad1tya.echo.music.LocalPlayerConnection
import iad1tya.echo.music.R
import iad1tya.echo.music.constants.InnerTubeCookieKey
import iad1tya.echo.music.license.LicenseLogic
import iad1tya.echo.music.ui.newui.AuraBloomCache
import iad1tya.echo.music.ui.newui.AuraCoverFocus
import iad1tya.echo.music.ui.screens.Screens
import iad1tya.echo.music.ui.utils.listCoverUrl
import iad1tya.echo.music.utils.GuestProfile
import iad1tya.echo.music.utils.rememberPreference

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

/**
 * Flat colours of the TV shell, Spotify on Android TV's (owner 2026-12-03: «que los fondos oscuros en modo TV sean igual que los
 * de Spotify»). Sampled on his photos, where the camera lifts the blacks and tints them blue (his own Aura ground #262626 reads
 * #2c2e3b–#373a3f in 4c2de93b): the neutral value under that cast is kept.
 */
internal object TvColors {
    /**
     * The one ground of every TV page: a neutral near-black. Sampled #14141c (34b09746 artist, under the shelves), #131419 and
     * #0f0e14 (246e0c50 artist), #1a191f–#181822 (ed4f14b0 library, between the tiles): blue cast and black lift removed.
     */
    val Ground = Color(0xFF121212)
    /**
     * Chips, pills, round buttons and the menu: Spotify's grey on that ground. Sampled #2f313d–#424348 (246e0c50 «Siguiendo»,
     * the shuffle circle, the chips) against that photo's #131419 ground: about 2.6× the ground, neutral.
     */
    val GroundRaised = Color(0xFF333333)
    val OnGround = Color.White
    val OnGroundMuted = Color(0xFFB3B3B3)
    val OnFocus = Color(0xFF121212)
    val FocusOutline = Color.White
    /** The small line over a page's title. */
    val Kicker = Color(0xFF63F0DA)
}

/** The controls of the account menu and of Ajustes: a button's plate, Ajustes' right side, a chosen and a free choice, a switch. */
internal object TvControls {
    val Plate = Color(0x1FFFFFFF)
    val Panel = Color(0x66000000)
    val Chosen = Color(0x59FFFFFF)
    val Free = Color(0x33000000)
    val SwitchOff = Color(0xFF5A5A5A)
    val SwitchOffFocused = Color(0xFF8A8A8A)
}

/** The TV's «Cristal transparente» ([tvGlass]) and the ground a menu's glass keeps under it, dark enough to read on. */
internal object TvGlass {
    val Clear = Color(0x00FFFFFF)
    val SheenTop = Color(0x38FFFFFF)
    val SheenMiddle = Color(0x14FFFFFF)
    val SheenFoot = Color(0x22FFFFFF)
    val EdgeTop = Color(0x73FFFFFF)
    val EdgeFoot = Color(0x2EFFFFFF)
    val Menu = Color(0xF41A141E)
}

/** [color] towards black by [amount]. Pure. */
internal fun tvShade(color: Color, amount: Float): Color = lerp(color.copy(alpha = 1f), Color.Black, amount)

/** [color] as a ground for white text: darkened as much as it is bright. Pure, for test. */
internal fun tvGroundOf(color: Color): Color {
    val solid = color.copy(alpha = 1f)
    val light = solid.luminance()
    return if (light <= TV_TEXT_GROUND_LUMINANCE) solid else tvShade(solid, 1f - Math.cbrt((TV_TEXT_GROUND_LUMINANCE / light).toDouble()).toFloat() + 0.08f)
}

/** The brightest a coloured card is under white text. */
internal const val TV_TEXT_GROUND_LUMINANCE = 0.22f

// ── Spotify on Android TV's sizes (owner 2026-12-03: «la exploración y su contenido debe ser de los mismos tamaños que ofrece
// Spotify en Android TV»). Measured on the owner's photos of Spotify on his TV and converted to a 960×540 dp screen; [TvScaled]
// lays every TV screen out on exactly 960×540 dp whatever the TV reports, so these sizes keep Spotify's proportions on any TV.
// Photos (uploads of 2026-12-03): 03095f75 Inicio · ed4f14b0 Tu biblioteca · be060cbc Buscar · 7a284efa album ·
// 246e0c50 / 34b09746 artist · 8bb8c7a7 / b5dfb116 player · a8153433 Información.

/** The design screen every TV size is measured on. */
internal const val TV_DESIGN_WIDTH_DP = 960
internal const val TV_DESIGN_HEIGHT_DP = 540

internal object TvSpacing {
    /** Side margin of every TV screen (03095f75: 40 dp · 7a284efa: 46 · 8bb8c7a7: 42 · be060cbc: 49): overscan-safe. */
    val Edge: Dp = 44.dp
    /** Between two shelves (246e0c50: 189 dp shelf pitch less the 103 dp card, its two lines and the title). */
    val ShelfGap: Dp = 20.dp
    /** Between two cards of a shelf or the library grid (03095f75: pitch 125 − card 105; ed4f14b0: 125 − 104). */
    val CardGap: Dp = 20.dp
}

/** The five places under Inicio's title, in their own colours (owner's design, 2026-12-26). */
internal object TvPlaces {
    val Request = TvPosterLook(Color(0xFFF0563F), Color(0xFF7A3BD1))
    val Liked = TvPosterLook(Color(0xFFF03A68), Color(0xFFB3164F))
    val Top = TvPosterLook(Color(0xFFDB7411), Color(0xFFB0520A))
    val Downloaded = TvPosterLook(Color(0xFF12A191), Color(0xFF0A6F67))
    val Shuffle = TvPosterLook(Color(0xFF8A6BFF), Color(0xFF4A35C0))
}

/** «Radar de novedades»' own colours. */
internal val TvRadarLook = TvPosterLook(Color(0xFF3F7CF0), Color(0xFF2A1190))

/** The colours of a door of «Tu biblioteca», by its key. */
internal fun tvDoorLook(key: String): TvPosterLook = when (key) {
    "liked" -> TvPosterLook(Color(0xFFFF1F5A), Color(0xFFB3004A))
    "downloaded" -> TvPosterLook(Color(0xFF12A191), Color(0xFF06766C))
    "top" -> TvPosterLook(Color(0xFFE8690F), Color(0xFFB84200))
    "favorite_albums" -> TvPosterLook(Color(0xFF3F7CF0), Color(0xFF1B3A9C))
    "podcasts" -> TvPosterLook(Color(0xFF8A6BFF), Color(0xFF4A35C0))
    "exported" -> TvPosterLook(Color(0xFF2F9E55), Color(0xFF0F5A38))
    "exported_videos" -> TvPosterLook(Color(0xFFC043B0), Color(0xFF5A1A7D))
    "local" -> TvPosterLook(Color(0xFFBF8212), Color(0xFF7A4305))
    "history" -> TvPosterLook(Color(0xFF5A6B85), Color(0xFF2A3548))
    else -> TvPosterLook(Color(0xFFD9475F), Color(0xFF6B1F3A))
}

/** A mood of Inicio has no colour of its own: one of Aura's, by its place in the page. */
internal fun tvMoodLook(index: Int): TvPosterLook = TvMoodLooks[index.mod(TvMoodLooks.size)]

private val TvMoodLooks = listOf(
    TvPosterLook(Color(0xFFF0563F), Color(0xFF8E1F3C)),
    TvPosterLook(Color(0xFF148F7A), Color(0xFF0A3D45)),
    TvPosterLook(Color(0xFF3F7CF0), Color(0xFF1B2F8C)),
    TvPosterLook(Color(0xFFD93683), Color(0xFF6B0F4C)),
    TvPosterLook(Color(0xFF8A6BFF), Color(0xFF3A2596)),
    TvPosterLook(Color(0xFFDB7411), Color(0xFF7A2A0C)),
    TvPosterLook(Color(0xFF2F9E55), Color(0xFF0F4A38)),
    TvPosterLook(Color(0xFFC043B0), Color(0xFF4B1A7D)),
    TvPosterLook(Color(0xFFE0413F), Color(0xFF6B0F1F)),
    TvPosterLook(Color(0xFF2A7FB5), Color(0xFF17306B)),
)

internal object TvShapes {
    val Card = RoundedCornerShape(6.dp)
    val Pill = RoundedCornerShape(50)
}

/** The app's face with its real weights (its file is variable): bold is drawn bold, never a thickened regular. */
private val TvFontFamily = FontFamily(
    listOf(400, 500, 600, 700, 800).map {
        Font(R.font.google_sans_flex, FontWeight(it), variationSettings = FontVariation.Settings(FontVariation.weight(it)))
    },
)

internal object TvType {
    /** Inicio's focused title (03095f75 «Smooth Jazz 2000»: cap 42 px → 40 sp). */
    val Hero = TextStyle(fontFamily = TvFontFamily, fontWeight = FontWeight.Bold, fontSize = 40.sp, lineHeight = 46.sp)
    /** Album / list / artist name (7a284efa: 28 sp · 246e0c50: 27 sp). */
    val Title = TextStyle(fontFamily = TvFontFamily, fontWeight = FontWeight.Bold, fontSize = 28.sp, lineHeight = 34.sp)
    /** The player's song title (8bb8c7a7: cap 33 px → 34 sp). */
    val PlayerTitle = TextStyle(fontFamily = TvFontFamily, fontWeight = FontWeight.Bold, fontSize = 34.sp, lineHeight = 40.sp)
    /** The player's artist line (8bb8c7a7 «Michele Pillar»: 15 sp, bold). */
    val PlayerArtist = TextStyle(fontFamily = TvFontFamily, fontWeight = FontWeight.Bold, fontSize = 15.sp, lineHeight = 20.sp)
    /** A shelf's title (03095f75 «Vistazo al pasado», 246e0c50 «Populares»: 19 sp). */
    val Shelf = TextStyle(fontFamily = TvFontFamily, fontWeight = FontWeight.Bold, fontSize = 19.sp, lineHeight = 24.sp)
    /** Card title / subtitle (03095f75: 14 sp / 11 sp). */
    val CardTitle = TextStyle(fontFamily = TvFontFamily, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, lineHeight = 18.sp)
    val CardSubtitle = TextStyle(fontFamily = TvFontFamily, fontWeight = FontWeight.Normal, fontSize = 11.sp, lineHeight = 14.sp)
    /** Running text: descriptions, meta lines, the bio (03095f75 description, 7a284efa meta: 13 sp). */
    val Body = TextStyle(fontFamily = TvFontFamily, fontWeight = FontWeight.Medium, fontSize = 13.sp, lineHeight = 18.sp)
    /** Chips, pills and buttons (ed4f14b0 chips, 8bb8c7a7 pills: 13 sp). */
    val Label = TextStyle(fontFamily = TvFontFamily, fontWeight = FontWeight.SemiBold, fontSize = 13.sp, lineHeight = 18.sp)
    /** The top bar's destinations (ed4f14b0 «Tu biblioteca»: 14 sp). */
    val Tab = TextStyle(fontFamily = TvFontFamily, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, lineHeight = 18.sp)
    /** A track row's title / artist (7a284efa: 18 sp / 13 sp). */
    val TrackTitle = TextStyle(fontFamily = TvFontFamily, fontWeight = FontWeight.Bold, fontSize = 18.sp, lineHeight = 22.sp)
    val TrackSubtitle = TextStyle(fontFamily = TvFontFamily, fontWeight = FontWeight.Medium, fontSize = 13.sp, lineHeight = 17.sp)
    /** Over a video with its controls hidden (owner 2026-12-26: discreet). The shadow keeps it legible over a white picture. */
    private val VideoShadow = Shadow(Color.Black.copy(alpha = 0.9f), Offset(0f, 1f), blurRadius = 8f)
    val VideoTitle = TextStyle(fontFamily = TvFontFamily, fontWeight = FontWeight.SemiBold, fontSize = 13.sp, lineHeight = 17.sp, shadow = VideoShadow)
    val VideoArtist = TextStyle(fontFamily = TvFontFamily, fontWeight = FontWeight.Medium, fontSize = 10.5.sp, lineHeight = 14.sp, shadow = VideoShadow)
    /** The line over a page's title (owner's design, 2026-12-26). */
    val Kicker = TextStyle(fontFamily = TvFontFamily, fontWeight = FontWeight.Bold, fontSize = 13.sp, lineHeight = 17.sp, letterSpacing = 1.2.sp)
    /** A page's own title: Inicio's, Novedades', a genre's. */
    val Page = TextStyle(fontFamily = TvFontFamily, fontWeight = FontWeight.ExtraBold, fontSize = 54.sp, lineHeight = 54.sp, letterSpacing = (-0.025).em)
    /** A name on a coloured card. */
    val Poster = TextStyle(fontFamily = TvFontFamily, fontWeight = FontWeight.Bold, fontSize = 18.sp, lineHeight = 21.sp)
    /** The player's times (8bb8c7a7: 12 sp). */
    val Time = TextStyle(fontFamily = TvFontFamily, fontWeight = FontWeight.Medium, fontSize = 12.sp, lineHeight = 15.sp)
}

/** Height the top bar takes over every TV screen; the screens are laid out below it (7a284efa: the first row at 96 dp). */
internal val TvTopBarHeight: Dp = 76.dp

/** Square card of a shelf and of the library grid (03095f75: 105 dp · ed4f14b0: 104 · 246e0c50: 103 · be060cbc: 104). */
internal val TvCardWidth: Dp = 106.dp

/** The room under a small card for its name and its second line. */
internal val TvCardTextHeight: Dp = 54.dp

/** A round button: actions of a page, the player's transport (7a284efa: 36 dp · 246e0c50: 34 · 8bb8c7a7: 38). */
internal val TvCircleSize: Dp = 38.dp

/** The big round play (7a284efa: 50 dp + ring · 8bb8c7a7: 51 · 246e0c50: 45). */
internal val TvPlaySize: Dp = 52.dp

/** Height of a chip, a pill and the search field (ed4f14b0 chips: 36 dp · 8bb8c7a7 pills: 37 · be060cbc field: 36). */
internal val TvControlHeight: Dp = 36.dp

/** The top bar's avatar (ed4f14b0: 37 dp) and the now-playing chip's cover (7a284efa: 38 dp). */
internal val TvAvatarSize: Dp = 38.dp

/** Album / list cover of a page's left column (7a284efa: 146 dp). */
internal val TvPageCoverSize: Dp = 146.dp

/** An artist's round portrait when there is no wide photo (246e0c50: 139 dp). */
internal val TvPortraitSize: Dp = 140.dp

/** Where a page's right side starts (7a284efa track list: 0.36 of the width · 246e0c50 / 34b09746 chips: 0.37–0.39). */
internal const val TV_PAGE_LEFT_FRACTION = 0.36f

/** The artist's photo: the upper left of the screen (34b09746: about half the width, 0.6 of the height). */
internal const val TV_ARTIST_BANNER_WIDTH_FRACTION = 0.55f
internal const val TV_ARTIST_BANNER_HEIGHT_FRACTION = 0.62f

/** Where the artist page's shelves start (34b09746 / 246e0c50: the chips at 0.37–0.39 of the width). */
internal const val TV_ARTIST_LEFT_FRACTION = 0.37f

/** A track row: cover and height (7a284efa: 63 dp cover, 82 dp pitch). */
internal val TvTrackThumbSize: Dp = 62.dp
internal val TvTrackRowHeight: Dp = 82.dp

/** A video's 16:9 thumbnail in a track row, as tall as a song's cover (row 957: Apple Music's list). */
internal val TvTrackVideoThumbWidth: Dp = TvTrackThumbSize * (16f / 9f)

/** The player's cover beside the title (8bb8c7a7: 117 dp). */
internal val TvPlayerCoverSize: Dp = 118.dp

/**
 * The player's lyrics (owner 2026-12-05: «cuando activo la letra casi no se distingue»): the ground over the artist's photo at
 * the 0.85 of the TV's other scrims, the lines not being sung at the TV's muted text (`OnGroundMuted` is white at 0.70) instead
 * of the phone's 0.5, and the chosen text size 1.3×.
 */
internal const val TV_LYRICS_VEIL_ALPHA = 0.85f
internal const val TV_LYRICS_INACTIVE_ALPHA = 0.7f
internal const val TV_LYRICS_TEXT_SCALE = 1.3f

/** «Información»: the big cover (a8153433: 315 dp), the «Acerca del artista» card (306 dp wide) and its photo (50 dp). */
internal val TvInfoCoverSize: Dp = 315.dp
internal val TvInfoCardWidth: Dp = 306.dp
internal val TvInfoArtistPhotoSize: Dp = 50.dp

/** A mood / genre card of Buscar (owner's design, 2026-12-26). */
internal val TvGenreTileHeight: Dp = 104.dp

/** A compact tile and its gap («Tu año en Aura»'s; Inicio's own quick tiles are poster cards since row 2263). */
internal val TvQuickTileHeight: Dp = 50.dp
internal val TvQuickTileGap: Dp = 12.dp

/**
 * How much the TV's dp grow so the 960×540 dp design fills the screen: Spotify keeps its proportions on any TV, so must Aura
 * (a 1080p TV reports 960×540 dp at density 2, 1280×720 at 1.5, 1440×810 at 1.33). Bounded so a phone or tablet forced to the TV
 * form stays legible. Pure, for test.
 */
internal fun tvDesignScale(screenWidthDp: Int, screenHeightDp: Int): Float {
    if (screenWidthDp <= 0 || screenHeightDp <= 0) return 1f
    return minOf(screenWidthDp / TV_DESIGN_WIDTH_DP.toFloat(), screenHeightDp / TV_DESIGN_HEIGHT_DP.toFloat()).coerceIn(0.75f, 3f)
}

/** [tvDesignScale] of this screen, from the app's one window layer ([iad1tya.echo.music.ui.newui.auraWindowInfo]). */
@Composable
internal fun tvScreenScale(): Float {
    val window = iad1tya.echo.music.ui.newui.auraWindowInfo()
    return tvDesignScale(window.widthDp.toInt(), window.heightDp.toInt())
}

/** True inside [TvScaled]: a nested one never scales twice. */
private val LocalTvScaled = staticCompositionLocalOf { false }

/** T18: inside a TV page or the TV shell's chrome (the player) — never Settings, never a phone. */
@Composable
@ReadOnlyComposable
internal fun insideTvScreen(): Boolean = LocalTvScaled.current

/**
 * Lays [content] out on the 960×540 dp design screen: the density grows by [tvScreenScale] (text too, through the same
 * factor), so every size of this package is Spotify's proportion of the screen. Wraps each TV screen and the TV shell's chrome.
 */
@Composable
internal fun TvScaled(content: @Composable () -> Unit) {
    if (LocalTvScaled.current) {
        content()
        return
    }
    val density = LocalDensity.current
    val scale = tvScreenScale()
    val scaled = remember(density, scale) { Density(density.density * scale, density.fontScale) }
    // The keyline focus scrolling of every TV list, set explicitly (a TV's default pivots at 30 % of the list).
    val keyline = remember(scaled) { TvKeylineSpec(with(scaled) { TvKeyline.toPx() }) }
    CompositionLocalProvider(
        LocalDensity provides scaled,
        LocalTvScaled provides true,
        LocalBringIntoViewSpec provides keyline,
        content = content,
    )
}

/** Pixels asked for a card's artwork: the card is ~106 dp of a 960 dp design, ~300 px on a 4K TV. */
internal const val TV_CARD_DECODE_PX = 320

/** The same for a large card (132 dp, up to 178 dp tall) and the covers over a coloured page. */
internal const val TV_LARGE_CARD_DECODE_PX = 544

/** Pixels asked for the backdrop and the big covers (album, player): the 1200 px rendition, sharp across most of a 1080p screen. */
internal const val TV_BACKDROP_DECODE_PX = 1440

/** How long a focused card must stay focused before the backdrop follows it: scrolling a shelf never reloads per card. */
internal const val TV_BACKDROP_DEBOUNCE_MS = 150L

/** Crossfade of the backdrop when it does change. */
internal const val TV_BACKDROP_FADE_MS = 400

/**
 * Width of the bitmap Inicio's colour wash is painted into once per artwork, then drawn stretched (soft gradients only): the
 * phone's own lobe raster size (`AuraBloom.kt` `BLOOM_LOBE_RASTER_DIM`).
 */
internal const val TV_WASH_RASTER_PX = 256

/**
 * Focused cards, chips and buttons grow a little (drawn as a layer scale, never a re-layout). Android TV's focus tokens: a scale
 * from {1.025, 1.05, 1.1}, growing over [TV_FOCUS_ENTER_MS] and shrinking back over [TV_FOCUS_EXIT_MS] on [TvEase].
 */
internal const val TV_FOCUS_SCALE = 1.05f
internal const val TV_FOCUS_ENTER_MS = 300
internal const val TV_FOCUS_EXIT_MS = 500
/** The white outline's fade-in, with the pop. */
internal const val TV_FOCUS_ANIM_MS = TV_FOCUS_ENTER_MS

/** Android TV's standard easing for focus (CubicBezier 0, 0, 0.2, 1). */
internal val TvEase = CubicBezierEasing(0f, 0f, 0.2f, 1f)

/**
 * A seamless fade from [from] to [to] between [start] and [end] (fractions of the gradient): smoothstep alpha stops, so there is
 * no visible kink where it starts or ends (a 2-stop linear gradient shows bands on a TV). Use `Ground.copy(alpha = 0f)` for
 * «transparent», never `Color.Transparent` (black at zero alpha greys the blend). Pure, for test.
 */
internal fun tvEasedStops(start: Float, end: Float, from: Color, to: Color, steps: Int = TV_SCRIM_STEPS): List<Pair<Float, Color>> =
    (0..steps).map { i ->
        val t = i / steps.toFloat()
        val s = t * t * (3f - 2f * t)
        (start + (end - start) * t) to lerp(from, to, s)
    }

internal const val TV_SCRIM_STEPS = 10

/** The ground at zero alpha: the «transparent» end of every TV scrim. */
internal val TvGroundClear: Color = TvColors.Ground.copy(alpha = 0f)

/**
 * Focus scrolling of the TV lists (Android TV's keyline): a focused item that fits is brought to [keylinePx] from the start of
 * its list — the shelf title stays above it, a row's first card stays at the margin — or as far as the list's end allows.
 */
internal class TvKeylineSpec(private val keylinePx: Float) : BringIntoViewSpec {
    override fun calculateScrollDistance(offset: Float, size: Float, containerSize: Float): Float {
        val target = if (size <= containerSize && containerSize - keylinePx < size) containerSize - size else keylinePx
        return offset - target
    }
}

/** Where the focused item of a TV list lands: under the shelf title (vertical), at the side margin (rows). */
internal val TvKeyline: Dp = 48.dp

/**
 * The destinations of the top bar, in the owner's order (decision 1, 2026-12-03): Inicio · Buscar · Novedades · Tu biblioteca.
 * «Juntos» left the bar (owner 2026-12-03: «en la barra de arriba, quiero todo menos Escuchar juntos») and lives behind the
 * avatar with Ajustes and the account ([TvAuraMenu]).
 */
internal val TvTopBarTabs: List<Screens> = listOf(
    Screens.Home,
    Screens.Search,
    Screens.Novedades,
    Screens.Library,
)

/**
 * The top bar's destinations for this session: Novedades only with the account signed in (row 2281, owner 2026-12-24: «Solo con
 * sesión iniciada»). Pure, for test.
 */
internal fun tvTopBarTabs(signedIn: Boolean): List<Screens> =
    if (signedIn) TvTopBarTabs else TvTopBarTabs.filter { it != Screens.Novedades }

/** Whether the account is signed in, read as Ajustes reads it (a guest is not), and followed while it changes. */
@Composable
internal fun rememberTvSignedIn(): Boolean {
    val (cookie) = rememberPreference(InnerTubeCookieKey, "")
    return remember(cookie) { !GuestProfile.active && "SAPISID" in parseCookieString(cookie) }
}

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
        animationSpec = tween(if (focused) TV_FOCUS_ENTER_MS else TV_FOCUS_EXIT_MS, easing = TvEase),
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

/** Share of the cover's top bloom lobe a TV page's wash takes (the Aura album page's): never lighter than [TvColors.GroundRaised]. */
internal const val TV_COVER_WASH_STRENGTH = 0.45f

/** The wash colour of a page with its own cover (album, list, artist): that cover's main colour, extracted once per cover. */
@Composable
internal fun rememberTvCoverTint(coverUrl: String?, listArt: Boolean = false): State<Color> =
    rememberTvTint(if (coverUrl.isNullOrBlank()) null else AuraCoverFocus.keyOf(coverUrl, listArt), coverUrl)

/** The wash colour of a page without a cover of its own: what is playing (the top bar chip's own extraction), or none. */
@Composable
internal fun rememberTvPlayingTint(): State<Color> {
    val metadata = LocalPlayerConnection.current?.mediaMetadata?.collectAsState()?.value
    return rememberTvTint(metadata?.id, PlayingSongCover.of(metadata)?.listCoverUrl())
}

@Composable
private fun rememberTvTint(key: String?, url: String?): State<Color> {
    val context = LocalContext.current
    val lobe = AuraBloomCache.entry(key)?.colors?.topLeft
    // Keyed on the missing entry too: the shared cache drops its oldest covers, and the top bar chip reads the same entry.
    LaunchedEffect(key, url, lobe == null) {
        if (lobe == null && !key.isNullOrEmpty() && !url.isNullOrEmpty()) AuraBloomCache.ensure(context, key, url)
    }
    return animateColorAsState(
        targetValue = lobe?.let { it.copy(alpha = it.alpha * TV_COVER_WASH_STRENGTH) } ?: TvGroundClear,
        animationSpec = tween(TV_BACKDROP_FADE_MS),
        label = "tvCoverTint",
    )
}

/**
 * The cover's colour over the ground, from the top of the screen down to nothing at the bottom: one cached gradient, drawn
 * behind the content (and over a page's faded artwork, so it never shows a seam). [tint] is read in the draw phase only.
 */
internal fun Modifier.tvCoverWash(tint: State<Color>): Modifier = this.drawWithCache {
    val color = tint.value
    val bar = TvTopBarHeight.toPx()
    val wash = Brush.verticalGradient(
        *tvEasedStops(0f, 1f, color, color.copy(alpha = 0f)).toTypedArray(),
        startY = -bar,
        endY = size.height,
    )
    onDrawBehind {
        if (color.alpha > 0f) drawRect(brush = wash, topLeft = Offset(0f, -bar), size = Size(size.width, size.height + bar))
    }
}
