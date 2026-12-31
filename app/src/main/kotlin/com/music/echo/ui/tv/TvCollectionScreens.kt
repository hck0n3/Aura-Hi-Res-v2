package iad1tya.echo.music.ui.tv

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.FlowRowScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.media3.common.Player
import androidx.navigation.NavController
import com.music.innertube.models.YTItem
import iad1tya.echo.music.ui.player.rememberSongCover
import iad1tya.echo.music.LocalDatabase
import iad1tya.echo.music.LocalPlayerConnection
import iad1tya.echo.music.R
import iad1tya.echo.music.constants.DataSaverEnabledKey
import iad1tya.echo.music.constants.HideExplicitKey
import iad1tya.echo.music.constants.HideVideoSongsKey
import iad1tya.echo.music.constants.SongSortDescendingKey
import iad1tya.echo.music.constants.SongSortType
import iad1tya.echo.music.constants.SongSortTypeKey
import iad1tya.echo.music.constants.YtmSyncKey
import iad1tya.echo.music.db.entities.Album
import iad1tya.echo.music.db.entities.Song
import iad1tya.echo.music.extensions.toMediaItem
import iad1tya.echo.music.models.toMediaMetadata
import iad1tya.echo.music.playback.ShuffleContexts
import iad1tya.echo.music.playback.queues.ListQueue
import iad1tya.echo.music.playback.queues.LocalAlbumRadio
import iad1tya.echo.music.playback.queues.YouTubePlaylistQueue
import iad1tya.echo.music.ui.component.LocalMenuState
import iad1tya.echo.music.ui.component.rememberHeardSongIds
import iad1tya.echo.music.ui.component.rememberPlayedShuffleSet
import iad1tya.echo.music.ui.component.rememberShuffleMemoryPrompt
import iad1tya.echo.music.ui.menu.AlbumMenu
import iad1tya.echo.music.ui.menu.PlaylistMenu
import iad1tya.echo.music.ui.menu.SongMenu
import iad1tya.echo.music.ui.menu.YouTubePlaylistMenu
import iad1tya.echo.music.ui.menu.YouTubeSongMenu
import iad1tya.echo.music.ui.newui.AuraBadgedTitle
import iad1tya.echo.music.ui.newui.AuraCover
import iad1tya.echo.music.ui.newui.AuraExplicitBadge
import iad1tya.echo.music.ui.newui.AuraGeneratedCover
import iad1tya.echo.music.ui.newui.AuraIcons
import iad1tya.echo.music.ui.newui.AuraPalette
import iad1tya.echo.music.ui.newui.asFooterSong
import iad1tya.echo.music.ui.newui.rememberFooterPage
import iad1tya.echo.music.ui.newui.rememberRelatedForPage
import iad1tya.echo.music.ui.newui.appleAudioLabel
import iad1tya.echo.music.ui.newui.rememberAlbumSwap
import iad1tya.echo.music.ui.newui.appleReleaseDateText
import iad1tya.echo.music.ui.newui.auraAutoPlaylistTitle
import iad1tya.echo.music.ui.newui.auraGeneratedCoverFor
import iad1tya.echo.music.ui.newui.auraSortedCachedSongs
import iad1tya.echo.music.ui.newui.auraStartLocalPlaylistShuffle
import iad1tya.echo.music.ui.newui.auraStartSongCollectionShuffle
import iad1tya.echo.music.ui.newui.auraToggleAlbumSaved
import iad1tya.echo.music.ui.newui.auraToggleOnlinePlaylistSaved
import iad1tya.echo.music.ui.newui.navigateOnce
import iad1tya.echo.music.ui.newui.openArtistDiscography
import iad1tya.echo.music.ui.newui.rememberAuraAlbumShuffle
import iad1tya.echo.music.ui.newui.rememberAuraOnlinePlaylistShuffle
import iad1tya.echo.music.utils.ActionId
import iad1tya.echo.music.utils.ActionLog
import iad1tya.echo.music.utils.rememberOfflineState
import iad1tya.echo.music.utils.rememberEnumPreference
import iad1tya.echo.music.utils.rememberPreference
import iad1tya.echo.music.viewmodels.AlbumViewModel
import iad1tya.echo.music.viewmodels.AutoPlaylistViewModel
import iad1tya.echo.music.viewmodels.CachePlaylistViewModel
import iad1tya.echo.music.viewmodels.LocalPlaylistViewModel
import iad1tya.echo.music.viewmodels.OnlinePlaylistViewModel
import iad1tya.echo.music.viewmodels.TopPlaylistViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext

/**
 * The album / playlist page of the TV (the reference's album): on the LEFT the cover, the big title, the artist with a small
 * avatar, «Álbum • año • N canciones», the round actions and the big play; on the RIGHT the vertical track list (cover,
 * title, artist, a check when it is saved) and, under it, the page's related shelves; the artist's photo (or the cover)
 * faded behind on the right. Every action is the Aura page's own call (shared functions in the Aura screens, never copies).
 */
