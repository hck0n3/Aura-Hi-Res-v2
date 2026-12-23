package iad1tya.echo.music.ui.newui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.StarHalf
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.StarBorder
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.SubcomposeLayout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties
import iad1tya.echo.music.R
import iad1tya.echo.music.models.MediaMetadata
import iad1tya.echo.music.utils.ActionId
import iad1tya.echo.music.utils.ActionLog
import kotlin.math.roundToInt

/**
 * TIDAL's full-screen player as the owner's five screenshots measure it (2026-12-09: «idéntico a TIDAL hasta esos mínimos
 * detalles»). The screenshots are 1080 px wide; at 2.625 px/dp that is a 411 dp phone, so these values give the same fractions
 * of the screen there. Pixel values are the screenshots'.
 */
internal object TidalPlayerMetrics {
    /** 63 px: the first artist photo, the speaker and the bottom circles to the screen's edge. */
    val SideMargin = 24.dp

    /** 126 px: the speaker, queue, share and ⋯ circles. */
    val Circle = 48.dp

    /** 26 px: share → ⋯. */
    val CircleGap = 10.dp

    /** The circles' fill: 7.5–8.6 % white measured over four grounds; no shadow. */
    const val CircleFillAlpha = 0.08f

    /**
     * «Reproduciendo desde», «+N», initials, the pill's other half: 58–60 % white measured. Explicit, not
     * [AuraPalette.OnGroundMuted], which moves app-wide; the flat ground keeps white text readable (row 1022).
     */
    val MutedInk = Color.White.copy(alpha = 0.6f)

    /** The pill's selected half (YouTube Music's; not in the TIDAL screenshots). */
    val PillThumb = Color.White.copy(alpha = 0.18f)

    /** The header circles' top under the status bar: their centre is 206 px from the top, 34 dp under a 117 px status bar. */
    val HeaderTop = 10.dp

    /** 115 px: an artist's photo, its initials and the «+N» circle. */
    val ArtistPhoto = 44.dp

    /** 99.5 px between the centres of two stacked circles (the second over the first). */
    val ArtistStep = 38.dp

    /** 8 px: the cut a stacked circle makes in the one under it (the ground shows through). */
    val ArtistRing = 3.dp

    /** Before Android 9 only (no mask blur there): the photos' platform halo. Elsewhere [TidalArtistPhotoShadow], measured. */
    val ArtistShadow = 6.dp

    /** «+2» and «NG»: 29–31 px digits and capitals. */
    val CircleTextSize = 16.sp

    /** 49 px from the queue circle to «Reproduciendo desde». */
    val BottomTextStart = 19.dp

    /** Both lines of «Reproduciendo desde»: 22 px capitals, baselines 53 px apart. */
    val BottomTextSize = 12.sp
    val BottomLineHeight = 20.sp

    /** The same lines while the song's source is a third one under them (row 2120): 48 of the [BottomTextRoom]. */
    val BottomTightLineHeight = 16.sp

    /** What the docked strip (64 dp) leaves over [BottomLift] for the bottom row's text. */
    val BottomTextRoom = 58.dp

    /** The bottom row's centre sits 35 dp over the navigation inset; the docked strip is 64 dp. */
    val BottomLift = 6.dp

    /** Expanded artists: each photo with its name under it, this wide, this far apart. */
    val ArtistItemWidth = 64.dp
    val ArtistOpenStep = 68.dp

    /** What the header keeps at its right: the speaker (Cast moved to the ⋯ menu, owner 2026-12-09). The pill never enters it. */
    val HeaderRightReserved = Circle

    /**
     * The least room between the pill and its neighbours: the circles' own gap, so a long artist stack never crowds it (owner
     * 2026-12-09: «que esos botones se muevan un poco en caso de ser necesario según la cantidad de artistas»).
     */
    val PillClearance = CircleGap

    /** The pill: two icon halves of this width (plus its 3 dp rims). */
    val PillIconSegment = 32.dp
    val PillIconOnlyWidth = PillIconSegment * 2 + 6.dp
}

/** The folded stack's width: [photos] circles (at most [maxPhotos]) and «+N» when some are left out; at least the 48 dp target. */
internal fun artistStackWidth(artists: Int, maxPhotos: Int): Dp {
    if (artists <= 0) return 0.dp
    val photos = minOf(artists, maxPhotos)
    val circles = photos + (if (artists > photos) 1 else 0)
    return maxOf(AuraSpacing.MinTouchTarget, TidalPlayerMetrics.ArtistPhoto + TidalPlayerMetrics.ArtistStep * (circles - 1))
}

