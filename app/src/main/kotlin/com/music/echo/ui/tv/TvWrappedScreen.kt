package iad1tya.echo.music.ui.tv

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.navigation.NavController
import iad1tya.echo.music.LocalPlayerConnection
import iad1tya.echo.music.R
import iad1tya.echo.music.db.entities.Song
import iad1tya.echo.music.stats.GenreArt
import iad1tya.echo.music.stats.ListeningStats
import iad1tya.echo.music.stats.StatsFormat
import iad1tya.echo.music.stats.WrappedBuilder
import iad1tya.echo.music.stats.WrappedHub
import iad1tya.echo.music.ui.newui.AURA_QUICK_TILE_GLYPH
import iad1tya.echo.music.ui.newui.AURA_WRAPPED_OPEN_STORIES
import iad1tya.echo.music.ui.newui.AuraCover
import iad1tya.echo.music.ui.newui.AuraGenreArt
import iad1tya.echo.music.ui.newui.AuraIcons
import iad1tya.echo.music.ui.newui.AuraPalette
import iad1tya.echo.music.ui.newui.AuraWrappedFaces
import iad1tya.echo.music.ui.newui.AuraWrappedListPicture
import iad1tya.echo.music.ui.newui.auraWrappedListPicture
import iad1tya.echo.music.ui.newui.auraWrappedListFrame
import iad1tya.echo.music.ui.newui.AuraWrappedListCover
import iad1tya.echo.music.ui.newui.AuraWrappedStories
import iad1tya.echo.music.ui.newui.auraWrappedPeriodLabel
import iad1tya.echo.music.ui.newui.auraWrappedPeriodTitle
import iad1tya.echo.music.ui.newui.auraWrappedPreviewQueues
import iad1tya.echo.music.ui.newui.navigateOnce
import iad1tya.echo.music.ui.newui.rememberAuraWrappedPlay
import iad1tya.echo.music.ui.newui.rememberAuraWrappedSongMenu
import iad1tya.echo.music.utils.ActionId
import iad1tya.echo.music.utils.ActionLog
import iad1tya.echo.music.viewmodels.WrappedViewModel

/**
 * «Tu año en Aura» / «Tu mes» on the TV (owner 2026-12-06: «la parte de Tu año en Aura se ve horrible en modo TV, no va de
 * acuerdo a la interfaz de TV»; registry row 963). The route drew the phone page under the TV bar. Here it is a TV page laid
 * out like the artist's: the #1 artist's photo faded in the upper left behind the faces, «Tu año en Aura AAAA», its line and
 * «¡Vamos allá!» (the first focus); on the right the shortcuts and the shelves (top songs, artists, albums, genres) as TV tiles
 * and cards. The data, the stories, the playable list's queue and the song menu are the phone page's own ([WrappedViewModel],
 * [AuraWrappedStories], [rememberAuraWrappedPlay], [rememberAuraWrappedSongMenu]); the stories fit the room under the bar.
 * Battery: static artwork, nothing per frame.
 */
