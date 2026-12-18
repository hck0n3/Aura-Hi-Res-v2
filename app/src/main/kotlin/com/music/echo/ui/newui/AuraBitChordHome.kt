/*
 * Row 1031 (owner 2026-12-09, beta6 «Aura = BitChord»: Inicio «tal cual» el Home / Explorar de BitChord, «lo más premium
 * posible», con sus medidas y estilos exactos): the new design's Inicio pieces.
 * Adapted from kushagrasinghx/BitChord@06b6585 (GPL-3.0): sharedUi/.../ui/screens/HomeScreen.kt (`HomeTitle`, `SectionHeader`,
 * `RecentShelf` / `CompactTrackRow`, the shelf order of `itemsIndexedShelves` with Find Your Mood after the lead shelf),
 * ExploreScreen.kt (the large heading's displayLarge style and its 16 / 8 / 14 dp paddings), ui/components/ShelfRow.kt
 * (`Shelf`, `ShelfCard`: 16 dp gutter, 14 dp between cards, 26 dp under each shelf, 12 dp corners, the card's one-line title
 * and subtitle), TopPicksShelf.kt (`FindYourMoodShelf`), app/.../MainActivity.kt (the tab's top bar actions in one pill) and
 * its strings (the shelf titles, es + en).
 */
package iad1tya.echo.music.ui.newui

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.navigation.NavController
import com.music.innertube.models.YTItem
import iad1tya.echo.music.LocalDatabase
import iad1tya.echo.music.R
import iad1tya.echo.music.constants.HideVideoSongsKey
import iad1tya.echo.music.constants.TopSize
import iad1tya.echo.music.db.DownloadedSongCounts
import iad1tya.echo.music.ui.screens.HomeSection
import iad1tya.echo.music.utils.ActionId
import iad1tya.echo.music.utils.ActionLog
import iad1tya.echo.music.utils.rememberPreference

/**
 * True inside the new design's Inicio (provided by [AuraBitChordHomeScope]): its headings ([AuraSectionHeader]), shelves
 * ([AuraShelf]), cards ([AuraCoverCard]), song rows ([AuraSongRow]) and song blocks ([AuraSongPages]) take BitChord's
 * measurements. False everywhere else — the previous design, the TV / car Inicio and every other screen keep theirs.
 */
internal val LocalAuraBitChordHome = staticCompositionLocalOf { false }

/** Row 1055: true when [LocalAuraBitChordHome]'s Inicio is on a phone (compact width, not landscape), as the hero. */
internal val LocalAuraBitChordHomePhone = staticCompositionLocalOf { false }

/** Row 1055: BitChord's type for Inicio's texts — the new design's Inicio on a phone only; tablets and wide windows keep theirs. */
@Composable
internal fun auraBitChordHomePhone(): Boolean = LocalAuraBitChordHome.current && LocalAuraBitChordHomePhone.current

/** [content] with BitChord's Inicio measurements when [enabled] (the new design, phone and tablet); [phone] as [LocalAuraBitChordHomePhone]. */
@Composable
internal fun AuraBitChordHomeScope(enabled: Boolean, phone: Boolean = false, content: @Composable () -> Unit) {
    CompositionLocalProvider(
        LocalAuraBitChordHome provides enabled,
        LocalAuraBitChordHomePhone provides (enabled && phone),
        content = content,
    )
}

/** Under each shelf (ShelfRow.kt `Shelf`: `padding(bottom = 26.dp)`), so the next heading sits clear of it. */
internal val AURA_BITCHORD_SHELF_BOTTOM = 26.dp

/** A shelf card's cover corners (ShelfRow.kt `ShelfCard`: `RoundedCornerShape(12.dp)`), times the «Radio de esquina» control. */
@Composable
internal fun auraBitChordCardShape(): Shape {
    val scale = AuraPalette.coverCorners.scale
    return remember(scale) { RoundedCornerShape((12f * scale).dp) }
}

/** A song row's artwork (HomeScreen.kt `CompactTrackRow`: 48 dp, `RoundedCornerShape(7.dp)`), times «Radio de esquina». */
internal val AURA_BITCHORD_ROW_ART = 48.dp

/**
 * Row 1055: the width of a lead-shelf row's artwork (Common.kt `trackArtSize`: 48 dp tall, a 16:9 video as wide as that asks).
 * A square cover passes [AuraSongRow]'s default, so the row draws BitChord's 48 dp with 7 dp corners.
 */