/**
 * How many photos the folded stack shows next to the pill (owner review 2026-12-09: no touch box may overlap another, 320–411 dp
 * wide): two, or one (and «+N») when two would leave the pill less than its icon-only width. Without the pill, two.
 */
internal fun artistStackPhotos(headerWidth: Dp, artists: Int, pillShown: Boolean): Int {
    if (!pillShown) return 2
    val room = headerWidth - TidalPlayerMetrics.HeaderRightReserved - TidalPlayerMetrics.PillClearance * 2
    return if (room - artistStackWidth(artists, 2) >= TidalPlayerMetrics.PillIconOnlyWidth) 2 else 1
}

/** The circle fill every translucent button of the new design shares. */
internal val tidalCircleFill: Color = Color.White.copy(alpha = TidalPlayerMetrics.CircleFillAlpha)

/** First letter of the first two words, uppercase («Nahum Garcia» → «NG»); one word → its first letter. */
internal fun artistInitials(name: String): String =
    name.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }.take(2)
        .joinToString("") { String(Character.toChars(it.codePointAt(0))) }
        .uppercase()

/**
 * A circle's photo: the channel's (or the library's) as before, else, for an artist credited without a channel id (no link,
 * an empty id, a library `LA…` id), its photo by name (row 1003, owner 2026-12-16: «unos salen con portada y otros no»). One
 * cached lookup per name, only for the circles drawn; nothing per frame.
 */
@Composable
private fun rememberPlayerArtistPhoto(artist: MediaMetadata.Artist): String? {
    val byId = iad1tya.echo.music.ui.tv.rememberTvArtistPhoto(artist.id)
    val id = artist.id
    val hasChannel = id != null && iad1tya.echo.music.ui.tv.tvFetchesArtistPhoto(id)
    val context = androidx.compose.ui.platform.LocalContext.current
    val database = iad1tya.echo.music.LocalDatabase.current
    var byName by remember(artist.name) { mutableStateOf<String?>(null) }
    LaunchedEffect(artist.name, hasChannel) {
        if (hasChannel) return@LaunchedEffect
        val answer = iad1tya.echo.music.utils.ArtistPhotoByName.lookup(context, database, artist.name)
        if (answer is iad1tya.echo.music.utils.ArtistPhotoByName.Answer.Photo) byName = answer.url
    }
    return byId ?: byName
}

/**
 * The artist photos at the top left (owner 2026-12-09, TIDAL). One artist: its photo; a tap is [onOpenSingle]. Several: two
 * photos, the second over the first, and «+N» for the rest; a tap fans them out to the right, one photo per artist with its name
 * under it, and a photo opens that artist ([onOpen]). A tap outside or Back folds them again. An artist with no photo shows its
 * initials. Photos are read only for what is drawn: two while folded, every artist once fanned out.
 */
