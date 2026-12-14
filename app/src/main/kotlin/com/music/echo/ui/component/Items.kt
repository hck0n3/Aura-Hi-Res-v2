

package iad1tya.echo.music.ui.component

import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandIn
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkOut
import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.BoxWithConstraintsScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.foundation.border
import androidx.compose.ui.unit.sp
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import androidx.media3.common.MediaItem
import androidx.media3.exoplayer.offline.Download
import androidx.media3.exoplayer.offline.Download.STATE_COMPLETED
import androidx.media3.exoplayer.offline.Download.STATE_DOWNLOADING
import androidx.media3.exoplayer.offline.Download.STATE_QUEUED
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import com.music.innertube.YouTube
import com.music.innertube.models.AlbumItem
import com.music.innertube.models.ArtistItem
import com.music.innertube.models.PlaylistItem
import com.music.innertube.models.SongItem
import com.music.innertube.models.YTItem
import iad1tya.echo.music.LocalDatabase
import iad1tya.echo.music.LocalDownloadUtil
import iad1tya.echo.music.LocalPlayerConnection
import iad1tya.echo.music.R
import iad1tya.echo.music.constants.CropAlbumArtKey
import iad1tya.echo.music.constants.GridItemSize
import iad1tya.echo.music.constants.GridItemsSizeKey
import iad1tya.echo.music.constants.GridThumbnailHeight
import iad1tya.echo.music.constants.ListItemHeight
import iad1tya.echo.music.constants.ListThumbnailSize
import iad1tya.echo.music.constants.SmallGridThumbnailHeight
import iad1tya.echo.music.constants.SwipeToSongKey
import iad1tya.echo.music.constants.ThumbnailCornerRadius
import iad1tya.echo.music.db.entities.Album
import iad1tya.echo.music.db.entities.Playlist
import iad1tya.echo.music.db.entities.Song
import iad1tya.echo.music.extensions.toMediaItem
import iad1tya.echo.music.playback.ShuffleContexts
import iad1tya.echo.music.playback.queues.LocalAlbumRadio
import iad1tya.echo.music.ui.newui.AuraIcons
import iad1tya.echo.music.ui.newui.AuraInternetProof
import iad1tya.echo.music.ui.newui.AuraPalette
import iad1tya.echo.music.ui.newui.AuraQualityBadge
import iad1tya.echo.music.ui.newui.AuraShapes
import iad1tya.echo.music.ui.newui.auraArtworkEdge
import iad1tya.echo.music.ui.newui.auraListArt
import iad1tya.echo.music.ui.newui.auraListArtOver
import iad1tya.echo.music.ui.newui.auraListArtShown
import iad1tya.echo.music.ui.newui.auraListArtStored
import iad1tya.echo.music.ui.newui.rememberAuraListArtWhole
import iad1tya.echo.music.ui.newui.auraSpotifyMosaicFirst
import iad1tya.echo.music.ui.newui.AuraType
import iad1tya.echo.music.ui.newui.LocalAuraFloatingChrome
import iad1tya.echo.music.ui.utils.resize
import iad1tya.echo.music.ui.utils.tvFocusable
import iad1tya.echo.music.ui.utils.tvFocusableItem
import iad1tya.echo.music.utils.isLocalMediaId
import iad1tya.echo.music.utils.joinByBullet
import iad1tya.echo.music.utils.makeTimeString
import iad1tya.echo.music.utils.rememberEnumPreference
import iad1tya.echo.music.utils.rememberPreference
import iad1tya.echo.music.utils.reportException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt
import iad1tya.echo.music.utils.ActionId
import iad1tya.echo.music.utils.ActionLog

const val ActiveBoxAlpha = 0.6f

// ── The Aura skin for every row and card ──────────────────────────────────────────────────────────
//
// This file is the single owner of every song / album / artist / playlist row and card in the app:
// 56 call sites across 27 screen files (search, álbum, artista, historial, sin conexión, every
// Biblioteca sub-screen, every playlist screen, the menus…). Restyling HERE is what makes those
// screens adopt the redesign without rewriting them; `Library.kt` is only a set of wrappers that
// delegate straight into these composables, so it comes along for free.
//
// The rules this seam exists to keep:
//  · ONE resolution point. [rememberAuraItemSkin] is read exactly once per row / per card, published
//    down through [LocalAuraItemSkin], and every downstream piece (the thumbnail's corner radius, the
//    badges, the `Icon.*` glyphs — including the badge lambdas the 27 screens pass in themselves)
//    reads it for free. Resolving it again in each helper would add work per glyph.
//  · The redesign is a DARK design (AuraPalette has no light variant, and all six rebuilt screens
//    paint `AuraPalette.Ground`). These rows, unlike those screens, are drawn on whatever background
//    their host screen has. So the skin resolves its ink against the ambient surface: on a dark
//    ground it is the render's `#EAF2FF` / teal; on a light one it keeps Material's ink and only the
//    type, the rhythm and the corner radii change. Painting `OnGround` unconditionally would have put
//    near-white text on a near-white surface for anyone running the beta in light mode.

/**
 * Everything the row needs, resolved once. [inRow] is true inside a [ListItem] / [GridItem] and false
 * for a thumbnail composed on its own (the ⋯ menu headers), which keeps the caller's shape and no cover
 * hairline; [darkGround] says whether the ambient surface can carry the render's own palette.
 */
@Immutable
data class AuraItemSkin(
    val inRow: Boolean = false,
    val darkGround: Boolean = false,
    /** Row/card title ink. */
    val ink: Color = Color.Unspecified,
    /** Subtitle / secondary ink. */
    val inkMuted: Color = Color.Unspecified,
    /** Teal on a dark ground, the theme's primary on a light one. Badges, ticks, active markers. */
    val accent: Color = Color.Unspecified,
    /**
     * Resting row fill. The render's list is a FLAT sheet, so this is the SCREEN's own surface rather
     * than a per-row card — but it is still OPAQUE, never transparent: a
     * see-through row shows the list underneath it while it is being dragged in a playlist, and shows
     * the sheet behind it in the queue.
     */
    val fill: Color = Color.Transparent,
    /**
     * "SONANDO" row fill + hairline — the render's `rgba(63,231,206,.10)` / `.25`, already composited
     * over [fill] so the wash stays opaque.
     */
    val activeFill: Color = Color.Transparent,
    val activeLine: Color = Color.Transparent,
    /** Multi-select highlight, likewise composited. */
    val selectedFill: Color = Color.Transparent,
)

/** The default of [LocalAuraItemSkin]: what a thumbnail composed outside a row reads ([inRow] false). */
private val OutsideRowItemSkin = AuraItemSkin()

/**
 * The skin in force for the current row / card. Provided by [ListItem] and [GridItem]; outside them a
 * thumbnail keeps the shape its caller asked for (see [OutsideRowItemSkin]).
 */
val LocalAuraItemSkin = staticCompositionLocalOf { OutsideRowItemSkin }

/**
 * Resolves the skin, once per row instead of once per glyph.
 */
