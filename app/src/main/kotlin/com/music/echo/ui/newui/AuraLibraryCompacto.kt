package iad1tya.echo.music.ui.newui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.SwapVert
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import iad1tya.echo.music.LocalDatabase
import iad1tya.echo.music.R
import iad1tya.echo.music.constants.HideVideoSongsKey
import iad1tya.echo.music.constants.LibraryFilter
import iad1tya.echo.music.db.DownloadedSongCounts
import iad1tya.echo.music.utils.ActionId
import iad1tya.echo.music.utils.ActionLog
import iad1tya.echo.music.utils.rememberPreference

/*
 * Row 1124 (owner 2026-12-13): Biblioteca «C · Compacto sólido» on the phone (new design, upright Compact window; TV, car, tablet,
 * fold and wide windows keep the hub as it was). Dense and SOLID: the four lists as a segmented control with the «+» as its last
 * cell, the shortcuts as small tiles three to a row, «Fijados» as one panel of rows with every control on its label line, and «Ver
 * todo» as a thin bar. Glass stays only on what floats (the account pill, the mini player, the bar). Every shortcut, pin, menu,
 * gesture and state of the hub is kept; only the drawing changes. Nothing here samples the screen or the network per frame.
 */

/** How far the panel's content sits from its edge (Buscar «C · Dial»'s plate inset). */
private val AuraCompactoInset = AuraSearchPlateInset

/** The «+» cell's fill: the mock's lavender. */
private val AuraCompactoPlusFill = Color(0xFFA9BBFF).copy(alpha = 0.32f)

private val AuraCompactoTrackShape = RoundedCornerShape(22.dp)
private val AuraCompactoCellShape = RoundedCornerShape(18.dp)
private val AuraCompactoTileShape = RoundedCornerShape(18.dp)
private val AuraCompactoGap = 6.dp

/** A tile's room that is not its name: 8 + 8 dp padding, the 19 dp icon, the 7 dp gap and 1 dp for rounding to pixels. */
private val AuraCompactoTileChrome = 43.dp

/**
 * The mock's colour of each shortcut's icon. Keyed by the shortcut's icon, which is unique per shortcut in the hub (AuraLibraryHub
 * `shortcuts`); an icon not listed keeps the accent.
 */
private fun auraCompactoShortcutTint(icon: ImageVector): Color = when (icon) {
    AuraIcons.HeartFilled -> Color(0xFFFF4F8B)
    AuraIcons.Export -> Color(0xFFFF9346)
    AuraIcons.Video -> Color(0xFFA57BFF)
    AuraIcons.Speed -> Color(0xFFF6C344)
    AuraIcons.Downloaded -> Color(0xFF2FD3B8)
    AuraIcons.Cloud -> Color(0xFF4AA8FF)
    AuraIcons.Album -> Color(0xFFD266F0)
    AuraIcons.Lyrics -> Color(0xFF8A8CFF)
    AuraIcons.Device -> Color(0xFF45D07A)
    else -> AuraPalette.Teal
}

/** The widest of [labels] (or, with [byWord], of their words) at [style], in dp: measured once per set of labels, never per frame. */
@Composable
private fun rememberAuraCompactoWidest(labels: List<String>, style: TextStyle, byWord: Boolean): Dp {
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    return remember(labels, style, byWord, measurer, density) {
        val px = labels
            .flatMap { if (byWord) it.split(Regex("""\s+""")) else listOf(it) }
            .filter { it.isNotEmpty() }
            .maxOfOrNull { measurer.measure(it, style, softWrap = false).size.width } ?: 0
        with(density) { px.toDp() }
    }
}

/**
 * A solid segmented control: one cell per option ([Role.Tab]), equal while every label fits whole, otherwise sliding sideways with
 * each cell as wide as its label (large fonts), so no word is cut. [onPlus]: a last «+» cell, a button named [plusDescription].
 * [thin]: the lighter variant that sits inside a panel (the pins' kind filter).
 */
