package iad1tya.echo.music.ui.newui

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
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
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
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
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import iad1tya.echo.music.LocalDatabase
import iad1tya.echo.music.R
import iad1tya.echo.music.constants.HideVideoSongsKey
import iad1tya.echo.music.constants.LibraryFilter
import iad1tya.echo.music.db.DownloadedSongCounts
import iad1tya.echo.music.utils.ActionId
import iad1tya.echo.music.utils.ActionLog
import iad1tya.echo.music.utils.LibraryPinKind
import iad1tya.echo.music.utils.rememberPreference
import java.util.Locale

/*
 * Row 1121 (owner 2026-12-13): Biblioteca «D · Revista» on the phone (new design, upright Compact window; TV, car, tablet, fold and
 * wide windows keep the hub as it was). A magazine: the covers' heading with a bigger title, the four lists as text tabs, «Tu música»
 * as a two-column index of the shortcuts, «Fijados» with the first pin as a wide featured cover and the rest numbered (or a two-column
 * grid), and «Ver todo» as three big links with «+ Nueva lista», which opens the SAME menu as the «+». Every shortcut, pin, menu,
 * gesture and state of the hub is kept; only the drawing changes. Nothing here samples the screen or the network per frame.
 */

/** Font scale from which the side-by-side parts of the page stack (the artist page's editorial rule). */
private const val AURA_REVISTA_STACK_SCALE = 1.3f

/** The featured pin's width : height (the mock's 328 × 196 card). */
private const val AURA_REVISTA_FEATURED_RATIO = 328f / 196f

private val AuraRevistaFeaturedShape = RoundedCornerShape(14.dp)

/**
 * The mock's colour of each shortcut's icon. Keyed by the shortcut's icon, which is unique per shortcut in the hub (AuraLibraryHub
 * `shortcuts`); an icon not listed keeps the accent.
 */
private fun auraRevistaShortcutTint(icon: ImageVector): Color = when (icon) {
    AuraIcons.HeartFilled -> Color(0xFFE0245E)
    AuraIcons.Export -> Color(0xFFF97316)
    AuraIcons.Video -> Color(0xFF8B5CF6)
    AuraIcons.Speed -> Color(0xFFD4A20A)
    AuraIcons.Downloaded -> Color(0xFF0F9F8F)
    AuraIcons.Cloud -> Color(0xFF0C8BD0)
    AuraIcons.Album -> Color(0xFFC03FD9)
    AuraIcons.Lyrics -> Color(0xFF5B5EE8)
    AuraIcons.Device -> Color(0xFF1FA855)
    else -> AuraPalette.Teal
}

/**
 * Text tabs with an underline under the chosen one (the Stats page's `AuraStatsModeTabs`), sliding sideways with large fonts
 * instead of cutting a word. [ruled]: a hairline under the whole row. [idleAlpha]: how bright the tabs not chosen are.
 */
@Composable
internal fun <T> AuraRevistaTextTabs(
    options: List<Pair<T, String>>,
    selected: T?,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier,
    idleAlpha: Float = 0.8f,
    ruled: Boolean = false,
) {
    val underline = AuraPalette.Teal
    val rule = AuraPalette.OnGround.copy(alpha = 0.14f)
    Row(
        horizontalArrangement = Arrangement.spacedBy(18.dp),
        modifier = modifier
            .fillMaxWidth()
            .then(
                if (ruled) {
                    Modifier.drawBehind {
                        val line = 1.dp.toPx()
                        drawRect(color = rule, topLeft = Offset(0f, size.height - line), size = Size(size.width, line))
                    }
                } else {
                    Modifier
                },
            )
            .horizontalScroll(rememberScrollState())
            .selectableGroup()
            .padding(horizontal = AURA_BITCHORD_GUTTER),
    ) {
        options.forEach { (option, label) ->
            val on = option == selected
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .heightIn(min = AuraSpacing.MinTouchTarget)
                    .widthIn(min = AuraSpacing.MinTouchTarget)
                    .selectable(selected = on, role = Role.Tab, onClick = { onSelect(option) }),
            ) {
                Text(
                    text = label,
                    style = AuraType.RowTitle.copy(fontWeight = FontWeight.Bold),
                    color = if (on) AuraPalette.OnGround else AuraPalette.OnGround.copy(alpha = idleAlpha),
                    maxLines = 1,
                    overflow = AuraDefaultOverflow,
                    modifier = Modifier
                        .drawBehind {
                            if (on) {
                                val line = 2.5.dp.toPx()
                                drawRect(color = underline, topLeft = Offset(0f, size.height - line), size = Size(size.width, line))
                            }
                        }
                        .padding(bottom = 5.dp),
                )
            }
        }
    }
}

