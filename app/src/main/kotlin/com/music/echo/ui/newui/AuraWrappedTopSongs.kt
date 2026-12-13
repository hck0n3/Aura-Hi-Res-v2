package iad1tya.echo.music.ui.newui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import iad1tya.echo.music.LocalPlayerAwareWindowInsets
import iad1tya.echo.music.LocalPlayerConnection
import iad1tya.echo.music.R
import iad1tya.echo.music.db.entities.Song
import iad1tya.echo.music.stats.ListeningStats
import iad1tya.echo.music.ui.utils.isWideLayoutWindow
import iad1tya.echo.music.ui.utils.rememberIsTvOrCar
import iad1tya.echo.music.ui.utils.tvFocusRestorer
import iad1tya.echo.music.ui.utils.tvFocusable
import iad1tya.echo.music.utils.ActionId
import iad1tya.echo.music.utils.ActionLog

/**
 * «Tus canciones más escuchadas en AAAA» (owner 2026-12-03): the year's top songs as a list the user can play, shuffle and
 * save to the library as a playlist. A row plays the list from that song; ⋮ or a long press opens the normal song menu.
 * Songs with no library row (none expected: they were all heard) are shown without actions. On a wide window the cover
 * and the buttons stay on the left and the list takes the rest.
 */
@Composable
internal fun AuraWrappedTopSongs(
    navController: NavController,
    title: String,
    entries: List<ListeningStats.Entry>,
    songs: Map<String, Song>,
    saved: Boolean,
    onSave: (String) -> Unit,
    onOpenSaved: () -> Unit,
    onBack: () -> Unit,
    /** The cover's square instead of the songs' covers (a genre's list: [AuraWrappedGenreListArt]). */
    art: (@Composable (Dp) -> Unit)? = null,
    /** Row 1129 (owner 2026-12-13, «A · Foto del Nº 1», phone): the list's cover from the top edge, fading into the ground. */
    portada: Boolean = false,
) {
    // The wide shell's own rule: never a phone on its side, where the side column could not hold the buttons.
    val window = auraWindowInfo()
    val wide = isWideLayoutWindow(window.widthDp, window.heightDp) && auraPaneWidthDp() >= AURA_MEDIUM_MIN_WIDTH_DP
    val play = rememberAuraWrappedPlay(title = title, entries = entries, songs = songs)
    val openMenu = rememberAuraWrappedSongMenu(navController)
    val playerConnection = LocalPlayerConnection.current ?: return
    val mediaMetadata by playerConnection.mediaMetadata.collectAsState()
    val isPlaying by playerConnection.isEffectivelyPlaying.collectAsState()
    val playable = entries.count { it.id in songs }

    val header: @Composable (Modifier, Dp?) -> Unit = { modifier, bleedTop ->
        AuraWrappedTopSongsHeader(
            title = title,
            entries = entries,
            playable = playable,
            saved = saved,
            onBack = onBack,
            onPlay = {
                ActionLog.tap(ActionId.WRAPPED_PLAY)
                play(null, false)
            },
            onShuffle = {
                ActionLog.tap(ActionId.WRAPPED_SHUFFLE)
                play(null, true)
            },
            onSave = {
                ActionLog.tap(ActionId.WRAPPED_SAVE)
                if (saved) onOpenSaved() else onSave(title)
            },
            modifier = modifier,
            art = art,
            bleedTop = bleedTop,
        )
    }
    val rows: LazyListScope.() -> Unit = {
        itemsIndexed(entries, key = { _, e -> e.id }) { index, entry ->
            val song = songs[entry.id]
            AuraSongRow(
                title = song?.song?.title ?: entry.name,
                subtitle = song?.artists?.joinToString { it.name } ?: entry.subtitle,
                thumbnailUrl = song?.song?.thumbnailUrl ?: entry.thumbnailUrl,
                seed = entry.id,
                isActive = entry.id == mediaMetadata?.id,
                isPlaying = isPlaying,
                liked = song?.song?.liked == true,
                explicit = song?.song?.explicit == true,
                leading = {
                    Text(
                        text = "${index + 1}",
                        style = AuraType.RowTitle,
                        color = AuraPalette.Teal,
                        maxLines = 1,
                        overflow = AuraDefaultOverflow,
                        modifier = Modifier.width(30.dp),
                    )
                },
                onClick = if (song == null) null else ({
                    ActionLog.tap(ActionId.WRAPPED_SONG)
                    play(entry.id, false)
                }),
                onLongClick = song?.let { s -> { openMenu(s) } },
                onMenuClick = song?.let { s -> { openMenu(s) } },
                menuContentDescription = stringResource(R.string.more_options),
            )
        }
    }

    if (wide) {
        Row(Modifier.fillMaxSize()) {
            header(
                Modifier
                    .width(340.dp)
                    .fillMaxHeight()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = AuraSpacing.Gutter, vertical = 16.dp),
                null,
            )
            LazyColumn(
                contentPadding = PaddingValues(top = 16.dp, bottom = 32.dp),
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .tvFocusRestorer(),
                content = rows,
            )
        }
    } else {
        val listState = rememberLazyListState()
        // Row 1129: on the phone the list starts at the top edge and the mini's room goes inside it (row 1106).
        val bottomInset = LocalPlayerAwareWindowInsets.current.asPaddingValues().calculateBottomPadding()
        LazyColumn(
            state = listState,
            contentPadding = PaddingValues(bottom = 32.dp + if (portada) bottomInset else 0.dp),
            modifier = Modifier
                .fillMaxSize()
                .tvFocusRestorer(),
        ) {
            item(key = "wrapped_list_header", contentType = "wrapped_list_header") {
                if (portada) {
                    BoxWithConstraints(Modifier.fillMaxWidth()) {
                        val bleed = maxWidth * AURA_WRAPPED_LIST_BLEED_RATIO
                        AuraWrappedListBleed(title = title, entries = entries, art = art, width = maxWidth, height = bleed)
                        header(
                            Modifier
                                .fillMaxWidth()
                                .padding(horizontal = AuraSpacing.Gutter)
                                .padding(bottom = 16.dp),
                            bleed * AURA_WRAPPED_LIST_TITLE_AT,
                        )
                    }
                } else {
                    header(
                        Modifier
                            .fillMaxWidth()
                            .padding(horizontal = AuraSpacing.Gutter, vertical = 16.dp),
                        null,
                    )
                }
            }
            rows()
        }
        if (portada) AuraWrappedTopScrim(listState)
    }
}