internal fun auraBitChordLeadArtSize(visual: AuraTypeVisual): Dp =
    if (visual.shape == AuraShapes.Artwork && visual.ratio == 1f) 50.dp else AURA_BITCHORD_ROW_ART * visual.ratio

@Composable
internal fun auraBitChordRowArtShape(): Shape {
    val scale = AuraPalette.coverCorners.scale
    return remember(scale) { RoundedCornerShape((7f * scale).dp) }
}

/** Inicio's shelves in the new design: BitChord's spacing ([AuraBitChordShelfMetrics]); null elsewhere. */
@Composable
internal fun auraBitChordHomeShelfMetrics(): AuraShelfMetrics? =
    if (LocalAuraBitChordHome.current) AuraBitChordShelfMetrics else null

/** The list's padding: clear of the frosted top bar at the top, the player-aware insets everywhere else. */
@Composable
internal fun auraBitChordHomeContentPadding(insets: PaddingValues): PaddingValues {
    val direction = LocalLayoutDirection.current
    return PaddingValues(
        start = insets.calculateStartPadding(direction),
        top = auraTopBarContentPadding(),
        end = insets.calculateEndPadding(direction),
        bottom = insets.calculateBottomPadding(),
    )
}

/**
 * The large heading (HomeScreen.kt `HomeTitle`, with its «Listen now» drawn: the wordmark stacked above it, 14 dp between;
 * the title in Explorar's displayLarge and paddings). [greeting] is Aura's own line under it (UI_INVENTORY §10, «Saludo con
 * el nombre de la cuenta»).
 */
@Composable
internal fun AuraBitChordHomeTitle(
    title: String,
    wordmark: AnnotatedString,
    greeting: String,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(start = AURA_BITCHORD_GUTTER, end = AURA_BITCHORD_GUTTER, top = 8.dp, bottom = 14.dp),
    ) {
        Text(
            text = wordmark,
            style = AuraType.ContentSection,
            color = AuraPalette.OnGround,
            maxLines = 1,
            overflow = AuraDefaultOverflow,
            modifier = Modifier.padding(bottom = 14.dp),
        )
        Text(
            // The same overload as [AuraScreenHeader]'s title, the one that takes autoSize.
            text = AnnotatedString(title),
            style = AuraType.ScreenTitle,
            color = AuraPalette.OnGround,
            maxLines = 1,
            overflow = AuraDefaultOverflow,
            autoSize = if (auraInterInForce()) AuraScreenTitleAutoSize else null,
            modifier = Modifier.semantics { heading() },
        )
        Spacer(Modifier.height(2.dp))
        AuraSectionLabel(greeting)
    }
}

/**
 * «Pedir música» as one glass bar: the sparkle, the name and what it does, and the spinner while it searches. The tap opens
 * the same sheet ([AuraMusicRequestCard]). Owner 2026-12-11: BitChord crystal ([auraTopControlGlass]), same as the quick
 * pills under it (earlier row 1046 plate wash replaced).
 */
@Composable
internal fun AuraBitChordRequestBar(
    loading: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val label = stringResource(R.string.music_request_label)
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
            .fillMaxWidth()
            .height(AURA_BITCHORD_REQUEST_HEIGHT)
            .clip(AuraShapes.Pill)
            .auraTopControlGlass(AuraShapes.Pill)
            .auraClickableInternal(onClick = onClick, contentDescription = label)
            .padding(horizontal = 16.dp),
    ) {
        Icon(
            painter = painterResource(R.drawable.auto_awesome),
            contentDescription = null,
            tint = AuraPalette.OnGround,
            modifier = Modifier.size(20.dp),
        )
        Spacer(Modifier.width(12.dp))
        Text(
            text = label,
            style = AuraType.RowTitle,
            color = AuraPalette.OnGround,
            maxLines = 1,
            overflow = AuraDefaultOverflow,
        )
        Spacer(Modifier.width(8.dp))
        Text(
            text = stringResource(R.string.music_request_card_subtitle),
            style = AuraType.RowSubtitle,
            color = AuraPalette.OnGroundMuted,
            maxLines = 1,
            overflow = AuraDefaultOverflow,
            modifier = Modifier.weight(1f),
        )
        if (loading) {
            Spacer(Modifier.width(8.dp))
            CircularProgressIndicator(
                modifier = Modifier.size(18.dp),
                strokeWidth = 2.dp,
                color = AuraPalette.OnGround,
            )
        }
    }
}