@Composable
internal fun <T> AuraCompactoSegmented(
    options: List<Pair<T, String>>,
    selected: T?,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier,
    thin: Boolean = false,
    plusDescription: String? = null,
    onPlus: (() -> Unit)? = null,
) {
    val style = AuraType.Chip.copy(fontSize = if (thin) 12.5.sp else 12.6.sp, fontWeight = FontWeight.SemiBold)
    val widest = rememberAuraCompactoWidest(options.map { it.second }, style, byWord = false)
    val trackPad = if (thin) 3.dp else 4.dp
    val gap = if (thin) 2.dp else 3.dp
    BoxWithConstraints(modifier.fillMaxWidth()) {
        val plusRoom = if (onPlus != null) AuraSpacing.MinTouchTarget + gap else 0.dp
        val share = (maxWidth - trackPad * 2 - plusRoom - gap * (options.size - 1)) / options.size.coerceAtLeast(1)
        val equal = share >= widest + 8.dp
        Row(
            horizontalArrangement = Arrangement.spacedBy(gap),
            modifier = Modifier
                .fillMaxWidth()
                .clip(AuraCompactoTrackShape)
                .background(if (thin) Color.White.copy(alpha = 0.06f) else AuraSearchSolidFill)
                .padding(trackPad),
        ) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(gap),
                modifier = Modifier
                    .weight(1f)
                    .then(if (equal) Modifier else Modifier.horizontalScroll(rememberScrollState()))
                    .selectableGroup(),
            ) {
                options.forEach { (option, label) ->
                    val on = option == selected
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .then(if (equal) Modifier.weight(1f) else Modifier)
                            .heightIn(min = AuraSpacing.MinTouchTarget)
                            .clip(AuraCompactoCellShape)
                            .background(
                                when {
                                    on -> Color.White.copy(alpha = 0.18f)
                                    thin -> Color.Transparent
                                    else -> AuraPalette.SurfaceFill
                                },
                            )
                            .selectable(selected = on, role = Role.Tab, onClick = { onSelect(option) })
                            .padding(horizontal = if (equal) 4.dp else 12.dp),
                    ) {
                        Text(
                            text = label,
                            style = style,
                            color = if (on) AuraPalette.OnGround else AuraPalette.OnGround.copy(alpha = 0.85f),
                            maxLines = 1,
                            softWrap = false,
                            overflow = AuraDefaultOverflow,
                        )
                    }
                }
            }
            if (onPlus != null) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .width(AuraSpacing.MinTouchTarget)
                        .heightIn(min = AuraSpacing.MinTouchTarget)
                        .clip(AuraCompactoCellShape)
                        .background(AuraCompactoPlusFill)
                        .clickable(role = Role.Button, onClickLabel = plusDescription, onClick = onPlus)
                        .then(if (plusDescription != null) Modifier.auraButtonName(plusDescription) else Modifier),
                ) {
                    AuraIconGlyph(icon = AuraIcons.Plus, contentDescription = null, size = 18.dp, tint = AuraPalette.OnGround)
                }
            }
        }
    }
}

/**
 * The hub's shortcuts (the same list, the same hide-in-Ajustes rules, the same actions) as small solid tiles, three to a row: the
 * icon in its colour, the name, and under «Me gusta» and «Descargado» the count Inicio shows. The counts are the SAME Room flows
 * Inicio reads (`likedSongsCount`, `downloadedSongCounts` with «Ocultar vídeos»), collected only while the tiles are composed.
 * Fewer columns when the longest word of a name would not fit whole (a small phone, large fonts).
 */
