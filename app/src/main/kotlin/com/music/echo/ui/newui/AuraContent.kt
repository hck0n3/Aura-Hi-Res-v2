package iad1tya.echo.music.ui.newui

import android.os.SystemClock
import androidx.compose.animation.core.animate
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableFloatState
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.layoutId
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.exoplayer.offline.Download
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import coil3.request.crossfade
import iad1tya.echo.music.LocalDownloadUtil
import iad1tya.echo.music.LocalPlayerConnection
import iad1tya.echo.music.R
import iad1tya.echo.music.constants.CropAlbumArtKey
import iad1tya.echo.music.constants.SwipeToSongKey
import iad1tya.echo.music.db.entities.FormatEntity
import iad1tya.echo.music.ui.component.PlayingIndicator
import iad1tya.echo.music.ui.utils.resize
import iad1tya.echo.music.ui.utils.auraTvRing
import iad1tya.echo.music.ui.utils.tvFocusRestorer
import iad1tya.echo.music.utils.NetworkState
import iad1tya.echo.music.utils.PhotoRetryGate
import iad1tya.echo.music.utils.makeTimeString
import iad1tya.echo.music.utils.rememberPreference
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import iad1tya.echo.music.utils.ActionId
import iad1tya.echo.music.utils.ActionLog

/**
 * # Content primitives shared by Inicio and Biblioteca
 *
 * [AuraPrimitives] owns the generic shapes (rows, chips, switches, icons). This file owns the pieces
 * that carry MUSIC data: cover cards, song rows, the per-track quality badge, the download tick and
 * the swipe actions.
 *
 * Everything here is presentation. Every action is a lambda supplied by the screen, and every screen
 * hands over the SAME lambda the classic screen uses (`playerConnection.playQueue(...)`,
 * `navController.navigate(...)`, `menuState.show { SongMenu(...) }`). No queue is built here, no
 * database is written here, no preference is written here.
 */

// ── Headers ───────────────────────────────────────────────────────────────────────────────────────

/**
 * The screen header of the render: the big title with a tracked mono label UNDER it, plus an optional trailing
 * action ("Biblioteca" has a search glyph at its right).
 *
 * ```
 * Aura Hi-Res
 * BUENAS NOCHES
 * ```
 *
 * Owner 2026-10-15: «no quiero que el nombre quede abajo… y el buenas tardes/días/noches que quede abajo del nombre» —
 * the name leads, the greeting follows it.
 *
 * [collapseTrailing] (Inicio, Buscar, Novedades): the action buttons are the five 48 dp circles that crowded the title
 * («y que los otros botones que estorbaban a la par del título estén ocultos y que con un botón puedan mostrarse»). With
 * it set, the row holds only the title and ONE toggle; the buttons live behind it, in their own line.
 */
@Composable
fun AuraScreenHeader(
    title: String,
    modifier: Modifier = Modifier,
    label: String? = null,
    trailing: (@Composable () -> Unit)? = null,
    /** Row 349: a styled title (Inicio's «Aura Hi-Res» wordmark). [title] stays the plain-text fallback. */
    styledTitle: androidx.compose.ui.text.AnnotatedString? = null,
    /** Hide [trailing] behind a single show/hide button. */
    collapseTrailing: Boolean = false,
    /** Row 567: draw the revealed action buttons inside ONE glass capsule (Biblioteca only; every other screen keeps them loose). */
    glassActions: Boolean = false,
) {
    val titleBlock: @Composable () -> Unit = {
        Column {
            Text(
                text = styledTitle ?: androidx.compose.ui.text.AnnotatedString(title),
                style = AuraType.ScreenTitle,
                color = AuraPalette.OnGround,
                maxLines = 1,
                overflow = AuraDefaultOverflow,
                // Row 1024: Inter's 34 sp title shrinks to fit instead of cutting a title today's face fitted.
                autoSize = if (auraInterInForce()) AuraScreenTitleAutoSize else null,
            )
            if (label != null) {
                Spacer(Modifier.height(2.dp))
                AuraSectionLabel(label)
            }
        }
    }
    val headerModifier = modifier
        .fillMaxWidth()
        .padding(start = AuraSpacing.Gutter, end = AuraSpacing.Gutter, top = 8.dp)
    if (collapseTrailing && trailing != null) {
        AuraCollapsibleHeader(headerModifier, titleBlock, trailing, glassActions)
    } else {
        AuraHeaderLayout(modifier = headerModifier, title = titleBlock, trailing = trailing)
    }
}

/** Whether the header's action buttons are showing. Shared by every screen's header, so the choice follows the user. */
internal object AuraHeaderActions {
    var expanded by mutableStateOf(false)
}

/**
 * Title and a single toggle on one row — always fits, whatever the phone — with the action buttons revealed on their own
 * line under it. Collapsed by default: the title is never squeezed by the buttons.
 */
@Composable
private fun AuraCollapsibleHeader(
    modifier: Modifier,
    title: @Composable () -> Unit,
    actions: @Composable () -> Unit,
    glassActions: Boolean = false,
) {
    val expanded = AuraHeaderActions.expanded
    val lean = iad1tya.echo.music.utils.rememberLeanMode()
    val turn by androidx.compose.animation.core.animateFloatAsState(
        targetValue = if (expanded) 180f else 0f,
        animationSpec = if (lean) androidx.compose.animation.core.snap() else androidx.compose.animation.core.tween(180),
        label = "aura_header_actions_chevron",
    )
    Column(modifier) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.weight(1f)) { title() }
            // The account avatar never hides: it sits beside the toggle, the other buttons live behind it.
            androidx.compose.runtime.CompositionLocalProvider(
                LocalAuraTopActionsPart provides AuraTopActionsPart.AccountOnly,
            ) { actions() }
            AuraIconButton(
                icon = AuraIcons.ChevronDown,
                contentDescription = stringResource(
                    if (expanded) R.string.header_actions_hide else R.string.header_actions_show,
                ),
                onClick = { ActionLog.tap(ActionId.HDR_HEADER_TOGGLE); AuraHeaderActions.expanded = !AuraHeaderActions.expanded },
                modifier = Modifier.graphicsLayer { rotationZ = turn },
            )
        }
        androidx.compose.animation.AnimatedVisibility(
            visible = expanded,
            enter = if (lean) {
                androidx.compose.animation.EnterTransition.None
            } else {
                androidx.compose.animation.fadeIn() + androidx.compose.animation.expandVertically()
            },
            exit = if (lean) {
                androidx.compose.animation.ExitTransition.None
            } else {
                androidx.compose.animation.fadeOut() + androidx.compose.animation.shrinkVertically()
            },
        ) {
            androidx.compose.runtime.CompositionLocalProvider(
                LocalAuraTopActionsPart provides AuraTopActionsPart.WithoutAccount,
            ) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    if (glassActions) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .clip(AuraShapes.Pill)
                                .background(AuraPalette.SurfaceFill)
                                .border(1.dp, AuraPalette.SurfaceLine, AuraShapes.Pill)
                                .padding(horizontal = 4.dp),
                        ) { actions() }
                    } else {
                        actions()
                    }
                }
            }
        }
    }
}

/** Breathing room between a title and the action buttons that share its row. */
private val AuraHeaderGap = 8.dp

/**
 * Does the title fit on the SAME row as the action buttons, at full size? Pure, for test.
 *
 * Owner 2026-10-15: «en la interfaz cuando no está plegable no se ve completo el nombre de Aura Hi-Res, también en
 * Novedades no se ve completo lo que dice Novedades de la parte de arriba». The header carries five 48 dp buttons
 * (reconocer, escuchar juntos, historial, sin conexión, cuenta) ≈ 250 dp: on a phone that leaves ~120 dp for a 29 sp
 * title that needs ~170 dp, so it ended in «…». Nothing is removed and nothing is shrunk: when it does not fit, the
 * buttons take their own line.
 */
internal fun auraHeaderFitsOneRow(titleWidth: Int, actionsWidth: Int, availableWidth: Int, gap: Int): Boolean =
    titleWidth + actionsWidth + gap <= availableWidth

/**
 * Title + action buttons. One row when the title fits beside the buttons (a fold, a tablet, a short title — exactly
 * what it was); otherwise the buttons sit right-aligned on a line of their own ABOVE the title — the large-title
 * pattern — and the title gets the whole width, complete.
 */
@Composable
private fun AuraHeaderLayout(
    modifier: Modifier,
    title: @Composable () -> Unit,
    trailing: (@Composable () -> Unit)?,
) {
    if (trailing == null) {
        Box(modifier) { title() }
        return
    }
    androidx.compose.ui.layout.Layout(
        content = {
            Box(Modifier.layoutId("title")) { title() }
            Box(Modifier.layoutId("actions")) { trailing() }
        },
        modifier = modifier,
    ) { measurables, constraints ->
        val titleM = measurables.first { it.layoutId == "title" }
        val actionsM = measurables.first { it.layoutId == "actions" }
        val loose = constraints.copy(minWidth = 0, minHeight = 0)
        val maxW = constraints.maxWidth
        val actions = actionsM.measure(loose)
        val gap = AuraHeaderGap.roundToPx()
        // A single line: its intrinsic width does not depend on the height. A scrolling list hands us an UNBOUNDED height,
        // which an intrinsic query is better off without.
        val wanted = titleM.maxIntrinsicWidth(if (constraints.hasBoundedHeight) constraints.maxHeight else 0)
        if (auraHeaderFitsOneRow(wanted, actions.width, maxW, gap)) {
            val t = titleM.measure(loose.copy(maxWidth = (maxW - actions.width - gap).coerceAtLeast(0)))
            val h = maxOf(t.height, actions.height)
            layout(maxW, h) {
                t.placeRelative(0, (h - t.height) / 2)
                actions.placeRelative(maxW - actions.width, (h - actions.height) / 2)
            }
        } else {
            val t = titleM.measure(loose.copy(maxWidth = maxW))
            layout(maxW, actions.height + t.height) {
                actions.placeRelative(maxW - actions.width, 0)
                t.placeRelative(0, actions.height)
            }
        }
    }
}

/**
 * A content-section header: the render's tracked mono rule ("RECOMENDADO PARA TI · IA") plus the two
 * affordances the classic `NavigationTitle` carries and the render does not draw — "Reproducir todo"
 * and "open this section".
 *
 * [title] is passed through verbatim from the SAME `stringResource` the classic Home uses and is only
 * re-cased for the tracked-label look ([Locale.ROOT], so Spanish accents are preserved and no
 * locale-sensitive mapping — Turkish dotless i — can corrupt it). The words themselves are never
 * retyped here.
 */