/**
 * A section's headline: a white rule above, the title large and bold, an optional small line under it, and [trailing] at its end.
 * When the two do not fit on one line (a long sort name, large fonts) [trailing] wraps under the title instead of squeezing it. It
 * scrolls with the page (row 1037).
 */
@Composable
internal fun AuraRevistaHeadline(
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    trailing: (@Composable () -> Unit)? = null,
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(start = AURA_BITCHORD_GUTTER, end = AURA_BITCHORD_GUTTER, top = 22.dp),
    ) {
        Box(
            Modifier
                .fillMaxWidth()
                .height(3.dp)
                .background(AuraPalette.OnGround),
        )
        FlowRow(
            horizontalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(
                Modifier
                    .align(Alignment.CenterVertically)
                    .padding(vertical = 6.dp),
            ) {
                Text(
                    text = title,
                    style = AuraType.ScreenTitle.copy(
                        fontSize = 26.sp,
                        lineHeight = 1.15.em,
                        letterSpacing = (-0.02).em,
                        fontWeight = FontWeight.ExtraBold,
                    ),
                    color = AuraPalette.OnGround,
                    maxLines = 2,
                    overflow = AuraDefaultOverflow,
                    autoSize = TextAutoSize.StepBased(minFontSize = 16.sp, maxFontSize = 26.sp),
                    modifier = Modifier.semantics { heading() },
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
            if (trailing != null) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.align(Alignment.CenterVertically),
                ) { trailing() }
            }
        }
    }
}

/**
 * «Tu música»: the hub's shortcuts (the same list, the same hide-in-Ajustes rules, the same actions) as a two-column index — the
 * icon in its colour, the name, and the count Inicio shows on its tiles for «Canciones que me gustan» and «Descargado». The counts
 * are the SAME Room flows Inicio reads (`likedSongsCount`, `downloadedSongCounts` with «Ocultar vídeos»): they re-read when the song
 * table changes, only while this index is composed. One column with large fonts.
 */
