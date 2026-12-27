package iad1tya.echo.music.ui.screens.library

import android.text.format.Formatter
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.navigation.NavController
import iad1tya.echo.music.LocalPlayerAwareWindowInsets
import iad1tya.echo.music.LocalPlayerConnection
import iad1tya.echo.music.R
import iad1tya.echo.music.extensions.toMediaItem
import iad1tya.echo.music.localmedia.OwnTrack
import iad1tya.echo.music.localmedia.songsTwice
import iad1tya.echo.music.localmedia.toOwnTrack
import iad1tya.echo.music.playback.queues.ListQueue
import iad1tya.echo.music.ui.component.LocalMenuState
import iad1tya.echo.music.ui.menu.SongMenu
import iad1tya.echo.music.ui.newui.AuraCover
import iad1tya.echo.music.ui.newui.AuraPalette
import iad1tya.echo.music.ui.newui.AuraShapes
import iad1tya.echo.music.ui.newui.AuraType
import iad1tya.echo.music.utils.ActionId
import iad1tya.echo.music.utils.ActionLog
import iad1tya.echo.music.viewmodels.LocalFoldersViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Row 2323, the design the owner picked («1. Tarjetas lado a lado»): each song that is on the phone more than once, its
 * copies side by side with the best one first. It only shows them: nothing here deletes a file.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SongsTwiceScreen(navController: NavController, viewModel: LocalFoldersViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsState()
    val connection = LocalPlayerConnection.current ?: return
    val menuState = LocalMenuState.current
    val context = LocalContext.current
    // Null while they are looked for.
    val found by produceState<List<List<OwnTrack>>?>(null, state) {
        if (!state.loading) value = withContext(Dispatchers.Default) { songsTwice(state.songs.values.map { it.toOwnTrack() }) }
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.surface,
        topBar = {
            TopAppBar(
                title = {},
                navigationIcon = {
                    IconButton(onClick = { ActionLog.tap(ActionId.OWN_TWICE_BACK); navController.navigateUp() }) {
                        Icon(painterResource(R.drawable.arrow_back), contentDescription = stringResource(R.string.back_button_desc))
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = AuraPalette.Ground.copy(alpha = 0.88f),
                    navigationIconContentColor = AuraPalette.OnGround,
                ),
            )
        },
    ) { padding ->
        val groups = found ?: return@Scaffold
        LazyVerticalGrid(
            columns = GridCells.Adaptive(minSize = 340.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(
                start = 16.dp, end = 16.dp, top = 4.dp,
                bottom = LocalPlayerAwareWindowInsets.current.asPaddingValues().calculateBottomPadding() + 20.dp,
            ),
        ) {
            item(key = "head", span = { GridItemSpan(maxLineSpan) }) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.padding(bottom = 8.dp)) {
                    Text(
                        if (groups.isEmpty()) stringResource(R.string.own_twice_none)
                        else pluralStringResource(R.plurals.own_twice_title, groups.size, groups.size),
                        style = AuraType.ScreenTitle, color = AuraPalette.OnGround,
                    )
                    Text(
                        if (groups.isEmpty()) stringResource(R.string.own_twice_none_desc)
                        else stringResource(R.string.own_twice_extra, Formatter.formatShortFileSize(context, groups.sumOf { g -> g.drop(1).sumOf { it.bytes } })),
                        style = AuraType.RowSubtitle, color = AuraPalette.OnGroundMuted,
                    )
                }
            }
            items(groups, key = { it.first().id }) { copies ->
                CopiesCard(
                    copies = copies,
                    cover = state.songs[copies.first().id]?.song?.thumbnailUrl,
                    folderOf = { state.tree.folderOf(it).orEmpty() },
                    onPlay = { copy ->
                        ActionLog.tap(ActionId.OWN_TWICE_PLAY)
                        state.songs[copy.id]?.let { connection.playQueue(ListQueue(title = it.song.title, items = listOf(it.toMediaItem()), contextId = "local:music")) }
                    },
                    onMenu = { copy ->
                        ActionLog.tap(ActionId.OWN_TWICE_MENU)
                        state.songs[copy.id]?.let { song ->
                            menuState.show { SongMenu(originalSong = song, navController = navController, onDismiss = menuState::dismiss) }
                        }
                    },
                )
            }
        }
    }
}

@Composable
private fun CopiesCard(copies: List<OwnTrack>, cover: String?, folderOf: (String) -> String, onPlay: (OwnTrack) -> Unit, onMenu: (OwnTrack) -> Unit) {
    Surface(shape = AuraShapes.Card, color = AuraPalette.SurfaceFill, border = BorderStroke(1.dp, AuraPalette.SurfaceLine)) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            val song = copies.first()
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                AuraCover(thumbnailUrl = cover, size = 60.dp, seed = song.id)
                Column(Modifier.weight(1f)) {
                    Text(song.title, style = AuraType.RowTitle, color = AuraPalette.OnGround)
                    Text(
                        "${song.artists.joinToString { it.name }} · ${pluralStringResource(R.plurals.own_twice_copies, copies.size, copies.size)}",
                        style = AuraType.RowSubtitle, color = AuraPalette.OnGroundMuted,
                    )
                }
            }
            // Two to a line: a third copy goes below, not into a sliver.
            copies.chunked(2).forEach { line ->
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.height(IntrinsicSize.Min)) {
                    line.forEach { copy ->
                        CopyPart(copy, best = copy === song, folder = folderOf(copy.id), onPlay = { onPlay(copy) }, onMenu = { onMenu(copy) }, modifier = Modifier.weight(1f).fillMaxHeight())
                    }
                }
            }
        }
    }
}

@Composable
private fun CopyPart(copy: OwnTrack, best: Boolean, folder: String, onPlay: () -> Unit, onMenu: () -> Unit, modifier: Modifier) {
    val shape = RoundedCornerShape(14.dp)
    Surface(
        shape = shape,
        color = if (best) AuraPalette.Teal.copy(alpha = 0.14f) else AuraPalette.SurfaceFill,
        border = BorderStroke(1.dp, if (best) AuraPalette.Teal.copy(alpha = 0.7f) else AuraPalette.SurfaceLine),
        modifier = modifier.clip(shape).combinedClickable(onClick = onPlay, onLongClick = onMenu),
    ) {
        Column(Modifier.fillMaxWidth().padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(copy.quality, style = AuraType.QualityBadge, color = if (best) AuraPalette.Teal else AuraPalette.OnGroundMuted)
            Text(
                "${stringResource(if (best) R.string.own_twice_best else R.string.own_twice_copy)} · ${Formatter.formatShortFileSize(LocalContext.current, copy.bytes)}",
                style = AuraType.RowSubtitle, color = AuraPalette.OnGround,
            )
            if (folder.isNotEmpty()) Text(folder, style = AuraType.RowSubtitle, color = AuraPalette.OnGroundMuted)
        }
    }
}