@Composable
fun AuraSectionHeader(
    title: String,
    modifier: Modifier = Modifier,
    label: String? = null,
    accent: Color = AuraPalette.OnGround,
    onClick: (() -> Unit)? = null,
    onPlayAll: (() -> Unit)? = null,
    leading: (@Composable () -> Unit)? = null,
    /** Row 1031 (review): the new design's text action when [onClick] is not «Ver todo» (e.g. «Ver menos» on an open shelf). */
    actionLabel: String? = null,
    /**
     * Row 1056: a heading of an artist's page. With Inter it keeps BitChord's page heading there (DetailScreen.kt
     * `SectionHeading`, headlineMedium = [AuraType.ContentSection]); every other screen takes its shelf heading's titleMedium.
     */
    detailPage: Boolean = false,
    /** Row 1069: Apple Music's «Álbumes ›» (the artist page on a phone, new design): the chevron right after the title, in its colour. */
    chevronAfterTitle: Boolean = false,
) {
    // Row 1031: the new design's Inicio draws BitChord's shelf heading (AuraBitChordHome.kt); everywhere else, this one.
    if (LocalAuraBitChordHome.current) {
        AuraBitChordShelfHeader(
            title = title, modifier = modifier, label = label, onClick = onClick, onPlayAll = onPlayAll, leading = leading,
            actionLabel = actionLabel,
        )
        return
    }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        // The clickable region now covers the WHOLE row (title + chevron), matching the classic
        // `NavigationTitle`'s `.clickable` on its own outer Row. It used to sit only on the title
        // Column below, leaving the chevron a purely decorative sibling with no click handler of its
        // own — "ver todos" worked when tapping the text but silently did nothing on the arrow next
        // to it. `onPlayAll`'s own AuraIconButton still consumes its own taps first (innermost
        // clickable wins in Compose), so it is unaffected by this.
        modifier = modifier
            .fillMaxWidth()
            .then(
                if (onClick != null) {
                    Modifier
                        .sizeIn(minHeight = AuraSpacing.MinTouchTarget)
                        .clip(AuraShapes.Highlight)
                        .auraClickableInternal(onClick = onClick, contentDescription = title)
                } else {
                    Modifier
                },
            )
            .padding(start = AuraSpacing.Gutter, end = 6.dp, top = AuraSpacing.SectionTop),
    ) {
        leading?.invoke()
        Column(
            modifier = Modifier.weight(1f, fill = !chevronAfterTitle),
            verticalArrangement = Arrangement.Center,
        ) {
            // Apple Music / YTM: large readable section title (not mono uppercase tracking).
            Text(
                text = title,
                // Row 1056 (owner 2026-12-09, «igual en todo el Inicio … y en todo lado a la hora de explorar»): with Inter, the
                // size Inicio's headings have (BitChord's SectionHeader, titleMedium); today's face keeps its own.
                style = if (auraInterInForce() && !detailPage) AuraType.RowTitle else AuraType.ContentSection,
                color = accent,
                maxLines = 2,
                overflow = AuraDefaultOverflow,
            )
            if (label != null) {
                Text(
                    text = label,
                    style = AuraType.RowSubtitle,
                    color = AuraPalette.OnGroundGhost,
                    maxLines = 1,
                    overflow = AuraDefaultOverflow,
                )
            }
        }
        if (onClick != null) {
            AuraIconGlyph(
                icon = AuraIcons.ChevronRight,
                contentDescription = null,
                // Row 1069: Apple's chevron is as tall as the capitals (12 dp: half of a 24 dp glyph) and 6 dp after the word.
                size = if (chevronAfterTitle) 24.dp else 18.dp,
                tint = if (chevronAfterTitle) accent else AuraPalette.OnGroundMuted,
                modifier = if (chevronAfterTitle) Modifier.offset(x = (-13).dp) else Modifier,
            )
        }
        if (onPlayAll != null) {
            AuraIconButton(
                icon = AuraIcons.Play,
                contentDescription = stringResource(R.string.play_all),
                onClick = onPlayAll,
                size = 17.dp,
                tint = AuraPalette.Teal,
            )
        }
    }
}

// ── Artwork ───────────────────────────────────────────────────────────────────────────────────────

/**
 * Real cover art on top of the deterministic gradient placeholder, so a slow/missing image never
 * leaves a hole — the render's `.cv` gradient IS the loading state.
 *
 * @param decodeTo pixel size the thumbnail is decoded at. Small rows decode small: a list of 40
 *   full-resolution covers is the classic way to heat a phone, and the thermal gate forbids it.
 * @param ratio width ÷ height of the drawn frame. The classic renderers are aspect-ratio aware
 *   (`ItemThumbnail`/`LocalThumbnail` take a `thumbnailRatio` and apply `Modifier.aspectRatio`), so
 *   this one is too: [size] is the WIDTH and the height follows. Every current caller is 1:1 because
 *   every classic counterpart is — `HomeScreen.kt:985` overrides `YouTubeGridItem`'s 16:9 default back
 *   to `thumbnailRatio = 1f`, and playlists/albums/artists are square everywhere — but the parameter
 *   is what lets a non-square caller be non-square instead of silently losing 44 % of its frame.
 */
/**
 * Fallback to standard YouTube thumbnail URL when thumbnailUrl is missing but a video/song ID exists.
 */
fun youtubeCoverOrFallback(videoId: String?, thumbnailUrl: String?): String? {
    if (!thumbnailUrl.isNullOrBlank()) return thumbnailUrl
    val vid = videoId?.trim()?.takeIf { it.isNotBlank() } ?: return null
    if (vid.startsWith("http://", ignoreCase = true) ||
        vid.startsWith("https://", ignoreCase = true) ||
        vid.startsWith("local_", ignoreCase = true) ||
        vid.startsWith("file://", ignoreCase = true) ||
        vid.startsWith("content://", ignoreCase = true)
    ) {
        return null
    }
    if (!AURA_PLAUSIBLE_VIDEO_ID.matches(vid)) return null
    return "https://i.ytimg.com/vi/$vid/hqdefault.jpg"
}

/** Row 2380: a smaller cover (a phone's list row) shows a video's frame sharp enough. */
private val AURA_SONG_COVER_FROM = 60.dp
private val AURA_LARGE_FRAME_FROM = 96.dp

private val AURA_PLAUSIBLE_VIDEO_ID = Regex("^[A-Za-z0-9_-]{11}$")

/** Row 1098: «Recortar las portadas» and «Deslizar canción» read once by MainActivity, not by every cover and song row. */
val LocalAuraCropAlbumArt = androidx.compose.runtime.staticCompositionLocalOf<androidx.compose.runtime.State<Boolean>?> { null }
val LocalAuraSwipeToSong = androidx.compose.runtime.staticCompositionLocalOf<androidx.compose.runtime.State<Boolean>?> { null }

/** Owner 2026-12-22: true around a list whose songs may have no cover of their own (the cloud's): each shows Aura's (row 1970). */
val LocalAuraBrandWhenMissing = androidx.compose.runtime.staticCompositionLocalOf { false }

@Composable
fun AuraCover(
    thumbnailUrl: String?,
    size: Dp,
    modifier: Modifier = Modifier,
    seed: String? = thumbnailUrl ?: "aura-cover",
    shape: Shape = AuraShapes.Artwork,
    decodeTo: Int = 256,
    ratio: Float = 1f,
    /**
     * When true, the image always fills the clipped frame (YTM/Apple exploration cards).
     * When false, honour "Recortar las portadas" — Fit leaves gradient bars (horrible on video posters).
     */
    fillBleed: Boolean = true,
    /** Registry 961: a list YouTube Music or Aura made draws the shared generated cover ([AuraGeneratedArt]) in this frame. */
    generated: AuraGeneratedCover? = null,
    /** Row 1236: [thumbnailUrl] is a list's own picture: YouTube's 2×2 collage is drawn as its first cover ([auraListArt]). */
    listArt: Boolean = LocalAuraListArt.current,
    /** Row 1298 third review: see [AuraStableCoverImage.onShown] (a hero's real header hands over from the provisional picture). */
    onShown: (() -> Unit)? = null,
    /** Row 1970: see [AuraStableCoverImage]. */
    brandWhenMissing: Boolean = LocalAuraBrandWhenMissing.current,
    /** Row 2380: the song of [thumbnailUrl], where the library may not have it. */
    song: iad1tya.echo.music.models.MediaMetadata? = null,
    /** Row 2380: a card of a videos shelf keeps its video's frame. */
    ownFrame: Boolean = false,
    overlay: (@Composable BoxScope.() -> Unit)? = null,
) {
    val ownUrl = youtubeCoverOrFallback(seed, thumbnailUrl)
    val effectiveUrl = if (ownFrame || ratio != 1f || size < AURA_SONG_COVER_FROM) ownUrl
    else iad1tya.echo.music.ui.player.rememberSongCover(ownUrl, song)
    val effectiveSeed = seed?.takeIf { it.isNotBlank() } ?: effectiveUrl ?: "aura-cover"
    val brush = remember(effectiveSeed) { AuraPalette.coverPlaceholder(effectiveSeed) }
    // Exploration cards ([fillBleed], videos, non-square frames) must Crop — Fit + sddefault 4:3
    // inside a 16:9 poster is exactly the purple side bars in the owner's screenshots.
    // Player / queue / hero keep [CropAlbumArtKey] when fillBleed is false and ratio is 1:1.
    val cropAlbumArt = (LocalAuraCropAlbumArt.current ?: rememberPreference(CropAlbumArtKey, false)).value
    val contentScale = when {
        fillBleed || ratio != 1f -> ContentScale.Crop
        cropAlbumArt -> ContentScale.Crop
        else -> ContentScale.Fit
    }
    Box(
        modifier = modifier
            .width(size)
            .aspectRatio(ratio)
            .clip(shape)
            .background(brush)
            // Painted over the image (registry row 385): `.border` here sat UNDER the cover and never showed.
            .auraArtworkEdge(shape),
    ) {
        if (generated != null) {
            AuraGeneratedArt(cover = generated, artUrl = effectiveUrl, seed = effectiveSeed, frame = size, decodeTo = decodeTo)
        } else {
            AuraStableCoverImage(
                url = effectiveUrl,
                contentScale = contentScale,
                decodeTo = decodeTo,
                seed = effectiveSeed,
                modifier = Modifier.fillMaxSize(),
                fallbackUrl = youtubeCoverOrFallback(seed, null),
                listArt = listArt,
                onShown = onShown,
                brandWhenMissing = brandWhenMissing,
                large = size >= AURA_LARGE_FRAME_FROM,
            )
        }
        overlay?.invoke(this)
    }
}

/**
 * Cover swap without the empty-plate flash: keep the last decoded bitmap painted underneath while the
 * next URL loads, and never ask Coil for a 250 ms crossfade (that fade is what the owner reads as
 * "parpadeo al cambiar de canción").
 *
 * YouTube thumbnails upgrade maxresdefault → sddefault → hqdefault (same chain as [Thumbnail.kt]).
 */
