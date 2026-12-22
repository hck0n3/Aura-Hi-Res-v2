package iad1tya.echo.music.ui.newui

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DateRange
import androidx.compose.material.icons.rounded.StarBorder
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavController
import androidx.navigation.compose.currentBackStackEntryAsState
import coil3.imageLoader
import coil3.request.ImageRequest
import coil3.request.allowHardware
import coil3.toBitmap
import iad1tya.echo.music.LocalDatabase
import iad1tya.echo.music.LocalPlayerAwareWindowInsets
import iad1tya.echo.music.LocalPlayerConnection
import iad1tya.echo.music.R
import iad1tya.echo.music.cloud.BestSourcePolicy
import iad1tya.echo.music.constants.WrappedHomeDismissedYearKey
import iad1tya.echo.music.db.MusicDatabase
import iad1tya.echo.music.db.entities.Song
import iad1tya.echo.music.extensions.toMediaItem
import iad1tya.echo.music.playback.queues.ListQueue
import iad1tya.echo.music.stats.GenreArt
import iad1tya.echo.music.stats.ListeningStats
import iad1tya.echo.music.stats.StatsFormat
import iad1tya.echo.music.stats.WrappedBuilder
import iad1tya.echo.music.stats.WrappedHub
import iad1tya.echo.music.ui.component.LocalMenuState
import iad1tya.echo.music.ui.menu.SongMenu
import iad1tya.echo.music.ui.utils.isWideLayoutWindow
import iad1tya.echo.music.ui.utils.resize
import iad1tya.echo.music.ui.utils.rememberIsTvOrCar
import iad1tya.echo.music.ui.utils.tvFocusRestorer
import iad1tya.echo.music.ui.utils.tvFocusable
import iad1tya.echo.music.utils.ActionId
import iad1tya.echo.music.utils.ActionLog
import iad1tya.echo.music.utils.WrappedImage
import iad1tya.echo.music.utils.rememberPreference
import iad1tya.echo.music.viewmodels.WrappedViewModel
import iad1tya.echo.music.viewmodels.wrappedSummary
import java.text.NumberFormat
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import androidx.compose.ui.semantics.semantics
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.ui.semantics.heading

/**
 * # «Tu año en Aura» / «Tu mes» (registry row 910; hub and stories, owner 2026-12-03)
 *
 * A HUB PAGE: the hero card («Tu año en Aura 2026» + «¡Vamos allá!», which opens the stories), shortcut tiles with
 * artwork (each opens the stories at its card, or the playable list), and shelves with the real artwork: the top songs
 * (a list cover that opens «Tus canciones más escuchadas en AAAA», then the songs: tap plays the list from that song,
 * long-press opens the song menu), the top artists with their photos (tap opens the artist) and the top albums (tap opens
 * the album), the genres. The STORIES ([AuraWrappedStories]) are the cards of [WrappedBuilder] full screen, each with its
 * artwork, a preview of the user's own songs underneath and «Compartir esta tarjeta». On a wide window the hero and the
 * tiles sit side by side and the stories keep a phone-like column in the middle. With too little data the screen says so.
 *
 * The numbers are computed on the phone ([WrappedViewModel], [WrappedBuilder]). What goes out: the artwork the app shows
 * everywhere (covers, artist photos), the artist page of an artist with no stored photo (capped, once per opening), the
 * preview stream, and — only when the user taps a share button and picks where — the card as an image. Battery: no
 * animation loops; the stories animate only when a card settles; backdrops are static images under a fixed gradient.
 */
@Composable
fun AuraWrappedScreen(
    navController: NavController,
    viewModel: WrappedViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsState()
    val songs by viewModel.songs.collectAsState()
    val photos by viewModel.artistPhotos.collectAsState()
    val savedPlaylistId by viewModel.savedPlaylistId.collectAsState()
    val savedGenrePlaylists by viewModel.savedGenrePlaylists.collectAsState()
    val isTvOrCar = rememberIsTvOrCar()
    val background = Brush.verticalGradient(listOf(AuraPalette.Violet.copy(alpha = 0.55f), AuraPalette.Ground))
    // -1 = the hub; otherwise the story the stories opened at. The Home card's «¡Vamos allá!» asks for the stories at once.
    var storyStart by rememberSaveable {
        val stories = navController.previousBackStackEntry?.savedStateHandle?.remove<Boolean>(AURA_WRAPPED_OPEN_STORIES) == true
        mutableIntStateOf(if (stories) 0 else -1)
    }
    // Row 1225 (review 2): the stories draw over the whole window, outside this page, so the page keeps their mute (the card
    // at rest is storyStart) in its own saved state: back on this page, they open where they were, still muted.
    val storyMuted = rememberSaveable { mutableStateOf(false) }
    // And only while this page is the one in front: a link opened meanwhile (or any other page) is never covered by them.
    val ownEntry = LocalLifecycleOwner.current as? NavBackStackEntry
    val frontEntry by navController.currentBackStackEntryAsState()
    val inFront = ownEntry == null || frontEntry?.id == ownEntry.id
    var showList by rememberSaveable { mutableStateOf(false) }
    // The genre whose list is open (owner 2026-12-06: one list per top genre); null = none.
    var openGenre by rememberSaveable { mutableStateOf<String?>(null) }
    // Kept here so the hub comes back where it was after the stories or the list.
    val hubListState = rememberLazyListState()
    // Row 1129 (owner 2026-12-13, «Tu año en Aura» «A · Foto del Nº 1»): the phone with the new design (Buscar's gate) draws the page
    // on the black ground, and the hub and its lists from the top edge (the photo / the list's cover under the status bar).
    // Tablet, foldable, landscape, TV and car keep today's page.
    val dialPhone = rememberAuraSearchDialPhone()
    val portada = dialPhone && storyStart < 0 &&
        (state as? WrappedViewModel.State.Done)?.let { it.story is WrappedBuilder.Story.Ready && it.summary != null } == true

    // Row 1402 (owner 2026-12-16, «no tiene el fondo degradado así como lo tiene Aura en todo lado»): the phone's hub on the
    // app's own ground (tone, depth and bloom of the song playing), like every other page, instead of the flat black.
    val hubGround = Modifier.auraShellScreenBackground(enabled = true, intensity = 0.40f)
    Box(
        modifier = Modifier
            .fillMaxSize()
            // The stories keep today's ground behind them (not part of row 1129).
            .then(if (dialPhone && storyStart < 0) hubGround else Modifier.background(AuraPalette.Ground).background(background)),
    ) {
        Box(
            Modifier
                .fillMaxSize()
                .windowInsetsPadding(
                    if (portada) LocalPlayerAwareWindowInsets.current.only(WindowInsetsSides.Horizontal) else LocalPlayerAwareWindowInsets.current,
                ),
        ) {
            val done = state as? WrappedViewModel.State.Done
            val ready = done?.story as? WrappedBuilder.Story.Ready
            val summary = done?.summary
            // An artist with no photo shows the cover of their most listened song instead of an empty circle.
            val artistArt = remember(photos, summary) { summary?.let { WrappedHub.artistArtwork(photos, it) } ?: photos }
            val genreLists = remember(summary) { summary?.let { WrappedHub.genreLists(it) }.orEmpty() }
            val genreList = genreLists.firstOrNull { it.genre.key == openGenre }
            when (val s = state) {
                WrappedViewModel.State.Loading -> CircularProgressIndicator(
                    color = AuraPalette.Teal,
                    modifier = Modifier.align(Alignment.Center),
                )

                WrappedViewModel.State.Invalid -> AuraWrappedTooLittle(plays = 0, minutes = 0L)

                is WrappedViewModel.State.Done -> when (val story = s.story) {
                    is WrappedBuilder.Story.TooLittle -> AuraWrappedTooLittle(plays = story.plays, minutes = story.minutes)
                    is WrappedBuilder.Story.Ready -> if (summary == null) {
                        AuraWrappedTooLittle(plays = 0, minutes = 0L)
                    } else if (showList) {
                        BackHandler {
                            ActionLog.tap(ActionId.WRAPPED_LIST_CLOSE)
                            showList = false
                        }
                        AuraWrappedTopSongs(
                            navController = navController,
                            title = stringResource(R.string.wrapped_hub_top_songs_list, auraWrappedPeriodLabel(s.period)),
                            entries = summary.topSongs,
                            songs = songs,
                            saved = savedPlaylistId != null,
                            onSave = viewModel::saveTopSongs,
                            onOpenSaved = { savedPlaylistId?.let { navController.navigateOnce("local_playlist/$it") } },
                            onBack = {
                                ActionLog.tap(ActionId.WRAPPED_LIST_CLOSE)
                                showList = false
                            },
                            portada = portada,
                        )
                    } else if (genreList != null) {
                        BackHandler {
                            ActionLog.tap(ActionId.WRAPPED_LIST_CLOSE)
                            openGenre = null
                        }
                        val key = genreList.genre.key
                        AuraWrappedTopSongs(
                            navController = navController,
                            title = stringResource(R.string.wrapped_genre_list, genreList.genre.name, auraWrappedPeriodLabel(s.period)),
                            entries = genreList.songs,
                            songs = songs,
                            saved = key in savedGenrePlaylists,
                            onSave = { name -> viewModel.saveGenreSongs(key, name) },
                            onOpenSaved = { savedGenrePlaylists[key]?.let { navController.navigateOnce("local_playlist/$it") } },
                            onBack = {
                                ActionLog.tap(ActionId.WRAPPED_LIST_CLOSE)
                                openGenre = null
                            },
                            cover = auraWrappedListPicture(genreList.songs, summary.genreCovers[genreList.genre.key]),
                            portada = portada,
                        )
                    } else if (storyStart < 0) {
                        // Not composed under the stories: nothing behind them can take a tap or the remote's focus.
                        AuraWrappedHub(
                            navController = navController,
                            listState = hubListState,
                            period = s.period,
                            cards = story.cards,
                            summary = summary,
                            photos = artistArt,
                            songs = songs,
                            onStories = {
                                storyMuted.value = false
                                storyStart = it
                            },
                            onOpenList = {
                                ActionLog.tap(ActionId.WRAPPED_LIST_OPEN)
                                showList = true
                            },
                            genreLists = genreLists,
                            onOpenGenreList = {
                                ActionLog.tap(ActionId.WRAPPED_LIST_OPEN)
                                openGenre = it
                            },
                            portada = portada,
                        )
                    } else {
                        Unit
                    }
                }
            }

            if ((storyStart < 0 || ready == null || summary == null) && !((showList || genreList != null) && ready != null)) {
                // Row 1129: on the phone the ✕ is the floating round glass control (it stays while the page scrolls under it).
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .then(if (portada) Modifier.windowInsetsPadding(LocalPlayerAwareWindowInsets.current.only(WindowInsetsSides.Top)) else Modifier)
                        .padding(top = 12.dp, end = 12.dp),
                ) {
                    if (dialPhone) Box(Modifier.size(AuraTopControlSize).auraTopControlGlass(CircleShape))
                    AuraIconButton(
                        icon = Icons.Rounded.Close,
                        contentDescription = stringResource(R.string.close),
                        onClick = {
                            ActionLog.tap(ActionId.WRAPPED_CLOSE)
                            navController.navigateUp()
                        },
                        size = 22.dp,
                        modifier = Modifier.tvFocusable(isTvOrCar, CircleShape),
                    )
                }
            }

            if (done != null && ready != null && summary != null && storyStart >= 0) {
                val previewQueues = remember(ready.cards, summary) { auraWrappedPreviewQueues(ready.cards, summary) }
                val stories: @Composable (Boolean) -> Unit = { fullWindow ->
                    AuraWrappedStories(
                        period = done.period,
                        cards = ready.cards,
                        summary = summary,
                        photos = artistArt,
                        previewQueues = previewQueues,
                        startIndex = storyStart,
                        onClose = { storyStart = -1 },
                        mutedState = storyMuted,
                        onSettled = { if (storyStart >= 0) storyStart = it },
                        fullWindow = fullWindow,
                    )
                }
                // Row 1225 (owner 2026-12-14: «la interfaz no se ve en pantalla completa»): the stories take the whole window,
                // edge to edge, above the mini player and the bars (inside this page they sat between the status bar and the
                // mini player, or the wide window's bar). Composed in the activity's own window (MainActivity's full-screen
                // outlet), never a window of their own: a dialog window takes the focus and held the screen at its high
                // refresh rate for the whole stories (row 899), and left out the app's tap haptics. Back is the stories' own
                // BackHandler: one close, one log.
                if (inFront && !rememberAuraFullScreenPortal(AURA_WRAPPED_STORIES_PORTAL) { stories(true) }) stories(false)
            }
        }
    }
}