@Composable
internal fun TvCollectionLayout(
    coverUrl: String?,
    seed: String,
    title: String,
    artistName: String?,
    artistAvatar: String?,
    onArtistClick: (() -> Unit)?,
    meta: String?,
    backdropUrl: String?,
    memory: TvFocusMemory,
    actions: @Composable FlowRowScope.() -> Unit,
    content: LazyListScope.() -> Unit,
    onNearEnd: (() -> Unit)? = null,
    /** Lines under [meta] (the album's Apple Music ℗ line and audio label), at most two. */
    metaNote: String? = null,
    /** Drawn instead of the [coverUrl] cover, at the size the column gives it (the artist lists' one cover, row 1236). */
    cover: (@Composable (Dp) -> Unit)? = null,
    /** A list YouTube Music or Aura made: the [coverUrl] cover is its generated one (registry 961). */
    generated: AuraGeneratedCover? = null,
    /**
     * Row 1236: [coverUrl] and [backdropUrl] are the list's own picture — YouTube's 2×2 collage shows as its first cover in the
     * cover, the backdrop and the page's tint alike.
     */
    listArt: Boolean = false,
) {
    val listState = rememberLazyListState()
    if (onNearEnd != null) {
        LaunchedEffect(listState) {
            snapshotFlow {
                val info = listState.layoutInfo
                (info.visibleItemsInfo.lastOrNull()?.index ?: 0) >= info.totalItemsCount - 4
            }.collect { if (it) onNearEnd() }
        }
    }
    // Row 2380: a list whose first song is a video shows that song's cover, never its frame.
    val pageCover = rememberSongCover(coverUrl)
    val wash = rememberTvCoverTint(pageCover, listArt)
    Box(
        modifier = Modifier
            .fillMaxSize()
            .tvDownTo(memory.music)
            .tvGround(),
    ) {
        TvBackdrop(url = rememberSongCover(backdropUrl, searching = null), widthFraction = 0.6f, heightFraction = 0.85f, modifier = Modifier.tvBleedUnderTopBar(), listArt = listArt)
        Row(Modifier.fillMaxSize().tvCoverWash(wash)) {
            // Spotify's album page (photo 7a284efa): the left column is 0.36 of the screen, the list starts right after it.
            Column(
                verticalArrangement = Arrangement.Center,
                modifier = Modifier
                    .fillMaxWidth(TV_PAGE_LEFT_FRACTION)
                    .fillMaxHeight()
                    .tvBesideMusic(memory)
                    .padding(start = TvSpacing.Edge, end = 20.dp, bottom = 24.dp),
            ) {
                // The cover takes the height the text and the actions leave, never more than Spotify's 146 dp: everything of the
                // column stays on screen and the play button keeps its size.
                BoxWithConstraints(Modifier.weight(1f, fill = false)) {
                    if (cover != null) {
                        cover(minOf(maxWidth, maxHeight, TvPageCoverSize))
                    } else {
                        AuraCover(
                            thumbnailUrl = pageCover,
                            size = minOf(maxWidth, maxHeight, TvPageCoverSize),
                            seed = seed,
                            shape = TvShapes.Card,
                            decodeTo = TV_BACKDROP_DECODE_PX,
                            generated = generated,
                            listArt = listArt,
                        )
                    }
                }
                Spacer(Modifier.height(16.dp))
                TvFitText(title, TvType.Title, lines = 3)
                if (!artistName.isNullOrBlank()) {
                    Spacer(Modifier.height(8.dp))
                    TvArtistChip(name = artistName, avatar = artistAvatar, onClick = onArtistClick)
                }
                if (!meta.isNullOrBlank()) {
                    Spacer(Modifier.height(6.dp))
                    Text(meta, style = TvType.Body, color = TvColors.OnGroundMuted, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                if (!metaNote.isNullOrBlank()) {
                    Spacer(Modifier.height(2.dp))
                    Text(metaNote, style = TvType.CardSubtitle, color = TvColors.OnGroundMuted, maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
                Spacer(Modifier.height(18.dp))
                // The big play first, at its full size; the round actions follow (Spotify's 36–38 dp circles) and wrap to a second
                // row only when the column is too narrow.
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                    itemVerticalAlignment = Alignment.CenterVertically,
                ) {
                    actions()
                }
            }
            LazyColumn(
                state = listState,
                contentPadding = PaddingValues(top = 20.dp, bottom = 48.dp, end = TvSpacing.Edge),
                modifier = Modifier
                    .fillMaxSize()
                    .tvListScrollbar(listState)
                    .tvMusic(memory.music)
                    .focusRestorer(),
                content = content,
            )
        }
    }
}

/** The artist line of the left column: a small round avatar and the name; focusable when it opens the artist. */
@Composable
private fun TvArtistChip(name: String, avatar: String?, onClick: (() -> Unit)?) {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .clip(TvShapes.Pill)
            .then(if (focused) Modifier.background(TvColors.OnGround) else Modifier)
            .then(
                if (onClick != null) {
                    Modifier.clickable(interactionSource = interaction, indication = null, role = Role.Button, onClick = onClick)
                } else {
                    Modifier
                },
            )
            .padding(end = 12.dp, top = 2.dp, bottom = 2.dp, start = 2.dp),
    ) {
        AuraCover(thumbnailUrl = avatar, size = 22.dp, seed = name, shape = CircleShape, decodeTo = 64)
        Spacer(Modifier.width(8.dp))
        TvFitText(name, TvType.Label, color = if (focused) TvColors.OnFocus else TvColors.OnGround, lines = 2)
    }
}

/** One track of the right list: cover, title, artist, and the check of a saved song. Focused = a light plate and an outline. */
@Composable
internal fun TvTrackRow(
    title: String,
    subtitle: String?,
    thumbnailUrl: String?,
    seed: String,
    saved: Boolean,
    active: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    modifier: Modifier = Modifier,
    /** False: a track of a list that is not in the catalogue keeps its place, dimmed and inert (the Aura row's rule). */
    enabled: Boolean = true,
    /** A video: its 16:9 thumbnail as tall as a song's cover, as the phone's list rows (row 957). */
    video: Boolean = false,
    /** Explicit: the phone's boxed «E» at the start of the title, a size up for the TV (registry 978). */
    explicit: Boolean = false,
) {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val shape = RoundedCornerShape(10.dp)
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
            .fillMaxWidth()
            .then(if (enabled) Modifier else Modifier.alpha(0.6f))
            .clip(shape)
            .background(if (focused) TvColors.OnGround.copy(alpha = 0.12f) else Color.Transparent)
            .then(if (focused) Modifier.border(2.dp, TvColors.FocusOutline, shape) else Modifier)
            .combinedClickable(
                interactionSource = interaction,
                indication = null,
                enabled = enabled,
                role = Role.Button,
                onLongClick = onLongClick,
                onClick = onClick,
            )
            // Spotify's rows (photo 7a284efa): a 62 dp cover, 82 dp from one row to the next.
            .heightIn(min = TvTrackRowHeight)
            .padding(horizontal = 10.dp, vertical = 10.dp),
    ) {
        if (video) {
            AuraCover(thumbnailUrl = thumbnailUrl, size = TvTrackVideoThumbWidth, seed = seed, shape = RoundedCornerShape(4.dp), decodeTo = 160, ratio = 16f / 9f)
        } else {
            AuraCover(thumbnailUrl = thumbnailUrl, size = TvTrackThumbSize, seed = seed, shape = RoundedCornerShape(4.dp), decodeTo = 160)
        }
        Spacer(Modifier.width(18.dp))
        Column(Modifier.weight(1f)) {
            AuraBadgedTitle(
                text = title,
                badge = if (explicit) ({ AuraExplicitBadge(size = 18.dp, ink = TvColors.OnGround, letter = TvColors.OnGroundMuted) }) else null,
                style = TvType.TrackTitle,
                color = if (active) AuraPalette.Teal else TvColors.OnGround,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
            )
            if (!subtitle.isNullOrBlank()) {
                TvFitText(subtitle, TvType.TrackSubtitle, color = TvColors.OnGroundMuted, lines = 2)
            }
        }
        if (saved) {
            Spacer(Modifier.width(12.dp))
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier.size(22.dp).clip(CircleShape).background(AuraPalette.Teal),
            ) {
                Icon(AuraIcons.Check, contentDescription = stringResource(R.string.saved), tint = AuraPalette.OnAccent, modifier = Modifier.size(14.dp))
            }
        }
    }
}