@Composable
internal fun AuraArtistBubbles(
    artists: List<MediaMetadata.Artist>,
    onOpenSingle: () -> Unit,
    onOpen: (MediaMetadata.Artist) -> Unit,
    modifier: Modifier = Modifier,
    /** Photos the fold shows before «+N» (2; 1 on a narrow header, [artistStackPhotos]). */
    maxPhotos: Int = 2,
    /** Whether the fan is open (false again when these bubbles leave), so the header can fade what it covers. */
    onExpandedChange: (Boolean) -> Unit = {},
) {
    if (artists.isEmpty()) return
    var expanded by remember(artists) { mutableStateOf(false) }
    val reportExpanded by rememberUpdatedState(onExpandedChange)
    LaunchedEffect(expanded) { reportExpanded(expanded) }
    DisposableEffect(Unit) { onDispose { reportExpanded(false) } }
    // A photo of the fan was picked: the popup (its own window) goes at once, and the artist opens on the next frame, so it
    // never stays over the player while that collapses.
    var picked by remember(artists) { mutableStateOf<MediaMetadata.Artist?>(null) }
    val progress = animateFloatAsState(if (expanded) 1f else 0f, AuraMotion.float, label = "aura-artist-bubbles")
    val fanned by remember { derivedStateOf { progress.value > 0f } }
    LaunchedEffect(picked) {
        val artist = picked ?: return@LaunchedEffect
        onOpen(artist)
    }
    LaunchedEffect(fanned) { if (!fanned) picked = null }
    val several = artists.size > 1
    val label = stringResource(if (several) R.string.artists else R.string.go_to_artist)
    val tap: () -> Unit = {
        if (several) {
            ActionLog.tap(ActionId.PLR_ARTISTS)
            expanded = true
        } else {
            onOpenSingle()
        }
    }
    val folded = maxPhotos.coerceIn(1, 2)
    val shownPhotos = minOf(artists.size, folded)
    val density = LocalDensity.current
    val stepPx = with(density) { TidalPlayerMetrics.ArtistStep.toPx() }

    Box(
        contentAlignment = Alignment.CenterStart,
        modifier = modifier
            .sizeIn(minWidth = AuraSpacing.MinTouchTarget, minHeight = AuraSpacing.MinTouchTarget)
            // Hidden (not removed) while fanned out: the popup below is anchored here and draws the same circles in motion.
            .graphicsLayer { alpha = if (fanned && picked == null) 0f else 1f }
            .unstealableClick(tap)
            .clickable(role = Role.Button, onClickLabel = label, onClick = tap)
            .auraButtonName(label),
    ) {
        Box(
            Modifier
                .height(TidalPlayerMetrics.ArtistPhoto)
                .width(TidalPlayerMetrics.ArtistPhoto + TidalPlayerMetrics.ArtistStep * (if (artists.size > shownPhotos) shownPhotos else shownPhotos - 1)),
        ) {
            for (i in 0 until shownPhotos) {
                val artist = artists[i]
                key(artist.id, artist.name) {
                    ArtistCircle(
                        artist = artist,
                        photo = rememberPlayerArtistPhoto(artist),
                        nextCentrePx = if (i < artists.size - 1) ({ stepPx }) else null,
                        modifier = Modifier.offset { IntOffset((stepPx * i).roundToInt(), 0) },
                    )
                }
            }
            if (artists.size > shownPhotos) {
                PlusCircle(artists.size - shownPhotos, Modifier.offset { IntOffset((stepPx * shownPhotos).roundToInt(), 0) })
            }
        }

        if ((fanned || expanded) && picked == null) {
            val itemWidth = TidalPlayerMetrics.ArtistItemWidth
            val padPx = with(density) { ((itemWidth - TidalPlayerMetrics.ArtistPhoto) / 2).roundToPx() }
            val topPx = with(density) { ((AuraSpacing.MinTouchTarget - TidalPlayerMetrics.ArtistPhoto) / 2).roundToPx().coerceAtLeast(0) }
            // Up to five fit a 411 dp screen at the open step; more close up so the last one still ends inside the screen.
            val screenWidth = auraWindowInfo().widthDp.dp
            val room = screenWidth - TidalPlayerMetrics.SideMargin * 2 - itemWidth
            val openStep = if (artists.size > 1) minOf(TidalPlayerMetrics.ArtistOpenStep, room / (artists.size - 1)) else TidalPlayerMetrics.ArtistOpenStep
            val openStepPx = with(density) { openStep.toPx() }
            val xOf: (Int, Float) -> Float = { i, p -> (stepPx * minOf(i, shownPhotos)) * (1f - p) + (openStepPx * i) * p }
            Popup(
                alignment = Alignment.TopStart,
                offset = IntOffset(-padPx, topPx),
                onDismissRequest = { expanded = false },
                properties = PopupProperties(focusable = true),
            ) {
                Layout(
                    content = {
                        artists.forEachIndexed { i, artist ->
                            key(artist.id, artist.name) {
                                Column(
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.Top,
                                    modifier = Modifier
                                        .width(itemWidth)
                                        // The ones the fold hid under «+N» fade in as they come out.
                                        .graphicsLayer { if (i >= shownPhotos) alpha = progress.value }
                                        .clickable(role = Role.Button, onClickLabel = stringResource(R.string.go_to_artist)) {
                                            ActionLog.tap(ActionId.PLR_ARTIST_PICK)
                                            expanded = false
                                            picked = artist
                                        }
                                        .auraButtonName(artist.name),
                                ) {
                                    ArtistCircle(
                                        artist = artist,
                                        photo = rememberPlayerArtistPhoto(artist),
                                        nextCentrePx = if (i < artists.size - 1) ({ xOf(i + 1, progress.value) - xOf(i, progress.value) }) else null,
                                    )
                                    Spacer(Modifier.height(4.dp))
                                    Text(
                                        text = artist.name,
                                        style = AuraType.RowSubtitle.copy(fontSize = 12.sp, lineHeight = 15.sp),
                                        color = AuraPalette.OnGround,
                                        textAlign = TextAlign.Center,
                                        maxLines = 2,
                                        overflow = AuraDefaultOverflow,
                                        modifier = Modifier.graphicsLayer { alpha = progress.value },
                                    )
                                }
                            }
                        }
                        if (artists.size > shownPhotos) {
                            PlusCircle(artists.size - shownPhotos, Modifier.graphicsLayer { alpha = 1f - progress.value })
                        }
                    },
                ) { measurables, _ ->
                    // Read while placing, so the fan-out moves the circles without recomposing them on every frame.
                    val p = progress.value
                    val placeables = measurables.map { it.measure(Constraints()) }
                    val items = artists.size
                    val width = (0 until items).maxOf { xOf(it, p) }.roundToInt() + (placeables.firstOrNull()?.width ?: 0)
                    val height = placeables.maxOf { it.height }
                    layout(width, height) {
                        for (i in 0 until items) placeables[i].place(xOf(i, p).roundToInt(), 0)
                        if (placeables.size > items) placeables[items].place((stepPx * shownPhotos).roundToInt() + padPx, 0)
                    }
                }
            }
        }
    }
}