@Composable
fun AuraStableCoverImage(
    url: String?,
    contentScale: ContentScale,
    modifier: Modifier = Modifier,
    decodeTo: Int? = 256,
    /** When this changes (track id), drop the previous bitmap so the mini never keeps the last song. */
    seed: String? = null,
    /** Row 1003: another picture of the same item (the song's own YouTube thumbnail), tried once when [url] fails. */
    fallbackUrl: String? = null,
    /** Row 1236: [url] is a list's own picture: every request of the chain goes through [auraListArt] (YouTube's collage → its first cover). */
    listArt: Boolean = false,
    /** Row 1304: called when a picture of the item is on screen (the mini player's flying cover waits for it). */
    onShown: (() -> Unit)? = null,
    /**
     * Row 1298 third review: only what the caches hold, never the network (rows 989/993) — a picture already drawn on screen
     * ([AuraHeroOpeningPicture]); nothing when it is gone.
     */
    cacheOnly: Boolean = false,
    /** Row 1970: a song's cover: Aura's own ([AuraBrandCover]) stands in while it loads slowly or when the song has none. */
    brandWhenMissing: Boolean = false,
    /** Aura's closer crop, for a small cover. */
    brandSmall: Boolean = decodeTo != null && decodeTo <= 256,
    /** Row 2380: drawn large: a video's frame is asked at 1280×720. */
    large: Boolean = false,
) {
    val context = LocalContext.current
    val identity = seed?.takeIf { it.isNotBlank() } ?: url
    // Row 1236 review: Spotify's grid of a list is its first cover, exactly ([auraSpotifyMosaicFirst]); a list's own picture of
    // YouTube's collage shape is asked whole ([AuraCollage.requestUrl]).
    fun requestData(raw: String) = auraSpotifyMosaicFirst(raw).let { picture ->
        (if (listArt) AuraCollage.requestUrl(picture) else null) ?: if (decodeTo != null) picture.resize(decodeTo, decodeTo) else picture
    }
    // Row 1236 review: that request is cut ([auraListArt]: YouTube's collage → its first cover); any other step is asked as it is.
    fun ImageRequest.Builder.cover(picture: String) =
        if (listArt && AuraCollage.requestUrl(picture) == picture) auraListArt(picture, decodeTo ?: AURA_LIST_ART_DEFAULT_PX) else data(picture)
    // Row 1236 second review: the list's picture as it is stored, next in the chain when the whole one fails (offline after the
    // update, a saved `=s576` is the one in the disk cache: drawn as it is rather than no cover). Third review: a stand-in, so the
    // whole one failing still schedules row 1003's one retry of it ([AuraCoverChain.of]).
    val storedListArt = remember(url, listArt) { if (listArt) url?.let(::auraSpotifyMosaicFirst)?.let(::auraListArtStored) else null }
    // Row 1003 (owner 2026-12-06: «En cualquier lado que deba cargar portadas de mi app tiene que cargarlas»): EVERY request,
    // the first one included, goes through the chain (the original's steps, then [fallbackUrl]'s while no valid cover of this item
    // is on screen), each step a distinct request. When the original's steps all failed — whether the fallback loaded or nothing
    // did — the original is asked ONCE more when the network comes back or the cover is recomposed after
    // [PhotoRetryGate.RETRY_AFTER_MS]: no loop, no timer.
    // Built once per URL (and size bucket): its regexes never run on a plain recomposition.
    val lean = iad1tya.echo.music.utils.LeanMode.isOn()
    val largeFrame = large && iad1tya.echo.music.ui.player.wantsSongCover(url)
    val chain = remember(url, fallbackUrl, decodeTo, lean, listArt, largeFrame) { AuraCoverChain.of(url, fallbackUrl, ::requestData, asIs = storedListArt, largeFrame = largeFrame) }
    // The request drawn underneath for this item, and whether it loaded. It starts as the first step (drawn at once, as before) and,
    // once loaded, stays under the next request until that one loads (no empty-plate flash). One that never loaded is no cover.
    var painted by remember(identity) { mutableStateOf(chain.steps.firstOrNull()) }
    var paintedOk by remember(identity) { mutableStateOf(false) }
    var attempt by remember(identity, url) { mutableIntStateOf(0) }
    var failedAtMs by remember(identity, url) { mutableLongStateOf(0L) }
    var failedEpoch by remember(identity, url) { mutableLongStateOf(0L) }
    var retried by remember(identity, url) { mutableStateOf(false) }
    // Without a URL the item draws its first step (the caller's fallback, or nothing): already so on the first composition, so the
    // picture is asked once; when an item loses its URL, what it showed gives way to that.
    LaunchedEffect(url) {
        if (url == null && painted != chain.steps.firstOrNull()) {
            painted = chain.steps.firstOrNull()
            paintedOk = false
        }
    }
    fun failed(index: Int) {
        if (chain.originalExhaustedAt(index)) {
            failedAtMs = SystemClock.elapsedRealtime()
            failedEpoch = NetworkState.epoch.value
        }
        attempt = chain.after(index, painted = paintedOk && painted != null) ?: -1
    }
    fun retryOriginal() {
        retried = true
        failedAtMs = 0L
        attempt = 0
    }
    if (url != null && failedAtMs != 0L && !retried) {
        LaunchedEffect(identity, url, failedAtMs) {
            NetworkState.epoch.first { it != failedEpoch }
            retryOriginal()
        }
        SideEffect {
            val due = AuraCoverChain.retryDue(
                failedAtMs = failedAtMs,
                failedEpoch = failedEpoch,
                nowMs = SystemClock.elapsedRealtime(),
                epochNow = NetworkState.epoch.value,
                waitMs = PhotoRetryGate.RETRY_AFTER_MS,
            )
            if (due) retryOriginal()
        }
    }
    // Row 1970: a song's cover with nothing drawn keeps being asked for, not only once.
    var timedRetries by remember(identity, url) { mutableIntStateOf(0) }
    if (brandWhenMissing && url != null && failedAtMs != 0L && !paintedOk) {
        LaunchedEffect(identity, url, failedAtMs) {
            timedRetries = if (awaitAuraCoverRetry(failedEpoch, timedRetries)) 0 else timedRetries + 1
            retryOriginal()
        }
    }
    val current = chain.steps.getOrNull(attempt)

    Box(modifier) {
        if (brandWhenMissing && rememberAuraBrandCoverDue(identity, missing = painted == null && current == null, drawn = paintedOk)) {
            AuraBrandCover(Modifier.fillMaxSize(), small = brandSmall)
        }
        painted?.let { shown ->
            AsyncImage(
                model = ImageRequest.Builder(context)
                    .cover(shown)
                    .crossfade(false)
                    .apply { if (cacheOnly) networkCachePolicy(coil3.request.CachePolicy.DISABLED) }
                    .build(),
                contentDescription = null,
                contentScale = contentScale,
                onSuccess = {
                    if (painted == shown) {
                        paintedOk = true
                        onShown?.invoke()
                    }
                },
                // The first request of the item failing (or one never loaded): it leaves, and the chain goes on from it.
                onError = {
                    if (painted == shown && !paintedOk) {
                        painted = null
                        if (chain.steps.getOrNull(attempt) == shown) failed(attempt)
                    }
                },
                modifier = Modifier.fillMaxSize(),
            )
        }
        if (current != null && current != painted) {
            val index = attempt
            AsyncImage(
                model = ImageRequest.Builder(context)
                    .cover(current)
                    .crossfade(false)
                    .apply { if (cacheOnly) networkCachePolicy(coil3.request.CachePolicy.DISABLED) }
                    .build(),
                contentDescription = null,
                contentScale = contentScale,
                onSuccess = {
                    if (attempt == index) {
                        painted = current
                        paintedOk = true
                        onShown?.invoke()
                    }
                },
                onError = { if (attempt == index) failed(index) },
                modifier = Modifier.fillMaxSize(),
            )
        }
    }
}

/** Upgrade ytimg URLs to hqdefault for sharp exploration/player covers. */
internal fun upgradeAuraYoutubeCover(raw: String): String {
    if (!raw.contains("ytimg.com") && !raw.contains("img.youtube.com")) return raw
    return raw.replace(
        iad1tya.echo.music.ui.utils.YTIMG_THUMBNAIL_NAME,
        "hqdefault.$2",
    )
}

/** Row 2380: a video's frame at 1280×720, or null for any other picture. Not every video has it (YouTube answers 404). */
internal fun auraLargeFrame(raw: String): String? =
    upgradeAuraYoutubeCover(raw).substringBefore('?').takeIf { it.contains("ytimg.com") && it.contains("hqdefault.") }
        ?.replace("hqdefault.", "maxresdefault.")

internal fun downgradeAuraYoutubeCover(url: String): String? = when {
    url.contains("maxresdefault") -> url.replace("maxresdefault", "sddefault")
    url.contains("sddefault") -> url.replace("sddefault", "hqdefault")
    url.contains("hqdefault") -> url.replace("hqdefault", "mqdefault")
    url.contains("mqdefault") -> url.replace("mqdefault", "default")
    else -> null
}

/**
 * "This is sounding" marker — same behaviour as classic [PlayingIndicatorBox]: animated teal bars
 * while audio is actually ready/playing; a play glyph while the track is still buffering so the
 * indicator does not lie about silence. Only one active row composes this at a time.
 */
@Composable
fun AuraPlayingBars(
    modifier: Modifier = Modifier,
    isPlaying: Boolean = true,
) {
    val playerConnection = LocalPlayerConnection.current
    val playbackState by (
        playerConnection?.playbackState?.collectAsState()
            ?: remember { mutableStateOf(Player.STATE_READY) }
        )
    val isCasting by (
        playerConnection?.service?.castConnectionHandler?.isCasting?.collectAsState()
            ?: remember { mutableStateOf(false) }
        )
    // Lean mode (registry 395): the animated bars keep three Animatables restarting every ~50 ms for as long as a row
    // is on screen and playing — a permanent animation clock. The still «play» glyph below says the same thing.
    val lean = iad1tya.echo.music.utils.rememberLeanMode()
    // Row 1032 (review, rule 7): under a page's top blur the bars hold still — animating there would make the blur redo itself
    // every frame. Flips only when the row crosses the strip's edge; never set off a blurred page.
    var underTopFade by remember { mutableStateOf(false) }
    val onUnderTopFade = remember { { covered: Boolean -> underTopFade = covered } }
    val animateBars = !lean && isPlaying && (playbackState == Player.STATE_READY || isCasting) && !underTopFade
    Box(
        modifier = modifier.auraTopFadeCoverWatch(onUnderTopFade).height(17.dp),
        contentAlignment = Alignment.Center,
    ) {
        if (animateBars) {
            PlayingIndicator(
                color = AuraPalette.Teal,
                modifier = Modifier.height(17.dp),
                barWidth = 3.dp,
                cornerRadius = 1.dp,
            )
        } else {
            Icon(
                imageVector = AuraIcons.Play,
                contentDescription = null,
                tint = AuraPalette.Teal,
                modifier = Modifier.size(14.dp),
            )
        }
    }
}

// ── Badges ────────────────────────────────────────────────────────────────────────────────────────

/**
 * The per-track quality badge of the render ("24/96" in teal for hi-res, "16/44" dimmed otherwise).
 *
 * **Honest data only.** The render's left number is a BIT DEPTH, and bit depth is stored nowhere in
 * this app: [FormatEntity] carries `codecs`, `bitrate`, `mimeType` and `sampleRate`, and the local
 * scanner writes `codecs = ""`, `bitrate = 0`, `sampleRate = null`. Printing "24" would be a made-up
 * number — exactly the placebo the removal pass deleted. So the badge keeps the render's shape
 * (`left/right`, mono, teal when hi-res) and fills it with what is actually known:
 *  · left  — `FLAC` when the codec is lossless, otherwise the real kbps.
 *  · right — the real sample rate in kHz.
 *  · teal  — lossless AND ≥ 88.2 kHz, i.e. genuinely hi-res. Everything else is dimmed.
 *
 * A track with no format row yet (never played, never downloaded) shows nothing rather than a guess.
 */
