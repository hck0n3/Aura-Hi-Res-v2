package iad1tya.echo.music.ui.newui

import androidx.compose.animation.animateColor
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDp
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.updateTransition
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.onClick as semanticsOnClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import iad1tya.echo.music.R
import iad1tya.echo.music.ui.tv.rememberTvMenuRowFocus
import iad1tya.echo.music.ui.tv.tvMenuRowInk
import iad1tya.echo.music.ui.tv.tvMenuRowPlate
import iad1tya.echo.music.ui.utils.TvRowTrailingSlot
import iad1tya.echo.music.ui.utils.auraTvRing
import iad1tya.echo.music.ui.utils.rememberTvRowTrailingFocus
import iad1tya.echo.music.ui.utils.tvRowTarget
import iad1tya.echo.music.ui.utils.tvRowTrailingKeys
import kotlinx.coroutines.delay

/**
 * Shared row / list / control primitives for the "Interfaz nueva".
 *
 * Every measurement here comes from the reference render, scaled ×1.4 (the render draws phones at
 * 258 px for a 360 dp device). Screen agents compose these — they must NOT re-derive paddings, corner
 * radii or alphas, or the six screens will drift apart.
 *
 * ## Accessibility rule, enforced here
 * The render draws 13–20 px glyphs, i.e. 16–24 dp icons. Android's minimum touch target is 48 dp.
 * Every interactive primitive below therefore separates the DRAWN size from the TOUCHED size:
 * [AuraIconButton] draws at `size` and reserves at least 48×48 dp. Do not hand-roll a
 * `Modifier.clickable` on a bare `Icon`.
 */

// ── Layout constants ──────────────────────────────────────────────────────────────────────────────

object AuraSpacing {
    /** Horizontal screen gutter — render 15px. */
    val Gutter = 21.dp

    /** Vertical gap between rows of a list — render 9–11px. */
    val RowGap = 14.dp

    /** Gap between a row's artwork and its text — render 9px. */
    val RowInner = 13.dp

    /** Space above a section label — Apple-like breathing room before a shelf. */
    val SectionTop = 24.dp

    /** Space between a section label and its first row. */
    val SectionGap = 14.dp

    /** Horizontal gap between shelf cards (Apple/YTM). */
    val ShelfItemGap = 14.dp

    /** Minimum touch target. Non-negotiable. */
    val MinTouchTarget = 48.dp
}

object AuraShapes {
    /**
     * Artwork in a grid, shelf or row. Apple Music's way (registry row 392): the radius GROWS WITH THE COVER — see
     * [auraArtworkCornerDp] — instead of the render's fixed 11 dp, which is right for a 180 dp tile and turned a 48 dp
     * list thumbnail into a pill.
     *
     * NOT a constant any more: "Radio de esquina de la miniatura" (Ajustes ▸ Apariencia ▸ Reproductor)
     * scales both cover radii, and this getter is the single place the redesign reads that. See
     * [AuraCoverCorners] — the shapes are cut once per settings change, so this hands back an existing
     * object rather than allocating per row.
     */
    val Artwork: androidx.compose.ui.graphics.Shape get() = AuraPalette.coverCorners.artwork

    /** Player artwork — render `border-radius:14px`, i.e. 20 dp scaled by the same control. */
    val PlayerArtwork: RoundedCornerShape get() = AuraPalette.coverCorners.player

    /** Cards, the mini-player pill and the "Interfaz nueva" callout — render 11–12px. */
    val Card = RoundedCornerShape(16.dp)

    /** Modal sheets / menus that rise from the bottom — top corners only. */
    val Sheet = RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp)

    /**
     * Corner radius of [Highlight], published because [AuraRow] draws that shape itself (its fill and
     * border are ANIMATED, so they are painted in the draw phase rather than handed to
     * `Modifier.background`/`Modifier.border`). One source, so the drawn corner can never drift from
     * the clipped one.
     */
    val HighlightCorner = 14.dp

    /** The highlighted "SONANDO" row — render 10px. */
    val Highlight = RoundedCornerShape(HighlightCorner)

    /** Filter chips and switches — fully round. */
    val Pill = CircleShape
}

// ── Icons ─────────────────────────────────────────────────────────────────────────────────────────

/**
 * A non-interactive glyph from [AuraIcons]. Use for decoration and for the leading icon of a row that
 * is itself clickable.
 */
@Composable
fun AuraIconGlyph(
    icon: ImageVector,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    size: Dp = 20.dp,
    tint: Color = AuraPalette.OnGround,
) {
    Icon(
        imageVector = icon,
        contentDescription = contentDescription,
        tint = tint,
        modifier = modifier.size(size),
    )
}

/**
 * An interactive glyph. Draws at [size] but always reserves at least
 * [AuraSpacing.MinTouchTarget] for the finger.
 *
 * @param contentDescription Spanish, and mandatory — the inventory flagged a long list of
 *   icon-only controls with no description; the new UI does not repeat that.
 */