private val AURA_BITCHORD_REQUEST_HEIGHT = 48.dp

/**
 * The four quick buttons as a row of glass pills (owner 2026-12-09: «Me gusta, Descargas, Top, Sorpréndeme»), followed by the
 * playlists pinned to Inicio. The same places, counts, actions and logs as [AuraQuickAccess]; the counts are read here so a
 * download finishing recomposes this row, never the whole screen.
 */
@Composable
internal fun AuraBitChordQuickPills(
    navController: NavController,
    surprising: Boolean,
    onSurprise: () -> Unit,
    tasteMixCount: Int,
    tasteMixFallback: Boolean,
    pins: List<YTItem>,
    onPinClick: (YTItem) -> Unit,
    onPinLongClick: (YTItem) -> Unit,
    modifier: Modifier = Modifier,
    /** Row 1123 (owner 2026-12-13, «B · Portada y negro», phone): colour tiles, Sorpréndeme's row and the pins' covers ([AuraHomePortadaQuickAccess]). */
    portada: Boolean = false,
    /** Row 1123: the cover Top's tile draws, the first of these ([portada]; none: its colour and icon). Row 1236: one cover. */
    topCovers: List<String> = emptyList(),
) {
    val database = LocalDatabase.current
    val likedCount by remember(database) { database.likedSongsCount() }.collectAsState(initial = 0)
    // Row 855: the same rows and filter as the «Descargado» list it opens.
    val downloadedCounts by remember(database) { database.downloadedSongCounts() }.collectAsState(initial = DownloadedSongCounts.EMPTY)
    val (hideVideoSongs) = rememberPreference(HideVideoSongsKey, false)
    val downloadedCount = downloadedCounts.listed(hideVideoSongs)
    val topSize by rememberPreference(TopSize, "50")
    val topCount = topSize.toIntOrNull() ?: 50
    // What the button does (owner 2026-10-20), as the tile said it: a mix of the user's taste, how many songs the last tap
    // put in it, or that the library was too small to mix.
    val surpriseDetail = when {
        tasteMixFallback -> stringResource(R.string.home_quick_surprise_fallback)
        tasteMixCount > 0 -> pluralStringResource(R.plurals.home_quick_surprise_built, tasteMixCount, tasteMixCount)
        else -> stringResource(R.string.home_quick_surprise_hint)
    }
    val likedName = stringResource(R.string.liked)
    val downloadedName = stringResource(R.string.offline)
    val topName = stringResource(R.string.my_top)
    val shuffleName = stringResource(R.string.shuffle)
    val pinCovers = rememberAuraPinnedCovers(pins)
    val likedLabel = stringResource(R.string.home_pill_liked)
    val downloadsLabel = stringResource(R.string.home_pill_downloads)
    val topLabel = stringResource(R.string.home_pill_top)
    val surpriseLabel = stringResource(R.string.home_pill_surprise)
    val openLiked = { ActionLog.tap(ActionId.HOME_QUICK_LIKED); navController.navigate("auto_playlist/liked") }
    val openDownloads = { ActionLog.tap(ActionId.HOME_QUICK_DOWNLOADED); navController.navigate("auto_playlist/downloaded") }
    val openTop = { ActionLog.tap(ActionId.HOME_QUICK_TOP); navController.navigate("top_playlist/$topSize") }
    Column(modifier.fillMaxWidth()) {
    if (portada) {
        // The same three counts, labels, actions and logs, and Sorpréndeme's detail; a tap while it picks still cancels it.
        AuraHomePortadaQuickAccess(
            tiles = listOf(
                AuraHomePortadaTile(likedCount.toString(), likedLabel, likedName, AuraIcons.HeartFilled, AuraHomePortadaLikedFill, onClick = openLiked),
                AuraHomePortadaTile(downloadedCount.toString(), downloadsLabel, downloadedName, AuraIcons.Downloaded, AuraHomePortadaDownloadsFill, onClick = openDownloads),
                AuraHomePortadaTile(topCount.toString(), topLabel, topName, AuraIcons.Music, AuraHomePortadaTopFill, onClick = openTop, covers = topCovers),
            ),
            surpriseLabel = surpriseLabel,
            surpriseDetail = surpriseDetail,
            surpriseClickLabel = shuffleName,
            surprising = surprising,
            onSurprise = onSurprise,
            pins = pins,
            pinCovers = pinCovers,
            onPinClick = onPinClick,
            onPinLongClick = onPinLongClick,
        )
    } else LazyRow(
        contentPadding = PaddingValues(horizontal = AURA_BITCHORD_GUTTER),
        horizontalArrangement = Arrangement.spacedBy(AURA_BITCHORD_PILL_GAP),
        modifier = Modifier.fillMaxWidth(),
    ) {
        item(key = "aura_home_pill_liked", contentType = "aura_home_pill") {
            AuraBitChordPill(
                label = likedLabel,
                detail = likedCount.toString(),
                clickLabel = likedName,
                icon = AuraIcons.HeartFilled,
                onClick = openLiked,
            )
        }
        item(key = "aura_home_pill_downloads", contentType = "aura_home_pill") {
            AuraBitChordPill(
                label = downloadsLabel,
                detail = downloadedCount.toString(),
                clickLabel = downloadedName,
                icon = AuraIcons.Downloaded,
                onClick = openDownloads,
            )
        }
        item(key = "aura_home_pill_top", contentType = "aura_home_pill") {
            AuraBitChordPill(
                label = topLabel,
                detail = topCount.toString(),
                clickLabel = topName,
                icon = AuraIcons.Music,
                onClick = openTop,
            )
        }
        item(key = "aura_home_pill_surprise", contentType = "aura_home_pill") {
            // A tap while it is picking cancels the pick ([onSurprise], UI_INVENTORY §10).
            AuraBitChordPill(
                label = surpriseLabel,
                detail = surpriseDetail,
                clickLabel = shuffleName,
                icon = AuraIcons.Shuffle,
                loading = surprising,
                onClick = onSurprise,
            )
        }
        items(pins, key = { "aura_home_pill_pin_" + it.id }, contentType = { "aura_home_pill_pin" }) { pin ->
            AuraBitChordPill(
                label = pin.title,
                detail = null,
                clickLabel = pin.title,
                icon = AuraIcons.Pin,
                pin = pin,
                pinCover = pinCovers[pin.id],
                onLongClick = { onPinLongClick(pin) },
                onClick = { onPinClick(pin) },
            )
        }
    }
    }
}