@Composable
private fun AuraWrappedTooLittle(plays: Int, minutes: Long) {
    Column(
        verticalArrangement = Arrangement.spacedBy(14.dp),
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 28.dp, vertical = 72.dp),
    ) {
        Spacer(Modifier.weight(1f))
        Text(stringResource(R.string.wrapped_too_little_title), style = AuraWrappedBig, color = AuraPalette.OnGround)
        Text(
            stringResource(R.string.wrapped_too_little_body, WrappedBuilder.MIN_PLAYS, WrappedBuilder.MIN_MINUTES.toInt()),
            style = AuraType.CalloutSubtitle,
            color = AuraPalette.OnGroundMuted,
        )
        // What there is so far, so «too little» is a fact and not a guess.
        Text(
            pluralStringResource(R.plurals.wrapped_minutes, minutes.toInt(), minutes.toInt()) + " · " +
                pluralStringResource(R.plurals.n_time, plays, plays),
            style = AuraType.RowSubtitle,
            color = AuraPalette.OnGroundFaint,
        )
        Spacer(Modifier.weight(1f))
    }
}

internal val AuraWrappedBig: TextStyle
    @Composable @androidx.compose.runtime.ReadOnlyComposable get() = AuraType.ScreenTitle.copy(fontSize = 40.sp, lineHeight = 46.sp)

/** Set on Inicio's back-stack entry by the Home card's «¡Vamos allá!»: the screen opens on the stories, once (phone and TV). */
internal const val AURA_WRAPPED_OPEN_STORIES = "wrapped_open_stories"

/** Row 1225: the stories' fixed place at MainActivity's full-screen outlet (the only page there). */
private const val AURA_WRAPPED_STORIES_PORTAL = 1L

/**
 * What each story plays under it (its #1's songs, [WrappedHub.previewQueues]): online and phone songs, a cloud song never (the
 * preview player cannot read it). One rule for the phone's stories and the TV's.
 */
internal fun auraWrappedPreviewQueues(cards: List<WrappedBuilder.Card>, summary: ListeningStats.Summary): List<List<String>> =
    WrappedHub.previewQueues(cards, summary) { id ->
        BestSourcePolicy.sourceOf(id) != BestSourcePolicy.Source.CLOUD
    }

@Composable
internal fun auraWrappedPeriodLabel(period: WrappedBuilder.Period): String {
    val month = period.month ?: return WrappedBuilder.yearArg(period.year)
    val locale = Locale.getDefault()
    return remember(month, locale) { DateTimeFormatter.ofPattern("MMMM yyyy", locale).format(month) }
}

@Composable
internal fun auraWrappedPeriodTitle(period: WrappedBuilder.Period): String =
    stringResource(if (period.kind == WrappedBuilder.Kind.YEAR) R.string.wrapped_year_title else R.string.wrapped_month_intro)

internal fun auraPersonalityName(p: WrappedBuilder.Personality): Int = when (p) {
    WrappedBuilder.Personality.NIGHT_OWL -> R.string.wrapped_personality_night_owl
    WrappedBuilder.Personality.EARLY_BIRD -> R.string.wrapped_personality_early_bird
    WrappedBuilder.Personality.LOYAL_FAN -> R.string.wrapped_personality_loyal_fan
    WrappedBuilder.Personality.EXPLORER -> R.string.wrapped_personality_explorer
    WrappedBuilder.Personality.MARATHON -> R.string.wrapped_personality_marathon
    WrappedBuilder.Personality.ALL_ROUNDER -> R.string.wrapped_personality_all_rounder
}

internal fun auraPersonalityDescription(p: WrappedBuilder.Personality): Int = when (p) {
    WrappedBuilder.Personality.NIGHT_OWL -> R.string.wrapped_personality_night_owl_desc
    WrappedBuilder.Personality.EARLY_BIRD -> R.string.wrapped_personality_early_bird_desc
    WrappedBuilder.Personality.LOYAL_FAN -> R.string.wrapped_personality_loyal_fan_desc
    WrappedBuilder.Personality.EXPLORER -> R.string.wrapped_personality_explorer_desc
    WrappedBuilder.Personality.MARATHON -> R.string.wrapped_personality_marathon_desc
    WrappedBuilder.Personality.ALL_ROUNDER -> R.string.wrapped_personality_all_rounder_desc
}

// ── The hub ───────────────────────────────────────────────────────────────────────────────────────────────────────────

@Composable
private fun AuraWrappedHub(
    navController: NavController,
    listState: LazyListState,
    period: WrappedBuilder.Period,
    cards: List<WrappedBuilder.Card>,
    summary: ListeningStats.Summary,
    photos: Map<String, String>,
    songs: Map<String, Song>,
    onStories: (Int) -> Unit,
    onOpenList: () -> Unit,
    genreLists: List<WrappedHub.GenreList>,
    onOpenGenreList: (String) -> Unit,
    /** Row 1129 (owner 2026-12-13, «A · Foto del Nº 1», phone): the nº 1's photo on top and the six figures as rows on the ground. */
    portada: Boolean = false,
) {
    // Side by side only on a wide window by the wide shell's own rule: never a phone on its side.
    val window = auraWindowInfo()
    val wide = isWideLayoutWindow(window.widthDp, window.heightDp) && auraPaneWidthDp() >= AURA_MEDIUM_MIN_WIDTH_DP
    val periodLabel = auraWrappedPeriodLabel(period)
    val listTitle = stringResource(R.string.wrapped_hub_top_songs_list, periodLabel)
    val tiles = remember(cards, summary) { WrappedHub.tiles(cards, summary.topSongs) }
    val playTopSongs = rememberAuraWrappedPlay(title = listTitle, entries = summary.topSongs, songs = songs)
    val openSongMenu = rememberAuraWrappedSongMenu(navController)
    // Row 1207 (owner 2026-12-14, «el mismo estilo de todo Aura»): the shelves' cards at Aura's size for their kind — the new
    // Inicio's (and its wide-pane rule) in the new design, the typed shelf size in the previous one.
    val newHomeScale = rememberAuraNewHomeScale()
    val sizingPaneDp = auraWideSizingPaneDp()
    val cardWidth: (AuraContentKind) -> Dp = { kind ->
        newHomeScale?.let { auraNewHomeCardWidth(kind, it, sizingPaneDp) } ?: auraTypeVisual(kind).shelfWidth
    }
    val songVisual = auraTypeVisual(AuraContentKind.Song)
    val artistVisual = auraTypeVisual(AuraContentKind.Artist)
    val albumVisual = auraTypeVisual(AuraContentKind.Album)
    // The playing badge every Aura song card wears; event-driven (a new song, play / pause), never per frame.
    val playerConnection = LocalPlayerConnection.current
    val mediaMetadata = playerConnection?.mediaMetadata?.collectAsState()?.value
    val isPlaying = playerConnection?.isEffectivelyPlaying?.collectAsState()?.value == true
    // Buscar's rule for its genre tiles: the dial phone's compact three, the wide tabs' larger ones.
    val genreDial = rememberAuraSearchDialPhone()
    val genreWide = rememberAuraWideTabs()

    val periodTitle = auraWrappedPeriodTitle(period)
    // Owner 2026-12-12 (option «B · Panel de cifras»): the entry card with the user's covers, and the tiles as a panel of figures.
    val hero: @Composable (Modifier) -> Unit = { modifier ->
        AuraWrappedEntryCard(
            body = stringResource(
                if (period.kind == WrappedBuilder.Kind.YEAR) R.string.wrapped_hub_hero_body_year else R.string.wrapped_hub_hero_body_month,
            ),
            artists = summary.topArtists.take(WrappedBuilder.CARD_TOP),
            photos = photos,
            // The songs shelf's own covers (same picture, same size): nothing more is fetched.
            covers = summary.topSongs.take(AURA_WRAPPED_COLLAGE).map { (songs[it.id]?.song?.thumbnailUrl ?: it.thumbnailUrl) to it.id },
            onStart = {
                ActionLog.tap(ActionId.WRAPPED_START)
                onStories(0)
            },
            contentDescription = "$periodTitle $periodLabel",
            modifier = modifier,
        )
    }
    val openTile: (WrappedHub.Tile) -> Unit = { tile ->
        ActionLog.tap(ActionId.WRAPPED_TILE)
        if (tile == WrappedHub.Tile.TOP_SONGS) onOpenList() else onStories(WrappedHub.storyIndex(cards, tile))
    }
    val tileGrid: @Composable (Modifier) -> Unit = { modifier ->
        AuraWrappedPanel(
            tiles = tiles,
            period = period,
            cards = cards,
            summary = summary,
            photos = photos,
            songs = songs,
            onTile = openTile,
            modifier = modifier,
        )
    }

    // Row 1129: from the top edge, and the mini's room inside the list so the page scrolls under it (row 1106).
    val bottomInset = LocalPlayerAwareWindowInsets.current.asPaddingValues().calculateBottomPadding()
    LazyColumn(
        state = listState,
        contentPadding = if (portada) PaddingValues(bottom = 32.dp + bottomInset) else PaddingValues(top = 12.dp, bottom = 32.dp),
        modifier = Modifier
            .fillMaxSize()
            .tvFocusRestorer(),
    ) {
        if (portada) {
            item(key = "wrapped_hub_portada", contentType = "wrapped_hub_portada") {
                AuraWrappedPortada(
                    eyebrow = periodTitle,
                    label = periodLabel,
                    body = stringResource(
                        if (period.kind == WrappedBuilder.Kind.YEAR) R.string.wrapped_hub_hero_body_year else R.string.wrapped_hub_hero_body_month,
                    ),
                    artists = summary.topArtists.take(WrappedBuilder.CARD_TOP),
                    photos = photos,
                    covers = summary.topSongs.take(AURA_WRAPPED_COLLAGE).map { (songs[it.id]?.song?.thumbnailUrl ?: it.thumbnailUrl) to it.id },
                    onStart = {
                        ActionLog.tap(ActionId.WRAPPED_START)
                        onStories(0)
                    },
                    contentDescription = "$periodTitle $periodLabel",
                )
            }
            item(key = "wrapped_hub_figures", contentType = "wrapped_hub_figures") {
                AuraWrappedFigureRows(
                    tiles = tiles,
                    period = period,
                    cards = cards,
                    summary = summary,
                    photos = photos,
                    songs = songs,
                    onTile = openTile,
                )
            }
        }
        if (!portada) item(key = "wrapped_hub_title", contentType = "wrapped_hub_title") {
            AuraWrappedHubTitle(title = periodTitle, label = periodLabel)
        }
        if (!portada) item(key = "wrapped_hub_top", contentType = "wrapped_hub_top") {
            if (wide) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = AuraSpacing.Gutter),
                ) {
                    hero(Modifier.weight(1f))
                    tileGrid(Modifier.weight(1f))
                }
            } else {
                Column(
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = AuraSpacing.Gutter),
                ) {
                    hero(Modifier.fillMaxWidth())
                    tileGrid(Modifier.fillMaxWidth())
                }
            }
        }

        if (summary.topSongs.isNotEmpty()) {
            item(key = "wrapped_hub_songs", contentType = "wrapped_hub_shelf") { Column {
                AuraSectionHeader(
                    title = listTitle,
                    onClick = onOpenList,
                    onPlayAll = {
                        ActionLog.tap(ActionId.WRAPPED_PLAY)
                        playTopSongs(null, false)
                    },
                )
                AuraShelf {
                    item(key = "wrapped_list_cover", contentType = "wrapped_list_cover") {
                        AuraWrappedListCard(
                            title = listTitle,
                            subtitle = stringResource(R.string.wrapped_hub_top_songs_list_body),
                            cover = auraWrappedListPicture(summary.topSongs),
                            width = cardWidth(AuraContentKind.Playlist),
                            onClick = onOpenList,
                        )
                    }
                    itemsIndexed(summary.topSongs.take(WrappedHub.SHELF_LIMIT), key = { _, e -> "song_" + e.id }) { index, entry ->
                        val song = songs[entry.id]
                        AuraCoverCard(
                            title = "${index + 1}. ${song?.song?.title ?: entry.name}",
                            subtitle = song?.artists?.joinToString { it.name } ?: entry.subtitle,
                            explicit = song?.song?.explicit == true,
                            thumbnailUrl = song?.song?.thumbnailUrl ?: entry.thumbnailUrl,
                            seed = entry.id,
                            width = cardWidth(songVisual.kind),
                            ratio = songVisual.ratio,
                            shape = songVisual.shape,
                            isActive = entry.id == mediaMetadata?.id,
                            isPlaying = isPlaying,
                            onClick = {
                                ActionLog.tap(ActionId.WRAPPED_SONG)
                                playTopSongs(entry.id, false)
                            },
                            onLongClick = song?.let { s -> { openSongMenu(s) } },
                        )
                    }
                }
            } }
        }

        // Owner 2026-12-06: one list per top genre, with its most listened songs; a card opens its list.
        if (genreLists.isNotEmpty()) {
            item(key = "wrapped_hub_genre_lists", contentType = "wrapped_hub_shelf") { Column {
                AuraSectionHeader(title = stringResource(R.string.wrapped_genre_lists))
                AuraShelf {
                    items(genreLists, key = { "genre_list_" + it.genre.key }) { list ->
                        AuraWrappedListCard(
                            title = stringResource(R.string.wrapped_genre_list, list.genre.name, periodLabel),
                            subtitle = pluralStringResource(R.plurals.n_song, list.songs.size, list.songs.size),
                            cover = auraWrappedListPicture(list.songs, summary.genreCovers[list.genre.key]),
                            width = cardWidth(AuraContentKind.Playlist),
                            onClick = { onOpenGenreList(list.genre.key) },
                        )
                    }
                }
            } }
        }

        val artists = summary.topArtists.take(WrappedHub.SHELF_LIMIT)
        if (artists.isNotEmpty()) {
            item(key = "wrapped_hub_artists", contentType = "wrapped_hub_shelf") { Column {
                AuraSectionHeader(title = stringResource(R.string.wrapped_top_artists), onClick = { openTile(WrappedHub.Tile.TOP_ARTISTS) })
                AuraShelf {
                    itemsIndexed(artists, key = { _, e -> "artist_" + e.key }) { index, entry ->
                        AuraCoverCard(
                            title = "${index + 1}. ${entry.name}",
                            subtitle = StatsFormat.hoursMinutes(entry.playTimeMs),
                            thumbnailUrl = photos[entry.id],
                            seed = entry.id,
                            width = cardWidth(artistVisual.kind),
                            ratio = artistVisual.ratio,
                            // Artists are round everywhere in this app.
                            shape = artistVisual.shape,
                            onClick = {
                                ActionLog.tap(ActionId.WRAPPED_ARTIST)
                                navController.navigateOnce("artist/${entry.id}")
                            },
                        )
                    }
                }
            } }
        }

        val albums = summary.topAlbums.take(WrappedHub.SHELF_LIMIT)
        if (albums.isNotEmpty()) {
            item(key = "wrapped_hub_albums", contentType = "wrapped_hub_shelf") { Column {
                AuraSectionHeader(title = stringResource(R.string.wrapped_top_albums), onClick = { openTile(WrappedHub.Tile.TOP_ALBUMS) })
                AuraShelf {
                    itemsIndexed(albums, key = { _, e -> "album_" + e.key }) { index, entry ->
                        val albumId = WrappedHub.albumRouteId(entry)
                        AuraCoverCard(
                            title = "${index + 1}. ${entry.name}",
                            subtitle = entry.subtitle,
                            thumbnailUrl = entry.thumbnailUrl,
                            seed = entry.id,
                            width = cardWidth(albumVisual.kind),
                            ratio = albumVisual.ratio,
                            shape = albumVisual.shape,
                            onClick = if (albumId == null) null else ({
                                ActionLog.tap(ActionId.WRAPPED_ALBUM)
                                navController.navigateOnce("album/$albumId")
                            }),
                        )
                    }
                }
            } }
        }

        val genres = summary.topGenres.take(WrappedBuilder.CARD_TOP)
        if (genres.isNotEmpty()) {
            item(key = "wrapped_hub_genres", contentType = "wrapped_hub_genres") { Column {
                AuraSectionHeader(title = stringResource(R.string.wrapped_top_genres), onClick = { openTile(WrappedHub.Tile.TOP_GENRES) })
                // Row 1207 (owner 2026-12-14): Buscar's genre tiles — its tile, its solid look in the new design, its rows and height.
                BoxWithConstraints(
                    Modifier
                        .fillMaxWidth()
                        .padding(top = AuraSpacing.SectionGap),
                ) {
                    val columns = auraExploreTileColumns(maxWidth, LocalDensity.current.fontScale, genreDial, genreWide, sizingPaneDp)
                    Column(
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = AuraSpacing.Gutter),
                    ) {
                        genres.chunked(columns).forEach { row ->
                            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                                row.forEach { genre ->
                                    AuraGenreTile(
                                        label = genre.name,
                                        onClick = {
                                            ActionLog.tap(ActionId.WRAPPED_GENRE)
                                            onStories(WrappedHub.storyIndex(cards, WrappedHub.Tile.TOP_GENRES))
                                        },
                                        modifier = Modifier.weight(1f),
                                        minHeight = auraExploreTileHeight(genreDial, genreWide, sizingPaneDp),
                                        covers = summary.genreCovers[genre.key].orEmpty(),
                                        // Row 1403 (owner 2026-12-16, «muy descoloridos»): a vivid colour per tile, like Buscar's tiles
                                        // (YouTube's own stripe colours), not the muted placeholder; one per rank, so no two match.
                                        color = AuraWrappedGenreTileColors[genres.indexOf(genre).coerceAtLeast(0) % AuraWrappedGenreTileColors.size],
                                        showInitial = true,
                                        solid = newHomeScale != null,
                                        compact = genreDial,
                                    )
                                }
                                repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
                            }
                        }
                    }
                }
            } }
        }
    }
    if (portada) AuraWrappedTopScrim(listState)
}