/** The related shelves under a track list (other versions, more from the artist…), cards with the usual open / menu. */
private fun LazyListScope.tvRelatedShelf(
    key: String,
    title: String,
    list: List<YTItem>,
    kinds: TvKinds,
    memory: TvFocusMemory,
    actions: TvItemActions,
    onSeeAll: (() -> Unit)? = null,
    onOpen: (YTItem) -> Unit = actions.openYt,
    onMenu: (YTItem) -> Unit = actions.menuYt,
) {
    if (list.isEmpty()) return
    item(key = key) {
        Column(Modifier.padding(top = TvSpacing.ShelfGap)) {
            TvFitText(title, TvType.Shelf, Modifier.padding(start = 10.dp, bottom = 8.dp))
            TvLazyRow(
                horizontalArrangement = Arrangement.spacedBy(TvSpacing.CardGap),
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                modifier = Modifier.focusRestorer(),
            ) {
                items(list.distinctBy { it.id }, key = { it.id }) { yt ->
                    TvCard(
                        tile = yt.toTvTile(kinds),
                        memory = memory,
                        onClick = { ActionLog.tap(ActionId.TV_COL_RELATED); onOpen(yt) },
                        onLongClick = { ActionLog.tap(ActionId.TV_COL_RELATED_MENU); onMenu(yt) },
                    )
                }
                if (onSeeAll != null) item(key = "see_all") { TvSeeAllCard(onClick = onSeeAll) }
            }
        }
    }
}

