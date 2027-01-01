

package iad1tya.echo.music.ui.menu

import iad1tya.echo.music.utils.searchRouteArg
import iad1tya.echo.music.ui.newui.navigateOnce
import iad1tya.echo.music.ui.component.MenuLikeButton
import iad1tya.echo.music.ui.component.MenuHeaderCover
import iad1tya.echo.music.ui.component.MenuHeader
import iad1tya.echo.music.utils.ActionId
import iad1tya.echo.music.utils.ActionLog
import iad1tya.echo.music.utils.ShareLinks

import android.content.Intent
import android.content.res.Configuration
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.net.toUri
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.media3.exoplayer.offline.Download
import androidx.media3.exoplayer.offline.DownloadRequest
import androidx.media3.exoplayer.offline.DownloadService
import androidx.navigation.NavController
import coil3.compose.AsyncImage
import com.music.innertube.YouTube
import iad1tya.echo.music.LocalDatabase
import iad1tya.echo.music.LocalDownloadUtil
import iad1tya.echo.music.LocalListenTogetherManager
import iad1tya.echo.music.LocalPlayerConnection
import iad1tya.echo.music.LocalSyncUtils
import iad1tya.echo.music.R
import iad1tya.echo.music.applicationScope
import iad1tya.echo.music.constants.EnableExportAsMp3Key
import iad1tya.echo.music.constants.ExportDirectoryUriKey
import iad1tya.echo.music.constants.ExportedSongIdsKey
import iad1tya.echo.music.constants.ExportedVideoIdsKey
import iad1tya.echo.music.constants.ExportingSongIdsKey
import iad1tya.echo.music.constants.ListItemHeight
import iad1tya.echo.music.constants.ListThumbnailSize
import iad1tya.echo.music.db.entities.ArtistEntity
import iad1tya.echo.music.db.entities.Event
import iad1tya.echo.music.db.entities.SpeedDialItem
import iad1tya.echo.music.db.entities.PlaylistSong
import iad1tya.echo.music.db.entities.Song
import iad1tya.echo.music.extensions.toMediaItem
import iad1tya.echo.music.models.rememberResolvedAlbum
import iad1tya.echo.music.models.toMediaMetadata
import iad1tya.echo.music.playback.AudioExportService
import iad1tya.echo.music.playback.enqueueSongDownloads
import iad1tya.echo.music.playback.queues.YouTubeQueue
import iad1tya.echo.music.ui.component.ListDialog
import iad1tya.echo.music.ui.component.LocalBottomSheetPageState
import iad1tya.echo.music.ui.component.LocalTagEditDialog
import iad1tya.echo.music.ui.component.Material3MenuGroup
import iad1tya.echo.music.ui.component.Material3MenuItemData
import iad1tya.echo.music.ui.component.NewAction
import iad1tya.echo.music.ui.component.NewActionGrid
import iad1tya.echo.music.ui.component.SongListItem
import iad1tya.echo.music.ui.component.TextFieldDialog
import iad1tya.echo.music.ui.newui.toAuraDownloadItem
import iad1tya.echo.music.ui.utils.ShowMediaInfo
import iad1tya.echo.music.ui.utils.rememberIsTvShell
import iad1tya.echo.music.utils.deleteExportedVideo
import iad1tya.echo.music.utils.makeTimeString
import iad1tya.echo.music.utils.isCloudMediaId
import iad1tya.echo.music.utils.isLocalMediaId
import iad1tya.echo.music.utils.listItemShape
import iad1tya.echo.music.utils.needsOnlineBrowseResolution
import iad1tya.echo.music.utils.refetchSongAudio
import iad1tya.echo.music.utils.rememberPreference
import iad1tya.echo.music.utils.resolveOnlineAlbumBrowseId
import iad1tya.echo.music.utils.resolveOnlineArtistBrowseId
import iad1tya.echo.music.viewmodels.CachePlaylistViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.net.URLEncoder