/**
 * The hero of Inicio's card: «Tu año en Aura 2026», one line, and «¡Vamos allá!». A fixed gradient, no motion: the three
 * Aura accents.
 * Owner 2026-12-11: never a pale / white card — opaque [AuraPalette.Ground] under the wash so [AuraPalette.OnGround] title
 * and body keep contrast (FlatGround accents alone were washing the Inicio card white).
 */
@Composable
private fun AuraWrappedHero(
    title: String,
    label: String,
    body: String,
    onStart: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val isTvOrCar = rememberIsTvOrCar()
    // Soft wash over a dark plate — not opaque pastels that become a white card under FlatGround.
    val wash = listOf(
        AuraPalette.Violet.copy(alpha = 0.45f),
        AuraPalette.Blue.copy(alpha = 0.35f),
        AuraPalette.Teal.copy(alpha = 0.28f),
    )
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = modifier
            .clip(AuraShapes.Card)
            .background(AuraPalette.Ground)
            .background(Brush.linearGradient(wash))
            .border(1.dp, AuraPalette.SurfaceLine, AuraShapes.Card)
            .padding(horizontal = 20.dp, vertical = 24.dp),
    ) {
        Text(
            text = "$title $label",
            style = AuraType.ScreenTitle,
            color = AuraPalette.OnGround,
            textAlign = TextAlign.Center,
        )
        Text(text = body, style = AuraType.CalloutSubtitle, color = AuraPalette.OnGroundMuted, textAlign = TextAlign.Center)
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .padding(top = 4.dp)
                .tvFocusable(isTvOrCar, AuraShapes.Pill)
                .clip(AuraShapes.Pill)
                .background(AuraPalette.OnGround)
                .auraClickableInternal(onClick = onStart, contentDescription = "$title $label")
                .padding(horizontal = 26.dp, vertical = 12.dp),
        ) {
            Text(
                text = stringResource(R.string.wrapped_hub_start),
                style = AuraType.Chip,
                color = AuraPalette.Ground,
                maxLines = 2,
                overflow = AuraDefaultOverflow,
            )
        }
    }
}

// ── The hub's top (owner 2026-12-12, option «B · Panel de cifras») ─────────────────────────────────────────────────────

/** Covers in the entry card's collage: the first songs of the songs shelf. */
private const val AURA_WRAPPED_COLLAGE = 9

/** The fixed colours of the mock-up the owner chose: the warm entry card, the year, the minutes, the night and the genres. */
private val AuraWrappedWarm = listOf(Color(0xFF8A3B12), Color(0xFFD9480F), Color(0xFFB3125A))
private val AuraWrappedYearInk = arrayOf(0.55f to Color(0xFFFFB347), 0.8f to Color(0xFFFF3D7F), 1f to Color(0xFF9B5CFF))
private val AuraWrappedMinutesFill = listOf(Color(0xFF3A2BD9), Color(0xFF7B2FF7), Color(0xFFD946EF))
private val AuraWrappedPeak = Color(0xFFFFD166)

/** Row 1403: the top genres' tiles, saturated like the genre tiles of Buscar (YouTube Music's stripe colours). */
internal val AuraWrappedGenreTileColors = listOf(
    Color(0xFFE5245E), Color(0xFF8E2DE2), Color(0xFF1E88E5), Color(0xFF00A88F), Color(0xFFF57C00),
    Color(0xFF43A047), Color(0xFFD81B60), Color(0xFF3949AB), Color(0xFF00ACC1), Color(0xFFE53935),
)
private val AuraWrappedNight = listOf(Color(0xFF1E1B4B), Color(0xFF3B2A7A))
private val AuraWrappedEmblemInk = Color(0xFFFFE066)
private val AuraWrappedStartInk = Color(0xFF2A0D10)
private val AuraWrappedGenreInks = listOf(Color(0xFFFF3D7F), Color(0xFF9B5CFF), Color(0xFFFF9F1C), Color(0xFF22D3EE), Color(0xFFF0ABFC))
private val AuraWrappedEntryShape = RoundedCornerShape(24.dp)
private val AuraWrappedTileShape = RoundedCornerShape(20.dp)
private val AURA_WRAPPED_TALL_TILE = 150.dp
private val AURA_WRAPPED_TILE_GAP = 9.dp

/** «Tu año en Aura 2026» / «Tu mes en Aura …», big and bold, the period in the warm gradient; the ✕ sits at its end. */
@Composable
private fun AuraWrappedHubTitle(title: String, label: String) {
    val text = remember(title, label) {
        buildAnnotatedString {
            append(title)
            append(" ")
            withStyle(SpanStyle(brush = Brush.horizontalGradient(*AuraWrappedYearInk))) { append(label) }
        }
    }
    Box(
        contentAlignment = Alignment.CenterStart,
        modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = 14.dp)
            .heightIn(min = AuraSpacing.MinTouchTarget)
            .padding(start = AuraSpacing.Gutter, end = 64.dp),
    ) {
        Text(text = text, style = AuraType.ScreenTitle.copy(fontWeight = FontWeight.Black), color = AuraPalette.OnGround)
    }
}

/**
 * The entry card: «Descubre la banda sonora de tu año.», the top artists' faces and «▶ ¡Vamos allá!» (opens the stories) on
 * a warm gradient, with a tilted collage of the user's [covers] (url, song id) on the right. Static: no motion, no blur.
 */
@Composable
private fun AuraWrappedEntryCard(
    body: String,
    artists: List<ListeningStats.Entry>,
    photos: Map<String, String>,
    covers: List<Pair<String?, String>>,
    onStart: () -> Unit,
    contentDescription: String,
    modifier: Modifier = Modifier,
) {
    val isTvOrCar = rememberIsTvOrCar()
    BoxWithConstraints(
        modifier = modifier
            .heightIn(min = 168.dp)
            .clip(AuraWrappedEntryShape)
            .background(Brush.linearGradient(AuraWrappedWarm)),
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(4.dp),
            modifier = Modifier
                .align(Alignment.TopEnd)
                .offset(x = 14.dp, y = (-10).dp)
                .rotate(-10f),
        ) {
            covers.chunked(3).forEach { row ->
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    row.forEach { (url, id) -> AuraCover(thumbnailUrl = url, size = 52.dp, seed = id, decodeTo = 512) }
                }
            }
        }
        Column(
            modifier = Modifier
                .padding(16.dp)
                // Fresh review: clear of the tilted collage (its left edge ≈ 163 dp from the card's end) on a 360 dp phone.
                .widthIn(max = (maxWidth - 186.dp).coerceIn(120.dp, 180.dp)),
        ) {
            Text(
                text = body,
                style = AuraType.CalloutTitle.copy(fontWeight = FontWeight.Bold),
                color = Color.White,
                maxLines = 3,
                overflow = AuraDefaultOverflow,
            )
            if (artists.isNotEmpty()) {
                Box(Modifier.padding(top = 8.dp)) { AuraWrappedFaces(artists, photos, size = 30.dp) }
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(7.dp),
                modifier = Modifier
                    .padding(top = 10.dp)
                    .tvFocusable(isTvOrCar, AuraShapes.Pill)
                    .clip(AuraShapes.Pill)
                    .background(Color.White)
                    .auraClickableInternal(onClick = onStart, contentDescription = contentDescription)
                    .padding(start = 14.dp, end = 18.dp, top = 9.dp, bottom = 9.dp),
            ) {
                AuraIconGlyph(icon = AuraIcons.Play, contentDescription = null, size = 16.dp, tint = AuraWrappedStartInk)
                Text(
                    text = stringResource(R.string.wrapped_hub_start),
                    style = AuraType.Chip.copy(fontWeight = FontWeight.ExtraBold),
                    color = AuraWrappedStartInk,
                    maxLines = 2,
                    overflow = AuraDefaultOverflow,
                )
            }
        }
    }
}

// ── The hub's top on the phone (row 1129, owner 2026-12-13, option «A · Foto del Nº 1», mock17 `tu-ano.png`) ─────────────

/** The photo's share of the window (mock17: 500 of 780 px), as Inicio's «Tu sonido de hoy» on the phone. */
private const val AURA_WRAPPED_PORTADA_SHARE = 500f / 780f
private val AURA_WRAPPED_PORTADA_COVER = 32.dp
private val AURA_WRAPPED_PORTADA_COVER_GAP = 3.dp