@Composable
internal fun TvAlbumScreen(
    navController: NavController,
    viewModel: AlbumViewModel = hiltViewModel(),
) {
    val playerConnection = LocalPlayerConnection.current ?: return
    val context = LocalContext.current
    val database = LocalDatabase.current
    val menuState = LocalMenuState.current
    val openArtist = iad1tya.echo.music.ui.newui.rememberOpenArtist(navController)
    val scope = rememberCoroutineScope()
    val actions = rememberTvItemActions(navController)
    val kinds = rememberTvKinds()
    val memory = rememberTvFocusMemory()

    val isPlaying by playerConnection.isEffectivelyPlaying.collectAsState(initial = false)
    val mediaMetadata by playerConnection.mediaMetadata.collectAsState()
    val playlistId by viewModel.playlistId.collectAsState()
    val albumWithSongs by viewModel.albumWithSongs.collectAsState()
    val otherVersions by viewModel.otherVersions.collectAsState()
    val releasesForYou by viewModel.releasesForYou.collectAsState()
    val moreFromArtist by viewModel.moreFromArtist.collectAsState()
    val moreFromArtistLink by viewModel.moreFromArtistLink.collectAsState()
    val youMightAlsoLike by viewModel.youMightAlsoLike.collectAsState()
    val appearsOn by viewModel.appearsOn.collectAsState()
    val fullAlbumId by viewModel.fullAlbumId.collectAsState()
    val hasFailed by viewModel.hasFailed.collectAsState()
    val notFound by viewModel.notFound.collectAsState()
    val description by viewModel.description.collectAsState()
    val descriptionRuns by viewModel.descriptionRuns.collectAsState()
    val descriptionFromApple by viewModel.descriptionFromApple.collectAsState()
    val descriptionLanguage by viewModel.descriptionLanguage.collectAsState()
    val appleInfo by viewModel.appleInfo.collectAsState()
    var aboutExpanded by rememberSaveable { mutableStateOf(false) }
    val hideExplicit by rememberPreference(HideExplicitKey, false)
    val dataSaver by rememberPreference(DataSaverEnabledKey, false)
    val hideVideoSongsPref by rememberPreference(HideVideoSongsKey, false)
    val hideVideoSongs = dataSaver || hideVideoSongsPref

    // Row 1039 (review 3): an album of clips opens its better edition in its place; the page stays loading meanwhile (review 4: the
    // swap is tried again whenever this page is back on top; while it cannot happen the page shows its album).
    val betterEdition by viewModel.betterEdition.collectAsState()
    val lookingForBetterEdition by viewModel.lookingForBetterEdition.collectAsState()
    val swapping = rememberAlbumSwap(navController, viewModel.albumId, betterEdition)
    val album = albumWithSongs.takeUnless { lookingForBetterEdition || swapping }
    memory.RestoreFocus(ready = album != null || hasFailed || notFound)
    if (album == null || album.songs.isEmpty()) {
        Box(Modifier.fillMaxSize().tvGround(), contentAlignment = Alignment.Center) {
            when {
                notFound -> TvMessage(stringResource(R.string.album_no_longer_available))
                hasFailed -> Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    TvMessage(stringResource(R.string.couldnt_load_album))
                    TvPillButton(
                        text = stringResource(R.string.retry),
                        onClick = { ActionLog.tap(ActionId.TV_COL_RETRY); viewModel.load() },
                        modifier = Modifier.focusRequester(memory.fallback),
                    )
                }
                else -> TvMessage(stringResource(R.string.tv_loading))
            }
        }
        return
    }

    // The Aura album's display list: the classic filters, disc order, one row per song id.
    val notRecommended by iad1tya.echo.music.dislike.NotRecommended.live.collectAsState()
    val songs = remember(album, hideExplicit, hideVideoSongs, notRecommended) {
        notRecommended.withoutUnlessAll(album.songs) { hides(it) }
            .filter { !(hideExplicit && it.song.explicit) && !(hideVideoSongs && it.song.isVideo) }
            .distinctBy { it.id }
    }
    val contextId = ShuffleContexts.album(album.album.id)
    val albumSourceRoute = iad1tya.echo.music.ui.newui.rememberAlbumQueueSourceRoute(album.album.id)
    val isCurrentAlbum = mediaMetadata?.album?.id == album.album.id
    val onShuffle = rememberAuraAlbumShuffle(album, playlistId)
    val saved = album.album.bookmarkedAt != null
    val artist = album.artists.firstOrNull()
    val year = album.album.year?.toString()
    val meta = listOfNotNull(kinds.album, year, pluralStringResource(R.plurals.n_song, songs.size, songs.size)).joinToString(" • ")
    // «Acerca de este álbum», as the Aura album page shows it: only a text written about this album (row 1205: without one, no card).
    val aboutTitle = stringResource(R.string.about_album)
    val fetchedAbout = descriptionRuns?.takeIf { it.isNotEmpty() }?.joinToString("") { it.text } ?: description
    // Owner 2026-12-03: a fetched description not in the app's language is offered translated, as on the phone.
    val aboutTranslation = iad1tya.echo.music.ui.newui.rememberAboutTranslation(fetchedAbout, descriptionLanguage)
    val aboutText = aboutTranslation.text?.takeUnless { it.isBlank() }

    TvCollectionLayout(
        coverUrl = album.album.thumbnailUrl,
        seed = album.album.id,
        title = album.album.title,
        artistName = album.artists.joinToString { it.name },
        artistAvatar = artist?.thumbnailUrl,
        onArtistClick = artist?.let { a -> { ActionLog.tap(ActionId.TV_COL_ARTIST); openArtist(a.id) {} } },
        meta = meta,
        // Owner 2026-12-03: Apple Music's exact date beside its ℗ line («21 oct 2022 · ℗ 2022 Sello»); the meta line keeps the year.
        metaNote = listOfNotNull(
            listOfNotNull(appleReleaseDateText(appleInfo), appleInfo?.copyright).joinToString(" · ").ifEmpty { null },
            appleAudioLabel(appleInfo),
        ).joinToString("\n"),
        backdropUrl = artist?.thumbnailUrl ?: album.album.thumbnailUrl,
        memory = memory,
        actions = {
            val playingThis = isPlaying && isCurrentAlbum
            TvPlayButton(
                playing = playingThis,
                contentDescription = stringResource(if (playingThis) R.string.pause else R.string.play),
                playIcon = AuraIcons.Play,
                pauseIcon = AuraIcons.Pause,
                modifier = Modifier.focusRequester(memory.fallback),
                place = memory.play,
                onClick = {
                    ActionLog.tap(ActionId.TV_COL_PLAY)
                    // The Aura album's Play: pause / resume this album, or start it in disc order.
                    if (playingThis) {
                        playerConnection.player.pause()
                    } else if (isCurrentAlbum) {
                        playerConnection.play()
                    } else {
                        playerConnection.service.getAutomix(playlistId)
                        playerConnection.playQueue(LocalAlbumRadio(album, contextId = contextId, sourceRoute = albumSourceRoute))
                    }
                },
            )
            TvCircleButton(
                icon = AuraIcons.Queue,
                contentDescription = stringResource(R.string.add_to_queue),
                onClick = { ActionLog.tap(ActionId.TV_COL_QUEUE); playerConnection.addToQueue(songs.map { it.toMediaItem() }) },
            )
            TvCircleButton(
                icon = AuraIcons.Shuffle,
                contentDescription = stringResource(R.string.shuffle),
                onClick = { ActionLog.tap(ActionId.TV_COL_SHUFFLE); onShuffle() },
            )
            TvCircleButton(
                icon = if (saved) AuraIcons.Check else AuraIcons.Plus,
                contentDescription = stringResource(if (saved) R.string.saved else R.string.save),
                active = saved,
                onClick = { ActionLog.tap(ActionId.TV_COL_SAVE); auraToggleAlbumSaved(album, database, scope, context) },
            )
            TvCircleButton(
                icon = AuraIcons.More,
                contentDescription = stringResource(R.string.more_options),
                onClick = {
                    ActionLog.tap(ActionId.TV_COL_MENU)
                    menuState.show {
                        AlbumMenu(originalAlbum = Album(album.album, album.artists), navController = navController, onDismiss = menuState::dismiss, sourceRoute = albumSourceRoute)
                    }
                },
            )
            fullAlbumId?.let { full ->
                TvPillButton(
                    text = stringResource(R.string.own_view_full_album),
                    onClick = { ActionLog.tap(ActionId.TV_COL_FULL_ALBUM); navController.navigateOnce("album/$full") },
                )
            }
        },
        content = {
            itemsIndexed(songs, key = { _, s -> s.id }) { _, song ->
                TvTrackRow(
                    title = song.song.title,
                    subtitle = song.artists.joinToString { it.name },
                    thumbnailUrl = song.song.thumbnailUrl ?: album.album.thumbnailUrl,
                    seed = song.id,
                    saved = song.song.liked,
                    active = song.id == mediaMetadata?.id,
                    explicit = song.song.explicit,
                    modifier = Modifier.tvRemembered(memory, song.id),
                    onClick = {
                        ActionLog.tap(ActionId.TV_COL_SONG)
                        memory.key = song.id
                        if (song.id == mediaMetadata?.id) {
                            playerConnection.togglePlayPause()
                        } else {
                            playerConnection.service.getAutomix(playlistId)
                            playerConnection.playQueue(
                                LocalAlbumRadio(
                                    album,
                                    startIndex = album.songs.indexOfFirst { it.id == song.id }.coerceAtLeast(0),
                                    contextId = contextId,
                                    sourceRoute = albumSourceRoute,
                                ),
                            )
                        }
                    },
                    onLongClick = {
                        ActionLog.tap(ActionId.TV_COL_SONG_MENU)
                        memory.key = song.id
                        menuState.show { SongMenu(originalSong = song, navController = navController, onDismiss = menuState::dismiss) }
                    },
                )
            }
            tvRelatedShelf("other_versions", context.getString(R.string.other_versions), otherVersions, kinds, memory, actions,
                onOpen = { yt -> if (yt is com.music.innertube.models.AlbumItem) navController.navigateOnce("album/${yt.id}?asIs=true") else actions.openYt(yt) },
                onMenu = { yt ->
                    if (yt is com.music.innertube.models.AlbumItem) {
                        menuState.show {
                            iad1tya.echo.music.ui.menu.YouTubeAlbumMenu(albumItem = yt, navController = navController, onDismiss = menuState::dismiss, asIs = true)
                        }
                    } else {
                        actions.menuYt(yt)
                    }
                })
            // What «Más de <artista>» shows at the end is not drawn twice (YouTube's «More from …» can land in releasesForYou too).
            val fromArtistIds = moreFromArtist.mapTo(HashSet()) { it.id }
            tvRelatedShelf("releases", context.getString(R.string.more_to_listen), releasesForYou.filter { it.id !in fromArtistIds }, kinds, memory, actions)
            tvRelatedShelf("might_like", context.getString(R.string.album_you_might_also_like), notRecommended.without(youMightAlsoLike) { hides(it) }, kinds, memory, actions)
            tvRelatedShelf("appears_on", context.getString(R.string.appears_on), notRecommended.without(appearsOn) { hides(it) }, kinds, memory, actions)
            // Owner 2026-12-03: «Más de <artista>» is the last shelf, like Spotify on the TV; its last card opens the discography.
            val fromArtistName = moreFromArtistLink?.artistName?.takeIf { it.isNotBlank() }
            tvRelatedShelf(
                "more_from_artist",
                if (fromArtistName != null) context.getString(R.string.more_from_artist_named, fromArtistName) else context.getString(R.string.more_from_artist),
                moreFromArtist,
                kinds,
                memory,
                actions,
                onSeeAll = moreFromArtistLink?.let { link ->
                    { ActionLog.tap(ActionId.TV_COL_MORE_FROM_ARTIST_ALL); openArtistDiscography(navController, link) }
                },
            )
            if (aboutText != null) item(key = "about") {
                TvAboutCard(
                    title = aboutTitle,
                    text = aboutText,
                    footnote = if (descriptionFromApple) stringResource(R.string.album_description_source_apple) else null,
                    expanded = aboutExpanded,
                    onClick = { ActionLog.tap(ActionId.TV_COL_ABOUT); aboutExpanded = !aboutExpanded },
                    modifier = Modifier.padding(top = TvSpacing.ShelfGap),
                )
            }
            if (aboutTranslation.translated != null) {
                item(key = "about_translation") {
                    iad1tya.echo.music.ui.newui.TvAboutTranslationLine(aboutTranslation)
                }
            }
        },
    )
}