@Composable
internal fun AuraRevistaShortcutIndex(
    shortcuts: List<AuraLibraryShortcut>,
    modifier: Modifier = Modifier,
) {
    val database = LocalDatabase.current
    val likedCount by remember(database) { database.likedSongsCount() }.collectAsState(initial = 0)
    val downloadedCounts by remember(database) { database.downloadedSongCounts() }.collectAsState(initial = DownloadedSongCounts.EMPTY)
    val (hideVideoSongs) = rememberPreference(HideVideoSongsKey, false)
    val downloadedCount = downloadedCounts.listed(hideVideoSongs)
    val columns = if (LocalDensity.current.fontScale >= AURA_REVISTA_STACK_SCALE) 1 else 2
    val rule = AuraPalette.OnGround.copy(alpha = 0.12f)
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = AURA_BITCHORD_GUTTER),
    ) {
        shortcuts.chunked(columns).forEach { row ->
            Row(
                horizontalArrangement = Arrangement.spacedBy(14.dp),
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
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .sizeIn(minHeight = AuraSpacing.MinTouchTarget)
                            .clickable(role = Role.Button, onClick = shortcut.onClick)
                            .drawBehind {
                                val line = 1.dp.toPx()
                                drawRect(color = rule, topLeft = Offset(0f, size.height - line), size = Size(size.width, line))
                            }
                            .padding(vertical = 9.dp),
                    ) {
                        AuraIconGlyph(
                            icon = shortcut.icon,
                            contentDescription = null,
                            size = 18.dp,
                            tint = auraRevistaShortcutTint(shortcut.icon),
                        )
                        Text(
                            text = shortcut.label,
                            style = AuraType.RowTitle.copy(fontSize = 14.sp, lineHeight = 18.sp, fontWeight = FontWeight.SemiBold),
                            color = AuraPalette.OnGround,
                            // «Canciones que me gustan» takes the lines it needs in a half-width cell; never cut mid-word.
                            maxLines = 3,
                            overflow = AuraDefaultOverflow,
                            modifier = Modifier.weight(1f),
                        )
                        if (count != null) {
                            Text(
                                text = count.toString(),
                                style = AuraType.RowSubtitle.copy(fontWeight = FontWeight.Bold),
                                color = AuraPalette.OnGround.copy(alpha = 0.65f),
                                maxLines = 1,
                                softWrap = false,
                                overflow = AuraDefaultOverflow,
                            )
                        }
                    }
                }
                repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

/**
 * «Fijados» as a headline: «N elementos» under it, then (with two or more pins, not while editing) the sort and the grid / list
 * switch, and «Editar» / «Listo» in the accent (only when there is something to edit). [filter] (the kind tabs) goes under it.
 */
@Composable
internal fun AuraRevistaPinsHeader(
    count: Int,
    editing: Boolean,
    onToggleEdit: () -> Unit,
    controls: (@Composable () -> Unit)?,
    filter: (@Composable () -> Unit)?,
    modifier: Modifier = Modifier,
) {
    Column(modifier.fillMaxWidth()) {
        AuraRevistaHeadline(
            title = stringResource(R.string.library_pins_title),
            subtitle = if (count > 0) pluralStringResource(R.plurals.library_pins_count, count, count) else null,
            trailing = if (controls != null || count > 0) {
                ({
                    controls?.invoke()
                    if (count > 0) {
                        val label = stringResource(if (editing) R.string.library_pins_done else R.string.library_pins_edit)
                        val description = stringResource(if (editing) R.string.library_pins_done else R.string.library_pins_edit_cd)
                        Text(
                            text = label,
                            style = AuraType.RowTitle.copy(fontSize = 14.sp, fontWeight = FontWeight.Bold),
                            color = AuraPalette.Teal,
                            maxLines = 1,
                            overflow = AuraDefaultOverflow,
                            modifier = Modifier
                                .sizeIn(minHeight = AuraSpacing.MinTouchTarget, minWidth = AuraSpacing.MinTouchTarget)
                                .clip(AuraShapes.Highlight)
                                .clickable(
                                    role = Role.Button,
                                    onClickLabel = description,
                                    onClick = { ActionLog.tap(ActionId.LIBPIN_PINS_EDIT); onToggleEdit() },
                                )
                                .padding(start = 8.dp, top = 14.dp, bottom = 14.dp),
                        )
                    }
                })
            } else {
                null
            },
        )
        filter?.invoke()
    }
}

/**
 * The pins' sort as a small text button next to the headline: ⇅ and the criterion open the same options; the arrow beside it flips
 * the direction (hidden on «Mi orden», as today).
 */
@Composable
internal fun <T> AuraRevistaSortControl(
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
 * The first pin, featured across the page: its cover cropped wide under a dark fade, «FIJADO», its name large and «type · count».
 * Tap opens it, a long press opens its menu, an album in the library keeps its ▶ and the one playing its mark.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun AuraRevistaFeaturedPin(
    resolved: AuraResolvedPin,
    isActive: Boolean,
    isPlaying: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    onPlay: (() -> Unit)?,
    modifier: Modifier = Modifier,
) {
    val playLabel = stringResource(R.string.play)
    val showPlay = onPlay != null && resolved.pin.kind == LibraryPinKind.ALBUM && !isActive
    BoxWithConstraints(modifier.fillMaxWidth()) {
        AuraCover(
            thumbnailUrl = resolved.thumbnailUrl,
            size = maxWidth,
            seed = resolved.pin.id,
            shape = AuraRevistaFeaturedShape,
            decodeTo = 720,
            ratio = AURA_REVISTA_FEATURED_RATIO,
            modifier = Modifier
                .clip(AuraRevistaFeaturedShape)
                .combinedClickable(
                    onClick = onClick,
                    onClickLabel = resolved.title,
                    onLongClick = onLongClick,
                ),
        ) {
            Box(
                Modifier
                    .matchParentSize()
                    .drawWithCache {
                        val fade = Brush.verticalGradient(
                            0f to Color.Transparent,
                            0.3f to Color.Transparent,
                            1f to Color.Black.copy(alpha = 0.72f),
                        )
                        onDrawBehind { drawRect(fade) }
                    },
            )
            Column(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .fillMaxWidth()
                    .padding(start = 14.dp, top = 14.dp, bottom = 14.dp, end = if (showPlay) 56.dp else 14.dp),
            ) {
                Text(
                    text = stringResource(R.string.library_pinned_cd).uppercase(Locale.ROOT),
                    style = AuraType.RowSubtitle.copy(fontSize = 11.sp, lineHeight = 14.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = 1.6.sp),
                    color = AuraPalette.Teal,
                    maxLines = 1,
                    overflow = AuraDefaultOverflow,
                )
                Text(
                    text = resolved.title,
                    style = AuraType.ScreenTitle.copy(
                        fontSize = 28.sp,
                        lineHeight = 1.05.em,
                        letterSpacing = (-0.02).em,
                        fontWeight = FontWeight.ExtraBold,
                    ),
                    color = Color.White,
                    // Row 399: a list's whole name (it shrinks first; a third line before any cut).
                    maxLines = if (resolved.contentKind == AuraContentKind.Playlist) 3 else 2,
                    overflow = AuraDefaultOverflow,
                    autoSize = TextAutoSize.StepBased(minFontSize = 16.sp, maxFontSize = 28.sp),
                    modifier = Modifier.padding(top = 2.dp),
                )
                Text(
                    text = resolved.subtitleText(),
                    style = AuraType.RowSubtitle,
                    color = Color.White.copy(alpha = 0.8f),
                    maxLines = 1,
                    overflow = AuraDefaultOverflow,
                    modifier = Modifier.padding(top = 2.dp),
                )
            }
            if (isActive) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(10.dp)
                        .size(28.dp)
                        .clip(CircleShape)
                        .background(AuraPalette.Ground.copy(alpha = 0.72f)),
                    contentAlignment = Alignment.Center,
                ) {
                    if (isPlaying) {
                        AuraPlayingBars()
                    } else {
                        AuraIconGlyph(icon = AuraIcons.Pause, contentDescription = null, size = 14.dp, tint = AuraPalette.Teal)
                    }
                }
            }
            if (showPlay && onPlay != null) {
                // 48 dp touch target centred on the 34 dp disc, as the ▶ of the pinned covers.
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .offset(x = (-4).dp, y = (-4).dp)
                        .size(48.dp)
                        .clip(CircleShape)
                        .clickable(role = Role.Button, onClickLabel = playLabel, onClick = onPlay),
                    contentAlignment = Alignment.Center,
                ) {
                    Box(
                        modifier = Modifier
                            .size(34.dp)
                            .clip(CircleShape)
                            .background(AuraPalette.Ground.copy(alpha = 0.72f)),
                        contentAlignment = Alignment.Center,
                    ) {
                        AuraIconGlyph(icon = AuraIcons.Play, contentDescription = playLabel, size = 17.dp, tint = AuraPalette.OnGround)
                    }
                }
            }
        }
    }
}