/** The end of the caption kept clear of the tilted collage (3 covers and 2 gaps, turned 10°). */
private val AURA_WRAPPED_PORTADA_ROOM = 118.dp
private val AuraWrappedPortadaYearInk = arrayOf(0.3f to Color(0xFFFFB347), 0.7f to Color(0xFFFF3D7F), 1f to Color(0xFF9B5CFF))
private val AuraWrappedFigureBadge = RoundedCornerShape(12.dp)
private val AURA_WRAPPED_FIGURE_BADGE = 44.dp
private val AURA_WRAPPED_FIGURE_CHART = 96.dp

/** How far the page scrolls before the fade under the status bar is fully there ([AuraWrappedTopScrim]). */
private val AURA_WRAPPED_SCRIM_FADE = 240.dp

/** Row 1512: the share of the hero's height, at its foot, over which its picture fades into the page's ground. */
private const val AURA_WRAPPED_PORTADA_FADE = 0.38f

/**
 * Row 1512: keeps the content opaque down to the last [AURA_WRAPPED_PORTADA_FADE] of its height, then fades it out to nothing
 * (an eased ramp, no line where it starts), so what shows at the foot is whatever is drawn under it. The mask is built once per
 * size and drawn in the hero's own layer: nothing per frame (rule 7).
 */
private fun Modifier.auraWrappedPortadaFootFade(): Modifier = this
    .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
    .drawWithCache {
        val mask = Brush.verticalGradient(
            0f to Color.Black,
            0.25f to Color.Black.copy(alpha = 0.84f),
            0.5f to Color.Black.copy(alpha = 0.5f),
            0.75f to Color.Black.copy(alpha = 0.16f),
            1f to Color.Transparent,
            startY = size.height * (1f - AURA_WRAPPED_PORTADA_FADE),
            endY = size.height,
        )
        onDrawWithContent {
            drawContent()
            drawRect(mask, blendMode = BlendMode.DstIn)
        }
    }

/**
 * The top of the phone's hub: the nº 1 artist's picture ([photos], the one the hub already draws for that artist: its photo or,
 * without one, the cover of its most listened song) from the top edge, fading into the ground as Inicio's «Tu sonido de hoy»;
 * over it «Tu año en Aura» ([eyebrow]), the period big in the warm gradient, [body], the faces, «▶ ¡Vamos allá!» ([onStart]) and
 * the tilted collage of the user's [covers]. With no picture at all, today's violet wash instead. Static: no motion, no blur, and
 * the same requests as the artists shelf, the faces and the songs shelf (nothing more is fetched).
 */
@Composable
private fun AuraWrappedPortada(
    eyebrow: String,
    label: String,
    body: String,
    artists: List<ListeningStats.Entry>,
    photos: Map<String, String>,
    covers: List<Pair<String?, String>>,
    onStart: () -> Unit,
    contentDescription: String,
) {
    val isTvOrCar = rememberIsTvOrCar()
    val heroHeight = (auraWindowInfo().heightDp * AURA_WRAPPED_PORTADA_SHARE).dp
    val top = artists.firstOrNull()
    val photo = top?.let { photos[it.id] }
    val ground = AuraPalette.Ground
    val year = remember(label) {
        buildAnnotatedString { withStyle(SpanStyle(brush = Brush.horizontalGradient(*AuraWrappedPortadaYearInk))) { append(label) } }
    }
    Box(Modifier.fillMaxWidth()) {
        // Row 1512 (owner: «abajo de la portada se ve un corte horrible»): the picture and its fade used to END in a painted
        // AuraPalette.Ground, but since row 1402 the page under the hero is the app's own ground (tone, depth, bloom), which is
        // not that colour: a hard edge. Now the whole backdrop is masked out over the hero's foot, so it ends in the very
        // ground drawn below on any screen height, light or dark.
        Box(
            Modifier
                .matchParentSize()
                .auraWrappedPortadaFootFade(),
        ) {
            if (top != null && photo != null) {
                // Owner 2026-12-22 («la calidad de las portadas»): the photo fills the screen's width, so it is asked at the big
                // headers' size (1200 px, a channel avatar too; Lean mode keeps its shelf's 512 px), not stretched across it; the
                // photo as it is if that size does not load.
                Box(
                    Modifier
                        .matchParentSize()
                        .background(AuraPalette.coverPlaceholder(top.id)),
                ) {
                    val lean = iad1tya.echo.music.utils.rememberLeanMode() || iad1tya.echo.music.utils.rememberPreference(iad1tya.echo.music.constants.DataSaverEnabledKey, false).value
                    AuraStableCoverImage(
                        url = youtubeCoverOrFallback(top.id, if (lean) photo else photo.auraHeroSizedAvatar(1200)),
                        contentScale = ContentScale.Crop,
                        decodeTo = if (lean) 512 else 1200,
                        seed = top.id,
                        modifier = Modifier.fillMaxSize(),
                        fallbackUrl = if (lean) youtubeCoverOrFallback(top.id, null) else photo,
                    )
                }
                // Inicio's ground fade (AuraHomeHero): darker under the status bar, clear in the middle, the ground at the foot.
                val fade = remember(ground) {
                    Brush.verticalGradient(
                        0f to ground.copy(alpha = 0.5f),
                        0.18f to Color.Transparent,
                        0.46f to Color.Transparent,
                        0.66f to ground.copy(alpha = 0.3f),
                        0.84f to ground.copy(alpha = 0.68f),
                        1f to ground,
                    )
                }
                Box(
                    Modifier
                        .matchParentSize()
                        .background(fade),
                )
            } else {
                Box(
                    Modifier
                        .matchParentSize()
                        .background(Brush.verticalGradient(listOf(AuraPalette.Violet.copy(alpha = 0.55f), ground))),
                )
            }
        }
        Column(
            Modifier
                .fillMaxWidth()
                .heightIn(min = heroHeight)
                // Review of row 1129: at a large font the text grows past the photo's top; never under the status bar.
                .statusBarsPadding()
                .padding(horizontal = AuraSpacing.Gutter),
        ) {
            Spacer(Modifier.weight(1f))
            Box(Modifier.fillMaxWidth()) {
                if (covers.isNotEmpty()) {
                    Column(
                        verticalArrangement = Arrangement.spacedBy(AURA_WRAPPED_PORTADA_COVER_GAP),
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .offset(x = 4.dp, y = (-2).dp)
                            .rotate(-10f),
                    ) {
                        covers.chunked(3).forEach { row ->
                            Row(horizontalArrangement = Arrangement.spacedBy(AURA_WRAPPED_PORTADA_COVER_GAP)) {
                                // The songs shelf's own covers (same picture, same size): nothing more is fetched.
                                row.forEach { (url, id) -> AuraCover(thumbnailUrl = url, size = AURA_WRAPPED_PORTADA_COVER, seed = id, decodeTo = 512) }
                            }
                        }
                    }
                }
                Column(Modifier.padding(end = if (covers.isNotEmpty()) AURA_WRAPPED_PORTADA_ROOM else 0.dp)) {
                    Text(
                        text = eyebrow,
                        style = AuraType.RowTitle.copy(fontWeight = FontWeight.SemiBold),
                        color = AuraPalette.OnGround,
                        modifier = Modifier.semantics { heading() },
                    )
                    // «2026» (or «noviembre 2026») as big as the mock-up, smaller before it is cut (large font, a month's name).
                    Text(
                        text = year,
                        style = AuraType.ScreenTitle.copy(fontSize = 66.sp, lineHeight = 1.em, fontWeight = FontWeight.Black, letterSpacing = (-0.045).em),
                        color = AuraPalette.OnGround,
                        maxLines = 1,
                        overflow = AuraDefaultOverflow,
                        autoSize = TextAutoSize.StepBased(minFontSize = 14.sp, maxFontSize = 66.sp),
                        modifier = Modifier.padding(top = 2.dp, bottom = 8.dp),
                    )
                    Text(
                        text = body,
                        style = AuraType.CalloutTitle.copy(fontWeight = FontWeight.Bold),
                        color = Color.White,
                    )
                    if (artists.isNotEmpty()) {
                        Box(Modifier.padding(top = 10.dp)) { AuraWrappedFaces(artists, photos, size = 30.dp) }
                    }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(7.dp),
                        modifier = Modifier
                            .padding(top = 12.dp, bottom = 4.dp)
                            // Review of row 1129: the page's main action answers a 48 dp touch around the 36 dp pill.
                            .minimumInteractiveComponentSize()
                            .tvFocusable(isTvOrCar, AuraShapes.Pill)
                            .clip(AuraShapes.Pill)
                            .background(Color.White)
                            .auraClickableInternal(onClick = onStart, contentDescription = contentDescription)
                            .padding(start = 14.dp, end = 18.dp, top = 9.dp, bottom = 9.dp),
                    ) {
                        AuraIconGlyph(icon = AuraIcons.Play, contentDescription = null, size = 16.dp, tint = AuraWrappedStartInk)
                        Text(
                            text = stringResource(R.string.wrapped_hub_start),
                            style = AuraType.Chip.copy(fontWeight = FontWeight.ExtraBold),
                            color = AuraWrappedStartInk,
                            maxLines = 2,
                            overflow = AuraDefaultOverflow,
                        )
                    }
                }
            }
        }
    }
}

/**
 * The six figures of the phone's hub as rows on the ground between separators (row 1129): a badge, the small capitals, the
 * figure and ›; each row only when [tiles] has it ([WrappedHub.tiles]) and goes where its tile went ([onTile]). Same data as
 * the panel ([AuraWrappedPanel]): «Tus minutos» with the bars, «Tus artistas» with the nº 1's photo, name and time, «Tu
 * personalidad» with its emblem, «Tus géneros» with the nº 1, its share and the bar, «Canciones» and «Álbumes» with their nº 1.
 */
@Composable
private fun AuraWrappedFigureRows(
    tiles: List<WrappedHub.Tile>,
    period: WrappedBuilder.Period,
    cards: List<WrappedBuilder.Card>,
    summary: ListeningStats.Summary,
    photos: Map<String, String>,
    songs: Map<String, Song>,
    onTile: (WrappedHub.Tile) -> Unit,
) {
    val order = listOf(
        WrappedHub.Tile.MINUTES, WrappedHub.Tile.TOP_ARTISTS, WrappedHub.Tile.PERSONALITY,
        WrappedHub.Tile.TOP_GENRES, WrappedHub.Tile.TOP_SONGS, WrappedHub.Tile.TOP_ALBUMS,
    ).filter { it in tiles }
    if (order.isEmpty()) return
    Column(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = AuraSpacing.Gutter)
            .padding(top = 22.dp),
    ) {
        AuraDivider()
        order.forEach { tile ->
            when (tile) {
                WrappedHub.Tile.MINUTES -> AuraWrappedMinutesRow(period, summary) { onTile(tile) }
                WrappedHub.Tile.TOP_ARTISTS -> AuraWrappedArtistRow(summary, photos) { onTile(tile) }
                WrappedHub.Tile.PERSONALITY -> AuraWrappedPersonalityRow(cards) { onTile(tile) }
                WrappedHub.Tile.TOP_GENRES -> AuraWrappedGenresRow(summary) { onTile(tile) }
                WrappedHub.Tile.TOP_SONGS -> AuraWrappedSongsRow(summary, songs) { onTile(tile) }
                WrappedHub.Tile.TOP_ALBUMS -> AuraWrappedAlbumsRow(summary) { onTile(tile) }
            }
            AuraDivider()
        }
    }
}

/**
 * One figure row: the [badge] (44 dp), the [kicker] over the [value], the [chart] beside them (under them with a large font,
 * so neither is squeezed) and ›. The whole row is the button, named [name] as its tile was.
 */
@Composable
private fun AuraWrappedFigureRow(
    name: String,
    kicker: String,
    onClick: () -> Unit,
    badge: @Composable () -> Unit,
    chart: (@Composable () -> Unit)? = null,
    value: @Composable () -> Unit,
) {
    val isTvOrCar = rememberIsTvOrCar()
    val stack = LocalDensity.current.fontScale > 1.3f
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 68.dp)
            .tvFocusable(isTvOrCar, AuraShapes.Highlight, scaleFocused = 1f)
            .auraClickableInternal(onClick = onClick, contentDescription = name)
            .padding(vertical = 11.dp),
    ) {
        Box(contentAlignment = Alignment.Center, modifier = Modifier.size(AURA_WRAPPED_FIGURE_BADGE)) { badge() }
        Column(Modifier.weight(1f)) {
            Text(
                text = kicker,
                style = AuraType.Chip.copy(fontSize = 10.5.sp, lineHeight = 14.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = 1.2.sp),
                color = AuraPalette.OnGround.copy(alpha = 0.6f),
                maxLines = 2,
                overflow = AuraDefaultOverflow,
            )
            Box(Modifier.padding(top = 2.dp)) { value() }
            if (stack && chart != null) Box(Modifier.padding(top = 6.dp)) { chart() }
        }
        if (!stack && chart != null) chart()
        AuraIconGlyph(icon = AuraIcons.ChevronRight, contentDescription = null, size = 16.dp, tint = AuraPalette.OnGroundMuted)
    }
}