@Composable
fun SongMenu(
    originalSong: Song,
    event: Event? = null,
    navController: NavController,
    playlistSong: PlaylistSong? = null,
    playlistBrowseId: String? = null,
    onDismiss: () -> Unit,
    isFromCache: Boolean = false,
    /**
     * When true (Vídeos exportados), only show Share file + Export as MP3 — no download/radio/etc.
     */
    exportedVideoActionsOnly: Boolean = false,
) {
    val context = LocalContext.current
    val database = LocalDatabase.current
    val playerConnection = LocalPlayerConnection.current ?: return
    val songState = remember(originalSong.id) { database.song(originalSong.id) }.collectAsState(initial = originalSong)
    val song = songState.value ?: originalSong
    val downloadUtil = LocalDownloadUtil.current
    val download by downloadUtil.getDownload(originalSong.id)
        .collectAsState(initial = null)
    val coroutineScope = rememberCoroutineScope()
    val syncUtils = LocalSyncUtils.current
    val listenTogetherManager = LocalListenTogetherManager.current
    val scope = rememberCoroutineScope()
    val removeSongsFromPlaylist = iad1tya.echo.music.ui.component.rememberPlaylistSongRemover(
        onRemove = { maps, alsoOnAccount ->
            database.transaction {
                // Row 343: remove on YouTube too — the old check skipped every song added from the app
                // (no setVideoId stored), so the next sync put it back. Row 1440: only when the user chose it.
                iad1tya.echo.music.utils.RemotePlaylistEdits.removeInBackground(this, maps, alsoOnAccount, context)
                maps.forEach { map ->
                    move(map.playlistId, map.position, Int.MAX_VALUE)
                    delete(map.copy(position = Int.MAX_VALUE))
                }
            }
            onDismiss()
        },
    )

    // Recover the album on-demand so "view album" appears even when this library row was seeded
    // (radio/queue) without an album id (one-shot lookup, only when missing; true videos stay hidden).
    val resolvedAlbum = rememberResolvedAlbum(
        songId = song.id,
        initial = null,
        dbAlbumId = song.song.albumId,
        dbAlbumName = song.song.albumName,
    )

    val (enableExportAsMp3) = rememberPreference(key = EnableExportAsMp3Key, defaultValue = true)
    val (exportDirectoryUri, onExportDirectoryUriChange) = rememberPreference(key = ExportDirectoryUriKey, defaultValue = "")
    val (exportingSongIds) = rememberPreference(key = ExportingSongIdsKey, defaultValue = "")
    val (exportedSongIds) = rememberPreference(key = ExportedSongIdsKey, defaultValue = "")
    val (exportedVideoIds) = rememberPreference(key = ExportedVideoIdsKey, defaultValue = "")
    val ensureMp3Folder = iad1tya.echo.music.ui.utils.rememberMp3ExportFolderAccess(
        exportDirectoryUri = exportDirectoryUri,
        onExportDirectoryUriChange = onExportDirectoryUriChange,
    )

    val isExporting = remember(exportingSongIds, song.id) { exportingSongIds.split(",").contains(song.id) }
    val isExported = remember(exportedSongIds, exportedVideoIds, song.id) {
        exportedSongIds.split(",").contains(song.id) || exportedVideoIds.split(",").contains(song.id)
    }
    val isExportedVideo = remember(exportedVideoIds, song.id) {
        exportedVideoIds.split(",").contains(song.id)
    }
    val isLocalTrack = song.song.isLocal || song.id.isLocalMediaId()
    val isCloudTrack = song.id.isCloudMediaId()
    // Owner 2026-12-21 («que cada menú en cada pantalla tenga lógica»): a file on the phone or a podcast episode has no
    // YouTube id, so YouTube's radio, download and re-fetch can't work for it (a cloud song downloads: row 893).
    val isPhoneFile = isLocalTrack && !isCloudTrack
    val isPodcastEpisode = song.id.startsWith("http", ignoreCase = true)
    var showExportFormatDialog by rememberSaveable { mutableStateOf(false) }

    var refetchIconDegree by remember { mutableFloatStateOf(0f) }

    val cacheViewModel = hiltViewModel<CachePlaylistViewModel>()

    val rotationAnimation by animateFloatAsState(
        targetValue = refetchIconDegree,
        animationSpec = tween(durationMillis = 800),
        label = "",
    )

    val isPinned by database.speedDialDao.isPinned(song.id).collectAsState(initial = false)

    val orderedArtists by produceState(initialValue = emptyList<ArtistEntity>(), song) {
        withContext(Dispatchers.IO) {
            val artistMaps = database.songArtistMap(song.id).sortedBy { it.position }
            val sorted = artistMaps.mapNotNull { map ->
                song.artists.firstOrNull { it.id == map.artistId }
            }
            value = sorted
        }
    }

    var showEditDialog by rememberSaveable {
        mutableStateOf(false)
    }

    val TextFieldValueSaver: Saver<TextFieldValue, *> = Saver(
        save = { it.text },
        restore = { text -> TextFieldValue(text, TextRange(text.length)) }
    )

    var titleField by rememberSaveable(stateSaver = TextFieldValueSaver) {
        mutableStateOf(TextFieldValue(song.song.title))
    }

    var artistField by rememberSaveable(stateSaver = TextFieldValueSaver) {
        mutableStateOf(TextFieldValue(song.artists.firstOrNull()?.name.orEmpty()))
    }

    // Row 2321: a file on the phone is corrected in the file itself; on a TV, which has no photo picker, as before.
    val editsFile = isPhoneFile && !song.song.isVideo && !rememberIsTvShell()
    if (showEditDialog && editsFile) {
        LocalTagEditDialog(song = song, onDismiss = { showEditDialog = false })
    } else if (showEditDialog) {
        TextFieldDialog(
            icon = {
                Icon(
                    painter = painterResource(R.drawable.edit),
                    contentDescription = null
                )
            },
            title = {
                Text(text = stringResource(R.string.edit_song))
            },
            textFields = listOf(
                stringResource(R.string.song_title) to titleField,
                stringResource(R.string.artist_name) to artistField
            ),
            onTextFieldsChange = { index, newValue ->
                if (index == 0) titleField = newValue
                else artistField = newValue
            },
            onDoneMultiple = { values ->
                val newTitle = values[0]
                val newArtist = values[1]

                coroutineScope.launch {
                    database.query {
                        update(song.song.copy(title = newTitle))
                        val artist = song.artists.firstOrNull()
                        if (artist != null) {
                            update(artist.copy(name = newArtist))
                        }
                    }

                    showEditDialog = false
                    onDismiss()
                }
            },
            onDismiss = { showEditDialog = false }
        )
    }

    var showChoosePlaylistDialog by rememberSaveable {
        mutableStateOf(false)
    }

    var showErrorPlaylistAddDialog by rememberSaveable {
        mutableStateOf(false)
    }

    AddToPlaylistDialog(
        isVisible = showChoosePlaylistDialog,
        songIdsForMembership = listOf(song.id),
        onGetSong = {
            // No remote add here: AddToPlaylistDialog is the single writer to the remote playlist
            // (it calls YouTube.addToPlaylist for every returned id, on the duplicate-confirm
            // branches too). Adding here as well made every song land TWICE in a synced YouTube
            // playlist, and "add anyway" issue two remote adds.
            listOf(song.id)
        },
        onDismiss = {
            showChoosePlaylistDialog = false
        },
    )

    if (showErrorPlaylistAddDialog) {
        ListDialog(
            onDismiss = {
                showErrorPlaylistAddDialog = false
                onDismiss()
            },
        ) {
            item {
                ListItem(
                    headlineContent = { Text(text = stringResource(R.string.already_in_playlist)) },
                    leadingContent = {
                        Image(
                            painter = painterResource(R.drawable.close),
                            contentDescription = null,
                            colorFilter = ColorFilter.tint(MaterialTheme.colorScheme.onBackground),
                            modifier = Modifier.size(ListThumbnailSize),
                        )
                    },
                    modifier = Modifier.clickable { ActionLog.tap(ActionId.SONGMENU_PLAYLIST_ERROR_CLOSE); showErrorPlaylistAddDialog = false },
                )
            }

            items(listOf(song)) { song ->
                SongListItem(song = song)
            }
        }
    }

    var showSelectArtistDialog by rememberSaveable {
        mutableStateOf(false)
    }

    val ringtoneViewModel = iad1tya.echo.music.LocalRingtoneViewModel.current

    if (showExportFormatDialog) {
        // The unified download sheet (owner 2026-10-19): the «Exportar» row now offers every output of a song in one
        // place — sin conexión · MP3 · vídeo — through the same sheet as the album / list / player buttons.
        iad1tya.echo.music.ui.newui.AuraDownloadSheet(
            songs = listOf(song.toAuraDownloadItem()),
            title = song.song.title,
            offlineState = download?.state ?: Download.STATE_STOPPED,
            onDismiss = { showExportFormatDialog = false },
            onDone = onDismiss,
        )
    }

    var showDownloadChoiceDialog by rememberSaveable {
        mutableStateOf(false)
    }

    if (showDownloadChoiceDialog) {
        iad1tya.echo.music.ui.component.DownloadChoiceDialog(
            songs = listOf(song.id to song.song.isVideo),
            onDismiss = { showDownloadChoiceDialog = false },
        )
    }

    if (showSelectArtistDialog) {
        ListDialog(
            onDismiss = { showSelectArtistDialog = false },
        ) {
            items(
                items = song.artists.distinctBy { it.id },
                key = { it.id },
            ) { artist ->
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .height(ListItemHeight)
                        .clickable {
                            ActionLog.tap(ActionId.SONGMENU_ARTIST_PICK)
                            scope.launch {
                                val browseId = if (needsOnlineBrowseResolution(artist.id)) {
                                    withContext(Dispatchers.IO) {
                                        resolveOnlineArtistBrowseId(artist.name, artist.id)
                                    }
                                } else {
                                    artist.id
                                }
                                if (!browseId.isNullOrBlank()) {
                                    navController.navigate("artist/$browseId")
                                } else {
                                    navController.navigate(
                                        "search/${searchRouteArg(artist.name)}"
                                    )
                                }
                                showSelectArtistDialog = false
                                onDismiss()
                            }
                        }
                        .padding(horizontal = 12.dp),
                ) {
                    Box(
                        modifier = Modifier.padding(8.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        AsyncImage(
                            model = artist.thumbnailUrl,
                            contentDescription = null,
                            modifier = Modifier
                                .size(ListThumbnailSize)
                                .clip(CircleShape),
                        )
                    }
                    Text(
                        text = artist.name,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier
                            .weight(1f)
                            .padding(horizontal = 8.dp),
                    )
                }
            }
        }
    }

    val bottomSheetPageState = LocalBottomSheetPageState.current
    val configuration = LocalConfiguration.current
    val isPortrait = configuration.orientation == Configuration.ORIENTATION_PORTRAIT

    val isGuest = listenTogetherManager?.isInRoom == true && !listenTogetherManager.isHost

    if (exportedVideoActionsOnly) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 8.dp + WindowInsets.systemBars.asPaddingValues().calculateBottomPadding()),
        ) {
            Material3MenuGroup(
                items = listOfNotNull(
                    Material3MenuItemData(
                        title = { Text(text = stringResource(R.string.action_share)) },
                        icon = {
                            Icon(
                                painter = painterResource(R.drawable.share),
                                contentDescription = null,
                            )
                        },
                        onClick = {
                            ActionLog.tap(ActionId.SONGMENU_SHARE_EXPORTED_VIDEO)
                            coroutineScope.launch {
                                // The saved file is checked to really be a video (a later MP3 export replaces it).
                                if (iad1tya.echo.music.utils.shareSongFileDirectly(context, song.id, isLocalTrack = false)) {
                                    onDismiss()
                                    return@launch
                                }
                                android.widget.Toast.makeText(
                                    context,
                                    context.getString(R.string.export_directory_not_set),
                                    android.widget.Toast.LENGTH_SHORT,
                                ).show()
                                onDismiss()
                            }
                        },
                    ),
                    // Owner 2026-12-21: a video of the phone itself has no YouTube audio to export.
                    if (isPhoneFile) null else when {
                        isExporting -> Material3MenuItemData(
                            title = { Text(text = stringResource(R.string.exporting)) },
                            icon = {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(24.dp),
                                    strokeWidth = 2.dp,
                                )
                            },
                            onClick = {},
                        )
                        else -> Material3MenuItemData(
                            title = { Text(text = stringResource(R.string.export_as_mp3)) },
                            icon = {
                                Icon(
                                    painter = painterResource(R.drawable.file_export),
                                    contentDescription = null,
                                )
                            },
                            onClick = {
                                ActionLog.tap(ActionId.SONGMENU_EXPORT_AS_MP3)
                                ensureMp3Folder { directoryUri ->
                                    onDismiss()
                                    AudioExportService.start(
                                        context = context,
                                        songId = song.id,
                                        songTitle = song.song.title,
                                        songArtist = song.artists.joinToString(", ") { it.name },
                                        songAlbum = song.song.albumName ?: "",
                                        artworkUrl = song.song.thumbnailUrl ?: "",
                                        targetDirectoryUri = directoryUri,
                                        exportAsVideo = false,
                                    )
                                }
                            },
                        )
                    },
                    // A video of the phone itself is the user's own file: Aura can't delete it (no consent) and the next scan lists it again.
                    if (isPhoneFile) null else Material3MenuItemData(
                        title = { Text(text = stringResource(R.string.delete_exported_video)) },
                        description = { Text(text = stringResource(R.string.delete_exported_video_desc)) },
                        icon = {
                            Icon(
                                painter = painterResource(R.drawable.delete),
                                contentDescription = null,
                            )
                        },
                        onClick = {
                            ActionLog.tap(ActionId.SONGMENU_DELETE_EXPORTED_VIDEO)
                            coroutineScope.launch {
                                deleteExportedVideo(context, song.id)
                                android.widget.Toast.makeText(
                                    context,
                                    context.getString(R.string.delete_exported_video_done),
                                    android.widget.Toast.LENGTH_SHORT,
                                ).show()
                                onDismiss()
                            }
                        },
                    ),
                ),
            )
        }
        return
    }

    MenuHeader(
        title = song.song.title,
        subtitle = song.artists.joinToString { it.name },
        meta = makeTimeString(song.song.duration * 1000L),
        thumbnail = { MenuHeaderCover(thumbnailUrl = song.song.thumbnailUrl, isVideo = song.song.isVideo) },
        trailing = {
            MenuLikeButton(
                liked = song.song.liked,
                onClick = {
                    ActionLog.tap(ActionId.SONGMENU_LIKE)
                    val s = song.song.toggleLike()
                    database.query {
                        upsert(s) // insert-or-update: like must persist even if the song isn't in the library yet
                    }
                    syncUtils.likeSong(s)
                },
            )
        },
    )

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
                    if (!isGuest && !isLocalTrack && !isPodcastEpisode) {
                        NewAction(
                            icon = {
                                Icon(
                                    painter = painterResource(R.drawable.radio),
                                    contentDescription = null,
                                    modifier = Modifier.size(24.dp),
                                )
                            },
                            text = stringResource(R.string.start_radio),
                            onClick = {
                                ActionLog.tap(ActionId.SONGMENU_START_RADIO)
                                onDismiss()
                                playerConnection.playQueue(YouTubeQueue.radio(song.toMediaMetadata(), similar = true))
                            }
                        )
                    } else null,
                    NewAction(
                        icon = {
                            Icon(
                                painter = painterResource(R.drawable.playlist_add),
                                contentDescription = null,
                                modifier = Modifier.size(24.dp),
                            )
                        },
                        text = stringResource(R.string.add_to_playlist),
                        onClick = { ActionLog.tap(ActionId.SONGMENU_ADD_TO_PLAYLIST); showChoosePlaylistDialog = true }
                    ),
                    // Row 893: a cloud song has no link to share; owner 2026-12-21: its «Compartir» sends its FILE (CloudShare).
                    if (!isCloudTrack) NewAction(
                        icon = {
                            Icon(
                                painter = painterResource(R.drawable.share),
                                contentDescription = null,
                                modifier = Modifier.size(24.dp),
                            )
                        },
                        text = stringResource(R.string.share),
                        onClick = {
                            ActionLog.tap(ActionId.SONGMENU_SHARE)
                            // Row 520: link / MP3 / video, asked every time (the choice window saves what is missing).
                            coroutineScope.launch {
                                // Owner 2026-12-21: an exported video / local file is shared as that file at once.
                                if (!iad1tya.echo.music.utils.shareSongFileDirectly(context, song.id, isLocalTrack)) iad1tya.echo.music.ui.newui.ShareChoiceState.open(
                                    iad1tya.echo.music.ui.newui.ShareSongRequest(
                                        songId = song.id,
                                        title = song.song.title,
                                        artists = song.artists.map { it.name },
                                        album = song.album?.title.orEmpty(),
                                        thumbnailUrl = song.song.thumbnailUrl.orEmpty(),
                                        hasVideo = song.song.isVideo,
                                    ),
                                )
                                onDismiss()
                            }
                        }
                    ) else NewAction(
                        icon = {
                            Icon(
                                painter = painterResource(R.drawable.share),
                                contentDescription = null,
                                modifier = Modifier.size(24.dp),
                            )
                        },
                        text = stringResource(R.string.share),
                        onClick = {
                            ActionLog.tap(ActionId.SONGMENU_SHARE)
                            iad1tya.echo.music.cloud.CloudShare.share(context, song.id)
                            onDismiss()
                        }
                    ),
                ),
                columns = 3,
                modifier = Modifier.padding(bottom = 12.dp)
            )
        }
        item {
            Material3MenuGroup(
                items = listOfNotNull(
                    // Row 628 (owner 2026-11-01: «en la lista de canciones que me gustan quiero poder eliminar canciones»): a plain, named way
                    // to take a song out of «Canciones que me gustan» from its menu (the header heart did the same, unlabelled).
                    if (song.song.liked) {
                        Material3MenuItemData(
                            title = { Text(text = stringResource(R.string.action_remove_like)) },
                            icon = {
                                Icon(
                                    painter = painterResource(R.drawable.favorite),
                                    contentDescription = null,
                                )
                            },
                            onClick = {
                                ActionLog.tap(ActionId.SONGMENU_REMOVE_LIKE)
                                val s = song.song.toggleLike()
                                database.query { upsert(s) }
                                syncUtils.likeSong(s)
                                onDismiss()
                            },
                        )
                    } else null,
                    if (listenTogetherManager != null && listenTogetherManager.isInRoom && !listenTogetherManager.isHost) {
                        Material3MenuItemData(
                            title = { Text(text = stringResource(R.string.suggest_to_host)) },
                            icon = {
                                Icon(
                                    painter = painterResource(R.drawable.queue_music),
                                    contentDescription = null,
                                )
                            },
                            onClick = {
                                ActionLog.tap(ActionId.SONGMENU_SUGGEST_TO_HOST)
                                val durationMs = if (song.song.duration > 0) song.song.duration.toLong() * 1000 else 180000L
                                val trackInfo = iad1tya.echo.music.listentogether.TrackInfo(
                                    id = song.id,
                                    title = song.song.title,
                                    artist = orderedArtists.joinToString(", ") { it.name },
                                    // metroproto TrackInfo is non-null String — the old manager took
                                    // String?, so every nullable field needs orEmpty() at the seam.
                                    album = song.song.albumName.orEmpty(),
                                    duration = durationMs,
                                    thumbnail = song.thumbnailUrl.orEmpty()
                                )
                                listenTogetherManager.suggestTrack(trackInfo)
                                onDismiss()
                            }
                        )
                    } else null,
                    Material3MenuItemData(
                        title = { Text(text = stringResource(if (editsFile) R.string.own_edit_title else R.string.edit)) },
                        description = { Text(text = stringResource(if (editsFile) R.string.own_edit_hint else R.string.edit_song)) },
                        icon = {
                            Icon(
                                painter = painterResource(R.drawable.edit),
                                contentDescription = null,
                            )
                        },
                        onClick = { 
                            ActionLog.tap(ActionId.SONGMENU_EDIT)
                            showEditDialog = true
                        }
                    ),
                    if (!isGuest) {
                        Material3MenuItemData(
                            title = { Text(text = stringResource(R.string.play_next)) },
                            icon = {
                                Icon(
                                    painter = painterResource(R.drawable.playlist_play),
                                    contentDescription = null,
                                )
                            },
                            onClick = {
                                ActionLog.tap(ActionId.SONGMENU_PLAY_NEXT)
                                onDismiss()
                                playerConnection.playNext(song.toMediaItem())
                                confirmQueueEdit(context, playerConnection, R.string.play_next)
                            }
                        )
                    } else null,
                    if (!isGuest) {
                        Material3MenuItemData(
                            title = { Text(text = stringResource(R.string.add_to_queue)) },
                            icon = {
                                Icon(
                                    painter = painterResource(R.drawable.queue_music),
                                    contentDescription = null,
                                )
                            },
                            onClick = {
                                ActionLog.tap(ActionId.SONGMENU_ADD_TO_QUEUE)
                                onDismiss()
                                playerConnection.addToQueue(song.toMediaItem())
                                confirmQueueEdit(context, playerConnection, R.string.add_to_queue)
                            }
                        )
                    } else null,
                    // Row 861: the online menu's «Menos de esto» (YouTubeSongMenu, rows 721/803/852), same store edit and
                    // same «Deshacer»; YouTube catalogue songs only. The song stays liked and in its lists.
                    if (iad1tya.echo.music.dislike.SoftDislikeUndoRule.isYouTubeCatalogueSong(song.id, song.song.isLocal)) {
                        Material3MenuItemData(
                            title = { Text(text = "Menos de esto") },
                            description = { Text(text = "Se recomendará menos parecido a esto") },
                            icon = {
                                Icon(
                                    painter = painterResource(R.drawable.thumb_down),
                                    contentDescription = null,
                                )
                            },
                            onClick = {
                                ActionLog.tap(ActionId.SONGMENU_LESS_LIKE_THIS)
                                val primary = orderedArtists.firstOrNull() ?: song.artists.firstOrNull()
                                val artistKey = iad1tya.echo.music.reco.SoftDislikeRank.artistKey(
                                    iad1tya.echo.music.dislike.SoftDislikeUndoRule.youTubeArtistId(primary?.id),
                                    primary?.name,
                                )
                                val artistName = primary?.name
                                val songId = song.id
                                context.applicationScope.launch {
                                    val store = iad1tya.echo.music.dislike.DislikeStoreEntryPoint.get(context)
                                    val before = store.snapshot()
                                    store
                                        .softDislikeSongAndArtist(songId, artistKey)
                                    iad1tya.echo.music.dislike.SoftDislikeUndo.offer(before, songId, artistKey, artistName)
                                }
                                onDismiss()
                            }
                        )
                    } else null
                )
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
                                    text = stringResource(
                                        if (song.song.inLibrary == null) R.string.add_to_library
                                        else R.string.remove_from_library
                                    )
                                )
                            },
                            icon = {
                                Icon(
                                    painter = painterResource(
                                        if (song.song.inLibrary == null) R.drawable.library_add
                                        else R.drawable.library_add_check
                                    ),
                                    contentDescription = null,
                                )
                            },
                            onClick = {
                                ActionLog.tap(ActionId.SONGMENU_LIBRARY_TOGGLE)
                                val currentSong = song.song
                                val isInLibrary = currentSong.inLibrary != null
                                val token =
                                    if (isInLibrary) currentSong.libraryRemoveToken else currentSong.libraryAddToken

                                token?.let {
                                    coroutineScope.launch {
                                        YouTube.feedback(listOf(it)).onFailure { e ->
                                            if (e !is kotlinx.coroutines.CancellationException) {
                                                timber.log.Timber.w("LIBRARY_FEEDBACK failed: %s", iad1tya.echo.music.utils.privacySafeSummary(e))
                                            }
                                        }
                                    }
                                }

                                database.query {
                                    update(song.song.toggleLibrary())
                                }
                            }
                        )
                    )
                    if (event != null) {
                        add(
                            Material3MenuItemData(
                                title = { Text(text = stringResource(R.string.remove_from_history)) },
                                icon = {
                                    Icon(
                                        painter = painterResource(R.drawable.delete),
                                        contentDescription = null,
                                    )
                                },
                                onClick = {
                                    ActionLog.tap(ActionId.SONGMENU_REMOVE_FROM_HISTORY)
                                    onDismiss()
                                    database.query {
                                        delete(event)
                                        // Row 2113: the other devices take it out of their History too.
                                        iad1tya.echo.music.devicesync.RemovedPlays.of(context.filesDir).one(event.songId, event.timestamp)
                                        iad1tya.echo.music.devicesync.DeviceSyncHub.controller?.libraryChanged("history")
                                        // Row 2103: with no other listen of this song left here, it leaves the account's history too.
                                        if (localSongIdsWithEvents(listOf(song.id)).isEmpty()) {
                                            iad1tya.echo.music.utils.AccountPush.submit(iad1tya.echo.music.utils.AccountPushPolicy.Op.HISTORY_REMOVE, song.id)
                                        }
                                    }
                                }
                            )
                        )
                    }
                    if (playlistSong != null) {
                        add(
                            Material3MenuItemData(
                                title = { Text(text = stringResource(R.string.remove_from_playlist)) },
                                icon = {
                                    Icon(
                                        painter = painterResource(R.drawable.delete),
                                        contentDescription = null,
                                    )
                                },
                                onClick = {
                                    ActionLog.tap(ActionId.SONGMENU_REMOVE_FROM_PLAYLIST)
                                    // Row 1440: the user's own list on his account asks first; the menu stays open meanwhile.
                                    removeSongsFromPlaylist(listOf(playlistSong.map))
                                }
                            )
                        )
                    }
                    if (isFromCache) {
                        add(
                            Material3MenuItemData(
                                title = { Text(text = stringResource(R.string.remove_from_cache)) },
                                icon = {
                                    Icon(
                                        painter = painterResource(R.drawable.delete),
                                        contentDescription = null,
                                    )
                                },
                                onClick = {
                                    ActionLog.tap(ActionId.SONGMENU_REMOVE_FROM_CACHE)
                                    onDismiss()
                                    cacheViewModel.removeSongFromCache(song.id)
                                }
                            )
                        )
                    }
                }
            )
        }

        if (!isPhoneFile && !isPodcastEpisode) item { Spacer(modifier = Modifier.height(12.dp)) }

        if (!isPhoneFile && !isPodcastEpisode) item {
            Material3MenuGroup(
                items = listOf(
                    when (download?.state) {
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
                                    ActionLog.tap(ActionId.SONGMENU_REMOVE_DOWNLOAD)
                                    showDownloadChoiceDialog = true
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
                                    ActionLog.tap(ActionId.SONGMENU_CANCEL_DOWNLOAD)
                                    showDownloadChoiceDialog = true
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
                                    ActionLog.tap(ActionId.SONGMENU_DOWNLOAD)
                                    enqueueSongDownloads(
                                        context,
                                        song.id,
                                        song.song.title,
                                        song.song.isVideo,
                                    )
                                    iad1tya.echo.music.reco.SoftLikeLog.record(
                                        context, song.id, iad1tya.echo.music.reco.SoftLikeLog.Source.DOWNLOAD,
                                        song.artists.firstOrNull()?.id, song.artists.firstOrNull()?.name,
                                    ) // row 1675
                                }
                            )
                        }
                    }
                )
            )
        }

        // Row 2414: a cloud song is saved as the file the cloud has, where every other export goes.
        if (enableExportAsMp3 && isCloudTrack) {
            item { Spacer(modifier = Modifier.height(12.dp)) }
            item {
                Material3MenuGroup(
                    items = listOf(
                        Material3MenuItemData(
                            title = { Text(text = stringResource(if (isExporting) R.string.exporting else R.string.export_cloud_original)) },
                            description = { Text(text = stringResource(R.string.export_cloud_original_desc)) },
                            icon = {
                                if (isExporting) {
                                    CircularProgressIndicator(modifier = Modifier.size(24.dp), strokeWidth = 2.dp)
                                } else {
                                    Icon(painter = painterResource(R.drawable.file_export), contentDescription = null)
                                }
                            },
                            onClick = {
                                if (!isExporting) {
                                    ActionLog.tap(ActionId.SONGMENU_EXPORT)
                                    ensureMp3Folder { directoryUri ->
                                        onDismiss()
                                        AudioExportService.start(
                                            context = context,
                                            songId = song.id,
                                            songTitle = song.song.title,
                                            songArtist = song.artists.joinToString(", ") { it.name },
                                            songAlbum = song.song.albumName ?: "",
                                            artworkUrl = song.song.thumbnailUrl ?: "",
                                            targetDirectoryUri = directoryUri,
                                            exportAsVideo = false,
                                        )
                                    }
                                }
                            },
                        )
                    )
                )
            }
        }

        // Row 893: neither «Compartir» (no phone file) nor «Exportar» (a YouTube export) works for a cloud song.
        // Owner 2026-12-21: a phone file has nothing to export, and its «Compartir» is already in the grid above.
        if (enableExportAsMp3 && !isCloudTrack) {
            if (!isPhoneFile && !isPodcastEpisode) item { Spacer(modifier = Modifier.height(12.dp)) }
            if (!isPhoneFile && !isPodcastEpisode) item {
                Material3MenuGroup(
                    items = listOf(
                        when {
                            isExporting -> Material3MenuItemData(
                                title = { Text(text = stringResource(R.string.exporting)) },
                                icon = {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(24.dp),
                                        strokeWidth = 2.dp
                                    )
                                },
                                onClick = {}
                            )
                            else -> Material3MenuItemData(
                                title = { Text(text = stringResource(R.string.action_export)) },
                                description = { Text(text = stringResource(R.string.export_desc)) },
                                icon = {
                                    Icon(
                                        painter = painterResource(R.drawable.file_export),
                                        contentDescription = null,
                                    )
                                },
                                onClick = { ActionLog.tap(ActionId.SONGMENU_EXPORT); showExportFormatDialog = true }
                            )
                        }
                    )
                )
            }
        }

        // Owner 2026-12-21: the ringtone is cut from YouTube's stream or from a download / cache of it: nothing to cut for a
        // phone file, a podcast episode or a cloud song that is not downloaded.
        val canCutRingtone = !isPhoneFile && !isPodcastEpisode && (!isCloudTrack || download?.state == Download.STATE_COMPLETED)
        if (canCutRingtone) item { Spacer(modifier = Modifier.height(12.dp)) }

        if (canCutRingtone) item {
            Material3MenuGroup(
                items = listOf(
                    Material3MenuItemData(
                        title = { Text(text = stringResource(R.string.set_as_ringtone)) },
                        icon = {
                            Icon(
                                painter = painterResource(R.drawable.notification),
                                contentDescription = null,
                                modifier = Modifier.size(24.dp)
                            )
                        },
                        onClick = {
                            ActionLog.tap(ActionId.SONGMENU_SET_AS_RINGTONE)
                            // Always open the trimmer: WRITE_SETTINGS only gates the optional
                            // direct-apply step inside RingtoneHelper.downloadAndTrimAsRingtone;
                            // the success dialog offers the grant when it wasn't held.
                            ringtoneViewModel.showTrimmer(song.id, song.song.title, song.artists.joinToString { it.name }, song.song.duration)
                            onDismiss()
                        }
                    )
                )
            )
        }

        item { Spacer(modifier = Modifier.height(12.dp)) }

        item {
            Material3MenuGroup(
                items = buildList {
                    add(
                        Material3MenuItemData(
                            title = { Text(text = stringResource(R.string.view_artist)) },
                            showChevron = true,
                            description = { Text(text = song.artists.joinToString { it.name }) },
                            icon = {
                                Icon(
                                    painter = painterResource(R.drawable.artist),
                                    contentDescription = null,
                                )
                            },
                            onClick = {
                                ActionLog.tap(ActionId.SONGMENU_VIEW_ARTIST)
                                if (song.artists.size == 1) {
                                    val only = song.artists[0]
                                    scope.launch {
                                        val browseId = if (needsOnlineBrowseResolution(only.id)) {
                                            withContext(Dispatchers.IO) {
                                                resolveOnlineArtistBrowseId(only.name, only.id)
                                            }
                                        } else {
                                            only.id
                                        }
                                        if (!browseId.isNullOrBlank()) {
                                            navController.navigate("artist/$browseId")
                                        } else {
                                            navController.navigate(
                                                "search/${searchRouteArg(only.name)}"
                                            )
                                        }
                                        onDismiss()
                                    }
                                } else {
                                    showSelectArtistDialog = true
                                }
                            }
                        )
                    )
                    resolvedAlbum?.let { album ->
                        add(
                            Material3MenuItemData(
                                title = { Text(text = stringResource(R.string.view_album)) },
                                showChevron = true,
                                description = {
                                    if (album.title.isNotBlank()) {
                                        Text(text = album.title)
                                    }
                                },
                                icon = {
                                    Icon(
                                        painter = painterResource(R.drawable.album),
                                        contentDescription = null,
                                    )
                                },
                                onClick = {
                                    ActionLog.tap(ActionId.SONGMENU_VIEW_ALBUM)
                                    scope.launch {
                                        val browseId = if (needsOnlineBrowseResolution(album.id)) {
                                            val query = listOfNotNull(
                                                album.title.takeIf { it.isNotBlank() },
                                                song.artists.joinToString(" ") { it.name }
                                                    .takeIf { it.isNotBlank() },
                                            ).joinToString(" ")
                                            withContext(Dispatchers.IO) {
                                                resolveOnlineAlbumBrowseId(query, album.takeIf { song.id.isCloudMediaId() }, song.artists.map { it.name })?.let(iad1tya.echo.music.viewmodels.AlbumEditions::openId)
                                            }
                                        } else {
                                            iad1tya.echo.music.viewmodels.AlbumEditions.openId(album.id)
                                        }
                                        if (!browseId.isNullOrBlank()) {
                                            // Row 1039 (review 5): «Ver álbum» opens the known better edition, never a page on itself.
                                            navController.navigateOnce("album/$browseId")
                                        } else if (album.title.isNotBlank()) {
                                            navController.navigate(
                                                "search/${searchRouteArg(album.title)}"
                                            )
                                        }
                                        onDismiss()
                                    }
                                }
                            )
                        )
                    }
                    if (!isPhoneFile && !isPodcastEpisode) add(
                        Material3MenuItemData(
                            title = { Text(text = stringResource(R.string.refetch)) },
                            icon = {
                                Icon(
                                    painter = painterResource(R.drawable.sync),
                                    contentDescription = null,
                                    modifier = Modifier.graphicsLayer(rotationZ = rotationAnimation),
                                )
                            },
                            onClick = {
                                ActionLog.tap(ActionId.SONGMENU_REFETCH)
                                refetchIconDegree -= 360
                                // Metadata alone leaves the OLD audio in place — drop the cached stream too.
                                refetchSongAudio(
                                    context = context,
                                    database = database,
                                    downloadUtil = downloadUtil,
                                    songId = song.id,
                                    songTitle = song.song.title,
                                    isDownloaded = download != null,
                                    isCurrentlyPlaying = playerConnection.mediaMetadata.value?.id == song.id,
                                )
                                scope.launch(Dispatchers.IO) {
                                    YouTube.queue(listOf(song.id)).onSuccess {
                                        val newSong = it.firstOrNull()
                                        if (newSong != null) {
                                            database.transaction {
                                                update(song, newSong.toMediaMetadata())
                                            }
                                        }
                                    }
                                }
                            }
                        )
                    )
                    add(
                        Material3MenuItemData(
                            title = { Text(text = stringResource(R.string.details)) },
                            icon = {
                                Icon(
                                    painter = painterResource(R.drawable.info),
                                    contentDescription = null,
                                )
                            },
                            onClick = {
                                ActionLog.tap(ActionId.SONGMENU_DETAILS)
                                onDismiss()
                                bottomSheetPageState.show {
                                    ShowMediaInfo(song.id)
                                }
                            }
                        )
                    )
                }
            )
        }
    }
}