@Composable
fun AuraIconButton(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    size: Dp = 20.dp,
    tint: Color = AuraPalette.OnGround,
    enabled: Boolean = true,
    /**
     * false = the button DRAWS exactly as it would but takes no touch (no dimming, unlike [enabled]). For a
     * button that is on screen while it must not answer — the mini player's pill is a pre-composed, fading
     * strip over the top of the expanded player, and its buttons must not catch the taps meant for what is
     * visible under them (owner 2026-10-15, the Cast button).
     */
    interactive: Boolean = true,
    /**
     * true = the tap fires on LIFT inside the button no matter how the thumb rolled and no matter who else wants the
     * gesture (see [auraFirstTap]). For the transport buttons that sit inside the sheet's drag and the pill's swipe,
     * where a plain `clickable` is cancelled by the slightest finger movement («play/pausa hay que tocarlo varias
     * veces»). Off by default: it takes the gesture from scrollable ancestors, which a button in a list must not do.
     */
    firstTap: Boolean = false,
    /** With [firstTap]: the sideways-scrolling row the button sits in, which keeps its drag (see [unstealableClickInRow]). */
    rowScroll: ScrollState? = null,
) {
    Box(
        modifier = modifier
            // Row 897: the TV ring, only inside an AuraTvFocusScope on a remote device (never doubled).
            .auraTvRing(CircleShape, scaleFocused = 1.06f)
            .sizeIn(
                minWidth = AuraSpacing.MinTouchTarget,
                minHeight = AuraSpacing.MinTouchTarget,
            )
            .clip(CircleShape)
            .then(
                if (firstTap) {
                    Modifier.auraFirstTap(
                        action = onClick,
                        enabled = enabled && interactive,
                        contentDescription = contentDescription,
                        rowScroll = rowScroll,
                    )
                } else {
                    Modifier
                        .auraClickable(
                            onClick = onClick,
                            enabled = enabled && interactive,
                            role = Role.Button,
                            contentDescription = contentDescription,
                        )
                        .auraButtonName(contentDescription)
                },
            ),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null, // announced by the clickable above
            tint = if (enabled) tint else tint.copy(alpha = tint.alpha * 0.35f),
            modifier = Modifier.size(size),
        )
    }
}

/**
 * Like heart. Row 1713 (owner 2026-12-20, «cuando toco el corazón quiero que se llene de inmediato, pero cuando la canción esté
 * descargando o descargada se rellene de otro relleno»): a tap fills it at once in [fillTint] (shown before the like is stored,
 * until [liked] answers); a second fill in the ink colour ([emptyTint], opaque) rises bottom→top over it with the download's
 * progress ([downloadFill], 0..1 while a transfer is active, from [DownloadUtil.liveProgress] polled ~500 ms — not per-frame
 * screen sampling) and covers it whole once [downloaded]. Does not start a download; registry #519's like→download path is unchanged.
 */
@Composable
fun AuraLikeHeartButton(
    liked: Boolean,
    downloadFill: Float?,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    size: Dp = 20.dp,
    fillTint: Color = AuraPalette.Teal,
    emptyTint: Color = AuraPalette.OnGround.copy(alpha = 0.85f),
    enabled: Boolean = true,
    interactive: Boolean = true,
    firstTap: Boolean = false,
    downloaded: Boolean = false,
    songId: String? = null,
) {
    // The tap's answer before the like is stored (the store's flow can take a moment): dropped once [liked] says the same (so a quick
    // double tap does not flicker on the first answer), when the song changes, or after a few seconds if the store never answers
    // (e.g. a like sent to another device): the heart then shows what is really stored.
    var tapped by remember(songId) { mutableStateOf<Boolean?>(null) }
    LaunchedEffect(liked, tapped) {
        if (tapped == null) return@LaunchedEffect
        if (tapped == liked) tapped = null else { delay(LIKE_TAP_HOLD_MS); tapped = null }
    }
    val shownLiked = tapped ?: liked
    val fill = if (shownLiked) 1f else 0f
    // Fresh review: the download's fill only on a liked heart, so taking the like away empties it at once (the download stays).
    val second = if (shownLiked) auraLikeHeartSecondFill(downloadFill = downloadFill, downloaded = downloaded) else 0f
    val tappedClick = { tapped = !shownLiked; onClick() }
    val activeFillTint = if (enabled) fillTint else fillTint.copy(alpha = fillTint.alpha * 0.35f)
    val activeEmptyTint = if (enabled) emptyTint else emptyTint.copy(alpha = emptyTint.alpha * 0.35f)
    Box(
        modifier = modifier
            .auraTvRing(CircleShape, scaleFocused = 1.06f)
            .sizeIn(
                minWidth = AuraSpacing.MinTouchTarget,
                minHeight = AuraSpacing.MinTouchTarget,
            )
            .clip(CircleShape)
            .then(
                if (firstTap) {
                    Modifier.auraFirstTap(
                        action = tappedClick,
                        enabled = enabled && interactive,
                        contentDescription = contentDescription,
                    )
                } else {
                    Modifier
                        .auraClickable(
                            onClick = tappedClick,
                            enabled = enabled && interactive,
                            role = Role.Button,
                            contentDescription = contentDescription,
                        )
                        .auraButtonName(contentDescription)
                },
            ),
        contentAlignment = Alignment.Center,
    ) {
        if (fill < 1f) {
            Icon(
                imageVector = AuraIcons.Heart,
                contentDescription = null,
                tint = activeEmptyTint,
                modifier = Modifier.size(size),
            )
        }
        if (fill > 0f) {
            Icon(
                imageVector = AuraIcons.HeartFilled,
                contentDescription = null,
                tint = activeFillTint,
                modifier = Modifier
                    .size(size)
                    .drawWithContent {
                        val contentScope = this
                        val drawSize = contentScope.size
                        val top = drawSize.height * (1f - fill)
                        clipRect(
                            left = 0f,
                            top = top,
                            right = drawSize.width,
                            bottom = drawSize.height,
                        ) {
                            contentScope.drawContent()
                        }
                    },
            )
        }
        if (second > 0f) {
            // Row 1713: the download's own fill, in the ink colour, over the like's.
            Icon(
                imageVector = AuraIcons.HeartFilled,
                contentDescription = null,
                tint = activeEmptyTint.copy(alpha = if (enabled) 1f else 0.35f),
                modifier = Modifier
                    .size(size)
                    .drawWithContent {
                        val contentScope = this
                        val drawSize = contentScope.size
                        clipRect(left = 0f, top = drawSize.height * (1f - second), right = drawSize.width, bottom = drawSize.height) {
                            contentScope.drawContent()
                        }
                    },
            )
        }
    }
}

