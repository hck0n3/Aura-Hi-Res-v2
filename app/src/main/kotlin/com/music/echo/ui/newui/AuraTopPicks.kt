package iad1tya.echo.music.ui.newui

import android.graphics.Bitmap
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListLayoutInfo
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.currentStateAsState
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import coil3.request.crossfade
import coil3.request.transformations
import coil3.size.Size as CoilSize
import coil3.transform.Transformation
import com.music.innertube.models.AlbumItem
import iad1tya.echo.music.LocalDatabase
import iad1tya.echo.music.R
import iad1tya.echo.music.canvas.CanvasArtwork
import iad1tya.echo.music.constants.AlbumCanvasEnabledKey
import iad1tya.echo.music.constants.DataSaverEnabledKey
import iad1tya.echo.music.db.entities.Song
import iad1tya.echo.music.ui.player.CanvasArtworkPlayer
import iad1tya.echo.music.models.toMediaMetadata
import iad1tya.echo.music.ui.player.isVideoFrameCover
import iad1tya.echo.music.ui.player.rememberSongCover
import iad1tya.echo.music.ui.player.canvasStorefront
import iad1tya.echo.music.ui.player.rememberCanvasAnimationEnabled
import iad1tya.echo.music.ui.screens.rememberAlbumCanvas
import iad1tya.echo.music.ui.screens.rememberSongCanvas
import iad1tya.echo.music.ui.utils.resize
import iad1tya.echo.music.ui.utils.resizePlayerCover
import iad1tya.echo.music.ui.utils.tvFocusRestorer
import iad1tya.echo.music.utils.rememberDeviceThrottle
import iad1tya.echo.music.utils.rememberPerfGatedBoolean
import iad1tya.echo.music.utils.rememberPowerSaveMode
import iad1tya.echo.music.utils.rememberPreference
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlin.math.abs

/*
 * Owner 2026-12-09 (registry row 1025): «reemplaza mi carrusel grande del inicio por el de BitChord, clónalo». The new design's
 * Inicio opens on BitChord's «Top Picks» row instead of Aura's masked hero carousel: a plain snapping row of 3:4 portrait cards,
 * each 60 % of the row (at most 280 dp) so the next one peeks, the title above it. Fed only by what Inicio already loads:
 *  · BitChord's «latest release» card = the first of «Novedades de tus artistas» (the release radar; it leaves that shelf);
 *  · its personal station card = the hero's own list («Para ti», the time-of-day mix or the recents), played as one queue;
 *  · then every song the hero carousel had, one card each, with its tap (radio), its ⋯ and its long press (the song menu).
 * Row 1038 (owner 2026-12-09) gives the release and song cards Aura's animated cover; row 1054 shows it as BitChord's row does,
 * one card at a time ([rememberAuraTopPickSlots]). Row 1054 (owner-approved) adds BitChord's other cards — a mood, «& Similar
 * Artists», a featured artist with their video, the New Release Mix and a discovery station ([AuraTopPickExtraCard]) — built
 * once a day by [AuraTopPicksSource] (row 1621), only with data saver, Performance mode and offline all off; else the row is as above.
 *
 * Adapted from kushagrasinghx/bitchord@06b6585 (GPL-3.0), sharedUi/src/jvmSharedMain/kotlin/com/music/bitchord/ui/screens/
 * TopPicksShelf.kt (`TopPicksShelf`, `TopPickCard`, `CardCaption`, `ReleaseArt`, `ArtistCollageArt`).
 */

/** Width over height: the cards are a 3:4 portrait. */
private const val TOP_PICK_RATIO = 0.75f

/** A card's width: 60 % of the row, never wider than 280 dp. Pure. */
internal fun auraTopPickWidth(rowWidth: Dp): Dp = minOf(rowWidth * 0.60f, 280.dp)

private val TopPickShape = RoundedCornerShape(12.dp)
private val TopPickGutter = 16.dp

/** The line above the title on a photo card: white, let through. */
private val PhotoEyebrow = Color.White.copy(alpha = 0.62f)

/** The caption's wash over a release's blurred foot (built once, not per card). */
private val ReleaseFootWash = Brush.verticalGradient(
    0.6f to Color.Black.copy(alpha = 0.08f),
    1f to Color.Black.copy(alpha = 0.38f),
)

/** The square cover fades out over its last 22 %, into the blurred foot under it. */
private val ReleaseSleeveFade = Brush.verticalGradient(0.78f to Color.Black, 1f to Color.Transparent)

/** The station card's backdrops, one per title and the same one every day (BitChord's collage palettes). */
private val StationCaptionWash = Brush.verticalGradient(0.5f to Color.Transparent, 1f to Color.Black.copy(alpha = 0.62f))

private class StationPalette(val top: Color, val bottom: Color, val eyebrow: Color)

private val StationPalettes = listOf(
    StationPalette(Color(0xFF8F3F00), Color(0xFFFF6A0F), Color(0xFFFFC48A)),
    StationPalette(Color(0xFF2D8A20), Color(0xFF4FD22C), Color(0xFFCBFFA3)),
    StationPalette(Color(0xFF173E9E), Color(0xFF2F7BFF), Color(0xFFC0D8FF)),
    StationPalette(Color(0xFF4A1E99), Color(0xFF8A4BFF), Color(0xFFDCC8FF)),
    StationPalette(Color(0xFF0B6E6E), Color(0xFF14B8A6), Color(0xFFB5FFF3)),
    StationPalette(Color(0xFF8E1426), Color(0xFFF0364F), Color(0xFFFFC4CC)),
)