/** A pin after the featured one: its place («02», «03»…) large and faint before [content] (the pinned list's own row), a hairline under. */
@Composable
internal fun AuraRevistaNumbered(
    number: Int,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    val rule = AuraPalette.OnGround.copy(alpha = 0.10f)
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = AURA_BITCHORD_GUTTER)
            .drawBehind {
                val line = 1.dp.toPx()
                drawRect(color = rule, topLeft = Offset(0f, size.height - line), size = Size(size.width, line))
            },
    ) {
        Text(
            text = String.format(Locale.ROOT, "%02d", number),
            style = AuraType.ScreenTitle.copy(fontSize = 24.sp, lineHeight = 1.1.em, letterSpacing = (-0.04).em, fontWeight = FontWeight.ExtraBold),
            color = AuraPalette.OnGround.copy(alpha = 0.35f),
            maxLines = 1,
            softWrap = false,
            overflow = AuraDefaultOverflow,
            modifier = Modifier
                .widthIn(min = 36.dp)
                .clearAndSetSemantics {},
        )
        Spacer(Modifier.width(6.dp))
        Box(Modifier.weight(1f)) { content() }
    }
}

/**
 * «Ver todo»: the headline with «+ Nueva lista» (the «+» menu: create, AI, Spotify, YouTube link, migrate), and the three full lists
 * as big links — the same three doors as the chips and the old «Ver todo» row. Stacked with large fonts.
 */