/** Row 1713: how long a tap's answer is shown when the stored like never says the same. A chosen value, not measured. */
private const val LIKE_TAP_HOLD_MS = 4_000L

/** Pure, row 1713: the download's fill 0..1 over the like's: the progress while it transfers, whole once downloaded, else none. */
internal fun auraLikeHeartSecondFill(downloadFill: Float?, downloaded: Boolean): Float = when {
    downloadFill != null -> downloadFill.coerceIn(0f, 1f)
    downloaded -> 1f
    else -> 0f
}

/**
 * Maps DownloadUtil live % (0..100) / Download.percentDownloaded into a 0..1 heart fill while
 * [transferring], else null so the heart falls back to liked/empty.
 */
internal fun auraLikeDownloadFill(
    transferring: Boolean,
    livePercent: Float?,
    downloadPercent: Float?,
): Float? {
    if (!transferring) return null
    val pct = when {
        livePercent != null && livePercent >= 0f -> livePercent
        downloadPercent != null && downloadPercent >= 0f -> downloadPercent
        else -> 0f
    }
    return (pct / 100f).coerceIn(0f, 1f)
}

/**
 * The gradient play/pause button — **the only full-colour element on a screen**. Render: a 50 px
 * circle filled with `linear-gradient(140deg, teal, blue 55%, violet)`, ink `#061018`, with a blue
 * glow underneath.
 *
 * [fill] and [ink] are parameters, not constants, because "Estilo de los botones del reproductor"
 * (PlayerButtonsStyleKey) repaints this button: DEFAULT keeps the render's gradient, PRIMARY and
 * TERTIARY take the flat theme colours the classic transport uses. The caller derives them through
 * `ui.player.rememberPlayerButtonColors` — never re-derive them here.
 */
@Composable
fun AuraPlayButton(
    isPlaying: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    diameter: Dp = 70.dp,
    contentDescription: String = stringResource(if (isPlaying) R.string.pause else R.string.play),
    fill: Brush = AuraPalette.PlayButtonGradient,
    ink: Color = AuraPalette.OnAccent,
    /** See [AuraIconButton.firstTap]. */
    firstTap: Boolean = false,
    /** The new player design passes Tidal's glyphs ([AuraIcons.TidalPlay] / [AuraIcons.TidalPause]) and their size. */
    playIcon: ImageVector = AuraIcons.Play,
    pauseIcon: ImageVector = AuraIcons.Pause,
    glyphSize: Dp = diameter * 0.48f,
) {
    Box(
        modifier = modifier
            .auraTvRing(CircleShape, scaleFocused = 1.06f)
            .size(diameter)
            .clip(CircleShape)
            .background(fill)
            .then(
                if (firstTap) {
                    Modifier.auraFirstTap(action = onClick, enabled = true, contentDescription = contentDescription)
                } else {
                    Modifier
                        .auraClickable(onClick = onClick, role = Role.Button, contentDescription = contentDescription)
                        .auraButtonName(contentDescription)
                },
            ),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = if (isPlaying) pauseIcon else playIcon,
            contentDescription = null,
            tint = ink,
            modifier = Modifier.size(glyphSize),
        )
    }
}

// ── Text ──────────────────────────────────────────────────────────────────────────────────────────