/**
 * The new design's «Top Picks» row: [title] above it (with Aura's «Reproducir todo»), then the [release] card when there is
 * one, the station card of [songs] (two or more) and one card per song. One card's animated cover moves at a time (rows 1038 /
 * 1054, one video at most); the blurred foot of a cover is blurred once by the image loader (row 1054), never a live blur.
 */
@Composable
internal fun AuraTopPicksShelf(
    title: String,
    release: AlbumItem?,
    songs: List<Song>,
    activeId: String?,
    isPlaying: Boolean,
    onReleaseClick: (AlbumItem) -> Unit,
    onReleaseLongClick: (AlbumItem) -> Unit,
    onPlayList: () -> Unit,
    onSongClick: (Song) -> Unit,
    onSongLongClick: (Song) -> Unit,
    modifier: Modifier = Modifier,
    /** Row 1031: the heading when it is not [title] (BitChord's «Top Picks for You»); [title] still names the station and the queue. */
    heading: String? = null,
    /**
     * Row 1054: BitChord's other cards after the release, in their order, the station card among them ([AuraTopPicksSource]);
     * null = the row as before (release, station, songs).
     */
    extras: List<AuraTopPickExtra>? = null,
    /** Row 1054: a tap on one of [extras], with the title it showed (the queue's name). */
    onPlayExtra: (AuraTopPickExtra, String) -> Unit = { _, _ -> },
    /** Row 2305: another animated cover of Inicio is up («Tu sonido de hoy»'s photo): the row's waits, one video player at a time. */
    videoHeld: () -> Boolean = { false },
) {
    Column(modifier.padding(bottom = 26.dp)) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = TopPickGutter, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            // Row 1107 (owner 2026-12-12, «C · Revista»): on a phone, the small grey capitals of every shelf of Inicio.
            if (auraBitChordHomePhone()) AuraRevistaShelfTitle(heading ?: title, Modifier.weight(1f)) else Text(
                text = heading ?: title,
                style = AuraType.RowTitle,
                color = AuraPalette.OnGround,
                maxLines = 2,
                overflow = AuraDefaultOverflow,
                modifier = Modifier.weight(1f),
            )
            AuraIconButton(
                icon = AuraIcons.Play,
                contentDescription = stringResource(R.string.play_all),
                onClick = onPlayList,
                size = 17.dp,
                tint = AuraPalette.Teal,
            )
        }
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val cardWidth = auraTopPickWidth(maxWidth)
            val (listState, fling) = rememberAuraShelfFlingBehavior()
            val slots = rememberAuraTopPickSlots(listState, remember(release?.id, songs, extras) { Any() }, videoHeld)
            // Row 1038: each card follows the switch of the page whose animated cover it shows — the release the album page's
            // (AuraAlbumScreen: «Mostrar lienzo del álbum», off with Ahorro de datos or the battery saver), a song the player's;
            // both stop while the phone reports overheating, as the player's does.
            val albumCanvasPref by rememberPerfGatedBoolean(key = AlbumCanvasEnabledKey, defaultValue = false)
            val dataSaver by rememberPreference(key = DataSaverEnabledKey, defaultValue = false)
            val powerSave = rememberPowerSaveMode()
            val deviceThrottle = rememberDeviceThrottle()
            val albumMotion = albumCanvasPref && !dataSaver && !powerSave && !deviceThrottle
            val songMotion = rememberCanvasAnimationEnabled()
            // Row 1678 (fresh review): on Inicio, the song cards at least half inside the row count as shown (no-op elsewhere).
            val seen = rememberAuraHomeSeen(listState, { listState.isScrollInProgress }) {
                listState.auraSeenKeys().mapNotNull { key -> key.removePrefix("top_pick_song_").takeIf { it != key }?.substringAfter('_') }
            }
            LazyRow(
                state = listState,
                flingBehavior = fling,
                contentPadding = PaddingValues(horizontal = TopPickGutter),
                horizontalArrangement = Arrangement.spacedBy(14.dp),
                modifier = Modifier
                    .then(seen)
                    .fillMaxWidth()
                    .passVerticalToParent(listState)
                    .tvFocusRestorer(),
            ) {
                if (release != null) {
                    val releaseKey = "top_pick_release_${release.id}"
                    item(key = releaseKey, contentType = "top_pick_release") {
                        AuraTopPickReleaseCard(
                            album = release,
                            moving = albumMotion && slots.looked[releaseKey] == true,
                            slot = slots.slot(releaseKey),
                            onClick = { onReleaseClick(release) },
                            onLongClick = { onReleaseLongClick(release) },
                            modifier = Modifier.width(cardWidth),
                        )
                    }
                }
                (extras ?: listOf(AuraTopPickExtra.Station)).forEach { extra ->
                    if (extra == AuraTopPickExtra.Station) {
                        if (songs.size >= 2) {
                            item(key = "top_pick_station", contentType = "top_pick_station") {
                                AuraTopPickStationCard(
                                    title = title,
                                    madeForYou = title == stringResource(R.string.home_for_you),
                                    songs = songs,
                                    onClick = onPlayList,
                                    modifier = Modifier.width(cardWidth),
                                )
                            }
                        }
                    } else {
                        item(key = extra.key, contentType = "top_pick_extra") {
                            AuraTopPickExtraCard(
                                extra = extra,
                                moving = songMotion && slots.looked[extra.key] == true,
                                slot = slots.slot(extra.key),
                                onClick = { shown -> onPlayExtra(extra, shown) },
                                modifier = Modifier.width(cardWidth),
                            )
                        }
                    }
                }
                itemsIndexed(songs, key = { index, song -> "top_pick_song_${index}_${song.id}" }) { index, song ->
                    val songKey = "top_pick_song_${index}_${song.id}"
                    AuraTopPickSongCard(
                        originalSong = song,
                        moving = songMotion && slots.looked[songKey] == true,
                        slot = slots.slot(songKey),
                        activeId = activeId,
                        isPlaying = isPlaying,
                        onClick = onSongClick,
                        onLongClick = onSongLongClick,
                        modifier = Modifier.width(cardWidth),
                    )
                }
            }
        }
    }
}