@Composable
internal fun TvOnlinePlaylistScreen(
    navController: NavController,
    viewModel: OnlinePlaylistViewModel = hiltViewModel(),
) {
    val playerConnection = LocalPlayerConnection.current ?: return
    val context = LocalContext.current
    val database = LocalDatabase.current
    val menuState = LocalMenuState.current
    val scope = rememberCoroutineScope()
    val actions = rememberTvItemActions(navController)
    val kinds = rememberTvKinds()
    val memory = rememberTvFocusMemory()

    val isPlaying by playerConnection.isEffectivelyPlaying.collectAsState(initial = false)
    val mediaMetadata by playerConnection.mediaMetadata.collectAsState()
    val playlist by viewModel.playlist.collectAsState()
    val allSongs by viewModel.playlistSongs.collectAsState()
    val dbPlaylist by viewModel.dbPlaylist.collectAsState()
    // Row 1205 (review 1): of YouTube Music's related items, only what is tied to the list's artists (as on the phone).
    val allRelatedItems by viewModel.relatedItems.collectAsState()
    val relatedItems = rememberRelatedForPage(allRelatedItems, rememberFooterPage(allSongs) { it.asFooterSong() })
    val error by viewModel.error.collectAsState()
    val hideExplicit by rememberPreference(HideExplicitKey, false)
    val shuffleContextId = playlist?.let { ShuffleContexts.onlinePlaylist(it.id) }
    val shufflePlayedSet = rememberPlayedShuffleSet(shuffleContextId)
    val heardIds = rememberHeardSongIds(allSongs.map { it.id })

    val current = playlist
    memory.RestoreFocus(ready = current != null || error != null)
    if (current == null) {
        Box(Modifier.fillMaxSize().tvGround(), contentAlignment = Alignment.Center) {
            if (error != null) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    TvMessage(error.orEmpty())
                    TvPillButton(
                        text = stringResource(R.string.retry),
                        onClick = { ActionLog.tap(ActionId.TV_COL_RETRY); viewModel.retry() },
                        modifier = Modifier.focusRequester(memory.fallback),
                    )
                }
            } else {
                TvMessage(stringResource(R.string.tv_loading))
            }
        }
        return
    }

    val onShuffle = rememberAuraOnlinePlaylistShuffle(
        playlist = current,
        songs = allSongs,
        continuation = viewModel.continuation,
        shuffleContextId = shuffleContextId,
        shufflePlayedSet = shufflePlayedSet,
        heardIds = heardIds,
    )
    val saved = dbPlaylist?.playlist?.bookmarkedAt != null
    val playingThis = isPlaying && mediaMetadata?.album?.id == current.id
    val meta = listOfNotNull(kinds.playlist, pluralStringResource(R.plurals.n_song, allSongs.size, allSongs.size)).joinToString(" • ")
    // Row 972: rows keyed by the song, not its place, so a later page's videos above it never move the focus to another song.
    val rowKeys = remember(allSongs) { iad1tya.echo.music.utils.VideosFirst.rowKeys(allSongs) { it.id } }
    val playFrom: (Int) -> Unit = { index ->
        playerConnection.playQueue(
            YouTubePlaylistQueue(
                playlistId = current.id,
                playlistTitle = current.title,
                initialSongs = allSongs,
                initialContinuation = viewModel.continuation,
                startIndex = index,
                contextId = shuffleContextId,
            ),
        )
    }

    TvCollectionLayout(
        coverUrl = current.thumbnail,
        seed = current.id,
        generated = auraGeneratedCoverFor(current),
        listArt = true,
        title = current.title,
        artistName = current.author?.name,
        artistAvatar = null,
        onArtistClick = current.author?.id?.let { id -> { ActionLog.tap(ActionId.TV_COL_ARTIST); navController.navigateOnce("artist/$id") } },
        meta = meta,
        backdropUrl = current.thumbnail,
        memory = memory,
        onNearEnd = { viewModel.loadMoreSongs() },
        actions = {
            TvPlayButton(
                playing = playingThis,
                contentDescription = stringResource(if (playingThis) R.string.pause else R.string.play),
                playIcon = AuraIcons.Play,
                pauseIcon = AuraIcons.Pause,
                modifier = Modifier.focusRequester(memory.fallback),
                place = memory.play,
                onClick = {
                    ActionLog.tap(ActionId.TV_COL_PLAY)
                    if (playingThis) playerConnection.togglePlayPause() else if (allSongs.isNotEmpty()) playFrom(0)
                },
            )
            TvCircleButton(
                icon = AuraIcons.Queue,
                contentDescription = stringResource(R.string.add_to_queue),
                enabled = allSongs.isNotEmpty(),
                onClick = {
                    ActionLog.tap(ActionId.TV_COL_QUEUE)
                    playerConnection.addToQueue(allSongs.map { it.toMediaMetadata().toMediaItem() })
                },
            )
            TvCircleButton(
                icon = AuraIcons.Shuffle,
                contentDescription = stringResource(R.string.shuffle),
                enabled = allSongs.isNotEmpty(),
                onClick = { ActionLog.tap(ActionId.TV_COL_SHUFFLE); onShuffle() },
            )
            TvCircleButton(
                icon = if (saved) AuraIcons.Check else AuraIcons.Plus,
                contentDescription = stringResource(if (saved) R.string.saved else R.string.save),
                active = saved,
                // Saving a list whose songs have not loaded would store an empty one (the Aura header's rule).
                enabled = allSongs.isNotEmpty() || dbPlaylist != null,
                onClick = {
                    ActionLog.tap(ActionId.TV_COL_SAVE)
                    auraToggleOnlinePlaylistSaved(context, database, scope, current, allSongs, dbPlaylist)
                },
            )
            TvCircleButton(
                icon = AuraIcons.More,
                contentDescription = stringResource(R.string.more_options),
                onClick = {
                    ActionLog.tap(ActionId.TV_COL_MENU)
                    menuState.show {
                        YouTubePlaylistMenu(playlist = current, songs = allSongs, coroutineScope = scope, onDismiss = menuState::dismiss)
                    }
                },
            )
        },
        content = {
            itemsIndexed(allSongs, key = { index, _ -> rowKeys[index] }) { index, song ->
                // Hide explicit: the Aura list shows the row but will not play it; on the TV it is simply not offered.
                if (hideExplicit && song.explicit) return@itemsIndexed
                val rowKey = rowKeys[index]
                TvTrackRow(
                    title = song.title,
                    subtitle = song.artists.joinToString { it.name },
                    thumbnailUrl = song.thumbnail,
                    seed = song.id,
                    saved = false,
                    active = song.id == mediaMetadata?.id,
                    video = song.isVideoSong,
                    explicit = song.explicit,
                    modifier = Modifier.tvRemembered(memory, rowKey),
                    onClick = {
                        ActionLog.tap(ActionId.TV_COL_SONG)
                        memory.key = rowKey
                        if (tvPicksVideo(song.isVideoSong, song.id)) {
                            tvPlayVideo(scope, playerConnection, song.id) { playFrom(index) }
                        } else if (song.id == mediaMetadata?.id) {
                            playerConnection.togglePlayPause()
                        } else {
                            playFrom(index)
                        }
                    },
                    onLongClick = {
                        ActionLog.tap(ActionId.TV_COL_SONG_MENU)
                        memory.key = rowKey
                        menuState.show { YouTubeSongMenu(song = song, navController = navController, onDismiss = menuState::dismiss) }
                    },
                )
            }
            tvRelatedShelf("related", context.getString(R.string.tv_related), relatedItems, kinds, memory, actions)
        },
    )
}