/**
 * One artist's circle: the photo with its soft shadow, or the initials on the translucent fill. [nextCentrePx] is how far
 * the next circle's centre sits to the right; the ring around it is cut out of this one, as TIDAL draws the stack.
 */
@Composable
private fun ArtistCircle(
    artist: MediaMetadata.Artist,
    photo: String?,
    nextCentrePx: (() -> Float)?,
    modifier: Modifier = Modifier,
) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .size(TidalPlayerMetrics.ArtistPhoto)
            .then(if (photo != null) Modifier.tidalShadow(CircleShape, TidalArtistPhotoShadow) { shadow(TidalPlayerMetrics.ArtistShadow, CircleShape) } else Modifier)
            .then(if (nextCentrePx != null) Modifier.cutUnderNextCircle(nextCentrePx) else Modifier)
            .clip(CircleShape)
            .background(if (photo == null) tidalCircleFill else Color.Transparent),
    ) {
        if (photo != null) {
            AuraCover(
                thumbnailUrl = photo,
                size = TidalPlayerMetrics.ArtistPhoto,
                seed = artist.id ?: artist.name,
                shape = CircleShape,
                decodeTo = 128,
            )
        } else {
            Text(
                text = artistInitials(artist.name),
                style = AuraType.RowTitle.copy(fontSize = TidalPlayerMetrics.CircleTextSize, fontWeight = FontWeight.SemiBold),
                color = TidalPlayerMetrics.MutedInk,
                maxLines = 1,
                overflow = AuraDefaultOverflow,
            )
        }
    }
}

/** «+N»: the artists the fold does not draw. Translucent, no shadow, muted digits. */
@Composable
private fun PlusCircle(count: Int, modifier: Modifier = Modifier) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .size(TidalPlayerMetrics.ArtistPhoto)
            .clip(CircleShape)
            .background(tidalCircleFill),
    ) {
        Text(
            text = "+$count",
            style = AuraType.RowTitle.copy(fontSize = TidalPlayerMetrics.CircleTextSize, fontWeight = FontWeight.SemiBold),
            color = TidalPlayerMetrics.MutedInk,
            maxLines = 1,
            overflow = AuraDefaultOverflow,
        )
    }
}

/** Clears the next circle's disc plus [TidalPlayerMetrics.ArtistRing] out of this one; read at draw time. */
private fun Modifier.cutUnderNextCircle(nextCentrePx: () -> Float): Modifier = this
    .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
    .drawWithContent {
        drawContent()
        val r = size.width / 2f
        drawCircle(
            color = Color.Black,
            radius = r + TidalPlayerMetrics.ArtistRing.toPx(),
            center = Offset(r + nextCentrePx(), size.height / 2f),
            blendMode = BlendMode.Clear,
        )
    }