/**
 * Row 1054 (owner 2026-12-09: «las funciones de ese carrusel deben ser idénticas … hasta cómo muestra las portadas animadas»):
 * BitChord's `ClipSlot` — one card's share of the row's single clip: whether it [mayPlay] (it holds the slot), whether Inicio is
 * [shown] (its destination resumed, the full player not over it), whether the row is [scrolling], and where the card says
 * whether it has a clip at all ([onClipFound]).
 */
private class AuraTopPickSlot(
    val mayPlay: Boolean,
    val shown: Boolean,
    val scrolling: () -> Boolean,
    val onClipFound: (Boolean) -> Unit,
    private val videoHeld: () -> Boolean,
) {
    /** Row 2305: the slot as a clip sees it: with another one up on Inicio it lets go of its player, as when Inicio is not shown. */
    fun forVideo() = AuraTopPickSlot(mayPlay, shown && !videoHeld(), scrolling, onClipFound, videoHeld)
}

/** The row's clip bookkeeping: which cards have been in view at rest ([looked]: only those look their clip up), and each card's slot. */
private class AuraTopPickSlots(
    val looked: Map<Any, Boolean>,
    private val owner: Any?,
    private val shown: Boolean,
    private val scrolling: () -> Boolean,
    private val hasClip: MutableMap<Any, Boolean>,
    private val videoHeld: () -> Boolean,
) {
    fun slot(key: Any) = AuraTopPickSlot(
        mayPlay = key == owner,
        shown = shown,
        scrolling = scrolling,
        onClipFound = { found -> hasClip[key] = found },
        videoHeld = videoHeld,
    )
}

/**
 * Row 1054 — BitChord's `TopPicksShelf` clip handling. The slot goes to the card most fully in view among those that turned out to
 * have a clip (the earlier one on a tie; [auraTopPickClipOwner]), and is handed on only once a swipe has come to rest, so no
 * decoder starts for every card the row slides past. A card looks its clip up only once it has been in view at rest with Inicio
 * shown (row 1038: nothing is looked up mid-swipe). [generation] changes with the row's content and starts the bookkeeping afresh.
 */
@Composable
private fun rememberAuraTopPickSlots(listState: LazyListState, generation: Any, videoHeld: () -> Boolean): AuraTopPickSlots {
    val lifecycleState by LocalLifecycleOwner.current.lifecycle.currentStateAsState()
    val shown = lifecycleState.isAtLeast(Lifecycle.State.RESUMED) && !AuraCoverFocus.playerCoversPage
    val shownNow by rememberUpdatedState(shown)
    val hasClip = remember(generation) { mutableStateMapOf<Any, Boolean>() }
    val looked = remember(generation) { mutableStateMapOf<Any, Boolean>() }
    var owner by remember(generation) { mutableStateOf<Any?>(null) }
    LaunchedEffect(listState, generation) {
        snapshotFlow {
            Triple(listState.isScrollInProgress, listState.layoutInfo.visibleItemsInfo.map { it.key }, auraTopPickClipOwner(listState.layoutInfo, hasClip))
        }.collect { (scrolling, visible, next) ->
            if (!scrolling) {
                if (shownNow) visible.forEach { looked[it] = true }
                owner = next
            }
        }
    }
    val scrolling = remember(listState) { { listState.isScrollInProgress } }
    return AuraTopPickSlots(looked = looked, owner = owner, shown = shown, scrolling = scrolling, hasClip = hasClip, videoHeld = videoHeld)
}

/** BitChord's `clipOwner`: of the cards in view with a clip, the one most fully in view, the earlier on a tie; null when none. Pure. */
private fun auraTopPickClipOwner(layout: LazyListLayoutInfo, hasClip: Map<Any, Boolean>): Any? {
    val start = layout.viewportStartOffset
    val end = layout.viewportEndOffset
    return layout.visibleItemsInfo
        .filter { hasClip[it.key] == true && it.size > 0 }
        .maxByOrNull { (minOf(it.offset + it.size, end) - maxOf(it.offset, start)).toFloat() / it.size }
        ?.key
}

/** BitChord's CLIP_START_DELAY_MS: once nothing stands in the clip's way, the wait before its player is built. */
private const val AURA_TOP_PICK_CLIP_START_DELAY_MS = 400L

/** BitChord's CLIP_RELEASE_DELAY_MS: how long a clip stays mounted, paused, once Inicio stops being shown, before it is let go. */
private const val AURA_TOP_PICK_CLIP_RELEASE_DELAY_MS = 1_000L