/**
 * A tracked, low-opacity, monospace section label: "SONANDO", "A CONTINUACIÓN · DE TU LISTA",
 * "BUENAS NOCHES", "DESPUÉS · RADIO INFINITA".
 *
 * Pass the string ALREADY uppercase and already in Spanish; never `.uppercase()` a localized literal
 * at runtime and never retype a label the classic UI already owns.
 */
@Composable
fun AuraSectionLabel(
    text: String,
    modifier: Modifier = Modifier,
    color: Color = AuraPalette.OnGroundFaint,
) {
    Text(
        text = text,
        // Row 1055: on the new design's Inicio on a phone, BitChord's grey strapline (HomeScreen.kt `SectionHeader` subtitle, bodyMedium).
        style = if (auraBitChordHomePhone()) AuraType.RowSubtitle else AuraType.SectionLabel,
        color = color,
        maxLines = 1,
        overflow = AuraDefaultOverflow,
        modifier = modifier,
    )
}

/** Technical data in monospace at low opacity: "FLAC", "24 BIT", "96 kHz", "−1.0 dBFS", "◆ HI-RES". */
@Composable
fun AuraTechnicalText(
    text: String,
    modifier: Modifier = Modifier,
    color: Color = AuraPalette.OnGroundFaint,
    style: TextStyle = AuraType.Technical,
) {
    Text(
        text = text,
        style = style,
        color = color,
        maxLines = 1,
        overflow = AuraDefaultOverflow,
        modifier = modifier,
    )
}

// ── Rows ──────────────────────────────────────────────────────────────────────────────────────────

/**
 * The universal list row of the new UI: `[leading] [artwork] title / subtitle [trailing]`.
 *
 * Used by Inicio, Biblioteca, Cola and the wide player's queue list. Every slot is optional:
 *  · [leading] — the drag handle in the queue.
 *  · [artwork] — the cover; pass [AuraArtwork] or your own composable (the player/album covers must
 *    be able to host VIDEO, so this is a slot, not a URL).
 *  · [trailing] — quality badge ("24/96"), download tick, playing bars, an [AuraIconButton]…
 *
 * @param onLongClick wired because the inventory records long-press behaviours (copy title/artist,
 *   open the item menu) that no mockup shows. Leave it null only if the classic row truly has none.
 * @param highlighted the current / "SONANDO" song. Apple Music / YTM: the title turns accent
 *   ([AuraPalette.Teal]) and the cover shows [AuraPlayingBars]. No card, no border, no extra
 *   padding — a growing plate was what made the row look bolted onto the premium lists.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun AuraRow(
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    highlighted: Boolean = false,
    dimmed: Boolean = false,
    onClick: (() -> Unit)? = null,
    onLongClick: (() -> Unit)? = null,
    contentDescription: String? = null,
    leading: (@Composable () -> Unit)? = null,
    artwork: (@Composable () -> Unit)? = null,
    trailing: (@Composable () -> Unit)? = null,
    /** Lines the title may use before it is cut with an ellipsis. Lists pass [Int.MAX_VALUE] to show the whole name. */
    titleMaxLines: Int = 1,
    /** Small mark drawn right after the title (the queue's smart-mix chip). Null = none. */
    titleBadge: (@Composable () -> Unit)? = null,
    /** Explicit song: the Apple-style «E» at the START of the title line ([AuraBadgedTitle], registry 978). */
    explicit: Boolean = false,
    /** Row 1681: one small line under the subtitle (the queue's «¿Por qué suena esta?»). Null = none, the row as before. */
    note: String? = null,
    /**
     * Replaces the stacked title / subtitle block with the caller's own columns (the wide track lists:
     * title | artist | genre | duration). They are direct children of this row, so they can use
     * `Modifier.weight`; the row keeps its clicks, leading, artwork and trailing slots. Receives the two
     * animated text colours so the active / played tint still applies.
     */
    columns: (@Composable RowScope.(titleColor: Color, subtitleColor: Color) -> Unit)? = null,
) {
    val titleColor by animateColorAsState(
        targetValue = when {
            highlighted -> AuraPalette.Teal
            dimmed -> AuraPalette.OnGround.copy(alpha = 0.6f)
            else -> AuraPalette.OnGround
        },
        animationSpec = AuraMotion.tint,
        label = "auraRowTitle",
    )
    val subtitleColor by animateColorAsState(
        targetValue = AuraPalette.OnGroundMuted.copy(
            alpha = AuraPalette.OnGroundMuted.alpha * (if (dimmed && !highlighted) 0.6f else 1f),
        ),
        animationSpec = AuraMotion.tint,
        label = "auraRowSubtitle",
    )

    val rowClickable = onClick != null || onLongClick != null
    // Row 897 (TV remote): the ⋯ in [trailing] sits inside the row's focus target, out of reach of a D-pad search —
    // this hands the focus over by key. Null (nothing added) outside an AuraTvFocusScope or off a remote device.
    val tvTrailing = if (rowClickable && trailing != null) rememberTvRowTrailingFocus() else null
    val layoutDirection = androidx.compose.ui.platform.LocalLayoutDirection.current
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(AuraSpacing.RowInner),
        modifier = modifier
            // On the caller's chain (not a fresh Modifier), so a ring the caller already passed is seen and not doubled.
            .let { if (rowClickable) it.auraTvRing(AuraShapes.Highlight) else it }
            .fillMaxWidth()
            .tvRowTrailingKeys(tvTrailing, layoutDirection)
            .tvRowTarget(tvTrailing)
            .then(
                if (rowClickable) {
                    Modifier.combinedClickable(
                        onClick = { onClick?.invoke() },
                        onLongClick = onLongClick,
                        role = Role.Button,
                    )
                } else Modifier
            )
            .sizeIn(minHeight = AuraSpacing.MinTouchTarget)
            .padding(vertical = 4.dp),
    ) {
        leading?.invoke()
        artwork?.invoke()
        if (columns != null) {
            columns(titleColor, subtitleColor)
        } else {
            Column(Modifier.weight(1f)) {
                val explicitBadge: (@Composable () -> Unit)? = if (explicit) ({ AuraExplicitBadge() }) else null
                if (titleBadge == null) {
                    AuraBadgedTitle(
                        text = title,
                        badge = explicitBadge,
                        style = AuraType.RowTitle,
                        color = titleColor,
                        maxLines = titleMaxLines,
                    )
                } else {
                    // The badge sits outside the text so a long title is ellipsised BEFORE it, never over it.
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        AuraBadgedTitle(
                            text = title,
                            badge = explicitBadge,
                            style = AuraType.RowTitle,
                            color = titleColor,
                            maxLines = titleMaxLines,
                            modifier = Modifier.weight(1f, fill = false),
                        )
                        Spacer(Modifier.width(6.dp))
                        titleBadge()
                    }
                }
                if (subtitle != null) {
                    Text(
                        text = subtitle,
                        style = AuraType.RowSubtitle,
                        color = subtitleColor,
                        maxLines = 1,
                        overflow = AuraDefaultOverflow,
                    )
                }
                if (note != null) {
                    Text(
                        text = note,
                        style = AuraType.RowSubtitle.copy(fontSize = 12.sp, lineHeight = 15.sp),
                        color = subtitleColor,
                        maxLines = 1,
                        overflow = AuraDefaultOverflow,
                    )
                }
            }
        }
        if (trailing != null) TvRowTrailingSlot(tvTrailing, AuraSpacing.RowInner, trailing)
    }
}