private val AURA_BITCHORD_PILL_GAP = 8.dp
private val AURA_BITCHORD_PIN_COVER = 28.dp

/**
 * One colour tile of [AuraHomePortadaQuickAccess]: what a quick pill showed ([value], [label]) and opens ([onClick]), on [fill];
 * with four [covers] (Top), those covers instead of the colour and the [icon].
 */
internal class AuraHomePortadaTile(
    val value: String,
    val label: String,
    val clickLabel: String,
    val icon: ImageVector,
    val fill: Brush,
    val onClick: () -> Unit,
    val covers: List<String> = emptyList(),
)

/** The tiles' colours (mock16 `gen_inicio.py`: Me gusta pink, Descargas teal; Top's amber where it has no covers). */
private val AuraHomePortadaLikedFill = Brush.linearGradient(listOf(Color(0xFFFF6AA2), Color(0xFFB3245E)))
private val AuraHomePortadaDownloadsFill = Brush.linearGradient(listOf(Color(0xFF38E0C4), Color(0xFF127A86)))
private val AuraHomePortadaTopFill = SolidColor(Color(0xFFE0A92A))

private val AuraHomePortadaTileShape = RoundedCornerShape(18.dp)
private val AURA_PORTADA_TILE_HEIGHT = 110.dp
private val AURA_PORTADA_PIN = 104.dp
private val AuraHomePortadaPinShape = RoundedCornerShape(14.dp)