/**
 * A card's animated cover over its square, as BitChord's `CardMotion` shows it: the card reports whether it has one; only the
 * card holding the row's slot builds its player, [AURA_TOP_PICK_CLIP_START_DELAY_MS] after the slot is its and the row is at rest;
 * a swipe or the full player passing over only pauses it, and it is let go [AURA_TOP_PICK_CLIP_RELEASE_DELAY_MS] after Inicio stops
 * being shown, or at once when the slot moves on. The loop is the album page's and the player's own [CanvasArtworkPlayer] (muted,
 * cached on disk, fading in over the still on its first frame). Held still under Inicio's top blur (row 1032's watch), so that blur
 * is never redone each frame.
 */
@Composable
private fun AuraTopPickCanvas(artwork: CanvasArtwork?, cardSlot: AuraTopPickSlot) {
    val slot = cardSlot.forVideo()
    val clip = artwork?.takeIf { !it.preferredAnimationUrl.isNullOrBlank() }
    val reportFound by rememberUpdatedState(slot.onClipFound)
    val found = clip != null
    DisposableEffect(found) {
        reportFound(found)
        onDispose { reportFound(false) }
    }
    if (clip == null) return
    var mounted by remember { mutableStateOf(false) }
    LaunchedEffect(slot.shown, slot.mayPlay) {
        when {
            !slot.mayPlay -> mounted = false
            slot.shown -> if (!mounted) {
                delay(AURA_TOP_PICK_CLIP_START_DELAY_MS)
                snapshotFlow { slot.scrolling() }.first { !it }
                mounted = true
            }
            else -> {
                delay(AURA_TOP_PICK_CLIP_RELEASE_DELAY_MS)
                mounted = false
            }
        }
    }
    if (!mounted) return
    var underTopFade by remember { mutableStateOf(false) }
    val onUnderTopFade = remember { { covered: Boolean -> underTopFade = covered } }
    CanvasArtworkPlayer(
        primaryUrl = clip.animated,
        fallbackUrl = clip.videoUrl,
        isPlaying = slot.shown && !slot.scrolling() && !underTopFade,
        modifier = Modifier.fillMaxSize().auraTopFadeCoverWatch(onUnderTopFade),
    )
}

/** The frame every card shares: 3:4, 12 dp corners, a thin line, the cover's placeholder behind. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun AuraTopPickFrame(
    seed: String,
    clickLabel: String,
    onClick: () -> Unit,
    onLongClick: (() -> Unit)?,
    modifier: Modifier,
    content: @Composable androidx.compose.foundation.layout.BoxScope.() -> Unit,
) {
    val placeholder = remember(seed) { AuraPalette.coverPlaceholder(seed) }
    Box(
        modifier = modifier
            .aspectRatio(TOP_PICK_RATIO)
            .clip(TopPickShape)
            // Row 1031: BitChord's `thumbnailBorder` (1 dp of the page's ink at 15 %: white on the dark ground).
            .border(1.dp, AuraPalette.OnGround.copy(alpha = 0.15f), TopPickShape)
            .background(placeholder)
            .combinedClickable(onClick = onClick, onClickLabel = clickLabel, onLongClick = onLongClick),
        content = content,
    )
}

/** What a card says: the small line, the title (two lines) and an optional line under it — BitChord's caption. */
@Composable
private fun AuraTopPickCaption(
    eyebrow: String,
    title: String,
    subtitle: String?,
    eyebrowColor: Color,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(start = 16.dp, end = 16.dp, bottom = 16.dp),
    ) {
        if (eyebrow.isNotBlank()) {
            Text(text = eyebrow, style = AuraType.MiniArtist, color = eyebrowColor, maxLines = 1, overflow = AuraDefaultOverflow)
        }
        Text(
            text = title,
            // Row 1054: BitChord's titleMedium tracking (0.05 sp) kept, as its card title does.
            style = AuraType.RowTitle.copy(fontSize = 17.sp, lineHeight = 21.sp, letterSpacing = 0.05.sp),
            color = Color.White,
            maxLines = 2,
            overflow = AuraDefaultOverflow,
        )
        if (!subtitle.isNullOrBlank()) {
            Text(
                text = subtitle,
                style = AuraType.MiniArtist,
                color = Color.White.copy(alpha = 0.86f),
                maxLines = 2,
                overflow = AuraDefaultOverflow,
            )
        }
    }
}

/** The widest card in pixels (280 dp), at most 2048: what the covers of the row are asked for. */
@Composable
private fun auraTopPickCardPx(): Int = with(LocalDensity.current) { auraTopPickWidth(Dp.Infinity).roundToPx() }.coerceAtMost(2048)

/** The video frames (their stored URL) whose maxresdefault YouTube does not have, for the app's run. */
private val TopPickMissingFrames: MutableSet<String> = java.util.concurrent.ConcurrentHashMap.newKeySet()

/**
 * A release's artwork as BitChord draws it: the cover whole as a square at the top, fading out over its last stretch into a
 * blurred copy of its foot that fills the bottom 42 %, toned down toward the caption. Row 1054: the foot is BitChord's
 * [AuraTopPickFootBlur] (the cover's lower 40 %, 48 px wide, box-blurred), done once as it loads and drawn as a still.
 */
