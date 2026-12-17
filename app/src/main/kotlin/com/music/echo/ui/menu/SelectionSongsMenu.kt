

package iad1tya.echo.music.ui.menu

import iad1tya.echo.music.db.getSongsByIdsFlowChunked
import android.annotation.SuppressLint
import android.content.res.Configuration
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import androidx.media3.common.Player
import androidx.media3.common.Timeline
import androidx.media3.exoplayer.offline.Download
import androidx.media3.exoplayer.offline.DownloadRequest
import androidx.media3.exoplayer.offline.DownloadService
import com.music.innertube.YouTube
import iad1tya.echo.music.LocalDatabase
import iad1tya.echo.music.LocalDownloadUtil
import iad1tya.echo.music.LocalPlayerConnection
import iad1tya.echo.music.LocalSyncUtils
import iad1tya.echo.music.R
import iad1tya.echo.music.db.entities.PlaylistSongMap
import iad1tya.echo.music.db.entities.Song
import iad1tya.echo.music.extensions.toMediaItem
import iad1tya.echo.music.models.MediaMetadata
import iad1tya.echo.music.models.toMediaMetadata
import iad1tya.echo.music.playback.ExoDownloadService
import iad1tya.echo.music.playback.queues.ListQueue
import iad1tya.echo.music.ui.component.DefaultDialog
import iad1tya.echo.music.ui.component.Material3MenuGroup
import iad1tya.echo.music.ui.component.Material3MenuItemData
import iad1tya.echo.music.ui.component.NewAction
import iad1tya.echo.music.ui.component.NewActionGrid
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import java.time.LocalDateTime
import iad1tya.echo.music.utils.ActionId
import iad1tya.echo.music.utils.ActionLog