@Composable
internal fun AuraCompactoShortcutTiles(
    shortcuts: List<AuraLibraryShortcut>,
    modifier: Modifier = Modifier,
) {
    val database = LocalDatabase.current
    val likedCount by remember(database) { database.likedSongsCount() }.collectAsState(initial = 0)
    val downloadedCounts by remember(database) { database.downloadedSongCounts() }.collectAsState(initial = DownloadedSongCounts.EMPTY)
    val (hideVideoSongs) = rememberPreference(HideVideoSongsKey, false)
    val downloadedCount = downloadedCounts.listed(hideVideoSongs)
    val nameStyle = AuraType.RowSubtitle.copy(fontSize = 12.sp, lineHeight = 15.sp, fontWeight = FontWeight.SemiBold)
    val longestWord = rememberAuraCompactoWidest(shortcuts.map { it.label }, nameStyle, byWord = true)
    BoxWithConstraints(
        modifier
            .fillMaxWidth()
            .padding(start = AURA_BITCHORD_GUTTER, end = AURA_BITCHORD_GUTTER, top = 8.dp),
    ) {
        val columns = (3 downTo 2).firstOrNull { c ->
            (maxWidth - AuraCompactoGap * (c - 1)) / c - AuraCompactoTileChrome >= longestWord
        } ?: 1
        Column(verticalArrangement = Arrangement.spacedBy(AuraCompactoGap)) {
            shortcuts.chunked(columns).forEach { row ->
                Row(
                    horizontalArrangement = Arrangement.spacedBy(AuraCompactoGap),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(IntrinsicSize.Min),
                ) {
                    row.forEach { shortcut ->
                        val count = when (shortcut.icon) {
                            AuraIcons.HeartFilled -> likedCount
                            AuraIcons.Downloaded -> downloadedCount
                            else -> null
                        }
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(7.dp),
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight()
                                .heightIn(min = 54.dp)
                                .clip(AuraCompactoTileShape)
                                .background(AuraSearchSolidFill)
                                .auraClickableInternal(onClick = shortcut.onClick, contentDescription = shortcut.label)
                                .padding(horizontal = 8.dp, vertical = 6.dp),
                        ) {
                            AuraIconGlyph(
                                icon = shortcut.icon,
                                contentDescription = null,
                                size = 19.dp,
                                tint = auraCompactoShortcutTint(shortcut.icon),
                            )
                            Column(Modifier.weight(1f)) {
                                Text(
                                    text = shortcut.label,
                                    style = nameStyle,
                                    color = AuraPalette.OnGround,
                                    // Row 567: the whole name, on the lines it needs.
                                    maxLines = 3,
                                    overflow = AuraDefaultOverflow,
                                )
                                if (count != null) {
                                    Text(
                                        text = count.toString(),
                                        style = nameStyle.copy(fontWeight = FontWeight.ExtraBold),
                                        color = AuraPalette.OnGround.copy(alpha = 0.7f),
                                        maxLines = 1,
                                        softWrap = false,
                                        overflow = AuraDefaultOverflow,
                                    )
                                }
                            }
                        }
                    }
                    repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        }
    }
}

/** The panel's margin and fill for one of its parts: the first one rounds the top, the [last] one the bottom; a hairline between. */
@Composable
private fun Modifier.auraCompactoPanel(first: Boolean, last: Boolean): Modifier = this
    .padding(horizontal = AURA_BITCHORD_GUTTER)
    .fillMaxWidth()
    .auraSearchSolidSegment(first = first, last = last, dividerInset = AuraCompactoInset)

/**
 * The top of the «Fijados» panel: «FIJADOS · N» and, on the same line, [controls] (the sort and the grid / list switch, with two
 * or more pins and not editing) and «Editar» / «Listo» (only when there is something to edit). When they do not fit on one line
 * (a long sort name, large fonts) the controls wrap under the label, and «Editar» under them, never squeezed. [filter] (the kind
 * filter) goes under it. [last]: nothing of the panel follows (the grid view, which keeps the app's cover grid under it).
 */
@Composable
internal fun AuraCompactoPinsHeader(
    count: Int,
    editing: Boolean,
    onToggleEdit: () -> Unit,
    controls: (@Composable () -> Unit)?,
    filter: (@Composable () -> Unit)?,
    last: Boolean,
    modifier: Modifier = Modifier,
) {
    val title = stringResource(R.string.library_pins_title).uppercase()
    Column(
        modifier
            .padding(top = 8.dp)
            .auraCompactoPanel(first = true, last = last)
            .padding(start = AuraCompactoInset, end = 4.dp, top = 2.dp, bottom = 2.dp),
    ) {
        FlowRow(
            horizontalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text(
                text = if (count > 0) "$title · $count" else title,
                style = AuraType.RowSubtitle.copy(fontSize = 12.sp, lineHeight = 16.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = 1.sp),
                color = AuraPalette.OnGroundMuted,
                maxLines = 2,
                overflow = AuraDefaultOverflow,
                modifier = Modifier
                    .align(Alignment.CenterVertically)
                    .padding(vertical = 14.dp)
                    .semantics { heading() },
            )
            if (controls != null || count > 0) {
                FlowRow(modifier = Modifier.align(Alignment.CenterVertically)) {
                    controls?.invoke()
                    if (count > 0) {
                        val label = stringResource(if (editing) R.string.library_pins_done else R.string.library_pins_edit)
                        val description = stringResource(if (editing) R.string.library_pins_done else R.string.library_pins_edit_cd)
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .sizeIn(minHeight = AuraSpacing.MinTouchTarget, minWidth = AuraSpacing.MinTouchTarget)
                                .clip(AuraShapes.Highlight)
                                .clickable(
                                    role = Role.Button,
                                    onClickLabel = description,
                                    onClick = { ActionLog.tap(ActionId.LIBPIN_PINS_EDIT); onToggleEdit() },
                                )
                                .padding(horizontal = 8.dp),
                        ) {
                            Text(
                                text = label,
                                style = AuraType.RowTitle.copy(fontSize = 14.sp, lineHeight = 18.sp, fontWeight = FontWeight.Bold),
                                color = AuraPalette.Teal,
                                maxLines = 1,
                                softWrap = false,
                                overflow = AuraDefaultOverflow,
                            )
                        }
                    }
                }
            }
        }
        filter?.invoke()
    }
}