/** The route of a list's full Aura page (reorder, search, sort, the cover, «Mejorar», download…): the TV page's «Gestionar». */
internal const val TV_PLAYLIST_MANAGE_ROUTE = "tv_playlist_manage"

@Composable
internal fun TvLocalPlaylistScreen(
    navController: NavController,
    viewModel: LocalPlaylistViewModel = hiltViewModel(),
) {
    val playerConnection = LocalPlayerConnection.current ?: return
    val context = LocalContext.current
    val database = LocalDatabase.current
    val menuState = LocalMenuState.current
    val scope = rememberCoroutineScope()
    val actions = rememberTvItemActions(navController)
    val kinds = rememberTvKinds()
    val memory = rememberTvFocusMemory()

    val isPlaying by playerConnection.isEffectivelyPlaying.collectAsState(initial = false)
    val mediaMetadata by playerConnection.mediaMetadata.collectAsState()
    val playlist by viewModel.playlist.collectAsState()
    val songs by viewModel.playlistSongs.collectAsState()
    // Owner 2026-12-26: what is marked «No recomendar» is not shown, counted or played from here.
    val notRecommended by iad1tya.echo.music.dislike.NotRecommended.live.collectAsState()
    val shownSongs = remember(songs, notRecommended) { notRecommended.without(songs) { hides(it.song) } }
    // Row 1205 (review 1): of YouTube Music's related items of a followed list, only what is tied to the list's artists.
    val allRelatedItems by viewModel.relatedItems.collectAsState()
    val relatedItems = rememberRelatedForPage(allRelatedItems, rememberFooterPage(songs) { it.song.asFooterSong() })

    val current = playlist
    memory.RestoreFocus(ready = current != null)
    // A list deleted from its menu (here, or on the Aura page behind «Gestionar») has no page left: back, never «Cargando…» for good.
    LaunchedEffect(current == null) {
        if (current != null) return@LaunchedEffect
        val stored = withContext(Dispatchers.IO) { database.playlist(viewModel.playlistId).first() }
        if (stored == null) navController.navigateUp()
    }
    val saved = current?.playlist?.bookmarkedAt != null
    var seenSaved by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(current != null, saved) {
        if (saved) {
            seenSaved = true
        } else if (current != null && seenSaved) {
            menuState.dismiss()
            navController.navigateUp()
        }
    }
    if (current == null) {
        Box(Modifier.fillMaxSize().tvGround(), contentAlignment = Alignment.Center) {
            TvMessage(stringResource(R.string.tv_loading))
        }
        return
    }

    val downloadUtil = iad1tya.echo.music.LocalDownloadUtil.current
    LaunchedEffect(songs, current.playlist.autoDownload) {
        if (current.playlist.autoDownload) {
            iad1tya.echo.music.playback.PlaylistAutoDownload.reconcile(
                context = context,
                database = database,
                stateById = downloadUtil.downloads.value.mapValues { it.value.state },
            )
        }
    }
    // The Aura list page's own context, queue and lap question: one shuffle memory and one queue in both interfaces.
    val contextId = ShuffleContexts.forPlaylist(current.playlist.isEditable, current.playlist.id, current.playlist.browseId)
    val shufflePlayedSet = rememberPlayedShuffleSet(contextId)
    val onShuffle = rememberShuffleMemoryPrompt(
        contextId = contextId,
        playedCount = shownSongs.count { it.song.id in shufflePlayedSet },
        totalCount = shownSongs.size,
    ) { resetMemory ->
        auraStartLocalPlaylistShuffle(playerConnection, current, shownSongs, contextId, shufflePlayedSet, resetMemory)
    }
    // Row 427: «Relacionado» only under a list the user follows, never offline (the Aura page's rule).
    val followedBrowseId = if (current.playlist.isEditable) null else current.playlist.browseId
    val offline = rememberOfflineState().offline
    LaunchedEffect(followedBrowseId, offline) {
        if (followedBrowseId != null && !offline) viewModel.loadRelated(followedBrowseId)
    }
    val cover = tvPlaylistCover(current.playlist.thumbnailUrl, current.songCovers)
    val songCount = tvPlaylistSongCount(current.songCount, current.playlist.remoteSongCount)
    val meta = listOfNotNull(kinds.playlist, pluralStringResource(R.plurals.n_song, songCount, songCount)).joinToString(" • ")
    val hiddenSongIds by iad1tya.echo.music.utils.UnavailableSongs.ids.collectAsState()
    val rows = iad1tya.echo.music.utils.UnavailableSongs.hideUnavailableBy(shownSongs, hiddenSongIds) { it.song }
    // The live queue is this list's (its context id), read again on every track or play-state change.
    val queueIsThis = mediaMetadata != null && playerConnection.shuffleContextId == contextId
    val playingThis = isPlaying && queueIsThis
    val playFrom: (Int) -> Unit = { index ->
        playerConnection.playQueue(
            ListQueue(
                title = current.playlist.name,
                items = songs.map { it.song.toMediaItem() },
                startIndex = index,
                contextId = contextId,
            ),
        )
    }

    TvCollectionLayout(
        coverUrl = cover,
        seed = current.id,
        generated = auraGeneratedCoverFor(current.playlist),
        listArt = current.playlist.thumbnailUrl != null,
        title = current.playlist.name,
        artistName = null,
        artistAvatar = null,
        onArtistClick = null,
        meta = meta,
        backdropUrl = cover,
        memory = memory,
        actions = {
            TvPlayButton(
                playing = playingThis,
                contentDescription = stringResource(if (playingThis) R.string.pause else R.string.play),
                playIcon = AuraIcons.Play,
                pauseIcon = AuraIcons.Pause,
                modifier = Modifier.focusRequester(memory.fallback),
                place = memory.play,
                onClick = {
                    ActionLog.tap(ActionId.TV_COL_PLAY)
                    when {
                        playingThis -> playerConnection.togglePlayPause()
                        queueIsThis && playerConnection.player.playbackState != Player.STATE_ENDED -> playerConnection.play()
                        shownSongs.isNotEmpty() -> playFrom(songs.indexOf(shownSongs.first()))
                    }
                },
            )
            TvCircleButton(
                icon = AuraIcons.Shuffle,
                contentDescription = stringResource(R.string.shuffle),
                enabled = shownSongs.isNotEmpty(),
                onClick = { ActionLog.tap(ActionId.TV_COL_SHUFFLE); onShuffle() },
            )
            TvCircleButton(
                icon = AuraIcons.More,
                contentDescription = stringResource(R.string.more_options),
                onClick = {
                    ActionLog.tap(ActionId.TV_COL_MENU)
                    menuState.show { PlaylistMenu(playlist = current, coroutineScope = scope, onDismiss = menuState::dismiss) }
                },
            )
            TvPillButton(
                text = stringResource(R.string.tv_library_manage),
                onClick = { ActionLog.tap(ActionId.TV_COL_MANAGE); navController.navigateOnce("$TV_PLAYLIST_MANAGE_ROUTE/${current.id}") },
            )
        },
        content = {
            itemsIndexed(rows, key = { _, song -> song.map.id.toString() }) { _, song ->
                val rowKey = song.map.id.toString()
                TvTrackRow(
                    title = song.song.song.title,
                    subtitle = song.song.artists.joinToString { it.name },
                    thumbnailUrl = song.song.song.thumbnailUrl,
                    seed = song.song.id,
                    saved = song.song.song.liked,
                    active = song.song.id == mediaMetadata?.id,
                    video = song.song.song.isVideo,
                    explicit = song.song.song.explicit,
                    modifier = Modifier.tvRemembered(memory, rowKey),
                    onClick = {
                        ActionLog.tap(ActionId.TV_COL_SONG)
                        memory.key = rowKey
                        val playRow = { playFrom(songs.indexOfFirst { it.map.id == song.map.id }) }
                        if (tvPicksVideo(song.song.song.isVideo, song.song.id)) {
                            tvPlayVideo(scope, playerConnection, song.song.id, playRow)
                        } else if (song.song.id == mediaMetadata?.id) {
                            playerConnection.togglePlayPause()
                        } else {
                            playRow()
                        }
                    },
                    onLongClick = {
                        ActionLog.tap(ActionId.TV_COL_SONG_MENU)
                        memory.key = rowKey
                        menuState.show {
                            SongMenu(
                                originalSong = song.song,
                                playlistSong = song,
                                playlistBrowseId = current.playlist.browseId,
                                navController = navController,
                                onDismiss = menuState::dismiss,
                            )
                        }
                    },
                )
            }
            tvRelatedShelf("related", context.getString(R.string.tv_related), relatedItems, kinds, memory, actions)
        },
    )
}