@Composable
fun rememberAuraItemSkin(): AuraItemSkin {
    val floating = LocalAuraFloatingChrome.current
    val surface = MaterialTheme.colorScheme.surface
    val onSurface = MaterialTheme.colorScheme.onSurface
    val onSurfaceVariant = MaterialTheme.colorScheme.onSurfaceVariant
    val primary = MaterialTheme.colorScheme.primary
    return remember(floating, surface, onSurface, onSurfaceVariant, primary) {
        val darkGround = surface.luminance() < 0.4f
        val wash = if (darkGround) AuraPalette.Teal else primary
        // Inside frost dialogs/sheets the plate IS the surface — opaque Ground row cards would
        // erase the translucency the owner asked for. Screens keep opaque [surface] (drag safety).
        val resting = if (floating) Color.Transparent else surface
        val washBase = if (floating) Color.Transparent else surface
        AuraItemSkin(
            inRow = true,
            darkGround = darkGround,
            ink = if (darkGround) AuraPalette.OnGround else onSurface,
            inkMuted = if (darkGround) AuraPalette.OnGroundMuted else onSurfaceVariant,
            accent = wash,
            fill = resting,
            activeFill = if (floating) wash.copy(alpha = 0.14f)
            else wash.copy(alpha = 0.10f).compositeOver(washBase),
            activeLine = wash.copy(alpha = 0.25f),
            selectedFill = if (floating) wash.copy(alpha = 0.22f)
            else wash.copy(alpha = 0.22f).compositeOver(washBase),
        )
    }
}

/**
 * The artwork corner radius of the redesign (`border-radius:8px` in the render, ×1.4 = 11 dp), applied
 * to whatever [shape] the caller asked for — except a circle, which is an ARTIST avatar and must stay
 * one. Outside a row ([AuraItemSkin.inRow] false) the caller's shape is returned untouched.
 */
private fun AuraItemSkin.thumbnailShape(shape: Shape): Shape =
    if (inRow && shape != CircleShape) AuraShapes.Artwork else shape

@Composable
fun currentGridThumbnailHeight(): Dp {
    val gridItemSize by rememberEnumPreference(GridItemsSizeKey, GridItemSize.BIG)
    return if (gridItemSize == GridItemSize.BIG) GridThumbnailHeight else SmallGridThumbnailHeight
}


/**
 * The universal list row. **Not `inline`** — it has to publish [LocalAuraItemSkin] to its own slots
 * (`thumbnailContent`, `subtitle`, `trailingContent`), and an inline function cannot invoke its inline
 * lambda parameters from inside `CompositionLocalProvider`'s lambda. Dropping `inline` gives the row a
 * restart scope of its own; it changes nothing that is drawn.
 */
@Composable
fun ListItem(
    modifier: Modifier = Modifier,
    title: String,
    subtitle: (@Composable RowScope.() -> Unit)? = null,
    thumbnailContent: @Composable () -> Unit,
    trailingContent: @Composable RowScope.() -> Unit = {},
    isSelected: Boolean? = false,
    isActive: Boolean = false,
    isAvailable: Boolean = true,
    shape: Shape = RectangleShape,
    drawHighlight: Boolean = true,
    horizontalPadding: Dp = 16.dp,
) {
    val skin = rememberAuraItemSkin()
    // The render's sounding row is a rounded 10 px card (×1.4 = `AuraShapes.Highlight`). Only the
    // DEFAULT `RectangleShape` is upgraded: a caller that asked for a shape of its own (the grouped
    // playlist cards) chose it deliberately and keeps it.
    val rowShape = if (shape == RectangleShape) AuraShapes.Highlight else shape
    val sizing = LocalListItemSizing.current
    CompositionLocalProvider(LocalAuraItemSkin provides skin) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            // TV/car: a white focus ring wraps the caller's own clickable (placed outermost so onFocusChanged
            // observes it) so the D-pad user can see which row is selected. No-op + zero overhead off-TV.
            modifier = Modifier
                .tvFocusableItem(iad1tya.echo.music.ui.utils.rememberIsTvOrCar())
                .then(modifier)
                .padding(vertical = 2.dp)
                .then(
                    if (sizing.fixedHeight) Modifier.height(sizing.minHeight)
                    else Modifier.heightIn(min = sizing.minHeight)
                )
                .padding(horizontal = horizontalPadding)
                .clip(rowShape)
                .background(
                    // The render's list is a FLAT sheet — the resting row takes the screen's own surface —
                    // with the sounding row lifted by the "SONANDO" teal wash.
                    color = when {
                        isActive -> skin.activeFill
                        isSelected == true && drawHighlight -> skin.selectedFill
                        else -> skin.fill
                    }
                )
                .then(
                    if (isActive) Modifier.border(1.dp, skin.activeLine, rowShape)
                    else Modifier
                )
        ) {
            Box(
                modifier = Modifier.padding(start = 12.dp, top = 6.dp, end = 6.dp, bottom = 6.dp),
                contentAlignment = Alignment.Center
            ) {
                thumbnailContent()
                if (!isAvailable) {
                    Box(
                        modifier = Modifier
                            .size(ListThumbnailSize)
                            .align(Alignment.Center)
                            .background(
                                Color.Black.copy(alpha = 0.25f),
                                skin.thumbnailShape(RoundedCornerShape(ThumbnailCornerRadius))
                            )
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.offline),
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier
                                .size(ListThumbnailSize / 2)
                                .align(Alignment.Center)
                                .graphicsLayer { alpha = 1f }
                        )
                    }
                }
            }
            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(horizontal = 6.dp)
            ) {
                Text(
                    text = title,
                    style = AuraType.RowTitle,
                    color = skin.ink,
                    fontWeight = null,
                    maxLines = sizing.titleLines,
                    overflow = TextOverflow.Ellipsis
                )

                if (subtitle != null) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        subtitle()
                    }
                }
            }

            trailingContent()
        }
    }
}

