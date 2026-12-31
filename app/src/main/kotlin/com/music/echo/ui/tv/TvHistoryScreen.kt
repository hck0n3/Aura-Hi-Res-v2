package iad1tya.echo.music.ui.tv

import iad1tya.echo.music.utils.searchRouteArg
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import iad1tya.echo.music.ui.utils.tvFocusable
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.navigation.NavController
import com.music.innertube.utils.parseCookieString
import iad1tya.echo.music.LocalDatabase
import iad1tya.echo.music.LocalPlayerConnection
import iad1tya.echo.music.R
import iad1tya.echo.music.constants.HistorySource
import iad1tya.echo.music.constants.InnerTubeCookieKey
import iad1tya.echo.music.db.entities.RecognitionHistory
import iad1tya.echo.music.extensions.toMediaItem
import iad1tya.echo.music.models.toMediaMetadata
import iad1tya.echo.music.playback.queues.ListQueue
import iad1tya.echo.music.playback.queues.YouTubeQueue
import iad1tya.echo.music.ui.component.DefaultDialog
import iad1tya.echo.music.ui.component.LocalMenuState
import iad1tya.echo.music.ui.menu.SongMenu
import iad1tya.echo.music.ui.menu.YouTubeSongMenu
import iad1tya.echo.music.ui.newui.AuraIcons
import iad1tya.echo.music.utils.ActionId
import iad1tya.echo.music.utils.ActionLog
import iad1tya.echo.music.utils.rememberPreference
import iad1tya.echo.music.viewmodels.DateAgo
import iad1tya.echo.music.viewmodels.HistoryViewModel
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/** A title inside the right list of a TV list page (a date, a season…), on the rows' own margin. */
@Composable
internal fun TvPageListTitle(text: String) {
    Text(
        text = text,
        style = TvType.Shelf,
        color = TvColors.OnGround,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier.padding(start = 10.dp, end = 10.dp, top = 12.dp, bottom = 4.dp),
    )
}

/** The full Historial (search, selection and its menu), opened from «Gestionar» of the TV page. */
internal const val TV_HISTORY_MANAGE_ROUTE = "tv_history_manage"

/** The full «Historial de reconocimiento» (search, clear all), opened from «Gestionar» of the TV page. */
internal const val TV_RECOGNITION_HISTORY_MANAGE_ROUTE = "tv_recognition_history_manage"

/**
 * «Historial» on the TV (route `history`): the TV list page (the history glyph, the title, the shuffle the phone's floating button
 * plays, «Gestionar»; on the right the Local / Remoto chips, the date titles and the songs). Same [HistoryViewModel], queues and
 * menus as the phone page; its search and its selection stay on the full page behind «Gestionar».
 */