/**
 * Me gusta · Descargas · Top as three colour [tiles] with their figure big (each opens what its pill opened), «Sorpréndeme» with
 * its detail as a row with a separator (the spinner while it picks; a tap then cancels, [onSurprise]), and the [pins] under
 * «Fijadas en inicio» as a row of 104 dp covers with the pin in a solid circle and the name under them (tap opens, long press
 * opens the menu). No pins, no row. Static: no motion, no blur.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun AuraHomePortadaQuickAccess(
    tiles: List<AuraHomePortadaTile>,
    surpriseLabel: String,
    surpriseDetail: String,
    surpriseClickLabel: String,
    surprising: Boolean,
    onSurprise: () -> Unit,
    pins: List<YTItem>,
    pinCovers: Map<String, AuraGeneratedCover>,
    onPinClick: (YTItem) -> Unit,
    onPinLongClick: (YTItem) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier.fillMaxWidth()) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = AURA_BITCHORD_GUTTER)
                .padding(top = 10.dp, bottom = 4.dp),
        ) {
            tiles.forEach { tile -> AuraHomePortadaTileCard(tile, Modifier.weight(1f)) }
        }
        Column(Modifier.padding(horizontal = AURA_BITCHORD_GUTTER)) {
            AuraHomePortadaRow(
                title = surpriseLabel,
                detail = surpriseDetail,
                clickLabel = surpriseClickLabel,
                onClick = onSurprise,
                badge = Modifier.clip(CircleShape).background(AuraPalette.CardFill),
            ) {
                if (surprising) {
                    CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp, color = AuraPalette.OnGround)
                } else {
                    AuraIconGlyph(icon = AuraIcons.Shuffle, contentDescription = null, size = 20.dp, tint = AuraPalette.OnGround)
                }
            }
            AuraDivider()
        }
        if (pins.isNotEmpty()) {
            Text(
                text = stringResource(R.string.speed_dial),
                style = AuraType.ContentSection.copy(fontSize = 21.sp, lineHeight = 26.sp, fontWeight = FontWeight.ExtraBold),
                color = AuraPalette.OnGround,
                maxLines = 2,
                overflow = AuraDefaultOverflow,
                modifier = Modifier
                    .padding(horizontal = AURA_BITCHORD_GUTTER)
                    .padding(top = 20.dp, bottom = 10.dp)
                    .semantics { heading() },
            )
            LazyRow(
                contentPadding = PaddingValues(horizontal = AURA_BITCHORD_GUTTER),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                items(pins, key = { "aura_home_portada_pin_" + it.id }, contentType = { "aura_home_portada_pin" }) { pin ->
                    Column(
                        modifier = Modifier
                            .width(AURA_PORTADA_PIN)
                            .combinedClickable(onClick = { onPinClick(pin) }, onClickLabel = pin.title, onLongClick = { onPinLongClick(pin) }),
                    ) {
                        Box {
                            AuraCover(
                                thumbnailUrl = pin.thumbnail,
                                size = AURA_PORTADA_PIN,
                                seed = pin.title,
                                shape = AuraHomePortadaPinShape,
                                generated = pinCovers[pin.id],
                                listArt = pin is com.music.innertube.models.PlaylistItem,
                            )
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .align(Alignment.TopEnd)
                                    .padding(6.dp)
                                    .size(26.dp)
                                    .clip(CircleShape)
                                    .background(auraGlassTint()),
                            ) {
                                AuraIconGlyph(icon = AuraIcons.Pin, contentDescription = null, size = 13.dp, tint = AuraPalette.Teal)
                            }
                        }
                        Text(
                            text = pin.title,
                            style = AuraType.RowTitle.copy(fontWeight = FontWeight.Bold),
                            color = AuraPalette.OnGround,
                            maxLines = 3,
                            overflow = AuraDefaultOverflow,
                            modifier = Modifier.padding(top = 7.dp, bottom = 4.dp),
                        )
                    }
                }
            }
        }
    }
}

/**
 * One colour tile: its icon at the top, its figure big and its name at the foot; Top with a cover draws it under a shade.
 * Row 1236 third review (owner: «No quiero cuadrícula en las listas», «Sí, en todas»): ONE cover — the first — never a 2×2 of
 * four, as «Mi top»'s own header.
 */