@Composable
fun ListItem(
    modifier: Modifier = Modifier,
    title: String,
    subtitle: AnnotatedString?,
    badges: @Composable RowScope.() -> Unit = {},
    thumbnailContent: @Composable () -> Unit,
    trailingContent: @Composable RowScope.() -> Unit = {},
    isSelected: Boolean? = false,
    isActive: Boolean = false,
    shape: Shape = RectangleShape,
    drawHighlight: Boolean = true,
    horizontalPadding: Dp = 16.dp,
) = ListItem(
    title = title,
    subtitle = {
        // The render puts the per-row markers at the RIGHT edge ("Calidad a la derecha. Marca de
        // verificación = descargada"), so `badges` is composed in the trailing cluster below instead of
        // ahead of the subtitle. Both lambdas run INSIDE `ListItem`, i.e. inside the skin provider.
        if (subtitle != null) {
            val skin = LocalAuraItemSkin.current
            Text(
                text = subtitle,
                style = AuraType.RowSubtitle,
                color = skin.inkMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    },
    thumbnailContent = thumbnailContent,
    trailingContent = {
        badges()
        trailingContent()
    },
    modifier = modifier,
    isSelected = isSelected,
    isActive = isActive,
    shape = shape,
    drawHighlight = drawHighlight,
    horizontalPadding = horizontalPadding
)


@Composable
fun ListItem(
    modifier: Modifier = Modifier,
    title: String,
    subtitle: String?,
    badges: @Composable RowScope.() -> Unit = {},
    thumbnailContent: @Composable () -> Unit,
    trailingContent: @Composable RowScope.() -> Unit = {},
    isSelected: Boolean? = false,
    isActive: Boolean = false,
    shape: Shape = RectangleShape,
    drawHighlight: Boolean = true,
    horizontalPadding: Dp = 16.dp,
) = ListItem(
    title = title,
    subtitle = {
        // See the AnnotatedString overload above: the badges sit in the trailing cluster, which is
        // where the render draws them.
        if (!subtitle.isNullOrEmpty()) {
            val skin = LocalAuraItemSkin.current
            Text(
                text = subtitle,
                color = skin.inkMuted,
                style = AuraType.RowSubtitle,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    },
    thumbnailContent = thumbnailContent,
    trailingContent = {
        badges()
        trailingContent()
    },
    modifier = modifier,
    isSelected = isSelected,
    isActive = isActive,
    shape = shape,
    drawHighlight = drawHighlight,
    horizontalPadding = horizontalPadding
)

@Composable
fun GridItem(
    modifier: Modifier = Modifier,
    title: @Composable () -> Unit,
    subtitle: @Composable () -> Unit,
    badges: @Composable RowScope.() -> Unit = {},
    thumbnailContent: @Composable BoxWithConstraintsScope.() -> Unit,
    thumbnailRatio: Float = 1f,
    fillMaxWidth: Boolean = false,
    thumbnailHeightOverride: Dp? = null,
) {
    val skin = rememberAuraItemSkin()
    // `GridItemsSizeKey` (Ajustes › Apariencia, GRANDE/PEQUEÑO) still decides the card size on BOTH
    // skins — the redesign restyles the card, it does not take the setting over.
    val gridHeight = thumbnailHeightOverride ?: currentGridThumbnailHeight()
    // TV/car: a focus ring + scale pop wraps the caller's own clickable (placed outermost so onFocusChanged
    // observes it) so the D-pad user sees which card is selected. No-op + zero overhead off-TV.
    val isTvOrCarCard = iad1tya.echo.music.ui.utils.rememberIsTvOrCar()
    CompositionLocalProvider(LocalAuraItemSkin provides skin) {
        Column(
            modifier = Modifier
                .tvFocusable(isTvOrCarCard, RoundedCornerShape(12.dp), scaleFocused = 1.12f)
                .then(
                    if (fillMaxWidth) {
                        modifier
                            .padding(12.dp)
                            .fillMaxWidth()
                    } else {
                        modifier
                            .padding(12.dp)
                            .width(gridHeight * thumbnailRatio)
                    }
                )
        ) {
            BoxWithConstraints(
                contentAlignment = Alignment.Center,
                modifier = if (fillMaxWidth) {
                    Modifier.fillMaxWidth()
                } else {
                    Modifier.height(gridHeight)
                }
                    .aspectRatio(thumbnailRatio)
            ) {
                thumbnailContent()
            }

            // Render: the shelf card leaves 6 px between the cover and its title (×1.4 ≈ 8 dp).
            Spacer(modifier = Modifier.height(8.dp))

            title()

            Row(verticalAlignment = Alignment.CenterVertically) {
                badges()

                subtitle()
            }
        }
    }
}

@Composable
fun GridItem(
    modifier: Modifier = Modifier,
    title: String,
    subtitle: String,
    badges: @Composable RowScope.() -> Unit = {},
    thumbnailContent: @Composable BoxWithConstraintsScope.() -> Unit,
    thumbnailRatio: Float = 1f,
    fillMaxWidth: Boolean = false,
) = GridItem(
    modifier = modifier,
    title = {
        val skin = LocalAuraItemSkin.current
        Text(
            text = title,
            style = AuraType.RowTitle,
            color = skin.ink,
            fontWeight = null,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Start,
            modifier = Modifier.fillMaxWidth()
        )
    },
    subtitle = {
        val skin = LocalAuraItemSkin.current
        Text(
            text = subtitle,
            style = AuraType.RowSubtitle,
            color = skin.inkMuted,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    },
    thumbnailContent = thumbnailContent,
    thumbnailRatio = thumbnailRatio,
    fillMaxWidth = fillMaxWidth
)

@Composable
fun SongListItem(
    song: Song,
    modifier: Modifier = Modifier,
    albumIndex: Int? = null,
    showLikedIcon: Boolean = true,
    showInLibraryIcon: Boolean = false,
    showDownloadIcon: Boolean = true,
    showSize: Boolean = false,
    badges: @Composable RowScope.() -> Unit = {
        // Render, Biblioteca: the bordered LOSSLESS / 320KBPS pill becomes the mono quality badge at the
        // right edge ("24/96" teal for hi-res, "16/44" dimmed). `AuraQualityBadge` is the SAME badge the
        // rebuilt screens already use — it prints only what `FormatEntity` actually knows, so no number
        // is invented. It carries the render's own low-opacity ink, so it is used only where that ink is
        // legible; on a light ground the bordered pill stays.
        val qualitySkin = LocalAuraItemSkin.current
        if (qualitySkin.darkGround) {
            AuraQualityBadge(
                format = song.format,
                modifier = Modifier.padding(end = 4.dp)
            )
        } else {
            val isLossless = song.format?.codecs == "flac"
            val is320 = song.format?.codecs?.contains("mp4a.40.2") == true && song.format.bitrate >= 320000

            if (isLossless) {
                Text(
                    text = "LOSSLESS",
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 1.sp,
                        fontSize = 8.sp
                    ),
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier
                        .padding(end = 4.dp)
                        .border(1.dp, MaterialTheme.colorScheme.primary, RoundedCornerShape(2.dp))
                        .padding(horizontal = 2.dp)
                )
            } else if (is320) {
                Text(
                    text = "320KBPS",
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 1.sp,
                        fontSize = 8.sp
                    ),
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier
                        .padding(end = 4.dp)
                        .border(1.dp, MaterialTheme.colorScheme.primary, RoundedCornerShape(2.dp))
                        .padding(horizontal = 2.dp)
                )
            }
        }

        if (showLikedIcon && song.song.liked) {
            Icon.Favorite()
        }
        if (song.song.explicit) {
            Icon.Explicit()
        }
        if (showInLibraryIcon && song.song.inLibrary != null) {
            Icon.Library()
        }
        if (showDownloadIcon) {
            val download by LocalDownloadUtil.current.getDownload(song.id)
                .collectAsState(initial = null)
            Icon.Download(download?.state, songId = song.id)
        }
    },
    isSelected: Boolean = false,
    isActive: Boolean = false,
    isPlaying: Boolean = false,
    isSwipeable: Boolean = true,
    onSelectionChange: (Boolean) -> Unit = {},
    trailingContent: @Composable RowScope.() -> Unit = {},
    // Apple-Music-style artwork tap (e.g. in-place preview) — null keeps the thumbnail non-clickable.
    onThumbnailClick: (() -> Unit)? = null,
    drawHighlight: Boolean = true,
    shape: Shape = RectangleShape,
    horizontalPadding: Dp = 16.dp,
    // Enhanced Shuffle ("Aleatorio mejorado"): this song already played in the current no-repeat cycle of the
    // active context -> dim the row + show a check, so the user sees at a glance what's already sounded.
    playedInShuffle: Boolean = false,
) {
    val swipeEnabled by rememberPreference(SwipeToSongKey, defaultValue = false)

    val content: @Composable () -> Unit = {
        ListItem(
            title = song.song.title,
            subtitle = joinByBullet(
                song.artists.joinToString { it.name },
                makeTimeString(song.song.duration * 1000L),
                if (showSize && song.format?.contentLength != null) {
                    android.text.format.Formatter.formatFileSize(LocalContext.current, song.format.contentLength)
                } else null
            ),
            badges = badges,
            thumbnailContent = {
                ItemThumbnail(
                    thumbnailUrl = song.song.thumbnailUrl,
                    albumIndex = albumIndex,
                    isSelected = isSelected,
                    isActive = isActive,
                    isPlaying = isPlaying,
                    shape = RoundedCornerShape(ThumbnailCornerRadius),
                    // HALLAZGO-057: local/library VIDEO songs fill the row's square frame
                    // instead of letterboxing their 4:3 thumbnail inside it.
                    fillBleed = song.song.isVideo,
                    modifier = Modifier
                        .size(ListThumbnailSize)
                        .then(
                            if (onThumbnailClick != null) Modifier.clickable(onClick = onThumbnailClick)
                            else Modifier
                        )
                )
            },
            trailingContent = {
                // "Ya reproducida" marker — suppressed on the ACTIVE row: the currently-sounding song is
                // technically in the played-set from its first second, but dimming what's playing looks broken.
                if (playedInShuffle && !isActive) {
                    val shuffleSkin = LocalAuraItemSkin.current
                    androidx.compose.material3.Icon(
                        painter = painterResource(R.drawable.check),
                        contentDescription = "Ya reproducida en aleatorio",
                        tint = shuffleSkin.accent,
                        modifier = Modifier
                            .padding(end = 4.dp)
                            .size(16.dp)
                    )
                }
                trailingContent()
            },
            modifier = if (playedInShuffle && !isActive) modifier.alpha(0.5f) else modifier,
            isSelected = isSelected,
            isActive = isActive,
            shape = shape,
            drawHighlight = drawHighlight,
            horizontalPadding = horizontalPadding
        )
    }

    if (isSwipeable && swipeEnabled) {
        SwipeToSongBox(
            mediaItem = song.toMediaItem(),
            modifier = Modifier.fillMaxWidth()
        ) {
            content()
        }
    } else {
        content()
    }
}

@Composable
fun AlbumGridItem(
    album: Album,
    modifier: Modifier = Modifier,
    coroutineScope: CoroutineScope,
    badges: @Composable RowScope.() -> Unit = {
        val downloadUtil = LocalDownloadUtil.current
        val database = LocalDatabase.current

        val songs by produceState<List<Song>>(initialValue = emptyList(), album.id) {
            withContext(Dispatchers.IO) {
                value = database.albumSongs(album.id).first()
            }
        }

        val allDownloads by downloadUtil.downloads.collectAsState()
        val liveProgress by downloadUtil.liveProgress.collectAsState()

        val downloadState by remember(songs, allDownloads) {
            androidx.compose.runtime.mutableIntStateOf(
                if (songs.isEmpty()) {
                    Download.STATE_STOPPED
                } else {
                    when {
                        songs.all { allDownloads[it.id]?.state == STATE_COMPLETED } -> STATE_COMPLETED
                        songs.any { allDownloads[it.id]?.state in listOf(STATE_QUEUED, STATE_DOWNLOADING) } -> STATE_DOWNLOADING
                        else -> Download.STATE_STOPPED
                    }
                }
            )
        }
        val aggregatePercent = remember(songs, liveProgress, downloadState) {
            if (downloadState != STATE_DOWNLOADING && downloadState != STATE_QUEUED) null
            else {
                val vals = songs.mapNotNull { liveProgress[it.id]?.takeIf { p -> p >= 0f } }
                if (vals.isEmpty()) null else vals.average().toFloat()
            }
        }

        if (album.album.bookmarkedAt != null) {
            Icon.Favorite()
        }
        if (album.album.explicit) {
            Icon.Explicit()
        }
        Icon.Download(downloadState, percent = aggregatePercent)
    },
    isActive: Boolean = false,
    isPlaying: Boolean = false,
    fillMaxWidth: Boolean = false,
    // When true the subtitle shows just the year (used on an artist's own albums grid, where repeating
    // the artist on every card is redundant). Default keeps the artist name everywhere else.
    subtitleYearOnly: Boolean = false,
) = GridItem(
    title = {
        val skin = LocalAuraItemSkin.current
        Text(
            text = album.album.title,
            style = AuraType.RowTitle,
            color = skin.ink,
            fontWeight = null,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.basicMarquee().fillMaxWidth()
        )
    },
    subtitle = {
        val skin = LocalAuraItemSkin.current
        Text(
            text = if (subtitleYearOnly) (album.album.year?.toString() ?: "")
                   else album.artists.joinToString { it.name },
            style = AuraType.RowSubtitle,
            color = skin.inkMuted,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
    },
    badges = badges,
    thumbnailContent = {
        val database = LocalDatabase.current
        val playerConnection = LocalPlayerConnection.current ?: return@GridItem
        val scope = rememberCoroutineScope()

        ItemThumbnail(
            thumbnailUrl = album.album.thumbnailUrl,
            isActive = isActive,
            isPlaying = isPlaying,
            shape = RoundedCornerShape(ThumbnailCornerRadius),
        )

        AlbumPlayButton(
            visible = !isActive,
            onClick = {
                ActionLog.tap(ActionId.ITEM_ALBUM_PLAY)
                scope.launch {
                    val albumWithSongs = withContext(Dispatchers.IO) {
                        database.albumWithSongs(album.id).firstOrNull()
                    }
                    albumWithSongs?.let {
                        // Ronda 10 (dueño: "la cola inteligente me combina generos que ni por cerca"):
                        // sin contextId, hasNextPage() de LocalAlbumRadio nunca cede el control al motor
                        // de contexto/género de MusicService (tryContextRadio/ContextProfile) — sigue
                        // page-ando la radio NATIVA de YouTube indefinidamente, protegida solo por el
                        // carril de una sola canción. La pantalla del álbum ya pasa este mismo contextId
                        // en su propio botón de reproducir; esta tarjeta (Inicio/Biblioteca/Buscar) era
                        // la vía más común que se quedaba afuera.
                        playerConnection.playQueue(
                            LocalAlbumRadio(it, contextId = ShuffleContexts.album(it.album.id)),
                        )
                    }
                }
            }
        )
    },
    fillMaxWidth = fillMaxWidth,
    modifier = modifier
)

@Composable
fun PlaylistListItem(
    playlist: Playlist,
    modifier: Modifier = Modifier,
    autoPlaylist: Boolean = false,
    badges: @Composable RowScope.() -> Unit = {
        val downloadUtil = LocalDownloadUtil.current
        val database = LocalDatabase.current

        val songs by produceState<List<Song>>(initialValue = emptyList(), playlist.id) {
            withContext(Dispatchers.IO) {
                value = database.playlistSongs(playlist.id).first().map { it.song }
            }
        }

        val allDownloads by downloadUtil.downloads.collectAsState()
        val liveProgress by downloadUtil.liveProgress.collectAsState()

        val downloadState by remember(songs, allDownloads) {
            androidx.compose.runtime.mutableIntStateOf(
                if (songs.isEmpty()) {
                    Download.STATE_STOPPED
                } else {
                    when {
                        songs.all { allDownloads[it.id]?.state == STATE_COMPLETED } -> STATE_COMPLETED
                        songs.any { allDownloads[it.id]?.state in listOf(STATE_QUEUED, STATE_DOWNLOADING) } -> STATE_DOWNLOADING
                        else -> Download.STATE_STOPPED
                    }
                }
            )
        }
        val aggregatePercent = remember(songs, liveProgress, downloadState) {
            if (downloadState != STATE_DOWNLOADING && downloadState != STATE_QUEUED) null
            else {
                val vals = songs.mapNotNull { liveProgress[it.id]?.takeIf { p -> p >= 0f } }
                if (vals.isEmpty()) null else vals.average().toFloat()
            }
        }

        Icon.Download(downloadState, percent = aggregatePercent)
    },
    trailingContent: @Composable RowScope.() -> Unit = {},
    shape: Shape = androidx.compose.ui.graphics.RectangleShape,
    /**
     * Row 504 (owner 2026-10-29): a short sentence after the song count («Ya tiene esta canción»). The «add to a list» picker
     * used to say it only with a tick at the row's right edge, which, next to the download tick of a downloaded list,
     * read as «this list is downloaded» and nothing more.
     */
    note: String? = null,
) = ListItem(
    title = playlist.playlist.name,
    subtitle = (if (autoPlaylist) {
        ""
    } else {
        if (playlist.songCount == 0 && playlist.playlist.remoteSongCount != null) {
            pluralStringResource(
                R.plurals.n_song,
                playlist.playlist.remoteSongCount,
                playlist.playlist.remoteSongCount
            )
        } else {
            pluralStringResource(
                R.plurals.n_song,
                playlist.songCount,
                playlist.songCount
            )
        }
    }).let { base ->
        when {
            note.isNullOrBlank() -> base
            base.isBlank() -> note
            else -> "$base · $note"
        }
    },
    badges = badges,
    thumbnailContent = {
        PlaylistThumbnail(
            thumbnails = playlist.thumbnails,
            fallbackThumbnails = playlist.songCovers,
            listArt = playlist.playlist.thumbnailUrl != null,
            size = LocalListItemSizing.current.thumbnail,
            placeHolder = {
                val painter = when (playlist.playlist.name) {
                    stringResource(R.string.liked) -> R.drawable.favorite_border
                    stringResource(R.string.offline) -> R.drawable.offline
                    stringResource(R.string.cached_playlist) -> R.drawable.cached
                    
                    stringResource(R.string.uploaded_playlist) -> R.drawable.backup
                    else -> if (autoPlaylist) R.drawable.trending_up else R.drawable.ic_launcher_nobg
                }
                Icon(
                    painter = painterResource(painter),
                    contentDescription = null,
                    tint = LocalContentColor.current.copy(alpha = 0.8f),
                    modifier = Modifier.size(LocalListItemSizing.current.thumbnail / 2)
                )
            },
            shape = RoundedCornerShape(ThumbnailCornerRadius)
        )
    },
    trailingContent = trailingContent,
    modifier = modifier,
    shape = shape
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun YouTubeListItem(
    item: YTItem,
    modifier: Modifier = Modifier,
    albumIndex: Int? = null,
    isSelected: Boolean = false,
    isActive: Boolean = false,
    isPlaying: Boolean = false,
    isSwipeable: Boolean = true,
    trailingContent: @Composable RowScope.() -> Unit = {},
    // Apple-Music-style artwork tap (e.g. in-place preview) — null keeps the thumbnail non-clickable.
    onThumbnailClick: (() -> Unit)? = null,
    badges: @Composable RowScope.() -> Unit = {
        val database = LocalDatabase.current
        val song by produceState<Song?>(initialValue = null, item.id) {
            if (item is SongItem) value = database.song(item.id).firstOrNull()
        }
        val album by produceState<Album?>(initialValue = null, item.id) {
            if (item is AlbumItem) value = database.album(item.id).firstOrNull()
        }

        if ((item is SongItem && song?.song?.liked == true) ||
            (item is AlbumItem && album?.album?.bookmarkedAt != null)
        ) {
            Icon.Favorite()
        }
        if (item.explicit) Icon.Explicit()

        if (item is SongItem) {
            val download by LocalDownloadUtil.current.getDownload(item.id).collectAsState(null)
            Icon.Download(download?.state, songId = item.id)
        }
    },
    shape: Shape = RectangleShape,
    drawHighlight: Boolean = true,
    // 16:9 widens video-song rows (e.g. the search results' Videos items); 1f keeps every existing
    // caller's square thumbnail untouched.
    thumbnailRatio: Float = 1f,
    playedInShuffle: Boolean = false,
) {
    val swipeEnabled by rememberPreference(SwipeToSongKey, defaultValue = false)

    val content: @Composable () -> Unit = {
        ListItem(
            title = item.title,
            subtitle = when (item) {
                is SongItem -> joinByBullet(item.artists.joinToString { it.name }, makeTimeString(item.duration?.times(1000L)))
                is AlbumItem -> joinByBullet(item.artists?.joinToString { it.name }, item.year?.toString())
                // Row 997: an artist's monthly listeners (none: no line).
                is ArtistItem -> iad1tya.echo.music.utils.rememberArtistMonthlyListeners(item)
                is PlaylistItem -> joinByBullet(item.author?.name, item.songCountText)
            },
            badges = badges,
            thumbnailContent = {
                ItemThumbnail(
                    thumbnailUrl = item.thumbnail,
                    albumIndex = albumIndex,
                    isSelected = isSelected,
                    isActive = isActive,
                    isPlaying = isPlaying,
                    thumbnailRatio = thumbnailRatio,
                    shape = if (item is ArtistItem) CircleShape else RoundedCornerShape(ThumbnailCornerRadius),
                    resize = item !is ArtistItem,
                    listArt = item is PlaylistItem,
                    modifier = Modifier
                        .height(ListThumbnailSize)
                        .width(ListThumbnailSize * thumbnailRatio)
                        .then(
                            if (onThumbnailClick != null) Modifier.clickable(onClick = onThumbnailClick)
                            else Modifier
                        )
                )
            },
            trailingContent = {
                if (playedInShuffle && !isActive) {
                    androidx.compose.material3.Icon(
                        painter = painterResource(R.drawable.check),
                        contentDescription = stringResource(R.string.cd_shuffle_already_played),
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier
                            .padding(end = 4.dp)
                            .size(16.dp),
                    )
                }
                trailingContent()
            },
            modifier = if (playedInShuffle && !isActive) modifier.alpha(0.5f) else modifier,
            isSelected = isSelected,
            isActive = isActive,
            shape = shape,
            drawHighlight = drawHighlight
        )
    }

    if (item is SongItem && isSwipeable && swipeEnabled) {
        SwipeToSongBox(
            mediaItem = item.copy(thumbnail = item.thumbnail.resize(544,544)).toMediaItem(),
            modifier = Modifier.fillMaxWidth()
        ) {
            content()
        }
    } else {
        content()
    }
}

@Composable
fun YouTubeGridItem(
    item: YTItem,
    modifier: Modifier = Modifier,
    coroutineScope: CoroutineScope? = null,
    badges: @Composable RowScope.() -> Unit = {
        val database = LocalDatabase.current
        val song by produceState<Song?>(initialValue = null, item.id) {
            if (item is SongItem) value = database.song(item.id).firstOrNull()
        }
        val album by produceState<Album?>(initialValue = null, item.id) {
            if (item is AlbumItem) value = database.album(item.id).firstOrNull()
        }

        if (item is SongItem && song?.song?.liked == true ||
            item is AlbumItem && album?.album?.bookmarkedAt != null
        ) {
            Icon.Favorite()
        }
        if (item.explicit) Icon.Explicit()
        
        if (item is SongItem) {
            val download by LocalDownloadUtil.current.getDownload(item.id).collectAsState(null)
            Icon.Download(download?.state, songId = item.id)
        }
    },
    thumbnailRatio: Float = if (item is SongItem) 16f / 9 else 1f,
    isActive: Boolean = false,
    isPlaying: Boolean = false,
    fillMaxWidth: Boolean = false,
    thumbnailHeightOverride: Dp? = null,
    // When true an album's subtitle is just its year (used on an artist's own albums grid, where the
    // artist name on every card is redundant). Default keeps "artist • year" everywhere else.
    albumSubtitleYearOnly: Boolean = false,
) = GridItem(
    title = {
        val skin = LocalAuraItemSkin.current
        Text(
            text = item.title,
            style = AuraType.RowTitle,
            color = skin.ink,
            fontWeight = null,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = if (item is ArtistItem) TextAlign.Center else TextAlign.Start,
            modifier = Modifier.basicMarquee().fillMaxWidth()
        )
    },
    subtitle = {
        val skin = LocalAuraItemSkin.current
        val subtitle = when (item) {
            is SongItem -> joinByBullet(item.artists.joinToString { it.name }, makeTimeString(item.duration?.times(1000L)))
            is AlbumItem -> if (albumSubtitleYearOnly) item.year?.toString()
                            else joinByBullet(item.artists?.joinToString { it.name }, item.year?.toString())
            // Row 997: an artist's monthly listeners (none: no line).
            is ArtistItem -> iad1tya.echo.music.utils.rememberArtistMonthlyListeners(item)
            is PlaylistItem -> joinByBullet(item.author?.name, item.songCountText)
        }
        if (subtitle != null) {
            Text(
                text = subtitle,
                style = AuraType.RowSubtitle,
                color = skin.inkMuted,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
    },
    badges = badges,
    thumbnailContent = {
        val database = LocalDatabase.current
        val playerConnection = LocalPlayerConnection.current ?: return@GridItem
        val scope = rememberCoroutineScope()

        ItemThumbnail(
            thumbnailUrl = item.thumbnail,
            isActive = isActive,
            isPlaying = isPlaying,
            shape = if (item is ArtistItem) CircleShape else RoundedCornerShape(ThumbnailCornerRadius),
            resize = item !is ArtistItem,
            listArt = item is PlaylistItem,
            // HALLAZGO-057: video thumbnails fill their card. On this item's default 16:9 frame
            // the propagated ratio sizes the box to the card (Crop then follows from
            // ratio != 1f); on square frames (HomeScreen forces thumbnailRatio = 1f) fillBleed
            // crops the 4:3 video art into the square instead of letterboxing it. Audio art
            // keeps its centered square box + Fit.
            thumbnailRatio = if (item is SongItem && item.isVideoSong) thumbnailRatio else 1f,
            fillBleed = item is SongItem && item.isVideoSong,
        )

        if (item is SongItem && !isActive) {
            OverlayPlayButton(
                visible = true
            )
        }

        AlbumPlayButton(
            visible = item is AlbumItem && !isActive,
            onClick = {
                ActionLog.tap(ActionId.ITEM_YT_ALBUM_PLAY)
                scope.launch(Dispatchers.IO) {
                    var albumWithSongs = database.albumWithSongs(item.id).first()
                    if (albumWithSongs?.songs.isNullOrEmpty()) {
                        YouTube.album(item.id).onSuccess { albumPage ->
                            database.transaction { insert(albumPage) }
                            albumWithSongs = database.albumWithSongs(item.id).first()
                        }.onFailure { reportException(it) }
                    }
                    albumWithSongs?.let {
                        withContext(Dispatchers.Main) {
                            // Same fix as the other AlbumPlayButton above — see its comment.
                            playerConnection.playQueue(
                                LocalAlbumRadio(it, contextId = ShuffleContexts.album(it.album.id)),
                            )
                        }
                    }
                }
            }
        )
    },
    thumbnailRatio = thumbnailRatio,
    fillMaxWidth = fillMaxWidth,
    thumbnailHeightOverride = thumbnailHeightOverride,
    modifier = modifier
)

@Composable
fun ItemThumbnail(
    thumbnailUrl: String?,
    isActive: Boolean,
    isPlaying: Boolean,
    shape: Shape,
    modifier: Modifier = Modifier,
    albumIndex: Int? = null,
    isSelected: Boolean = false,
    thumbnailRatio: Float = 1f,
    // HALLAZGO-057: VIDEO covers must fill their frame even when the frame is square
    // (thumbnailRatio == 1f) and "Recortar las portadas" is off — a 4:3 video thumbnail Fit in
    // a square box letterboxes. Album art keeps the preference.
    fillBleed: Boolean = false,
    // Artist AVATARS are yt3.ggpht.com "…=s…" URLs; resize() truncates that token at "-s" and produces a
    // 404 (blank circle) — album/song lh3 covers are fine. Pass resize=false for artists to render raw
    // (like the working Onboarding "pick artists" screen). Default true keeps album/song behavior.
    resize: Boolean = true,
    // Row 1236 (owner: «No quiero cuadrícula en las listas», «Sí, en todas»): a YouTube list's own picture — its 2×2 collage is
    // drawn as its first cover ([auraListArt]).
    listArt: Boolean = false,
) {
    // "Recortar las portadas" (default OFF) keeps deciding Crop vs Fit — the skin only changes the FRAME
    // the cover sits in, never whether the image is cropped inside it.
    val cropAlbumArt by rememberPreference(CropAlbumArtKey, false)
    // Render: `border-radius:8px` on the artwork (×1.4 = 11 dp) instead of the caller's 6 dp. Artist
    // avatars stay circular. Resolved once and used for every clip below; outside a row it IS `shape`.
    val frameShape = LocalAuraItemSkin.current.thumbnailShape(shape)

    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .fillMaxSize()
            .aspectRatio(thumbnailRatio)
            .clip(frameShape)
            .background(MaterialTheme.colorScheme.surfaceVariant)
            // Apple Music's hairline over the cover — only inside a row and never on circular artist avatars.
            .then(
                if (LocalAuraItemSkin.current.inRow && frameShape != CircleShape) {
                    Modifier.auraArtworkEdge(frameShape)
                } else {
                    Modifier
                },
            )
    ) {
        if (albumIndex == null) {
            // Row 1236: Spotify's grid of a list is its first cover, always.
            val shown = thumbnailUrl?.let(::auraSpotifyMosaicFirst)?.let { if (resize) it.resize(544, 544) else it }
            // Row 1236 third review: the list's picture as it is stored once the whole one failed (offline after the update, the
            // one in the disk cache) — drawn as it is rather than the error logo. Fourth review: the whole one asked once more when
            // the network is back (row 1003's rule, [rememberAuraListArtWhole]).
            val stored = if (listArt) auraListArtStored(shown) else null
            val whole = rememberAuraListArtWhole(stored)
            AsyncImage(
                model = ImageRequest.Builder(LocalContext.current)
                    .apply { if (listArt && shown != null && !whole.failed) auraListArt(shown, 544).auraListArtOver(whole) else data(shown) }
                    .memoryCachePolicy(coil3.request.CachePolicy.ENABLED)
                    .diskCachePolicy(coil3.request.CachePolicy.ENABLED)
                    .networkCachePolicy(coil3.request.CachePolicy.ENABLED)
                    .build(),
                contentDescription = null,
                // Wide frames (video 16:9) always Crop/full-bleed — Fit leaves letterbox bars.
                // Square album art still respects "Recortar las portadas". [fillBleed] is the
                // HALLAZGO-057 term for VIDEO covers in square frames (see the parameter).
                contentScale = if (cropAlbumArt || thumbnailRatio != 1f || fillBleed) {
                    ContentScale.Crop
                } else {
                    ContentScale.Fit
                },
                // Row 1236 fifth review: while the whole one is retried, the stored one stays drawn under it (no logo flash).
                placeholder = if (whole.retrying) null else painterResource(R.drawable.ic_launcher_nobg),
                error = painterResource(R.drawable.ic_launcher_nobg),
                fallback = painterResource(R.drawable.ic_launcher_nobg),
                onLoading = { if (stored != null) whole.started() },
                onSuccess = {
                    // Row 1236 ninth/tenth review: a picture over the network proves the internet to the covers waiting for theirs
                    // (never a stand-in's own load).
                    if (!whole.failed) AuraInternetProof.note(it.result)
                    if (stored != null) whole.painted(it.result.memoryCacheKey)
                },
                onError = { if (stored != null) whole.markFailed() },
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(frameShape)
            )
        }

        if (albumIndex != null) {
            AnimatedVisibility(
                visible = !isActive,
                enter = fadeIn() + expandIn(expandFrom = Alignment.Center),
                exit = shrinkOut(shrinkTowards = Alignment.Center) + fadeOut()
            ) {
                Text(
                    text = albumIndex.toString(),
                    style = MaterialTheme.typography.labelLarge
                )
            }
        }

        if (isSelected) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .fillMaxSize()
                    .zIndex(1f)
                    .clip(frameShape)
                    .background(Color.Black.copy(alpha = 0.5f))
            ) {
                Icon(
                    painter = painterResource(R.drawable.done),
                    contentDescription = null
                )
            }
        }

        PlayingIndicatorBox(
            isActive = isActive,
            playWhenReady = isPlaying,
            color = if (albumIndex != null) MaterialTheme.colorScheme.onBackground else Color.White,
            modifier = Modifier
                .fillMaxSize()
                .background(
                    color = if (albumIndex != null)
                        Color.Transparent
                    else
                        Color.Black.copy(alpha = ActiveBoxAlpha),
                    shape = frameShape
                )
        )
    }
}

@Composable
fun PlaylistThumbnail(
    thumbnails: List<String>,
    size: Dp,
    placeHolder: @Composable () -> Unit,
    shape: Shape,
    cacheKey: String? = null,
    fallbackThumbnails: List<String> = emptyList(),
    // Row 1236: [thumbnails] is the list's own picture — YouTube's 2×2 collage is drawn as its first cover ([auraListArt]).
    listArt: Boolean = false,
) {
    val cropAlbumArt by rememberPreference(CropAlbumArtKey, false)
    // Same 11 dp artwork radius as `ItemThumbnail`; identity outside a row.
    val frameShape = LocalAuraItemSkin.current.thumbnailShape(shape)
    // Apple Music's cover hairline: inside a row only, never on circular avatars.
    val coverEdge = LocalAuraItemSkin.current.inRow && frameShape != CircleShape

    // A single non-null thumbnailUrl can still be DEAD (purged content:// custom cover, rotted
    // Spotify/YT mosaic link). Playlist.thumbnails can't know that — only coil finds out at load
    // time — so on primary failure fall back to the song-cover mosaic instead of painting the
    // error logo. Keyed on the URL list: a genuinely new cover retries the primary.
    var primaryFailed by remember(thumbnails) { mutableStateOf(false) }
    // Row 1236 third/tenth review: the list's own picture as it is stored, and the watch of its whole one, held whatever stands in
    // — also once the stored one failed too and the songs' covers stand in — so the whole one is still asked again when the
    // internet returns ([rememberAuraListArtWhole]); while it is asked, the list's own picture is drawn again.
    val ownStored = if (listArt) thumbnails.firstOrNull()?.let { auraListArtStored(auraSpotifyMosaicFirst(it).resize(544, 544)) } else null
    val whole = rememberAuraListArtWhole(ownStored)
    val effectiveThumbnails = auraListArtShown(thumbnails, fallbackThumbnails, primaryFailed, ownStored != null, whole.failed)

    // BitChord / Apple Music: one clean framed sleeve, never a 2×2 mosaic.
    // Adapted from kushagrasinghx/BitChord@06b658585891248bb7dafa117000b22540a96673 (GPL-3.0).
    when (effectiveThumbnails.size) {
        0 -> {
            // Row 1236 twelfth review: nothing drawn in place of a failed whole one (the songs' covers gone while one was asked,
            // its request cancelled with no callback): the stand-in's turn is over, the retries go on.
            if (ownStored != null && whole.failed) LaunchedEffect(whole) { whole.standInGone() }
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(size)
                    .clip(frameShape)
                    .background(MaterialTheme.colorScheme.surfaceContainer)
            ) {
                placeHolder()
            }
        }
        else -> {
            // Row 1236: Spotify's grid is its first cover, always; the list's own picture (never the songs' standing in) is cut.
            val shown = auraSpotifyMosaicFirst(effectiveThumbnails[0]).resize(544, 544)
            val own = listArt && effectiveThumbnails === thumbnails
            // Row 1236 third review: when the whole one fails (offline after the update), the list's picture as it is stored — the one
            // in the disk cache — before the songs' covers stand in.
            val stored = if (own) ownStored else null
            AsyncImage(
                model = ImageRequest.Builder(LocalContext.current)
                    .apply { if (own && !whole.failed) auraListArt(shown, 544).auraListArtOver(whole) else data(shown) }
                    .memoryCachePolicy(coil3.request.CachePolicy.ENABLED)
                    .diskCachePolicy(coil3.request.CachePolicy.ENABLED)
                    .networkCachePolicy(coil3.request.CachePolicy.ENABLED)
                    .build(),
                contentDescription = null,
                contentScale = if (cropAlbumArt || effectiveThumbnails.size > 1) ContentScale.Crop else ContentScale.Fit,
                // Row 1236 fifth review: while the whole one is retried, the stored one stays drawn under it (no logo flash).
                placeholder = if (whole.retrying) null else painterResource(R.drawable.ic_launcher_nobg),
                error = painterResource(R.drawable.ic_launcher_nobg),
                onLoading = { if (stored != null) whole.started() },
                onSuccess = {
                    // Row 1236 ninth/tenth review: a picture over the network proves the internet to the covers waiting for theirs
                    // (never a stand-in's own load); a stand-in drawn (the stored one, or the songs' covers) is noted by the watch.
                    if (!whole.failed) AuraInternetProof.note(it.result)
                    if (ownStored != null) whole.painted(it.result.memoryCacheKey)
                },
                onError = {
                    // The whole one failing, the stored one standing in; the stored one failing too, the songs' covers — the watch
                    // goes on either way (row 1236 tenth review).
                    // Eleventh review: the whole one failing again with nothing to stand in (the stored one failed before, a list
                    // with no songs' covers): no stand-in to wait for, the retries go on.
                    val standInFailed = ownStored != null && whole.failed
                    val standIn =
                        auraListArtShown(thumbnails, fallbackThumbnails, primaryFailed, ownStored = true, wholeFailed = true).isNotEmpty()
                    if (ownStored != null) whole.markFailed(standIn)
                    if (stored == null || standInFailed) primaryFailed = true
                },
                modifier = Modifier
                    .size(size)
                    .clip(frameShape)
                    .then(if (coverEdge) Modifier.auraArtworkEdge(frameShape) else Modifier)
            )
        }
    }
}

@Composable
fun BoxScope.OverlayPlayButton(
    visible: Boolean
) {
    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(),
        exit = fadeOut(),
        modifier = Modifier
            .align(Alignment.Center)
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(36.dp)
                .clip(CircleShape)
                .background(Color.Black.copy(alpha = ActiveBoxAlpha))
        ) {
            Icon(
                painter = painterResource(R.drawable.play),
                contentDescription = null,
                tint = Color.White,
                modifier = Modifier.size(20.dp)
            )
        }
    }
}

@Composable
fun BoxScope.OverlayEditButton(
    visible: Boolean,
    onClick: () -> Unit,
    alignment: Alignment = Alignment.Center,
) {
    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(),
        exit = fadeOut(),
        modifier = Modifier
            .align(alignment)
            .then(if (alignment == Alignment.BottomEnd) Modifier.padding(8.dp) else Modifier)
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(36.dp)
                .clip(CircleShape)
                .background(Color.Black.copy(alpha = ActiveBoxAlpha))
                .padding(0.dp)
                .clickable(onClick = onClick)
        ) {
            Icon(
                painter = painterResource(R.drawable.edit),
                contentDescription = null,
                tint = Color.White,
                modifier = Modifier.size(20.dp)
            )
        }
    }
}