/**
 * A row of the merged player menu / the Ajustes index: `icon  label  [trailing]`.
 * Render `.mrow`: 17 px icon at opacity .75, 11.5 px label, 8×15 px padding.
 */
@Composable
fun AuraMenuRow(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    iconTint: Color = AuraPalette.OnGround.copy(alpha = 0.75f),
    enabled: Boolean = true,
    labelStyle: androidx.compose.ui.text.TextStyle = AuraType.MenuLabel.copy(fontSize = 13.sp),
    trailing: (@Composable () -> Unit)? = null,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(15.dp),
        modifier = modifier
            .auraTvRing(AuraShapes.Highlight)
            .fillMaxWidth()
            .sizeIn(minHeight = AuraSpacing.MinTouchTarget)
            .auraClickable(onClick = onClick, enabled = enabled, role = Role.Button, contentDescription = label)
            .padding(horizontal = AuraSpacing.Gutter, vertical = 11.dp),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = if (enabled) iconTint else iconTint.copy(alpha = iconTint.alpha * 0.4f),
            modifier = Modifier.size(24.dp),
        )
        Text(
            text = label,
            style = labelStyle,
            color = AuraPalette.OnGround.copy(alpha = if (enabled) 1f else 0.4f),
            maxLines = 1,
            overflow = AuraDefaultOverflow,
            modifier = Modifier.weight(1f),
        )
        trailing?.invoke()
    }
}

// ── Controls ──────────────────────────────────────────────────────────────────────────────────────

/**
 * The render's switch: a 26×15 px pill, teal when on, `rgba(255,255,255,.18)` when off, with an
 * 11 px knob in [AuraPalette.OnAccent] (on) or `#8fa0b8` (off). Scaled ×1.4.
 *
 * The knob SLIDES and both colours cross-fade — it used to teleport, because the knob's position was a
 * `contentAlignment` and the track a bare `if`. This is the most-used control in the new Ajustes, so it
 * is the one place where a hard cut is felt every session. Position on [AuraMotion.standard], colours
 * on [AuraMotion.color], all three read inside `offset {}` / `drawBehind {}`: the switch animates
 * without recomposing.
 */
