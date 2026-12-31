package iad1tya.echo.music.ui.tv

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.navigation.NavController
import iad1tya.echo.music.LocalPlayerConnection
import iad1tya.echo.music.R
import iad1tya.echo.music.ui.component.LocalMenuState
import iad1tya.echo.music.ui.menu.SongMenu
import iad1tya.echo.music.ui.newui.AuraIcons
import iad1tya.echo.music.ui.screens.library.AutoDeleteDialog
import iad1tya.echo.music.ui.screens.library.any
import iad1tya.echo.music.ui.screens.library.autoJoint
import iad1tya.echo.music.ui.screens.library.autoListRoute
import iad1tya.echo.music.ui.screens.library.autoRuleName
import iad1tya.echo.music.ui.screens.library.contextId
import iad1tya.echo.music.ui.screens.library.rememberAutoListDraft
import iad1tya.echo.music.ui.screens.library.rememberAutoListPlay
import iad1tya.echo.music.utils.ActionId
import iad1tya.echo.music.utils.ActionLog
import iad1tya.echo.music.viewmodels.OwnAutoListsViewModel

/** Row 2324 on the TV: the lists that fill themselves, a new one from the left column. */
@Composable
internal fun TvAutoListsScreen(navController: NavController, page: OwnAutoListsViewModel = hiltViewModel()) {
    val music by page.music.collectAsState()
    val lists by page.lists.collectAsState()
    val memory = rememberTvFocusMemory()
    memory.RestoreFocus(ready = true)
    TvCollectionLayout(
        coverUrl = null,
        seed = "own_auto",
        title = stringResource(R.string.own_auto_title),
        artistName = null,
        artistAvatar = null,
        onArtistClick = null,
        meta = stringResource(R.string.own_auto_new_line),
        backdropUrl = null,
        memory = memory,
        cover = { size -> TvIconPlate(icon = ImageVector.vectorResource(R.drawable.auto_awesome), size = size, shape = TvShapes.Card) },
        actions = {
            TvPillButton(
                text = stringResource(R.string.own_auto_new),
                modifier = Modifier.focusRequester(memory.fallback),
                onClick = { ActionLog.tap(ActionId.OWN_AUTO_NEW); navController.navigate(autoListRoute(page.source, OwnAutoListsViewModel.NEW)) },
            )
        },
        content = {
            items(lists.orEmpty(), key = { it.id }) { list ->
                val songs = remember(music, list) { music?.ruledBy(list.rules) }
                val open = {
                    ActionLog.tap(ActionId.OWN_AUTO_OPEN)
                    memory.key = list.id
                    navController.navigate(autoListRoute(page.source, list.id))
                }
                TvTrackRow(
                    title = list.title,
                    subtitle = songs?.let { pluralStringResource(R.plurals.n_song, it.size, it.size) },
                    thumbnailUrl = songs?.firstOrNull()?.song?.thumbnailUrl,
                    seed = list.id,
                    saved = false,
                    active = false,
                    modifier = Modifier.tvRemembered(memory, list.id),
                    onClick = open,
                    onLongClick = open,
                )
            }
        },
    )
}