@SuppressLint("MutableCollectionMutableState")
@Composable
fun SelectionSongMenu(
    songSelection: List<Song>,
    onDismiss: () -> Unit,
    clearAction: () -> Unit,
    songPosition: List<PlaylistSongMap>? = emptyList(),
) {
    val context = LocalContext.current
    val database = LocalDatabase.current
    val downloadUtil = LocalDownloadUtil.current
    val coroutineScope = rememberCoroutineScope()
    val playerConnection = LocalPlayerConnection.current ?: return
    val syncUtils = LocalSyncUtils.current
    val listenTogetherManager = iad1tya.echo.music.LocalListenTogetherManager.current
    val isGuest = listenTogetherManager?.isInRoom == true && listenTogetherManager.isHost == false

    val allInLibrary by remember {
        mutableStateOf(
            songSelection.all {
                it.song.inLibrary != null
            },
        )
    }

    val allLiked by remember(songSelection) {
        mutableStateOf(
            songSelection.isNotEmpty() && songSelection.all {
                it.song.liked
            },
        )
    }

    var downloadState by remember {
        mutableIntStateOf(Download.STATE_STOPPED)
    }

    LaunchedEffect(songSelection) {
        if (songSelection.isEmpty()) return@LaunchedEffect
        downloadUtil.downloads.collect { downloads ->
            downloadState =
                if (songSelection.all { downloads[it.id]?.state == Download.STATE_COMPLETED }) {
                    Download.STATE_COMPLETED
                } else if (songSelection.all {
                        downloads[it.id]?.state == Download.STATE_QUEUED ||
                                downloads[it.id]?.state == Download.STATE_DOWNLOADING ||
                                downloads[it.id]?.state == Download.STATE_COMPLETED
                    }
                ) {
                    Download.STATE_DOWNLOADING
                } else {
                    Download.STATE_STOPPED
                }
        }
    }

    var showChoosePlaylistDialog by rememberSaveable {
        mutableStateOf(false)
    }

    val notAddedList by remember {
        mutableStateOf(mutableListOf<Song>())
    }

    AddToPlaylistDialog(
        isVisible = showChoosePlaylistDialog,
        onGetSong = { playlist ->
            // No remote add here: AddToPlaylistDialog is the single writer to the remote playlist
            // (it calls YouTube.addToPlaylist for every returned id). Adding here too made every
            // song land TWICE in a synced YouTube playlist.
            songSelection.map { it.id }
        },
        onDismiss = {
            showChoosePlaylistDialog = false
        },
    )

    var showRemoveDownloadDialog by remember {
        mutableStateOf(false)
    }

    if (showRemoveDownloadDialog) {
        DefaultDialog(
            onDismiss = { showRemoveDownloadDialog = false },
            content = {
                Text(
                    text = stringResource(R.string.remove_download_playlist_confirm, "selection"),
                    style = MaterialTheme.typography.bodyLarge,
                    modifier = Modifier.padding(horizontal = 18.dp),
                )
            },
            buttons = {
                TextButton(
                    onClick = {
                        ActionLog.tap(ActionId.SELMENU_REMOVE_DOWNLOAD_CANCEL)
                        showRemoveDownloadDialog = false
                    },
                ) {
                    Text(text = stringResource(android.R.string.cancel))
                }

                TextButton(
                    onClick = {
                        ActionLog.tap(ActionId.SELMENU_REMOVE_DOWNLOAD_CONFIRM)
                        showRemoveDownloadDialog = false
                        songSelection.forEach { song ->
                            DownloadService.sendRemoveDownload(
                                context,
                                ExoDownloadService::class.java,
                                song.song.id,
                                false,
                            )
                        }
                    },
                ) {
                    Text(text = stringResource(android.R.string.ok))
                }
            },
        )
    }

    val configuration = LocalConfiguration.current
    val isPortrait = configuration.orientation == Configuration.ORIENTATION_PORTRAIT

    LazyColumn(
        contentPadding = PaddingValues(
            start = 0.dp,
            top = 0.dp,
            end = 0.dp,
            bottom = 8.dp + WindowInsets.systemBars.asPaddingValues().calculateBottomPadding(),
        ),
    ) {
        item {
            NewActionGrid(
                actions = listOfNotNull(
                    if (!isGuest) NewAction(
                        icon = {
                            Icon(
                                painter = painterResource(R.drawable.play),
                                contentDescription = null,
                                modifier = Modifier.size(24.dp),
                            )
                        },
                        text = stringResource(R.string.play),
                        onClick = {
                            ActionLog.tap(ActionId.SELMENU_PLAY)
                            onDismiss()
                            playerConnection.playQueue(
                                ListQueue(
                                    title = "Selection",
                                    items = songSelection.map { it.toMediaItem() },
                                ),
                            )
                            clearAction()
                        }
                    ) else null,
                    if (!isGuest) NewAction(
                        icon = {
                            Icon(
                                painter = painterResource(R.drawable.shuffle),
                                contentDescription = null,
                                modifier = Modifier.size(24.dp),
                            )
                        },
                        text = stringResource(R.string.shuffle),
                        onClick = {
                            ActionLog.tap(ActionId.SELMENU_SHUFFLE)
                            onDismiss()
                            playerConnection.playQueue(
                                ListQueue(
                                    title = "Selection",
                                    items = songSelection.shuffled().map { it.toMediaItem() },
                                ),
                            )
                            clearAction()
                        }
                    ) else null,
                    NewAction(
                        icon = {
                            Icon(
                                painter = painterResource(R.drawable.playlist_add),
                                contentDescription = null,
                                modifier = Modifier.size(24.dp),
                            )
                        },
                        text = stringResource(R.string.add_to_playlist),
                        onClick = {
                            ActionLog.tap(ActionId.SELMENU_ADD_TO_PLAYLIST)
                            showChoosePlaylistDialog = true
                        }
                    )
                ),
                modifier = Modifier.padding(bottom = 12.dp)
            )
        }
        item {
            Material3MenuGroup(
                items = buildList {
                    if (!isGuest) {
                        add(
                            Material3MenuItemData(
                                title = { Text(text = stringResource(R.string.play_next)) },
                                icon = {
                                    Icon(
                                        painter = painterResource(R.drawable.playlist_play),
                                        contentDescription = null,
                                    )
                                },
                                onClick = {
                                    ActionLog.tap(ActionId.SELMENU_PLAY_NEXT)
                                    onDismiss()
                                    playerConnection.playNext(songSelection.map { it.toMediaItem() })
                                    confirmQueueEdit(context, playerConnection, R.string.play_next)
                                    clearAction()
                                }
                            )
                        )
                        add(
                            Material3MenuItemData(
                                title = { Text(text = stringResource(R.string.shuffle)) },
                                icon = {
                                    Icon(
                                        painter = painterResource(R.drawable.shuffle),
                                        contentDescription = null,
                                    )
                                },
                                onClick = {
                                    ActionLog.tap(ActionId.SELMENU_SHUFFLE_GRID)
                                    onDismiss()
                                    playerConnection.playQueue(
                                        ListQueue(
                                            title = "Selection",
                                            items = songSelection.shuffled().map { it.toMediaItem() },
                                        ),
                                    )
                                    clearAction()
                                }
                            )
                        )
                        add(
                            Material3MenuItemData(
                                title = { Text(text = stringResource(R.string.add_to_queue)) },
                                icon = {
                                    Icon(
                                        painter = painterResource(R.drawable.queue_music),
                                        contentDescription = null,
                                    )
                                },
                                onClick = {
                                    ActionLog.tap(ActionId.SELMENU_ADD_TO_QUEUE)
                                    onDismiss()
                                    playerConnection.addToQueue(songSelection.map { it.toMediaItem() })
                                    confirmQueueEdit(context, playerConnection, R.string.add_to_queue)
                                    clearAction()
                                }
                            )
                        )
                    }
                    add(
                        Material3MenuItemData(
                            title = { Text(text = stringResource(R.string.add_to_playlist)) },
                            icon = {
                                Icon(
                                    painter = painterResource(R.drawable.playlist_add),
                                    contentDescription = null,
                                )
                            },
                            onClick = {
                                ActionLog.tap(ActionId.SELMENU_ADD_TO_PLAYLIST_GRID)
                                showChoosePlaylistDialog = true
                            }
                        )
                    )
                    add(
                        Material3MenuItemData(
                            title = {
                                Text(
                                    text = stringResource(
                                        if (allInLibrary) R.string.remove_from_library else R.string.add_to_library
                                    )
                                )
                            },
                            icon = {
                                Icon(
                                    painter = painterResource(
                                        if (allInLibrary) R.drawable.library_add_check else R.drawable.library_add
                                    ),
                                    contentDescription = null,
                                )
                            },
                            onClick = {
                                ActionLog.tap(ActionId.SELMENU_REMOVE_FROM_LIBRARY)
                                if (allInLibrary) {
                                    database.query {
                                        songSelection.forEach { song ->
                                            inLibrary(song.id, null)
                                        }
                                    }
                                    coroutineScope.launch {
                                        
                                        songSelection.forEach { song ->
                                            YouTube.toggleSongLibrary(song.id, false)
                                        }
                                    }
                                } else {
                                    database.transaction {
                                        songSelection.forEach { song ->
                                            insert(song.toMediaMetadata())
                                            inLibrary(song.id, LocalDateTime.now())
                                        }
                                    }
                                    coroutineScope.launch {
                                        
                                        songSelection.filter { it.song.inLibrary == null }
                                            .forEach { song ->
                                                YouTube.toggleSongLibrary(song.id, true)
                                            }
                                    }
                                }
                            }
                        )
                    )
                }
            )
        }

        item { Spacer(modifier = Modifier.height(12.dp)) }

        item {
            Material3MenuGroup(
                items = buildList {
                    add(
                        when (downloadState) {
                            Download.STATE_COMPLETED -> {
                                Material3MenuItemData(
                                    title = {
                                        Text(
                                            text = stringResource(R.string.remove_download)
                                        )
                                    },
                                    icon = {
                                        Icon(
                                            painter = painterResource(R.drawable.offline),
                                            contentDescription = null
                                        )
                                    },
                                    onClick = {
                                        ActionLog.tap(ActionId.SELMENU_REMOVE_DOWNLOAD)
                                        showRemoveDownloadDialog = true
                                    }
                                )
                            }
                            Download.STATE_QUEUED, Download.STATE_DOWNLOADING -> {
                                Material3MenuItemData(
                                    title = { Text(text = stringResource(R.string.downloading)) },
                                    icon = {
                                        CircularProgressIndicator(
                                            modifier = Modifier.size(24.dp),
                                            strokeWidth = 2.dp
                                        )
                                    },
                                    onClick = {
                                        ActionLog.tap(ActionId.SELMENU_CANCEL_DOWNLOAD)
                                        showRemoveDownloadDialog = true
                                    }
                                )
                            }
                            else -> {
                                Material3MenuItemData(
                                    title = { Text(text = stringResource(R.string.action_download)) },
                                    icon = {
                                        Icon(
                                            painter = painterResource(R.drawable.download),
                                            contentDescription = null,
                                        )
                                    },
                                    onClick = {
                                        ActionLog.tap(ActionId.SELMENU_DOWNLOAD)
                                        songSelection.forEach { song ->
                                            val downloadRequest =
                                                DownloadRequest
                                                    .Builder(song.id, song.id.toUri())
                                                    .setCustomCacheKey(song.id)
                                                    .setData(song.song.title.toByteArray())
                                                    .build()
                                            DownloadService.sendAddDownload(
                                                context,
                                                ExoDownloadService::class.java,
                                                downloadRequest,
                                                false,
                                            )
                                        }
                                    }
                                )
                            }
                        }
                    )
                    add(
                        Material3MenuItemData(
                            title = {
                                Text(
                                    text = stringResource(
                                        if (allLiked) R.string.action_remove_like_all else R.string.like_all
                                    )
                                )
                            },
                            icon = {
                                Icon(
                                    painter = painterResource(
                                        if (allLiked) R.drawable.favorite else R.drawable.favorite_border
                                    ),
                                    contentDescription = null,
                                )
                            },
                            onClick = {
                                ActionLog.tap(ActionId.SELMENU_REMOVE_LIKE_ALL)
                                val allLiked = songSelection.all { it.song.liked }
                                onDismiss()
                                database.query {
                                    songSelection.forEach { song ->
                                        if ((!allLiked && !song.song.liked) || allLiked) {
                                            val s = song.song.toggleLike()
                                            upsert(s) // insert-or-update so the like persists for not-yet-saved songs
                                            syncUtils.likeSong(s)
                                        }
                                    }
                                }
                            }
                        )
                    )
                    if (songPosition?.isNotEmpty() == true) {
                        add(
                            Material3MenuItemData(
                                title = { Text(text = stringResource(R.string.delete)) },
                                icon = {
                                    Icon(
                                        painter = painterResource(R.drawable.delete),
                                        contentDescription = null,
                                    )
                                },
                                onClick = {
                                    ActionLog.tap(ActionId.SELMENU_DELETE)
                                    onDismiss()
                                    // Row 343: multi-select delete never told YouTube, so a synced playlist got every
                                    // song back on the next sync. Same remote path as the swipe and the song menu.
                                    iad1tya.echo.music.utils.RemotePlaylistEdits.removeInBackground(database, songPosition)
                                    database.query {
                                        // The `- i` compensation only holds if the rows are visited in
                                        // ASCENDING position order, but the selection arrives in TAP
                                        // order. Out of order it resolved the wrong source position and
                                        // parked an UNSELECTED song at Int.MAX_VALUE (teleported to the
                                        // end). Sorting first makes i == rows already removed before it.
                                        songPosition.sortedBy { it.position }
                                            .forEachIndexed { i, cur ->
                                                move(cur.playlistId, cur.position - i, Int.MAX_VALUE)
                                                delete(cur.copy(position = Int.MAX_VALUE))
                                            }
                                    }
                                    clearAction()
                                }
                            )
                        )
                    }
                }
            )
        }
    }
}