@Composable
fun AuraSwitch(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    contentDescription: String? = null,
) {
    val trackWidth = 36.dp
    val trackHeight = 21.dp
    val knob = 15.dp
    val inset = 3.dp

    val transition = updateTransition(targetState = checked, label = "auraSwitch")
    val knobX by transition.animateDp(
        transitionSpec = { AuraMotion.standard() },
        label = "auraSwitchKnobX",
    ) { on -> if (on) trackWidth - inset - knob else inset }
    val trackColor by transition.animateColor(
        transitionSpec = { AuraMotion.color() },
        label = "auraSwitchTrack",
    ) { on -> if (on) AuraPalette.Teal else Color.White.copy(alpha = 0.18f) }
    val knobColor by transition.animateColor(
        transitionSpec = { AuraMotion.color() },
        label = "auraSwitchKnobColor",
    ) { on -> if (on) AuraPalette.OnAccent else Color(0xFF8FA0B8) }

    Box(
        modifier = modifier
            .auraTvRing(AuraShapes.Pill, scaleFocused = 1.06f)
            .sizeIn(minWidth = AuraSpacing.MinTouchTarget, minHeight = AuraSpacing.MinTouchTarget)
            .auraClickable(
                onClick = { onCheckedChange(!checked) },
                enabled = enabled,
                role = Role.Switch,
                contentDescription = contentDescription,
            ),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .width(trackWidth)
                .height(trackHeight)
                .clip(AuraShapes.Pill)
                // Clipped to the pill by the modifier above, so a plain rect is the whole track.
                .drawBehind { drawRect(trackColor) },
            // CenterStart for the vertical centring only; the horizontal position is [knobX].
            contentAlignment = Alignment.CenterStart,
        ) {
            Spacer(
                Modifier
                    .offset { IntOffset(knobX.roundToPx(), 0) }
                    .size(knob)
                    .clip(CircleShape)
                    .drawBehind { drawRect(knobColor) }
            )
        }
    }
}

/**
 * A library filter chip: teal + dark ink when selected, `rgba(255,255,255,.08)` otherwise.
 *
 * Both ends cross-fade on [AuraMotion.color] instead of snapping. This primitive is also the Cola tab
 * and the Biblioteca filter, so the three of them move together. The fill is read in `drawBehind`; the
 * label colour is a `Text` parameter, so a chip does recompose while its ~200 ms colour transition runs
 * — one `Box` and one `Text`, and only on the chip that was tapped.
 */
@Composable
fun AuraChip(
    text: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    /**
     * Row 567 (owner 2026-10-31, Biblioteca: «los botones se ven feos»): the unselected chip in the glass-slab material of the ⋯ menu
     * (`SurfaceFill` + hairline `SurfaceLine`) instead of the plain 8 % white pill. Off everywhere else; only Biblioteca turns it on.
     */
    glass: Boolean = false,
    /** See [AuraIconButton.firstTap]. */
    firstTap: Boolean = false,
    /** See [AuraIconButton.rowScroll]. */
    rowScroll: ScrollState? = null,
    /** False: no taps, announced as disabled, dimmed to 40 % like a disabled [AuraMenuRow]. */
    enabled: Boolean = true,
) {
    // Row 1024 + owner 2026-12-11: unselected chips wear BitChord crystal on every new-design screen; owner 2026-12-12
    // («en búsqueda hay mucho cristal», «Todo el contenido»): in Buscar they are solid instead.
    val searchSolid = LocalAuraSearchSolid.current
    val crystal = auraBitChordGlass() && !searchSolid
    val transition = updateTransition(targetState = selected, label = "auraChip")
    val fillColor by transition.animateColor(
        transitionSpec = { AuraMotion.color() },
        label = "auraChipFill",
    ) { on -> if (on) AuraPalette.Teal else if (crystal) Color.Transparent else if (searchSolid) AuraSearchSolidFill else if (glass) AuraPalette.SurfaceFill else Color.White.copy(alpha = 0.08f) }
    val inkColor by transition.animateColor(
        transitionSpec = { AuraMotion.color() },
        label = "auraChipInk",
    ) { on -> if (on) AuraPalette.OnAccent else AuraPalette.OnGround }
    // Row 1024: the glass fades with the same spring as the fill, read in the draw phase (no pop, no recomposition per frame).
    val glassAlpha by transition.animateFloat(
        transitionSpec = { AuraMotion.color() },
        label = "auraChipGlass",
    ) { on -> if (on) 0f else 1f }
    // T10: in a TV menu's dialog (the sleep timer's presets) the chip lights up as the TV menu's rows do: the white plate, no ring.
    val tvMenuFocus = rememberTvMenuRowFocus()

    Box(
        modifier = modifier
            .sizeIn(minHeight = AuraSpacing.MinTouchTarget)
            .padding(vertical = 6.dp)
            // After the touch padding: the ring hugs the drawn pill, not the 48 dp touch box.
            .let { if (tvMenuFocus != null) it else it.auraTvRing(AuraShapes.Pill, scaleFocused = 1.06f) }
            .then(if (enabled) Modifier else Modifier.alpha(0.4f))
            .clip(AuraShapes.Pill)
            .drawBehind { drawRect(fillColor) }
            .let { if (tvMenuFocus != null) it.tvMenuRowPlate(tvMenuFocus, AuraShapes.Pill) else it }
            .then(
                if (crystal) {
                    Modifier.auraTopControlGlass(AuraShapes.Pill, alpha = { glassAlpha })
                } else if (glass && !selected && !searchSolid) {
                    Modifier.border(1.dp, AuraPalette.SurfaceLine, AuraShapes.Pill)
                } else {
                    Modifier
                },
            )
            .then(
                if (firstTap) {
                    Modifier.auraFirstTap(action = onClick, enabled = enabled, contentDescription = text, rowScroll = rowScroll)
                } else {
                    Modifier.auraClickable(onClick = onClick, enabled = enabled, role = Role.Tab, contentDescription = text)
                },
            )
            // Fresh review 2026-12-02: a Tab role without a selected state never told TalkBack which chip is on.
            .semantics { this.selected = selected }
            .padding(horizontal = 16.dp, vertical = 7.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            // Row 1055: on the new design's Inicio on a phone, BitChord's chip label (PillSegmentedControl / StatChip: labelMedium).
            style = if (auraBitChordHomePhone()) MaterialTheme.typography.labelMedium else AuraType.Chip,
            color = tvMenuRowInk(tvMenuFocus, inkColor),
            maxLines = 1,
            overflow = AuraDefaultOverflow,
        )
    }
}