/**
 * The «Canción | Vídeo» pill placed in the header (owner review 2026-12-09): centred on the screen when it fits there, else
 * centred between the artists ([leftReserved]) and the speaker ([TidalPlayerMetrics.HeaderRightReserved]); icons only
 * (owner 2026-12-09: «que solo sea íconos, no letras, para que sea más compacto»), and not drawn at all if even they do not
 * fit (the ⋯ row stays). Its touch box never overlaps theirs.
 */
@Composable
internal fun AuraHeaderPill(
    leftReserved: Dp,
    videoMode: Boolean,
    onPick: (video: Boolean) -> Unit,
    /** Row 1152: whether the pill is drawn (false again when it leaves), so the ⋯ menu leaves out its «Vídeo / Música» row. */
    onDrawn: (Boolean) -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val reportDrawn by rememberUpdatedState(onDrawn)
    DisposableEffect(Unit) { onDispose { reportDrawn(false) } }
    SubcomposeLayout(modifier) { constraints ->
        val width = constraints.maxWidth
        val start = (leftReserved + TidalPlayerMetrics.PillClearance).roundToPx()
        val end = width - (TidalPlayerMetrics.HeaderRightReserved + TidalPlayerMetrics.PillClearance).roundToPx()
        val room = end - start
        val placeable = subcompose(Unit) { AuraSongVideoSwitch(videoMode, onPick) }.first().measure(Constraints())
        val chosen = if (placeable.width <= room) placeable else null
        onDrawn(chosen != null)
        val height = chosen?.height ?: 0
        layout(width, maxOf(height, constraints.minHeight)) {
            val pill = chosen ?: return@layout
            val centred = (width - pill.width) / 2
            val x = if (centred >= start && centred + pill.width <= end) centred else start + (room - pill.width) / 2
            pill.place(x, (maxOf(height, constraints.minHeight) - height) / 2)
        }
    }
}

/**
 * YouTube Music's «Canción | Vídeo» pill (owner 2026-12-09), for a song that offers its video. The selected half is the mode
 * that plays; a tap on the other half is [onPick]. The finger's target is 48 dp tall; the pill draws 32 dp in its middle.
 */
@Composable
internal fun AuraSongVideoSwitch(
    videoMode: Boolean,
    onPick: (video: Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    val fill = tidalCircleFill
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
            .height(AuraSpacing.MinTouchTarget)
            .drawBehind {
                val h = 32.dp.toPx()
                drawRoundRect(fill, topLeft = Offset(0f, (size.height - h) / 2f), size = Size(size.width, h), cornerRadius = CornerRadius(h / 2f))
            }
            .padding(horizontal = 3.dp),
    ) {
        ModeSegment(stringResource(R.string.player_mode_song), AuraIcons.Music, selected = !videoMode) { onPick(false) }
        ModeSegment(stringResource(R.string.video), AuraIcons.Video, selected = videoMode) { onPick(true) }
    }
}

@Composable
private fun RowScope.ModeSegment(
    label: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val thumb = TidalPlayerMetrics.PillThumb
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .fillMaxHeight()
            .drawBehind {
                if (selected) {
                    val h = 26.dp.toPx()
                    drawRoundRect(thumb, topLeft = Offset(0f, (size.height - h) / 2f), size = Size(size.width, h), cornerRadius = CornerRadius(h / 2f))
                }
            }
            .unstealableClick(onClick)
            .selectable(selected = selected, role = Role.Tab, onClick = onClick)
            .width(TidalPlayerMetrics.PillIconSegment),
    ) {
        val ink = if (selected) AuraPalette.OnGround else TidalPlayerMetrics.MutedInk
        Icon(imageVector = icon, contentDescription = label, tint = ink, modifier = Modifier.size(18.dp))
    }
}

/** The cover buttons' drawn circle and its least gap to the cover's edge (the video card's buttons keep 12 dp too). */
private val CoverButtonCircle = 36.dp
private val CoverButtonMargin = 12.dp

/**
 * How far a cover button's centre sits from the cover's corner, on both axes: [CoverButtonMargin] inside the straight edges,
 * and as far inside a round corner of [coverRadius] (a large «Radio de las esquinas» moves the buttons in, never over the cut).
 */
internal fun coverButtonCentre(coverRadius: Dp): Dp {
    val r = CoverButtonCircle / 2
    val inner = coverRadius - r - CoverButtonMargin
    return maxOf(r + CoverButtonMargin, coverRadius - inner / kotlin.math.sqrt(2f))
}