@Composable
fun BoxScope.AlbumPlayButton(
    visible: Boolean,
    onClick: () -> Unit,
) {
    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(),
        exit = fadeOut(),
        modifier = Modifier
            .align(Alignment.BottomEnd)
            .padding(8.dp)
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(36.dp)
                .clip(CircleShape)
                .background(Color.Black.copy(alpha = ActiveBoxAlpha))
                .clickable(onClick = onClick)
        ) {
            Icon(
                painter = painterResource(R.drawable.play),
                contentDescription = null,
                tint = Color.White
            )
        }
    }
}

@Composable
fun SwipeToSongBox(
    modifier: Modifier = Modifier,
    mediaItem: MediaItem,
    content: @Composable BoxScope.() -> Unit
) {
    val ctx = LocalContext.current
    val player = LocalPlayerConnection.current
    val scope = rememberCoroutineScope()
    val offset = remember { mutableFloatStateOf(0f) }
    val threshold = 300f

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
                                if (!iad1tya.echo.music.devicesync.RemotePlayback.active) Toast.makeText(ctx, R.string.play_next, Toast.LENGTH_SHORT).show()
                            }
                            reset(offset, scope)
                        }

                        offset.floatValue <= -threshold -> {
                            if (player?.shouldBlockPlaybackChanges?.invoke() != true) {
                                player?.addToQueue(listOf(mediaItem))
                                if (!iad1tya.echo.music.devicesync.RemotePlayback.active) Toast.makeText(ctx, R.string.add_to_queue, Toast.LENGTH_SHORT).show()
                            }
                            reset(offset, scope)
                        }

                        else -> reset(offset, scope)
                    }
                }
            )
    ) {
        if (offset.floatValue != 0f) {
            val (iconRes, bg, tint, align) = if (offset.floatValue > 0)
                Quadruple(
                    R.drawable.playlist_play,
                    MaterialTheme.colorScheme.secondary,
                    MaterialTheme.colorScheme.onSecondary,
                    Alignment.CenterStart
                ) else
                Quadruple(
                    R.drawable.ic_launcher_nobg,
                    MaterialTheme.colorScheme.primary,
                    MaterialTheme.colorScheme.onPrimary,
                    Alignment.CenterEnd
                )

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(60.dp)
                    .align(Alignment.Center)
                    .background(bg),
                contentAlignment = align
            ) {
                Icon(
                    painter = painterResource(id = iconRes),
                    contentDescription = null,
                    modifier = Modifier
                        .padding(horizontal = 24.dp)
                        .size(30.dp)
                        .alpha(0.9f),
                    tint = tint
                )
            }
        }

        Box(
            modifier = Modifier
                .offset { IntOffset(offset.floatValue.roundToInt(), 0) }
                .fillMaxWidth()
                .background(MaterialTheme.colorScheme.surface),
            content = content
        )
    }
}