// NOTE — there is deliberately NO progress-bar primitive here.
// The render draws a 3 px gradient track, but the timeline is a CONTROL, and its shape belongs to
// "Estilo de la barra de progreso" (DEFAULT / ONDULADO / SQUIGGLY / FINO). Every player shape must
// therefore call the shared `ui.component.PlayerProgressSlider`, which is the single read site of
// SliderStyleKey/SquigglySliderKey. A private Aura track here was how that setting became a control
// that changed nothing while the new UI was on; the new player passes AuraPalette colours to the
// shared slider instead. Do not re-add one.

/** A hairline separator. Default is the faint chrome line; Apple track lists pass [AuraPalette.ArtworkEdge]. */
@Composable
fun AuraDivider(
    modifier: Modifier = Modifier,
    color: Color = AuraPalette.Divider,
) {
    Spacer(
        modifier
            .fillMaxWidth()
            .height(1.dp)
            .background(color)
    )
}

/**
 * Artwork placeholder / container. Pass [content] to host real cover art — or a **video surface**:
 * canvas is content, not decoration, so the player's artwork area must be able to hold a video.
 *
 * @param size the WIDTH of the frame. [ratio] (width ÷ height) gives the height, exactly as the classic
 *   renderers do — `Items.ItemThumbnail`/`LocalThumbnail` take a `thumbnailRatio` and apply
 *   `Modifier.aspectRatio`, and `YouTubeGridItem` defaults a SONG card to 16:9. This used to be a hard
 *   `Modifier.size(size)`, so a 16:9 cover handed to it lost ~44 % of its frame to the square. Every
 *   current caller is 1:1 (the classic counterparts are), and 1f reproduces `size(size)` exactly.
 */
@Composable
fun AuraArtwork(
    modifier: Modifier = Modifier,
    size: Dp = 48.dp,
    shape: androidx.compose.ui.graphics.Shape = AuraShapes.Artwork,
    placeholderSeed: String? = null,
    ratio: Float = 1f,
    content: (@Composable () -> Unit)? = null,
) {
    // Read straight, not `remember`ed on the seed: the variants are pre-built inside [AuraAccent], so
    // this is a hash + an index and no allocation — and a `remember` keyed only on the seed would have
    // pinned the placeholder to whatever accent was in force when the row first composed.
    val brush: Brush = AuraPalette.coverPlaceholder(placeholderSeed)
    Box(
        modifier = modifier
            .width(size)
            .aspectRatio(ratio)
            .clip(shape)
            .background(brush)
            .auraArtworkEdge(shape),
    ) {
        content?.invoke()
    }
}

/**
 * Apple Music's cover edge: a hairline that runs along the rounded outline and is painted ON TOP of the image.
 *
 * Owner 2026-10-15 (Apple Music screenshot): *«las orillas de las portadas de los álbumes, EPs, vídeos y
 * singles idénticas a las de Apple Music»*. The app already had `.border(0.5.dp, ArtworkEdge, shape)` on the
 * cover frames, and it never showed: `Modifier.border` draws in the frame's OWN layer, i.e. BEFORE the image
 * child, so every opaque cover painted over it (registry row 385). This one draws after `drawContent()`.
 *
 * The frame is clipped to [shape] first, so half of a double-width stroke falls outside the clip: what is
 * visible is exactly one hairline, hugging the inside of the corner — Apple's inner stroke, not a ring that
 * grows the cover. Static draw (no animation, no state read per frame): free for heat/battery.
 */