/**
 * The pins' sort as a small text button on the panel's label line: ⇅ and the criterion open the same options; the arrow beside it
 * flips the direction (hidden on «Mi orden», as today).
 */
@Composable
internal fun <T> AuraCompactoSortControl(
    sortType: T,
    sortDescending: Boolean,
    options: List<Pair<T, Int>>,
    onSortTypeChange: (T) -> Unit,
    onSortDescendingChange: (Boolean) -> Unit,
    showDirection: Boolean,
) {
    var expanded by remember { mutableStateOf(false) }
    val currentLabelRes = options.firstOrNull { it.first == sortType }?.second
    Box {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            modifier = Modifier
                .minimumInteractiveComponentSize()
                .clip(AuraShapes.Highlight)
                .clickable(
                    role = Role.Button,
                    onClickLabel = stringResource(R.string.cd_change_sort_order),
                    onClick = { ActionLog.tap(ActionId.LIB_SORT_OPEN); expanded = true },
                )
                .padding(horizontal = 4.dp),
        ) {
            Icon(
                imageVector = Icons.Rounded.SwapVert,
                contentDescription = null,
                tint = AuraPalette.OnGroundMuted,
                modifier = Modifier.size(16.dp),
            )
            Text(
                text = currentLabelRes?.let { stringResource(it) } ?: sortType.toString(),
                style = AuraType.Chip.copy(fontSize = 13.sp),
                color = AuraPalette.OnGround.copy(alpha = 0.8f),
                maxLines = 1,
                overflow = AuraDefaultOverflow,
            )
        }
        AuraGlassMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false },
        ) {
            options.forEach { (option, labelRes) ->
                DropdownMenuItem(
                    text = { Text(stringResource(labelRes), color = AuraPalette.OnGround) },
                    onClick = {
                        onSortTypeChange(option)
                        expanded = false
                    },
                )
            }
        }
    }
    if (showDirection) {
        AuraIconButton(
            icon = AuraIcons.ChevronDown,
            contentDescription = stringResource(R.string.cd_reverse_sort_order),
            onClick = { onSortDescendingChange(!sortDescending) },
            size = 16.dp,
            tint = AuraPalette.OnGroundMuted,
            modifier = Modifier.graphicsLayer { rotationZ = if (sortDescending) 0f else 180f },
        )
    }
}

