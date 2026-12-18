

package iad1tya.echo.music.ui.menu

import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import iad1tya.echo.music.utils.listItemShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import com.music.innertube.YouTube
import com.music.innertube.utils.parseCookieString
import iad1tya.echo.music.LocalDatabase
import iad1tya.echo.music.R
import iad1tya.echo.music.applicationScope
import iad1tya.echo.music.constants.AddToPlaylistSortDescendingKey
import iad1tya.echo.music.constants.AddToPlaylistSortTypeKey
import iad1tya.echo.music.constants.InnerTubeCookieKey
import iad1tya.echo.music.constants.ListThumbnailSize
import iad1tya.echo.music.constants.PlaylistSortType
import iad1tya.echo.music.db.entities.Playlist
import iad1tya.echo.music.ui.component.CreatePlaylistDialog
import iad1tya.echo.music.ui.component.DefaultDialog
import iad1tya.echo.music.ui.component.ListDialog
import iad1tya.echo.music.ui.component.ListItem
import iad1tya.echo.music.ui.component.RoomyPlaylistListItem
import iad1tya.echo.music.ui.component.SortHeader
import iad1tya.echo.music.ui.newui.AuraGlassCorner
import iad1tya.echo.music.ui.newui.AuraGlassRow
import iad1tya.echo.music.ui.newui.AuraGlassSlab
import iad1tya.echo.music.ui.newui.AuraPalette
import iad1tya.echo.music.ui.newui.AuraType
import iad1tya.echo.music.ui.newui.auraGlassSegment
import iad1tya.echo.music.ui.newui.auraFloatingTextFieldColors
import iad1tya.echo.music.ui.newui.rememberAuraPanelSkin
import iad1tya.echo.music.utils.rememberEnumPreference
import iad1tya.echo.music.utils.rememberPreference
import iad1tya.echo.music.viewmodels.PlaylistsViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import iad1tya.echo.music.utils.ActionId
import iad1tya.echo.music.utils.ActionLog

