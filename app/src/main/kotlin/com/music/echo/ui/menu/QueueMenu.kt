

package iad1tya.echo.music.ui.menu

import iad1tya.echo.music.utils.searchRouteArg
import iad1tya.echo.music.ui.newui.navigateOnce
import iad1tya.echo.music.utils.makeTimeString
import iad1tya.echo.music.utils.joinByBullet
import iad1tya.echo.music.ui.component.MenuLikeButton
import iad1tya.echo.music.ui.component.MenuHeaderCover
import iad1tya.echo.music.ui.component.MenuHeader
import iad1tya.echo.music.utils.ShareLinks

import android.content.Intent
import android.content.res.Configuration
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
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
import coil3.compose.AsyncImage
import com.music.innertube.YouTube
import iad1tya.echo.music.LocalDatabase
import iad1tya.echo.music.LocalDownloadUtil
import iad1tya.echo.music.LocalPlayerConnection
import iad1tya.echo.music.LocalSyncUtils
import iad1tya.echo.music.R
import iad1tya.echo.music.applicationScope
import iad1tya.echo.music.constants.ListItemHeight
import iad1tya.echo.music.constants.ListThumbnailSize
import iad1tya.echo.music.extensions.toMediaItem
import iad1tya.echo.music.models.MediaMetadata
import iad1tya.echo.music.models.rememberResolvedAlbum
import iad1tya.echo.music.models.toMediaMetadata
import iad1tya.echo.music.playback.ExoDownloadService
import iad1tya.echo.music.playback.queues.YouTubeQueue
import iad1tya.echo.music.ui.component.BottomSheetState
import iad1tya.echo.music.ui.component.ListDialog
import iad1tya.echo.music.ui.component.Material3MenuGroup
import iad1tya.echo.music.ui.component.Material3MenuItemData
import iad1tya.echo.music.ui.component.NewAction
import iad1tya.echo.music.ui.component.NewActionGrid
import iad1tya.echo.music.utils.listItemShape
import iad1tya.echo.music.utils.refetchSongAudio
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.launch
import iad1tya.echo.music.utils.isCloudMediaId
import iad1tya.echo.music.utils.isLocalMediaId
import iad1tya.echo.music.utils.ActionId
import iad1tya.echo.music.utils.ActionLog