@SuppressLint("MutableCollectionMutableState")
@Composable
fun SelectionMediaMetadataMenu(
    songSelection: List<MediaMetadata>,
    currentItems: List<Timeline.Window>,
    onDismiss: () -> Unit,
    clearAction: () -> Unit,
) {
    val context = LocalContext.current
    val database = LocalDatabase.current
    val syncUtils = LocalSyncUtils.current
    val downloadUtil = LocalDownloadUtil.current
    val coroutineScope = rememberCoroutineScope()
    val playerConnection = LocalPlayerConnection.current ?: return
    val listenTogetherManager = iad1tya.echo.music.LocalListenTogetherManager.current
    val isGuest = listenTogetherManager?.isInRoom == true && listenTogetherManager.isHost == false

    // Like state has to come from the DATABASE: this menu's selection is List<MediaMetadata>, and
    // MediaMetadata.liked is never populated (neither Song.toMediaMetadata nor SongItem.toMediaMetadata
    // assigns it), so the old check was structurally always false — the un-like branch was unreachable.
    val selectedIds = remember(songSelection) { songSelection.map { it.id } }
    val selectedDbSongs by remember(selectedIds) {
        database.getSongsByIdsFlowChunked(selectedIds)
    }.collectAsState(initial = emptyList())
    val allLiked = selectedIds.isNotEmpty() &&
        selectedDbSongs.size == selectedIds.size &&
        selectedDbSongs.all { it.song.liked }

    var showChoosePlaylistDialog by rememberSaveable {
        mutableStateOf(false)
    }

    val notAddedList by remember {
        mutableStateOf(mutableListOf<Song>())
    }

    AddToPlaylistDialog(
        isVisible = showChoosePlaylistDialog,
        onGetSong = {
            songSelection.map {
                runBlocking {
                    withContext(Dispatchers.IO) {
                        database.insert(it)
                    }
                }
                it.id
            }
        },
        onDismiss = { showChoosePlaylistDialog = false }
    )

    var downloadState by remember {
        mutableIntStateOf(Download.STATE_STOPPED)
    }

    LaunchedEffect(songSelection) {
        if (songSelection.isEmpty()) return@LaunchedEffect
        downloadUtil.downloads.collect { downloads ->
            downloadState =
                if (songSelection.all { downloads[it.id]?.state == Download.STATE_COMPLETED }) {
                    Download.STATE_COMPLETED
                } else if (songSelection.all {
                        downloads[it.id]?.state == Download.STATE_QUEUED ||
                                downloads[it.id]?.state == Download.STATE_DOWNLOADING ||
                                downloads[it.id]?.state == Download.STATE_COMPLETED
                    }
                ) {
                    Download.STATE_DOWNLOADING
                } else {
                    Download.STATE_STOPPED
                }
        }
    }

    var showRemoveDownloadDialog by remember {
        mutableStateOf(false)
    }

    if (showRemoveDownloadDialog) {
        DefaultDialog(
            onDismiss = { showRemoveDownloadDialog = false },
            content = {
                Text(
                    text = stringResource(R.string.remove_download_playlist_confirm, "selection"),
                    style = MaterialTheme.typography.bodyLarge,
                    modifier = Modifier.padding(horizontal = 18.dp),
                )
            },
            buttons = {
                TextButton(
                    onClick = {
                        ActionLog.tap(ActionId.SELQMENU_REMOVE_DOWNLOAD_CANCEL)
                        showRemoveDownloadDialog = false
                    },
                ) {
                    Text(text = stringResource(android.R.string.cancel))
                }

                TextButton(
                    onClick = {
                        ActionLog.tap(ActionId.SELQMENU_REMOVE_DOWNLOAD_CONFIRM)
                        showRemoveDownloadDialog = false
                        songSelection.forEach { song ->
                            DownloadService.sendRemoveDownload(
                                context,
                                ExoDownloadService::class.java,
                                song.id,
                                false,
                            )
                        }
                    },
                ) {
                    Text(text = stringResource(android.R.string.ok))
                }
            },
        )
    }

    LazyColumn(
        contentPadding = PaddingValues(
            start = 0.dp,
            top = 0.dp,
            end = 0.dp,
            bottom = 8.dp + WindowInsets.systemBars.asPaddingValues().calculateBottomPadding(),
        ),
    ) {
        item {
            Material3MenuGroup(
                items = buildList {
                    if (currentItems.isNotEmpty() && !isGuest) {
                        add(
                            Material3MenuItemData(
                                title = { Text(text = stringResource(R.string.delete)) },
                                icon = {
                                    Icon(
                                        painter = painterResource(R.drawable.delete),
                                        contentDescription = null,
                                    )
                                },
                                onClick = {
                                    ActionLog.tap(ActionId.SELQMENU_REMOVE_FROM_QUEUE)
                                    onDismiss()
                                    // Audit phase 1 (2026-12-17): the selection comes in play order (shuffle order when
                                    // shuffled), so the old "index - i" offset removed the wrong songs or went negative
                                    // (crash). Removing from the highest index down needs no offset.
                                    if (playerConnection.player.availableCommands.contains(Player.COMMAND_CHANGE_MEDIA_ITEMS)) {
                                        currentItems.map { it.firstPeriodIndex }.distinct().sortedDescending().forEach { index ->
                                            playerConnection.player.removeMediaItem(index)
                                        }
                                    }
                                    clearAction()
                                }
                            )
                        )
                    }
                    if (!isGuest) {
                        add(
                            Material3MenuItemData(
                                title = { Text(text = stringResource(R.string.play)) },
                                icon = {
                                    Icon(
                                        painter = painterResource(R.drawable.play),
                                        contentDescription = null,
                                    )
                                },
                                onClick = {
                                    ActionLog.tap(ActionId.SELQMENU_PLAY)
                                    onDismiss()
                                    playerConnection.playQueue(
                                        ListQueue(
                                            title = "Selection",
                                            items = songSelection.map { it.toMediaItem() },
                                        ),
                                    )
                                    clearAction()
                                }
                            )
                        )
                        add(
                            Material3MenuItemData(
                                title = { Text(text = stringResource(R.string.shuffle)) },
                                icon = {
                                    Icon(
                                        painter = painterResource(R.drawable.shuffle),
                                        contentDescription = null,
                                    )
                                },
                                onClick = {
                                    ActionLog.tap(ActionId.SELQMENU_SHUFFLE)
                                    onDismiss()
                                    playerConnection.playQueue(
                                        ListQueue(
                                            title = "Selection",
                                            items = songSelection.shuffled().map { it.toMediaItem() },
                                        ),
                                    )
                                    clearAction()
                                }
                            )
                        )
                        if (!isGuest) {
                            add(
                                Material3MenuItemData(
                                    title = { Text(text = stringResource(R.string.play_next)) },
                                    icon = {
                                        Icon(
                                            painter = painterResource(R.drawable.playlist_play),
                                            contentDescription = null,
                                        )
                                    },
                                    onClick = {
                                        ActionLog.tap(ActionId.SELQMENU_PLAY_NEXT)
                                        onDismiss()
                                        playerConnection.playNext(songSelection.map { it.toMediaItem() })
                                        confirmQueueEdit(context, playerConnection, R.string.play_next)
                                        clearAction()
                                    }
                                )
                            )
                            add(
                                Material3MenuItemData(
                                    title = { Text(text = stringResource(R.string.add_to_queue)) },
                                    icon = {
                                        Icon(
                                            painter = painterResource(R.drawable.queue_music),
                                            contentDescription = null,
                                        )
                                    },
                                    onClick = {
                                        ActionLog.tap(ActionId.SELQMENU_ADD_TO_QUEUE)
                                        onDismiss()
                                        playerConnection.addToQueue(songSelection.map { it.toMediaItem() })
                                        confirmQueueEdit(context, playerConnection, R.string.add_to_queue)
                                        clearAction()
                                    }
                                )
                            )
                        }
                    }
                    add(
                        Material3MenuItemData(
                            title = { Text(text = stringResource(R.string.add_to_playlist)) },
                            icon = {
                                Icon(
                                    painter = painterResource(R.drawable.playlist_add),
                                    contentDescription = null,
                                )
                            },
                            onClick = {
                                ActionLog.tap(ActionId.SELQMENU_ADD_TO_PLAYLIST)
                                showChoosePlaylistDialog = true
                            }
                        )
                    )
                }
            )
        }

        item { Spacer(modifier = Modifier.height(12.dp)) }

        item {
            Material3MenuGroup(
                items = buildList {
                    add(
                        Material3MenuItemData(
                            title = {
                                Text(
                                    text = stringResource(R.string.like_all)
                                )
                            },
                            icon = {
                                Icon(
                                    painter = painterResource(
                                        if (allLiked) R.drawable.favorite else R.drawable.favorite_border
                                    ),
                                    contentDescription = null,
                                )
                            },
                            onClick = {
                                ActionLog.tap(ActionId.SELQMENU_LIKE_ALL)
                                database.query {
                                    songSelection.forEach { song ->
                                        // update() is a no-op when the row does not exist yet, so the
                                        // like silently vanished for songs not saved to the library.
                                        // insert() is IGNORE-on-conflict, so an already-saved song keeps
                                        // its row; then toggle the row we read back and upsert it —
                                        // writing back toSongEntity() would wipe totalPlayTime/inLibrary.
                                        insert(song)
                                        val existing = getSongByIdBlocking(song.id)?.song ?: return@forEach
                                        // Like state must come from the DB row, never from the
                                        // MediaMetadata: MediaMetadata.liked is never filled by
                                        // Song/SongItem.toMediaMetadata(), so it is ALWAYS false.
                                        // Filtering the selection on it made "like all" a blind
                                        // toggle that UN-liked every already-liked row (locally and
                                        // on YouTube, since toggleLike() calls likeVideo()).
                                        // toggleLike() is a pure toggle, so only flip a row that is
                                        // not already in the desired state.
                                        if ((!allLiked && !existing.liked) || allLiked) {
                                            val toggled = existing.toggleLike()
                                            upsert(toggled)
                                            // Row 622: every heart downloads the song (or adopts its cached copy) and syncs the like.
                                            syncUtils.likeSong(toggled)
                                        }
                                    }
                                }
                            }
                        )
                    )
                    add(
                        when (downloadState) {
                            Download.STATE_COMPLETED -> {
                                Material3MenuItemData(
                                    title = {
                                        Text(
                                            text = stringResource(R.string.remove_download),
                                            color = MaterialTheme.colorScheme.surface
                                        )
                                    },
                                    icon = {
                                        Icon(
                                            painter = painterResource(R.drawable.offline),
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.surface
                                        )
                                    },
                                    onClick = {
                                        ActionLog.tap(ActionId.SELQMENU_REMOVE_DOWNLOAD)
                                        showRemoveDownloadDialog = true
                                    },
                                    cardColors = CardDefaults.cardColors(
                                        containerColor = MaterialTheme.colorScheme.onSurface
                                    )
                                )
                            }
                            Download.STATE_QUEUED, Download.STATE_DOWNLOADING -> {
                                Material3MenuItemData(
                                    title = { Text(text = stringResource(R.string.downloading)) },
                                    icon = {
                                        CircularProgressIndicator(
                                            modifier = Modifier.size(24.dp),
                                            strokeWidth = 2.dp
                                        )
                                    },
                                    onClick = {
                                        ActionLog.tap(ActionId.SELQMENU_CANCEL_DOWNLOAD)
                                        showRemoveDownloadDialog = true
                                    }
                                )
                            }
                            else -> {
                                Material3MenuItemData(
                                    title = { Text(text = stringResource(R.string.action_download)) },
                                    icon = {
                                        Icon(
                                            painter = painterResource(R.drawable.download),
                                            contentDescription = null,
                                        )
                                    },
                                    onClick = {
                                        ActionLog.tap(ActionId.SELQMENU_DOWNLOAD)
                                        songSelection.forEach { song ->
                                            val downloadRequest =
                                                DownloadRequest
                                                    .Builder(song.id, song.id.toUri())
                                                    .setCustomCacheKey(song.id)
                                                    .setData(song.title.toByteArray())
                                                    .build()
                                            DownloadService.sendAddDownload(
                                                context,
                                                ExoDownloadService::class.java,
                                                downloadRequest,
                                                false,
                                            )
                                        }
                                    }
                                )
                            }
                        }
                    )
                }
            )
        }
    }
}