/**
 * One pin as a row of the panel: the cover (44 dp, the same generated / framed cover as the grid, rows 961 / 1005), the name ONCE
 * (a list's whole name, row 399), «type · count», and at the end the playing mark, the ▶ of an album in the library and the ⋯ menu.
 * Tap opens it, a long press opens its menu.
 */
@Composable
internal fun AuraCompactoPinRow(
    resolved: AuraResolvedPin,
    last: Boolean,
    isActive: Boolean,
    isPlaying: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    onPlay: (() -> Unit)?,
    onMenu: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val playLabel = stringResource(R.string.play)
    AuraRow(
        title = resolved.title,
        subtitle = resolved.subtitleText(),
        highlighted = isActive,
        titleMaxLines = if (resolved.contentKind == AuraContentKind.Playlist) Int.MAX_VALUE else 1,
        onClick = onClick,
        onLongClick = onLongClick,
        artwork = {
            AuraCover(
                thumbnailUrl = resolved.thumbnailUrl,
                size = 44.dp,
                seed = resolved.pin.id,
                shape = auraTypeVisual(resolved.contentKind).shape,
                generated = auraGeneratedCoverFor(resolved),
                listArt = resolved.listArt,
            )
        },
        trailing = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (isActive) AuraPlayingBars(isPlaying = isPlaying)
                if (onPlay != null && !isActive) {
                    // 48 dp touch target centred on the 30 dp disc, as the ▶ of the pinned covers.
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .size(AuraSpacing.MinTouchTarget)
                            .clip(CircleShape)
                            .clickable(role = Role.Button, onClickLabel = playLabel, onClick = onPlay),
                    ) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .size(30.dp)
                                .clip(CircleShape)
                                .background(Color.Black.copy(alpha = 0.32f)),
                        ) {
                            AuraIconGlyph(icon = AuraIcons.Play, contentDescription = playLabel, size = 14.dp, tint = AuraPalette.OnGround)
                        }
                    }
                }
                AuraIconButton(
                    icon = AuraIcons.More,
                    contentDescription = resolved.title,
                    onClick = onMenu,
                    size = 18.dp,
                    tint = AuraPalette.OnGroundDisabled,
                )
            }
        },
        modifier = modifier
            .auraCompactoPanel(first = false, last = last)
            .padding(start = AuraCompactoInset, end = 2.dp),
    )
}

/** «Arrastra para reordenar…» inside the panel while editing. */
@Composable
internal fun AuraCompactoEditHint(modifier: Modifier = Modifier) {
    Text(
        text = stringResource(R.string.library_pins_edit_hint),
        style = AuraType.RowSubtitle,
        color = AuraPalette.OnGroundMuted,
        modifier = modifier
            .auraCompactoPanel(first = false, last = false)
            .padding(horizontal = AuraCompactoInset, vertical = 8.dp),
    )
}

/** The panel's part of a pin being reordered (the row itself, with its handle and ✕, is the hub's). */
@Composable
internal fun Modifier.auraCompactoEditRow(last: Boolean): Modifier = this
    .auraCompactoPanel(first = false, last = last)
    .padding(start = 2.dp, end = 2.dp)

/**
 * Nothing pinned yet: the pin at the left, «Fija lo que más escuchas», how to pin, and the three doors to the full lists — the end
 * of the panel that starts with «FIJADOS».
 */
