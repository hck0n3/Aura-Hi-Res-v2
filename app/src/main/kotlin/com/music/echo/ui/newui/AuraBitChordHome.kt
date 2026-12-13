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
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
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
    /** Row 1122 (owner 2026-12-13, «D · Revista», phone): figures, the Sorpréndeme button and the pins as a list ([AuraMagazineQuickAccess]). */
    magazine: Boolean = false,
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
    if (magazine) {
        // The same three counts, labels, actions and logs, and Sorpréndeme's detail; a tap while it picks still cancels it.
        AuraMagazineQuickAccess(
            figures = listOf(
                AuraMagazineFigure(likedCount.toString(), likedLabel, likedName, onClick = openLiked),
                AuraMagazineFigure(downloadedCount.toString(), downloadsLabel, downloadedName, onClick = openDownloads),
                AuraMagazineFigure(topCount.toString(), topLabel, topName, onClick = openTop),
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
            modifier = Modifier.padding(horizontal = AURA_BITCHORD_GUTTER),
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

/** One big figure of [AuraMagazineQuickAccess]: what a quick pill showed ([value], [label]) and opens ([onClick]). */
internal class AuraMagazineFigure(val value: String, val label: String, val clickLabel: String, val onClick: () -> Unit)

/**
 * Me gusta · Descargas · Top as big [figures] between hairlines (each opens what its pill opened), «Sorpréndeme» with its detail
 * as a wide outlined button (the spinner while it picks; a tap then cancels, [onSurprise]), and the [pins] under «FIJADAS EN
 * INICIO» as a ruled list (cover, name, pin; tap opens, long press opens the menu). No pins, no list. Static: no motion.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun AuraMagazineQuickAccess(
    figures: List<AuraMagazineFigure>,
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
    val line = AuraPalette.SurfaceLine
    Column(modifier.fillMaxWidth()) {
        AuraMagazineHairline(Modifier.padding(top = 12.dp))
        Row(Modifier.fillMaxWidth()) {
            figures.forEachIndexed { index, figure ->
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .drawBehind {
                            if (index > 0) drawLine(line, Offset(0f, 0f), Offset(0f, size.height), strokeWidth = 1.dp.toPx())
                        }
                        .auraClickableInternal(onClick = figure.onClick, contentDescription = figure.clickLabel)
                        .padding(start = if (index > 0) 10.dp else 0.dp, end = 4.dp, top = 10.dp, bottom = 9.dp),
                ) {
                    Text(
                        text = figure.value,
                        style = AuraType.RowTitle.copy(fontSize = 30.sp, lineHeight = 34.sp, fontWeight = FontWeight.Black, letterSpacing = (-1).sp),
                        color = AuraPalette.OnGround,
                        maxLines = 1,
                        overflow = AuraDefaultOverflow,
                        autoSize = TextAutoSize.StepBased(minFontSize = 14.sp, maxFontSize = 30.sp),
                    )
                    Text(
                        text = figure.label,
                        style = AuraType.RowSubtitle.copy(fontSize = 13.sp, lineHeight = 16.sp),
                        color = AuraPalette.OnGroundMuted,
                        maxLines = 2,
                        overflow = AuraDefaultOverflow,
                    )
                }
            }
        }
        AuraMagazineHairline()
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(9.dp),
            modifier = Modifier
                .padding(top = 10.dp)
                .fillMaxWidth()
                .heightIn(min = AuraSpacing.MinTouchTarget)
                .clip(AuraShapes.Pill)
                .border(1.5.dp, AuraPalette.OnGround.copy(alpha = 0.4f), AuraShapes.Pill)
                .auraClickableInternal(onClick = onSurprise, contentDescription = surpriseClickLabel)
                .padding(horizontal = 14.dp, vertical = 8.dp),
        ) {
            if (surprising) {
                CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp, color = AuraPalette.OnGround)
            } else {
                AuraIconGlyph(icon = AuraIcons.Shuffle, contentDescription = null, size = 18.dp, tint = AuraPalette.OnGround)
            }
            Text(
                text = surpriseLabel,
                style = AuraType.RowTitle.copy(fontSize = 14.sp, lineHeight = 18.sp, fontWeight = FontWeight.Bold),
                color = AuraPalette.OnGround,
                maxLines = 1,
                overflow = AuraDefaultOverflow,
            )
            Text(
                text = surpriseDetail,
                style = AuraType.RowSubtitle.copy(fontSize = 13.sp, lineHeight = 16.sp),
                color = AuraPalette.OnGroundMuted,
                maxLines = 2,
                overflow = AuraDefaultOverflow,
                modifier = Modifier.weight(1f, fill = false),
            )
        }
        if (pins.isNotEmpty()) {
            AuraMagazineKicker(stringResource(R.string.speed_dial), Modifier.padding(top = 16.dp, bottom = 2.dp), isHeading = true)
            pins.forEach { pin ->
                key(pin.id) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = AuraSpacing.MinTouchTarget)
                            .combinedClickable(onClick = { onPinClick(pin) }, onClickLabel = pin.title, onLongClick = { onPinLongClick(pin) })
                            .padding(vertical = 7.dp),
                    ) {
                        AuraCover(
                            thumbnailUrl = pin.thumbnail,
                            size = AURA_MAGAZINE_PIN_COVER,
                            seed = pin.title,
                            shape = RoundedCornerShape(4.dp),
                            decodeTo = 96,
                            generated = pinCovers[pin.id],
                        )
                        Spacer(Modifier.width(11.dp))
                        Text(
                            text = pin.title,
                            style = AuraType.RowTitle.copy(fontWeight = FontWeight.Bold),
                            color = AuraPalette.OnGround,
                            maxLines = 2,
                            overflow = AuraDefaultOverflow,
                            modifier = Modifier.weight(1f),
                        )
                        Spacer(Modifier.width(8.dp))
                        AuraIconGlyph(icon = AuraIcons.Pin, contentDescription = null, size = 14.dp, tint = AuraPalette.OnGroundMuted)
                    }
                    AuraMagazineHairline()
                }
            }
        }
    }
}

private val AURA_MAGAZINE_PIN_COVER = 36.dp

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
    HomeSection.Discover -> 3
    HomeSection.ForgottenFavorites -> 4
    HomeSection.MonthTop -> 5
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