@Composable
fun AuraQualityBadge(
    format: FormatEntity?,
    modifier: Modifier = Modifier,
    /** Historial «C · Dial» (owner 2026-12-12): always grey, hi-res included. */
    quiet: Boolean = false,
) {
    if (format == null) return
    val lossless = format.codecs.contains("flac", ignoreCase = true) ||
        format.mimeType.contains("flac", ignoreCase = true)
    val kHz = format.sampleRate?.takeIf { it > 0 }?.let { it / 1000 }
    val left = when {
        lossless -> "FLAC"
        format.bitrate > 0 -> (format.bitrate / 1000).toString()
        else -> null
    }
    val text = when {
        left != null && kHz != null -> "$left/$kHz"
        left != null -> left
        kHz != null -> "$kHz kHz"
        else -> return
    }
    val hiRes = lossless && (format.sampleRate ?: 0) >= 88_200
    AuraTechnicalText(
        text = text,
        modifier = modifier,
        color = if (hiRes && !quiet) AuraPalette.Teal else AuraPalette.OnGroundGhost,
        style = AuraType.QualityBadge,
    )
}

/**
 * Apple-style download chrome for song rows: filling ring while downloading, tray+arrow when done.
 * Never a checkmark — that glyph means "already played" elsewhere in Aura.
 */
@Composable
fun AuraDownloadTick(
    songId: String,
    modifier: Modifier = Modifier,
) {
    val downloadUtil = LocalDownloadUtil.current
    val downloadFlow = remember(downloadUtil, songId) { downloadUtil.getDownload(songId) }
    val download by downloadFlow.collectAsState(initial = null)
    val liveMap by downloadUtil.liveProgress.collectAsState()
    val progressFraction = liveMap[songId]?.takeIf { it >= 0f }?.let { (it / 100f).coerceIn(0f, 1f) }
    when (download?.state) {
        Download.STATE_COMPLETED -> {
            AuraIconGlyph(
                icon = AuraIcons.Download,
                contentDescription = stringResource(R.string.filter_downloaded),
                modifier = modifier,
                size = 16.dp,
                tint = AuraPalette.Teal,
            )
        }
        Download.STATE_QUEUED, Download.STATE_DOWNLOADING -> {
            Box(
                modifier = modifier.size(16.dp),
                contentAlignment = Alignment.Center,
            ) {
                if (progressFraction != null) {
                    CircularProgressIndicator(
                        progress = { progressFraction },
                        modifier = Modifier.fillMaxSize(),
                        strokeWidth = 2.dp,
                        color = AuraPalette.Teal,
                        trackColor = AuraPalette.OnGround.copy(alpha = 0.18f),
                    )
                } else {
                    CircularProgressIndicator(
                        modifier = Modifier.fillMaxSize(),
                        strokeWidth = 2.dp,
                        color = AuraPalette.Teal,
                        trackColor = AuraPalette.OnGround.copy(alpha = 0.18f),
                    )
                }
            }
        }
        else -> Unit
    }
}

// ── Cards ─────────────────────────────────────────────────────────────────────────────────────────

/**
 * The horizontal-shelf card of the render's Inicio: a square cover with a title and a subtitle under
 * it ("Cumbias / Mezcla diaria"). Every Home shelf uses this — quick picks, the daily mixes, the
 * time-of-day mix, the AI playlist, new releases, the account playlists, the genre mix, speed dial.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun AuraCoverCard(
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    thumbnailUrl: String? = null,
    seed: String? = thumbnailUrl,
    width: Dp = 120.dp,
    /** Ronda 5: modifier aplicado SOLO a la imagen (no al título/subtítulo) — así la transición hero
     *  (ver AuraSharedTransition.kt) anima la portada sola, nunca la tarjeta completa. */
    imageModifier: Modifier = Modifier,
    /** See [AuraCover.ratio]. 1:1 matches every classic grid item the new shelves replace. */
    ratio: Float = 1f,
    shape: Shape = AuraShapes.Artwork,
    isActive: Boolean = false,
    isPlaying: Boolean = false,
    contentDescription: String = title,
    onClick: (() -> Unit)? = null,
    onLongClick: (() -> Unit)? = null,
    badge: (@Composable BoxScope.() -> Unit)? = null,
    fillBleed: Boolean = true,
    decodeTo: Int = 512,
    /**
     * Row 348 (C2 audit, UI_INVENTORY §9.12/§17): the classic album grid had a ▶ on every cover that plays
     * the album without opening it. Non-null draws that button (hidden while this card is the one playing,
     * which already shows its own playing badge in the other corner).
     */
    onPlay: (() -> Unit)? = null,
    /**
     * Lists ("Listas") show the WHOLE name: the title block grows to as many lines as the name needs
     * instead of the fixed two-line, ellipsised block every other shelf shares. Cards in the same grid
     * row simply take the height of the tallest one.
     */
    fullTitle: Boolean = false,
    /** Explicit album / EP / single: the Apple-style «E» badge before the title. */
    explicit: Boolean = false,
    /** See [AuraCover.generated] (registry 961). */
    generated: AuraGeneratedCover? = null,
    /** Row 1069: the title and the subtitle centred under the cover, as Apple Music's round artist photos. */
    centerText: Boolean = false,
    /** Row 1207: the lines the subtitle may take («Tu año en Aura»'s lists keep their two-line description); 1 everywhere else. */
    subtitleLines: Int = 1,
    /** Row 1236: see [AuraCover.listArt] (a YouTube list's own picture: its 2×2 collage drawn as its first cover). */
    listArt: Boolean = LocalAuraListArt.current,
    /** Row 2330: one more line under the subtitle. */
    below: (@Composable () -> Unit)? = null,
) {
    // Row 1031: on the new design's Inicio, BitChord's shelf card (ShelfRow.kt `ShelfCard`): 12 dp corners on the cover (a
    // caller's own shape, e.g. an artist's, is kept), no padding around the card, the title and the subtitle on one line each.
    val bitChord = LocalAuraBitChordHome.current
    val coverShape = if (bitChord && shape == AuraShapes.Artwork) auraBitChordCardShape() else shape
    // Row 1298 review: the card's click records its hero cover's press first (any way it is activated; a scroll never).
    // Second review: with the picture it draws, for the page's provisional header.
    auraHeroPicture(imageModifier, thumbnailUrl, decodeTo, listArt, generated != null)
    val openClick = auraHeroClick(imageModifier, onClick)
    Column(
        // Row 1302: the card's place in its page's entrance (a no-op outside one).
        modifier = modifier.auraStaggerIn()
            // Row 897: TV ring inside an AuraTvFocusScope only; a ring the caller passed is not doubled.
            .let { if (onClick != null || onLongClick != null) it.auraTvRing(AuraShapes.Highlight) else it }
            .width(width)
            .clip(AuraShapes.Highlight)
            .then(
                if (onClick != null || onLongClick != null) {
                    Modifier.combinedClickable(
                        onClick = { openClick?.invoke() },
                        onClickLabel = contentDescription,
                        onLongClick = onLongClick,
                    )
                } else Modifier,
            )
            .padding(vertical = if (bitChord) 0.dp else 4.dp),
    ) {
        AuraCover(
            thumbnailUrl = thumbnailUrl,
            size = width,
            modifier = imageModifier,
            seed = seed ?: title,
            shape = coverShape,
            decodeTo = decodeTo,
            ratio = ratio,
            fillBleed = fillBleed,
            generated = generated,
            listArt = listArt,
        ) {
            if (isActive) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(7.dp)
                        .size(24.dp)
                        .clip(CircleShape)
                        .background(AuraPalette.Ground.copy(alpha = 0.72f)),
                    contentAlignment = Alignment.Center,
                ) {
                    if (isPlaying) {
                        AuraPlayingBars()
                    } else {
                        AuraIconGlyph(
                            icon = AuraIcons.Pause,
                            contentDescription = null,
                            size = 14.dp,
                            tint = AuraPalette.Teal,
                        )
                    }
                }
            }
            if (onPlay != null && !isActive) {
                // 48 dp touch target centred on the same 30 dp disc (the disc stays 7 dp from the corner).
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .offset(x = 2.dp, y = 2.dp)
                        .size(48.dp)
                        .clip(CircleShape)
                        .combinedClickable(
                            onClick = onPlay,
                            onClickLabel = stringResource(R.string.play),
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    Box(
                        modifier = Modifier
                            .size(30.dp)
                            .clip(CircleShape)
                            .background(AuraPalette.Ground.copy(alpha = 0.72f)),
                        contentAlignment = Alignment.Center,
                    ) {
                        AuraIconGlyph(
                            icon = AuraIcons.Play,
                            contentDescription = stringResource(R.string.play),
                            size = 16.dp,
                            tint = AuraPalette.OnGround,
                        )
                    }
                }
            }
            badge?.invoke(this)
        }
        Spacer(Modifier.height(10.dp))
        // The title takes the lines it NEEDS (one for a short name, two at most — all of them for [fullTitle])
        // and the artist sits right under it. This used to reserve a fixed two-line block, so every
        // one-line title left an empty line between it and its artist (owner screenshots 2026-10-18: the
        // gap read as a layout bug). Cards in one shelf are top-aligned; only a name that really wraps
        // moves its own subtitle down.
        val density = LocalDensity.current
        // +2.dp slack: a Box height equal to lineHeight alone clips glyph bottoms (album years).
        val titleStyle = if (bitChord) AuraType.RowTitle else AuraType.CoverTitle
        val titleMinHeight = with(density) { titleStyle.lineHeight.toDp() } + 2.dp
        val subtitleBlockHeight = with(density) { AuraType.RowSubtitle.lineHeight.toDp() } * subtitleLines + 2.dp
        AuraBadgedTitle(
            text = title,
            badge = if (explicit) ({ AuraExplicitBadge() }) else null,
            style = if (centerText) titleStyle.copy(textAlign = TextAlign.Center) else titleStyle,
            color = AuraPalette.OnGround,
            maxLines = if (fullTitle) Int.MAX_VALUE else if (bitChord) 1 else 2,
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = titleMinHeight),
        )
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(subtitleBlockHeight),
            contentAlignment = if (centerText) Alignment.TopCenter else Alignment.TopStart,
        ) {
            if (!subtitle.isNullOrBlank()) {
                Text(
                    text = subtitle,
                    style = AuraType.RowSubtitle,
                    color = AuraPalette.OnGroundMuted,
                    maxLines = subtitleLines,
                    overflow = AuraDefaultOverflow,
                )
            }
        }
        below?.invoke()
    }
}