@Composable
internal fun AuraCompactoPinsEmpty(
    onOpenFilter: (LibraryFilter) -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        modifier = modifier
            .auraCompactoPanel(first = false, last = true)
            .padding(start = AuraCompactoInset, end = AuraCompactoInset, top = 12.dp, bottom = 8.dp),
    ) {
        AuraIconGlyph(icon = AuraIcons.Pin, contentDescription = null, size = 24.dp, tint = AuraPalette.Teal)
        Column(Modifier.weight(1f)) {
            Text(
                text = stringResource(R.string.library_pins_empty_title),
                style = AuraType.RowTitle.copy(fontWeight = FontWeight.ExtraBold),
                color = AuraPalette.OnGround,
            )
            Text(
                text = stringResource(R.string.library_pins_empty_body),
                style = AuraType.RowSubtitle,
                color = AuraPalette.OnGroundMuted,
                modifier = Modifier.padding(top = 4.dp),
            )
            AuraCompactoJumpCells(onOpenFilter = onOpenFilter)
        }
    }
}

/** «VER TODO» and the three full lists as a thin solid bar under the panel; on large fonts the three wrap under the label. */
@Composable
internal fun AuraCompactoSeeAll(
    onOpenFilter: (LibraryFilter) -> Unit,
    modifier: Modifier = Modifier,
) {
    FlowRow(
        horizontalArrangement = Arrangement.SpaceBetween,
        modifier = modifier
            .padding(start = AURA_BITCHORD_GUTTER, end = AURA_BITCHORD_GUTTER, top = 8.dp)
            .fillMaxWidth()
            .clip(AuraCompactoTrackShape)
            .background(AuraSearchSolidFill)
            .padding(start = 14.dp, end = 6.dp),
    ) {
        Text(
            text = stringResource(R.string.library_pins_see_all).uppercase(),
            style = AuraType.RowSubtitle.copy(fontSize = 12.sp, lineHeight = 16.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = 1.sp),
            color = AuraPalette.OnGroundMuted,
            maxLines = 1,
            softWrap = false,
            overflow = AuraDefaultOverflow,
            modifier = Modifier
                .align(Alignment.CenterVertically)
                .padding(end = 8.dp),
        )
        Box(Modifier.align(Alignment.CenterVertically)) { AuraCompactoJumpCells(onOpenFilter = onOpenFilter, top = 0.dp) }
    }
}

/** The three doors to the full lists (Listas · Álbumes · Artistas), the same three as the chips and today's «Ver todo». */
@Composable
private fun AuraCompactoJumpCells(onOpenFilter: (LibraryFilter) -> Unit, top: Dp = 6.dp) {
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        modifier = Modifier.padding(top = top),
    ) {
        AuraCompactoJumpCell(stringResource(R.string.library_pins_filter_playlists)) {
            ActionLog.tap(ActionId.LIBPIN_JUMP_PLAYLISTS)
            onOpenFilter(LibraryFilter.PLAYLISTS)
        }
        AuraCompactoJumpCell(stringResource(R.string.filter_albums)) {
            ActionLog.tap(ActionId.LIBPIN_JUMP_ALBUMS)
            onOpenFilter(LibraryFilter.ALBUMS)
        }
        AuraCompactoJumpCell(stringResource(R.string.filter_artists)) {
            ActionLog.tap(ActionId.LIBPIN_JUMP_ARTISTS)
            onOpenFilter(LibraryFilter.ARTISTS)
        }
    }
}

@Composable
private fun AuraCompactoJumpCell(label: String, onClick: () -> Unit) {
    // The pill DRAWS at ~34 dp; the finger gets the 48 dp Android requires (AuraSortControl's way).
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .minimumInteractiveComponentSize()
            .clip(AuraShapes.Pill)
            .background(AuraPalette.SurfaceFill)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 8.dp),
    ) {
        Text(
            text = label,
            style = AuraType.Chip.copy(fontSize = 13.sp, fontWeight = FontWeight.Bold),
            color = AuraPalette.Teal,
            maxLines = 1,
            softWrap = false,
            overflow = AuraDefaultOverflow,
        )
    }
}