private fun reset(offset: MutableState<Float>, scope: CoroutineScope) {
    scope.launch {
        animate(
            initialValue = offset.value,
            targetValue = 0f,
            animationSpec = tween(durationMillis = 300)
        ) { value, _ -> offset.value = value }
    }
}


data class Quadruple<A, B, C, D>(
    val first: A,
    val second: B,
    val third: C,
    val fourth: D
)

/**
 * The per-row markers. Called from this file's default `badges` lambdas AND from the custom ones the
 * 27 screens pass in, which is why they are restyled here rather than at each call site: one edit and
 * every screen's badges follow the render.
 *
 * Each one reads [LocalAuraItemSkin], published by the enclosing [ListItem] / [GridItem], so the skin
 * costs no extra preference read per glyph. They are only ever composed inside a row.
 */
object Icon {
    @Composable
    fun Favorite() {
        val skin = LocalAuraItemSkin.current
        // Render: `#i-heart-f` filled, in the accent — not the Material error red.
        Icon(
            imageVector = AuraIcons.HeartFilled,
            contentDescription = null,
            tint = skin.accent,
            modifier = Modifier
                .size(18.dp)
                .padding(end = 2.dp)
        )
    }

    @Composable
    fun Library() {
        val skin = LocalAuraItemSkin.current
        Icon(
            imageVector = AuraIcons.Library,
            contentDescription = null,
            tint = skin.inkMuted,
            modifier = Modifier
                .size(18.dp)
                .padding(end = 2.dp)
        )
    }

