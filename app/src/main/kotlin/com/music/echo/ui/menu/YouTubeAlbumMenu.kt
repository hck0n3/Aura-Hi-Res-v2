

package iad1tya.echo.music.ui.menu

import iad1tya.echo.music.ui.component.MenuLikeButton
import iad1tya.echo.music.ui.component.MenuHeaderCover
import iad1tya.echo.music.ui.component.MenuHeader
import android.annotation.SuppressLint
import android.content.Intent
import android.content.res.Configuration
import android.widget.Toast
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.LocalContentColor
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.net.toUri
import androidx.media3.exoplayer.offline.Download
import androidx.media3.exoplayer.offline.DownloadRequest
import androidx.media3.exoplayer.offline.DownloadService
import androidx.navigation.NavController
import com.music.innertube.YouTube
import com.music.innertube.models.AlbumItem
import iad1tya.echo.music.LocalDatabase
import iad1tya.echo.music.LocalDownloadUtil
import iad1tya.echo.music.LocalListenTogetherManager
import iad1tya.echo.music.LocalPlayerConnection
import iad1tya.echo.music.R
import iad1tya.echo.music.applicationScope
import iad1tya.echo.music.ui.component.DefaultDialog
import iad1tya.echo.music.constants.ListItemHeight
import iad1tya.echo.music.constants.ListThumbnailSize
import iad1tya.echo.music.db.entities.AlbumWithSongs
import iad1tya.echo.music.db.entities.SpeedDialItem
import iad1tya.echo.music.db.entities.Song
import iad1tya.echo.music.extensions.toMediaItem
import iad1tya.echo.music.playback.ExoDownloadService
import iad1tya.echo.music.playback.queues.ListQueue
import iad1tya.echo.music.playback.queues.YouTubeAlbumRadio
import iad1tya.echo.music.ui.component.ListDialog
import iad1tya.echo.music.ui.component.Material3MenuGroup
import iad1tya.echo.music.ui.component.Material3MenuItemData
import iad1tya.echo.music.ui.component.NewAction
import iad1tya.echo.music.ui.component.NewActionGrid
import iad1tya.echo.music.ui.component.SongListItem
import iad1tya.echo.music.ui.component.YouTubeListItem
import iad1tya.echo.music.utils.ActionId
import iad1tya.echo.music.utils.ActionLog
import iad1tya.echo.music.utils.reportException
import iad1tya.echo.music.utils.rememberPreference
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@OptIn(ExperimentalMaterial3Api::class)
@SuppressLint("MutableCollectionMutableState")
@Composable
fun YouTubeAlbumMenu(
    albumItem: AlbumItem,
    navController: NavController,
    onDismiss: () -> Unit,
    /** Owner 2026-12-08, Novedades only: «No recomendar» also takes back the artist's likes and subscription (dislike/ArtistDrop.kt). */
    dropArtistToo: Boolean = false,
    /** Row 1039 (review 6): the album is another version picked in «Otras versiones»: «Ver álbum» opens it as itself. */
    asIs: Boolean = false,
) {
    val context = LocalContext.current
    val database = LocalDatabase.current
    val downloadUtil = LocalDownloadUtil.current
    val playerConnection = LocalPlayerConnection.current ?: return
    val asIsSourceRoute = if (asIs) iad1tya.echo.music.viewmodels.AlbumEditions.asIsSourceRoute(albumItem.id) else null
    val listenTogetherManager = LocalListenTogetherManager.current
    val isGuest = listenTogetherManager?.isInRoom == true && !listenTogetherManager.isHost
    val album by database.albumWithSongs(albumItem.id).collectAsState(initial = null)
    val isPinned by database.speedDialDao.isPinned(albumItem.id).collectAsState(initial = false)
    val coroutineScope = rememberCoroutineScope()
    val (enableExportAsMp3) = rememberPreference(key = iad1tya.echo.music.constants.EnableExportAsMp3Key, defaultValue = true)
    val exportAlbumMp3 = rememberMp3BatchExport(onStarted = onDismiss)

    LaunchedEffect(Unit) {
        database.album(albumItem.id).collect { album ->
            if (album == null) {
                YouTube
                    .album(albumItem.id)
                    .onSuccess { albumPage ->
                        database.transaction {
                            insert(albumPage)
                        }
                    }.onFailure {
                        reportException(it)
                    }
            }
        }
    }

    // Row 970 (Novedades screen audit #4): an album not in the database yet (a new release from Novedades, which carries no
    // playlist id) has no songs here until the fetch above lands, or ever if it fails. Reproducir, Aleatorio, Reproducir a
    // continuación, Añadir a la cola, Me gusta, Añadir a lista and Exportar read them and silently did nothing although the menu
    // closed. They now load the album on tap, as «Descargar» does, and say so when it cannot be loaded.
    suspend fun albumNow(): AlbumWithSongs? {
        album?.takeIf { it.songs.isNotEmpty() }?.let { return it }
        val stored = database.albumWithSongs(albumItem.id).first()
        stored?.takeIf { it.songs.isNotEmpty() }?.let { return it }
        val page = withContext(Dispatchers.IO) {
            YouTube.album(albumItem.id).onFailure { reportException(it) }.getOrNull()
        } ?: return null
        // A stored album with no songs (a Spotify import, a sync from another device) is updated: insert() ignores an existing row.
        database.withTransaction { if (stored == null) insert(page) else update(stored.album, page, stored.artists) }
        return database.albumWithSongs(albumItem.id).first()?.takeIf { it.songs.isNotEmpty() }
    }

    fun withAlbum(dismiss: Boolean, action: (AlbumWithSongs) -> Unit) {
        val loaded = album
        if (loaded != null && loaded.songs.isNotEmpty()) {
            action(loaded)
            if (dismiss) onDismiss()
            return
        }
        coroutineScope.launch {
            val now = albumNow()
            if (now == null) {
                Toast.makeText(context, context.getString(R.string.couldnt_load_album), Toast.LENGTH_SHORT).show()
                return@launch
            }
            action(now)
            if (dismiss) onDismiss()
        }
    }

    var downloadState by remember {
        mutableIntStateOf(Download.STATE_STOPPED)
    }

    LaunchedEffect(album) {
        val songs = album?.songs?.map { it.id } ?: return@LaunchedEffect
        downloadUtil.downloads.collect { downloads ->
            downloadState =
                if (songs.all { downloads[it]?.state == Download.STATE_COMPLETED }) {
                    Download.STATE_COMPLETED
                } else if (songs.all {
                        downloads[it]?.state == Download.STATE_QUEUED ||
                                downloads[it]?.state == Download.STATE_DOWNLOADING ||
                                downloads[it]?.state == Download.STATE_COMPLETED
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

    var showErrorPlaylistAddDialog by rememberSaveable {
        mutableStateOf(false)
    }

    val notAddedList by remember {
        mutableStateOf(mutableListOf<Song>())
    }

    AddToPlaylistDialog(
        isVisible = showChoosePlaylistDialog,
        onGetSong = { playlist ->
            // No remote add here: AddToPlaylistDialog is the single writer to the remote playlist
            // (it calls YouTube.addToPlaylist for every returned id). Adding the album here too
            // made every song land TWICE in a synced YouTube playlist.
            album?.songs?.map { it.id }.orEmpty().ifEmpty { albumNow()?.songs?.map { it.id }.orEmpty() }
        },
        onDismiss = { showChoosePlaylistDialog = false }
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
                    modifier = Modifier.clickable { ActionLog.tap(ActionId.YTALBUMMENU_PLAYLIST_ERROR_CLOSE); showErrorPlaylistAddDialog = false },
                )
            }

            items(notAddedList) { song ->
                SongListItem(song = song)
            }
        }
    }

    val dropArtist = remember(albumItem) { albumItem.artists?.firstOrNull { it.name.isNotBlank() } }
    // The artist's resolved id and its liked-song count, while the confirmation is shown.
    var dropTarget by remember { mutableStateOf<Pair<String, Int>?>(null) }
    dropTarget?.let { (artistId, likedCount) ->
        DefaultDialog(
            onDismiss = { dropTarget = null },
            title = { Text(text = stringResource(R.string.do_not_recommend)) },
            content = {
                Text(
                    text = pluralStringResource(R.plurals.do_not_recommend_drop_artist, likedCount, likedCount, dropArtist?.name.orEmpty()),
                    style = MaterialTheme.typography.bodyLarge,
                    modifier = Modifier.padding(horizontal = 18.dp),
                )
            },
            buttons = {
                TextButton(onClick = { dropTarget = null }) {
                    Text(text = stringResource(android.R.string.cancel))
                }
                TextButton(
                    onClick = {
                        dropTarget = null
                        val artistName = dropArtist?.name.orEmpty()
                        context.applicationScope.launch {
                            iad1tya.echo.music.dislike.DislikeStoreEntryPoint.get(context).dislikeAlbum(albumItem.id)
                            iad1tya.echo.music.dislike.ArtistDrop.apply(database, artistId, artistName)
                        }
                        onDismiss()
                    },
                ) {
                    Text(text = stringResource(android.R.string.ok))
                }
            },
        )
    }

    var showSelectArtistDialog by rememberSaveable {
        mutableStateOf(false)
    }

    if (showSelectArtistDialog) {
        ListDialog(
            onDismiss = { showSelectArtistDialog = false },
        ) {
            items(
                items = album?.artists.orEmpty().distinctBy { it.id },
                key = { it.id },
            ) { artist ->
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .height(ListItemHeight)
                        .clickable {
                            ActionLog.tap(ActionId.YTALBUMMENU_ARTIST_PICK)
                            if (artist.id != null) {
                                navController.navigate("artist/${artist.id}")
                            } else {
                                navController.navigate("search/${java.net.URLEncoder.encode(artist.name, "UTF-8")}")
                            }
                            showSelectArtistDialog = false
                            onDismiss()
                        }
                        .padding(horizontal = 12.dp),
                ) {
                    Box(
                        contentAlignment = Alignment.CenterStart,
                        modifier = Modifier
                            .fillParentMaxWidth()
                            .height(ListItemHeight)
                            .clickable {
                                ActionLog.tap(ActionId.YTALBUMMENU_ARTIST_PICK_DIALOG)
                                showSelectArtistDialog = false
                                onDismiss()
                                if (artist.id != null) {
                                    navController.navigate("artist/${artist.id}")
                                } else {
                                    navController.navigate("search/${java.net.URLEncoder.encode(artist.name, "UTF-8")}")
                                }
                            }
                            .padding(horizontal = 24.dp),
                    ) {
                        Text(
                            text = artist.name,
                            fontSize = 18.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
    }

    MenuHeader(
        title = albumItem.title,
        subtitle = albumItem.artists?.joinToString { it.name },
        meta = albumItem.year?.toString(),
        thumbnail = { MenuHeaderCover(thumbnailUrl = albumItem.thumbnail) },
        trailing = {
            MenuLikeButton(
                liked = album?.album?.bookmarkedAt != null,
                onClick = {
                    ActionLog.tap(ActionId.YTALBUMMENU_LIKE)
                    // A stored album is liked as it is (its songs are not needed); one not stored yet is loaded first.
                    val stored = album?.album
                    if (stored != null) {
                        database.query { stored.toggleLike().let(::update) }
                    } else {
                        withAlbum(dismiss = false) { loaded ->
                            database.query {
                                loaded.album.toggleLike().let(::update)
                            }
                        }
                    }
                },
            )
        },
    )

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
                // buildList, not listOfNotNull(if (!isGuest) { play; shuffle } else null, ...):
                // a Kotlin block evaluates to its LAST expression, so the Play action was built
                // and silently discarded, leaving the grid with [Shuffle][Share] + an empty slot.
                actions = buildList {
                    if (!isGuest) {
                        add(NewAction(
                            icon = {
                                Icon(
                                    painter = painterResource(R.drawable.play),
                                    contentDescription = null,
                                    modifier = Modifier.size(24.dp),
                                )
                            },
                            text = stringResource(R.string.play),
                            onClick = {
                                ActionLog.tap(ActionId.YTALBUMMENU_PLAY)
                                withAlbum(dismiss = true) { loaded ->
                                    // Ronda 10 (dueño: "la cola inteligente me combina generos que ni
                                    // por cerca") — ver el mismo fix/comentario en Items.kt.
                                    playerConnection.playQueue(
                                        YouTubeAlbumRadio(
                                            albumItem.playlistId.ifBlank { loaded.album.playlistId.orEmpty() },
                                            contextId = iad1tya.echo.music.playback.ShuffleContexts.album(albumItem.id),
                                            // Row 1039 (review 8): an «Otras versiones» item played as itself keeps that page.
                                            sourceRoute = asIsSourceRoute,
                                        ),
                                    )
                                }
                            }
                        ))
                        add(NewAction(
                            icon = {
                                Icon(
                                    painter = painterResource(R.drawable.shuffle),
                                    contentDescription = null,
                                    modifier = Modifier.size(24.dp),
                                )
                            },
                            text = stringResource(R.string.shuffle),
                            onClick = {
                                ActionLog.tap(ActionId.YTALBUMMENU_SHUFFLE)
                                withAlbum(dismiss = true) { loaded ->
                                    val albumPlaylistId = albumItem.playlistId.ifBlank { loaded.album.playlistId.orEmpty() }
                                    if (albumPlaylistId.isNotBlank()) {
                                        playerConnection.service.getAutomix(albumPlaylistId)
                                    }
                                    playerConnection.playQueue(
                                        ListQueue(
                                            title = loaded.album.title,
                                            items = loaded.songs.shuffled().map(Song::toMediaItem),
                                            // See AlbumMenu: without this the mode stays OFF and the
                                            // scramble is frozen, bypassing the whole anti-repeat system.
                                            startShuffled = true,
                                            sourceRoute = asIsSourceRoute,
                                        )
                                    )
                                }
                            }
                        ))
                    }
                    add(NewAction(
                        icon = {
                            Icon(
                                painter = painterResource(R.drawable.share),
                                contentDescription = null,
                                modifier = Modifier.size(24.dp),
                            )
                        },
                        text = stringResource(R.string.share),
                        onClick = {
                            ActionLog.tap(ActionId.YTALBUMMENU_SHARE)
                            onDismiss()
                            // Prefer the resolved album's playlistId (from the DB fetch) when the passed-in
                            // AlbumItem has none (e.g. the Release Radar shelf), so the share URL isn't broken.
                            val pid = albumItem.playlistId.ifBlank { album?.album?.playlistId.orEmpty() }
                            val shareText = iad1tya.echo.music.utils.ShareLinks.albumShareText(
                                pid, albumItem.browseId, albumItem.title, albumItem.artists.orEmpty().map { it.name },
                            )
                            val intent = Intent().apply {
                                action = Intent.ACTION_SEND
                                type = "text/plain"
                            putExtra(Intent.EXTRA_TEXT, shareText)
                            }
                            context.startActivity(Intent.createChooser(intent, null))
                        }
                    ))
                },
                modifier = Modifier.padding(bottom = 12.dp),
                columns = if (isGuest) 1 else 3
            )
        }
        item {
            Material3MenuGroup(
                items = listOfNotNull(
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
                                ActionLog.tap(ActionId.YTALBUMMENU_PLAY_NEXT)
                                withAlbum(dismiss = true) { loaded ->
                                    playerConnection.playNext(loaded.songs.map { it.toMediaItem() })
                                }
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
                                ActionLog.tap(ActionId.YTALBUMMENU_ADD_TO_QUEUE)
                                withAlbum(dismiss = true) { loaded ->
                                    playerConnection.addToQueue(loaded.songs.map { it.toMediaItem() })
                                }
                            }
                        )
                    } else null,
                    Material3MenuItemData(
                        title = { Text(text = stringResource(R.string.do_not_recommend)) },
                        description = { Text(text = stringResource(R.string.do_not_recommend_album_desc)) },
                        icon = {
                            Icon(
                                painter = painterResource(R.drawable.thumb_down),
                                contentDescription = null,
                            )
                        },
                        onClick = {
                            ActionLog.tap(ActionId.YTALBUMMENU_DO_NOT_RECOMMEND)
                            val artist = dropArtist
                            if (dropArtistToo && artist != null) {
                                coroutineScope.launch {
                                    val artistId = artist.id?.takeIf { it.isNotBlank() }
                                        ?: withContext(Dispatchers.IO) { database.followedArtistByName(artist.name)?.id }
                                    if (artistId == null) {
                                        iad1tya.echo.music.dislike.DislikeStoreEntryPoint.get(context).dislikeAlbum(albumItem.id)
                                        onDismiss()
                                    } else {
                                        dropTarget = artistId to iad1tya.echo.music.dislike.ArtistDrop.likedSongCount(database, artistId, artist.name)
                                    }
                                }
                            } else {
                                coroutineScope.launch {
                                    iad1tya.echo.music.dislike.DislikeStoreEntryPoint.get(context).dislikeAlbum(albumItem.id)
                                }
                                onDismiss()
                            }
                        }
                    ),
                    Material3MenuItemData(
                        title = { Text(text = stringResource(R.string.add_to_playlist)) },
                        icon = {
                            Icon(
                                painter = painterResource(R.drawable.playlist_add),
                                contentDescription = null,
                            )
                        },
                        onClick = {
                            ActionLog.tap(ActionId.YTALBUMMENU_ADD_TO_PLAYLIST)
                            showChoosePlaylistDialog = true
                        }
                    ),
                )
            )
        }

        item { Spacer(modifier = Modifier.height(12.dp)) }

        item {
            Material3MenuGroup(
                items = listOfNotNull(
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
                                    ActionLog.tap(ActionId.YTALBUMMENU_REMOVE_DOWNLOAD)
                                    album?.songs?.forEach { song ->
                                        DownloadService.sendRemoveDownload(
                                            context,
                                            ExoDownloadService::class.java,
                                            song.id,
                                            false,
                                        )
                                    }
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
                                    ActionLog.tap(ActionId.YTALBUMMENU_CANCEL_DOWNLOAD)
                                    album?.songs?.forEach { song ->
                                        DownloadService.sendRemoveDownload(
                                            context,
                                            ExoDownloadService::class.java,
                                            song.id,
                                            false,
                                        )
                                    }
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
                                    ActionLog.tap(ActionId.YTALBUMMENU_DOWNLOAD)
                                    coroutineScope.launch {
                                        val local = album?.songs.orEmpty()
                                        if (local.isNotEmpty()) {
                                            local.forEach { song ->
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
                                            onDismiss()
                                            return@launch
                                        }
                                        val page = withContext(Dispatchers.IO) {
                                            YouTube.album(albumItem.id).getOrNull()
                                        }
                                        val remote = page?.songs.orEmpty()
                                        if (page == null || remote.isEmpty()) {
                                            Toast.makeText(
                                                context,
                                                context.getString(R.string.playlist_download_empty),
                                                Toast.LENGTH_SHORT,
                                            ).show()
                                            return@launch
                                        }
                                        database.transaction { insert(page) }
                                        remote.forEach { song ->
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
                                        onDismiss()
                                    }
                                }
                            )
                        }
                    },
                    // «Exportar todo a MP3» (dueño, 2026-10-18): el álbum / EP / sencillo entero a una carpeta, con etiquetas y portada.
                    // Misma categoría que «Descargar» (2026-10-20): un solo grupo «Descargas / Exportar».
                    if (enableExportAsMp3) {
                        Material3MenuItemData(
                            title = { Text(text = stringResource(R.string.export_all_mp3_title)) },
                            icon = {
                                Icon(
                                    painter = painterResource(R.drawable.file_export),
                                    contentDescription = null,
                                )
                            },
                            onClick = {
                                ActionLog.tap(ActionId.YTALBUMMENU_EXPORT_ALL_MP3)
                                withAlbum(dismiss = false) { loaded -> exportAlbumMp3(loaded.songs.map { it.toMp3ExportTrack() }) }
                            },
                        )
                    } else null,
                )
            )
        }

        item { Spacer(modifier = Modifier.height(12.dp)) }
        item {
            Material3MenuGroup(
                items = listOfNotNull(
                    Material3MenuItemData(
                        title = { Text(text = stringResource(R.string.view_album)) },
                        description = { Text(text = albumItem.title, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                        icon = {
                            Icon(
                                painter = painterResource(R.drawable.album),
                                contentDescription = null,
                            )
                        },
                        showChevron = true,
                        onClick = {
                            ActionLog.tap(ActionId.YTALBUMMENU_VIEW_ALBUM)
                            navController.navigate("album/${albumItem.id}" + if (asIs) "?asIs=true" else "")
                            onDismiss()
                        }
                    ),
                    albumItem.artists?.takeIf { it.isNotEmpty() }?.let { artists ->
                        Material3MenuItemData(
                            title = { Text(text = stringResource(R.string.view_artist)) },
                            description = { Text(text = artists.joinToString { it.name }, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                            icon = {
                                Icon(
                                    painter = painterResource(R.drawable.artist),
                                    contentDescription = null,
                                )
                            },
                            showChevron = true,
                            onClick = {
                                ActionLog.tap(ActionId.YTALBUMMENU_VIEW_ARTIST)
                                if (artists.size == 1) {
                                    if (artists[0].id != null) {
                                        navController.navigate("artist/${artists[0].id}")
                                    } else {
                                        navController.navigate("search/${java.net.URLEncoder.encode(artists[0].name, "UTF-8")}")
                                    }
                                    onDismiss()
                                } else {
                                    showSelectArtistDialog = true
                                }
                            }
                        )
                    },
                    // Biblioteca ▸ Fijados (owner 2026-10-20).
                    albumPinMenuItem(
                        id = albumItem.id,
                        title = albumItem.title,
                        artists = albumItem.artists.orEmpty().map { it.name },
                        thumbnailUrl = albumItem.thumbnail,
                        playlistId = albumItem.playlistId,
                        onDismiss = onDismiss,
                    ),
                )
            )
        }
    }
}