@Composable
private fun AuraTopPickReleaseArt(url: String?, motion: (@Composable () -> Unit)? = null) {
    val context = LocalContext.current
    val dataSaver by rememberPreference(key = DataSaverEnabledKey, defaultValue = false)
    // Owner 2026-12-21 («las portadas en la máxima calidad»): the widest card's pixels at JPEG quality 95, not the 544 px list file
    // stretched over it; a video's frame from its 1280×720 maxresdefault, down to hqdefault where YouTube has none.
    val cardPx = auraTopPickCardPx()
    // Remembered for the app's run, so a card scrolled back into view does not ask again for a frame YouTube does not have.
    var frameMissing by remember(url) { mutableStateOf(url != null && url in TopPickMissingFrames) }
    // Row 1054: with no cover, the card is still BitChord's — black, the caption's wash, the clip if there is one — not bare.
    val sharp = url?.let {
        when {
            iad1tya.echo.music.utils.LeanMode.isOn() -> it.resize(320, 320)
            dataSaver -> it.resize(640, 640)
            isVideoFrameCover(it) && !frameMissing ->
                upgradeAuraYoutubeCover(it).substringBefore('?').replace(Regex("hqdefault\\.(jpg|webp)"), "maxresdefault.$1")
            isVideoFrameCover(it) -> upgradeAuraYoutubeCover(it)
            else -> it.resizePlayerCover(cardPx)
        }
    }
    val sharpRequest = remember(sharp) {
        sharp?.let { data ->
            ImageRequest.Builder(context)
                .data(data)
                .listener(
                    onError = { _, _ ->
                        if (data.contains("maxresdefault")) {
                            url?.let(TopPickMissingFrames::add)
                            frameMissing = true
                        }
                    },
                    // YouTube may answer a missing maxresdefault with a 120×90 grey placeholder instead of a 404 (Thumbnail.kt).
                    onSuccess = { _, result ->
                        if (data.contains("maxresdefault") && result.image.width < 400) {
                            url?.let(TopPickMissingFrames::add)
                            frameMissing = true
                        }
                    },
                )
                .build()
        }
    }
    // Review of row 1054: the foot is asked for only once the sharp cover has loaded, so it decodes the file the sharp one just
    // put in the disk cache (the same URL) instead of downloading the same cover a second time alongside it on a cold cache.
    var sharpLoaded by remember(sharp) { mutableStateOf(false) }
    val foot = remember(sharp, sharpLoaded) {
        sharp ?: return@remember null
        if (!sharpLoaded) return@remember null
        ImageRequest.Builder(context)
            .data(sharp)
            // BitChord's BACKDROP_SOURCE_PX: a 160 px decode of the sharp cover's own cached file.
            .size(160, 160)
            .transformations(AuraTopPickFootBlur)
            .memoryCacheKey("aura_top_pick_foot:$url")
            .crossfade(false)
            .build()
    }
    Box(Modifier.fillMaxSize().background(Color.Black)) {
        AsyncImage(
            model = foot,
            contentDescription = null,
            contentScale = ContentScale.FillBounds,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .fillMaxHeight(0.42f),
        )
        Box(Modifier.fillMaxSize().background(ReleaseFootWash))
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(1f)
                // Offscreen so the fade cuts the cover alone; drawn once unless the card's animated cover plays in it (row 1038).
                .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
                .drawWithContent {
                    drawContent()
                    drawRect(ReleaseSleeveFade, blendMode = BlendMode.DstIn)
                },
        ) {
            AsyncImage(
                // The hero's decode sizes (lean mode, registry 395: 320 px).
                model = sharpRequest,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                onSuccess = { sharpLoaded = true },
                modifier = Modifier.fillMaxSize(),
            )
            motion?.invoke()
        }
    }
}

/**
 * Row 1054 (owner 2026-12-09: «no es el mismo blur de BitChord»): BitChord's `BackdropBlur`, as is. The lower [STRIP] of the
 * cover, shrunk to [WIDTH] px across and box-blurred [PASSES] times each way (close to a Gaussian): about a millisecond, once,
 * on the image loader's thread; the memory cache keeps the result, so nothing is blurred per frame.
 */
private object AuraTopPickFootBlur : Transformation() {
    private const val STRIP = 0.4f
    private const val WIDTH = 48
    private const val RADIUS = 3
    private const val PASSES = 3

    override val cacheKey = "backdropBlur:$STRIP:$WIDTH:$RADIUS:$PASSES"

    override suspend fun transform(input: Bitmap, size: CoilSize): Bitmap {
        val top = (input.height * (1f - STRIP)).toInt().coerceIn(0, input.height - 1)
        val height = ((input.height - top) * WIDTH / input.width.toFloat()).toInt().coerceAtLeast(4)
        val software = if (input.config == Bitmap.Config.HARDWARE) input.copy(Bitmap.Config.ARGB_8888, false) else input
        val strip = Bitmap.createBitmap(software, 0, top, software.width, software.height - top)
        val small = Bitmap.createScaledBitmap(strip, WIDTH, height, true)
        val pixels = IntArray(WIDTH * height)
        small.getPixels(pixels, 0, WIDTH, 0, 0, WIDTH, height)
        repeat(PASSES) {
            boxBlur(pixels, WIDTH, height, RADIUS, horizontal = true)
            boxBlur(pixels, WIDTH, height, RADIUS, horizontal = false)
        }
        return Bitmap.createBitmap(pixels, WIDTH, height, Bitmap.Config.ARGB_8888)
    }