/** Row 1129: the list's cover on the phone, the window's width wide and 300 / 360 of it tall (mock17), the title at 0.78 of it. */
private const val AURA_WRAPPED_LIST_BLEED_RATIO = 300f / 360f
private const val AURA_WRAPPED_LIST_TITLE_AT = 0.78f

/**
 * Row 1129: the list's own cover (its first four covers, one with fewer, or the genre's square [art]) from the top edge,
 * cropped to [height] and fading into the ground — the same pictures and sizes the square cover asks for, nothing more.
 */
@Composable
private fun AuraWrappedListBleed(
    title: String,
    entries: List<ListeningStats.Entry>,
    art: (@Composable (Dp) -> Unit)?,
    width: Dp,
    height: Dp,
) {
    val ground = AuraPalette.Ground
    val fade = remember(ground) {
        Brush.verticalGradient(
            0f to ground.copy(alpha = 0.5f),
            0.18f to Color.Transparent,
            0.45f to Color.Transparent,
            1f to ground,
        )
    }
    Box(
        Modifier
            .width(width)
            .height(height)
            .clipToBounds()
            .background(AuraPalette.coverPlaceholder(title)),
    ) {
        // The square at its full size, its foot cut by the frame (never squeezed into it).
        Box(Modifier.wrapContentHeight(align = Alignment.Top, unbounded = true)) {
            val covers = entries.take(4)
            if (art != null) {
                art(width)
            } else if (covers.size == 4) {
                Column {
                    covers.chunked(2).forEach { pair ->
                        Row { pair.forEach { AuraCover(thumbnailUrl = it.thumbnailUrl, size = width / 2, seed = it.id, shape = RectangleShape) } }
                    }
                }
            } else {
                covers.firstOrNull()?.let { AuraCover(thumbnailUrl = it.thumbnailUrl, size = width, seed = it.id, shape = RectangleShape) }
            }
        }
        Box(
            Modifier
                .matchParentSize()
                .background(fade),
        )
    }
}