/**
 * Full-width grid poster: cover fills the cell, title + subtitle sit ON the art over a bottom
 * gradient (Singles / EPs / vídeos / directos / listas "ver todos"). Shelf [AuraCoverCard] keeps
 * titles underneath — this one is for dense section grids where under-title text was getting
 * clipped or looking empty.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun AuraPosterCard(
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    thumbnailUrl: String? = null,
    seed: String? = thumbnailUrl,
    ratio: Float = 1f,
    shape: Shape = AuraShapes.Artwork,
    isActive: Boolean = false,
    isPlaying: Boolean = false,
    typeIcon: ImageVector? = null,
    typeLabel: String? = null,
    contentDescription: String = title,
    onClick: (() -> Unit)? = null,
    onLongClick: (() -> Unit)? = null,
    /** Explicit album / EP / single: the Apple-style «E» badge before the title. */
    explicit: Boolean = false,
) {
    val brush = remember(seed) { AuraPalette.coverPlaceholder(seed) }
    // Posters always fill-bleed — never Fit letterboxes (owner: "portadas que no cubren todo").
    Box(
        modifier = modifier
            .let { if (onClick != null || onLongClick != null) it.auraTvRing(shape) else it }
            .fillMaxWidth()
            .aspectRatio(ratio)
            .clip(shape)
            .background(brush)
            .auraArtworkEdge(shape)
            .then(
                if (onClick != null || onLongClick != null) {
                    Modifier.combinedClickable(
                        onClick = { onClick?.invoke() },
                        onClickLabel = contentDescription,
                        onLongClick = onLongClick,
                    )
                } else Modifier,
            ),
    ) {
        AuraStableCoverImage(
            url = thumbnailUrl,
            contentScale = ContentScale.Crop,
            decodeTo = if (ratio != 1f) null else 512,
            seed = seed,
            modifier = Modifier.fillMaxSize(),
            fallbackUrl = youtubeCoverOrFallback(seed, null),
        )
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .fillMaxHeight(0.58f)
                .align(Alignment.BottomCenter)
                .background(
                    Brush.verticalGradient(
                        colors = listOf(Color.Transparent, AuraPalette.Ground.copy(alpha = 0.92f)),
                    ),
                ),
        )
        Column(
            modifier = Modifier
                .align(Alignment.BottomStart)
                .padding(horizontal = 10.dp, vertical = 10.dp)
                .fillMaxWidth(),
        ) {
            AuraBadgedTitle(
                text = title,
                badge = if (explicit) ({ AuraExplicitBadge() }) else null,
                style = AuraType.CoverTitle,
                color = AuraPalette.OnGround,
                maxLines = 2,
                overflow = AuraDefaultOverflow,
            )
            if (!subtitle.isNullOrBlank()) {
                Text(
                    text = subtitle,
                    style = AuraType.RowSubtitle,
                    color = AuraPalette.OnGroundMuted,
                    maxLines = 1,
                    overflow = AuraDefaultOverflow,
                )
            }
        }
        if (typeIcon != null) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(8.dp)
                    .size(22.dp)
                    .clip(CircleShape)
                    .background(AuraPalette.Ground.copy(alpha = 0.72f)),
                contentAlignment = Alignment.Center,
            ) {
                AuraIconGlyph(
                    icon = typeIcon,
                    contentDescription = typeLabel,
                    size = 12.dp,
                    tint = AuraPalette.Teal,
                )
            }
        }
        if (isActive) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(8.dp)
                    .size(26.dp)
                    .clip(CircleShape)
                    .background(AuraPalette.Ground.copy(alpha = 0.72f)),
                contentAlignment = Alignment.Center,
            ) {
                if (isPlaying) {
                    AuraPlayingBars()
                } else {
                    AuraIconGlyph(
                        icon = AuraIcons.Pause,
                        contentDescription = null,
                        size = 14.dp,
                        tint = AuraPalette.Teal,
                    )
                }
            }
        }
    }
}

/**
 * The render's Ajustes-style tile reused by Biblioteca for the auto-playlists ("Me gusta",
 * "Descargado", "En caché", "Mi Top N", …): icon + label on a `SurfaceFill` card.
 */
@Composable
fun AuraTile(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    iconTint: Color = AuraPalette.Teal,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        modifier = modifier
            .sizeIn(minHeight = AuraSpacing.MinTouchTarget)
            .clip(AuraShapes.Card)
            .background(AuraPalette.CardFill)
            .border(1.dp, AuraPalette.SurfaceLine, AuraShapes.Card)
            .auraClickableInternal(onClick = onClick, contentDescription = label)
            .padding(horizontal = 14.dp, vertical = 13.dp),
    ) {
        AuraIconGlyph(icon = icon, contentDescription = null, size = 19.dp, tint = iconTint)
        Text(
            text = label,
            style = AuraType.Chip,
            color = AuraPalette.OnGround,
            maxLines = 1,
            overflow = AuraDefaultOverflow,
            modifier = Modifier.weight(1f),
        )
    }
}

// ── Song row ──────────────────────────────────────────────────────────────────────────────────────

/**
 * The list row of the render's Biblioteca and of Inicio's "RECOMENDADO PARA TI · IA":
 * `[cover] título / artista  ·  ♥  ✓  24/96  ⋯`.
 *
 * The trailing cluster is exactly what the render draws (liked heart, download tick, quality badge)
 * plus the overflow `⋯`. The `⋯` is NOT in the render, and it is here on purpose: the inventory lists
 * "⋯ de canción → SongMenu" as a daily control on every library row, and a control that only exists as
 * an undiscoverable long-press is a control the user loses. It is drawn at [AuraPalette.OnGroundDisabled]
 * so it never competes with the artwork.
 *
 * @param playedInShuffle "Aleatorio mejorado" memory: dim the row and show the tick, as today. Never on
 *   the active row — dimming what is currently sounding reads as broken.
 */
@Composable
fun AuraSongRow(
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    thumbnailUrl: String? = null,
    seed: String? = thumbnailUrl,
    isActive: Boolean = false,
    isPlaying: Boolean = false,
    liked: Boolean = false,
    explicit: Boolean = false,
    inLibrary: Boolean = false,
    downloadId: String? = null,
    format: FormatEntity? = null,
    playedInShuffle: Boolean = false,
    /** Dim the row without the "ya reproducida" check (e.g. hidden explicit). */
    dimContent: Boolean = false,
    swipeMediaItem: MediaItem? = null,
    /** Apple/YTM typed thumb: circle artists, 16:9 videos, softer playlist cards. */
    artworkShape: Shape = AuraShapes.Artwork,
    artworkRatio: Float = 1f,
    artworkSize: Dp = 50.dp,
    /** Width reserved for the artwork, the cover at its start (row 957: a list's wide columns line up); null = the cover's own. */
    artworkSlotWidth: Dp? = null,
    /** On the cover only (row 1055: Inicio's album rows pass [auraSharedAlbumCoverElement], as [AuraCoverCard.imageModifier]). */
    artworkModifier: Modifier = Modifier,
    /** Small type chip on the cover (Vídeo / EP / Playlist…); null = none. */
    typeChip: String? = null,
    leading: (@Composable () -> Unit)? = null,
    selected: Boolean? = null,
    onSelectedChange: ((Boolean) -> Unit)? = null,
    /** Apple Music list: duration at the trailing edge (`3:24`). Null hides it. */
    durationLabel: String? = null,
    /** Library rows keep the hi-res badge; Apple album/playlist lists stay clean without it. */
    showQualityBadge: Boolean = true,
    onClick: (() -> Unit)? = null,
    onLongClick: (() -> Unit)? = null,
    onMenuClick: (() -> Unit)? = null,
    menuContentDescription: String = title,
    contentDescription: String? = title,
    /** Show the whole title (wrapping onto as many lines as it needs) instead of cutting it at one line. */
    fullTitle: Boolean = false,
    /**
     * Apple-style track list (álbum / playlist): on a wide pane the row spreads into columns (title | [subtitle]
     * artist | [genre] | duration). Off = the classic row every other list keeps. Either way the explicit «E» sits
     * at the START of the title (registry 978).
     */
    appleLayout: Boolean = false,
    /** Wide columns only: genre of this song (null = unknown, the cell stays empty). */
    genre: String? = null,
    /** Wide columns only: the list has at least one known genre, so the genre cell is reserved on every row. */
    showGenreColumn: Boolean = false,
    /** See [AuraCover.generated] (registry 961): a thumbnail, so the artwork alone on its colours. */
    generated: AuraGeneratedCover? = null,
    /** Row 1236: see [AuraCover.listArt] (a YouTube list's own picture: its 2×2 collage drawn as its first cover). */
    listArt: Boolean = LocalAuraListArt.current,
    /** Historial «C · Dial» (owner 2026-12-12): the marks (♥…) over a grey quality badge, then the duration and the ⋯. */
    quietBadges: Boolean = false,
) {
    val playedCheck = playedInShuffle && !isActive
    val dimmed = dimContent || playedCheck
    val columnsLayout = appleLayout && rememberAuraTrackColumns()
    // Row 1031: on the new design's Inicio, BitChord's song row artwork (HomeScreen.kt `CompactTrackRow`: 48 dp, 7 dp corners)
    // when the caller kept the default square cover; a caller's own size or shape is kept.
    val bitChordArt = LocalAuraBitChordHome.current && artworkSize == 50.dp && artworkShape == AuraShapes.Artwork && artworkRatio == 1f
    val rowArtSize = if (bitChordArt) AURA_BITCHORD_ROW_ART else artworkSize
    val rowArtShape = if (bitChordArt) auraBitChordRowArtShape() else artworkShape
    // Row 1030: an album / playlist page of the new design draws BitChord's row (its wide columns keep Aura's).
    val releaseRow = appleLayout && LocalAuraBitChordRelease.current && !columnsLayout
    // Row 1298 review: the row's click records its hero cover's press first (as [AuraCoverCard]'s).
    // Second review: with the picture it draws (its cover's default size), for the page's provisional header.
    auraHeroPicture(artworkModifier, thumbnailUrl, 256, listArt, generated != null)
    val openClick = auraHeroClick(artworkModifier, onClick)

    val row: @Composable () -> Unit = if (releaseRow) {
        {
            AuraBitChordTrackRow(
                title = title,
                subtitle = subtitle,
                thumbnailUrl = thumbnailUrl,
                seed = seed,
                artworkRatio = artworkRatio,
                generated = generated,
                typeChip = typeChip,
                isActive = isActive,
                isPlaying = isPlaying,
                dimmed = dimmed,
                playedCheck = playedCheck,
                liked = liked,
                inLibrary = inLibrary,
                explicit = explicit,
                downloadId = downloadId,
                format = format,
                showQualityBadge = showQualityBadge,
                durationLabel = durationLabel,
                titleMaxLines = if (fullTitle) Int.MAX_VALUE else 1,
                selected = selected,
                onSelectedChange = onSelectedChange,
                onClick = onClick,
                onLongClick = onLongClick,
                onMenuClick = onMenuClick,
                menuContentDescription = menuContentDescription,
                leading = leading,
            )
        }
    } else {
        {
        AuraRow(
            title = title,
            subtitle = subtitle,
            highlighted = isActive,
            dimmed = dimmed,
            titleMaxLines = if (fullTitle) Int.MAX_VALUE else 1,
            explicit = explicit,
            columns = if (columnsLayout) {
                { titleColor, subtitleColor ->
                    AuraTrackColumns(
                        title = title,
                        titleColor = titleColor,
                        subtitleColor = subtitleColor,
                        titleMaxLines = if (fullTitle) Int.MAX_VALUE else 1,
                        explicit = explicit,
                        artist = subtitle,
                        genre = genre,
                        showGenreColumn = showGenreColumn,
                        durationLabel = durationLabel,
                    )
                }
            } else null,
            contentDescription = contentDescription,
            leading = leading,
            onClick = openClick,
            onLongClick = onLongClick,
            artwork = {
                AuraCover(
                    thumbnailUrl = thumbnailUrl,
                    size = rowArtSize,
                    modifier = (artworkSlotWidth?.let { Modifier.padding(end = maxOf(it - artworkSize, 0.dp)) } ?: Modifier).then(artworkModifier),
                    seed = seed ?: title,
                    shape = rowArtShape,
                    ratio = artworkRatio,
                    fillBleed = true,
                    generated = generated,
                    listArt = listArt,
                ) {
                    if (isActive) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(AuraPalette.Ground.copy(alpha = 0.45f)),
                            contentAlignment = Alignment.Center,
                        ) { AuraPlayingBars(isPlaying = isPlaying) }
                    }
                    if (!typeChip.isNullOrBlank() && !isActive) {
                        Box(
                            modifier = Modifier
                                .align(Alignment.BottomStart)
                                .padding(3.dp)
                                .clip(AuraShapes.Pill)
                                .background(AuraPalette.Ground.copy(alpha = 0.78f))
                                .padding(horizontal = 5.dp, vertical = 2.dp),
                        ) {
                            Text(
                                text = typeChip,
                                style = AuraType.QualityBadge,
                                color = AuraPalette.Teal,
                                maxLines = 1,
                                overflow = AuraDefaultOverflow,
                            )
                        }
                    }
                }
            },
            trailing = {
                val marks: @Composable RowScope.() -> Unit = {
                    if (playedCheck) {
                        AuraIconGlyph(
                            icon = AuraIcons.Check,
                            contentDescription = stringResource(R.string.cd_shuffle_already_played),
                            size = 16.dp,
                            tint = AuraPalette.Teal,
                        )
                    }
                    if (inLibrary) {
                        AuraIconGlyph(
                            icon = AuraIcons.Library,
                            contentDescription = null,
                            size = 15.dp,
                            tint = AuraPalette.OnGroundDisabled,
                        )
                    }
                    if (liked) {
                        AuraIconGlyph(
                            icon = AuraIcons.HeartFilled,
                            contentDescription = null,
                            size = 15.dp,
                            tint = AuraPalette.Teal,
                        )
                    }
                    if (downloadId != null) {
                        AuraDownloadTick(songId = downloadId)
                    }
                }
                val duration: @Composable () -> Unit = {
                    if (!durationLabel.isNullOrBlank() && !columnsLayout) {
                        AuraTechnicalText(
                            text = durationLabel,
                            color = AuraPalette.OnGroundFaint,
                            style = AuraType.RowSubtitle,
                        )
                    }
                }
                val state: @Composable RowScope.() -> Unit = {
                    marks()
                    if (showQualityBadge) {
                        AuraQualityBadge(format = format)
                    }
                    duration()
                }
                val action: @Composable () -> Unit = {
                    if (selected != null) {
                        Checkbox(
                            checked = selected,
                            onCheckedChange = onSelectedChange,
                            colors = CheckboxDefaults.colors(
                                checkedColor = AuraPalette.Teal,
                                uncheckedColor = AuraPalette.OnGroundDisabled,
                                checkmarkColor = AuraPalette.OnAccent,
                            ),
                        )
                    } else if (onMenuClick != null) {
                        AuraIconButton(
                            icon = AuraIcons.More,
                            contentDescription = menuContentDescription,
                            onClick = onMenuClick,
                            size = 18.dp,
                            tint = AuraPalette.OnGroundDisabled,
                        )
                    }
                }
                if (columnsLayout) {
                    // Fixed-width slots: what this row shows must never move the columns (AuraTrackTrailingSlots).
                    AuraTrackTrailingSlots(state = state, action = action)
                } else if (quietBadges) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(7.dp),
                    ) {
                        Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                                marks()
                            }
                            if (showQualityBadge) {
                                AuraQualityBadge(format = format, quiet = true)
                            }
                        }
                        duration()
                        action()
                    }
                } else {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(7.dp),
                    ) {
                        state()
                        action()
                    }
                }
            },
        )
        }
    }

    // Row 1302: the row's place in its page's entrance (a no-op outside one).
    val entering = modifier.auraStaggerIn()
    if (swipeMediaItem != null) {
        AuraSwipeSongBox(mediaItem = swipeMediaItem, modifier = entering) { row() }
    } else {
        Box(entering.fillMaxWidth()) { row() }
    }
}