    /** One pass of a running-sum box blur along rows or columns, edges clamped. */
    private fun boxBlur(pixels: IntArray, width: Int, height: Int, radius: Int, horizontal: Boolean) {
        val lines = if (horizontal) height else width
        val length = if (horizontal) width else height
        val line = IntArray(length)
        val window = radius * 2 + 1
        for (l in 0 until lines) {
            fun at(i: Int) = if (horizontal) l * width + i else i * width + l
            for (i in 0 until length) line[i] = pixels[at(i)]
            var r = 0
            var g = 0
            var b = 0
            for (k in -radius..radius) {
                val p = line[k.coerceIn(0, length - 1)]
                r += p shr 16 and 0xFF
                g += p shr 8 and 0xFF
                b += p and 0xFF
            }
            for (i in 0 until length) {
                pixels[at(i)] = (0xFF shl 24) or ((r / window) shl 16) or ((g / window) shl 8) or (b / window)
                val out = line[(i - radius).coerceIn(0, length - 1)]
                val inn = line[(i + radius + 1).coerceIn(0, length - 1)]
                r += (inn shr 16 and 0xFF) - (out shr 16 and 0xFF)
                g += (inn shr 8 and 0xFF) - (out shr 8 and 0xFF)
                b += (inn and 0xFF) - (out and 0xFF)
            }
        }
    }
}

/** BitChord's latest-release card: «Nuevo de …», the release's title, its year; a tap opens it, a long press its menu. */
@Composable
private fun AuraTopPickReleaseCard(
    album: AlbumItem,
    /**
     * Rows 1038 / 1054: this card may look up its animated cover (the album page's search and cache, else the artist's): its
     * switch is on and it has been in view at rest; [slot] says whether it plays.
     */
    moving: Boolean,
    slot: AuraTopPickSlot,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    modifier: Modifier,
) {
    val artists = album.artists?.joinToString { it.name }.orEmpty()
    AuraTopPickFrame(seed = album.id, clickLabel = album.title, onClick = onClick, onLongClick = onLongClick, modifier = modifier) {
        AuraTopPickReleaseArt(
            url = album.thumbnail,
            motion = if (moving) {
                {
                    AuraTopPickCanvas(
                        rememberAlbumCanvas(album.title, album.artists?.firstOrNull()?.name, rememberNone = true, artistFallback = true),
                        slot,
                    )
                }
            } else null,
        )
        AuraTopPickCaption(
            eyebrow = if (artists.isNotBlank()) {
                stringResource(R.string.aura_top_pick_new_from, artists)
            } else {
                stringResource(R.string.home_new_from_artists)
            },
            title = album.title,
            subtitle = album.year?.toString(),
            eyebrowColor = PhotoEyebrow,
            modifier = Modifier.align(Alignment.BottomStart),
        )
    }
}

/**
 * BitChord's personal-station card, for the hero's own list: «Hecho para ti» over its title; a tap plays the whole list (the
 * same as «Reproducir todo»). BitChord draws an animated canvas here; this one is still: the list's first covers in circles
 * on a colour that brightens toward the caption (BitChord's «artist & similar» collage).
 */
@Composable
private fun AuraTopPickStationCard(
    title: String,
    madeForYou: Boolean,
    songs: List<Song>,
    onClick: () -> Unit,
    modifier: Modifier,
) {
    val palette = StationPalettes[Math.floorMod(title.hashCode(), StationPalettes.size)]
    val covers = remember(songs) { songs.mapNotNull { it.song.thumbnailUrl }.distinct().take(3) }
    val dataSaver by rememberPreference(key = DataSaverEnabledKey, defaultValue = false)
    val circlePx = auraTopPickCardPx() * 2 / 3
    AuraTopPickFrame(seed = title, clickLabel = title, onClick = onClick, onLongClick = null, modifier = modifier) {
        BoxWithConstraints(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(palette.top, palette.bottom)))) {
            val w = maxWidth
            val h = maxHeight
            // Centre x, centre y (shares of the card) and diameter (of its width), as BitChord's collage.
            val slots = when (covers.size) {
                0 -> emptyList()
                1 -> listOf(Triple(0.5f, 0.34f, 0.66f))
                2 -> listOf(Triple(0.40f, 0.28f, 0.60f), Triple(0.72f, 0.52f, 0.36f))
                else -> listOf(Triple(0.37f, 0.257f, 0.594f), Triple(0.76f, 0.48f, 0.333f), Triple(0.457f, 0.608f, 0.29f))
            }
            slots.zip(covers).forEach { (slot, url) ->
                val (cx, cy, d) = slot
                val diameter = w * d
                AsyncImage(
                    model = if (dataSaver || iad1tya.echo.music.utils.LeanMode.isOn()) url.resize(320, 320) else url.resizePlayerCover(circlePx),
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .offset(x = w * cx - diameter / 2, y = h * cy - diameter / 2)
                        .size(diameter)
                        .clip(CircleShape)
                        .background(Color.Black.copy(alpha = 0.18f)),
                )
            }
        }
        Box(Modifier.fillMaxSize().background(StationCaptionWash))
        AuraTopPickCaption(
            eyebrow = if (madeForYou) stringResource(R.string.aura_top_pick_made_for_you) else "",
            title = title,
            subtitle = null,
            eyebrowColor = palette.eyebrow,
            modifier = Modifier.align(Alignment.BottomStart),
        )
    }
}