/** The routes of the automatic lists' full Aura pages (sort, search, selection, the list's menu, «Mi top»'s period): their «Gestionar». */
internal const val TV_AUTO_PLAYLIST_MANAGE_ROUTE = "tv_auto_playlist_manage"
internal const val TV_CACHE_PLAYLIST_MANAGE_ROUTE = "tv_cache_playlist_manage"
internal const val TV_TOP_PLAYLIST_MANAGE_ROUTE = "tv_top_playlist_manage"

/**
 * The TV page of an automatic list (Me gusta, Exportado, Vídeos exportados, Mi top, Descargado, En caché): the list page's
 * layout with the Aura page's own queue, shuffle memory and song menu. [songs] null = still loading.
 */
@Composable
private fun TvSongListPage(
    navController: NavController,
    title: String,
    songs: List<Song>?,
    contextId: String,
    manageRoute: String,
    emptyText: String,
    onSongMenu: (Song) -> Unit,
    videos: Boolean = false,
) {
    val playerConnection = LocalPlayerConnection.current ?: return
    val scope = rememberCoroutineScope()
    val kinds = rememberTvKinds()
    val memory = rememberTvFocusMemory()

    val isPlaying by playerConnection.isEffectivelyPlaying.collectAsState(initial = false)
    val mediaMetadata by playerConnection.mediaMetadata.collectAsState()

    memory.RestoreFocus(ready = songs != null)
    val list = songs.orEmpty()
    val shufflePlayedSet = rememberPlayedShuffleSet(contextId)
    val onShuffle = rememberShuffleMemoryPrompt(
        contextId = contextId,
        playedCount = list.count { it.id in shufflePlayedSet },
        totalCount = list.size,
    ) { resetMemory ->
        auraStartSongCollectionShuffle(playerConnection, title, list, contextId, shufflePlayedSet, resetMemory)
    }
    val cover = list.firstOrNull()?.song?.thumbnailUrl
    val meta = listOfNotNull(
        kinds.playlist,
        pluralStringResource(if (videos) R.plurals.n_video else R.plurals.n_song, list.size, list.size),
    ).joinToString(" • ")
    val queueIsThis = mediaMetadata != null && playerConnection.shuffleContextId == contextId
    val playingThis = isPlaying && queueIsThis
    val playFrom: (Int) -> Unit = { index ->
        playerConnection.playQueue(
            ListQueue(
                title = title,
                items = list.map { it.toMediaItem() },
                startIndex = index,
                contextId = contextId,
            ),
        )
    }

    TvCollectionLayout(
        coverUrl = cover,
        seed = contextId,
        title = title,
        artistName = null,
        artistAvatar = null,
        onArtistClick = null,
        meta = meta,
        backdropUrl = cover,
        memory = memory,
        actions = {
            TvPlayButton(
                playing = playingThis,
                contentDescription = stringResource(if (playingThis) R.string.pause else R.string.play),
                playIcon = AuraIcons.Play,
                pauseIcon = AuraIcons.Pause,
                modifier = Modifier.focusRequester(memory.fallback),
                place = memory.play,
                onClick = {
                    ActionLog.tap(ActionId.TV_COL_PLAY)
                    when {
                        playingThis -> playerConnection.togglePlayPause()
                        queueIsThis && playerConnection.player.playbackState != Player.STATE_ENDED -> playerConnection.play()
                        list.isNotEmpty() -> playFrom(0)
                    }
                },
            )
            TvCircleButton(
                icon = AuraIcons.Shuffle,
                contentDescription = stringResource(R.string.shuffle),
                enabled = list.isNotEmpty(),
                onClick = { ActionLog.tap(ActionId.TV_COL_SHUFFLE); onShuffle() },
            )
            TvPillButton(
                text = stringResource(R.string.tv_library_manage),
                onClick = { ActionLog.tap(ActionId.TV_COL_MANAGE); navController.navigateOnce(manageRoute) },
            )
        },
        content = {
            if (songs?.isEmpty() == true) {
                item(key = "tv_song_list_empty") { TvMessage(emptyText, Modifier.animateItem()) }
            }
            items(list, key = { it.id }) { song ->
                TvTrackRow(
                    title = song.song.title,
                    subtitle = song.artists.joinToString { it.name },
                    thumbnailUrl = song.song.thumbnailUrl,
                    seed = song.id,
                    saved = song.song.liked,
                    active = song.id == mediaMetadata?.id,
                    // An exported video is an MP4, whatever the song it came from (the phone's rule, row 957).
                    video = videos || song.song.isVideo,
                    explicit = song.song.explicit,
                    modifier = Modifier.tvRemembered(memory, song.id),
                    onClick = {
                        ActionLog.tap(ActionId.TV_COL_SONG)
                        memory.key = song.id
                        if (!videos && tvPicksVideo(song.song.isVideo, song.id)) {
                            tvPlayVideo(scope, playerConnection, song.id) { playFrom(list.indexOfFirst { it.id == song.id }) }
                        } else {
                            if (song.id == mediaMetadata?.id) {
                                if (videos && playerConnection.videoMode.value) TvPlayerOpen.request() else playerConnection.togglePlayPause()
                            } else {
                                playFrom(list.indexOfFirst { it.id == song.id })
                            }
                            // The Aura page's rule for exported videos: a row always opens in video mode.
                            if (videos) playerConnection.enterVideoModeIfNeeded(forceFromUserTap = true)
                        }
                    },
                    onLongClick = {
                        ActionLog.tap(ActionId.TV_COL_SONG_MENU)
                        memory.key = song.id
                        onSongMenu(song)
                    },
                )
            }
        },
    )
}