    @Composable
    fun Download(
        state: Int?,
        /** 0–100 from Exo [Download.percentDownloaded]; null / negative = indeterminate. */
        percent: Float? = null,
        /** When set, live fill is read from [iad1tya.echo.music.playback.DownloadUtil.liveProgress]. */
        songId: String? = null,
    ) {
        val skin = LocalAuraItemSkin.current
        val liveMap by LocalDownloadUtil.current.liveProgress.collectAsState()
        val resolvedPercent = percent
            ?: songId?.let { id -> liveMap[id] }
        val progressFraction = resolvedPercent?.takeIf { it >= 0f }?.let { (it / 100f).coerceIn(0f, 1f) }
        when (state) {
            // Apple-style: downloaded = download glyph (tray+arrow), NEVER a check — check = already played.
            STATE_COMPLETED -> Icon(
                imageVector = AuraIcons.Download,
                contentDescription = null,
                tint = skin.accent,
                modifier = Modifier
                    .size(18.dp)
                    .padding(end = 2.dp)
            )
            STATE_QUEUED, STATE_DOWNLOADING -> if (progressFraction != null) {
                CircularProgressIndicator(
                    progress = { progressFraction },
                    color = skin.accent,
                    trackColor = skin.inkMuted.copy(alpha = 0.25f),
                    strokeWidth = 2.dp,
                    modifier = Modifier
                        .size(16.dp)
                        .padding(end = 2.dp)
                )
            } else {
                CircularProgressIndicator(
                    color = skin.accent,
                    trackColor = skin.inkMuted.copy(alpha = 0.25f),
                    strokeWidth = 2.dp,
                    modifier = Modifier
                        .size(16.dp)
                        .padding(end = 2.dp)
                )
            }
            else -> {  }
        }
    }

    @Composable
    fun Explicit() {
        val skin = LocalAuraItemSkin.current
        Icon(
            painter = painterResource(R.drawable.explicit),
            contentDescription = null,
            tint = skin.inkMuted,
            modifier = Modifier
                .size(18.dp)
                .padding(end = 2.dp)
        )
    }
}