/**
 * How many 4-row pages [AuraSongPages] shows side by side: as many as fit at [AURA_SONG_PAGE_MIN_WIDTH] each, never more than
 * three, never more than there are pages. A phone and a fold under twice that width keep the one page they always had. Pure.
 */
internal fun auraSongPagesPerView(availableWidth: Dp, pageCount: Int): Int =
    (availableWidth / AURA_SONG_PAGE_MIN_WIDTH).toInt().coerceIn(1, 3).coerceAtMost(pageCount.coerceAtLeast(1))

internal val AURA_SONG_PAGE_MIN_WIDTH = 400.dp

/** Apple Music song pages: 4 full rows, swipe L–R, next page peeks so the user knows to scroll. */
internal const val AuraSongPageSize = 4
private val AuraSongPagePeek = 64.dp
private val AuraSongPageGap = 12.dp
private val AuraSongRowSlot = 66.dp
/** [AuraSongRowSlot] minus the row's two text lines at 100 % ([AuraType.RowTitle] 20 sp + [AuraType.RowSubtitle] 18 sp). */
private val AuraSongRowTextPad = 28.dp
private val AuraSongDividerInset = 50.dp + AuraSpacing.RowInner

/**
 * Row 1678 (fresh review): the ids of the rows an Inicio shelf of song pages shows, for a caller that cannot pass [AuraSongPages]'s
 * `seenIds` (the grouped shelves). Null elsewhere.
 */
internal val LocalAuraSongPagesSeenIds = androidx.compose.runtime.compositionLocalOf<List<String>?> { null }

