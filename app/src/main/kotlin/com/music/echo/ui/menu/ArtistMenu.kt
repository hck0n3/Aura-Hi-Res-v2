

package iad1tya.echo.music.ui.menu

import androidx.compose.ui.res.pluralStringResource
import iad1tya.echo.music.ui.component.MenuLikeButton
import iad1tya.echo.music.ui.component.MenuHeaderCover
import iad1tya.echo.music.ui.component.MenuHeader
import iad1tya.echo.music.utils.ActionId
import iad1tya.echo.music.utils.ActionLog
import iad1tya.echo.music.utils.ShareLinks

import android.content.Intent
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
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import iad1tya.echo.music.LocalDatabase
import iad1tya.echo.music.applicationScope
import iad1tya.echo.music.utils.ArtistSyncPolicy
import iad1tya.echo.music.utils.OwnArtistFollow
import iad1tya.echo.music.utils.isNameFollowed
import iad1tya.echo.music.utils.toggleArtistFollow
import iad1tya.echo.music.utils.toggleOwnArtistFollow
import iad1tya.echo.music.LocalListenTogetherManager
import iad1tya.echo.music.LocalPlayerConnection
import iad1tya.echo.music.R
import iad1tya.echo.music.constants.ArtistSongSortType
import iad1tya.echo.music.localmedia.isLocalArtistId
import iad1tya.echo.music.db.entities.SpeedDialItem
import iad1tya.echo.music.db.entities.Artist
import iad1tya.echo.music.extensions.toMediaItem
import iad1tya.echo.music.playback.queues.ListQueue
import iad1tya.echo.music.ui.component.Material3MenuGroup
import iad1tya.echo.music.ui.component.Material3MenuItemData
import iad1tya.echo.music.ui.component.NewAction
import iad1tya.echo.music.ui.component.NewActionGrid
import iad1tya.echo.music.ui.component.rememberPlayedShuffleSet
import iad1tya.echo.music.ui.component.rememberShuffleMemoryPrompt
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun ArtistMenu(
    originalArtist: Artist,
    coroutineScope: CoroutineScope,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val database = LocalDatabase.current
    val playerConnection = LocalPlayerConnection.current ?: return
    val listenTogetherManager = LocalListenTogetherManager.current
    val isGuest = listenTogetherManager?.isInRoom == true && !listenTogetherManager.isHost
    val artistState = database.artist(originalArtist.id).collectAsState(initial = originalArtist)
    val artist = artistState.value ?: originalArtist
    val isPinned by database.speedDialDao.isPinned(artist.id).collectAsState(initial = false)
    // Row 716: same definition as the artist page (ArtistViewModel.isSubscribed): any spelling of the channel id counts.
    val isSubscribedById by database.isAnyArtistFollowed(ArtistSyncPolicy.aliasIds(artist.id))
        .collectAsState(initial = artist.artist.followedByUserAt != null)
    // Row 2330: an artist of the user's own files has no channel; its name tells.
    val isSubscribedByName by remember(artist.artist.isLocal, artist.artist.name) {
        if (artist.artist.isLocal) database.isNameFollowed(artist.artist.name) else flowOf(false)
    }.collectAsState(initial = false)
    val isSubscribed = isSubscribedById || isSubscribedByName
    iad1tya.echo.music.utils.LearnArtistChannel(database, artist.id, artist.artist.name)
    val followInFlight = remember(artist.id) { java.util.concurrent.atomic.AtomicBoolean(false) }
    // Enhanced Shuffle context for this menu's Shuffle action — must match ArtistScreen /
    // ArtistSongsScreen ("AR:" + the LOCAL artist row id) so all three share one no-repeat memory.
    // Never "PL:": DatabaseDao's startup orphan prune deletes every "PL:%" context with no matching
    // `playlist` row, which would erase the memory on each launch. Nothing prunes "AR:%".
    val menuShuffleContextId = "AR:" + artist.id
    val menuPlayedSet = rememberPlayedShuffleSet(menuShuffleContextId)
    // Hoisted out of the action list on purpose: the actions are built conditionally, and a
    // remember/rememberSaveable inside a conditional branch would lose its slot when the condition
    // flips. The sheet is only dismissed from inside the callback, so closing it can't kill the dialog.
    // The song list is loaded off the main thread, so the counters use the artist's own songCount.
    val onMenuShuffleClick = rememberShuffleMemoryPrompt(
        contextId = menuShuffleContextId,
        playedCount = minOf(menuPlayedSet.size, artist.songCount),
        totalCount = artist.songCount,
    ) { resetMemory ->
        coroutineScope.launch {
            val songs = withContext(Dispatchers.IO) {
                val all = database
                    .artistLibraryOrLikedSongs(artist.id, artist.artist.name)
                    .first()
                    .filter { it.song.isLocal || !isLocalArtistId(artist.id) }
                    .asReversed()
                // UNPLAYED-FIRST start: the opener is guaranteed to be an unheard song while any
                // remain. After a reset the memory is empty, so a plain shuffle already is that order.
                if (resetMemory) {
                    all.shuffled().map { it.toMediaItem() }
                } else {
                    val (unheard, heard) = all.partition { it.id !in menuPlayedSet }
                    (unheard.shuffled() + heard.shuffled()).map { it.toMediaItem() }
                }
            }
            playerConnection.playQueue(
                ListQueue(
                    title = artist.artist.name,
                    items = songs,
                    // Persistent per-artist no-repeat memory: without a contextId it lives only in RAM
                    // and dies with the process (app killed → the same songs come back next morning).
                    contextId = menuShuffleContextId,
                    // See AlbumMenu: without this the mode stays OFF and the scramble is frozen,
                    // bypassing the whole anti-repeat system.
                    startShuffled = true,
                ),
            )
        }
        onDismiss()
    }

    MenuHeader(
        title = artist.artist.name,
        meta = pluralStringResource(R.plurals.n_song, artist.songCount, artist.songCount),
        thumbnail = { MenuHeaderCover(thumbnailUrl = artist.artist.thumbnailUrl, circle = true) },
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
                actions = buildList {
                    if (!isGuest) {
                        if (artist.songCount > 0) {
                            add(
                                NewAction(
                                    icon = {
                                        Icon(
                                            painter = painterResource(R.drawable.play),
                                            contentDescription = null,
                                            modifier = Modifier.size(24.dp),
                                        )
                                    },
                                    text = stringResource(R.string.play),
                                    onClick = {
                                        ActionLog.tap(ActionId.ARTMENU_PLAY)
                                        coroutineScope.launch {
                                            val songs = withContext(Dispatchers.IO) {
                                                database
                                                    .artistLibraryOrLikedSongs(artist.id, artist.artist.name)
                                                    .first()
                                                    .filter { it.song.isLocal || !isLocalArtistId(artist.id) }
                                                    .asReversed()
                                                    .map { it.toMediaItem() }
                                            }
                                            playerConnection.playQueue(
                                                ListQueue(
                                                    title = artist.artist.name,
                                                    items = songs,
                                                ),
                                            )
                                        }
                                        onDismiss()
                                    }
                                )
                            )

                            add(
                                NewAction(
                                    icon = {
                                        Icon(
                                            painter = painterResource(R.drawable.shuffle),
                                            contentDescription = null,
                                            modifier = Modifier.size(24.dp),
                                        )
                                    },
                                    text = stringResource(R.string.shuffle),
                                    onClick = { ActionLog.tap(ActionId.ARTMENU_SHUFFLE); onMenuShuffleClick() }
                                )
                            )
                        }
                    }

                    if (artist.artist.isYouTubeArtist) {
                        add(
                            NewAction(
                                icon = {
                                    Icon(
                                        painter = painterResource(R.drawable.share),
                                        contentDescription = null,
                                        modifier = Modifier.size(24.dp),
                                    )
                                },
                                text = stringResource(R.string.share),
                                onClick = {
                                    ActionLog.tap(ActionId.ARTMENU_SHARE)
                                    onDismiss()
                                val intent = Intent().apply {
                                        action = Intent.ACTION_SEND
                                        type = "text/plain"
                                        putExtra(
                                            Intent.EXTRA_TEXT,
                                            ShareLinks.artistShareText(artist.id, artist.artist.name)
                                        )
                                    }
                                    context.startActivity(Intent.createChooser(intent, null))
                                }
                            )
                        )
                    }
                },
                modifier = Modifier.padding(bottom = 12.dp),
                columns = if (isGuest) 1 else 3
            )
        }

        // Row 1980: an artist only of the phone's or the cloud's files has no channel to follow (one followed before can still be left).
        if (!artist.artist.isLocal || isSubscribed || OwnArtistFollow.canFollowAgain(artist.artist.name)) item {
            Material3MenuGroup(
                items = listOf(
                    Material3MenuItemData(
                        title = {
                            Text(text = if (isSubscribed) stringResource(R.string.subscribed) else stringResource(R.string.subscribe))
                        },
                        icon = {
                            Icon(
                                painter = painterResource(if (isSubscribed) R.drawable.subscribed else R.drawable.subscribe),
                                contentDescription = null,
                            )
                        },
                        onClick = {
                            ActionLog.tap(ActionId.ARTMENU_SUBSCRIBE)
                            // Row 716: the shared alias-aware tap (toggleArtistFollow), one at a time and only against the
                            // state shown, on the application scope so it lands even if the menu closes.
                            val shownFollowed = isSubscribed
                            if (followInFlight.compareAndSet(false, true)) {
                                context.applicationScope.launch(Dispatchers.IO) {
                                    try {
                                        if (artist.artist.isLocal) database.toggleOwnArtistFollow(artist.artist, shownFollowed)
                                        else database.toggleArtistFollow(artist.id, artist.artist, shownFollowed = shownFollowed)
                                    } finally {
                                        followInFlight.set(false)
                                    }
                                }
                            }
                        }
                    )
                )
            )
        }

        // Biblioteca ▸ Fijados (owner 2026-10-20): pin the artist to the Library's lower part.
        item { Spacer(modifier = Modifier.height(12.dp)) }
        item {
            Material3MenuGroup(
                items = listOf(
                    artistPinMenuItem(
                        id = artist.id,
                        name = artist.artist.name,
                        thumbnailUrl = artist.artist.thumbnailUrl,
                        onDismiss = onDismiss,
                    ),
                ),
            )
        }
    }
}