/** BitChord's eyebrow on its discovery station card. */
private val DiscoveryEyebrow = Color(0xFFCDBDFF)

/** BitChord's featured-artist card: the caption on the photo's own darkened foot, not on a band of flat black. */
private val FeaturedFootShade = Brush.verticalGradient(
    0.45f to Color.Transparent,
    0.72f to Color.Black.copy(alpha = 0.45f),
    1f to Color.Black.copy(alpha = 0.82f),
)

/** BitChord's `croppedAt`: a YouTube photo cut to the card's shape by Google's image server (`-p` crops around the subject). Pure. */
private val GoogleSizeSuffix = Regex("""=w\d+-h\d+[^/?]*$""")

internal fun auraTopPickCropped(url: String, width: Int, height: Int = width): String =
    if (GoogleSizeSuffix.containsMatchIn(url)) url.replace(GoogleSizeSuffix, "=w$width-h$height-p-l90-rj") else url.resize(maxOf(width, height), maxOf(width, height))

/**
 * Row 1054: whether a drawn card (mood, discovery) moves now. It counts as a card with a clip, so it takes the row's one motion
 * slot as a video does, and its drawing moves only while it holds it, Inicio is shown and the row is at rest — one card moving at a
 * time, where BitChord moves every drawn card in view (battery, rule 7). The drawing itself also holds still while its top is
 * under Inicio's top blur (AuraTopPickMoodArt.kt, row 1032's watch).
 */
@Composable
private fun auraTopPickDrawnMotion(moving: Boolean, slot: AuraTopPickSlot): Boolean {
    val reportFound by rememberUpdatedState(slot.onClipFound)
    DisposableEffect(moving) {
        reportFound(moving)
        onDispose { reportFound(false) }
    }
    return moving && slot.mayPlay && slot.shown && !slot.scrolling()
}

/**
 * Row 1054 (owner 2026-12-09): the cards of BitChord's row that Aura's lacked, drawn as BitChord draws them, with its texts. A tap
 * plays the card's queue ([AuraTopPicksSource.queue]), named with the title shown. No long press (BitChord's opens its own menus,
 * Aura has none for these). Adapted from kushagrasinghx/BitChord (GPL-3.0), TopPicksShelf.kt (`cardText`, `TopPickCard`).
 */
@Composable
private fun AuraTopPickExtraCard(
    extra: AuraTopPickExtra,
    moving: Boolean,
    slot: AuraTopPickSlot,
    onClick: (String) -> Unit,
    modifier: Modifier,
) {
    when (extra) {
        AuraTopPickExtra.Station -> Unit
        is AuraTopPickExtra.Mood -> {
            val style = extra.mood.style()
            val title = stringResource(extra.mood.titleRes())
            val animate = auraTopPickDrawnMotion(moving, slot)
            AuraTopPickFrame(seed = title, clickLabel = title, onClick = { onClick(title) }, onLongClick = null, modifier = modifier) {
                AuraTopPickMoodArt(extra.mood, animate = animate, modifier = Modifier.fillMaxSize())
                AuraTopPickCaption(
                    eyebrow = stringResource(R.string.aura_top_pick_mood_for_you),
                    title = title,
                    subtitle = stringResource(extra.mood.lineRes()),
                    eyebrowColor = style.eyebrow,
                    modifier = Modifier.align(Alignment.BottomStart),
                )
            }
        }
        is AuraTopPickExtra.Discovery -> {
            val title = stringResource(R.string.aura_top_pick_discovery_station)
            val animate = auraTopPickDrawnMotion(moving, slot)
            AuraTopPickFrame(seed = title, clickLabel = title, onClick = { onClick(title) }, onLongClick = null, modifier = modifier) {
                AuraTopPickDiscoveryArt(animate = animate, modifier = Modifier.fillMaxSize())
                AuraTopPickCaption(
                    eyebrow = stringResource(R.string.aura_top_pick_made_for_you),
                    title = title,
                    subtitle = null,
                    eyebrowColor = DiscoveryEyebrow,
                    modifier = Modifier.align(Alignment.BottomStart),
                )
            }
        }
        is AuraTopPickExtra.Similar -> {
            val name = extra.artist.name
            val title = stringResource(R.string.aura_top_pick_and_similar, name)
            // BitChord's `collagePalette`: abs(hash) % n, written so that Int.MIN_VALUE cannot go negative.
            val palette = StationPalettes[abs(name.hashCode() % StationPalettes.size)]
            AuraTopPickFrame(seed = name, clickLabel = title, onClick = { onClick(title) }, onLongClick = null, modifier = modifier) {
                BoxWithConstraints(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(palette.top, palette.bottom)))) {
                    val w = maxWidth
                    val h = maxHeight
                    val spots = when (extra.images.size) {
                        0 -> emptyList()
                        1 -> listOf(Triple(0.5f, 0.34f, 0.66f))
                        2 -> listOf(Triple(0.40f, 0.28f, 0.60f), Triple(0.72f, 0.52f, 0.36f))
                        else -> listOf(Triple(0.37f, 0.257f, 0.594f), Triple(0.76f, 0.48f, 0.333f), Triple(0.457f, 0.608f, 0.29f))
                    }
                    spots.zip(extra.images).forEach { (spot, url) ->
                        val (cx, cy, d) = spot
                        val diameter = w * d
                        AsyncImage(
                            // BitChord's HEADER_ART_PX (720) for the big circle, CARD_ART_PX (480) for the small ones.
                            model = auraTopPickCropped(url, if (d > 0.5f) 720 else 480),
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .offset(x = w * cx - diameter / 2, y = h * cy - diameter / 2)
                                .size(diameter)
                                .clip(CircleShape)
                                .background(Color.Black.copy(alpha = 0.18f)),
                        )
                    }
                }
                AuraTopPickCaption(
                    eyebrow = stringResource(R.string.aura_top_pick_featuring, name),
                    title = title,
                    subtitle = null,
                    eyebrowColor = palette.eyebrow,
                    modifier = Modifier.align(Alignment.BottomStart),
                )
            }
        }
        is AuraTopPickExtra.Featured -> {
            val artist = extra.artist
            AuraTopPickFrame(seed = artist.name, clickLabel = artist.name, onClick = { onClick(artist.name) }, onLongClick = null, modifier = modifier) {
                AsyncImage(
                    model = auraTopPickCropped(artist.photo, auraTopPickCardPx(), auraTopPickCardPx() * 4 / 3),
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
                // BitChord's `CardMotion(pick.artistMotion())`: the artist's motion background across the whole card, looked up only
                // once the card has been in view at rest, and played only while it holds the row's one slot. Apple Music's artist
                // background, only from the Apple artist proven to be this one (same name and a title in common, as BitChord checks):
                // a homonym's video is never shown, the photo stays ([AuraTopPicksSource.featuredMotion]).
                if (moving) {
                    val motion by produceState<CanvasArtwork?>(null, artist.id) {
                        value = AuraTopPicksSource.featuredMotion(artist, canvasStorefront())
                    }
                    AuraTopPickCanvas(motion, slot)
                }
                Box(Modifier.fillMaxSize().background(FeaturedFootShade))
                AuraTopPickCaption(
                    eyebrow = stringResource(R.string.aura_top_pick_featuring, artist.name),
                    title = artist.name,
                    subtitle = artist.audience,
                    eyebrowColor = PhotoEyebrow,
                    modifier = Modifier.align(Alignment.BottomStart),
                )
            }
        }
        is AuraTopPickExtra.NewReleaseMix -> {
            val mix = extra.mix
            AuraTopPickFrame(seed = mix.id, clickLabel = mix.title, onClick = { onClick(mix.title) }, onLongClick = null, modifier = modifier) {
                // A mix is a playlist: BitChord gives it the release card's blurred foot but no moving sleeve.
                AuraTopPickReleaseArt(mix.thumbnail)
                AuraTopPickCaption(
                    eyebrow = stringResource(R.string.aura_top_pick_made_for_you),
                    title = mix.title,
                    subtitle = mix.subtitleRuns?.joinToString("")?.takeIf { it.isNotBlank() } ?: mix.author?.name,
                    eyebrowColor = PhotoEyebrow,
                    modifier = Modifier.align(Alignment.BottomStart),
                )
            }
        }
    }
}