@Composable
private fun AuraHomePortadaTileCard(tile: AuraHomePortadaTile, modifier: Modifier) {
    val cover = tile.covers.firstOrNull()
    val covered = cover != null
    Box(
        modifier = modifier
            .clip(AuraHomePortadaTileShape)
            .background(tile.fill)
            .auraClickableInternal(onClick = tile.onClick, contentDescription = tile.clickLabel),
    ) {
        if (cover != null) {
            AuraStableCoverImage(
                url = cover,
                contentScale = ContentScale.Crop,
                decodeTo = 256,
                seed = cover,
                modifier = Modifier.matchParentSize(),
            )
            Box(
                Modifier
                    .matchParentSize()
                    .background(Brush.verticalGradient(0.4f to Color.Transparent, 1f to Color.Black.copy(alpha = 0.75f))),
            )
        }
        Column(
            verticalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = AURA_PORTADA_TILE_HEIGHT)
                .padding(12.dp),
        ) {
            if (covered) {
                Spacer(Modifier.height(30.dp))
            } else {
                AuraIconGlyph(icon = tile.icon, contentDescription = null, size = 30.dp, tint = Color.White)
            }
            Column(Modifier.padding(top = 8.dp)) {
                Text(
                    text = tile.value,
                    style = AuraType.RowTitle.copy(fontSize = 20.sp, lineHeight = 24.sp, fontWeight = FontWeight.Black, letterSpacing = (-0.4).sp),
                    color = Color.White,
                    maxLines = 1,
                    overflow = AuraDefaultOverflow,
                    autoSize = TextAutoSize.StepBased(minFontSize = 12.sp, maxFontSize = 20.sp),
                )
                Text(
                    text = tile.label,
                    style = AuraType.RowSubtitle.copy(fontWeight = FontWeight.SemiBold),
                    color = Color.White.copy(alpha = 0.9f),
                    maxLines = 1,
                    softWrap = false,
                    overflow = AuraDefaultOverflow,
                    autoSize = TextAutoSize.StepBased(minFontSize = 8.sp, maxFontSize = AuraType.RowSubtitle.fontSize),
                )
            }
        }
    }
}

/** One pill: 44 dp of glass ([AuraTopControlSize]) inside its 48 dp touch target. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun AuraBitChordPill(
    label: String,
    detail: String?,
    clickLabel: String,
    icon: ImageVector,
    onClick: () -> Unit,
    loading: Boolean = false,
    pin: YTItem? = null,
    pinCover: AuraGeneratedCover? = null,
    onLongClick: (() -> Unit)? = null,
) {
    val phone = auraBitChordHomePhone()
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .height(AuraSpacing.MinTouchTarget)
            .clip(AuraShapes.Pill)
            .combinedClickable(onClick = onClick, onClickLabel = clickLabel, onLongClick = onLongClick)
            .padding(vertical = (AuraSpacing.MinTouchTarget - AuraTopControlSize) / 2)
            .auraTopControlGlass(AuraShapes.Pill)
            .padding(start = if (pin != null) 8.dp else 14.dp, end = 16.dp),
    ) {
        when {
            loading -> CircularProgressIndicator(
                modifier = Modifier.size(18.dp),
                strokeWidth = 2.dp,
                color = AuraPalette.OnGround,
            )
            pin != null -> AuraCover(
                thumbnailUrl = pin.thumbnail,
                size = AURA_BITCHORD_PIN_COVER,
                seed = pin.title,
                shape = RoundedCornerShape(6.dp),
                decodeTo = 96,
                generated = pinCover,
                listArt = pin is com.music.innertube.models.PlaylistItem,
            )
            else -> AuraIconGlyph(icon = icon, contentDescription = null, size = 18.dp, tint = AuraPalette.OnGround)
        }
        Spacer(Modifier.width(8.dp))
        Text(
            text = label,
            style = if (phone) AuraType.RowTitle else AuraType.MiniTitle,
            color = AuraPalette.OnGround,
            maxLines = 1,
            overflow = AuraDefaultOverflow,
            modifier = Modifier.widthIn(max = 180.dp),
        )
        if (detail != null) {
            Spacer(Modifier.width(6.dp))
            Text(
                text = detail,
                style = if (phone) AuraType.RowSubtitle else AuraType.MiniArtist,
                color = AuraPalette.OnGroundMuted,
                maxLines = 1,
                overflow = AuraDefaultOverflow,
                modifier = Modifier.widthIn(max = 180.dp),
            )
        }
        if (pin != null) {
            // Says it is pinned to Inicio, as the tile's «Fijadas en inicio» line did.
            Spacer(Modifier.width(6.dp))
            AuraIconGlyph(icon = icon, contentDescription = stringResource(R.string.speed_dial), size = 14.dp, tint = AuraPalette.OnGroundMuted)
        }
    }
}

/**
 * A shelf's heading (HomeScreen.kt `SectionHeader`): the title in titleMedium (2 lines at most), its subtitle in bodyMedium,
 * 16 dp from the sides and 10 dp above and below the text. Aura's own affordances stay: «Ver todo» at the end when the
 * heading opens something (BitChord's «Show all», titleSmall), «Reproducir todo», and the [leading] cover.
 * Row 1031 (review): [actionLabel] replaces «Ver todo» when the tap does something else — «Ver menos» on an open shelf.
 */