@Composable
internal fun AuraRevistaSeeAll(
    onOpenFilter: (LibraryFilter) -> Unit,
    onNewList: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val newListLabel = stringResource(R.string.library_revista_new_list)
    Column(modifier.fillMaxWidth()) {
        AuraRevistaHeadline(
            title = stringResource(R.string.library_pins_see_all),
            trailing = {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .clip(AuraShapes.Pill)
                        .clickable(role = Role.Button, onClick = onNewList),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        modifier = Modifier
                            .clip(AuraShapes.Pill)
                            .background(AuraPalette.Teal)
                            .padding(horizontal = 12.dp, vertical = 7.dp),
                    ) {
                        AuraIconGlyph(icon = AuraIcons.Plus, contentDescription = null, size = 15.dp, tint = AuraPalette.OnAccent)
                        Text(
                            text = newListLabel,
                            style = AuraType.Chip.copy(fontSize = 13.sp, fontWeight = FontWeight.ExtraBold),
                            color = AuraPalette.OnAccent,
                            maxLines = 2,
                            overflow = AuraDefaultOverflow,
                        )
                    }
                }
            },
        )
        val links = listOf(
            Triple(R.string.library_pins_filter_playlists, LibraryFilter.PLAYLISTS, ActionId.LIBPIN_JUMP_PLAYLISTS),
            Triple(R.string.filter_albums, LibraryFilter.ALBUMS, ActionId.LIBPIN_JUMP_ALBUMS),
            Triple(R.string.filter_artists, LibraryFilter.ARTISTS, ActionId.LIBPIN_JUMP_ARTISTS),
        )
        val link: @Composable (Int, LibraryFilter, ActionId) -> Unit = { labelRes, filter, action ->
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                modifier = Modifier
                    .sizeIn(minHeight = AuraSpacing.MinTouchTarget)
                    .clip(AuraShapes.Highlight)
                    .clickable(role = Role.Button, onClick = {
                        when (action) {
                            ActionId.LIBPIN_JUMP_PLAYLISTS -> ActionLog.tap(ActionId.LIBPIN_JUMP_PLAYLISTS)
                            ActionId.LIBPIN_JUMP_ALBUMS -> ActionLog.tap(ActionId.LIBPIN_JUMP_ALBUMS)
                            else -> ActionLog.tap(ActionId.LIBPIN_JUMP_ARTISTS)
                        }
                        onOpenFilter(filter)
                    }),
            ) {
                Text(
                    text = stringResource(labelRes),
                    style = AuraType.RowTitle.copy(fontSize = 18.sp, lineHeight = 22.sp, fontWeight = FontWeight.ExtraBold),
                    color = AuraPalette.OnGround,
                    maxLines = 1,
                    softWrap = false,
                    overflow = AuraDefaultOverflow,
                )
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.ArrowForward,
                    contentDescription = null,
                    tint = AuraPalette.OnGround,
                    modifier = Modifier.size(18.dp),
                )
            }
        }
        if (LocalDensity.current.fontScale >= AURA_REVISTA_STACK_SCALE) {
            Column(Modifier.padding(horizontal = AURA_BITCHORD_GUTTER)) {
                links.forEach { (labelRes, filter, action) -> link(labelRes, filter, action) }
            }
        } else {
            Row(
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = AURA_BITCHORD_GUTTER),
            ) {
                links.forEach { (labelRes, filter, action) -> link(labelRes, filter, action) }
            }
        }
    }
}