fun Modifier.auraArtworkEdge(
    shape: androidx.compose.ui.graphics.Shape,
    color: Color = AuraPalette.ArtworkRing,
): Modifier = this
    .clip(shape)
    .drawWithContent {
        drawContent()
        // ~1.7 px at 2.6x, never thinner than 1.5 px: Apple Music's measured line (see [AuraPalette.ArtworkRing]).
        val hairline = 0.75.dp.toPx().coerceAtLeast(1.7f)
        // A big cover with the same bright outline as a thumbnail reads as a white box around it (owner 2026-10-18,
        // the album page): the line softens with the cover's size. Thumbnails keep the full line.
        val strength = auraArtworkEdgeStrength(size.minDimension / density)
        drawOutline(
            outline = shape.createOutline(size, layoutDirection, this),
            color = color.copy(alpha = color.alpha * strength),
            style = Stroke(width = hairline * 2f),
        )
    }

/** Covers up to this size (dp) keep the full frame line. */
internal const val ARTWORK_EDGE_FULL_UP_TO_DP = 120f

/** From this size (dp) up the frame line stays at [ARTWORK_EDGE_MIN_STRENGTH]. */
internal const val ARTWORK_EDGE_SOFTEST_FROM_DP = 240f

internal const val ARTWORK_EDGE_MIN_STRENGTH = 0.35f

/** 1 for a thumbnail, falling linearly to [ARTWORK_EDGE_MIN_STRENGTH] for a big cover. Pure: a test pins it. */
internal fun auraArtworkEdgeStrength(sizeDp: Float): Float {
    if (sizeDp <= ARTWORK_EDGE_FULL_UP_TO_DP) return 1f
    if (sizeDp >= ARTWORK_EDGE_SOFTEST_FROM_DP) return ARTWORK_EDGE_MIN_STRENGTH
    val t = (sizeDp - ARTWORK_EDGE_FULL_UP_TO_DP) / (ARTWORK_EDGE_SOFTEST_FROM_DP - ARTWORK_EDGE_FULL_UP_TO_DP)
    return 1f - t * (1f - ARTWORK_EDGE_MIN_STRENGTH)
}

// ── Internals ─────────────────────────────────────────────────────────────────────────────────────

/**
 * The one clickable used by every primitive above: the app's default indication, an explicit [Role]
 * and an explicit Spanish [contentDescription] for TalkBack (the inventory flagged a long list of
 * icon-only controls that announce nothing today).
 */
private fun Modifier.auraClickable(
    onClick: () -> Unit,
    enabled: Boolean = true,
    role: Role? = null,
    contentDescription: String? = null,
): Modifier = this.clickable(
    enabled = enabled,
    onClickLabel = contentDescription,
    role = role,
    onClick = onClick,
)

/**
 * 🔴 EL TOQUE DE LOS BOTONES DE TRANSPORTE (dueño, 2026-10-20, beta4: «le doy play y va bien, pero para pausar toco
 * y toco y no hace nada hasta varias veces»).
 *
 * Play/pausa, anterior y siguiente viven DENTRO de dos detectores de arrastre (la hoja del reproductor y el deslizar
 * de la píldora), y el parche de las filas 372/396 les puso `shieldTapsFromAncestorDrags` encima. Ese escudo consume
 * cada evento en la pasada Main DESPUÉS de que el `clickable` del botón lo viera, y `clickable` (a través de
 * `waitForUpOrCancellation`) mira la pasada Final de cada evento intermedio: si alguien lo consumió, cancela. Un pulgar
 * real genera algún MOVE entre el DOWN y el UP aunque no se mueva (presión/área), así que el toque se cancelaba
 * a ratos — el síntoma de «varias veces». Es la misma causa que ya obligó a pasar el botón de Cast a [unstealableClick].
 *
 * Aquí el botón se queda el gesto en la pasada Initial y dispara al levantar el dedo dentro de él. Hay UN solo camino de
 * disparo (el gesto); el `clickable` no se monta, porque aquí un doble disparo de un conmutador play/pausa se
 * cancelaría a sí mismo. TalkBack invoca la acción semántica, que llama a lo mismo.
 */
private fun Modifier.auraFirstTap(
    action: () -> Unit,
    enabled: Boolean,
    contentDescription: String,
    rowScroll: ScrollState? = null,
): Modifier = this
    .semantics {
        role = Role.Button
        this.contentDescription = contentDescription
        if (enabled) {
            semanticsOnClick(label = contentDescription) {
                action()
                true
            }
        } else {
            disabled()
        }
    }
    .then(
        if (enabled) {
            // The clickable used to give TV / car / keyboard users focus and the Enter / D-pad-centre press; the
            // gesture alone does not, so both are restored here (still ONE path: the key press calls `action`).
            Modifier
                .onKeyEvent { event ->
                    val select = event.key == Key.Enter || event.key == Key.NumPadEnter || event.key == Key.DirectionCenter
                    if (select && event.type == KeyEventType.KeyUp) {
                        action()
                        true
                    } else {
                        false
                    }
                }
                .focusable()
                .then(if (rowScroll != null) Modifier.unstealableClickInRow(rowScroll, action) else Modifier.unstealableClick(action))
        } else {
            Modifier
        },
    )
