

package iad1tya.echo.music.ui.menu

import iad1tya.echo.music.ui.component.MenuLikeButton
import iad1tya.echo.music.ui.component.MenuHeaderCover
import iad1tya.echo.music.ui.component.MenuHeader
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
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import kotlinx.coroutines.flow.map
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.music.innertube.models.ArtistItem
import iad1tya.echo.music.LocalDatabase
import iad1tya.echo.music.LocalListenTogetherManager
import iad1tya.echo.music.LocalPlayerConnection
import iad1tya.echo.music.R
import iad1tya.echo.music.applicationScope
import iad1tya.echo.music.utils.ActionId
import iad1tya.echo.music.utils.ActionLog
import iad1tya.echo.music.utils.toggleArtistFollow
import iad1tya.echo.music.db.entities.SpeedDialItem
import iad1tya.echo.music.db.entities.ArtistEntity
import iad1tya.echo.music.playback.queues.ArtistRadioShaper
import iad1tya.echo.music.ui.component.Material3MenuGroup
import iad1tya.echo.music.ui.component.Material3MenuItemData
import iad1tya.echo.music.ui.component.NewAction
import iad1tya.echo.music.ui.component.NewActionGrid
import iad1tya.echo.music.ui.component.YouTubeListItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)

@Composable
fun YouTubeArtistMenu(
    artist: ArtistItem,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val database = LocalDatabase.current
    val playerConnection = LocalPlayerConnection.current ?: return
    // Same definition as the artist page (ArtistViewModel.isSubscribed): any spelling of the channel id counts.
    val isSubscribed by database.isAnyArtistFollowed(iad1tya.echo.music.utils.ArtistSyncPolicy.aliasIds(artist.id))
        .collectAsState(initial = false)
    iad1tya.echo.music.utils.LearnArtistChannel(database, artist.id, artist.title, artist.channelId)
    val followInFlight = remember(artist.id) { java.util.concurrent.atomic.AtomicBoolean(false) }
    val listenTogetherManager = LocalListenTogetherManager.current
    val isGuest = listenTogetherManager?.isInRoom == true && !listenTogetherManager.isHost
    val isPinned by database.speedDialDao.isPinned(artist.id).collectAsState(initial = false)
    // Owner 2026-12-17: whether this artist is in «No recomendar» (live), for the row's on state and its undo.
    val isDisliked by remember(artist.id) {
        iad1tya.echo.music.dislike.DislikeStoreEntryPoint.get(context).disliked.map { artist.id in it.artists }
    }.collectAsState(initial = false)

    MenuHeader(
        title = artist.title,
        thumbnail = { MenuHeaderCover(thumbnailUrl = artist.thumbnail, circle = true) },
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
                        artist.radioEndpoint?.let { watchEndpoint ->
                            add(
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
                                        ActionLog.tap(ActionId.YTARTMENU_START_RADIO)
                                        playerConnection.playQueue(
                                            ArtistRadioShaper.queue(context, watchEndpoint, artist.id, artist.title),
                                        )
                                        onDismiss()
                                    }
                                )
                            )
                        }
                    }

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
                                ActionLog.tap(ActionId.YTARTMENU_SHARE)
                                val intent = Intent().apply {
                                    action = Intent.ACTION_SEND
                                    type = "text/plain"
                                    putExtra(Intent.EXTRA_TEXT, iad1tya.echo.music.utils.ShareLinks.artistShareText(artist.id, artist.title))
                                }
                                context.startActivity(Intent.createChooser(intent, null))
                                onDismiss()
                            }
                        )
                    )
                },
                modifier = Modifier.padding(bottom = 12.dp),
                columns = if (isGuest) 1 else 3
            )
        }

        item {
            Material3MenuGroup(
                items = listOf(
                    Material3MenuItemData(
                        title = {
                            Text(text = if (isSubscribed) stringResource(R.string.subscribed) else stringResource(R.string.subscribe))
                        },
                        icon = {
                            Icon(
                                painter = painterResource(
                                    if (isSubscribed) {
                                        R.drawable.subscribed
                                    } else {
                                        R.drawable.subscribe
                                    }
                                ),
                                contentDescription = null,
                            )
                        },
                        onClick = {
                            ActionLog.tap(ActionId.YTARTMENU_SUBSCRIBE)
                            // Application scope: the menu can close right after the tap and the tap must still land.
                            // Row 716: one tap at a time, and only against the state shown (checked in the toggle's
                            // own transaction).
                            val shownFollowed = isSubscribed
                            if (followInFlight.compareAndSet(false, true)) {
                                context.applicationScope.launch(Dispatchers.IO) {
                                    try {
                                        database.toggleArtistFollow(
                                            artist.id,
                                            ArtistEntity(
                                                id = artist.id,
                                                name = artist.title,
                                                channelId = artist.channelId,
                                                thumbnailUrl = artist.thumbnail,
                                            ),
                                            shownFollowed = shownFollowed,
                                        )
                                    } finally {
                                        followInFlight.set(false)
                                    }
                                }
                            }
                        }
                    ),
                    // Owner 2026-12-17: shows when it is on (like «Suscrito») and a second tap undoes it.
                    Material3MenuItemData(
                        title = {
                            Text(text = stringResource(if (isDisliked) R.string.do_not_recommend_active else R.string.do_not_recommend))
                        },
                        description = {
                            Text(
                                text = stringResource(
                                    if (isDisliked) R.string.do_not_recommend_artist_active_desc else R.string.do_not_recommend_artist_desc,
                                ),
                            )
                        },
                        icon = {
                            Icon(
                                painter = painterResource(R.drawable.thumb_down),
                                contentDescription = null,
                                tint = if (isDisliked) MaterialTheme.colorScheme.primary else androidx.compose.material3.LocalContentColor.current,
                            )
                        },
                        cardColors = if (isDisliked) {
                            androidx.compose.material3.CardDefaults.cardColors(
                                containerColor = MaterialTheme.colorScheme.primaryContainer,
                                contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                            )
                        } else {
                            null
                        },
                        onClick = {
                            ActionLog.tap(ActionId.YTARTMENU_DO_NOT_RECOMMEND)
                            val wasDisliked = isDisliked
                            // Application scope: the menu closes right after the tap and the undo must still finish (row 2010).
                            context.applicationScope.launch {
                                val store = iad1tya.echo.music.dislike.DislikeStoreEntryPoint.get(context)
                                if (wasDisliked) iad1tya.echo.music.dislike.ArtistDrop.undo(store, database, artist.id) else store.dislikeArtist(artist.id)
                            }
                            onDismiss()
                        }
                    ),
                    // Biblioteca ▸ Fijados (owner 2026-10-20).
                    artistPinMenuItem(
                        id = artist.id,
                        name = artist.title,
                        thumbnailUrl = artist.thumbnail,
                        onDismiss = onDismiss,
                    ),
                )
            )
        }
    }
}
