package iad1tya.echo.music.ui.screens.library

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.navigation.NavController
import iad1tya.echo.music.LocalPlayerAwareWindowInsets
import iad1tya.echo.music.LocalPlayerConnection
import iad1tya.echo.music.R
import iad1tya.echo.music.db.entities.Song
import iad1tya.echo.music.extensions.toMediaItem
import iad1tya.echo.music.extensions.togglePlayPause
import iad1tya.echo.music.localmedia.LocalFolderTree
import iad1tya.echo.music.playback.queues.ListQueue
import iad1tya.echo.music.ui.component.LocalMenuState
import iad1tya.echo.music.ui.menu.SongMenu
import iad1tya.echo.music.ui.newui.AuraAppleCoverDividerInset
import iad1tya.echo.music.ui.newui.AuraAppleListRowFrame
import iad1tya.echo.music.ui.newui.AuraPalette
import iad1tya.echo.music.ui.newui.AuraSongRow
import iad1tya.echo.music.ui.newui.auraAppleDurationLabel
import iad1tya.echo.music.utils.ActionId
import iad1tya.echo.music.utils.ActionLog
import iad1tya.echo.music.viewmodels.LocalFoldersViewModel
import java.text.Collator
import java.util.Locale

/**
 * Owner 2026-12-21 («navegar la música del móvil por carpetas»): Biblioteca ▸ Local ▸ Carpetas. Folder by folder, the
 * subfolders first and then the songs right inside; «Reproducir» plays the folder with everything under it.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LocalFoldersScreen(
    navController: NavController,
    viewModel: LocalFoldersViewModel = hiltViewModel(),
) {
    val playerConnection = LocalPlayerConnection.current ?: return
    val menuState = LocalMenuState.current
    val haptic = LocalHapticFeedback.current
    val isPlaying by playerConnection.isPlaying.collectAsState()
    val mediaMetadata by playerConnection.mediaMetadata.collectAsState()
    val state by viewModel.state.collectAsState()
    val collator = remember { Collator.getInstance(Locale.getDefault()).apply { strength = Collator.PRIMARY } }

    // null = not chosen yet: the view opens at the deepest folder every song shares.
    var chosenPath by rememberSaveable { mutableStateOf<String?>(null) }
    val path = chosenPath ?: state.tree.start()
    val level = remember(state, path) { state.tree.level(path, collator) }
    val songsHere = remember(level, state) {
        level.songIds.mapNotNull { state.songs[it] }.sortedWith { a, b -> collator.compare(a.song.title, b.song.title) }
    }

    BackHandler(enabled = path.isNotEmpty()) {
        ActionLog.tap(ActionId.LOCAL_FOLDER_UP)
        chosenPath = LocalFolderTree.parent(path)
    }

    fun playAll() {
        val prefix = "$path/"
        val all = state.songs.values
            .mapNotNull { s -> state.tree.folderOf(s.id)?.let { f -> f to s } }
            .filter { (f, _) -> path.isEmpty() || f.equals(path, ignoreCase = true) || f.startsWith(prefix, ignoreCase = true) }
            .sortedWith { a, b ->
                val byFolder = collator.compare(a.first, b.first)
                if (byFolder != 0) byFolder else collator.compare(a.second.song.title, b.second.song.title)
            }
            .map { it.second.toMediaItem() }
        if (all.isEmpty()) return
        playerConnection.playQueue(
            ListQueue(
                title = path.substringAfterLast('/').ifEmpty { navController.context.getString(R.string.local_folders) },
                items = all,
                startIndex = 0,
                contextId = "local:music",
            ),
        )
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.surface,
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = path.substringAfterLast('/').ifEmpty { stringResource(R.string.local_folders) },
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                },
                navigationIcon = {
                    IconButton(
                        onClick = {
                            if (path.isNotEmpty()) {
                                ActionLog.tap(ActionId.LOCAL_FOLDER_UP)
                                chosenPath = LocalFolderTree.parent(path)
                            } else {
                                ActionLog.tap(ActionId.LOCAL_BACK)
                                navController.navigateUp()
                            }
                        },
                    ) {
                        Icon(painter = painterResource(R.drawable.arrow_back), contentDescription = stringResource(R.string.back_button_desc))
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = AuraPalette.Ground.copy(alpha = 0.88f),
                    titleContentColor = AuraPalette.OnGround,
                    navigationIconContentColor = AuraPalette.OnGround,
                ),
            )
        },
    ) { padding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(
                top = 8.dp,
                bottom = LocalPlayerAwareWindowInsets.current.asPaddingValues().calculateBottomPadding() + 20.dp,
            ),
        ) {
            if (path.isNotEmpty()) {
                item(key = "path") {
                    Text(
                        text = path.replace("/", " › "),
                        style = MaterialTheme.typography.bodySmall,
                        color = AuraPalette.OnGroundMuted,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                    )
                }
            }
            if (level.subfolders.isNotEmpty() || songsHere.isNotEmpty()) {
                item(key = "play") {
                    Button(
                        onClick = { ActionLog.tap(ActionId.LOCAL_FOLDER_PLAY); playAll() },
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                    ) {
                        Icon(painter = painterResource(R.drawable.play), contentDescription = null, modifier = Modifier.size(18.dp))
                        Text(text = stringResource(R.string.play), modifier = Modifier.padding(start = 8.dp))
                    }
                }
            } else if (!state.loading) {
                item(key = "empty") {
                    Text(
                        text = stringResource(R.string.local_folders_empty),
                        style = MaterialTheme.typography.bodyMedium,
                        color = AuraPalette.OnGroundMuted,
                        modifier = Modifier.padding(16.dp),
                    )
                }
            }
            items(level.subfolders, key = { "f:" + it.path }) { folder ->
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { ActionLog.tap(ActionId.LOCAL_FOLDER_OPEN); chosenPath = folder.path }
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                ) {
                    Icon(
                        painter = painterResource(R.drawable.folder),
                        contentDescription = null,
                        tint = AuraPalette.OnGroundMuted,
                        modifier = Modifier.size(40.dp),
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = folder.name,
                            style = MaterialTheme.typography.bodyLarge,
                            color = AuraPalette.OnGround,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = pluralStringResource(R.plurals.n_song, folder.songCount, folder.songCount),
                            style = MaterialTheme.typography.bodySmall,
                            color = AuraPalette.OnGroundMuted,
                        )
                    }
                }
            }
            itemsIndexed(songsHere, key = { _, s -> s.id }) { index, song ->
                FolderSongRow(
                    song = song,
                    showDivider = index < songsHere.lastIndex,
                    isActive = song.id == mediaMetadata?.id,
                    isPlaying = isPlaying,
                    onClick = {
                        ActionLog.tap(ActionId.LOCAL_FOLDER_SONG)
                        if (song.id == mediaMetadata?.id) {
                            playerConnection.player.togglePlayPause()
                        } else {
                            playerConnection.playQueue(
                                ListQueue(
                                    title = path.substringAfterLast('/').ifEmpty { navController.context.getString(R.string.local_folders) },
                                    items = songsHere.map { it.toMediaItem() },
                                    startIndex = index,
                                    contextId = "local:music",
                                ),
                            )
                        }
                    },
                    onMenu = { long ->
                        ActionLog.tap(ActionId.LOCAL_FOLDER_SONG_MENU)
                        if (long) haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        menuState.show {
                            SongMenu(originalSong = song, navController = navController, onDismiss = menuState::dismiss)
                        }
                    },
                )
            }
        }
    }
}

@Composable
private fun FolderSongRow(
    song: Song,
    showDivider: Boolean,
    isActive: Boolean,
    isPlaying: Boolean,
    onClick: () -> Unit,
    onMenu: (Boolean) -> Unit,
) {
    AuraAppleListRowFrame(showDivider = showDivider, dividerInset = AuraAppleCoverDividerInset) {
        AuraSongRow(
            title = song.song.title,
            subtitle = song.artists.joinToString { it.name },
            thumbnailUrl = song.song.thumbnailUrl,
            seed = song.id,
            isActive = isActive,
            isPlaying = isPlaying,
            liked = song.song.liked,
            explicit = song.song.explicit,
            inLibrary = song.song.inLibrary != null,
            durationLabel = auraAppleDurationLabel(song.song.duration.takeIf { it > 0 }),
            swipeMediaItem = song.toMediaItem(),
            onClick = onClick,
            onLongClick = { onMenu(true) },
            onMenuClick = { onMenu(false) },
        )
    }
}