@Composable
fun AddToPlaylistDialog(
    isVisible: Boolean,
    allowSyncing: Boolean = true,
    initialTextFieldValue: String? = null,
    /**
     * The ids this dialog is about to add, when the caller already knows them without doing any
     * work (the player's current song, a song menu, a selection). Used ONLY to mark which playlists
     * already contain them.
     *
     * It is not derived from [onGetSong] on purpose: that callback is per-target-playlist and some
     * callers do real work in it (fetching a whole YouTube playlist, writing rows), so calling it
     * to draw a list would be a network round trip per row. Callers that cannot say cheaply pass
     * nothing and the list looks exactly as it did before.
     */
    songIdsForMembership: List<String>? = null,
    onGetSong: suspend (Playlist) -> List<String>, 
    onDismiss: () -> Unit,
    viewModel: PlaylistsViewModel = hiltViewModel()
) {
    val database = LocalDatabase.current
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    // Defaults MUST match PlaylistsViewModel.allPlaylists (LAST_UPDATED + descending), or the header
    // shows one sort while the list uses another. Recently-added-to playlists first by default.
    val (sortType, onSortTypeChange) = rememberEnumPreference(
        AddToPlaylistSortTypeKey,
        PlaylistSortType.LAST_UPDATED
    )
    val (sortDescending, onSortDescendingChange) = rememberPreference(
        AddToPlaylistSortDescendingKey,
        true
    )
    val playlists by viewModel.allPlaylists.collectAsState()
    val (innerTubeCookie) = rememberPreference(InnerTubeCookieKey, "")
    val isLoggedIn = remember(innerTubeCookie) {
        "SAPISID" in parseCookieString(innerTubeCookie)
    }
    var showCreatePlaylistDialog by rememberSaveable {
        mutableStateOf(false)
    }

    var showDuplicateDialog by remember {
        mutableStateOf(false)
    }
    var selectedPlaylist by remember {
        mutableStateOf<Playlist?>(null)
    }
    var songIds by remember {
        mutableStateOf<List<String>?>(null) 
    }
    var duplicates by remember {
        mutableStateOf(emptyList<String>())
    }
    var searchQuery by rememberSaveable {
        mutableStateOf("")
    }
    // Which playlists ALREADY have the song (owner request 2026-09-15: "que me indique en qué
    // listado ya está esa canción para saber en qué lista o listas ya está"). One live query for
    // every row, not one per row, and it stays live so a list the user just added to marks itself
    // while the dialog is still open. `remember` on the ids keeps the composable call order stable
    // whether or not the caller passed any.
    val membershipFlow = remember(songIdsForMembership) {
        val ids = songIdsForMembership.orEmpty().filter { it.isNotBlank() }
        if (ids.isEmpty()) flowOf(emptyList()) else database.playlistIdsContaining(ids)
    }
    val playlistIdsWithSong by membershipFlow.collectAsState(initial = emptyList())

    val filteredPlaylists = remember(playlists, searchQuery) {
        if (searchQuery.isBlank()) {
            playlists
        } else {
            playlists.filter { it.playlist.name.contains(searchQuery, ignoreCase = true) }
        }
    }

    // This dialog is hosted in a composable that is never disposed (e.g. the Player), so a reused
    // instance would otherwise carry the previous song/playlist state. Reset it every time it opens.
    LaunchedEffect(isVisible) {
        if (isVisible) {
            songIds = null
            selectedPlaylist = null
            duplicates = emptyList()
            showDuplicateDialog = false
        }
    }

    if (isVisible) {
        val skin = rememberAuraPanelSkin()
        val premium = skin.darkGround
        val totalItemsCount = 1 + filteredPlaylists.size
        ListDialog(
            onDismiss = onDismiss,
        ) {
            // Fila 498 (dueño 2026-10-21: «Añadir a lista con el estilo de las opciones del menú ⋯»): con la interfaz nueva la
            // ventana es la del menú ⋯ — un título, una losa de cristal para «Crear lista», el buscador con la misma forma y
            // la lista de playlists como UNA losa continua (`auraGlassSegment`), con los mismos márgenes de 20 dp.
            if (premium) {
                item {
                    Text(
                        text = stringResource(R.string.add_to_playlist),
                        style = AuraType.SheetTitle,
                        color = AuraPalette.OnGround,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 20.dp, end = 20.dp, bottom = 14.dp),
                    )
                }
            }
            item {
              if (premium) {
                AuraGlassSlab(modifier = Modifier.padding(start = 20.dp, end = 20.dp, bottom = 10.dp)) {
                    AuraGlassRow(
                        title = stringResource(R.string.create_playlist),
                        icon = R.drawable.add,
                        onClick = { ActionLog.tap(ActionId.ADDPL_CREATE); showCreatePlaylistDialog = true },
                    )
                }
              } else {
                ListItem(
                    title = stringResource(R.string.create_playlist),
                    thumbnailContent = {
                        Image(
                            painter = painterResource(R.drawable.add),
                            contentDescription = null,
                            colorFilter = ColorFilter.tint(
                                if (premium) AuraPalette.OnGround else MaterialTheme.colorScheme.onBackground,
                            ),
                            modifier = Modifier.size(ListThumbnailSize)
                        )
                    },
                    shape = listItemShape(index = 0, count = totalItemsCount),
                    modifier = Modifier.clickable {
                        ActionLog.tap(ActionId.ADDPL_CREATE_EMPTY)
                        showCreatePlaylistDialog = true
                    }
                )
              }
            }

            if (playlists.isNotEmpty()) {
                item {
                    OutlinedTextField(
                        value = searchQuery,
                        onValueChange = { searchQuery = it },
                        placeholder = { 
                            Text(
                                text = stringResource(R.string.search),
                                style = MaterialTheme.typography.bodyMedium,
                                color = if (premium) AuraPalette.OnGroundMuted
                                else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f)
                            ) 
                        },
                        leadingIcon = {
                            Icon(
                                painter = painterResource(R.drawable.search),
                                contentDescription = null,
                                tint = if (premium) AuraPalette.Teal else MaterialTheme.colorScheme.primary
                            )
                        },
                        trailingIcon = {
                            if (searchQuery.isNotEmpty()) {
                                IconButton(onClick = { ActionLog.tap(ActionId.ADDPL_SEARCH_CLEAR); searchQuery = "" }) {
                                    Icon(
                                        painter = painterResource(R.drawable.close),
                                        contentDescription = null,
                                        tint = if (premium) AuraPalette.OnGroundMuted
                                        else MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        },
                        singleLine = true,
                        shape = RoundedCornerShape(if (premium) AuraGlassCorner else 24.dp),
                        colors = if (premium) auraFloatingTextFieldColors()
                        else OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = MaterialTheme.colorScheme.primary,
                            unfocusedBorderColor = MaterialTheme.colorScheme.outlineVariant,
                            focusedContainerColor = MaterialTheme.colorScheme.surfaceVariant,
                            unfocusedContainerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f),
                            cursorColor = MaterialTheme.colorScheme.primary,
                        ),
                        textStyle = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = if (premium) 20.dp else 16.dp, vertical = 6.dp)
                    )
                }
            }

            if (playlists.isNotEmpty()) {
                item {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(start = if (premium) 20.dp else 16.dp),
                    ) {
                        SortHeader(
                            sortType = sortType,
                            sortDescending = sortDescending,
                            onSortTypeChange = onSortTypeChange,
                            onSortDescendingChange = onSortDescendingChange,
                            sortTypeText = { sortType ->
                                when (sortType) {
                                    PlaylistSortType.CREATE_DATE -> R.string.sort_by_create_date
                                    PlaylistSortType.NAME -> R.string.sort_by_name
                                    PlaylistSortType.SONG_COUNT -> R.string.sort_by_song_count
                                    PlaylistSortType.LAST_UPDATED -> R.string.sort_by_last_updated
                                }
                            },
                        )
                    }
                }
            }

            if (filteredPlaylists.isEmpty() && searchQuery.isNotEmpty()) {
                item {
                    Text(
                        text = stringResource(R.string.no_results_found),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 16.dp),
                        textAlign = TextAlign.Center
                    )
                }
            }

            itemsIndexed(filteredPlaylists) { index, playlist ->
                val alreadyHasSong = playlist.id in playlistIdsWithSong
                RoomyPlaylistListItem(
                    playlist = playlist,
                    // Row 504: said in words under the name too, not only as a tick that a downloaded list's own tick hides.
                    note = if (alreadyHasSong) stringResource(R.string.playlist_already_has_song) else null,
                    shape = if (premium) RectangleShape else listItemShape(index = index + 1, count = totalItemsCount),
                    trailingContent = {
                        // The mark, not a block: adding again is still allowed (that is what the
                        // duplicates dialog is for) — this only answers "where is it already?".
                        if (alreadyHasSong) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.padding(end = 4.dp),
                            ) {
                                // Not the plain tick: that one is the «downloaded» mark of the row.
                                Icon(
                                    painter = painterResource(R.drawable.library_add_check),
                                    contentDescription = stringResource(R.string.playlist_already_has_song),
                                    tint = if (premium) AuraPalette.Teal else MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(20.dp),
                                )
                            }
                        }
                    },
                    modifier = (
                        if (premium) {
                            Modifier
                                .padding(horizontal = 20.dp)
                                .fillMaxWidth()
                                .auraGlassSegment(first = index == 0, last = index == filteredPlaylists.lastIndex)
                        } else {
                            Modifier
                        }
                        ).clickable {
                        ActionLog.tap(ActionId.ADDPL_PICK)
                        selectedPlaylist = playlist
                        coroutineScope.launch(Dispatchers.IO) {
                            songIds = onGetSong(playlist)
                            duplicates = database.playlistDuplicates(playlist.id, songIds!!)
                            if (duplicates.isNotEmpty()) {
                                showDuplicateDialog = true
                            } else {
                                onDismiss()
                                database.addSongToPlaylist(playlist, songIds!!)
                                if (songIds!!.isNotEmpty()) confirmAddedToPlaylist(context, playlist.playlist.name)
                                iad1tya.echo.music.reco.SoftLikeLog.recordSingle(context, songIds!!, iad1tya.echo.music.reco.SoftLikeLog.Source.PLAYLIST) // row 1675

                                playlist.playlist.browseId?.let { plist ->
                                    val addedIds = songIds.orEmpty()
                                    // On the process scope: this dialog's own scope dies with the menu that hosts it, a moment after
                                    // the menu closes (the player menu closes on this very pick), and the remote add was cut.
                                    context.applicationScope.launch(Dispatchers.IO) {
                                        addedIds.forEach {
                                            YouTube.addToPlaylist(plist, it).onFailure { e ->
                                                if (e !is kotlinx.coroutines.CancellationException) {
                                                    timber.log.Timber.w("PLAYLIST_REMOTE_add failed: %s", iad1tya.echo.music.utils.privacySafeSummary(e))
                                                }
                                            }.onSuccess {
                                                // Row 529: the user's other devices pull this list at once.
                                                iad1tya.echo.music.devicesync.DeviceSyncHub.controller?.libraryChanged("playlists")
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                )
            }
        }
    }

    if (showCreatePlaylistDialog) {
        CreatePlaylistDialog(
            onDismiss = { showCreatePlaylistDialog = false },
            initialTextFieldValue = initialTextFieldValue,
            allowSyncing = allowSyncing
        )
    }

    
        if (showDuplicateDialog) {
            DefaultDialog(
                // Child of a dialog window — stays a window (above the expanded player).
                forceWindow = true,
                title = { Text(stringResource(R.string.duplicates)) },
                buttons = {
                    TextButton(
                        onClick = {
                            ActionLog.tap(ActionId.ADDPL_SKIP_DUPLICATES)
                            showDuplicateDialog = false
                            // Capture before dismissing: the dialog resets this state when reopened.
                            val playlist = selectedPlaylist!!
                            val addedIds = songIds!!.filter {
                                !duplicates.contains(it)
                            }
                            onDismiss()
                            database.transaction {
                                addSongToPlaylist(playlist, addedIds)
                            }
                            if (addedIds.isNotEmpty()) confirmAddedToPlaylist(context, playlist.playlist.name)
                            iad1tya.echo.music.reco.SoftLikeLog.recordSingle(context, addedIds, iad1tya.echo.music.reco.SoftLikeLog.Source.PLAYLIST) // row 1675
                            // Same remote sync as the no-duplicates path above, for the songs actually
                            // added — otherwise resolving a duplicate wrote locally only and the synced
                            // YouTube playlist never received them. On the process scope, as above.
                            playlist.playlist.browseId?.let { plist ->
                                context.applicationScope.launch(Dispatchers.IO) {
                                    addedIds.forEach {
                                        YouTube.addToPlaylist(plist, it).onFailure { e ->
                                            if (e !is kotlinx.coroutines.CancellationException) {
                                                timber.log.Timber.w("PLAYLIST_REMOTE_add failed: %s", iad1tya.echo.music.utils.privacySafeSummary(e))
                                            }
                                        }.onSuccess {
                                            // Row 529: the user's other devices pull this list at once.
                                            iad1tya.echo.music.devicesync.DeviceSyncHub.controller?.libraryChanged("playlists")
                                        }
                                    }
                                }
                            }
                        }
                    ) {
                        Text(stringResource(R.string.skip_duplicates))
                    }

                    TextButton(
                        onClick = {
                            ActionLog.tap(ActionId.ADDPL_ADD_ANYWAY)
                            showDuplicateDialog = false
                            // Capture before dismissing: the dialog resets this state when reopened.
                            val playlist = selectedPlaylist!!
                            val addedIds = songIds!!
                            onDismiss()
                            database.transaction {
                                addSongToPlaylist(playlist, addedIds)
                            }
                            confirmAddedToPlaylist(context, playlist.playlist.name)
                            iad1tya.echo.music.reco.SoftLikeLog.recordSingle(context, addedIds, iad1tya.echo.music.reco.SoftLikeLog.Source.PLAYLIST) // row 1675
                            // Same remote sync as the no-duplicates path above, on the process scope.
                            playlist.playlist.browseId?.let { plist ->
                                context.applicationScope.launch(Dispatchers.IO) {
                                    addedIds.forEach {
                                        YouTube.addToPlaylist(plist, it).onFailure { e ->
                                            if (e !is kotlinx.coroutines.CancellationException) {
                                                timber.log.Timber.w("PLAYLIST_REMOTE_add failed: %s", iad1tya.echo.music.utils.privacySafeSummary(e))
                                            }
                                        }.onSuccess {
                                            // Row 529: the user's other devices pull this list at once.
                                            iad1tya.echo.music.devicesync.DeviceSyncHub.controller?.libraryChanged("playlists")
                                        }
                                    }
                                }
                            }
                        }
                    ) {
                        Text(stringResource(R.string.add_anyway))
                    }

                    TextButton(
                        onClick = {
                            ActionLog.tap(ActionId.ADDPL_DUPLICATES_CANCEL)
                            showDuplicateDialog = false
                        }
                    ) {
                        Text(stringResource(android.R.string.cancel))
                    }
                },
                onDismiss = {
                    showDuplicateDialog = false
                }
            ) {
                Text(
                    text = if (duplicates.size == 1) {
                        stringResource(R.string.duplicates_description_single)
                    } else {
                        stringResource(R.string.duplicates_description_multiple, duplicates.size)
                    },
                    textAlign = TextAlign.Start,
                    modifier = Modifier.align(Alignment.Start)
                )
            }
        }
}