@Composable
fun QueueMenu(
    mediaMetadata: MediaMetadata?,
    navController: NavController,
    playerBottomSheetState: BottomSheetState,
    onShowDetailsDialog: () -> Unit,
    onDismiss: () -> Unit,
) {
    mediaMetadata ?: return
    val context = LocalContext.current
    val database = LocalDatabase.current
    val playerConnection = LocalPlayerConnection.current ?: return
    val coroutineScope = rememberCoroutineScope()
    val openArtist = iad1tya.echo.music.ui.newui.rememberOpenArtist(navController)
    val syncUtils = LocalSyncUtils.current

    val librarySong by database.songWithEquivalent(mediaMetadata.id, mediaMetadata.title, mediaMetadata.artists.firstOrNull()?.name).collectAsState(initial = null)
    // Audit phase 2 (2026-12-17): songWithEquivalent may return ANOTHER row with the same title and artist (another video id,
    // a phone file). It may feed the album/artist lookups, but like / library state and actions use only this song's own row.
    val ownSong = librarySong?.takeIf { it.id == mediaMetadata.id }
    // Owner 2026-12-21 («que cada menú en cada pantalla tenga lógica»): a file on the phone, a cloud song or a podcast
    // episode has no YouTube id: no YouTube radio, download (a cloud song downloads, row 893) or re-fetch for it.
    val isCloudSong = mediaMetadata.id.isCloudMediaId()
    val isPhoneFile = (mediaMetadata.id.isLocalMediaId() || ownSong?.song?.isLocal == true) && !isCloudSong
    val isPodcastEpisode = mediaMetadata.id.startsWith("http", ignoreCase = true)
    val downloadUtil = LocalDownloadUtil.current
    val download by downloadUtil.getDownload(mediaMetadata.id)
        .collectAsState(initial = null)

    var refetchIconDegree by remember { mutableFloatStateOf(0f) }
    val rotationAnimation by animateFloatAsState(
        targetValue = refetchIconDegree,
        animationSpec = tween(durationMillis = 800),
        label = "",
    )

    val artists =
        remember(mediaMetadata.artists, librarySong) {
            mediaMetadata.artists.map { metadataArtist ->
                val resolvedId = metadataArtist.id ?: librarySong?.artists?.firstOrNull { it.name.equals(metadataArtist.name, ignoreCase = true) }?.id
                metadataArtist.copy(id = resolvedId)
            }
        }

    // Recover the album on-demand so "view album" appears even when the queue/radio/search renderer
    // omitted it (one-shot lookup, only when missing; true videos with no album stay hidden).
    val resolvedAlbum = rememberResolvedAlbum(
        songId = mediaMetadata.id,
        initial = mediaMetadata.album,
        dbAlbumId = librarySong?.song?.albumId,
        dbAlbumName = librarySong?.song?.albumName,
    )

    var showChoosePlaylistDialog by rememberSaveable {
        mutableStateOf(false)
    }

    var showDownloadChoiceDialog by rememberSaveable {
        mutableStateOf(false)
    }
    if (showDownloadChoiceDialog) {
        // The queue menu only ever downloads the audio, so only the audio is removed (as before).
        iad1tya.echo.music.ui.component.DownloadChoiceDialog(
            songs = listOf(mediaMetadata.id to false),
            onDismiss = { showDownloadChoiceDialog = false },
        )
    }

    AddToPlaylistDialog(
        isVisible = showChoosePlaylistDialog,
        onGetSong = {
            // withTransaction (suspending), NOT transaction {}: the latter posts to Room's
            // transaction executor and returns immediately, so the id could be handed back before
            // the song row is committed. AddToPlaylistDialog then inserts a PlaylistSongMap row
            // whose songId FK is ON DELETE CASCADE — if that wins the race, the whole @Transaction
            // addSongToPlaylist aborts and nothing is added, silently.
            database.withTransaction {
                insert(mediaMetadata)
            }
            // No remote add here: AddToPlaylistDialog is the single writer to the remote playlist
            // (it calls YouTube.addToPlaylist for every returned id, on the duplicate-confirm
            // branches too). Adding here as well made every song land TWICE in a synced YouTube
            // playlist, and "add anyway" issue two remote adds.
            listOf(mediaMetadata.id)
        },
        onDismiss = {
            showChoosePlaylistDialog = false
        }
    )

    var showSelectArtistDialog by rememberSaveable {
        mutableStateOf(false)
    }

    if (showSelectArtistDialog) {
        ListDialog(
            onDismiss = { showSelectArtistDialog = false },
        ) {
            items(artists) { artist ->
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .height(ListItemHeight)
                        .clickable {
                            ActionLog.tap(ActionId.QMENU_ARTIST_PICK)
                            val opened = {
                                showSelectArtistDialog = false
                                playerBottomSheetState.collapseAfterNavigate()
                                onDismiss()
                            }
                            if (artist.id != null) {
                                openArtist(artist.id, opened)
                            } else {
                                navController.navigate("search/${searchRouteArg(artist.name)}")
                                opened()
                            }
                        }
                        .padding(horizontal = 12.dp),
                ) {
                    Box(
                        modifier = Modifier.padding(8.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        AsyncImage(
                            model = null,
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

    
    MenuHeader(
        title = mediaMetadata.title,
        subtitle = mediaMetadata.artists.joinToString { it.name },
        meta = joinByBullet(makeTimeString(mediaMetadata.duration * 1000L), mediaMetadata.suggestedBy),
        thumbnail = { MenuHeaderCover(thumbnailUrl = mediaMetadata.thumbnailUrl) },
        trailing = {
            MenuLikeButton(
                liked = ownSong?.song?.liked == true,
                onClick = {
                    ActionLog.tap(ActionId.QMENU_LIBRARY_TOGGLE)
                    coroutineScope.launch(Dispatchers.IO) {
                        database.transaction {
                            if (ownSong == null) {
                                insert(mediaMetadata)
                            }
                        }
                        val song = database.song(mediaMetadata.id).firstOrNull()
                        song?.let {
                            val s = it.song.toggleLike()
                            database.query {
                                upsert(s) // insert-or-update so the like persists for not-yet-saved songs
                            }
                            syncUtils.likeSong(s)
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
                actions = listOfNotNull(
                    if (!isPhoneFile && !isCloudSong && !isPodcastEpisode) NewAction(
                        icon = {
                            Icon(
                                painter = painterResource(R.drawable.radio),
                                contentDescription = null,
                                modifier = Modifier.size(24.dp),
                            )
                        },
                        text = stringResource(R.string.start_radio),
                        onClick = {
                            ActionLog.tap(ActionId.QMENU_START_RADIO)
                            onDismiss()
                            playerConnection.playQueue(
                                YouTubeQueue.radio(mediaMetadata, similar = true)
                            )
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
                        onClick = { ActionLog.tap(ActionId.QMENU_ADD_TO_PLAYLIST); showChoosePlaylistDialog = true }
                    ),
                    // Row 893: a cloud song has no link to share and no file on the phone: no «Compartir» for it.
                    if (!mediaMetadata.id.isCloudMediaId()) NewAction(
                        icon = {
                            Icon(
                                painter = painterResource(R.drawable.share),
                                contentDescription = null,
                                modifier = Modifier.size(24.dp),
                            )
                        },
                        text = stringResource(R.string.share),
                        onClick = {
                            ActionLog.tap(ActionId.QMENU_SHARE)
                            // Row 520: link / MP3 / video, asked every time — except an exported video / local file (owner 2026-12-21),
                            // shared as that file at once.
                            coroutineScope.launch {
                                if (!iad1tya.echo.music.utils.shareSongFileDirectly(
                                        context,
                                        mediaMetadata.id,
                                        isLocalTrack = isPhoneFile,
                                    )
                                ) iad1tya.echo.music.ui.newui.ShareChoiceState.open(
                                    iad1tya.echo.music.ui.newui.ShareSongRequest(
                                        songId = mediaMetadata.id,
                                        title = mediaMetadata.title,
                                        artists = mediaMetadata.artists.map { it.name },
                                        album = mediaMetadata.album?.title.orEmpty(),
                                        thumbnailUrl = mediaMetadata.thumbnailUrl.orEmpty(),
                                        hasVideo = mediaMetadata.isVideoSong,
                                    ),
                                )
                                onDismiss()
                            }
                        }
                    ) else null
                ),
                modifier = Modifier.padding(bottom = 12.dp)
            )
        }

        
        item {
            Material3MenuGroup(
                items = listOfNotNull(
                    Material3MenuItemData(
                        title = { Text(text = stringResource(R.string.play_next)) },
                        icon = {
                            Icon(
                                painter = painterResource(R.drawable.playlist_play),
                                contentDescription = null,
                            )
                        },
                        onClick = {
                            ActionLog.tap(ActionId.QMENU_PLAY_NEXT)
                            onDismiss()
                            ownSong?.let {
                                playerConnection.playNext(it.toMediaItem())
                            } ?: run {
                                playerConnection.playNext(mediaMetadata.toMediaItem())
                            }
                        }
                    ),
                    Material3MenuItemData(
                        title = { Text(text = stringResource(R.string.add_to_queue)) },
                        icon = {
                            Icon(
                                painter = painterResource(R.drawable.queue_music),
                                contentDescription = null,
                            )
                        },
                        onClick = {
                            ActionLog.tap(ActionId.QMENU_ADD_TO_QUEUE)
                            onDismiss()
                            ownSong?.let {
                                playerConnection.addToQueue(it.toMediaItem())
                            } ?: run {
                                playerConnection.addToQueue(mediaMetadata.toMediaItem())
                            }
                        }
                    ),
                    // Row 861: the online menu's «Menos de esto» (YouTubeSongMenu, rows 721/803/852), same store edit and
                    // same «Deshacer»; YouTube catalogue songs only. The song stays in the queue and stays liked.
                    if (iad1tya.echo.music.dislike.SoftDislikeUndoRule.isYouTubeCatalogueSong(mediaMetadata.id, librarySong?.song?.takeIf { it.id == mediaMetadata.id }?.isLocal == true)) {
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
                                ActionLog.tap(ActionId.QMENU_LESS_LIKE_THIS)
                                val primary = artists.firstOrNull()
                                val artistKey = iad1tya.echo.music.reco.SoftDislikeRank.artistKey(
                                    iad1tya.echo.music.dislike.SoftDislikeUndoRule.youTubeArtistId(primary?.id),
                                    primary?.name,
                                )
                                val artistName = primary?.name
                                val songId = mediaMetadata.id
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

        if (!isPhoneFile && !isPodcastEpisode) item { Spacer(modifier = Modifier.height(12.dp)) }

        
        if (!isPhoneFile && !isPodcastEpisode) item {
            Material3MenuGroup(
                items = listOf(
                    when (download?.state) {
                        Download.STATE_COMPLETED -> {
                            Material3MenuItemData(
                                title = {
                                    Text(text = stringResource(R.string.remove_download))
                                },
                                icon = {
                                    Icon(
                                        painter = painterResource(R.drawable.offline),
                                        contentDescription = null,
                                        modifier = Modifier.size(24.dp)
                                    )
                                },
                                onClick = {
                                    ActionLog.tap(ActionId.QMENU_REMOVE_DOWNLOAD)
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
                                    ActionLog.tap(ActionId.QMENU_CANCEL_DOWNLOAD)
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
                                        modifier = Modifier.size(24.dp)
                                    )
                                },
                                onClick = {
                                    ActionLog.tap(ActionId.QMENU_DOWNLOAD)
                                    database.transaction {
                                        insert(mediaMetadata)
                                    }
                                    val downloadRequest =
                                        DownloadRequest
                                            .Builder(mediaMetadata.id, mediaMetadata.id.toUri())
                                            .setCustomCacheKey(mediaMetadata.id)
                                            .setData(mediaMetadata.title.toByteArray())
                                            .build()
                                    DownloadService.sendAddDownload(
                                        context,
                                        ExoDownloadService::class.java,
                                        downloadRequest,
                                        false,
                                    )
                                    iad1tya.echo.music.reco.SoftLikeLog.record(
                                        context, mediaMetadata.id, iad1tya.echo.music.reco.SoftLikeLog.Source.DOWNLOAD,
                                        mediaMetadata.artists.firstOrNull()?.id, mediaMetadata.artists.firstOrNull()?.name,
                                    ) // row 1675
                                }
                            )
                        }
                    }
                )
            )
        }

        item { Spacer(modifier = Modifier.height(12.dp)) }

        
        item {
            Material3MenuGroup(
                items = buildList {
                    if (artists.isNotEmpty()) {
                        add(
                            Material3MenuItemData(
                                title = { Text(text = stringResource(R.string.view_artist)) },
                                showChevron = true,
                                description = {
                                    Text(
                                        text = mediaMetadata.artists.joinToString { it.name },
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                },
                                icon = {
                                    Icon(
                                        painter = painterResource(R.drawable.artist),
                                        contentDescription = null,
                                        modifier = Modifier.size(24.dp)
                                    )
                                },
                                onClick = {
                                    ActionLog.tap(ActionId.QMENU_VIEW_ARTIST)
                                    if (mediaMetadata.artists.size == 1) {
                                        val resolvedArtistId = artists[0].id
                                        val opened = {
                                            playerBottomSheetState.collapseAfterNavigate()
                                            onDismiss()
                                        }
                                        if (resolvedArtistId != null) {
                                            openArtist(resolvedArtistId, opened)
                                        } else {
                                            navController.navigate("search/${searchRouteArg(artists[0].name)}")
                                            opened()
                                        }
                                    } else {
                                        showSelectArtistDialog = true
                                    }
                                }
                            )
                        )
                    }
                    resolvedAlbum?.let { album ->
                        add(
                            Material3MenuItemData(
                                title = { Text(text = stringResource(R.string.view_album)) },
                                showChevron = true,
                                description = {
                                    Text(
                                        text = album.title,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                },
                                icon = {
                                    Icon(
                                        painter = painterResource(R.drawable.album),
                                        contentDescription = null,
                                        modifier = Modifier.size(24.dp)
                                    )
                                },
                                onClick = {
                                    ActionLog.tap(ActionId.QMENU_VIEW_ALBUM)
                                    // Row 1039 (review 5): «Ver álbum» opens the known better edition, never a page on itself (review 6: the album the queue
                                    // was started from opens as itself).
                                    navController.navigateOnce("album/" + iad1tya.echo.music.viewmodels.AlbumEditions.playerPath(album.id, playerConnection.sourceRoute))
                                    playerBottomSheetState.collapseAfterNavigate()
                                    onDismiss()
                                }
                            )
                        )
                    }
                }
            )
        }

        item { Spacer(modifier = Modifier.height(12.dp)) }

        
        item {
            Material3MenuGroup(
                items = buildList {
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
                                ActionLog.tap(ActionId.QMENU_REFETCH)
                                refetchIconDegree -= 360
                                // Metadata alone leaves the OLD audio in place — drop the cached stream too.
                                // Runs even when this track isn't in the library (the update below can't).
                                refetchSongAudio(
                                    context = context,
                                    database = database,
                                    downloadUtil = downloadUtil,
                                    songId = mediaMetadata.id,
                                    songTitle = mediaMetadata.title,
                                    isDownloaded = download != null,
                                    isCurrentlyPlaying = playerConnection.mediaMetadata.value?.id == mediaMetadata.id,
                                )
                                coroutineScope.launch(Dispatchers.IO) {
                                    YouTube.queue(listOf(mediaMetadata.id)).onSuccess {
                                        val newSong = it.firstOrNull()
                                        // Captured before the transaction: its lambda runs later on the DB
                                        // executor, where a now-null librarySong meant an NPE (`!!`).
                                        val currentSong = ownSong
                                        if (newSong != null && currentSong != null) {
                                            database.transaction {
                                                update(currentSong, newSong.toMediaMetadata())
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
                                    modifier = Modifier.size(24.dp)
                                )
                            },
                            onClick = {
                                ActionLog.tap(ActionId.QMENU_DETAILS)
                                onShowDetailsDialog()
                                onDismiss()
                            }
                        )
                    )
                }
            )
        }
    }
}