/** A figure row's value line (a name, «Pop · 34 %»): bold, up to two lines. */
@Composable
private fun AuraWrappedFigureValue(text: String) {
    Text(
        text = text,
        style = AuraType.RowTitle.copy(fontWeight = FontWeight.ExtraBold),
        color = AuraPalette.OnGround,
        maxLines = 2,
        overflow = AuraDefaultOverflow,
    )
}

/** A 44 dp rounded badge on [fill] with [content] in the middle. */
@Composable
private fun AuraWrappedFigureBadgeBox(fill: Brush, content: @Composable () -> Unit) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(AURA_WRAPPED_FIGURE_BADGE)
            .clip(AuraWrappedFigureBadge)
            .background(fill),
    ) { content() }
}

/** «Tus minutos»: the timer on the minutes' purple, the figure (big) with its unit, and the bars, the top one lit. */
@Composable
private fun AuraWrappedMinutesRow(period: WrappedBuilder.Period, summary: ListeningStats.Summary, onClick: () -> Unit) {
    val minutes = summary.minutes.toInt()
    val text = pluralStringResource(R.plurals.wrapped_minutes, minutes, minutes)
    val parts = remember(text) { StatsFormat.figure(text) { NumberFormat.getIntegerInstance().format(it) } }
    val timeline = remember(period, summary) { WrappedBuilder.timeline(period, summary) }
    val peak = remember(timeline) { timeline.withIndex().maxByOrNull { it.value }?.takeIf { it.value > 0L }?.index ?: -1 }
    AuraWrappedFigureRow(
        name = stringResource(R.string.wrapped_hub_minutes),
        kicker = stringResource(R.string.wrapped_hub_tile_minutes),
        onClick = onClick,
        badge = {
            AuraWrappedFigureBadgeBox(Brush.linearGradient(AuraWrappedMinutesFill)) {
                Icon(painter = painterResource(R.drawable.timer), contentDescription = null, tint = Color.White, modifier = Modifier.size(20.dp))
            }
        },
        chart = if (timeline.isEmpty()) null else ({
            AuraWrappedBars(
                values = timeline,
                highlight = peak,
                accent = AuraWrappedPeak,
                height = 34.dp,
                progress = { 1f },
                modifier = Modifier.width(AURA_WRAPPED_FIGURE_CHART),
            )
        }),
    ) {
        if (parts == null) {
            AuraWrappedFigureValue(text)
        } else {
            val figure = remember(parts) {
                buildAnnotatedString {
                    append(parts.first)
                    if (parts.second.isNotEmpty()) {
                        withStyle(SpanStyle(fontSize = 15.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.sp)) { append(" " + parts.second) }
                    }
                }
            }
            Text(
                text = figure,
                style = AuraType.ScreenTitle.copy(fontSize = 24.sp, lineHeight = 28.sp, fontWeight = FontWeight.Black),
                color = AuraPalette.OnGround,
                maxLines = 2,
                overflow = AuraDefaultOverflow,
            )
        }
    }
}

/** «Tus artistas»: the nº 1's round photo (the artists shelf's request), «Nº 1 · name» and the time. */
@Composable
private fun AuraWrappedArtistRow(summary: ListeningStats.Summary, photos: Map<String, String>, onClick: () -> Unit) {
    val top = summary.topArtists.firstOrNull()
    val numberOne = stringResource(R.string.wrapped_hub_number_one)
    AuraWrappedFigureRow(
        name = stringResource(R.string.wrapped_top_artists),
        kicker = stringResource(R.string.wrapped_hub_tile_artists),
        onClick = onClick,
        badge = {
            if (top != null) {
                Box(
                    Modifier
                        .size(AURA_WRAPPED_FIGURE_BADGE)
                        .clip(CircleShape)
                        .background(AuraPalette.coverPlaceholder(top.id)),
                ) {
                    AuraStableCoverImage(
                        url = youtubeCoverOrFallback(top.id, photos[top.id]),
                        contentScale = ContentScale.Crop,
                        decodeTo = 512,
                        seed = top.id,
                        modifier = Modifier.fillMaxSize(),
                        fallbackUrl = youtubeCoverOrFallback(top.id, null),
                    )
                }
            }
        },
        chart = if (top == null) null else ({
            Text(
                text = StatsFormat.hoursMinutes(top.playTimeMs),
                style = AuraType.RowSubtitle,
                color = AuraPalette.OnGroundMuted,
                maxLines = 1,
                overflow = AuraDefaultOverflow,
            )
        }),
    ) {
        if (top != null) {
            val line = remember(numberOne, top.name) {
                buildAnnotatedString {
                    append("$numberOne · ")
                    withStyle(SpanStyle(fontWeight = FontWeight.ExtraBold)) { append(top.name) }
                }
            }
            Text(
                text = line,
                style = AuraType.RowTitle,
                color = AuraPalette.OnGround,
                maxLines = 2,
                overflow = AuraDefaultOverflow,
            )
        }
    }
}

/** «Tu personalidad»: its emblem (the stories' icon) in the night square, and its name. */
@Composable
private fun AuraWrappedPersonalityRow(cards: List<WrappedBuilder.Card>, onClick: () -> Unit) {
    val personality = remember(cards) { cards.firstNotNullOfOrNull { (it as? WrappedBuilder.Card.PersonalityLine)?.personality } }
    AuraWrappedFigureRow(
        name = stringResource(R.string.wrapped_personality_title),
        kicker = stringResource(R.string.wrapped_hub_tile_personality),
        onClick = onClick,
        badge = {
            AuraWrappedFigureBadgeBox(Brush.linearGradient(AuraWrappedNight)) {
                if (personality != null) {
                    Icon(
                        painter = painterResource(auraPersonalityIcon(personality)),
                        contentDescription = null,
                        tint = AuraWrappedEmblemInk,
                        modifier = Modifier.size(20.dp),
                    )
                }
            }
        },
    ) {
        if (personality != null) AuraWrappedFigureValue(stringResource(auraPersonalityName(personality)))
    }
}

/** «Tus géneros»: the nº 1's covers, «name · N %» (of all the period's listening) and the bar of the top genres. */
@Composable
private fun AuraWrappedGenresRow(summary: ListeningStats.Summary, onClick: () -> Unit) {
    val genres = summary.topGenres.take(WrappedBuilder.CARD_TOP)
    val total = genres.sumOf { it.playTimeMs }.coerceAtLeast(1L)
    val first = summary.topGenres.firstOrNull()
    AuraWrappedFigureRow(
        name = stringResource(R.string.wrapped_top_genres),
        kicker = stringResource(R.string.wrapped_hub_tile_genres),
        onClick = onClick,
        badge = {
            AuraWrappedFigureBadgeBox(SolidColor(AuraSearchSolidFill)) {
                if (first != null) {
                    AuraGenreArt(
                        art = GenreArt.pick(summary.genreCovers[first.key].orEmpty(), null, first.name),
                        size = 24.dp,
                        seed = first.key,
                        shape = CircleShape,
                        decodeTo = 128,
                    )
                }
            }
        },
        chart = if (first == null) null else ({
            Box(Modifier.width(AURA_WRAPPED_FIGURE_CHART)) {
                AuraWrappedSegments(
                    segments = genres.mapIndexed { i, e -> e.playTimeMs.toFloat() / total to AuraWrappedGenreInks[i % AuraWrappedGenreInks.size] },
                    height = 7.dp,
                    progress = { 1f },
                )
            }
        }),
    ) {
        if (first != null) {
            AuraWrappedFigureValue(
                first.name + " · " + stringResource(
                    R.string.wrapped_artist_share_percent,
                    (first.playTimeMs * 100 / summary.playTimeMs.coerceAtLeast(1L)).coerceIn(0L, 100L).toInt(),
                ),
            )
        }
    }
}

/** «Canciones»: the list's cover (its first four covers) and the nº 1 song; opens the list. */
@Composable
private fun AuraWrappedSongsRow(summary: ListeningStats.Summary, songs: Map<String, Song>, onClick: () -> Unit) {
    val top = summary.topSongs.firstOrNull()
    val covers = summary.topSongs.take(4)
    AuraWrappedFigureRow(
        name = stringResource(R.string.wrapped_top_songs),
        kicker = stringResource(R.string.wrapped_hub_tile_songs),
        onClick = onClick,
        badge = {
            Box(
                Modifier
                    .size(AURA_WRAPPED_FIGURE_BADGE)
                    .clip(AuraShapes.Artwork),
            ) {
                if (covers.size == 4) {
                    Column {
                        covers.chunked(2).forEach { pair ->
                            Row { pair.forEach { AuraCover(thumbnailUrl = it.thumbnailUrl, size = AURA_WRAPPED_FIGURE_BADGE / 2, seed = it.id, shape = RectangleShape) } }
                        }
                    }
                } else {
                    covers.firstOrNull()?.let { AuraCover(thumbnailUrl = it.thumbnailUrl, size = AURA_WRAPPED_FIGURE_BADGE, seed = it.id, shape = RectangleShape) }
                }
            }
        },
    ) {
        if (top != null) AuraWrappedFigureValue(songs[top.id]?.song?.title ?: top.name)
    }
}

/** «Álbumes»: the nº 1 album's cover (the albums shelf's request) and its name. */
@Composable
private fun AuraWrappedAlbumsRow(summary: ListeningStats.Summary, onClick: () -> Unit) {
    val top = summary.topAlbums.firstOrNull()
    AuraWrappedFigureRow(
        name = stringResource(R.string.wrapped_top_albums),
        kicker = stringResource(R.string.wrapped_hub_tile_albums),
        onClick = onClick,
        badge = {
            if (top != null) AuraCover(thumbnailUrl = top.thumbnailUrl, size = AURA_WRAPPED_FIGURE_BADGE, seed = top.id, decodeTo = 512)
        },
    ) {
        if (top != null) AuraWrappedFigureValue(top.name)
    }
}

/**
 * Row 1129: the solid fade under the status bar once the phone's hub (or its list) scrolls under it — no blur, nothing per
 * frame: its alpha is read from [listState] while drawing, and it takes no touch.
 */
@Composable
internal fun AuraWrappedTopScrim(listState: LazyListState) {
    val ground = AuraPalette.Ground
    val fadePx = with(LocalDensity.current) { AURA_WRAPPED_SCRIM_FADE.toPx() }
    val fill = remember(ground) { Brush.verticalGradient(0f to ground, 0.45f to ground, 1f to ground.copy(alpha = 0f)) }
    Box(
        Modifier
            .fillMaxWidth()
            .graphicsLayer {
                alpha = if (listState.firstVisibleItemIndex > 0) 1f else (listState.firstVisibleItemScrollOffset / fadePx).coerceIn(0f, 1f)
            }
            .background(fill)
            .windowInsetsPadding(LocalPlayerAwareWindowInsets.current.only(WindowInsetsSides.Top))
            .height(64.dp),
    )
}

/**
 * The shortcuts as a panel of tiles that already show their figure: «Tus minutos» wide with its bars, «Tus artistas» tall
 * with the nº 1, «Tu personalidad» and «Tus géneros» beside it, «Canciones» and «Álbumes» under them. Each tile only when
 * [tiles] has it ([WrappedHub.tiles]); a tap goes where the shortcut always went ([onTile]).
 */
@Composable
private fun AuraWrappedPanel(
    tiles: List<WrappedHub.Tile>,
    period: WrappedBuilder.Period,
    cards: List<WrappedBuilder.Card>,
    summary: ListeningStats.Summary,
    photos: Map<String, String>,
    songs: Map<String, Song>,
    onTile: (WrappedHub.Tile) -> Unit,
    modifier: Modifier = Modifier,
) {
    val gap = AURA_WRAPPED_TILE_GAP
    val artists = WrappedHub.Tile.TOP_ARTISTS in tiles
    val side = listOf(WrappedHub.Tile.PERSONALITY, WrappedHub.Tile.TOP_GENRES).filter { it in tiles }
    val bottom = listOf(WrappedHub.Tile.TOP_SONGS, WrappedHub.Tile.TOP_ALBUMS).filter { it in tiles }
    val small: @Composable (WrappedHub.Tile, Modifier) -> Unit = { tile, mod ->
        when (tile) {
            WrappedHub.Tile.PERSONALITY -> AuraWrappedPersonalityTile(cards, { onTile(tile) }, mod)
            WrappedHub.Tile.TOP_GENRES -> AuraWrappedGenresTile(summary, { onTile(tile) }, mod)
            WrappedHub.Tile.TOP_SONGS -> AuraWrappedSongsTile(summary, songs, { onTile(tile) }, mod)
            WrappedHub.Tile.TOP_ALBUMS -> AuraWrappedAlbumsTile(summary, { onTile(tile) }, mod)
            else -> Unit
        }
    }
    Column(verticalArrangement = Arrangement.spacedBy(gap), modifier = modifier) {
        if (WrappedHub.Tile.MINUTES in tiles) {
            AuraWrappedMinutesTile(period, summary, { onTile(WrappedHub.Tile.MINUTES) }, Modifier.fillMaxWidth())
        }
        if (artists) {
            // The tall tile takes the height of the column beside it (at least [AURA_WRAPPED_TALL_TILE]); it comes first for
            // TalkBack and the remote, and a Box sizes it after the column (matchParentSize).
            Box(Modifier.fillMaxWidth()) {
                Row(horizontalArrangement = Arrangement.spacedBy(gap), modifier = Modifier.matchParentSize()) {
                    AuraWrappedArtistTile(summary, photos, { onTile(WrappedHub.Tile.TOP_ARTISTS) }, Modifier.weight(1f).fillMaxHeight())
                    if (side.isNotEmpty()) Spacer(Modifier.weight(1f))
                }
                Row(horizontalArrangement = Arrangement.spacedBy(gap), modifier = Modifier.fillMaxWidth()) {
                    Spacer(Modifier.weight(1f).heightIn(min = AURA_WRAPPED_TALL_TILE))
                    if (side.isNotEmpty()) {
                        Column(verticalArrangement = Arrangement.spacedBy(gap), modifier = Modifier.weight(1f)) {
                            val min = if (side.size == 1) AURA_WRAPPED_TALL_TILE else (AURA_WRAPPED_TALL_TILE - gap) / 2
                            side.forEach { small(it, Modifier.fillMaxWidth().heightIn(min = min)) }
                        }
                    }
                }
            }
        } else if (side.isNotEmpty()) {
            Row(horizontalArrangement = Arrangement.spacedBy(gap), modifier = Modifier.fillMaxWidth()) {
                side.forEach { small(it, Modifier.weight(1f)) }
            }
        }
        if (bottom.isNotEmpty()) {
            Row(horizontalArrangement = Arrangement.spacedBy(gap), modifier = Modifier.fillMaxWidth()) {
                bottom.forEach { small(it, Modifier.weight(1f)) }
            }
        }
    }
}