/** «Me gusta», «Exportado», «Vídeos exportados» and «Descargado» on the TV (route `auto_playlist/{playlist}`). */
@Composable
internal fun TvAutoPlaylistScreen(
    navController: NavController,
    viewModel: AutoPlaylistViewModel = hiltViewModel(),
) {
    val menuState = LocalMenuState.current
    val playlistId = viewModel.playlist
    val songs by viewModel.likedSongs.collectAsState(null)
    // The Aura page's own sync of «Me gusta» on opening, behind the same setting.
    val (ytmSync) = rememberPreference(YtmSyncKey, true)
    LaunchedEffect(Unit) {
        if (ytmSync && playlistId == "liked") viewModel.syncLikedSongs()
    }
    val videos = playlistId == "exported_videos"
    TvSongListPage(
        navController = navController,
        title = auraAutoPlaylistTitle(playlistId),
        songs = songs,
        contextId = "AP:$playlistId",
        manageRoute = "$TV_AUTO_PLAYLIST_MANAGE_ROUTE/$playlistId",
        emptyText = stringResource(if (videos) R.string.exported_videos_empty else R.string.playlist_is_empty),
        onSongMenu = { song ->
            menuState.show {
                SongMenu(
                    originalSong = song,
                    navController = navController,
                    onDismiss = menuState::dismiss,
                    exportedVideoActionsOnly = videos,
                )
            }
        },
        videos = videos,
    )
}

/** «En caché» on the TV (route `cache_playlist/{playlist}`), in the order of the Aura page's sort setting. */
@Composable
internal fun TvCachePlaylistScreen(
    navController: NavController,
    viewModel: CachePlaylistViewModel = hiltViewModel(),
) {
    val menuState = LocalMenuState.current
    val cachedSongs by viewModel.cachedSongs.collectAsState()
    val (sortType) = rememberEnumPreference(SongSortTypeKey, SongSortType.CREATE_DATE)
    val (sortDescending) = rememberPreference(SongSortDescendingKey, true)
    val songs = remember(cachedSongs, sortType, sortDescending) { auraSortedCachedSongs(cachedSongs, sortType, sortDescending) }
    TvSongListPage(
        navController = navController,
        title = stringResource(R.string.cached_playlist),
        songs = songs,
        contextId = "AP:cached",
        manageRoute = "$TV_CACHE_PLAYLIST_MANAGE_ROUTE/cached",
        emptyText = stringResource(R.string.playlist_is_empty),
        onSongMenu = { song ->
            menuState.show {
                SongMenu(
                    originalSong = song,
                    navController = navController,
                    onDismiss = menuState::dismiss,
                    isFromCache = true,
                )
            }
        },
    )
}

/** «Mi top» on the TV (route `top_playlist/{top}`); the period is chosen on the Aura page behind «Gestionar». */
@Composable
internal fun TvTopPlaylistScreen(
    navController: NavController,
    viewModel: TopPlaylistViewModel = hiltViewModel(),
) {
    val menuState = LocalMenuState.current
    val songs by viewModel.topSongs.collectAsState(initial = null)
    val period by viewModel.topPeriod.collectAsState()
    TvSongListPage(
        navController = navController,
        title = stringResource(R.string.my_top) + " ${viewModel.top}",
        songs = songs,
        contextId = "AP:top:" + period.name,
        manageRoute = "$TV_TOP_PLAYLIST_MANAGE_ROUTE/${viewModel.top}",
        emptyText = stringResource(R.string.playlist_is_empty),
        onSongMenu = { song ->
            menuState.show {
                SongMenu(
                    originalSong = song,
                    navController = navController,
                    onDismiss = menuState::dismiss,
                )
            }
        },
    )
}