@Composable
internal fun TvWrappedScreen(
    navController: NavController,
    viewModel: WrappedViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsState()
    val songs by viewModel.songs.collectAsState()
    val photos by viewModel.artistPhotos.collectAsState()
    val savedPlaylistId by viewModel.savedPlaylistId.collectAsState()
    val savedGenrePlaylists by viewModel.savedGenrePlaylists.collectAsState()
    // -1 = the page; otherwise the story the stories opened at. Inicio's «¡Vamos allá!» asks for the stories at once.
    var storyStart by rememberSaveable {
        val stories = navController.previousBackStackEntry?.savedStateHandle?.remove<Boolean>(AURA_WRAPPED_OPEN_STORIES) == true
        mutableIntStateOf(if (stories) 0 else -1)
    }
    var showList by rememberSaveable { mutableStateOf(false) }
    // The genre whose list is open (the phone page's own lists, one per top genre); null = none.
    var openGenre by rememberSaveable { mutableStateOf<String?>(null) }
    val memory = rememberTvFocusMemory()
    // The page leaves composition under the stories and the list: its scroll and its shelves' come back as they were, so the
    // card the remote left is there to take the focus again.
    val hubState = rememberSaveableStateHolder()

    Box(
        modifier = Modifier
            .fillMaxSize()
            .tvGround(),
    ) {
        when (val s = state) {
            WrappedViewModel.State.Loading -> TvMessage(stringResource(R.string.tv_loading), Modifier.align(Alignment.Center))

            WrappedViewModel.State.Invalid -> TvWrappedTooLittle(plays = 0, minutes = 0L)

            is WrappedViewModel.State.Done -> when (val story = s.story) {
                is WrappedBuilder.Story.TooLittle -> TvWrappedTooLittle(plays = story.plays, minutes = story.minutes)
                is WrappedBuilder.Story.Ready -> {
                    val summary = s.summary
                    // An artist with no photo shows the cover of their most listened song instead of an empty circle.
                    val artistArt = remember(photos, summary) { summary?.let { WrappedHub.artistArtwork(photos, it) } ?: photos }
                    val genreLists = remember(summary) { summary?.let { WrappedHub.genreLists(it) }.orEmpty() }
                    val genreList = genreLists.firstOrNull { it.genre.key == openGenre }
                    if (summary == null) {
                        TvWrappedTooLittle(plays = 0, minutes = 0L)
                    } else if (showList) {
                        BackHandler {
                            ActionLog.tap(ActionId.WRAPPED_LIST_CLOSE)
                            showList = false
                        }
                        TvWrappedTopSongs(
                            navController = navController,
                            title = stringResource(R.string.wrapped_hub_top_songs_list, auraWrappedPeriodLabel(s.period)),
                            entries = summary.topSongs,
                            songs = songs,
                            saved = savedPlaylistId != null,
                            onSave = viewModel::saveTopSongs,
                            onOpenSaved = { savedPlaylistId?.let { navController.navigateOnce("local_playlist/$it") } },
                        )
                    } else if (genreList != null) {
                        BackHandler {
                            ActionLog.tap(ActionId.WRAPPED_LIST_CLOSE)
                            openGenre = null
                        }
                        val key = genreList.genre.key
                        TvWrappedTopSongs(
                            navController = navController,
                            title = stringResource(R.string.wrapped_genre_list, genreList.genre.name, auraWrappedPeriodLabel(s.period)),
                            entries = genreList.songs,
                            songs = songs,
                            saved = key in savedGenrePlaylists,
                            onSave = { name -> viewModel.saveGenreSongs(key, name) },
                            onOpenSaved = { savedGenrePlaylists[key]?.let { navController.navigateOnce("local_playlist/$it") } },
                            cover = auraWrappedListPicture(genreList.songs, summary.genreCovers[genreList.genre.key]),
                        )
                    } else if (storyStart < 0) {
                        // Not composed under the stories: nothing behind them can take the remote's focus.
                        hubState.SaveableStateProvider("tv_wrapped_hub") {
                            TvWrappedHub(
                                navController = navController,
                                memory = memory,
                                period = s.period,
                                cards = story.cards,
                                summary = summary,
                                photos = artistArt,
                                songs = songs,
                                onStories = { storyStart = it },
                                onOpenList = {
                                    ActionLog.tap(ActionId.WRAPPED_LIST_OPEN)
                                    showList = true
                                },
                                genreLists = genreLists,
                                onOpenGenreList = {
                                    ActionLog.tap(ActionId.WRAPPED_LIST_OPEN)
                                    openGenre = it
                                },
                            )
                        }
                    } else {
                        val previewQueues = remember(story.cards, summary) { auraWrappedPreviewQueues(story.cards, summary) }
                        AuraWrappedStories(
                            period = s.period,
                            cards = story.cards,
                            summary = summary,
                            photos = artistArt,
                            previewQueues = previewQueues,
                            startIndex = storyStart,
                            onClose = { storyStart = -1 },
                            underTvTopBar = true,
                            fitToRoom = true,
                        )
                    }
                }
            }
        }
    }
}