@Composable
private fun AuraWrappedTopSongsHeader(
    title: String,
    entries: List<ListeningStats.Entry>,
    playable: Int,
    saved: Boolean,
    onBack: () -> Unit,
    onPlay: () -> Unit,
    onShuffle: () -> Unit,
    onSave: () -> Unit,
    modifier: Modifier = Modifier,
    art: (@Composable (Dp) -> Unit)? = null,
    /** Row 1129: where the title starts over the cover drawn from the top edge ([AuraWrappedListBleed]); null = today's header. */
    bleedTop: Dp? = null,
) {
    val isTvOrCar = rememberIsTvOrCar()
    Column(verticalArrangement = Arrangement.spacedBy(14.dp), modifier = modifier) {
        if (bleedTop != null) {
            // Row 1129: the ‹ as the floating round glass control, over the cover under the status bar.
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(bleedTop),
            ) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .windowInsetsPadding(LocalPlayerAwareWindowInsets.current.only(WindowInsetsSides.Top))
                        .padding(top = 12.dp),
                ) {
                    Box(Modifier.size(AuraTopControlSize).auraTopControlGlass(CircleShape))
                    AuraIconButton(
                        icon = Icons.AutoMirrored.Rounded.ArrowBack,
                        contentDescription = stringResource(R.string.back_button_desc),
                        onClick = onBack,
                        modifier = Modifier.tvFocusable(isTvOrCar, CircleShape),
                    )
                }
            }
        } else {
            AuraIconButton(
                icon = Icons.AutoMirrored.Rounded.ArrowBack,
                contentDescription = stringResource(R.string.back_button_desc),
                onClick = onBack,
                modifier = Modifier.tvFocusable(isTvOrCar, CircleShape),
            )
            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                AuraWrappedListCover(title = title, body = null, label = "", entries = entries, size = 220.dp, onClick = null, art = art)
            }
        }
        Text(text = title, style = AuraType.ScreenTitle, color = AuraPalette.OnGround)
        Text(
            text = pluralStringResource(R.plurals.n_song, entries.size, entries.size),
            style = AuraType.RowSubtitle,
            color = AuraPalette.OnGroundMuted,
            maxLines = 1,
            overflow = AuraDefaultOverflow,
        )
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            AuraWrappedPill(
                text = stringResource(R.string.play),
                icon = AuraIcons.Play,
                accent = true,
                enabled = playable > 0,
                onClick = onPlay,
            )
            AuraIconButton(
                icon = AuraIcons.Shuffle,
                contentDescription = stringResource(R.string.shuffle),
                onClick = onShuffle,
                enabled = playable > 0,
                tint = AuraPalette.Teal,
                modifier = Modifier.tvFocusable(isTvOrCar, CircleShape),
            )
        }
        AuraWrappedPill(
            text = stringResource(if (saved) R.string.wrapped_list_saved else R.string.wrapped_list_save),
            icon = if (saved) AuraIcons.Check else AuraIcons.PlaylistAdd,
            accent = false,
            enabled = playable > 0,
            onClick = onSave,
        )
    }
}

/** A pill button: the teal accent (play) or the Aura plate with its hairline (save). */
@Composable
private fun AuraWrappedPill(
    text: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    accent: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    val isTvOrCar = rememberIsTvOrCar()
    val ink = if (accent) AuraPalette.OnAccent else AuraPalette.OnGround
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier
            .tvFocusable(isTvOrCar, AuraShapes.Pill)
            .clip(AuraShapes.Pill)
            .background(if (accent) AuraPalette.Teal else AuraPalette.SurfaceFill)
            .then(if (accent) Modifier else Modifier.border(1.dp, AuraPalette.SurfaceLine, AuraShapes.Pill))
            .auraClickableInternal(onClick = onClick, enabled = enabled, contentDescription = text)
            .padding(horizontal = 18.dp, vertical = 12.dp),
    ) {
        AuraIconGlyph(icon = icon, contentDescription = null, size = 18.dp, tint = ink)
        Text(text = text, style = AuraType.Chip, color = ink, maxLines = 2, overflow = AuraDefaultOverflow)
    }
}