/**
 * One song of the hero, as a BitChord release card: its artists over its title. Keeps what the hero's card had: the playing
 * bars, the ⋯ (the song menu, also on a long press, owner 2026-10-18 «quiero los tres puntos») and the tap (its radio).
 */
@Composable
private fun AuraTopPickSongCard(
    originalSong: Song,
    /** Rows 1038 / 1054: this card may look up its animated cover (its album's, else its artist's, as the player finds it); [slot] says whether it plays. */
    moving: Boolean,
    slot: AuraTopPickSlot,
    activeId: String?,
    isPlaying: Boolean,
    onClick: (Song) -> Unit,
    onLongClick: (Song) -> Unit,
    modifier: Modifier,
) {
    val database = LocalDatabase.current
    val song by remember(originalSong.id) { database.song(originalSong.id) }.collectAsState(initial = originalSong)
    val current = song ?: originalSong
    AuraTopPickFrame(
        seed = current.id,
        clickLabel = current.song.title,
        onClick = { onClick(current) },
        onLongClick = { onLongClick(current) },
        modifier = modifier,
    ) {
        AuraTopPickReleaseArt(
            url = rememberSongCover(current.song.thumbnailUrl, current.toMediaMetadata()),
            motion = if (moving) {
                { AuraTopPickCanvas(rememberSongCanvas(current), slot) }
            } else null,
        )
        if (current.id == activeId && isPlaying) {
            AuraPlayingBars(modifier = Modifier.align(Alignment.TopStart).padding(10.dp))
        }
        Box(
            modifier = Modifier
                .align(Alignment.TopEnd)
                .size(48.dp)
                .clip(CircleShape)
                .auraClickableInternal(onClick = { onLongClick(current) }, contentDescription = stringResource(R.string.more_options)),
            contentAlignment = Alignment.Center,
        ) {
            Box(
                modifier = Modifier
                    .size(32.dp)
                    .clip(CircleShape)
                    .background(Color.Black.copy(alpha = 0.45f)),
                contentAlignment = Alignment.Center,
            ) {
                AuraIconGlyph(
                    icon = AuraIcons.More,
                    contentDescription = stringResource(R.string.more_options),
                    size = 18.dp,
                    tint = Color.White,
                )
            }
        }
        AuraTopPickCaption(
            eyebrow = current.artists.joinToString { it.name },
            title = current.song.title,
            subtitle = null,
            eyebrowColor = PhotoEyebrow,
            modifier = Modifier.align(Alignment.BottomStart),
        )
    }
}