/** The sentence of a list on the TV: each word is a button of the remote, and its songs go below. */
@Composable
internal fun TvAutoListScreen(navController: NavController, page: OwnAutoListsViewModel = hiltViewModel()) {
    val draft = rememberAutoListDraft(page, onGone = { navController.navigateUp() })
    val connection = LocalPlayerConnection.current ?: return
    val memory = rememberTvFocusMemory()
    memory.RestoreFocus(ready = draft != null)
    if (draft == null) return
    val r = LocalResources.current
    val menuState = LocalMenuState.current
    val isPlaying by connection.isEffectivelyPlaying.collectAsState(initial = false)
    val now by connection.mediaMetadata.collectAsState()
    val play = rememberAutoListPlay(draft)
    val playingThis = isPlaying && now != null && connection.shuffleContextId == draft.contextId
    var deleting by remember { mutableStateOf(false) }
    if (deleting) {
        AutoDeleteDialog(draft.title, onDelete = { deleting = false; navController.navigateUp(); page.delete() }, onDismiss = { deleting = false })
    }
    val cover = draft.songs.firstOrNull()?.song?.thumbnailUrl
    val count = draft.songs.size

    TvCollectionLayout(
        coverUrl = cover,
        seed = draft.contextId,
        title = draft.title.ifEmpty { stringResource(R.string.own_auto_new) },
        artistName = null,
        artistAvatar = null,
        onArtistClick = null,
        meta = if (draft.rules.isEmpty()) stringResource(R.string.own_auto_pick)
        else stringResource(R.string.own_auto_now, pluralStringResource(R.plurals.n_song, count, count)),
        backdropUrl = cover,
        memory = memory,
        cover = if (cover == null) {
            { size -> TvIconPlate(icon = ImageVector.vectorResource(R.drawable.auto_awesome), size = size, shape = TvShapes.Card) }
        } else {
            null
        },
        actions = {
            if (draft.saved != null) {
                TvPlayButton(
                    playing = playingThis,
                    contentDescription = stringResource(if (playingThis) R.string.pause else R.string.play),
                    playIcon = AuraIcons.Play,
                    pauseIcon = AuraIcons.Pause,
                    modifier = Modifier.focusRequester(memory.fallback),
                    place = memory.play,
                    onClick = {
                        ActionLog.tap(ActionId.OWN_AUTO_PLAY)
                        if (playingThis) connection.togglePlayPause() else if (count > 0) play(0)
                    },
                )
            }
            if (draft.changed && draft.rules.isNotEmpty()) {
                TvPillButton(
                    text = stringResource(if (draft.saved == null) R.string.own_auto_create else R.string.own_auto_save),
                    onClick = {
                        ActionLog.tap(ActionId.OWN_AUTO_SAVE)
                        page.save(draft.title, draft.rules)
                        if (draft.saved == null) navController.navigateUp()
                    },
                )
            }
            if (draft.saved != null) {
                TvPillButton(text = stringResource(R.string.own_auto_delete), onClick = { deleting = true })
            }
        },
        content = {
            item(key = "sentence") {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    itemVerticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 12.dp),
                ) {
                    draft.slots.forEachIndexed { at, slot ->
                        val joint = autoJoint(draft.slots, at, r)
                        Text(
                            if (at == 0) "${stringResource(R.string.own_auto_songs)} $joint" else joint,
                            style = TvType.Body, color = TvColors.OnGround,
                        )
                        TvPillButton(
                            text = slot.rule?.let { autoRuleName(it, r) } ?: stringResource(slot.kind.any),
                            active = slot.rule != null,
                            modifier = if (at == 0 && draft.saved == null) Modifier.focusRequester(memory.fallback) else Modifier,
                            onClick = { ActionLog.tap(ActionId.OWN_AUTO_WORD); draft.choose(at) },
                        )
                    }
                    TvPillButton(
                        text = "+ " + stringResource(R.string.own_auto_add),
                        onClick = { ActionLog.tap(ActionId.OWN_AUTO_ADD_RULE); draft.choose(null) },
                    )
                }
            }
            if (draft.rules.isNotEmpty() && count == 0) {
                item(key = "none") { TvMessage(stringResource(R.string.own_auto_none)) }
            }
            itemsIndexed(draft.songs, key = { _, s -> s.id }) { index, song ->
                TvTrackRow(
                    title = song.song.title,
                    subtitle = song.artists.joinToString { it.name },
                    thumbnailUrl = song.song.thumbnailUrl,
                    seed = song.id,
                    saved = song.song.liked,
                    active = song.id == now?.id,
                    explicit = song.song.explicit,
                    modifier = Modifier.tvRemembered(memory, song.id).tvFirstSong(memory.music, index == 0),
                    onClick = {
                        ActionLog.tap(ActionId.OWN_AUTO_SONG)
                        memory.key = song.id
                        if (song.id == now?.id) connection.togglePlayPause() else play(index)
                    },
                    onLongClick = {
                        ActionLog.tap(ActionId.OWN_AUTO_SONG_MENU)
                        memory.key = song.id
                        menuState.show { SongMenu(originalSong = song, navController = navController, onDismiss = menuState::dismiss) }
                    },
                )
            }
        },
    )
}