@Composable
internal fun TvHistoryScreen(
    navController: NavController,
    viewModel: HistoryViewModel = hiltViewModel(),
) {
    val context = LocalContext.current
    val menuState = LocalMenuState.current
    val playerConnection = LocalPlayerConnection.current ?: return
    val scope = rememberCoroutineScope()
    val mediaMetadata by playerConnection.mediaMetadata.collectAsState()
    val memory = rememberTvFocusMemory()

    val historySource by viewModel.historySource.collectAsState()
    val historyPage by viewModel.historyPage.collectAsState()
    val events by viewModel.events.collectAsState()
    val innerTubeCookie by rememberPreference(InnerTubeCookieKey, "")
    val isLoggedIn = remember(innerTubeCookie) { "SAPISID" in parseCookieString(innerTubeCookie) }
    val remote = historySource == HistorySource.REMOTE && isLoggedIn

    fun dateAgoToString(dateAgo: DateAgo): String = when (dateAgo) {
        DateAgo.Today -> context.getString(R.string.today)
        DateAgo.Yesterday -> context.getString(R.string.yesterday)
        DateAgo.ThisWeek -> context.getString(R.string.this_week)
        DateAgo.LastWeek -> context.getString(R.string.last_week)
        is DateAgo.Other -> dateAgo.date.format(DateTimeFormatter.ofPattern("yyyy/MM"))
    }

    val remoteSections = historyPage?.sections.orEmpty()
    val allEvents = remember(events) { events.values.flatten() }
    val count = if (remote) remoteSections.sumOf { it.songs.size } else allEvents.size
    val canShuffle = count > 0
    val cover = if (remote) remoteSections.firstOrNull()?.songs?.firstOrNull()?.thumbnail else allEvents.firstOrNull()?.song?.song?.thumbnailUrl
    memory.RestoreFocus(ready = true)

    val sourceChips = if (isLoggedIn) {
        listOf(HistorySource.LOCAL to stringResource(R.string.local_history), HistorySource.REMOTE to stringResource(R.string.remote_history))
    } else {
        listOf(HistorySource.LOCAL to stringResource(R.string.local_history))
    }

    TvCollectionLayout(
        coverUrl = cover,
        seed = "history",
        title = stringResource(R.string.history),
        artistName = null,
        artistAvatar = null,
        onArtistClick = null,
        meta = pluralStringResource(R.plurals.n_song, count, count),
        backdropUrl = cover,
        memory = memory,
        cover = { size -> TvIconPlate(icon = AuraIcons.History, size = size, shape = TvShapes.Card) },
        actions = {
            if (canShuffle) {
                // The phone page's one action button (its floating shuffle), as the big button of the TV page.
                TvPlayButton(
                    playing = false,
                    contentDescription = stringResource(R.string.shuffle),
                    playIcon = AuraIcons.Shuffle,
                    pauseIcon = AuraIcons.Shuffle,
                    modifier = Modifier.focusRequester(memory.fallback),
                    place = memory.play,
                    onClick = {
                        ActionLog.tap(ActionId.HISTORY_SHUFFLE)
                        val items = if (remote) remoteSections.flatMap { it.songs }.map { it.toMediaItem() } else allEvents.map { it.song.toMediaItem() }
                        if (items.isNotEmpty()) {
                            playerConnection.playQueue(ListQueue(title = context.getString(R.string.history), items = items.shuffled()))
                        }
                    },
                )
            }
            TvPillButton(
                text = stringResource(R.string.tv_library_manage),
                modifier = if (canShuffle) Modifier else Modifier.focusRequester(memory.fallback),
                onClick = { ActionLog.tap(ActionId.TV_COL_MANAGE); navController.navigate(TV_HISTORY_MANAGE_ROUTE) },
            )
        },
        content = {
            item(key = "tv_history_chips") {
                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                    modifier = Modifier.focusRestorer(),
                ) {
                    items(sourceChips, key = { it.first.name }) { (source, label) ->
                        TvChip(
                            text = label,
                            selected = historySource == source,
                            onClick = {
                                ActionLog.tap(ActionId.HISTORY_SOURCE)
                                viewModel.historySource.value = source
                                if (source == HistorySource.REMOTE) viewModel.fetchRemoteHistory()
                            },
                        )
                    }
                }
            }
            if (remote) {
                // Keyed by the section's place too: two sections with the same title never crash the list.
                remoteSections.forEachIndexed { sectionIndex, section ->
                    item(key = "tv_history_remote_title_$sectionIndex") {
                        TvPageListTitle(section.title)
                    }
                    itemsIndexed(section.songs, key = { index, song -> "${sectionIndex}_${song.id}_$index" }) { index, song ->
                        val rowKey = "${sectionIndex}_${song.id}_$index"
                        TvTrackRow(
                            title = song.title,
                            subtitle = song.artists.joinToString { it.name },
                            thumbnailUrl = song.thumbnail,
                            seed = song.id,
                            saved = false,
                            active = song.id == mediaMetadata?.id,
                            explicit = song.explicit,
                            modifier = Modifier.tvRemembered(memory, rowKey).tvFirstSong(memory.music, sectionIndex == 0 && index == 0),
                            onClick = {
                                ActionLog.tap(ActionId.HISTORY_REMOTE_SONG)
                                memory.key = rowKey
                                if (tvPicksVideo(song.isVideoSong, song.id)) {
                                    tvPlayVideo(scope, playerConnection, song.id) {
                                        playerConnection.playQueue(YouTubeQueue.radio(song.toMediaMetadata()))
                                    }
                                } else if (song.id == mediaMetadata?.id) {
                                    playerConnection.togglePlayPause()
                                } else {
                                    playerConnection.playQueue(YouTubeQueue.radio(song.toMediaMetadata()))
                                }
                            },
                            onLongClick = {
                                ActionLog.tap(ActionId.HISTORY_REMOTE_SONG_LONG)
                                memory.key = rowKey
                                menuState.show {
                                    YouTubeSongMenu(
                                        song = song,
                                        navController = navController,
                                        onDismiss = menuState::dismiss,
                                        onHistoryRemoved = { viewModel.fetchRemoteHistory() },
                                    )
                                }
                            },
                        )
                    }
                }
            } else {
                events.forEach { (dateAgo, dateEvents) ->
                    item(key = "tv_history_title_$dateAgo") {
                        TvPageListTitle(dateAgoToString(dateAgo))
                    }
                    itemsIndexed(dateEvents, key = { index, event -> "${dateAgo}_${event.event.id}_$index" }) { index, event ->
                        val rowKey = "${dateAgo}_${event.event.id}_$index"
                        TvTrackRow(
                            title = event.song.song.title,
                            subtitle = event.song.artists.joinToString { it.name },
                            thumbnailUrl = event.song.song.thumbnailUrl,
                            seed = event.song.id,
                            saved = event.song.song.liked,
                            active = event.song.id == mediaMetadata?.id,
                            explicit = event.song.song.explicit,
                            modifier = Modifier.tvRemembered(memory, rowKey).tvFirstSong(memory.music, index == 0 && dateAgo == events.keys.first()),
                            onClick = {
                                ActionLog.tap(ActionId.HISTORY_SONG)
                                memory.key = rowKey
                                val playDay = {
                                    playerConnection.playQueue(
                                        ListQueue(
                                            title = dateAgoToString(dateAgo),
                                            items = dateEvents.map { it.song.toMediaItem() },
                                            startIndex = index,
                                        ),
                                    )
                                }
                                if (tvPicksVideo(event.song.song.isVideo, event.song.id)) {
                                    tvPlayVideo(scope, playerConnection, event.song.id, playDay)
                                } else if (event.song.id == mediaMetadata?.id) {
                                    playerConnection.togglePlayPause()
                                } else {
                                    playDay()
                                }
                            },
                            onLongClick = {
                                ActionLog.tap(ActionId.HISTORY_SONG_SELECT)
                                memory.key = rowKey
                                menuState.show {
                                    SongMenu(
                                        originalSong = event.song,
                                        event = event.event,
                                        navController = navController,
                                        onDismiss = menuState::dismiss,
                                    )
                                }
                            },
                        )
                    }
                }
            }
        },
    )
}