@Composable
internal fun AuraBitChordShelfHeader(
    title: String,
    modifier: Modifier,
    label: String?,
    onClick: (() -> Unit)?,
    onPlayAll: (() -> Unit)?,
    leading: (@Composable () -> Unit)?,
    actionLabel: String? = null,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
            .fillMaxWidth()
            .then(
                if (onClick != null) {
                    Modifier
                        .sizeIn(minHeight = AuraSpacing.MinTouchTarget)
                        .clip(AuraShapes.Highlight)
                        .auraClickableInternal(onClick = onClick, contentDescription = title)
                } else Modifier,
            )
            .padding(start = AURA_BITCHORD_GUTTER, end = if (onPlayAll != null) 4.dp else AURA_BITCHORD_GUTTER),
    ) {
        if (leading != null) {
            leading()
            Spacer(Modifier.width(10.dp))
        }
        Column(
            modifier = Modifier
                .weight(1f)
                .padding(vertical = 10.dp),
        ) {
            // Row 1107 (owner 2026-12-12, «C · Revista»): on a phone, Inicio's shelf titles are small grey capitals.
            if (auraBitChordHomePhone()) AuraRevistaShelfTitle(title) else Text(
                text = title,
                style = AuraType.RowTitle,
                color = AuraPalette.OnGround,
                maxLines = 2,
                overflow = AuraDefaultOverflow,
                modifier = Modifier.semantics { heading() },
            )
            if (label != null) {
                Text(
                    text = label,
                    style = AuraType.RowSubtitle,
                    color = AuraPalette.OnGroundMuted,
                    maxLines = 1,
                    overflow = AuraDefaultOverflow,
                )
            }
        }
        if (onClick != null) {
            Text(
                text = actionLabel ?: stringResource(R.string.novedades_see_all),
                // BitChord's titleSmall in its primary colour, as the other tabs' headings (AuraBitChordLibrary.kt).
                style = MaterialTheme.typography.titleSmall,
                color = AuraPalette.Teal,
                maxLines = 1,
                overflow = AuraDefaultOverflow,
                modifier = Modifier.padding(start = 12.dp, top = 4.dp, bottom = 4.dp),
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

/**
 * Row 1107 (owner 2026-12-12, Inicio «C · Revista», phone): a shelf's title as Radio's group labels (LiveRadioScreen.kt
 * `AuraLiveRadioGroupLabel`): small grey capitals, 6 dp further in. Still a heading, and TalkBack reads [title] as written.
 */
@Composable
internal fun AuraRevistaShelfTitle(title: String, modifier: Modifier = Modifier) {
    Text(
        text = title.uppercase(java.util.Locale.ROOT),
        style = AuraType.RowSubtitle.copy(fontSize = 13.sp, lineHeight = 16.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.4.sp),
        color = AuraPalette.OnGroundMuted,
        maxLines = 2,
        overflow = AuraDefaultOverflow,
        modifier = modifier
            .padding(start = 6.dp)
            // Fresh review: no contentDescription — in a clickable header it replaced the merged texts («Ver todo») for TalkBack.
            .semantics { heading() },
    )
}

/**
 * Inicio's frosted bar (BitChord's tab bar). Row 1031 (review): its actions are the shared pill of every tab
 * ([AuraBitChordTopActions], row 1032) — the same chevron, animation, [auraHasTopActions] gate and sideways scroll when the open
 * pill does not fit — never a copy of its own. [barWidth] comes from the bar's own constraints so the open pill stays inside it.
 * The toggle's state ([AuraHeaderActions.expanded]) is read inside the bar, so unfolding the actions recomposes the bar alone
 * and never the whole feed of Inicio. Row 1037 (owner 2026-12-09): no title in the bar on scroll; «Inicio»'s big heading
 * scrolls away with the feed.
 */
@Composable
internal fun AuraBitChordHomeTopBar(
    scrolled: () -> Boolean,
    modifier: Modifier = Modifier,
) {
    BoxWithConstraints(modifier = modifier.fillMaxWidth()) {
        val barWidth = maxWidth
        AuraFrostedTopBar(
            title = null,
            scrolled = scrolled,
            actions = if (auraHasTopActions()) ({ AuraBitChordTopActions(barWidth = barWidth) }) else null,
            actionsAtStart = true,
        )
    }
}

/**
 * The new design's order of Inicio's sections (owner 2026-12-09: «el orden y los nombres de BitChord»): BitChord's Home after
 * its Top Picks (HomeScreen.kt `itemsIndexedShelves`) — the lead shelf, then Find Your Mood, then the rest. BitChord's lead is
 * «Recents» (the history, YtMusicRepository.kt `recentlyPlayed`); Aura's is «Escuchar de nuevo» ([HomeSection.KeepListening],
 * its own listening history), and when it is missing the first of the others leads. Then Mixed for you, Similar to…, Forgotten
 * favorites, the community's lists and the feed's other shelves, and New releases — with Aura's own sections where they fit
 * (the season's lists after the mixes, the month's top and the podcasts after the forgotten favorites). Stable: the feed's
 * shelves keep their own order. Not used when «Orden aleatorio de Inicio» is on. Pure.
 */
internal fun auraBitChordHomeOrder(sections: List<HomeSection>): List<HomeSection> {
    val ranked = sections.filter { it != HomeSection.MoodAndGenres }.sortedBy { auraBitChordRank(it) }
    if (HomeSection.MoodAndGenres !in sections) return ranked
    // Find Your Mood follows the lead shelf (HomeScreen.kt `itemsIndexedShelves`, `index == 1`).
    val at = minOf(1, ranked.size)
    return ranked.take(at) + HomeSection.MoodAndGenres + ranked.drop(at)
}

private fun auraBitChordRank(section: HomeSection): Int = when (section) {
    HomeSection.KeepListening -> 0
    HomeSection.Mixes -> 1
    HomeSection.Seasonal -> 2
    HomeSection.DayMix -> 2 // Row 1679: after the seasonal shelf (a stable sort keeps the order it was given).
    HomeSection.Discover -> 3
    HomeSection.ForgottenFavorites -> 4
    HomeSection.MonthTop -> 5
    HomeSection.OneYearAgo, HomeSection.LastYearFavorites -> 5 // Row 1680: after «En repetición» (a stable sort keeps the given order).
    HomeSection.Podcasts -> 6
    HomeSection.AccountPlaylists -> 7
    HomeSection.FromTheCommunity -> 8
    is HomeSection.HomePageSection -> 9
    HomeSection.NewFromArtists -> 10
    HomeSection.MoodAndGenres -> 11
}

/**
 * Where the new design's «Vídeos musicales recomendados» go: before the first of the community's lists, the feed's other
 * shelves and the new releases; null = after every section. Aura's choice: BitChord draws YouTube's feed in the order it comes,
 * where this shelf has no fixed place. Pure.
 */
internal fun auraBitChordVideosAnchor(sections: List<HomeSection>): HomeSection? = sections.firstOrNull {
    it == HomeSection.FromTheCommunity || it is HomeSection.HomePageSection || it == HomeSection.NewFromArtists
}

/**
 * Row 1055 (owner 2026-12-09, «cómo ordena BitChord»): where the new design draws the discovery shelves. BitChord appends the
 * new releases and then Explorar's charts after its whole feed (MainViewModel.kt `loadHome`, `HOME_SUPPLEMENT_BROWSE_IDS`:
 * FEmusic_new_releases, FEmusic_explore), so «Lanzamientos de la semana» follows «Novedades de tus artistas» (or goes last
 * without it) and «Lo más escuchado en tu país» closes Inicio after them (null = after every section). The editorial lists
 * and the similar artists keep their places ([auraDiscoveryAnchors]). Pure.
 */
internal fun auraBitChordDiscoveryAnchors(sections: List<HomeSection>): Map<AuraDiscoveryShelf, HomeSection?> =
    auraDiscoveryAnchors(sections) + mapOf<AuraDiscoveryShelf, HomeSection?>(
        AuraDiscoveryShelf.RELEASES to HomeSection.NewFromArtists.takeIf { it in sections },
        AuraDiscoveryShelf.CHARTS to null,
    )