/** One tile of the panel: its shape, its fill ([fill], or the app's surface), the remote's ring and the tap. */
@Composable
private fun AuraWrappedPanelTile(
    name: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    fill: Brush? = null,
    content: @Composable BoxScope.() -> Unit,
) {
    val isTvOrCar = rememberIsTvOrCar()
    Box(
        modifier = modifier
            .tvFocusable(isTvOrCar, AuraWrappedTileShape, scaleFocused = 1f)
            .clip(AuraWrappedTileShape)
            .then(if (fill != null) Modifier.background(fill) else Modifier.background(AuraPalette.SurfaceFill))
            .border(1.dp, AuraPalette.SurfaceLine, AuraWrappedTileShape)
            .auraClickableInternal(onClick = onClick, contentDescription = name),
        content = content,
    )
}

/** A tile's small capitals («TUS MINUTOS ›»): the strings are already written in capitals. */
@Composable
private fun AuraWrappedKicker(text: String, color: Color, chevron: Boolean = true) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(
            text = text,
            style = AuraType.Chip.copy(fontSize = 11.sp, lineHeight = 14.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = 1.2.sp),
            color = color,
            maxLines = 1,
            overflow = AuraDefaultOverflow,
            modifier = Modifier.weight(1f, fill = false),
        )
        if (chevron) AuraIconGlyph(icon = AuraIcons.ChevronRight, contentDescription = null, size = 14.dp, tint = color)
    }
}

/** A tile's figure line (a name, «Pop · 34 %»). */
@Composable
private fun AuraWrappedTileValue(text: String, color: Color, modifier: Modifier = Modifier) {
    Text(
        text = text,
        style = AuraType.CalloutTitle.copy(fontWeight = FontWeight.ExtraBold),
        color = color,
        // Fresh review: a long genre / personality name with its figure needs a second line in half the panel.
        maxLines = 2,
        overflow = AuraDefaultOverflow,
        modifier = modifier.padding(top = 4.dp),
    )
}

/** «Tus minutos»: the period's minutes, big, and the bars of [WrappedBuilder.timeline] (months, or days of a month), the top one lit. */
@Composable
private fun AuraWrappedMinutesTile(period: WrappedBuilder.Period, summary: ListeningStats.Summary, onClick: () -> Unit, modifier: Modifier) {
    val minutes = summary.minutes.toInt()
    val text = pluralStringResource(R.plurals.wrapped_minutes, minutes, minutes)
    val parts = remember(text) { StatsFormat.figure(text) { NumberFormat.getIntegerInstance().format(it) } }
    val timeline = remember(period, summary) { WrappedBuilder.timeline(period, summary) }
    val peak = remember(timeline) { timeline.withIndex().maxByOrNull { it.value }?.takeIf { it.value > 0L }?.index ?: -1 }
    AuraWrappedPanelTile(
        name = stringResource(R.string.wrapped_hub_minutes),
        onClick = onClick,
        modifier = modifier.heightIn(min = 84.dp),
        fill = Brush.linearGradient(AuraWrappedMinutesFill),
    ) {
        Row(
            verticalAlignment = Alignment.Bottom,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 13.dp, vertical = 11.dp),
        ) {
            Column(Modifier.weight(1f)) {
                AuraWrappedKicker(stringResource(R.string.wrapped_hub_tile_minutes), Color.White.copy(alpha = 0.8f))
                if (parts == null) {
                    AuraWrappedTileValue(text, Color.White)
                } else {
                    // The figure big and the unit small, wrapping under it when a long number leaves no room.
                    val figure = remember(parts) {
                        buildAnnotatedString {
                            append(parts.first)
                            if (parts.second.isNotEmpty()) {
                                withStyle(SpanStyle(fontSize = 15.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.sp)) { append(" " + parts.second) }
                            }
                        }
                    }
                    Text(
                        text = figure,
                        style = AuraType.ScreenTitle.copy(fontSize = 36.sp, lineHeight = 40.sp, fontWeight = FontWeight.Black),
                        color = Color.White,
                        maxLines = 2,
                        overflow = AuraDefaultOverflow,
                        modifier = Modifier.padding(top = 4.dp),
                    )
                }
            }
            if (timeline.isNotEmpty()) {
                AuraWrappedBars(
                    values = timeline,
                    highlight = peak,
                    accent = AuraWrappedPeak,
                    height = 48.dp,
                    progress = { 1f },
                    modifier = Modifier.width(112.dp),
                )
            }
        }
    }
}

/** «Tus artistas»: the nº 1's photo filling the tile, «Nº 1», the name and the time. */
@Composable
private fun AuraWrappedArtistTile(summary: ListeningStats.Summary, photos: Map<String, String>, onClick: () -> Unit, modifier: Modifier) {
    val top = summary.topArtists.firstOrNull()
    AuraWrappedPanelTile(name = stringResource(R.string.wrapped_top_artists), onClick = onClick, modifier = modifier) {
        if (top != null) {
            // The artist shelf's own request (same picture, same size): nothing more is fetched.
            Box(
                Modifier
                    .matchParentSize()
                    .background(AuraPalette.coverPlaceholder(top.id)),
            ) {
                AuraStableCoverImage(
                    url = youtubeCoverOrFallback(top.id, photos[top.id]),
                    contentScale = ContentScale.Crop,
                    decodeTo = 512,
                    seed = top.id,
                    modifier = Modifier.fillMaxSize(),
                    fallbackUrl = youtubeCoverOrFallback(top.id, null),
                )
            }
            Box(
                Modifier
                    .matchParentSize()
                    .background(Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.35f), Color.Transparent, Color.Black.copy(alpha = 0.72f)))),
            )
        }
        Box(Modifier.padding(horizontal = 13.dp, vertical = 11.dp)) {
            AuraWrappedKicker(stringResource(R.string.wrapped_hub_tile_artists), Color.White.copy(alpha = 0.85f))
        }
        if (top != null) {
            Column(
                Modifier
                    .align(Alignment.BottomStart)
                    .padding(horizontal = 12.dp, vertical = 10.dp),
            ) {
                Text(
                    text = stringResource(R.string.wrapped_hub_number_one),
                    style = AuraType.NavLabel.copy(fontWeight = FontWeight.Bold),
                    color = Color.White.copy(alpha = 0.8f),
                    maxLines = 1,
                    overflow = AuraDefaultOverflow,
                )
                Text(
                    text = top.name,
                    style = AuraType.RowTitle.copy(fontWeight = FontWeight.ExtraBold),
                    color = Color.White,
                    maxLines = 2,
                    overflow = AuraDefaultOverflow,
                )
                Text(
                    text = StatsFormat.hoursMinutes(top.playTimeMs),
                    style = AuraType.RowSubtitle,
                    color = Color.White.copy(alpha = 0.8f),
                    maxLines = 1,
                    overflow = AuraDefaultOverflow,
                )
            }
        }
    }
}

/** «Tu personalidad»: its name with its emblem (the stories' icon). */
@Composable
private fun AuraWrappedPersonalityTile(cards: List<WrappedBuilder.Card>, onClick: () -> Unit, modifier: Modifier) {
    val personality = remember(cards) { cards.firstNotNullOfOrNull { (it as? WrappedBuilder.Card.PersonalityLine)?.personality } }
    AuraWrappedPanelTile(
        name = stringResource(R.string.wrapped_personality_title),
        onClick = onClick,
        modifier = modifier,
        fill = Brush.linearGradient(AuraWrappedNight),
    ) {
        Column(Modifier.padding(horizontal = 13.dp, vertical = 11.dp)) {
            AuraWrappedKicker(stringResource(R.string.wrapped_hub_tile_personality), Color.White.copy(alpha = 0.8f))
            if (personality != null) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 4.dp)) {
                    Icon(
                        painter = painterResource(auraPersonalityIcon(personality)),
                        contentDescription = null,
                        tint = AuraWrappedEmblemInk,
                        modifier = Modifier.size(18.dp),
                    )
                    AuraWrappedTileValue(
                        text = stringResource(auraPersonalityName(personality)),
                        color = Color.White,
                        modifier = Modifier.padding(start = 6.dp).padding(bottom = 4.dp),
                    )
                }
            }
        }
    }
}

/** «Tus géneros»: the nº 1 with its covers and its share of the genres' time, and the bar of the top genres (as their story). */
@Composable
private fun AuraWrappedGenresTile(summary: ListeningStats.Summary, onClick: () -> Unit, modifier: Modifier) {
    val genres = summary.topGenres.take(WrappedBuilder.CARD_TOP)
    val total = genres.sumOf { it.playTimeMs }.coerceAtLeast(1L)
    AuraWrappedPanelTile(name = stringResource(R.string.wrapped_top_genres), onClick = onClick, modifier = modifier) {
        Column(Modifier.padding(horizontal = 13.dp, vertical = 11.dp)) {
            AuraWrappedKicker(stringResource(R.string.wrapped_hub_tile_genres), AuraPalette.OnGroundMuted)
            summary.topGenres.firstOrNull()?.let {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 4.dp)) {
                    AuraGenreArt(
                        art = GenreArt.pick(summary.genreCovers[it.key].orEmpty(), null, it.name),
                        size = 22.dp,
                        seed = it.key,
                        shape = CircleShape,
                        decodeTo = 128,
                    )
                    AuraWrappedTileValue(
                        text = it.name + " · " + stringResource(
                            R.string.wrapped_artist_share_percent,
                            // Fresh review: the share of all the period's listening, as the user reads it.
                            (it.playTimeMs * 100 / summary.playTimeMs.coerceAtLeast(1L)).coerceIn(0L, 100L).toInt(),
                        ),
                        color = AuraPalette.OnGround,
                        modifier = Modifier.padding(start = 6.dp).padding(bottom = 4.dp),
                    )
                }
                Box(Modifier.padding(top = 6.dp)) {
                    AuraWrappedSegments(
                        segments = genres.mapIndexed { i, e -> e.playTimeMs.toFloat() / total to AuraWrappedGenreInks[i % AuraWrappedGenreInks.size] },
                        height = 7.dp,
                        progress = { 1f },
                    )
                }
            }
        }
    }
}

/** «Canciones»: the list's cover (its first four covers, as the songs shelf draws it) and the nº 1 song. */
@Composable
private fun AuraWrappedSongsTile(summary: ListeningStats.Summary, songs: Map<String, Song>, onClick: () -> Unit, modifier: Modifier) {
    val top = summary.topSongs.firstOrNull()
    val covers = summary.topSongs.take(4)
    AuraWrappedPanelTile(name = stringResource(R.string.wrapped_top_songs), onClick = onClick, modifier = modifier.heightIn(min = 76.dp)) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.padding(10.dp),
        ) {
            Box(
                Modifier
                    .size(56.dp)
                    .clip(AuraShapes.Artwork),
            ) {
                if (covers.size == 4) {
                    Column {
                        covers.chunked(2).forEach { pair ->
                            Row { pair.forEach { AuraCover(thumbnailUrl = it.thumbnailUrl, size = 28.dp, seed = it.id, shape = RectangleShape) } }
                        }
                    }
                } else {
                    covers.firstOrNull()?.let { AuraCover(thumbnailUrl = it.thumbnailUrl, size = 56.dp, seed = it.id, shape = RectangleShape) }
                }
            }
            Column(Modifier.weight(1f)) {
                AuraWrappedKicker(stringResource(R.string.wrapped_hub_tile_songs), AuraPalette.OnGroundMuted, chevron = false)
                if (top != null) AuraWrappedTileValue(songs[top.id]?.song?.title ?: top.name, AuraPalette.OnGround)
            }
        }
    }
}