/** «Aún no hay suficiente música», with what there is so far, in the TV's type. */
@Composable
private fun TvWrappedTooLittle(plays: Int, minutes: Long) {
    Column(
        verticalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterVertically),
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = TvSpacing.Edge),
    ) {
        Text(stringResource(R.string.wrapped_too_little_title), style = TvType.Title, color = TvColors.OnGround)
        Text(
            stringResource(R.string.wrapped_too_little_body, WrappedBuilder.MIN_PLAYS, WrappedBuilder.MIN_MINUTES.toInt()),
            style = TvType.Body,
            color = TvColors.OnGroundMuted,
        )
        Text(
            pluralStringResource(R.plurals.wrapped_minutes, minutes.toInt(), minutes.toInt()) + " · " +
                pluralStringResource(R.plurals.n_time, plays, plays),
            style = TvType.CardSubtitle,
            color = TvColors.OnGroundMuted,
        )
    }
}

/**
 * The page: on the LEFT who the year was (the top artists' faces, the title, its line) and «¡Vamos allá!»; on the RIGHT the
 * phone page's shortcuts (each opens its story, or the list) and its shelves. Every tap is the phone page's own call.
 */
@Composable
private fun TvWrappedHub(
    navController: NavController,
    memory: TvFocusMemory,
    period: WrappedBuilder.Period,
    cards: List<WrappedBuilder.Card>,
    summary: ListeningStats.Summary,
    photos: Map<String, String>,
    songs: Map<String, Song>,
    onStories: (Int) -> Unit,
    onOpenList: () -> Unit,
    genreLists: List<WrappedHub.GenreList>,
    onOpenGenreList: (String) -> Unit,
) {
    val mediaMetadata = LocalPlayerConnection.current?.mediaMetadata?.collectAsState()?.value
    val periodLabel = auraWrappedPeriodLabel(period)
    val listTitle = stringResource(R.string.wrapped_hub_top_songs_list, periodLabel)
    val tiles = remember(cards, summary) { WrappedHub.tiles(cards, summary.topSongs) }
    val playTopSongs = rememberAuraWrappedPlay(title = listTitle, entries = summary.topSongs, songs = songs)
    val openSongMenu = rememberAuraWrappedSongMenu(navController)
    // The phone page's hero picture, which is also the first story's: the #1 artist's photo, else the #1 song's cover.
    val artUrl = summary.topArtists.firstOrNull()?.let { photos[it.id] } ?: summary.topSongs.firstOrNull()?.thumbnailUrl
    val wash = rememberTvCoverTint(artUrl)
    // Every time the page comes back (from the stories or the list): the remote where it left it, the first time on «¡Vamos allá!».
    memory.RestoreFocus(ready = true)

    Box(Modifier.fillMaxSize()) {
        TvBackdrop(
            url = artUrl,
            widthFraction = TV_ARTIST_BANNER_WIDTH_FRACTION,
            heightFraction = TV_ARTIST_BANNER_HEIGHT_FRACTION,
            fromStart = true,
            modifier = Modifier.tvBleedUnderTopBar(),
        )
        Row(Modifier.fillMaxSize().tvCoverWash(wash)) {
            // ── LEFT: the year and «¡Vamos allá!» ──
            Column(
                verticalArrangement = Arrangement.Bottom,
                modifier = Modifier
                    .fillMaxWidth(TV_ARTIST_LEFT_FRACTION)
                    .fillMaxHeight()
                    .padding(start = TvSpacing.Edge, end = 24.dp, bottom = TvSpacing.Edge),
            ) {
                val faces = summary.topArtists.take(WrappedBuilder.CARD_TOP)
                if (faces.isNotEmpty()) {
                    AuraWrappedFaces(faces, photos, size = TvAvatarSize)
                    Spacer(Modifier.height(16.dp))
                }
                Text(
                    text = auraWrappedPeriodTitle(period) + " " + periodLabel,
                    style = TvType.Title,
                    color = TvColors.OnGround,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    text = stringResource(
                        if (period.kind == WrappedBuilder.Kind.YEAR) R.string.wrapped_hub_hero_body_year else R.string.wrapped_hub_hero_body_month,
                    ),
                    style = TvType.Body,
                    color = TvColors.OnGround,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(16.dp))
                TvPillButton(
                    text = stringResource(R.string.wrapped_hub_start),
                    modifier = Modifier.focusRequester(memory.fallback),
                    onClick = {
                        ActionLog.tap(ActionId.WRAPPED_START)
                        // Back from the stories, the remote comes back here.
                        memory.key = null
                        onStories(0)
                    },
                )
            }

            // ── RIGHT: the shortcuts and the shelves ──
            LazyColumn(
                contentPadding = PaddingValues(top = 12.dp, bottom = 48.dp),
                modifier = Modifier
                    .fillMaxSize()
                    .focusRestorer(),
            ) {
                item(key = "tv_wrapped_tiles") {
                    Column(
                        verticalArrangement = Arrangement.spacedBy(TvQuickTileGap),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 8.dp, end = TvSpacing.Edge, top = 8.dp, bottom = TvSpacing.ShelfGap)
                            .focusRestorer()
                            // A plain Column is no focus group of its own: without one the restorer above restores nothing.
                            .focusGroup(),
                    ) {
                        tiles.chunked(2).forEach { pair ->
                            Row(horizontalArrangement = Arrangement.spacedBy(TvQuickTileGap), modifier = Modifier.fillMaxWidth()) {
                                pair.forEach { tile ->
                                    TvWrappedTile(
                                        key = "tile_" + tile.name,
                                        label = tvWrappedTileLabel(tile),
                                        memory = memory,
                                        modifier = Modifier.weight(1f),
                                        onClick = {
                                            ActionLog.tap(ActionId.WRAPPED_TILE)
                                            if (tile == WrappedHub.Tile.TOP_SONGS) onOpenList() else onStories(WrappedHub.storyIndex(cards, tile))
                                        },
                                    ) { size -> TvWrappedTileArt(tile, summary, photos, size) }
                                }
                                if (pair.size == 1) Spacer(Modifier.weight(1f))
                            }
                        }
                    }
                }

                if (summary.topSongs.isNotEmpty()) {
                    item(key = "tv_wrapped_songs") {
                        TvWrappedShelf(
                            title = listTitle,
                            onPlayAll = {
                                ActionLog.tap(ActionId.WRAPPED_PLAY)
                                playTopSongs(null, false)
                            },
                        ) {
                            itemsIndexed(summary.topSongs.take(WrappedHub.SHELF_LIMIT), key = { _, e -> "song_" + e.id }) { index, entry ->
                                val song = songs[entry.id]
                                TvCard(
                                    tile = TvTile(
                                        key = "song_" + entry.id,
                                        title = "${index + 1}. ${song?.song?.title ?: entry.name}",
                                        subtitle = song?.artists?.joinToString { it.name } ?: entry.subtitle,
                                        artworkUrl = song?.song?.thumbnailUrl ?: entry.thumbnailUrl,
                                    ),
                                    memory = memory,
                                    active = entry.id == mediaMetadata?.id,
                                    onClick = {
                                        ActionLog.tap(ActionId.WRAPPED_SONG)
                                        playTopSongs(entry.id, false)
                                    },
                                    onLongClick = song?.let { s -> { openSongMenu(s) } },
                                )
                            }
                            // The phone page's list cover and header: «Ver todo» opens «Tus canciones más escuchadas en AAAA».
                            item(key = "wrapped_see_all") {
                                TvCard(
                                    tile = TvTile(
                                        key = "wrapped_see_all",
                                        title = stringResource(R.string.novedades_see_all),
                                        subtitle = null,
                                        artworkUrl = null,
                                        icon = AuraIcons.ChevronRight,
                                    ),
                                    memory = memory,
                                    onClick = onOpenList,
                                )
                            }
                        }
                    }
                }

                // The phone page's «Tus listas por género»: a card per genre (its top cover, the genre's name) opens its list.
                if (genreLists.isNotEmpty()) {
                    item(key = "tv_wrapped_genre_lists") {
                        TvWrappedShelf(title = stringResource(R.string.wrapped_genre_lists)) {
                            items(genreLists, key = { "genre_list_" + it.genre.key }) { list ->
                                TvCard(
                                    tile = TvTile(
                                        key = "genre_list_" + list.genre.key,
                                        title = list.genre.name,
                                        subtitle = pluralStringResource(R.plurals.n_song, list.songs.size, list.songs.size),
                                        artworkUrl = auraWrappedListPicture(list.songs, summary.genreCovers[list.genre.key]).url,
                                        // Row 1237: the frame every list Aura makes wears, as the list's page and the phone's card.
                                        generated = auraWrappedListFrame(stringResource(R.string.wrapped_genre_list, list.genre.name, periodLabel)),
                                    ),
                                    memory = memory,
                                    onClick = { onOpenGenreList(list.genre.key) },
                                )
                            }
                        }
                    }
                }

                val artists = summary.topArtists.take(WrappedHub.SHELF_LIMIT)
                if (artists.isNotEmpty()) {
                    item(key = "tv_wrapped_artists") {
                        TvWrappedShelf(title = stringResource(R.string.wrapped_top_artists)) {
                            itemsIndexed(artists, key = { _, e -> "artist_" + e.key }) { index, entry ->
                                TvCard(
                                    tile = TvTile(
                                        key = "artist_" + entry.key,
                                        title = "${index + 1}. ${entry.name}",
                                        subtitle = StatsFormat.hoursMinutes(entry.playTimeMs),
                                        artworkUrl = photos[entry.id],
                                        round = true,
                                    ),
                                    memory = memory,
                                    onClick = {
                                        ActionLog.tap(ActionId.WRAPPED_ARTIST)
                                        navController.navigateOnce("artist/${entry.id}")
                                    },
                                )
                            }
                        }
                    }
                }

                val albums = summary.topAlbums.take(WrappedHub.SHELF_LIMIT)
                if (albums.isNotEmpty()) {
                    item(key = "tv_wrapped_albums") {
                        TvWrappedShelf(title = stringResource(R.string.wrapped_top_albums)) {
                            itemsIndexed(albums, key = { _, e -> "album_" + e.key }) { index, entry ->
                                val albumId = WrappedHub.albumRouteId(entry)
                                TvCard(
                                    tile = TvTile(
                                        key = "album_" + entry.key,
                                        title = "${index + 1}. ${entry.name}",
                                        subtitle = entry.subtitle,
                                        artworkUrl = entry.thumbnailUrl,
                                    ),
                                    memory = memory,
                                    // An album grouped by its title only has no page to open: the card stays, OK does nothing.
                                    onClick = {
                                        if (albumId != null) {
                                            ActionLog.tap(ActionId.WRAPPED_ALBUM)
                                            navController.navigateOnce("album/$albumId")
                                        }
                                    },
                                )
                            }
                        }
                    }
                }

                val genres = summary.topGenres.take(WrappedBuilder.CARD_TOP)
                if (genres.isNotEmpty()) {
                    item(key = "tv_wrapped_genres") {
                        Column(Modifier.padding(bottom = TvSpacing.ShelfGap)) {
                            TvWrappedShelfTitle(stringResource(R.string.wrapped_top_genres))
                            Column(
                                verticalArrangement = Arrangement.spacedBy(TvQuickTileGap),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(start = 8.dp, end = TvSpacing.Edge, top = 8.dp)
                                    .focusRestorer()
                                    .focusGroup(),
                            ) {
                                genres.chunked(2).forEach { pair ->
                                    Row(horizontalArrangement = Arrangement.spacedBy(TvQuickTileGap), modifier = Modifier.fillMaxWidth()) {
                                        pair.forEach { genre ->
                                            TvWrappedTile(
                                                key = "genre_" + genre.key,
                                                label = genre.name,
                                                memory = memory,
                                                modifier = Modifier.weight(1f),
                                                onClick = {
                                                    ActionLog.tap(ActionId.WRAPPED_GENRE)
                                                    onStories(WrappedHub.storyIndex(cards, WrappedHub.Tile.TOP_GENRES))
                                                },
                                            ) { size ->
                                                // «Tu año en Aura» draws each genre with the user's own covers, and keeps its initial.
                                                AuraGenreArt(
                                                    art = GenreArt.pick(summary.genreCovers[genre.key].orEmpty(), null, genre.name),
                                                    size = size,
                                                    seed = genre.key,
                                                    shape = RectangleShape,
                                                    decodeTo = 128,
                                                )
                                            }
                                        }
                                        if (pair.size == 1) Spacer(Modifier.weight(1f))
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

/** A shelf's title on the right side of a TV page (the artist page's own: 8 dp from the left column). */
@Composable
private fun TvWrappedShelfTitle(title: String, onPlayAll: (() -> Unit)? = null) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier.padding(start = 8.dp, end = TvSpacing.Edge, bottom = 10.dp),
    ) {
        Text(
            text = title,
            style = TvType.Shelf,
            color = TvColors.OnGround,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f, fill = false),
        )
        if (onPlayAll != null) {
            TvCircleButton(
                icon = AuraIcons.Play,
                contentDescription = stringResource(R.string.play_all),
                size = 32.dp,
                active = true,
                onClick = onPlayAll,
            )
        }
    }
}

/** A titled row of cards on the right side of a TV page; it comes back to the card the remote left from. */
@Composable
private fun TvWrappedShelf(title: String, onPlayAll: (() -> Unit)? = null, content: LazyListScope.() -> Unit) {
    Column(Modifier.padding(bottom = TvSpacing.ShelfGap)) {
        TvWrappedShelfTitle(title, onPlayAll)
        LazyRow(
            horizontalArrangement = Arrangement.spacedBy(TvSpacing.CardGap),
            contentPadding = PaddingValues(start = 8.dp, end = TvSpacing.Edge, top = 8.dp, bottom = 8.dp),
            modifier = Modifier
                .fillMaxWidth()
                .focusRestorer(),
            content = content,
        )
    }
}

/**
 * A shortcut or a genre of the page: Inicio's quick tile (the raised grey bar, white outline and pop when focused) with the
 * phone page's own artwork block on the left — a cover, a photo, the minutes, the genre's covers or the personality's glyph.
 */
@Composable
private fun TvWrappedTile(
    key: String,
    label: String,
    memory: TvFocusMemory,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    art: @Composable (Dp) -> Unit,
) {
    var focused by remember { mutableStateOf(false) }
    val shape = TvShapes.Card
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
            .height(TvQuickTileHeight)
            .tvFocusScale(focused, 1.04f)
            .tvRemembered(memory, key)
            .onFocusChanged { state ->
                if (state.isFocused != focused) {
                    focused = state.isFocused
                    if (state.isFocused) memory.key = key
                }
            }
            .clip(shape)
            .background(TvColors.GroundRaised)
            .then(if (focused) Modifier.border(3.dp, TvColors.FocusOutline, shape) else Modifier)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                role = Role.Button,
                onClick = onClick,
            ),
    ) {
        Box(contentAlignment = Alignment.Center, modifier = Modifier.size(TvQuickTileHeight)) { art(TvQuickTileHeight) }
        Text(
            text = label,
            style = TvType.CardTitle.copy(fontWeight = FontWeight.Bold),
            color = TvColors.OnGround,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 12.dp),
        )
    }
}

/** The name of a shortcut: the phone page's own. */
@Composable
private fun tvWrappedTileLabel(tile: WrappedHub.Tile): String = when (tile) {
    WrappedHub.Tile.TOP_SONGS -> stringResource(R.string.wrapped_top_songs)
    WrappedHub.Tile.TOP_ARTISTS -> stringResource(R.string.wrapped_top_artists)
    WrappedHub.Tile.TOP_GENRES -> stringResource(R.string.wrapped_top_genres)
    WrappedHub.Tile.MINUTES -> stringResource(R.string.wrapped_hub_minutes)
    WrappedHub.Tile.TOP_ALBUMS -> stringResource(R.string.wrapped_top_albums)
    WrappedHub.Tile.PERSONALITY -> stringResource(R.string.wrapped_personality_title)
}

/** The artwork block of a shortcut, as the phone page draws it (a cover, a photo, or an Aura gradient with the figure). */
@Composable
private fun TvWrappedTileArt(tile: WrappedHub.Tile, summary: ListeningStats.Summary, photos: Map<String, String>, size: Dp) {
    when (tile) {
        WrappedHub.Tile.TOP_SONGS -> summary.topSongs.firstOrNull()?.let {
            AuraCover(thumbnailUrl = it.thumbnailUrl, size = size, seed = it.id, shape = RectangleShape, decodeTo = 120)
        }
        WrappedHub.Tile.TOP_ARTISTS -> summary.topArtists.firstOrNull()?.let {
            AuraCover(thumbnailUrl = photos[it.id], size = size, seed = it.id, shape = RectangleShape, decodeTo = 120)
        }
        WrappedHub.Tile.TOP_ALBUMS -> summary.topAlbums.firstOrNull()?.let {
            AuraCover(thumbnailUrl = it.thumbnailUrl, size = size, seed = it.id, shape = RectangleShape, decodeTo = 120)
        }
        WrappedHub.Tile.MINUTES -> Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(size)
                .background(AuraPalette.PlayButtonGradient),
        ) {
            Text(
                text = summary.minutes.toString(),
                style = TvType.Label,
                color = AuraPalette.OnAccent,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        WrappedHub.Tile.TOP_GENRES -> summary.topGenres.firstOrNull()?.let {
            AuraGenreArt(
                art = GenreArt.pick(summary.genreCovers[it.key].orEmpty(), null, it.name),
                size = size,
                seed = it.key,
                shape = RectangleShape,
                decodeTo = 128,
            )
        }
        WrappedHub.Tile.PERSONALITY -> Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(size)
                .background(AuraPalette.PlayButtonGradient),
        ) {
            Icon(
                painterResource(R.drawable.auto_awesome),
                contentDescription = null,
                tint = AuraPalette.OnAccent,
                modifier = Modifier.size(AURA_QUICK_TILE_GLYPH),
            )
        }
    }
}

/**
 * «Tus canciones más escuchadas en AAAA» on the TV: the TV list page (the phone list's cover on the left with the play, shuffle
 * and «Guardar en tu biblioteca»; the songs as TV rows on the right). A row plays the list from it; a long press opens the song
 * menu; a song with no library row keeps its place, dimmed and inert. The queue and the menu are the phone list's own calls.
 */
@Composable
private fun TvWrappedTopSongs(
    navController: NavController,
    title: String,
    entries: List<ListeningStats.Entry>,
    songs: Map<String, Song>,
    saved: Boolean,
    onSave: (String) -> Unit,
    onOpenSaved: () -> Unit,
    /** Row 1237: the list's one cover (a genre's list: its genre's first cover); null = its first song's. */
    cover: AuraWrappedListPicture? = null,
) {
    val playerConnection = LocalPlayerConnection.current ?: return
    val mediaMetadata by playerConnection.mediaMetadata.collectAsState()
    val play = rememberAuraWrappedPlay(title = title, entries = entries, songs = songs)
    val openMenu = rememberAuraWrappedSongMenu(navController)
    val memory = rememberTvFocusMemory()
    val playable = entries.count { it.id in songs }
    memory.RestoreFocus(ready = true)
    val listCover = cover ?: auraWrappedListPicture(entries)

    TvCollectionLayout(
        coverUrl = listCover.url,
        seed = title,
        title = title,
        artistName = null,
        artistAvatar = null,
        onArtistClick = null,
        meta = pluralStringResource(R.plurals.n_song, entries.size, entries.size),
        backdropUrl = entries.firstOrNull()?.thumbnailUrl,
        memory = memory,
        cover = { size -> AuraWrappedListCover(title = title, cover = listCover, size = size) },
        actions = {
            TvPlayButton(
                playing = false,
                contentDescription = stringResource(R.string.play),
                playIcon = AuraIcons.Play,
                pauseIcon = AuraIcons.Pause,
                modifier = Modifier.focusRequester(memory.fallback),
                onClick = {
                    if (playable > 0) {
                        ActionLog.tap(ActionId.WRAPPED_PLAY)
                        play(null, false)
                    }
                },
            )
            TvCircleButton(
                icon = AuraIcons.Shuffle,
                contentDescription = stringResource(R.string.shuffle),
                enabled = playable > 0,
                onClick = {
                    ActionLog.tap(ActionId.WRAPPED_SHUFFLE)
                    play(null, true)
                },
            )
            TvPillButton(
                text = stringResource(if (saved) R.string.wrapped_list_saved else R.string.wrapped_list_save),
                icon = if (saved) AuraIcons.Check else AuraIcons.PlaylistAdd,
                active = saved,
                onClick = {
                    if (playable > 0) {
                        ActionLog.tap(ActionId.WRAPPED_SAVE)
                        if (saved) onOpenSaved() else onSave(title)
                    }
                },
            )
        },
        content = {
            itemsIndexed(entries, key = { _, e -> e.id }) { index, entry ->
                val song = songs[entry.id]
                TvTrackRow(
                    title = "${index + 1}. ${song?.song?.title ?: entry.name}",
                    subtitle = song?.artists?.joinToString { it.name } ?: entry.subtitle,
                    thumbnailUrl = song?.song?.thumbnailUrl ?: entry.thumbnailUrl,
                    seed = entry.id,
                    saved = song?.song?.liked == true,
                    active = entry.id == mediaMetadata?.id,
                    enabled = song != null,
                    explicit = song?.song?.explicit == true,
                    modifier = Modifier.tvRemembered(memory, entry.id),
                    onClick = {
                        ActionLog.tap(ActionId.WRAPPED_SONG)
                        memory.key = entry.id
                        play(entry.id, false)
                    },
                    onLongClick = {
                        memory.key = entry.id
                        song?.let(openMenu)
                    },
                )
            }
        },
    )
}

/**
 * «Tu año en Aura» on the TV Inicio ([iad1tya.echo.music.ui.newui.AuraWrappedHomeCard] draws it there, with its own rule and
 * actions): the Inicio card's fixed gradient as a wide TV banner, the title and its line on the left, «¡Vamos allá!» (opens the
 * stories) and the hide button on the right, with the TV's own focus.
 */
@Composable
internal fun TvWrappedHomeBanner(year: String, onStart: () -> Unit, onDismiss: () -> Unit, modifier: Modifier = Modifier) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        modifier = modifier
            .clip(TvShapes.Card)
            .background(Brush.linearGradient(listOf(AuraPalette.Violet, AuraPalette.Blue.copy(alpha = 0.85f), AuraPalette.Teal.copy(alpha = 0.70f))))
            .padding(horizontal = 20.dp, vertical = 24.dp),
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                text = stringResource(R.string.wrapped_year_title) + " " + year,
                style = TvType.Title,
                color = TvColors.OnGround,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = stringResource(R.string.wrapped_hub_hero_body_year),
                style = TvType.Body,
                color = TvColors.OnGround,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
        TvPillButton(text = stringResource(R.string.wrapped_hub_start), onClick = onStart)
        TvCircleButton(
            icon = Icons.Rounded.Close,
            contentDescription = stringResource(R.string.wrapped_home_dismiss),
            onClick = onDismiss,
        )
    }
}