/**
 * «Portada giratoria» clips the cover to Material's Clover8Leaf, which turns with the music: its sharp valleys sit 0.464 of
 * the side from the centre (material3 1.5.0 `MaterialShapes.clover8`, normalized to the side), so every point within
 * [CLOVER_INNER_RADIUS] of the side stays on the artwork at any angle. A hair less, for the outline's antialiasing.
 */
internal const val CLOVER_INNER_RADIUS = 0.45f

/**
 * The same corner distance as [coverButtonCentre] for the clover: the button's whole circle (and [CoverButtonMargin]) inside
 * that innermost circle, on the cover's diagonal. Static: the clover turns, the buttons do not need to follow it.
 */
internal fun coverButtonCentreInClover(side: Dp): Dp {
    val reach = side * CLOVER_INNER_RADIUS - CoverButtonCircle / 2 - CoverButtonMargin
    return side / 2 - reach / kotlin.math.sqrt(2f)
}

/**
 * Owner 2026-12-09 (row 1035): «Letra» at the cover's bottom-left and the artist's ⭐ at its bottom-right, as small dark-glass
 * circles on the square cover [iad1tya.echo.music.ui.player.Thumbnail] draws in this slot (the slot less 24 dp at each side and
 * its shadow room above and below, centred). [star] null: no star (no artist); otherwise the song's artists as the chip reads
 * them (row 1035 review): all followed = filled, some = half, none = outline. [clover]: «Portada giratoria» is on, so the
 * circles sit inside the turning clover ([coverButtonCentreInClover]). 48 dp touch boxes.
 */
@Composable
internal fun AuraCoverCornerButtons(
    coverRadius: Dp,
    clover: Boolean,
    star: PlayerArtistFollow.Several?,
    lyricsLabel: String,
    starLabel: String,
    onLyrics: () -> Unit,
    onStar: () -> Unit,
    /** Row 1152: whether the two are drawn (false on a cover too small, and when they leave), for the ⋯ menu's own rows. */
    onDrawn: (Boolean) -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val reportDrawn by rememberUpdatedState(onDrawn)
    androidx.compose.foundation.layout.BoxWithConstraints(modifier) {
        val side = minOf(
            maxWidth - TidalPlayerMetrics.SideMargin * 2,
            maxHeight - iad1tya.echo.music.ui.player.TIDAL_COVER_SHADOW_ROOM * 2,
        )
        val centre = if (clover) coverButtonCentreInClover(side) else coverButtonCentre(coverRadius)
        // Too small a cover: no buttons (on the clover, too small for them to fit its innermost circle a touch apart).
        val tooSmall = if (clover) side - centre * 2 < AuraSpacing.MinTouchTarget * 2 else side < centre * 4
        if (tooSmall) return@BoxWithConstraints
        DisposableEffect(Unit) {
            reportDrawn(true)
            onDispose { reportDrawn(false) }
        }
        val half = AuraSpacing.MinTouchTarget / 2
        val left = (maxWidth - side) / 2 + centre - half
        val top = (maxHeight + side) / 2 - centre - half
        CoverCornerButton(AuraIcons.Lyrics, lyricsLabel, onLyrics, Modifier.offset(x = left, y = top))
        if (star != null) {
            CoverCornerButton(
                icon = when (star) {
                    PlayerArtistFollow.Several.ALL -> Icons.Rounded.Star
                    PlayerArtistFollow.Several.SOME -> Icons.AutoMirrored.Rounded.StarHalf
                    PlayerArtistFollow.Several.NONE -> Icons.Rounded.StarBorder
                },
                label = starLabel,
                onClick = onStar,
                modifier = Modifier.offset(x = left + side - centre * 2, y = top),
                // Row 836: what reaches the account answers a plain tap only, never a swipe across the cover ending on it.
                firstTap = false,
            )
        }
    }
}

@Composable
private fun CoverCornerButton(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    firstTap: Boolean = true,
) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .size(AuraSpacing.MinTouchTarget)
            .then(if (firstTap) Modifier.unstealableClick(onClick) else Modifier)
            .clickable(role = Role.Button, onClickLabel = label, onClick = onClick)
            .auraButtonName(label),
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier.size(CoverButtonCircle).background(Color.Black.copy(alpha = 0.45f), CircleShape),
        ) {
            Icon(imageVector = icon, contentDescription = null, tint = Color.White, modifier = Modifier.size(20.dp))
        }
    }
}