/** «Álbumes»: the nº 1 album's cover and name. */
@Composable
private fun AuraWrappedAlbumsTile(summary: ListeningStats.Summary, onClick: () -> Unit, modifier: Modifier) {
    val top = summary.topAlbums.firstOrNull()
    AuraWrappedPanelTile(name = stringResource(R.string.wrapped_top_albums), onClick = onClick, modifier = modifier.heightIn(min = 76.dp)) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.padding(10.dp),
        ) {
            // The albums shelf's own request (same picture, same size).
            if (top != null) AuraCover(thumbnailUrl = top.thumbnailUrl, size = 56.dp, seed = top.id, decodeTo = 512)
            Column(Modifier.weight(1f)) {
                AuraWrappedKicker(stringResource(R.string.wrapped_hub_tile_albums), AuraPalette.OnGroundMuted, chevron = false)
                if (top != null) AuraWrappedTileValue(top.name, AuraPalette.OnGround)
            }
        }
    }
}

/**
 * Row 1237 (owner 2026-12-14: «En tu año en aura las playlist no se ven con el nuevo diseño»): the ONE cover of a list of «Tu año
 * en Aura» — a genre's list takes its genre's own first cover ([ListeningStats.Summary.genreCovers]), any list its first song's;
 * nothing is fetched. Row 1237 review: [songId] is that song's id when the cover is a song's (row 1003's fallback: its own YouTube picture
 * when the stored one fails, or when it has none).
 */
internal data class AuraWrappedListPicture(val url: String?, val songId: String?) {
    /** The cover's seed: the song's id (so its YouTube picture is the fallback), else the list's [title]. */
    fun seed(title: String): String = songId ?: title
}

/** Row 1237: the list's one picture. Pure, for test. */
internal fun auraWrappedListPicture(entries: List<ListeningStats.Entry>, genreCovers: List<String>? = null): AuraWrappedListPicture {
    genreCovers.orEmpty().firstOrNull { it.isNotBlank() }?.let { return AuraWrappedListPicture(it, null) }
    val first = entries.firstOrNull { !it.thumbnailUrl.isNullOrBlank() } ?: entries.firstOrNull()
    return AuraWrappedListPicture(first?.thumbnailUrl?.takeIf { it.isNotBlank() }, first?.id)
}

/**
 * Row 1237: the frame every list Aura makes wears (row 1002, «A · Pila», Aura's mark), its colour from the list's [title]. Row 1237 review:
 * its picture is a song's, never the list's own, so it is never cut as a YouTube collage ([AuraGeneratedCover.ownArt]). Pure.
 */
internal fun auraWrappedListFrame(title: String): AuraGeneratedCover = auraListCover(AuraCoverOrigin.Aura, title, title).copy(ownArt = false)

/**
 * Row 1237: the cover of a list's page (the phone header and the TV page), nothing written on it (row 1232: the name and its period
 * are the page's title, under it). Row 1237 review: the frame only where every list page's header wears it — with the new design
 * ([auraBitChordChrome]) the clean cover, as a saved list's header (rows 1049/1080); at 512 px, as that header.
 */
@Composable
internal fun AuraWrappedListCover(title: String, cover: AuraWrappedListPicture, size: Dp) {
    val frame = if (auraBitChordChrome()) null else auraWrappedListFrame(title)
    AuraCover(thumbnailUrl = cover.url, size = size, seed = cover.seed(title), decodeTo = 512, generated = frame)
}

/**
 * Row 1207 (owner 2026-12-14, «las listas también: el mismo estilo de todo Aura»): a list of the page's shelves as Aura's shelf
 * card ([AuraCoverCard], the list's whole name as every list shows it). Row 1237: its square is the frame every list Aura makes
 * wears, with the list's one [cover]; the name and its period stay under it, in [title].
 */
@Composable
private fun AuraWrappedListCard(
    title: String,
    subtitle: String,
    cover: AuraWrappedListPicture,
    width: Dp,
    onClick: () -> Unit,
) {
    // Row 1207 review: the focus ring the list cover drew on the car / a d-pad box; the page has no AuraTvFocusScope.
    val isTvOrCar = rememberIsTvOrCar()
    AuraCoverCard(
        title = title,
        modifier = Modifier.tvFocusable(isTvOrCar, AuraShapes.Highlight, scaleFocused = 1f),
        subtitle = subtitle,
        thumbnailUrl = cover.url,
        seed = cover.seed(title),
        width = width,
        onClick = onClick,
        generated = auraWrappedListFrame(title),
        fullTitle = true,
        subtitleLines = 2,
    )
}

// ── Playing the top songs, and their menu ─────────────────────────────────────────────────────────────────────────────

/**
 * Plays the top songs that have a library row, as one list named [title]: from the song tapped (its id), from the top
 * (null), or shuffled. Tapping the song that is already sounding pauses / resumes it, as everywhere else.
 */
@Composable
internal fun rememberAuraWrappedPlay(
    title: String,
    entries: List<ListeningStats.Entry>,
    songs: Map<String, Song>,
): (startId: String?, shuffle: Boolean) -> Unit {
    val playerConnection = LocalPlayerConnection.current
    return { startId, shuffle ->
        val playable = entries.mapNotNull { songs[it.id] }
        val connection = playerConnection
        if (connection != null && playable.isNotEmpty()) {
            if (!shuffle && startId != null && startId == connection.mediaMetadata.value?.id) {
                connection.togglePlayPause()
            } else {
                val start = startId?.let { id -> playable.indexOfFirst { it.id == id } }?.takeIf { it >= 0 } ?: 0
                connection.playQueue(
                    ListQueue(
                        title = title,
                        items = (if (shuffle) playable.shuffled() else playable).map { it.toMediaItem() },
                        startIndex = if (shuffle) 0 else start,
                        startShuffled = shuffle,
                    ),
                )
            }
        }
    }
}

/** Opens the normal song menu (the one of Biblioteca) for a top song. */
@Composable
internal fun rememberAuraWrappedSongMenu(navController: NavController): (Song) -> Unit {
    val menuState = LocalMenuState.current
    val haptic = LocalHapticFeedback.current
    return { song ->
        ActionLog.tap(ActionId.WRAPPED_SONG_MENU)
        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
        menuState.show {
            SongMenu(
                originalSong = song,
                navController = navController,
                onDismiss = menuState::dismiss,
            )
        }
    }
}

// ── Sharing a card ────────────────────────────────────────────────────────────────────────────────────────────────────

/** What a shared card shows: its texts and its artwork (an artist photo is drawn round). */
internal data class AuraWrappedShareSpec(
    val title: String,
    val subtitle: String,
    val lines: List<String>,
    val artUrl: String?,
    val artCircle: Boolean,
)

/**
 * «Compartir como imagen» (the summary card's pill, [pill] = true) and «Compartir esta tarjeta» (the share icon of every
 * story): sends the story as it is on the screen ([shot], row 1225) or, if that cannot be read back, draws [spec] with
 * [WrappedImage], and hands it to the system share sheet. The artwork is the one the card already shows (read through the
 * image cache); the picture is kept in the app's private cache, never in the gallery.
 */
@Composable
internal fun AuraWrappedShareButton(
    spec: AuraWrappedShareSpec,
    pill: Boolean,
    tint: Color = AuraPalette.OnGround,
    pillFill: Color = AuraPalette.Teal,
    pillInk: Color = AuraPalette.OnAccent,
    shot: (suspend () -> Bitmap?)? = null,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val isTvOrCar = rememberIsTvOrCar()
    var sharing by remember { mutableStateOf(false) }
    val footer = stringResource(R.string.app_name_aura) + " " + stringResource(R.string.app_name_hi_res)
    val top = AuraPalette.Violet.toArgb()
    val bottom = AuraPalette.Ground.toArgb()
    val accent = AuraPalette.Teal.toArgb()
    val share: () -> Unit = {
        ActionLog.tap(ActionId.WRAPPED_SHARE)
        sharing = true
        scope.launch {
            try {
                // Row 1225: the story as it is on the screen; the text picture only if that could not be read back.
                val shown = try {
                    shot?.invoke()
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    null
                }
                val image = shown ?: run {
                    val art = spec.artUrl?.let { auraWrappedLoadArt(context, it) }
                    WrappedImage.render(spec.title, spec.subtitle, spec.lines, footer, top, bottom, accent, art, spec.artCircle)
                }
                val uri = withContext(Dispatchers.IO) {
                    WrappedImage.saveForShare(context, image)
                }
                val intent = Intent(Intent.ACTION_SEND).apply {
                    type = "image/png"
                    putExtra(Intent.EXTRA_STREAM, uri)
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
                context.startActivity(Intent.createChooser(intent, context.getString(R.string.wrapped_share_chooser)))
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Toast.makeText(context, context.getString(R.string.wrapped_share_failed), Toast.LENGTH_SHORT).show()
            } finally {
                sharing = false
            }
        }
    }
    if (!pill) {
        AuraIconButton(
            icon = AuraIcons.Share,
            contentDescription = stringResource(R.string.wrapped_story_share),
            onClick = share,
            tint = tint,
            enabled = !sharing,
            modifier = Modifier.tvFocusable(isTvOrCar, CircleShape),
        )
        return
    }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier
            .padding(top = 12.dp)
            .clip(AuraShapes.Pill)
            .background(pillFill)
            .tvFocusable(isTvOrCar, AuraShapes.Pill)
            .auraClickableInternal(enabled = !sharing, onClick = share)
            .padding(horizontal = 18.dp, vertical = 12.dp),
    ) {
        Icon(
            painter = painterResource(R.drawable.share),
            contentDescription = null,
            tint = pillInk,
            modifier = Modifier.size(18.dp),
        )
        Text(
            text = stringResource(R.string.wrapped_share),
            style = AuraType.Chip,
            color = pillInk,
            maxLines = 1,
            overflow = AuraDefaultOverflow,
        )
    }
}

/**
 * The request [AuraStableCoverImage] makes for the card's 512 px artwork (the hero cover and the backdrop both decode to 512):
 * the same upgraded ytimg URL and the same size bucket, so the share reads the image the screen already cached, at its quality.
 */
internal fun auraWrappedShareArtRequest(url: String): String = upgradeAuraYoutubeCover(url).resize(512, 512)

/** The card's artwork as a bitmap for the shared picture (from the image cache when the screen already drew it), or null. */
private suspend fun auraWrappedLoadArt(context: Context, url: String): Bitmap? = withContext(Dispatchers.IO) {
    try {
        val request = ImageRequest.Builder(context)
            .data(auraWrappedShareArtRequest(url))
            .size(512, 512)
            .allowHardware(false)
            .build()
        context.imageLoader.execute(request).image?.toBitmap()
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        null
    }
}

// ── Inicio: the December / early-January card ─────────────────────────────────────────────────────────────────────

/**
 * The «Tu año en Aura» card of Inicio: only in December and the first days of January ([WrappedBuilder.homeCardYear]),
 * only when that year has enough listens for a summary (the screen's own [WrappedBuilder.hasEnough]), and gone for that
 * year once the user hides it (the year is kept in [WrappedHomeDismissedYearKey]; next December it comes back). One
 * COUNT and one SUM on the local database when Inicio opens in those weeks; nothing at all the rest of the year.
 * [banner] draws it in another shell's own look (the TV Inicio, registry row 963) with this card's rule and actions:
 * (modifier, year, «¡Vamos allá!», hide). Without it, the phone's hero.
 */