@Composable
fun AuraSongPages(
    itemCount: Int,
    modifier: Modifier = Modifier,
    /** Row 1678 (fresh review): on Inicio, the id of each row (index-aligned), so only the pages on screen count as shown. */
    seenIds: List<String>? = null,
    itemContent: @Composable (index: Int) -> Unit,
) {
    if (itemCount <= 0) return
    val rowIds = seenIds ?: LocalAuraSongPagesSeenIds.current
    // Row 1031: the new design's Inicio lays its songs out as BitChord's Recents (columns of four, 26 dp under them).
    // Row 1107 (owner 2026-12-12, «C · Revista»): on a phone each column of four is one glass group.
    if (LocalAuraBitChordHome.current) {
        AuraBitChordSongColumns(
            itemCount = itemCount,
            modifier = modifier.padding(bottom = AURA_BITCHORD_SHELF_BOTTOM),
            glass = auraBitChordHomePhone(),
            seenIds = rowIds,
            itemContent = itemContent,
        )
        return
    }
    val pageCount = (itemCount + AuraSongPageSize - 1) / AuraSongPageSize
    // Row 870 (large font): a fixed 66 dp slot clipped the artist line; the slot now grows with the two text lines.
    val rowSlot = with(LocalDensity.current) {
        maxOf(AuraSongRowSlot, AuraType.RowTitle.lineHeight.toDp() + AuraType.RowSubtitle.lineHeight.toDp() + AuraSongRowTextPad)
    }
    val pageHeight = rowSlot * AuraSongPageSize
    // Row 1133: on a wide pane of the new design, the sizing rule's song columns (2 or 3); null = as before.
    val wideColumns = auraWideSizingBand()?.songColumns
    BoxWithConstraints(modifier = modifier.fillMaxWidth()) {
        // Row 522 (owner 2026-10-29, Galaxy Tab S12 Ultra): one page took the whole width and the next one only peeked at
        // the far right edge, so a tablet showed four rows of songs lost in an empty strip. A wide pane now shows several
        // pages side by side; a phone (under two pages' width) is the single page with the peek it always had.
        val perView = wideColumns?.coerceAtMost(pageCount) ?: auraSongPagesPerView(maxWidth, pageCount)
        val scrolls = pageCount > perView
        val peek = if (scrolls) AuraSongPagePeek else AuraSpacing.Gutter
        val pageWidth = (maxWidth - AuraSpacing.Gutter - peek - AuraSongPageGap * (perView - 1)) / perView
        val (listState, fling) = rememberAuraShelfFlingBehavior()
        // Row 1678 (fresh review): on Inicio, the rows of the pages at least half on screen count as shown (no-op elsewhere).
        val seen = if (rowIds == null) Modifier else rememberAuraHomeSeen(rowIds, { listState.isScrollInProgress }) {
            iad1tya.echo.music.reco.HomeImpressions.pageIds(rowIds, listState.auraSeenIndexes(), AuraSongPageSize)
        }
        LazyRow(
            state = listState,
            flingBehavior = fling,
            userScrollEnabled = scrolls,
            contentPadding = PaddingValues(
                start = AuraSpacing.Gutter,
                end = AuraSpacing.Gutter,
            ),
            horizontalArrangement = Arrangement.spacedBy(AuraSongPageGap),
            modifier = Modifier
                .then(seen)
                .fillMaxWidth()
                .height(pageHeight + AuraSpacing.SectionGap)
                .padding(top = AuraSpacing.SectionGap)
                .passVerticalToParent(listState)
                .tvFocusRestorer(),
        ) {
            items(
                count = pageCount,
                key = { page -> "aura_song_page_$page" },
            ) { page ->
                val start = page * AuraSongPageSize
                val end = minOf(start + AuraSongPageSize, itemCount)
                Column(
                    modifier = Modifier
                        .width(pageWidth)
                        .height(pageHeight),
                ) {
                    for (i in start until end) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(rowSlot),
                        ) {
                            Box(
                                contentAlignment = Alignment.CenterStart,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .weight(1f),
                            ) {
                                itemContent(i)
                            }
                            if (i < end - 1) {
                                AuraDivider(Modifier.padding(start = AuraSongDividerInset))
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * Vertical Apple Music track list: every song on its own renglón, hairline between rows, full
 * content stacked downward (no side pager). Used by álbum / EP / single / playlist.
 */
internal val AuraAppleCoverDividerInset = 50.dp + AuraSpacing.RowInner

/**
 * Row 957 (owner 2026-12-05: the videos of a list, alone or mixed with songs, «como los muestra Apple Music»): a video's row
 * shows its 16:9 thumbnail as tall as a song's 50 dp cover (the symmetry rule of [auraTypeVisual]), never a full-width poster
 * nor a square crop of YouTube's 4:3 frame (it leaves the frame's black bands at the top and the bottom).
 */
internal val AuraAppleVideoArtworkWidth: Dp = 50.dp * (16f / 9f)

internal fun auraAppleArtworkWidth(isVideo: Boolean): Dp = if (isVideo) AuraAppleVideoArtworkWidth else 50.dp

internal fun auraAppleArtworkRatio(isVideo: Boolean): Float = if (isVideo) 16f / 9f else 1f

/** The hairline starts where the row's text does: after its artwork, or after the [slot] every row of the list reserves. */
internal fun auraAppleDividerInset(isVideo: Boolean, slot: Dp?): Dp = (slot ?: auraAppleArtworkWidth(isVideo)) + AuraSpacing.RowInner

/** In the wide columns of a list with a video, every row keeps a video's width for its artwork, so the columns line up. */
@Composable
internal fun rememberAuraAppleArtworkSlot(listHasVideo: Boolean): Dp? =
    if (rememberAuraTrackColumns() && listHasVideo) AuraAppleVideoArtworkWidth else null

internal val AuraAppleTrackNumberWidth = 32.dp
internal val AuraAppleAlbumDividerInset = AuraAppleTrackNumberWidth + AuraSpacing.RowInner

internal fun auraAppleDurationLabel(durationSeconds: Int?): String? {
    val sec = durationSeconds ?: return null
    if (sec <= 0) return null
    return makeTimeString(sec * 1000L)
}

/** Disc order, even if explicit/video filters hide a neighbour. */
internal fun auraAppleTrackNumber(
    albumOrderIds: List<String>,
    songId: String,
    fallbackIndex: Int,
): Int {
    val original = albumOrderIds.indexOf(songId)
    return if (original >= 0) original + 1 else fallbackIndex + 1
}

@Composable
fun AuraAppleListRowFrame(
    showDivider: Boolean,
    dividerInset: Dp,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    // Row 1030: an album / playlist page of the new design lays its rows on BitChord's grid (its wide columns keep Aura's).
    if (LocalAuraBitChordRelease.current && !rememberAuraTrackColumns()) {
        AuraReleaseRowFrame(
            showDivider = showDivider,
            numbered = dividerInset == AuraAppleAlbumDividerInset,
            modifier = modifier,
            content = content,
        )
        return
    }
    Column(modifier.fillMaxWidth()) {
        Box(
            contentAlignment = Alignment.CenterStart,
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = AuraSongRowSlot)
                .padding(horizontal = AuraSpacing.Gutter),
        ) {
            content()
        }
        if (showDivider) {
            AuraDivider(
                Modifier.padding(
                    start = AuraSpacing.Gutter + dividerInset,
                    end = AuraSpacing.Gutter,
                ),
                color = AuraPalette.ArtworkEdge,
            )
        }
    }
}

/**
 * Apple Music album / EP / single row: track number (or playing bars), title, duration.
 * The album cover is already in the hero — repeating it on every track is the old list, not Apple.
 */
@Composable
fun AuraAlbumTrackRow(
    trackNumber: Int,
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    isActive: Boolean = false,
    isPlaying: Boolean = false,
    liked: Boolean = false,
    explicit: Boolean = false,
    downloadId: String? = null,
    playedInShuffle: Boolean = false,
    durationSeconds: Int? = null,
    selected: Boolean? = null,
    onSelectedChange: ((Boolean) -> Unit)? = null,
    onClick: (() -> Unit)? = null,
    onLongClick: (() -> Unit)? = null,
    onMenuClick: (() -> Unit)? = null,
    menuContentDescription: String = title,
    contentDescription: String? = title,
    /** Wide columns only: genre of this song (null = unknown, the cell stays empty). */
    genre: String? = null,
    /** Wide columns only: the album has at least one known genre, so the genre cell is reserved on every row. */
    showGenreColumn: Boolean = false,
) {
    val playedCheck = playedInShuffle && !isActive
    val durationLabel = auraAppleDurationLabel(durationSeconds)
    val columnsLayout = rememberAuraTrackColumns()
    if (LocalAuraBitChordRelease.current && !columnsLayout) {
        // Row 1030: BitChord's numbered track row on the new design's album page.
        AuraBitChordTrackRow(
            title = title,
            subtitle = subtitle,
            number = trackNumber,
            isActive = isActive,
            isPlaying = isPlaying,
            dimmed = playedCheck,
            playedCheck = playedCheck,
            liked = liked,
            explicit = explicit,
            downloadId = downloadId,
            durationLabel = durationLabel,
            selected = selected,
            onSelectedChange = onSelectedChange,
            onClick = onClick,
            onLongClick = onLongClick,
            onMenuClick = onMenuClick,
            menuContentDescription = menuContentDescription,
            // Row 1302: the row's place in its page's entrance (a no-op outside one).
            modifier = modifier.auraStaggerIn(),
        )
        return
    }
    AuraRow(
        title = title,
        subtitle = subtitle,
        highlighted = isActive,
        dimmed = playedCheck,
        contentDescription = contentDescription,
        explicit = explicit,
        columns = if (columnsLayout) {
            { titleColor, subtitleColor ->
                AuraTrackColumns(
                    title = title,
                    titleColor = titleColor,
                    subtitleColor = subtitleColor,
                    titleMaxLines = 1,
                    explicit = explicit,
                    artist = subtitle,
                    genre = genre,
                    showGenreColumn = showGenreColumn,
                    durationLabel = durationLabel,
                )
            }
        } else null,
        onClick = onClick,
        onLongClick = onLongClick,
        leading = {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier.width(AuraAppleTrackNumberWidth),
            ) {
                if (isActive) {
                    AuraPlayingBars(isPlaying = isPlaying)
                } else {
                    Text(
                        text = trackNumber.toString(),
                        style = AuraType.RowSubtitle,
                        color = AuraPalette.OnGroundMuted,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        },
        trailing = {
            val state: @Composable RowScope.() -> Unit = {
                if (playedCheck) {
                    AuraIconGlyph(
                        icon = AuraIcons.Check,
                        contentDescription = stringResource(R.string.cd_shuffle_already_played),
                        size = 16.dp,
                        tint = AuraPalette.Teal,
                    )
                }
                if (liked) {
                    AuraIconGlyph(
                        icon = AuraIcons.HeartFilled,
                        contentDescription = null,
                        size = 15.dp,
                        tint = AuraPalette.Teal,
                    )
                }
                if (downloadId != null) {
                    AuraDownloadTick(songId = downloadId)
                }
                if (!durationLabel.isNullOrBlank() && !columnsLayout) {
                    AuraTechnicalText(
                        text = durationLabel,
                        color = AuraPalette.OnGroundFaint,
                        style = AuraType.RowSubtitle,
                    )
                }
            }
            val action: @Composable () -> Unit = {
                if (selected != null) {
                    Checkbox(
                        checked = selected,
                        onCheckedChange = onSelectedChange,
                        colors = CheckboxDefaults.colors(
                            checkedColor = AuraPalette.Teal,
                            uncheckedColor = AuraPalette.OnGroundDisabled,
                            checkmarkColor = AuraPalette.OnAccent,
                        ),
                    )
                } else if (onMenuClick != null) {
                    AuraIconButton(
                        icon = AuraIcons.More,
                        contentDescription = menuContentDescription,
                        onClick = onMenuClick,
                        size = 18.dp,
                        tint = AuraPalette.OnGroundDisabled,
                    )
                }
            }
            if (columnsLayout) {
                // Fixed-width slots: what this row shows must never move the columns (AuraTrackTrailingSlots).
                AuraTrackTrailingSlots(state = state, action = action)
            } else {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(7.dp),
                ) {
                    state()
                    action()
                }
            }
        },
        modifier = modifier.auraStaggerIn(),
    )
}

// ── Empty state ───────────────────────────────────────────────────────────────────────────────────

/**
 * The new UI's empty placeholder. [actionLabel] + [onAction] (P22A, row 732) add ONE next step drawn as the same selected
 * chip the Artistas tab uses for «Sincronizar»; callers pass only actions that already exist elsewhere in the app.
 */
@Composable
fun AuraEmpty(
    text: String,
    modifier: Modifier = Modifier,
    secondary: String? = null,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp),
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = AuraSpacing.Gutter, vertical = 48.dp),
    ) {
        Text(
            text = text,
            style = AuraType.RowTitle,
            color = AuraPalette.OnGroundMuted,
            textAlign = TextAlign.Center,
            maxLines = 3,
            overflow = AuraDefaultOverflow,
        )
        if (secondary != null) {
            Text(
                text = secondary,
                style = AuraType.RowSubtitle,
                color = AuraPalette.OnGroundGhost,
                textAlign = TextAlign.Center,
                maxLines = 3,
                overflow = AuraDefaultOverflow,
            )
        }
        if (actionLabel != null && onAction != null) {
            AuraChip(
                text = actionLabel,
                selected = true,
                onClick = onAction,
                modifier = Modifier.padding(top = 6.dp),
            )
        }
    }
}

// ── Swipe actions ─────────────────────────────────────────────────────────────────────────────────

/**
 * Swipe right = "Reproducir a continuación", swipe left = "Añadir a la cola".
 *
 * **Preference-gated, exactly as today.** The classic rows wrap themselves in `SwipeToSongBox` only
 * when [SwipeToSongKey] is on (default OFF, toggled from Ajustes › Apariencia); this wrapper reads the
 * SAME key and is inert when it is off. The threshold is 100 dp (the classic 300 px at xxhdpi, now the
 * same finger distance on every screen density); the two actions
 * (`playerConnection.playNext` / `addToQueue`) and the two toasts (`R.string.play_next` /
 * `R.string.add_to_queue`) are the classic ones — only the drawn background is re-skinned, because
 * `SwipeToSongBox` paints `MaterialTheme.colorScheme.surface` behind the row, which would put an
 * opaque Material rectangle on top of the ambient bloom.
 */
@Composable
fun AuraSwipeSongBox(
    mediaItem: MediaItem,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    content: @Composable BoxScope.() -> Unit,
) {
    val swipeEnabled = (LocalAuraSwipeToSong.current ?: rememberPreference(SwipeToSongKey, defaultValue = false)).value
    if (!enabled || !swipeEnabled) {
        Box(modifier = modifier.fillMaxWidth(), content = content)
        return
    }

    val context = LocalContext.current
    val player = LocalPlayerConnection.current
    val scope = rememberCoroutineScope()
    val offset = remember { mutableFloatStateOf(0f) }
    val threshold = with(LocalDensity.current) { 100.dp.toPx() }

    val dragState = rememberDraggableState { delta ->
        offset.floatValue = (offset.floatValue + delta).coerceIn(-threshold, threshold)
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .draggable(
                orientation = Orientation.Horizontal,
                state = dragState,
                onDragStopped = {
                    when {
                        offset.floatValue >= threshold -> {
                            if (player?.shouldBlockPlaybackChanges?.invoke() != true) {
                                player?.playNext(listOf(mediaItem))
                                // Row 809: while another device is controlled, its `queue_ok` confirms instead.
                                if (!iad1tya.echo.music.devicesync.RemotePlayback.active) android.widget.Toast
                                    .makeText(context, R.string.play_next, android.widget.Toast.LENGTH_SHORT)
                                    .show()
                            }
                            auraResetSwipe(offset, scope)
                        }

                        offset.floatValue <= -threshold -> {
                            if (player?.shouldBlockPlaybackChanges?.invoke() != true) {
                                player?.addToQueue(listOf(mediaItem))
                                if (!iad1tya.echo.music.devicesync.RemotePlayback.active) android.widget.Toast
                                    .makeText(context, R.string.add_to_queue, android.widget.Toast.LENGTH_SHORT)
                                    .show()
                            }
                            auraResetSwipe(offset, scope)
                        }

                        else -> auraResetSwipe(offset, scope)
                    }
                },
            ),
    ) {
        // BOTH action backgrounds are composed, always, and the draw phase decides which one is
        // visible. The previous `if (offset.floatValue != 0f)` read the drag offset in COMPOSITION, so
        // this whole composable — [content] included — recomposed on every frame of the drag and on
        // every frame of the return animation. Neither box below carries a gesture modifier, so
        // neither can consume a pointer: the drag stays on the parent and the content box, drawn last,
        // sits on top of them.
        AuraSwipeActionBackground(offset = offset, threshold = threshold, goingRight = true)
        AuraSwipeActionBackground(offset = offset, threshold = threshold, goingRight = false)

        Box(
            modifier = Modifier
                .offset { IntOffset(offset.floatValue.roundToInt(), 0) }
                .fillMaxWidth(),
            content = content,
        )
        AuraSwipeActionLabel(offset, threshold, goingRight = true, icon = AuraIcons.Queue, label = stringResource(R.string.play_next))
        AuraSwipeActionLabel(offset, threshold, goingRight = false, icon = AuraIcons.Plus, label = stringResource(R.string.add_to_queue))
    }
}

/** Same checkpoints as [LibrarySwipeActionsBox] (Items.kt) — kept in sync deliberately. */
private const val AURA_LIKE_THRESHOLD = 200f
private const val AURA_ADD_TO_PLAYLIST_THRESHOLD = 200f

/** Same purpose as [librarySwipeZoneOf] (Items.kt) — which zone [offset] is in, to detect a crossing. */
private fun auraLibrarySwipeZoneOf(offset: Float): Int = when {
    offset >= AURA_LIKE_THRESHOLD -> 1
    offset <= -AURA_ADD_TO_PLAYLIST_THRESHOLD -> -1
    else -> 0
}

/**
 * Ronda 6 del dueño simplifica de nuevo el diseño (rondas 2/3/5 habían probado variantes con dos
 * paradas en un mismo lado): ahora son dos lados fijos. La derecha SIEMPRE alterna me-gusta/no-me-gusta
 * según el [liked] real de la canción (mismo toggle que el botón de corazón normal — antes el swipe
 * izquierdo llamaba a una función de "mostrar menos esto" que no tocaba el campo `liked`, por eso el
 * corazón nunca se desmarcaba; esa retroalimentación sigue en el menú de tres puntos, no se perdió). La
 * izquierda es fija: "agregar a una playlist".
 */
@Composable
fun AuraLibrarySwipeActionsBox(
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    liked: Boolean,
    onToggleLike: () -> Unit,
    onAddToPlaylist: () -> Unit,
    content: @Composable BoxScope.() -> Unit,
) {
    if (!enabled) {
        Box(modifier = modifier.fillMaxWidth(), content = content)
        return
    }

    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val offset = remember { mutableFloatStateOf(0f) }

    val dragState = rememberDraggableState { delta ->
        // Ronda 5 (premium UX, dueño): mismo patrón que LibrarySwipeActionsBox (Items.kt) — un toque
        // de vibración en cada cruce de zona, comparando antes/después dentro de la misma llamada.
        val previousZone = auraLibrarySwipeZoneOf(offset.floatValue)
        offset.floatValue =
            (offset.floatValue + delta).coerceIn(-AURA_ADD_TO_PLAYLIST_THRESHOLD, AURA_LIKE_THRESHOLD)
        if (auraLibrarySwipeZoneOf(offset.floatValue) != previousZone) {
            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
        }
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .draggable(
                orientation = Orientation.Horizontal,
                state = dragState,
                onDragStopped = {
                    when {
                        offset.floatValue >= AURA_LIKE_THRESHOLD -> {
                            val wasLiked = liked
                            onToggleLike()
                            if (!wasLiked) {
                                android.widget.Toast
                                    .makeText(context, R.string.song_liked_toast, android.widget.Toast.LENGTH_SHORT)
                                    .show()
                            }
                            auraResetSwipe(offset, scope)
                        }

                        offset.floatValue <= -AURA_ADD_TO_PLAYLIST_THRESHOLD -> {
                            onAddToPlaylist()
                            auraResetSwipe(offset, scope)
                        }

                        else -> auraResetSwipe(offset, scope)
                    }
                },
            ),
    ) {
        AuraSwipeActionBackground(
            offset = offset,
            threshold = AURA_LIKE_THRESHOLD,
            goingRight = true,
            icon = if (liked) AuraIcons.ThumbDown else AuraIcons.HeartFilled,
        )
        AuraSwipeActionBackground(offset = offset, threshold = AURA_ADD_TO_PLAYLIST_THRESHOLD, goingRight = false, icon = AuraIcons.PlaylistAdd)

        Box(
            modifier = Modifier
                .offset { IntOffset(offset.floatValue.roundToInt(), 0) }
                .fillMaxWidth(),
            content = content,
        )
        AuraSwipeActionLabel(
            offset = offset,
            threshold = AURA_LIKE_THRESHOLD,
            goingRight = true,
            icon = if (liked) AuraIcons.ThumbDown else AuraIcons.HeartFilled,
            label = stringResource(if (liked) R.string.action_remove_like else R.string.action_like),
        )
        AuraSwipeActionLabel(
            offset = offset,
            threshold = AURA_ADD_TO_PLAYLIST_THRESHOLD,
            goingRight = false,
            icon = AuraIcons.PlaylistAdd,
            label = stringResource(R.string.add_to_playlist),
        )
    }
}

/**
 * Registry row 806 (owner decision H1): what the swipe will do, in words AND icon, while the row moves — each screen
 * keeps its own meanings. Drawn OVER the row, centred: the strip the row uncovers is only the threshold wide, too
 * narrow for «Reproducir a continuación». Same draw-phase discipline as [AuraSwipeActionBackground] (the offset and
 * the ground are read only inside `graphicsLayer` / `drawBehind`, so a drag never recomposes), and no gesture
 * modifier, so it can never take the drag from the parent.
 */
@Composable
private fun BoxScope.AuraSwipeActionLabel(
    offset: MutableFloatState,
    threshold: Float,
    goingRight: Boolean,
    icon: ImageVector,
    label: String,
) {
    Row(
        modifier = Modifier
            .align(Alignment.Center)
            // Composed (invisible) on every row at rest: TalkBack must not read both actions on each song.
            .clearAndSetSemantics {}
            .graphicsLayer {
                val value = offset.floatValue
                val matches = if (goingRight) value > 0f else value < 0f
                alpha = if (matches) (abs(value) / (threshold * 0.5f)).coerceIn(0f, 1f) else 0f
                shape = AuraShapes.Pill
                clip = true
            }
            .drawBehind { drawRect(AuraPalette.Ground) }
            .background(if (goingRight) AuraPalette.NowPlayingFill else AuraPalette.BetaFill)
            .padding(horizontal = 14.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        AuraIconGlyph(
            icon = icon,
            contentDescription = null,
            size = 18.dp,
            tint = if (goingRight) AuraPalette.Teal else AuraPalette.Violet,
        )
        Text(
            text = label,
            style = AuraType.Chip,
            color = AuraPalette.OnGround,
            maxLines = 1,
            overflow = AuraDefaultOverflow,
        )
    }
}

/**
 * One of the two swipe backgrounds. Its opacity is a function of the live drag offset, evaluated
 * inside `graphicsLayer` — the draw phase — so it never recomposes and never invalidates layout. A
 * fully transparent layer is not drawn at all, which is the state of both boxes at rest.
 *
 * When [altIcon] is given, BOTH icons are always composed and each one's own `graphicsLayer` alpha
 * decides which is visible — a draw-phase crossfade as [offset] crosses [altIconThreshold], same
 * discipline as the two backgrounds themselves: no composition-time read of the drag offset anywhere.
 */
@Composable
private fun BoxScope.AuraSwipeActionBackground(
    offset: MutableFloatState,
    threshold: Float,
    goingRight: Boolean,
    icon: ImageVector = if (goingRight) AuraIcons.Queue else AuraIcons.Plus,
    altIcon: ImageVector? = null,
    altIconThreshold: Float = threshold,
) {
    Box(
        modifier = Modifier
            .matchParentSize()
            .graphicsLayer {
                val value = offset.floatValue
                val matches = if (goingRight) value > 0f else value < 0f
                alpha = if (matches) (abs(value) / (threshold * 0.5f)).coerceIn(0f, 1f) else 0f
            }
            .clip(AuraShapes.Highlight)
            .background(if (goingRight) AuraPalette.NowPlayingFill else AuraPalette.BetaFill),
        contentAlignment = if (goingRight) Alignment.CenterStart else Alignment.CenterEnd,
    ) {
        AuraIconGlyph(
            icon = icon,
            contentDescription = null,
            size = 22.dp,
            tint = if (goingRight) AuraPalette.Teal else AuraPalette.Violet,
            modifier = Modifier
                .padding(horizontal = 24.dp)
                .graphicsLayer {
                    alpha = if (altIcon == null || abs(offset.floatValue) < altIconThreshold) 0.9f else 0f
                },
        )
        if (altIcon != null) {
            AuraIconGlyph(
                icon = altIcon,
                contentDescription = null,
                size = 22.dp,
                tint = if (goingRight) AuraPalette.Teal else AuraPalette.Violet,
                modifier = Modifier
                    .padding(horizontal = 24.dp)
                    .graphicsLayer {
                        alpha = if (abs(offset.floatValue) >= altIconThreshold) 0.9f else 0f
                    },
            )
        }
    }
}

/**
 * Returns the row to rest. A spring from [AuraMotion], not a `tween` — the redesign speaks one motion
 * dialect and a linear/eased 300 ms return was the only curve left outside it.
 */
private fun auraResetSwipe(offset: MutableState<Float>, scope: CoroutineScope) {
    scope.launch {
        animate(
            initialValue = offset.value,
            targetValue = 0f,
            animationSpec = AuraMotion.float,
        ) { value, _ -> offset.value = value }
    }
}

// ── Internals ─────────────────────────────────────────────────────────────────────────────────────

/** Mirrors `AuraPrimitives`' private clickable so the content primitives announce themselves too. */
internal fun Modifier.auraClickableInternal(
    onClick: () -> Unit,
    enabled: Boolean = true,
    contentDescription: String? = null,
): Modifier = this.clickable(
    enabled = enabled,
    onClickLabel = contentDescription,
    role = Role.Button,
    onClick = onClick,
)