/**
 * «Historial de reconocimiento» on the TV (route `recognition_history`, from the recognition window): the TV list page with the
 * entries under the same date titles as the phone; OK searches the song (the phone row's tap), the long press asks to delete it
 * (the phone row's bin). Search and «Borrar todo» stay on the full page behind «Gestionar».
 */
@Composable
internal fun TvRecognitionHistoryScreen(navController: NavController) {
    val database = LocalDatabase.current
    val scope = rememberCoroutineScope()
    val memory = rememberTvFocusMemory()
    val historyItems by database.recognitionHistory().collectAsState(initial = null)
    var itemToDelete by remember { mutableStateOf<RecognitionHistory?>(null) }
    val items = historyItems.orEmpty()

    val todayLabel = stringResource(R.string.today)
    val yesterdayLabel = stringResource(R.string.yesterday)
    val thisWeekLabel = stringResource(R.string.this_week)
    val groupedItems = remember(items, todayLabel, yesterdayLabel, thisWeekLabel) {
        val today = LocalDate.now()
        items.groupBy { item ->
            val date = item.recognizedAt.toLocalDate()
            when {
                date == today -> todayLabel
                date == today.minusDays(1) -> yesterdayLabel
                date >= today.minusDays(7) -> thisWeekLabel
                else -> item.recognizedAt.format(DateTimeFormatter.ofPattern("MMMM yyyy"))
            }
        }
    }
    memory.RestoreFocus(ready = historyItems != null)

    itemToDelete?.let { item ->
        DefaultDialog(
            onDismiss = { itemToDelete = null },
            icon = { Icon(painter = painterResource(R.drawable.delete), contentDescription = null) },
            title = { Text(stringResource(R.string.delete)) },
            buttons = {
                // T18: the remote's ring on the TV window's buttons, as the shared dialogs' (ActionPromptDialog).
                val tvOrCar = iad1tya.echo.music.ui.utils.rememberIsTvOrCar()
                TextButton(
                    onClick = { ActionLog.tap(ActionId.RECHIST_DELETE_CANCEL); itemToDelete = null },
                    modifier = Modifier.tvFocusable(tvOrCar, scaleFocused = 1f),
                ) {
                    Text(stringResource(R.string.cancel))
                }
                TextButton(
                    modifier = Modifier.tvFocusable(tvOrCar, scaleFocused = 1f),
                    onClick = {
                        ActionLog.tap(ActionId.RECHIST_DELETE_CONFIRM)
                        scope.launch(Dispatchers.IO) { database.query { deleteRecognitionHistoryById(item.id) } }
                        itemToDelete = null
                    },
                ) {
                    Text(stringResource(R.string.delete))
                }
            },
        ) {
            Text(text = stringResource(R.string.delete_playlist_confirm, item.title), style = MaterialTheme.typography.bodyMedium)
        }
    }

    val cover = items.firstOrNull()?.coverArtUrl
    TvCollectionLayout(
        coverUrl = cover,
        seed = "recognition_history",
        title = stringResource(R.string.recognition_history),
        artistName = null,
        artistAvatar = null,
        onArtistClick = null,
        meta = pluralStringResource(R.plurals.n_song, items.size, items.size),
        backdropUrl = cover,
        memory = memory,
        cover = { size -> TvIconPlate(icon = AuraIcons.Mic, size = size, shape = TvShapes.Card) },
        actions = {
            TvPillButton(
                text = stringResource(R.string.tv_library_manage),
                modifier = Modifier.focusRequester(memory.fallback),
                onClick = { ActionLog.tap(ActionId.TV_COL_MANAGE); navController.navigate(TV_RECOGNITION_HISTORY_MANAGE_ROUTE) },
            )
        },
        content = {
            if (historyItems?.isEmpty() == true) {
                item(key = "tv_recognition_empty") { TvMessage(stringResource(R.string.no_recognition_history)) }
            }
            groupedItems.forEach { (label, groupItems) ->
                item(key = "tv_recognition_title_$label") {
                    TvPageListTitle(label)
                }
                items(groupItems, key = { it.id }) { item ->
                    val rowKey = "recognition_${item.id}"
                    TvTrackRow(
                        title = item.title,
                        subtitle = item.artist,
                        thumbnailUrl = item.coverArtUrl,
                        seed = rowKey,
                        saved = false,
                        active = false,
                        modifier = Modifier.tvRemembered(memory, rowKey),
                        onClick = {
                            ActionLog.tap(ActionId.RECHIST_ITEM)
                            memory.key = rowKey
                            val searchQuery = "${item.title} ${item.artist}"
                            navController.navigate("search/${searchRouteArg(searchQuery)}")
                        },
                        onLongClick = {
                            ActionLog.tap(ActionId.RECHIST_ITEM_DELETE)
                            memory.key = rowKey
                            itemToDelete = item
                        },
                    )
                }
            }
        },
    )
}