@Composable
internal fun AuraWrappedHomeCard(
    navController: NavController,
    modifier: Modifier = Modifier,
    banner: (@Composable (Modifier, String, () -> Unit, () -> Unit) -> Unit)? = null,
    /** Row 1107 / 1123 (owner 2026-12-13, Inicio «B · Portada y negro», phone): the colour card of figures ([AuraWrappedHomePanel]). */
    panel: Boolean = false,
) {
    var dismissedYear by rememberPreference(WrappedHomeDismissedYearKey, 0)
    val today = remember { LocalDate.now() }
    val year = WrappedBuilder.homeCardYear(today, dismissedYear.takeIf { it != 0 }) ?: return
    val database = LocalDatabase.current
    val enough by produceState(initialValue = false, year) {
        val range = ListeningStats.year(year)
        value = withContext(Dispatchers.IO) {
            runCatching {
                val plays = database.statsPlayCountInRange(range.startStored, range.endStored)
                plays >= WrappedBuilder.MIN_PLAYS &&
                    WrappedBuilder.hasEnough(plays, database.statsPlayTimeInRange(range.startStored, range.endStored) / 60_000L)
            }.getOrDefault(false)
        }
    }
    if (!enough) return
    val yearText = WrappedBuilder.yearArg(year)
    val onStart: () -> Unit = {
        ActionLog.tap(ActionId.HOME_WRAPPED_OPEN)
        navController.currentBackStackEntry?.savedStateHandle?.set(AURA_WRAPPED_OPEN_STORIES, true)
        navController.navigateOnce("wrapped/$yearText")
    }
    val onDismiss: () -> Unit = {
        ActionLog.tap(ActionId.HOME_WRAPPED_DISMISS)
        dismissedYear = year
    }
    if (banner != null) {
        banner(modifier, yearText, onStart, onDismiss)
        return
    }
    if (panel) {
        AuraWrappedHomePanel(year = year, yearText = yearText, onStart = onStart, onDismiss = onDismiss, modifier = modifier)
        return
    }
    val isTvOrCar = rememberIsTvOrCar()
    // Owner 2026-12-03 («el apartado de wrapped no lo veo… que lo muestre así como lo muestra Spotify»): the hub's own big hero
    // («Tu año en Aura <año>», «Descubre la banda sonora de tu año.», «¡Vamos allá!») instead of a small shortcut card, with the
    // hide button over its corner.
    Box(modifier = modifier.fillMaxWidth()) {
        AuraWrappedHero(
            title = stringResource(R.string.wrapped_year_title),
            label = yearText,
            body = stringResource(R.string.wrapped_hub_hero_body_year),
            onStart = onStart,
            modifier = Modifier.fillMaxWidth(),
        )
        AuraIconButton(
            icon = Icons.Rounded.Close,
            contentDescription = stringResource(R.string.wrapped_home_dismiss),
            onClick = onDismiss,
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(6.dp)
                .tvFocusable(isTvOrCar, CircleShape),
        )
    }
}

/**
 * Row 1107: the year's figures Inicio's panel shows — the minutes, how many artists, the top genre and the personality — from
 * the hub's own summary ([wrappedSummary]); null = the summary does not have it (never a made-up figure).
 */
private class AuraWrappedHomeFigures(
    val minutes: Long?,
    val artists: Int?,
    val genre: String?,
    val personality: WrappedBuilder.Personality?,
)

/** The last figures read, with their year and that year's listen count: read again only once a listen was added. */
private class AuraWrappedHomeFiguresEntry(val year: Int, val plays: Int, val figures: AuraWrappedHomeFigures)

@Volatile
private var auraWrappedHomeFiguresCache: AuraWrappedHomeFiguresEntry? = null

/**
 * One COUNT on the phone's history and, only when it changed since the last read, the hub's summary of [year] (local database
 * and the genres the phone already knows; nothing goes out). Off the main thread; a failure gives figures with nothing in them.
 */
private suspend fun auraWrappedHomeFigures(context: Context, database: MusicDatabase, year: Int): AuraWrappedHomeFigures =
    withContext(Dispatchers.IO) {
        try {
            val range = ListeningStats.year(year)
            val plays = database.statsPlayCountInRange(range.startStored, range.endStored)
            auraWrappedHomeFiguresCache?.takeIf { it.year == year && it.plays == plays }?.figures ?: run {
                val summary = wrappedSummary(context, database, range)
                AuraWrappedHomeFigures(
                    minutes = summary.minutes.takeIf { it > 0L },
                    artists = summary.artists.takeIf { it > 0 },
                    genre = summary.topGenres.firstOrNull()?.name,
                    personality = if (WrappedBuilder.hasEnough(summary)) WrappedBuilder.personality(summary) else null,
                ).also { auraWrappedHomeFiguresCache = AuraWrappedHomeFiguresEntry(year, plays, it) }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            AuraWrappedHomeFigures(null, null, null, null)
        }
    }

/** The card's fixed colour (mock16 «B · Portada y negro»: violet → magenta → orange), never a pale card on any ground. */
private val AuraWrappedHomeCardFill = Brush.linearGradient(
    0f to Color(0xFF5B2BD9),
    0.55f to Color(0xFFB0338C),
    1f to Color(0xFFFF7A3D),
)
private val AuraWrappedHomeCardShape = RoundedCornerShape(22.dp)

/**
 * Row 1123 (owner 2026-12-13, Inicio «B · Portada y negro», phone): «Tu año en Aura» as a colour card — «TU AÑO EN AURA», the year
 * big, the round glass ✕ ([onDismiss], the card's own; the floating controls' glass, [auraTopControlGlass]), the minutes, the
 * artists, the top genre and the personality two by two (each only when the summary has it) and the white «¡Vamos allá!»
 * ([onStart], the card's own). Drawn once the figures are read (one local read; later ones from the cache), so it never jumps.
 * Static: no motion, no blur.
 */
@Composable
private fun AuraWrappedHomePanel(year: Int, yearText: String, onStart: () -> Unit, onDismiss: () -> Unit, modifier: Modifier) {
    val context = LocalContext.current
    val database = LocalDatabase.current
    val isTvOrCar = rememberIsTvOrCar()
    val figures = produceState<AuraWrappedHomeFigures?>(
        initialValue = auraWrappedHomeFiguresCache?.takeIf { it.year == year }?.figures,
        year,
    ) {
        value = auraWrappedHomeFigures(context, database, year)
    }.value ?: return
    val title = stringResource(R.string.wrapped_year_title)
    // Each figure with its caption (null: a counted text, split by [AuraWrappedHomeFigure]); only those the summary has.
    val cells = buildList<Pair<String, String?>> {
        figures.minutes?.let { minutes -> add(pluralStringResource(R.plurals.wrapped_minutes, minutes.toInt(), minutes.toInt()) to null) }
        figures.artists?.let { artists -> add(pluralStringResource(R.plurals.n_artist, artists, artists) to null) }
        figures.genre?.let { add(it to stringResource(R.string.home_wrapped_genre)) }
        figures.personality?.let { add(stringResource(auraPersonalityName(it)) to stringResource(R.string.home_wrapped_personality)) }
    }
    Column(
        modifier = modifier
            .padding(top = 16.dp)
            .fillMaxWidth()
            .clip(AuraWrappedHomeCardShape)
            .background(AuraWrappedHomeCardFill)
            .padding(start = 14.dp, end = 6.dp, top = 6.dp, bottom = 12.dp),
    ) {
        Row {
            Column(Modifier.weight(1f).padding(top = 8.dp)) {
                Box(Modifier.semantics { heading() }) {
                    AuraWrappedKicker(text = title.uppercase(Locale.ROOT), color = Color.White.copy(alpha = 0.85f), chevron = false)
                }
                Text(
                    text = yearText,
                    style = AuraType.ScreenTitle.copy(fontSize = 48.sp, lineHeight = 1.em, fontWeight = FontWeight.Black, letterSpacing = (-0.04).em),
                    color = Color.White,
                    maxLines = 1,
                    overflow = AuraDefaultOverflow,
                    modifier = Modifier.padding(top = 2.dp, bottom = 8.dp),
                )
            }
            Box(contentAlignment = Alignment.Center) {
                Box(Modifier.size(AuraTopControlSize).auraTopControlGlass(CircleShape))
                AuraIconButton(
                    icon = Icons.Rounded.Close,
                    contentDescription = stringResource(R.string.wrapped_home_dismiss),
                    onClick = onDismiss,
                    size = 18.dp,
                    modifier = Modifier.tvFocusable(isTvOrCar, CircleShape),
                )
            }
        }
        Column(Modifier.padding(end = 8.dp)) {
            cells.chunked(2).forEach { pair ->
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth().padding(bottom = 6.dp)) {
                    pair.forEach { (text, caption) ->
                        Box(Modifier.weight(1f)) { AuraWrappedHomeFigure(text, caption) }
                    }
                    if (pair.size == 1) Spacer(Modifier.weight(1f))
                }
            }
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .padding(top = 4.dp)
                    .fillMaxWidth()
                    .heightIn(min = AuraSpacing.MinTouchTarget)
                    .tvFocusable(isTvOrCar, AuraShapes.Pill)
                    .clip(AuraShapes.Pill)
                    .background(Color.White)
                    .auraClickableInternal(onClick = onStart, contentDescription = "$title $yearText")
                    .padding(horizontal = 16.dp, vertical = 8.dp),
            ) {
                Text(
                    text = stringResource(R.string.wrapped_hub_start),
                    style = AuraType.RowTitle.copy(fontWeight = FontWeight.ExtraBold),
                    color = AuraWrappedStartInk,
                    textAlign = TextAlign.Center,
                    maxLines = 2,
                    overflow = AuraDefaultOverflow,
                )
            }
        }
    }
}

/**
 * One figure of [AuraWrappedHomePanel] on one line, the figure bold and its [caption] small after it; without a caption, a
 * counted text («9.778 minutos») is split into its figure and its words ([StatsFormat.figure], as the hub's minutes). White on
 * the card; one text for TalkBack.
 */
@Composable
private fun AuraWrappedHomeFigure(text: String, caption: String? = null) {
    val parts = remember(text, caption) {
        if (caption != null) text to caption
        else StatsFormat.figure(text) { NumberFormat.getIntegerInstance().format(it) } ?: (text to null)
    }
    val line = remember(parts) {
        buildAnnotatedString {
            withStyle(SpanStyle(fontWeight = FontWeight.ExtraBold)) { append(parts.first) }
            parts.second?.takeIf { it.isNotBlank() }?.let {
                append(" ")
                withStyle(SpanStyle(fontSize = 12.sp, color = Color.White.copy(alpha = 0.85f))) { append(it) }
            }
        }
    }
    Text(
        text = line,
        style = AuraType.RowTitle.copy(fontSize = 15.sp),
        color = Color.White,
        maxLines = 2,
        overflow = AuraDefaultOverflow,
    )
}

/**
 * The two doors of Estadísticas: this year's summary and this month's ([WrappedBuilder.wrappedYear] / [wrappedMonth]).
 * [wide] (row 1119, Estadísticas «B · Panel de cifras» on a phone): the same two doors as two wide buttons with their icon.
 */
@Composable
internal fun AuraStatsWrappedEntries(navController: NavController, modifier: Modifier = Modifier, wide: Boolean = false) {
    val isTvOrCar = rememberIsTvOrCar()
    val today = remember { LocalDate.now() }
    val year = WrappedBuilder.yearArg(WrappedBuilder.wrappedYear(today))
    val month = WrappedBuilder.monthArg(WrappedBuilder.wrappedMonth(today))
    if (wide) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = modifier
                .fillMaxWidth()
                .padding(horizontal = AuraSpacing.Gutter)
                .padding(top = 10.dp),
        ) {
            AuraStatsWrappedWideButton(
                icon = Icons.Rounded.StarBorder,
                text = stringResource(R.string.wrapped_year_title) + " " + year,
                onClick = {
                    ActionLog.tap(ActionId.STATS_WRAPPED_YEAR)
                    navController.navigateOnce("wrapped/$year")
                },
                modifier = Modifier.weight(1f),
            )
            AuraStatsWrappedWideButton(
                icon = Icons.Rounded.DateRange,
                text = stringResource(R.string.wrapped_month_title),
                onClick = {
                    ActionLog.tap(ActionId.STATS_WRAPPED_MONTH)
                    navController.navigateOnce("wrapped/$month")
                },
                modifier = Modifier.weight(1f),
            )
        }
        return
    }
    Row(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = AuraSpacing.Gutter)
            .padding(top = 14.dp),
    ) {
        AuraChip(
            text = stringResource(R.string.wrapped_year_title) + " " + year,
            selected = false,
            onClick = {
                ActionLog.tap(ActionId.STATS_WRAPPED_YEAR)
                navController.navigateOnce("wrapped/$year")
            },
            modifier = Modifier.tvFocusable(isTvOrCar, AuraShapes.Pill, scaleFocused = 1f),
        )
        AuraChip(
            text = stringResource(R.string.wrapped_month_title),
            selected = false,
            onClick = {
                ActionLog.tap(ActionId.STATS_WRAPPED_MONTH)
                navController.navigateOnce("wrapped/$month")
            },
            modifier = Modifier.tvFocusable(isTvOrCar, AuraShapes.Pill, scaleFocused = 1f),
        )
    }
}

/** Row 1119: one of the two wide doors of Estadísticas «B · Panel de cifras» — a solid pill (no glass), its icon and its words. */
@Composable
private fun AuraStatsWrappedWideButton(
    icon: ImageVector,
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
        modifier = modifier
            .heightIn(min = AuraSpacing.MinTouchTarget)
            .clip(AuraShapes.Pill)
            .background(AuraPalette.OnGround.copy(alpha = 0.12f))
            .auraClickableInternal(onClick = onClick, contentDescription = text)
            .padding(horizontal = 12.dp, vertical = 8.dp),
    ) {
        AuraIconGlyph(icon = icon, contentDescription = null, size = 16.dp, tint = AuraPalette.OnGround)
        // Large fonts: the words wrap to a second line instead of being cut.
        Text(
            text = text,
            style = AuraType.Chip.copy(fontWeight = FontWeight.Bold),
            color = AuraPalette.OnGround,
            textAlign = TextAlign.Center,
            maxLines = 3,
            overflow = AuraDefaultOverflow,
            modifier = Modifier.weight(1f, fill = false),
        )
    }
}
