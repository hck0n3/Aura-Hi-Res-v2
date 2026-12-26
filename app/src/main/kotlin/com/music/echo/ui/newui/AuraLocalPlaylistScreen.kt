package iad1tya.echo.music.ui.newui

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBarScrollBehavior
import androidx.compose.material3.rememberSwipeToDismissBoxState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.toMutableStateList
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import kotlin.math.abs
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.viewModelScope
import androidx.media3.exoplayer.offline.Download
import androidx.media3.exoplayer.offline.DownloadRequest
import androidx.media3.exoplayer.offline.DownloadService
import androidx.navigation.NavController
import com.music.innertube.YouTube
import com.music.innertube.utils.parseCookieString
import iad1tya.echo.music.LocalDatabase
import iad1tya.echo.music.LocalDownloadUtil
import iad1tya.echo.music.LocalPlayerAwareWindowInsets
import iad1tya.echo.music.LocalPlayerConnection
import iad1tya.echo.music.LocalSyncUtils
import iad1tya.echo.music.R
import iad1tya.echo.music.applicationScope
import iad1tya.echo.music.constants.InnerTubeCookieKey
import iad1tya.echo.music.constants.PlaylistEditLockKey
import iad1tya.echo.music.constants.PlaylistSongSortDescendingKey
import iad1tya.echo.music.constants.PlaylistSongSortType
import iad1tya.echo.music.constants.PlaylistSongSortTypeKey
import iad1tya.echo.music.constants.SmartMixIntroShownKey
import iad1tya.echo.music.constants.SwipeToRemoveSongKey
import iad1tya.echo.music.db.entities.Playlist
import iad1tya.echo.music.db.entities.PlaylistSong
import iad1tya.echo.music.db.entities.PlaylistSongMap
import iad1tya.echo.music.extensions.move
import iad1tya.echo.music.extensions.toMediaItem
import iad1tya.echo.music.playback.ExoDownloadService
import iad1tya.echo.music.playback.PlayerConnection
import iad1tya.echo.music.playback.ShuffleContexts
import iad1tya.echo.music.playback.SmartMix
import iad1tya.echo.music.playback.SmartMixWeave
import iad1tya.echo.music.ui.component.Material3MenuGroup
import iad1tya.echo.music.ui.component.Material3MenuItemData
import iad1tya.echo.music.ui.tv.TvMenuPanel
import iad1tya.echo.music.ui.utils.rememberIsTvShell
import iad1tya.echo.music.playback.queues.ListQueue
import iad1tya.echo.music.models.toMediaMetadata
import iad1tya.echo.music.ui.component.DefaultDialog
import iad1tya.echo.music.releaseradar.RadarPlaylist
import iad1tya.echo.music.ui.component.DraggableScrollbar
import iad1tya.echo.music.ui.component.EnhancedShuffleChip
import iad1tya.echo.music.ui.component.LocalMenuState
import iad1tya.echo.music.ui.component.OverlayEditButton
import iad1tya.echo.music.ui.component.TextFieldDialog
import iad1tya.echo.music.ui.component.rememberPlayedShuffleSet
import iad1tya.echo.music.ui.component.rememberShuffleMemoryPrompt
import iad1tya.echo.music.ui.menu.AddToPlaylistDialog
import iad1tya.echo.music.ui.menu.LocalPlaylistMenu
import iad1tya.echo.music.ui.menu.SelectionSongMenu
import iad1tya.echo.music.ui.menu.SongMenu
import iad1tya.echo.music.ui.screens.playlist.AddMusicSheet
import iad1tya.echo.music.ui.screens.playlist.AiModifyPlaylistDialog
import iad1tya.echo.music.ui.screens.playlist.FeaturedArtistsSection
import iad1tya.echo.music.ui.screens.playlist.SuggestedSongsSection
import iad1tya.echo.music.ui.screens.playlist.rememberPlaylistCoverEditor
import iad1tya.echo.music.ui.screens.playlist.rememberSongPreviewController
import iad1tya.echo.music.ui.utils.rememberIsTvOrCar
import iad1tya.echo.music.ui.utils.rememberIsWideLayout
import iad1tya.echo.music.ui.utils.tvFocusable
import iad1tya.echo.music.utils.makeTimeString
import iad1tya.echo.music.utils.rememberEnumPreference
import iad1tya.echo.music.utils.rememberLeanMode
import iad1tya.echo.music.utils.rememberPreference
import iad1tya.echo.music.utils.reportException
import iad1tya.echo.music.viewmodels.LocalPlaylistViewModel
import java.time.LocalDateTime
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import sh.calvin.reorderable.ReorderableItem
import sh.calvin.reorderable.rememberReorderableLazyListState
import iad1tya.echo.music.utils.ActionId
import iad1tya.echo.music.utils.ActionLog

/**
 * # Lista propia — "Interfaz nueva"
 *
 * The redesigned `LocalPlaylistScreen` (route `local_playlist/{playlistId}`). This is the screen with
 * the most controls in the whole app, and the one where something is most easily lost, so the list
 * below is what it carries and where each control now lives:
 *
 *  · **Reordenar arrastrando** — kept. Same `sh.calvin.reorderable` state, same commit
 *    (`database.move` + `lastUpdateTime`) and the same `YouTube.moveSongPlaylist` mirror for a synced
 *    playlist. The handle moved from the right of the row to its LEFT, where the redesigned queue
 *    already puts it; it appears under exactly the classic conditions (orden personalizado, lista
 *    desbloqueada, editable, sin buscar, sin selección).
 *  · **Deslizar para quitar** — kept, still behind `SwipeToRemoveSongKey` (now ON by default) and
 *    disabled while selecting or on a non-editable playlist, with the same `removeFromPlaylist` +
 *    reposition transaction. No longer coupled to the reorder lock (`locked`) — that toggle is about
 *    accidental drag-reordering, not this deliberate gesture.
 *  · **Candado** — the sort row's trailing control.
 *  · **Editar portada** — the ✎ on the cover, running the SAME
 *    [rememberPlaylistCoverEditor] the classic header now runs (it was lifted out of it, not copied).
 *  · **Renombrar / Sincronizar / Eliminar / Descargar / Añadir a la cola / Editar con IA** — the ⋯ of
 *    the header, i.e. the classic [LocalPlaylistMenu] with the classic lambdas.
 *  · **Añadir música, Sugeridas, Artistas destacados** — the classic footer sections, reused as they
 *    are: they own a real state machine (shimmer, per-row "+", preview) and `SongListItem` already
 *    adopts the Aura palette.
 *
 * Presentation only: every action is the classic lambda, and the queue keeps the classic
 * `contextId = "PL:<id>"`, so the "Aleatorio mejorado" memory is the same bucket in both UIs.
 *
 * @param scrollBehavior accepted for signature parity with the classic screen; this shape draws its own
 *   header instead of a `TopAppBar`, so there is no collapsing bar to drive with it.
 */
@Suppress("UNUSED_PARAMETER")
@OptIn(ExperimentalFoundationApi::class, ExperimentalMaterial3Api::class)
@Composable
fun AuraLocalPlaylistScreen(
    navController: NavController,
    scrollBehavior: TopAppBarScrollBehavior,
    viewModel: LocalPlaylistViewModel = hiltViewModel(),
) {
    // Row 1080 (owner 2026-12-12, «las portadas de las playlist… tienen que salir con el mismo estilo de las portadas de los
    // álbumes», «Todas las listas»), reversing row 1044 here: the new design draws this page as the album's release page
    // (row 1030, LocalAuraBitChordRelease) — the framed, centred sleeve, never the full-screen cover.
    if (auraBitChordChrome() && !LocalAuraBitChordRelease.current) {
        androidx.compose.runtime.CompositionLocalProvider(LocalAuraBitChordRelease provides true) {
            AuraLocalPlaylistScreen(navController, scrollBehavior, viewModel)
        }
        return
    }
    val bitChordRelease = LocalAuraBitChordRelease.current
    val context = LocalContext.current
    val menuState = LocalMenuState.current
    val database = LocalDatabase.current
    val syncUtils = LocalSyncUtils.current
    val haptic = LocalHapticFeedback.current
    val focusManager = LocalFocusManager.current
    val playerConnection = LocalPlayerConnection.current ?: return
    val downloadUtil = LocalDownloadUtil.current
    val isTvOrCar = rememberIsTvOrCar()

    val isPlaying by playerConnection.isEffectivelyPlaying.collectAsState()
    val mediaMetadata by playerConnection.mediaMetadata.collectAsState()

    val playlist by viewModel.playlist.collectAsState()
    val songs by viewModel.playlistSongs.collectAsState()
    val contextId = playlist?.playlist?.let {
        ShuffleContexts.forPlaylist(it.isEditable, it.id, it.browseId)
    } ?: ("PL:" + viewModel.playlistId)
    val shufflePlayedSet = rememberPlayedShuffleSet(contextId)
    // Seeded with the songs the view model already holds: on Back the rows are there on the first frame, so the list's
    // restored position is not clamped to the header while the effect below copies them in.
    val mutableSongs = remember { mutableStateListOf<PlaylistSong>().apply { addAll(songs) } }

    val (sortType, onSortTypeChange) = rememberEnumPreference(
        PlaylistSongSortTypeKey,
        PlaylistSongSortType.CUSTOM,
    )
    val (sortDescending, onSortDescendingChange) = rememberPreference(
        PlaylistSongSortDescendingKey,
        true,
    )
    var locked by rememberPreference(PlaylistEditLockKey, defaultValue = true)
    val swipeRemoveEnabled by rememberPreference(SwipeToRemoveSongKey, defaultValue = true)

    val coroutineScope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }

    // Apple-Music-style "Añadir música" footer (editable playlists only — see the gate below).
    var showAddMusicSheet by remember { mutableStateOf(false) }
    val previewController = rememberSongPreviewController()

    var isSearching by rememberSaveable { mutableStateOf(false) }
    var query by rememberSaveable { mutableStateOf("") }
    val focusRequester = remember { FocusRequester() }
    // Row 1030: on the release page the field is a list item and focuses itself once attached (searchFocusPending).
    var searchFocusPending by remember { mutableStateOf(false) }
    LaunchedEffect(isSearching) {
        if (isSearching && !bitChordRelease) focusRequester.requestFocus()
        searchFocusPending = isSearching && bitChordRelease
    }

    // Owner 2026-12-26: what is marked «No recomendar» is not shown, counted or played from here either, and nothing is removed:
    // `songs` stays whole for every write.
    val notRecommended by iad1tya.echo.music.dislike.NotRecommended.live.collectAsState()
    val notRecommendedRows = remember(songs, notRecommended) {
        if (notRecommended.isEmpty) emptySet<Int>() else songs.filter { notRecommended.hides(it.song) }.mapTo(HashSet()) { it.map.id }
    }
    val shownSongs = remember(songs, notRecommendedRows) {
        if (notRecommendedRows.isEmpty()) songs else songs.filterNot { it.map.id in notRecommendedRows }.ifEmpty { songs }
    }
    val filteredSongs = remember(songs, query) {
        if (query.isEmpty()) songs
        else songs.filter { song ->
            song.song.song.title.contains(query, ignoreCase = true) ||
                song.song.artists.any { it.name.contains(query, ignoreCase = true) }
        }
    }

    var inSelectMode by rememberSaveable { mutableStateOf(false) }
    val selection = rememberSaveable(
        saver = listSaver<MutableList<Int>, Int>(
            save = { it.toList() },
            restore = { it.toMutableStateList() },
        ),
    ) { mutableStateListOf<Int>() }
    val onExitSelectionMode = {
        inSelectMode = false
        selection.clear()
    }

    // Entering search or multi-select hides the Add-Music footer; stop any active preview so it doesn't
    // keep playing invisibly.
    LaunchedEffect(isSearching, inSelectMode) {
        if (isSearching || inSelectMode) previewController.stop()
    }

    if (isSearching) {
        BackHandler {
            isSearching = false
            query = ""
        }
    } else if (inSelectMode) {
        BackHandler(onBack = onExitSelectionMode)
    }

    // Owner 2026-12-08 («la playlist de Radar de novedades quiero que tenga todas las opciones que tienen las demás»): the radar list
    // is the user's to edit like his own; its weekly rebuild replaces it whole on Friday.
    val editable: Boolean = playlist?.playlist?.let { it.isEditable || it.id == RadarPlaylist.PLAYLIST_ID } == true

    // «Mejorar» (owner 2026-12-03): a VIEW of an own playlist with one suggestion every 5 songs, like Spotify's Enhance. Nothing
    // is saved until «+» (the footer's own add path); «✕» leaves it out for the session and the ViewModel refills its place. The suggestions are the footer's batch
    // (sheetSuggestedSongs), read only while the view is on, so a playlist that is never enhanced computes nothing new.
    var enhanced by rememberSaveable { mutableStateOf(false) }
    val enhanceGone = rememberSaveable(
        saver = listSaver<MutableList<String>, String>(
            save = { it.toList() },
            restore = { it.toMutableStateList() },
        ),
    ) { mutableStateListOf<String>() }
    val enhancedNow = enhanced && editable && !isSearching && !inSelectMode
    val enhanceSuggestions = if (enhancedNow) viewModel.sheetSuggestedSongs.collectAsState().value else emptyList()
    // Row 2080: the previewed row goes away with the view (or the footer); its preview must not go on with nothing to stop it.
    LaunchedEffect(enhancedNow) { previewController.stop() }
    val suggestionReasons by viewModel.suggestionReasons.collectAsState()
    val smartMixBuilding by viewModel.smartMixBuilding.collectAsState()

    // Row 427: a playlist the user follows gets YouTube's related shelf as its footer (an owned one gets suggested songs).
    // Row 1205 (review 1): of YouTube Music's related items of a followed list, only what is tied to the list's artists; the same
    // page also seeds the foot below.
    val allRelatedItems by viewModel.relatedItems.collectAsState()
    val footerPage = rememberFooterPage(songs) { it.song.asFooterSong() }
    val relatedItems = rememberRelatedForPage(allRelatedItems, footerPage)
    val followedBrowseId = if (!editable) playlist?.playlist?.browseId else null
    val offlineNow = iad1tya.echo.music.utils.rememberOfflineState().offline
    LaunchedEffect(followedBrowseId, offlineNow) {
        if (followedBrowseId != null && !offlineNow) viewModel.loadRelated(followedBrowseId)
    }

    LaunchedEffect(songs) {
        selection.toList().forEach { mapId ->
            if (songs.none { it.map.id == mapId }) selection.remove(Integer.valueOf(mapId))
        }
    }

    // 🔴 DESCARGA AUTOMÁTICA POR LISTA (punto 3 del dueño, 2026-09-17).
    //
    // Tercero de los tres momentos en que "qué debería estar descargado" puede haber cambiado: al
    // encender el interruptor, al terminar una sincronización, y aquí — abrir la lista después de
    // haberle añadido canciones. Cubre las añadidas por CUALQUIER camino (el menú de una canción, el
    // de varias, la importación de Spotify/Tidal/Deezer, la generación con IA, arrastrar aquí mismo)
    // sin que ninguno de esos sitios tenga que acordarse de nada: el reconciliador es idempotente y,
    // con el interruptor apagado, cuesta una sola consulta. Ver [PlaylistAutoDownload].
    //
    // Depende de `songs` a propósito y no de `Unit`: añadir una canción cambia esa lista, así que
    // vuelve a correr sin necesidad de salir y entrar.
    LaunchedEffect(songs, playlist?.playlist?.autoDownload) {
        if (playlist?.playlist?.autoDownload == true) {
            iad1tya.echo.music.playback.PlaylistAutoDownload.reconcile(
                context = context,
                database = database,
                stateById = downloadUtil.downloads.value.mapValues { it.value.state },
            )
        }
    }

    var downloadState by remember { mutableIntStateOf(Download.STATE_STOPPED) }
    LaunchedEffect(songs, shownSongs) {
        mutableSongs.apply {
            clear()
            addAll(songs)
        }
        if (songs.isEmpty()) return@LaunchedEffect
        downloadUtil.downloads.collect { downloads ->
            downloadState = when {
                shownSongs.all { downloads[it.song.id]?.state == Download.STATE_COMPLETED } ->
                    Download.STATE_COMPLETED

                shownSongs.all {
                    downloads[it.song.id]?.state == Download.STATE_QUEUED ||
                        downloads[it.song.id]?.state == Download.STATE_DOWNLOADING ||
                        downloads[it.song.id]?.state == Download.STATE_COMPLETED
                } -> Download.STATE_DOWNLOADING

                else -> Download.STATE_STOPPED
            }
        }
    }

    // ── Diálogos ──────────────────────────────────────────────────────────────────────────────────

    var showEditDialog by remember { mutableStateOf(false) }
    if (showEditDialog) {
        playlist?.playlist?.let { playlistEntity ->
            TextFieldDialog(
                icon = {
                    Icon(painter = painterResource(R.drawable.edit), contentDescription = null)
                },
                title = { Text(text = stringResource(R.string.edit_playlist)) },
                onDismiss = { showEditDialog = false },
                initialTextFieldValue = TextFieldValue(
                    playlistEntity.name,
                    TextRange(playlistEntity.name.length),
                ),
                onDone = { name ->
                    database.query {
                        update(playlistEntity.copy(name = name, lastUpdateTime = LocalDateTime.now()))
                    }
                    viewModel.viewModelScope.launch(Dispatchers.IO) {
                        playlistEntity.browseId?.let { YouTube.renamePlaylist(it, name) }
                    }
                },
            )
        }
    }

    // "Editar con IA" — always available since 2026-12-18 (owner: no switch), like «Lista IA» in Biblioteca.
    var showAiModifyDialog by remember { mutableStateOf(false) }

    // Pure-local editable playlists ONLY. A YouTube-synced playlist gets wiped and re-imported by
    // "Sincronizar" (clearPlaylist + re-insert), so local-only AI edits there would silently vanish.
    val canAiModify = editable && playlist?.playlist?.browseId == null

    if (showAiModifyDialog && canAiModify) {
        AiModifyPlaylistDialog(
            playlistId = viewModel.playlistId,
            // The list as DISPLAYED, so an instruction about what the user sees lines up.
            songs = songs,
            onDismiss = { showAiModifyDialog = false },
            onOpenAiSettings = {
                showAiModifyDialog = false
                navController.navigate("settings/ai")
            },
        )
    }

    var showRemoveDownloadDialog by remember { mutableStateOf(false) }
    if (showRemoveDownloadDialog) {
        // Owner 2026-12-17: say whether the list is downloaded and offer «Cancelar descarga» / «Eliminar de descargas».
        // Audit phase 3 (2026-12-17): only the downloaded files go, a read-only list is never emptied here.
        iad1tya.echo.music.ui.component.DownloadChoiceDialog(
            songs = songs.map { it.song.id to false },
            onDismiss = { showRemoveDownloadDialog = false },
        )
    }

    // Row 1440: the swipe's answer goes back to the swiped row (null = «Cancelar»); the question lives here so it outlives it.
    // Row 1442: with the row as it is now (a sync may have re-inserted it while the question was open).
    var swipeRemoval by remember { mutableStateOf<((PlaylistSongMap?, Boolean?) -> Unit)?>(null) }
    val removeSwipedSong = iad1tya.echo.music.ui.component.rememberPlaylistSongRemover(
        onRemove = { maps, alsoOnAccount ->
            swipeRemoval?.invoke(maps.firstOrNull(), alsoOnAccount)
            swipeRemoval = null
        },
        onCancel = {
            swipeRemoval?.invoke(null, null)
            swipeRemoval = null
        },
    )

    var showDeletePlaylistDialog by remember { mutableStateOf(false) }
    val accountWritesAllowed = iad1tya.echo.music.ui.component.rememberAccountWritesAllowed()
    if (showDeletePlaylistDialog) {
        val listBrowseId = playlist?.playlist?.browseId
        // Row 1440: the account option only when signed in and not the guest profile; otherwise this deletes from Aura only.
        val ytBrowseId = listBrowseId?.takeIf { accountWritesAllowed }

        // Local delete only: removes the playlist from the app, never from YouTube. A SYNCED playlist
        // keeps its row as a tombstone (bookmarkedAt = null) instead of being deleted — the account
        // still has it, so the next sync would re-create it and the deletion would undo itself.
        // [alsoDeletedRemotely] = "delete from YouTube too": the account copy is going away, so delete
        // the row for real — a tombstone would stop the sync from ever restoring the playlist if the
        // remote delete FAILS.
        val deletePlaylistLocally: (alsoDeletedRemotely: Boolean) -> Unit = { alsoDeletedRemotely ->
            showDeletePlaylistDialog = false
            database.transaction {
                playlist?.let {
                    if (it.playlist.browseId != null && !alsoDeletedRemotely) {
                        update(it.playlist.copy(bookmarkedAt = null))
                    } else {
                        // Row 1440: a saved list someone else owns leaves the account by being un-saved (as in PlaylistMenu).
                        if (alsoDeletedRemotely && !it.playlist.isEditable && it.playlist.bookmarkedAt != null) update(it.playlist.toggleLike())
                        delete(it.playlist)
                        // Row 1441: the songs it kept out of the sync need no remembering.
                        iad1tya.echo.music.utils.PlaylistLocalRemovals.forgetList(context, it.playlist.id)
                    }
                }
            }
        }

        DefaultDialog(
            onDismiss = { showDeletePlaylistDialog = false },
            content = {
                Text(
                    text = stringResource(
                        R.string.delete_playlist_confirm,
                        playlist?.playlist?.name.orEmpty(),
                    ),
                    style = MaterialTheme.typography.bodyLarge,
                    modifier = Modifier.padding(horizontal = 18.dp),
                )

                // Local-only playlist: SAY SO. Without this the missing "delete from YouTube too"
                // option reads as a broken dialog instead of what it is.
                if (listBrowseId == null) {
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = stringResource(R.string.delete_playlist_only_local_note),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 18.dp),
                    )
                }
                // Row 1443: a synced list while signed out (or in guest mode) says why there is no account option.
                if (listBrowseId != null && ytBrowseId == null) {
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = stringResource(R.string.delete_playlist_sign_in_note),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 18.dp),
                    )
                }

                if (ytBrowseId != null) {
                    Spacer(Modifier.height(16.dp))
                    TextButton(
                        onClick = {
                            ActionLog.tap(ActionId.LPL_DELETE_ALSO_YOUTUBE)
                            val ownList = playlist?.playlist?.isEditable != false
                            val accountDelete = if (ownList) {
                                iad1tya.echo.music.utils.AccountPush.queueInOrder(listOf(iad1tya.echo.music.utils.AccountPushPolicy.Op.PLAYLIST_DELETE to ytBrowseId))
                            } else emptyList()
                            deletePlaylistLocally(true)
                            // Owner 2026-12-12: «le doy que sí y no lo elimina». popBackStack below clears this screen's view
                            // model, cancelling the request; the next sync then brought the list back.
                            // Row 1440: only the owner's own list can be deleted on the account; a saved one was un-saved above.
                            if (ownList) context.applicationScope.launch(Dispatchers.IO) {
                                // Row 2103: recorded above, so a failure is said (toast) and retried, and no sync brings the list back meanwhile.
                                iad1tya.echo.music.utils.AccountPush.sendQueued(accountDelete)
                            }
                            navController.popBackStack()
                        },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(text = stringResource(R.string.delete_playlist_from_youtube_too))
                    }
                    TextButton(
                        onClick = {
                            ActionLog.tap(ActionId.LPL_DELETE_LOCAL_ONLY)
                            deletePlaylistLocally(false)
                            navController.popBackStack()
                        },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(text = stringResource(R.string.delete_playlist_local_only))
                    }
                }
            },
            buttons = {
                TextButton(onClick = { ActionLog.tap(ActionId.LPL_DELETE_CANCEL); showDeletePlaylistDialog = false }) {
                    Text(text = stringResource(android.R.string.cancel))
                }
                if (ytBrowseId == null) {
                    TextButton(
                        onClick = {
                            ActionLog.tap(ActionId.LPL_DELETE_CONFIRM)
                            deletePlaylistLocally(false)
                            navController.popBackStack()
                        },
                    ) {
                        Text(text = stringResource(android.R.string.ok))
                    }
                }
            },
        )
    }

    // ── Reordenar arrastrando ─────────────────────────────────────────────────────────────────────

    val lazyListState = rememberLazyListState()
    // Row 876: in two columns the header has a list of its own (the hero's parallax follows it there).
    val headerListState = rememberLazyListState()
    // Opens on the cover, never scrolled past it (see AuraOpenAtTop).
    AuraOpenAtTop(lazyListState)
    // Registry row 196: freeze the shell chrome's haze sampling while any list is mid-gesture/fling.
    ScrollStateBusReporter { lazyListState.isScrollInProgress }
    var dragInfo by remember { mutableStateOf<Pair<Int, Int>?>(null) }

    // Key-based index mapping instead of the classic "lazy index − headerItems" arithmetic: the number
    // of leading items changes with search mode, and a stale constant would move the WRONG song and
    // corrupt the stored order. A drop over a non-song item resolves to -1 and is ignored.
    fun songIndexOfKey(key: Any?): Int = mutableSongs.indexOfFirst { it.map.id == key }

    val reorderableState = rememberReorderableLazyListState(
        lazyListState = lazyListState,
        scrollThresholdPadding = LocalPlayerAwareWindowInsets.current.asPaddingValues(),
    ) { from, to ->
        val safeFrom = songIndexOfKey(from.key)
        val safeTo = songIndexOfKey(to.key)
        // Row 972: videos are shown first, so a row stays inside its own group (a video among the videos, a song among the songs).
        if (safeFrom >= 0 && safeTo >= 0 &&
            mutableSongs[safeFrom].song.song.isVideo == mutableSongs[safeTo].song.song.isVideo
        ) {
            val currentDragInfo = dragInfo
            dragInfo = if (currentDragInfo == null) safeFrom to safeTo else currentDragInfo.first to safeTo
            mutableSongs.move(safeFrom, safeTo)
        }
    }

    // Commit exactly the way the classic screen does: the local move, the playlist timestamp, and for a
    // synced playlist the YouTube mirror driven by the successor's setVideoId.
    LaunchedEffect(reorderableState.isAnyItemDragging) {
        if (!reorderableState.isAnyItemDragging) {
            dragInfo?.let { (shownFrom, shownTo) ->
                // Row 972: the rows show the videos first; the move is committed in the list's stored order.
                val from = iad1tya.echo.music.utils.VideosFirst.storedIndex(songs, shownFrom) { it.map.position }
                val to = iad1tya.echo.music.utils.VideosFirst.storedIndex(songs, shownTo) { it.map.position }
                if (from < 0 || to < 0) {
                    dragInfo = null
                    return@let
                }
                database.transaction {
                    move(viewModel.playlistId, from, to)
                    playlist?.playlist?.let { update(it.copy(lastUpdateTime = LocalDateTime.now())) }
                }

                // Captured once, before the IO hop: re-reading it there raced a sync/unlink that nulls
                // browseId (the old `!!` crashed the app mid drag-reorder).
                val remoteBrowseId = viewModel.playlist.value?.playlist?.browseId
                if (remoteBrowseId != null) {
                    viewModel.viewModelScope.launch(Dispatchers.IO) {
                        val playlistSongMap = database.playlistSongMaps(viewModel.playlistId, 0)
                        val successorIndex = if (from > to) to else to + 1
                        val successorSetVideoId = playlistSongMap.getOrNull(successorIndex)?.setVideoId

                        playlistSongMap.getOrNull(from)?.setVideoId?.let { setVideoId ->
                            YouTube.moveSongPlaylist(
                                remoteBrowseId,
                                setVideoId,
                                successorSetVideoId,
                            ).onFailure { e ->
                                if (e !is kotlinx.coroutines.CancellationException) {
                                    timber.log.Timber.w("PLAYLIST_REMOTE_move failed: %s", iad1tya.echo.music.utils.privacySafeSummary(e))
                                }
                            }
                        }
                    }
                }

                dragInfo = null
            }
        }
    }

    val canDrag = sortType == PlaylistSongSortType.CUSTOM && !locked && !inSelectMode &&
        !isSearching && editable && !enhancedNow
    // Deliberately NOT gated on `locked` (that toggle guards accidental drag-reordering only): swiping
    // to delete is a separate, deliberate gesture, and coupling it to the reorder lock meant it never
    // appeared for a locked (the default) playlist even with the setting on. Gated on `editable` so it
    // never offers to delete from a read-only playlist reached through this same screen.
    val canSwipeRemove = swipeRemoveEnabled && editable && !inSelectMode

    // Fila 360: this screen wears ITS cover's colours (not the song playing) while it is shown.
    val screenCover = (playlist?.playlist?.thumbnailUrl ?: playlist?.thumbnails?.firstOrNull())
    // Row 1236 review: the list's own picture (not its first song's standing in) — the first cover's colours for YouTube's collage.
    val screenListArt = playlist?.playlist?.thumbnailUrl != null
    AuraCoverFocusEffect(screenCover, listArt = screenListArt)
    val bloom = rememberAuraBloomForCover(screenCover, mediaMetadata?.id, listArt = screenListArt)
    // Owner 2026-10-06 ("no muestres canciones no disponibles, aunque estén en una lista mía"): hidden at
    // RENDER only. `songs` / `mutableSongs` keep every entry, so drag-reorder (key-mapped into the full
    // list above), AI edits, downloads and every write see the real playlist; nothing is removed.
    val hiddenSongIds by iad1tya.echo.music.utils.UnavailableSongs.ids.collectAsState()
    val rows = iad1tya.echo.music.utils.UnavailableSongs.hideUnavailableBy(
        if (isSearching) filteredSongs else mutableSongs,
        hiddenSongIds,
    ) { it.song }.let { list -> if (notRecommendedRows.isEmpty()) list else list.filterNot { it.map.id in notRecommendedRows } }
    val enhanceVisible = if (enhancedNow) {
        iad1tya.echo.music.reco.EnhancePlaylist.visible(
            // Owner 2026-10-06: an unavailable song is not shown, a suggestion included (unless downloaded, as the rows).
            iad1tya.echo.music.utils.UnavailableSongs.hideUnavailableBy(enhanceSuggestions, hiddenSongIds) { it }
                .let { list -> notRecommended.without(list) { hides(it) } },
            { it.id },
            enhanceGone.toSet(),
            songs.mapTo(HashSet()) { it.song.id },
        )
    } else emptyList()
    val enhanceSegments = iad1tya.echo.music.reco.EnhancePlaylist.segments(rows.size, enhanceVisible.size)

    // Wide pane only: genre column. The genre is the ARTIST's (on-device GenreCache), never guessed.
    val trackGenres = rememberAuraTrackGenres(
        remember(rows.size) { rows.mapNotNull { it.song.artists.firstOrNull()?.name } },
    )
    val showGenreColumn = remember(trackGenres, rows) {
        trackGenres.anyKnown(rows) { row -> row.song.artists.map { it.name } }
    }
    val artworkSlot = rememberAuraAppleArtworkSlot(remember(rows) { rows.any { it.song.song.isVideo } })

    // Row 876 (plan, phase 1 item 4): a pane wide enough for two columns keeps the phone header (cover with its ✎, title,
    // buttons, «Acerca de») in a left column that stays in view; the sort bar, the songs (drag-reorder, swipe, selection)
    // and the footers scroll on their own in the right one. Only with songs and outside the search, as the header itself.
    val headerWidth = rememberAuraDetailHeaderWidth()?.takeIf {
        !isSearching && playlist?.let { it.songCount != 0 || it.playlist.remoteSongCount != 0 } == true
    }
    val heroListState = if (headerWidth != null) headerListState else lazyListState
    // Row 1064: BitChord's top blur stays over the list while it scrolls; not while the inline search field holds the top.
    val topFadeOn = !bitChordRelease && auraDetailTopFadeOn() && playlist != null && !isSearching
    val fadeHaze = if (bitChordRelease || topFadeOn) rememberAuraTopFadeHazeState(phoneDetail = topFadeOn || bitChordRelease && auraDetailTopFadeOn()) else null
    if (bitChordRelease) {
        // BitChord brings the opened field up under the top bar (its SEARCH_ITEM_INDEX, offset by topBarContentPadding).
        val topPadPx = with(androidx.compose.ui.platform.LocalDensity.current) { auraTopBarContentPadding().roundToPx() }
        LaunchedEffect(isSearching) {
            if (isSearching && playlist?.let { it.songCount != 0 || it.playlist.remoteSongCount != 0 } == true) {
                lazyListState.animateScrollToItem(if (headerWidth == null) 1 else 0, -topPadPx)
            }
        }
    }

    Box(modifier = Modifier.fillMaxSize().auraScreenBackground(bloom, intensity = 0.40f)) {
        Column(Modifier.fillMaxSize()) {
            if (isSearching && !bitChordRelease) {
                AuraInlineSearchField(
                    value = query,
                    onValueChange = { query = it },
                    placeholder = stringResource(R.string.search),
                    focusRequester = focusRequester,
                    onSearch = { focusManager.clearFocus() },
                    modifier = Modifier
                        .windowInsetsPadding(WindowInsets.systemBars.only(WindowInsetsSides.Top))
                        .padding(start = 44.dp),
                )
            }
            AuraDetailColumns(
            headerWidth = headerWidth,
            listState = lazyListState,
            headerListState = headerListState,
            contentPadding = if (isSearching) {
                LocalPlayerAwareWindowInsets.current
                    .union(WindowInsets.ime)
                    .only(WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal)
                    .asPaddingValues()
            } else if (playlist?.let { it.songCount > 0 || it.playlist.remoteSongCount != 0 } == true) {
                // Top = 0: the hero is full-bleed and scrolls under the status bar, like the album page
                // (AuraDetailChrome never consumes the 64 dp app-bar reserve on the redesigned pushed screens).
                // The empty-playlist message keeps the inset (it has no hero to hold the top).
                LocalPlayerAwareWindowInsets.current
                    .union(WindowInsets.ime)
                    .only(WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal)
                    .asPaddingValues()
            } else {
                LocalPlayerAwareWindowInsets.current.union(WindowInsets.ime).asPaddingValues()
            },
            modifier = Modifier
                .weight(1f)
                .fillMaxSize()
                .auraTopFadeSource(fadeHaze),
            header = {
            val current = playlist
            if (current != null) {
                if (current.songCount == 0 && current.playlist.remoteSongCount == 0) {
                    item(key = "aura_lp_empty", contentType = "aura_lp_empty") {
                        AuraEmpty(
                            text = stringResource(R.string.playlist_is_empty),
                            modifier = Modifier.animateItem(),
                        )
                    }
                } else {
                    if (!isSearching || bitChordRelease) {
                        item(key = "aura_lp_header", contentType = "aura_lp_header") {
                            AuraLocalPlaylistHeader(
                                playlist = current,
                                songs = shownSongs,
                                contextId = contextId,
                                snackbarHostState = snackbarHostState,
                                onSearch = { isSearching = true },
                                listState = heroListState,
                                downloadState = downloadState,
                                enhanced = enhanced,
                                onEnhance = { enhanced = !enhanced },
                                smartMixBuilding = smartMixBuilding,
                                // Owner 2026-12-16 («cuando toco el aleatorio no me salen esas dos opciones»): every list on this
                                // page offers the mix, not only the editable ones — a saved YouTube list or an Aura list too. The
                                // suggestion's «+» stays only for a list the user can edit (SmartMixSource.canAdd).
                                onSmartMix = smartMix@{ heardIds, fallback ->
                                    // The mix is of what the page shows: nothing marked «No recomendar» is woven in or seeds it.
                                    @Suppress("NAME_SHADOWING")
                                    val songs = shownSongs
                                    // Limitation: while this device controls another one, playQueue sends the queue there
                                    // without its own order (playsInOwnOrder) or the suggestion marks, and returns before
                                    // queueGeneration moves, so the check below cannot see a queue started there. No mix
                                    // then: the ordinary shuffle goes to that device, as «Aleatorio» does; a mix that was
                                    // already building is dropped.
                                    if (iad1tya.echo.music.devicesync.RemotePlayback.active) {
                                        fallback()
                                        return@smartMix
                                    }
                                    // The build can take a few seconds (online top-up): a queue the user started in the
                                    // meantime wins, and the late mix is dropped.
                                    val generationAtTap = playerConnection.service.queueGeneration
                                    // Owner 2026-12-15 («cuando lo toco no dice cuál es la diferencia»): says what it does at
                                    // the tap — the build can take seconds and its own notice only came once it was ready.
                                    val tapNotice = context.getString(R.string.smart_mix_desc)
                                    coroutineScope.launch { snackbarHostState.showSnackbar(tapNotice) }
                                    viewModel.buildSmartMix(songs, heardIds, playerConnection.service::isSongFullyCached) { items, suggestions ->
                                        if (playerConnection.service.queueGeneration != generationAtTap) return@buildSmartMix
                                        if (iad1tya.echo.music.devicesync.RemotePlayback.active) return@buildSmartMix
                                        if (items.isEmpty()) {
                                            // Every song of the list was heard in this lap and no new song that fits it was found, or
                                            // none of its songs can play here: the ordinary shuffle decides.
                                            val reason = if (songs.all { it.song.id in heardIds }) R.string.smart_mix_none else R.string.smart_mix_too_few
                                            Toast.makeText(context, reason, Toast.LENGTH_SHORT).show()
                                            fallback()
                                        } else if (suggestions == 0) {
                                            // Then items = the unheard own songs: too few of them for one slot (K = 0, no
                                            // suggestion was looked for), or none was found.
                                            val reason = if (SmartMixWeave.suggestionCount(items.size) == 0) {
                                                R.string.smart_mix_too_few
                                            } else {
                                                R.string.smart_mix_none
                                            }
                                            Toast.makeText(context, reason, Toast.LENGTH_SHORT).show()
                                            fallback()
                                        } else {
                                            // Plays in its own order: playQueue turns shuffle off for it (playsInOwnOrder),
                                            // only when it plays here, without touching the remembered shuffle.
                                            playerConnection.playQueue(
                                                SmartMix.queue(current.playlist.name, items, current.id, songs.map { it.song.toMediaItem() }),
                                            )
                                            // Owner 2026-12-06: «que avise de qué hace, para que el usuario sepa que no es lo
                                            // mismo» que «Aleatorio». Once per start; the two fallbacks above say their own. A
                                            // snackbar, not a toast: Android 12+ cuts a toast to two lines and this text is longer.
                                            // Owner 2026-12-21: with the whole list heard the mix is only new songs (items = suggestions).
                                            val notice = context.getString(
                                                if (suggestions == items.size) R.string.smart_mix_all_heard else R.string.smart_mix_started,
                                            )
                                            coroutineScope.launch {
                                                snackbarHostState.currentSnackbarData?.dismiss()
                                                snackbarHostState.showSnackbar(notice, duration = SnackbarDuration.Long)
                                            }
                                        }
                                    }
                                },
                                onMenu = {
                                    menuState.show {
                                        AuraLocalPlaylistMenuHost(
                                            playlist = current,
                                            songs = songs,
                                            downloadState = downloadState,
                                            snackbarHostState = snackbarHostState,
                                            onAiModify = if (canAiModify) {
                                                { showAiModifyDialog = true }
                                            } else null,
                                            onEdit = { showEditDialog = true },
                                            onDelete = { showDeletePlaylistDialog = true },
                                            onShowRemoveDownloadDialog = {
                                                showRemoveDownloadDialog = true
                                            },
                                            onDismiss = menuState::dismiss,
                                        )
                                    }
                                },
                                modifier = Modifier.animateItem(),
                            )
                        }
                    }
                }
            }
            },
        ) {
            val current = playlist
            if (current != null) {
                if (bitChordRelease && isSearching && (current.songCount != 0 || current.playlist.remoteSongCount != 0)) {
                    // Row 1030: BitChord's search field, right under the header.
                    item(key = "aura_lp_search", contentType = "aura_lp_search") {
                        AuraBitChordSearchField(
                            value = query,
                            onValueChange = { query = it },
                            placeholder = stringResource(R.string.search),
                            focusRequester = focusRequester,
                            onClose = {
                                isSearching = false
                                query = ""
                                focusManager.clearFocus()
                            },
                            focusPending = searchFocusPending,
                            onFocusHandled = { searchFocusPending = false },
                        )
                    }
                }
                if (current.songCount != 0 || current.playlist.remoteSongCount != 0) {
                    item(key = "aura_lp_sort", contentType = "aura_lp_sort") {
                        AuraInlineSortControl(
                            sortType = sortType,
                            sortDescending = sortDescending,
                            options = listOf(
                                PlaylistSongSortType.CUSTOM to R.string.sort_by_custom,
                                PlaylistSongSortType.CREATE_DATE to R.string.sort_by_create_date,
                                PlaylistSongSortType.NAME to R.string.sort_by_name,
                                PlaylistSongSortType.ARTIST to R.string.sort_by_artist,
                                PlaylistSongSortType.PLAY_TIME to R.string.sort_by_play_time,
                            ),
                            onSortTypeChange = onSortTypeChange,
                            onSortDescendingChange = onSortDescendingChange,
                            trailing = {
                                // Row 2080: «Mejorar» hides the footer, and with it its refresh button.
                                if (enhancedNow) {
                                    AuraDrawableIconButton(
                                        painterId = R.drawable.refresh,
                                        contentDescription = stringResource(R.string.refresh),
                                        onClick = {
                                            ActionLog.tap(ActionId.ADDMUSIC_SUGGESTIONS_REFRESH)
                                            previewController.stop()
                                            viewModel.refreshSuggestions()
                                        },
                                        size = 18.dp,
                                        tint = AuraPalette.Teal,
                                    )
                                }
                                if (editable) {
                                    AuraDrawableIconButton(
                                        painterId = if (locked) R.drawable.lock else R.drawable.lock_open,
                                        contentDescription = stringResource(
                                            if (locked) R.string.aura_unlock_playlist
                                            else R.string.aura_lock_playlist,
                                        ),
                                        onClick = { locked = !locked },
                                        size = 18.dp,
                                        tint = if (locked) AuraPalette.Teal else AuraPalette.OnGroundMuted,
                                    )
                                }
                                AuraSongCountLabel(rows.size)
                            },
                        )
                    }
                }
            }

            for (segment in enhanceSegments) {
            itemsIndexed(
                items = if (enhanceSegments.size == 1) rows else rows.subList(segment.start, segment.end).toList(),
                // `map.id` is the PlaylistSongMap primary key — unique by construction, one row per
                // entry even when the same song appears twice in the playlist.
                key = { _, song -> song.map.id },
            ) { segmentIndex, song ->
                val index = segment.start + segmentIndex
                ReorderableItem(state = reorderableState, key = song.map.id) {
                    val currentItem by rememberUpdatedState(song)

                    fun deleteFromPlaylist(alsoOnAccount: Boolean, target: PlaylistSongMap) {
                        // Captured BEFORE the delete below mutates/removes the row, so Undo can
                        // re-insert the same songId at the same local position. Since row 345 the Undo also
                        // puts the song back in the YouTube copy (RemotePlaylistEdits.restoreInBackground).
                        val removedMap = target
                        database.transaction {
                            // Row 343: remove on YouTube too (setVideoId from the row, or resolved remotely) and
                            // stamp the edit so an in-flight sync does not put the song back. Row 1440: only when chosen.
                            iad1tya.echo.music.utils.RemotePlaylistEdits.removeInBackground(this, listOf(removedMap), alsoOnAccount, context)
                            move(target.playlistId, target.position, Int.MAX_VALUE)
                            delete(target.copy(position = Int.MAX_VALUE))
                            playlist?.playlist?.let { update(it.copy(lastUpdateTime = LocalDateTime.now())) }
                        }
                        coroutineScope.launch {
                            val result = snackbarHostState.showSnackbar(
                                message = context.getString(R.string.song_removed_from_playlist),
                                actionLabel = context.getString(R.string.undo),
                                duration = SnackbarDuration.Short,
                            )
                            if (result == SnackbarResult.ActionPerformed) {
                                if (alsoOnAccount) {
                                    // Row 345: the removal already reached YouTube, so the undo must too — or the next
                                    // sync takes the song out again. The old entry id is gone; the next sync refills it.
                                    val restored = removedMap.copy(id = 0, setVideoId = null)
                                    database.query {
                                        insert(restored)
                                    }
                                    iad1tya.echo.music.utils.RemotePlaylistEdits.restoreInBackground(database, restored, context)
                                } else {
                                    // Row 1440: «Solo de Aura» left the account entry in place, so the row comes back with
                                    // its entry id and the account is not touched.
                                    database.query {
                                        insert(removedMap.copy(id = 0))
                                    }
                                }
                            }
                        }
                    }

                    var dismissRowWidthPx by remember { mutableIntStateOf(0) }
                    lateinit var dismissBoxState: androidx.compose.material3.SwipeToDismissBoxState
                    dismissBoxState = rememberSwipeToDismissBoxState(
                        // A fast fling must not remove the song: only a swipe released past half the row
                        // (owner 2026-12-08: the full-width rule almost never let a removal through).
                        confirmValueChange = { value ->
                            value == SwipeToDismissBoxValue.Settled || (
                                dismissRowWidthPx > 0 &&
                                    abs(runCatching { dismissBoxState.requireOffset() }.getOrDefault(0f)) >= dismissRowWidthPx / 2f
                                )
                        },
                        positionalThreshold = { totalDistance -> totalDistance / 2f },
                    )
                    // Ronda 5 (premium UX, dueño): un toque de vibración exactamente cuando el swipe
                    // cruza el umbral de borrado — ver el mismo patrón en LocalPlaylistScreen.kt.
                    var previousDismissTarget by remember { mutableStateOf(dismissBoxState.targetValue) }
                    LaunchedEffect(dismissBoxState.targetValue) {
                        if (dismissBoxState.targetValue != previousDismissTarget) {
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        }
                        previousDismissTarget = dismissBoxState.targetValue
                    }
                    var processedDismiss by remember { mutableStateOf(false) }
                    LaunchedEffect(dismissBoxState.currentValue) {
                        val dv = dismissBoxState.currentValue
                        if (canSwipeRemove && !processedDismiss && (
                                dv == SwipeToDismissBoxValue.StartToEnd ||
                                    dv == SwipeToDismissBoxValue.EndToStart
                                )
                        ) {
                            processedDismiss = true
                            // Row 1440: asked first on the user's own list on his account; «Cancelar» puts the row back.
                            swipeRemoval = { target, choice ->
                                if (choice == null || target == null) {
                                    coroutineScope.launch { dismissBoxState.reset() }
                                } else {
                                    deleteFromPlaylist(choice, target)
                                }
                            }
                            removeSwipedSong(listOf(currentItem.map))
                        }
                        if (dv == SwipeToDismissBoxValue.Settled) processedDismiss = false
                    }

                    val selected = selection.contains(song.map.id)
                    val onCheckedChange: (Boolean) -> Unit = { checked ->
                        if (checked) selection.add(song.map.id)
                        else selection.remove(Integer.valueOf(song.map.id))
                    }

                    val isActive = song.song.id == mediaMetadata?.id
                    val alreadyPlayed = song.song.song.totalPlayTime > 0L
                    val dimmed = (song.song.id in shufflePlayedSet || alreadyPlayed) && !isActive

                    val dragHandle: (@Composable () -> Unit)? = if (canDrag) {
                        {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .sizeIn(
                                        minWidth = AuraSpacing.MinTouchTarget,
                                        minHeight = AuraSpacing.MinTouchTarget,
                                    )
                                    .clip(CircleShape)
                                    .draggableHandle(),
                            ) {
                                AuraIconGlyph(
                                    icon = AuraIcons.DragHandle,
                                    contentDescription = stringResource(R.string.cd_reorder),
                                    size = 21.dp,
                                    tint = AuraPalette.OnGroundDisabled,
                                )
                            }
                        }
                    } else null

                    val row: @Composable () -> Unit = {
                        AuraSongRow(
                            title = song.song.song.title,
                            subtitle = song.song.artists.joinToString { it.name },
                            thumbnailUrl = song.song.song.thumbnailUrl,
                            seed = song.song.id,
                            isActive = isActive,
                            isPlaying = isPlaying,
                            liked = song.song.song.liked,
                            explicit = song.song.song.explicit,
                            downloadId = song.song.id,
                            format = song.song.format,
                            playedInShuffle = dimmed,
                            artworkSize = auraAppleArtworkWidth(song.song.song.isVideo),
                            artworkRatio = auraAppleArtworkRatio(song.song.song.isVideo),
                            artworkSlotWidth = artworkSlot,
                            artworkShape = AuraShapes.Artwork,
                            typeChip = null,
                            leading = dragHandle,
                            selected = selected.takeIf { inSelectMode },
                            onSelectedChange = if (inSelectMode) onCheckedChange else null,
                            durationLabel = auraAppleDurationLabel(song.song.song.duration),
                            showQualityBadge = false,
                            appleLayout = true,
                            genre = trackGenres.of(song.song.artists.map { it.name }),
                            showGenreColumn = showGenreColumn,
                            onClick = {
                                ActionLog.tap(ActionId.LPL_SONG)
                                if (inSelectMode) {
                                    onCheckedChange(!selected)
                                } else {
                                    // Starting real playback must stop any active footer/sheet preview
                                    // so two songs don't play at once.
                                    previewController.stop()
                                    if (isActive) {
                                        playerConnection.togglePlayPause()
                                    } else {
                                        playerConnection.playQueue(
                                            ListQueue(
                                                title = current?.playlist?.name.orEmpty(),
                                                items = songs.map { it.song.toMediaItem() },
                                                startIndex = songs.indexOfFirst { it.map.id == song.map.id },
                                                contextId = contextId,
                                            ),
                                        )
                                    }
                                }
                            },
                            onLongClick = {
                                ActionLog.tap(ActionId.LPL_SONG_SELECT)
                                if (!inSelectMode) {
                                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                    inSelectMode = true
                                    onCheckedChange(true)
                                }
                            },
                            onMenuClick = if (inSelectMode) null else {
                                {
                                    menuState.show {
                                        SongMenu(
                                            originalSong = song.song,
                                            playlistSong = song,
                                            playlistBrowseId = playlist?.playlist?.browseId,
                                            navController = navController,
                                            onDismiss = menuState::dismiss,
                                        )
                                    }
                                }
                            },
                            modifier = Modifier.tvFocusable(
                                isTvOrCar,
                                AuraShapes.Highlight,
                                scaleFocused = 1f,
                            ),
                        )
                    }

                    AuraAppleListRowFrame(
                        // A «Mejorar» suggestion right after this row counts as a following row too.
                        showDivider = index < rows.lastIndex || (index == segment.end - 1 && segment.suggestion != null),
                        dividerInset = auraAppleDividerInset(song.song.song.isVideo, artworkSlot),
                        modifier = Modifier.animateItem(),
                    ) {
                        if (!editable) {
                            // Ronda 2, punto 3 / ronda 3 del dueño: playlist ajena (no editable) — sin
                            // borrado posible, el gesto aquí es me gusta + agregar a playlist a la
                            // derecha, no me gusta a la izquierda (ronda 3: ya no abre el menú).
                            var showAddToPlaylistDialog by rememberSaveable { mutableStateOf(false) }
                            AddToPlaylistDialog(
                                isVisible = showAddToPlaylistDialog,
                                songIdsForMembership = listOf(song.song.id),
                                onGetSong = { listOf(song.song.id) },
                                onDismiss = { showAddToPlaylistDialog = false },
                            )

                            AuraLibrarySwipeActionsBox(
                                enabled = !inSelectMode,
                                liked = song.song.song.liked,
                                onToggleLike = {
                                    val toggled = song.song.song.toggleLike()
                                    database.query {
                                        update(toggled)
                                        syncUtils.likeSong(toggled)
                                    }
                                },
                                onAddToPlaylist = { showAddToPlaylistDialog = true },
                            ) {
                                row()
                            }
                        } else if (!canSwipeRemove) {
                            Box { row() }
                        } else {
                            SwipeToDismissBox(
                                state = dismissBoxState,
                                modifier = Modifier.onSizeChanged { dismissRowWidthPx = it.width },
                                backgroundContent = {
                                    // AuraPalette has no error/danger step (same reasoning as
                                    // AuraMigrationScreen's AuraWarnTone): always the DARK Material
                                    // error role regardless of ambient theme, never the ambient one.
                                    val alignment = when (dismissBoxState.dismissDirection) {
                                        SwipeToDismissBoxValue.StartToEnd -> Alignment.CenterStart
                                        SwipeToDismissBoxValue.EndToStart -> Alignment.CenterEnd
                                        SwipeToDismissBoxValue.Settled -> Alignment.Center
                                    }
                                    Box(
                                        modifier = Modifier
                                            .fillMaxSize()
                                            // Ronda 3 del dueño: la papelera debe verse MIENTRAS se
                                            // desliza, no solo al final. positionalThreshold (abajo) es
                                            // a propósito el ancho completo — soltar antes de eso no
                                            // borra — pero eso mismo dejaba a dismissBoxState.targetValue
                                            // en Settled casi todo el gesto. Leído DENTRO de graphicsLayer
                                            // (fase de dibujo, como AuraSwipeActionBackground) para que
                                            // el fundido siga cada píxel del arrastre sin recomponer en
                                            // cada uno; el umbral real de borrado no cambia.
                                            //
                                            // Reporte de crash del dueño (2026-09-23, v2.0.51-beta1, al
                                            // entrar a una playlist propia): "IllegalStateException: The
                                            // offset was read before being initialized" desde este
                                            // requireOffset() sin protección. Los anchors de
                                            // dismissBoxState los fija SU PROPIO layout, y en el primer
                                            // frame de una fila recién compuesta (al entrar a la lista,
                                            // por ejemplo) este graphicsLayer puede dibujarse antes de que
                                            // ese layout termine para ESTA instancia — requireOffset()
                                            // lanza en vez de devolver un valor provisional. runCatching ->
                                            // 0f es la solución correcta, no solo un parche: 0f es
                                            // exactamente lo que "todavía no se deslizó" ya significaba
                                            // para este fundido, así que el primer frame se ve idéntico a
                                            // antes, y cada frame posterior (estado ya inicializado) se
                                            // comporta exactamente como estaba diseñado.
                                            .graphicsLayer {
                                                val revealPx = 96.dp.toPx()
                                                val offset = runCatching { dismissBoxState.requireOffset() }.getOrDefault(0f)
                                                alpha = (abs(offset) / revealPx).coerceIn(0f, 1f)
                                            }
                                            .background(darkColorScheme().errorContainer)
                                            .padding(horizontal = 20.dp),
                                        contentAlignment = alignment,
                                    ) {
                                        Icon(
                                            painter = painterResource(R.drawable.delete),
                                            contentDescription = stringResource(R.string.remove_from_playlist),
                                            tint = darkColorScheme().onErrorContainer,
                                        )
                                    }
                                },
                            ) { row() }
                        }
                    }
                }
            }
            segment.suggestion?.let { enhanceVisible.getOrNull(it) }?.let { suggestion ->
                item(key = "aura_lp_enhance_${suggestion.id}", contentType = "aura_lp_enhance") {
                    LaunchedEffect(suggestion.id) { viewModel.onSuggestionsSeen(listOf(suggestion.id)) }
                    AuraEnhanceSuggestionRow(
                        song = suggestion,
                        showDivider = segment.end < rows.size,
                        isActive = suggestion.id == mediaMetadata?.id,
                        isPlaying = isPlaying,
                        isTvOrCar = isTvOrCar,
                        reasonTitle = suggestionReasons[suggestion.id],
                        previewing = previewController.currentPreviewId == suggestion.id,
                        previewLoading = previewController.isLoading,
                        onPreview = { previewController.toggle(suggestion.id) },
                        onPlay = {
                            ActionLog.tap(ActionId.LPL_ENHANCE_PLAY)
                            previewController.stop()
                            if (suggestion.id == mediaMetadata?.id) playerConnection.togglePlayPause() else playerConnection.playQueue(
                                iad1tya.echo.music.playback.queues.YouTubeQueue(
                                    com.music.innertube.models.WatchEndpoint(videoId = suggestion.id),
                                    suggestion.toMediaMetadata(),
                                ),
                            )
                        },
                        onAdd = {
                            ActionLog.tap(ActionId.LPL_ENHANCE_ADD)
                            if (previewController.currentPreviewId == suggestion.id) previewController.stop()
                            enhanceGone += suggestion.id
                            // The row leaves and the song lands at the end of the list, off screen: say it was added.
                            viewModel.addLocalSongs(listOf(suggestion.id)) { added ->
                                if (added > 0) {
                                    iad1tya.echo.music.ui.menu.confirmAddedToPlaylist(context, playlist?.playlist?.name.orEmpty())
                                }
                            }
                        },
                        onHide = {
                            ActionLog.tap(ActionId.LPL_ENHANCE_HIDE)
                            enhanceGone += suggestion.id
                            // Left out for the session and its place refilled from the same pool (no refresh needed).
                            viewModel.dismissSuggestion(suggestion.id)
                            if (previewController.currentPreviewId == suggestion.id) previewController.stop()
                            // Row 2080: it is remembered for this list, so a slip of the finger can be taken back.
                            coroutineScope.launch {
                                snackbarHostState.currentSnackbarData?.dismiss()
                                val result = snackbarHostState.showSnackbar(
                                    message = context.getString(R.string.suggestion_hidden),
                                    actionLabel = context.getString(R.string.undo),
                                    duration = SnackbarDuration.Short,
                                )
                                if (result == SnackbarResult.ActionPerformed) {
                                    enhanceGone -= suggestion.id
                                    viewModel.undoDismissSuggestion(suggestion.id)
                                }
                            }
                        },
                        modifier = Modifier.animateItem(),
                    )
                }
            }
            }

            if (editable && !isSearching && !inSelectMode) {
                item(key = "aura_lp_add_music", contentType = "aura_lp_add_music") {
                    AuraAddMusicButton(
                        onClick = {
                            ActionLog.tap(ActionId.LPL_ADD_MUSIC)
                            // Stop any footer preview so it doesn't overlap the sheet's own preview.
                            previewController.stop()
                            showAddMusicSheet = true
                        },
                        modifier = Modifier.animateItem(),
                    )
                }
                if (!enhancedNow) item(key = "aura_lp_suggested", contentType = "aura_lp_suggested") {
                    SuggestedSongsSection(
                        viewModel = viewModel,
                        previewController = previewController,
                        playerConnection = playerConnection,
                        modifier = Modifier.animateItem(),
                    )
                }
                item(key = "aura_lp_featured", contentType = "aura_lp_featured") {
                    FeaturedArtistsSection(
                        viewModel = viewModel,
                        navController = navController,
                        modifier = Modifier.animateItem(),
                    )
                }
            }

            // A playlist the user FOLLOWS (not one they own) cannot take suggested songs, so its footer is the related shelf.
            if (!editable && !isSearching && !inSelectMode && relatedItems.isNotEmpty()) {
                item(key = "aura_lp_related", contentType = "aura_lp_related") {
                    AuraRelatedShelf(
                        items = relatedItems,
                        navController = navController,
                        modifier = Modifier.animateItem(),
                    )
                }
            }
            // Owner 2026-12-12 («siempre tiene que haber abajo contenido sugerido»): the foot always ends with suggestions.
            if (bitChordRelease && current != null && !isSearching && !inSelectMode && songs.isNotEmpty()) {
                item(key = "aura_lp_foot_suggested", contentType = "aura_lp_foot_suggested") {
                    AuraSuggestedFooter(
                        footerPage = footerPage,
                        withOnline = editable || relatedItems.isEmpty(),
                        excludeIds = setOfNotNull(current.id, current.playlist.browseId),
                        navController = navController,
                        modifier = Modifier.animateItem(),
                    )
                }
            }

            // Only once the playlist is there. This footer used to be emitted while the playlist was still loading, when it was
            // the ONLY item: the list state then followed it to the bottom when the header and the songs were inserted above
            // it, and the page opened scrolled past its cover (owner 2026-10-19: «que inicien mostrando la portada»).
            if (current != null) {
                item(key = "aura_lp_tail", contentType = "aura_lp_tail") { Spacer(Modifier.height(50.dp)) }
            }
        }
        }

        if (topFadeOn) {
            AuraListTopFade(hazeState = fadeHaze, listState = lazyListState, modifier = Modifier.align(Alignment.TopCenter))
        }

        if (showAddMusicSheet) {
            AddMusicSheet(
                viewModel = viewModel,
                onDismiss = { showAddMusicSheet = false },
            )
        }

        DraggableScrollbar(
            modifier = Modifier
                .padding(
                    LocalPlayerAwareWindowInsets.current.union(WindowInsets.ime).asPaddingValues(),
                )
                .align(Alignment.CenterEnd),
            scrollState = lazyListState,
            // In two columns the header is in the other list: only the sort bar sits above the songs here.
            headerItems = if (headerWidth != null) 1 else 2,
        )

        // Sticky chrome: back only. Title/search stay in the scrolling header (owner: no black
        // sticky bar with playlist name + search).
        AuraDetailTopBar(
            listState = lazyListState,
            title = playlist?.playlist?.name.orEmpty(),
            topFadeHaze = fadeHaze,
            // Row 1030: the header's Search and ⋯ ride in the top bar's pill on the release page.
            actions = if (bitChordRelease && playlist?.let { it.songCount != 0 || it.playlist.remoteSongCount != 0 } == true) {
                {
                    AuraIconButton(
                        icon = if (isSearching) AuraReleaseCloseIcon else AuraIcons.Search,
                        contentDescription = stringResource(if (isSearching) R.string.close else R.string.search),
                        onClick = {
                            ActionLog.tap(ActionId.LPL_SEARCH)
                            if (isSearching) {
                                isSearching = false
                                query = ""
                                focusManager.clearFocus()
                            } else {
                                isSearching = true
                            }
                        },
                        size = 20.dp,
                    )
                    AuraIconButton(
                        icon = AuraIcons.More,
                        contentDescription = stringResource(R.string.cd_playlist_more_options),
                        onClick = {
                            ActionLog.tap(ActionId.LPL_MENU)
                            val current = playlist
                            if (current != null) menuState.show {
                                AuraLocalPlaylistMenuHost(
                                    playlist = current,
                                    songs = songs,
                                    downloadState = downloadState,
                                    snackbarHostState = snackbarHostState,
                                    onAiModify = if (canAiModify) {
                                        { showAiModifyDialog = true }
                                    } else null,
                                    onEdit = { showEditDialog = true },
                                    onDelete = { showDeletePlaylistDialog = true },
                                    onShowRemoveDownloadDialog = {
                                        showRemoveDownloadDialog = true
                                    },
                                    onDismiss = menuState::dismiss,
                                )
                            }
                        },
                        size = 20.dp,
                    )
                }
            } else null,
            onBack = {
                when {
                    isSearching -> {
                        isSearching = false
                        query = ""
                        focusManager.clearFocus()
                    }

                    inSelectMode -> onExitSelectionMode()
                    else -> navController.navigateUp()
                }
            },
            inSelectMode = inSelectMode,
            selectionCount = selection.size,
            forceOpaque = false,
            pinTitleOnScroll = false,
            selectionActions = {
                Checkbox(
                    checked = selection.size == rows.size && selection.isNotEmpty(),
                    onCheckedChange = {
                        if (selection.size == rows.size) {
                            selection.clear()
                        } else {
                            selection.clear()
                            selection.addAll(rows.map { it.map.id })
                        }
                    },
                    colors = CheckboxDefaults.colors(
                        checkedColor = AuraPalette.Teal,
                        uncheckedColor = AuraPalette.OnGroundDisabled,
                        checkmarkColor = AuraPalette.OnAccent,
                    ),
                )
                AuraIconButton(
                    icon = AuraIcons.More,
                    contentDescription = stringResource(R.string.cd_selection_actions),
                    enabled = selection.isNotEmpty(),
                    onClick = {
                        ActionLog.tap(ActionId.LPL_SELECTION_MENU)
                        menuState.show {
                            SelectionSongMenu(
                                songSelection = selection.mapNotNull { mapId ->
                                    songs.find { it.map.id == mapId }?.song
                                },
                                songPosition = selection.mapNotNull { mapId ->
                                    songs.find { it.map.id == mapId }?.map
                                },
                                onDismiss = menuState::dismiss,
                                clearAction = onExitSelectionMode,
                            )
                        }
                    },
                    size = 20.dp,
                )
            },
        )

        SnackbarHost(
            hostState = snackbarHostState,
            modifier = Modifier
                .windowInsetsPadding(LocalPlayerAwareWindowInsets.current.union(WindowInsets.ime))
                .align(Alignment.BottomCenter),
        )
    }
}

/**
 * «Aleatorio» of a library list, once its lap question is answered: the songs not heard in this lap first, as one shuffled
 * queue on the list's shuffle context. Shared by the header below and the TV list page (ui/tv).
 */
internal fun auraStartLocalPlaylistShuffle(
    playerConnection: PlayerConnection,
    playlist: Playlist,
    songs: List<PlaylistSong>,
    contextId: String,
    shufflePlayed: Set<String>,
    resetMemory: Boolean,
) {
    val seed = ShuffleContexts.seedPlayedIds(
        resetMemory = resetMemory,
        songIds = songs.map { it.song.id },
        shufflePlayed = shufflePlayed,
        playTimeMs = { id ->
            songs.firstOrNull { it.song.id == id }?.song?.song?.totalPlayTime ?: 0L
        },
    )
    val ordered = if (resetMemory) {
        songs.shuffled()
    } else {
        val (unheard, heard) = songs.partition { it.song.id !in seed }
        unheard.shuffled() + heard.shuffled()
    }
    playerConnection.playQueue(
        ListQueue(
            title = playlist.playlist.name,
            items = ordered.map { it.song.toMediaItem() },
            contextId = contextId,
            startShuffled = true,
            seedPlayedIds = seed,
        ),
    )
}

// ── Cabecera ──────────────────────────────────────────────────────────────────────────────────────

/**
 * Cover (with its ✎), title, count line, Aleatorio / Reproducir / ⋯, the "Aleatorio mejorado" pill and
 * "Acerca de".
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun AuraLocalPlaylistHeader(
    playlist: Playlist,
    songs: List<PlaylistSong>,
    contextId: String,
    snackbarHostState: SnackbarHostState,
    onSearch: () -> Unit,
    onMenu: () -> Unit,
    listState: LazyListState,
    modifier: Modifier = Modifier,
    downloadState: Int = Download.STATE_STOPPED,
    enhanced: Boolean = false,
    onEnhance: (() -> Unit)? = null,
    /** «Mezcla inteligente» (every list of this page): build and play the mix from the lap's heard ids; `fallback` = ordinary shuffle. */
    onSmartMix: ((heardIds: Set<String>, fallback: () -> Unit) -> Unit)? = null,
    /** The mix is being built: «Aleatorio» and the «Mezcla inteligente» button show it and take no tap until it is ready. */
    smartMixBuilding: Boolean = false,
) {
    val playerConnection = LocalPlayerConnection.current ?: return
    val isTvOrCar = rememberIsTvOrCar()
    // The unified download button (owner 2026-10-19): offline / MP3 / video in one sheet that asks «todas o elegir».
    var showDownloadSheet by remember { mutableStateOf(false) }
    val editable = playlist.playlist.isEditable || playlist.playlist.id == RadarPlaylist.PLAYLIST_ID
    val coverEditor = rememberPlaylistCoverEditor(playlist, snackbarHostState)

    val playlistLength = remember(songs) { songs.sumOf { it.song.song.duration } }
    val songCount = if (playlist.songCount == 0 && playlist.playlist.remoteSongCount != null) {
        playlist.playlist.remoteSongCount
    } else {
        playlist.songCount
    }

    // Wide pane (an unfolded foldable, a tablet): the cover on the LEFT and this information on its right — the album page's
    // design (registry 426, owner 2026-10-18: «que las listas en modo plegable se vean como el nuevo diseño de los
    // álbumes»); narrow: the centred column it always was.
    // Registry 961: a list YouTube Music or Aura made wears the shared generated cover instead of the mosaic. A cover the
    // user just chose with the ✎ wins at once, before the database row catches up.
    val generated = auraGeneratedCoverFor(playlist.playlist)?.takeUnless { coverEditor.isCustomThumbnail }
    // Row 1049 (review): with the new design no list header draws the frame, the wide one included — its plain cover or mosaic.
    val headerFrame = if (auraBitChordChrome()) null else generated
    // Row 1236: the list's own picture (a saved YouTube list's 2×2 collage is cut to its first cover); a song's cover standing in
    // for a list with none is drawn as it comes.
    val ownArt = playlist.playlist.thumbnailUrl != null
    val cover: @Composable BoxScope.(Dp) -> Unit = { coverSize ->
                // Row 1080: inside the album's sleeve, the sleeve's square corners (it clips at 12 dp) and its sharpness.
                val sleeve = LocalAuraBitChordRelease.current
                when {
                    headerFrame != null -> AuraCover(
                        thumbnailUrl = coverEditor.displayThumbnail,
                        size = coverSize,
                        seed = contextId,
                        shape = AuraShapes.Artwork,
                        decodeTo = 512,
                        generated = headerFrame.copy(buttonBottomEnd = editable),
                    )

                    playlist.thumbnails.isEmpty() -> AuraCover(
                        thumbnailUrl = null,
                        size = coverSize,
                        seed = contextId,
                        shape = if (sleeve) RectangleShape else AuraShapes.Artwork,
                    )

                    // BitChord / Apple Music: single first sleeve (not a 2×2 mosaic).
                    // Generated / custom covers still win above. Registry #961 unchanged.
                    // Adapted from kushagrasinghx/BitChord@06b658585891248bb7dafa117000b22540a96673 (GPL-3.0).
                    else -> AuraCover(
                        thumbnailUrl = coverEditor.displayThumbnail
                            ?: playlist.thumbnails.firstOrNull(),
                        size = coverSize,
                        seed = contextId,
                        shape = if (sleeve) RectangleShape else AuraShapes.Artwork,
                        decodeTo = if (sleeve) auraReleaseSleeveDecode() else 512,
                        listArt = ownArt,
                    )
                }
                if (editable) {
                    OverlayEditButton(
                        visible = true,
                        alignment = Alignment.BottomEnd,
                        onClick = coverEditor.onEditCoverClick,
                    )
                }
    }
    if (LocalAuraBitChordRelease.current) {
        AuraLocalPlaylistReleaseHeader(
            playlist = playlist,
            songs = songs,
            songCount = songCount,
            playlistLength = playlistLength,
            contextId = contextId,
            cover = cover,
            downloadState = downloadState,
            editable = editable,
            enhanced = enhanced,
            onEnhance = onEnhance,
            onSmartMix = onSmartMix,
            smartMixBuilding = smartMixBuilding,
            onDownload = { showDownloadSheet = true },
            modifier = modifier,
        )
    } else {
    val info: @Composable ColumnScope.(Boolean) -> Unit = { wide ->
        val sidePad = if (wide) 0.dp else AuraSpacing.Gutter
        val textPad = if (wide) 0.dp else 32.dp
        val rowArrangement = Arrangement.spacedBy(12.dp, if (wide) Alignment.Start else Alignment.CenterHorizontally)
        // Row 1064 (owner, beta9): under the phone hero the name and its line centred, in BitChord's release-header type.
        val bitChordTitle = !wide && auraBitChordChrome()

        Text(
            text = playlist.playlist.name,
            style = if (bitChordTitle) AuraBitChordHeaderType.Title else AuraType.ScreenTitle,
            color = AuraPalette.OnGround,
            maxLines = 2,
            overflow = AuraDefaultOverflow,
            modifier = Modifier.padding(horizontal = if (bitChordTitle) AURA_BITCHORD_HEADER_GUTTER else textPad),
        )

        Spacer(Modifier.height(6.dp))

        Text(
            text = buildString {
                append(pluralStringResource(R.plurals.n_song, songCount, songCount))
                if (playlistLength > 0) {
                    append(" • ")
                    append(makeTimeString(playlistLength * 1000L))
                }
            },
            style = if (bitChordTitle) AuraBitChordHeaderType.Meta else AuraType.RowSubtitle,
            color = AuraPalette.OnGroundMuted,
            maxLines = 1,
            overflow = AuraDefaultOverflow,
            modifier = if (bitChordTitle) Modifier.padding(horizontal = AURA_BITCHORD_HEADER_GUTTER) else Modifier,
        )

        run {
            val playedSet = rememberPlayedShuffleSet(contextId)
            val playedCount = remember(playedSet, songs) {
                songs.count { it.song.id in playedSet }
            }
            EnhancedShuffleChip(
                playedCount = playedCount,
                total = songs.size,
                modifier = Modifier.padding(top = 10.dp),
                glass = auraBitChordChrome(),
            )
        }

        Spacer(Modifier.height(18.dp))

        val playedForStart = rememberPlayedShuffleSet(contextId)
        val startShuffle: (Boolean) -> Unit = { resetMemory ->
            auraStartLocalPlaylistShuffle(playerConnection, playlist, songs, contextId, playedForStart, resetMemory)
        }
        val onShuffleClick = rememberShuffleMemoryPrompt(
            contextId = contextId,
            playedCount = songs.count {
                it.song.id in playedForStart
            },
            totalCount = songs.size,
            onShuffle = startShuffle,
        )
        // Row 1390: the mix always plays in the list's own `PL:` context (the player's mark, «+» and «Quitar todas» know only
        // that one); a followed YouTube list shuffles in `OL:`, so there its mix keeps its own lap, in `PL:`.
        val mixContextId = ShuffleContexts.playlist(playlist.id)
        val playedForMixOnly = rememberPlayedShuffleSet(mixContextId.takeIf { it != contextId })
        val playedForMix = if (mixContextId == contextId) playedForStart else playedForMixOnly
        // «Mezcla inteligente»: the same lap question, then the lap's unheard songs shuffled with new songs woven in; with
        // nothing left to hear or no suggestion to weave it is the ordinary shuffle above.
        val onSmartMixClick = rememberShuffleMemoryPrompt(
            contextId = mixContextId,
            playedCount = songs.count { it.song.id in playedForMix },
            totalCount = songs.size,
        ) { resetMemory ->
            val heard = ShuffleContexts.seedPlayedIds(
                resetMemory = resetMemory,
                songIds = songs.map { it.song.id },
                shufflePlayed = playedForMix,
                playTimeMs = { id ->
                    songs.firstOrNull { it.song.id == id }?.song?.song?.totalPlayTime ?: 0L
                },
            )
            // Review of row 1390 (row 1392): a followed list's own lap ('contextId') was not the one the answer was about; it carries on.
            onSmartMix?.invoke(heard) { startShuffle(resetMemory && mixContextId == contextId) }
        }
        var smartMixMenu by remember { mutableStateOf(false) }
        // Owner 2026-12-16, design B (row 1391): the first tap shows the comparison sheet once; after that, the short menu.
        var smartMixIntro by rememberSaveable { mutableStateOf(false) }
        val (smartMixIntroShown, setSmartMixIntroShown) = rememberPreference(SmartMixIntroShownKey, false)
        val tvShell = rememberIsTvShell()

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = sidePad),
            horizontalArrangement = rowArrangement,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(Modifier.weight(1f)) {
                // Owner 2026-12-16: one «Aleatorio» button. On an own list a tap opens the choice (Aleatorio / Mezcla
                // inteligente, each saying what it does); the chosen one then asks the lap question. Lists that cannot
                // build the mix shuffle straight away.
                AuraHeaderButton(
                    icon = AuraIcons.Shuffle,
                    label = stringResource(R.string.shuffle),
                    // While the mix builds the button stays enabled and ignores taps: a disabled button loses the TV remote's
                    // focus, which comes back here from the menu (row 897).
                    onClick = {
                        if (!smartMixBuilding) {
                            if (onSmartMix != null) {
                                ActionLog.tap(ActionId.LPL_SMART_MIX_MENU)
                                if (!smartMixIntroShown && !tvShell) {
                                    setSmartMixIntroShown(true); smartMixIntro = true
                                } else {
                                    smartMixMenu = true
                                }
                            } else {
                                ActionLog.tap(ActionId.LPL_SHUFFLE)
                                onShuffleClick()
                            }
                        }
                    },
                    accent = false,
                    modifier = Modifier.fillMaxWidth().tvFocusable(isTvOrCar, scaleFocused = 1f),
                    // The TV remote's focus comes back here from the menu, so the wait shows here too.
                    busy = smartMixBuilding,
                )
                val pickShuffle = {
                    ActionLog.tap(ActionId.LPL_SHUFFLE)
                    smartMixMenu = false
                    onShuffleClick()
                }
                val pickSmartMix = {
                    ActionLog.tap(ActionId.LPL_SMART_MIX)
                    smartMixMenu = false
                    onSmartMixClick()
                }
                if (smartMixIntro) {
                    AuraSmartMixIntroSheet(
                        total = songs.size,
                        unheard = songs.count { it.song.id !in playedForMix },
                        onPickShuffle = { smartMixIntro = false; pickShuffle() },
                        onPickSmartMix = { smartMixIntro = false; pickSmartMix() },
                        onUnderstood = { smartMixIntro = false; smartMixMenu = true },
                        onDismiss = { smartMixIntro = false },
                    )
                }
                if (rememberIsTvShell()) {
                    // T18 (owner 2026-12-06): on the TV, the TV menu panel with the same choice, not the phone's glass dropdown.
                    TvMenuPanel(
                        visible = smartMixMenu,
                        onDismiss = { smartMixMenu = false },
                        content = {
                            Material3MenuGroup(
                                listOf(
                                    Material3MenuItemData(
                                        title = { Text(stringResource(R.string.shuffle), maxLines = 1, overflow = AuraDefaultOverflow) },
                                        description = {
                                            Text(stringResource(R.string.shuffle_plain_desc), maxLines = 2, overflow = AuraDefaultOverflow)
                                        },
                                        onClick = pickShuffle,
                                    ),
                                    Material3MenuItemData(
                                        title = { Text(stringResource(R.string.smart_mix), maxLines = 1, overflow = AuraDefaultOverflow) },
                                        description = {
                                            Text(stringResource(R.string.smart_mix_desc), maxLines = 2, overflow = AuraDefaultOverflow)
                                        },
                                        onClick = pickSmartMix,
                                    ),
                                ),
                            )
                        },
                    )
                } else AuraGlassMenu(expanded = smartMixMenu, onDismissRequest = { smartMixMenu = false }) {
                    listOf(
                        Triple(R.string.shuffle, R.string.shuffle_plain_desc, pickShuffle),
                        Triple(R.string.smart_mix, R.string.smart_mix_desc, pickSmartMix),
                    ).forEach { (title, desc, pick) ->
                        AuraShuffleChoiceCard(
                            title = stringResource(title),
                            description = stringResource(desc),
                            accent = title == R.string.smart_mix,
                            onClick = pick,
                        )
                    }
                }
            }
            AuraHeaderButton(
                icon = AuraIcons.Play,
                label = stringResource(R.string.play),
                onClick = {
                    ActionLog.tap(ActionId.LPL_PLAY)
                    playerConnection.playQueue(
                        ListQueue(
                            title = playlist.playlist.name,
                            items = songs.map { it.song.toMediaItem() },
                            contextId = contextId,
                        ),
                    )
                },
                accent = true,
                modifier = Modifier.weight(1f).tvFocusable(isTvOrCar, scaleFocused = 1f),
            )
        }

        Spacer(modifier.height(12.dp))

        // Search · Más — secondary row so labeled Play/Shuffle stay centered. It wraps: with the smart-mix circle «Mejorar»
        // would not fit a narrow phone or a 560 dp wide header (row 986), so it moves to a second line instead of shrinking.
        FlowRow(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = sidePad),
            horizontalArrangement = rowArrangement,
            verticalArrangement = Arrangement.spacedBy(12.dp),
            itemVerticalAlignment = Alignment.CenterVertically,
        ) {
            AuraHeaderCircleButton(
                icon = AuraIcons.Search,
                contentDescription = stringResource(R.string.search),
                onClick = { ActionLog.tap(ActionId.LPL_SEARCH); onSearch() },
                modifier = Modifier.tvFocusable(isTvOrCar, scaleFocused = 1f),
            )
            AuraHeaderCircleButton(
                icon = if (downloadState == Download.STATE_COMPLETED) AuraIcons.Downloaded else AuraIcons.Download,
                contentDescription = stringResource(R.string.download_or_export_title),
                onClick = { ActionLog.tap(ActionId.LPL_DOWNLOAD); showDownloadSheet = true },
                enabled = songs.isNotEmpty(),
                modifier = Modifier.tvFocusable(isTvOrCar, scaleFocused = 1f),
            )
            AuraHeaderCircleButton(
                icon = AuraIcons.More,
                contentDescription = stringResource(R.string.cd_playlist_more_options),
                onClick = { ActionLog.tap(ActionId.LPL_MENU); onMenu() },
                modifier = Modifier.tvFocusable(isTvOrCar, scaleFocused = 1f),
            )
            if (editable && onEnhance != null) {
                AuraChip(
                    text = stringResource(R.string.playlist_enhance),
                    selected = enhanced,
                    onClick = { ActionLog.tap(ActionId.LPL_ENHANCE); onEnhance() },
                    glass = true,
                    modifier = Modifier.tvFocusable(isTvOrCar, scaleFocused = 1f),
                )
            }
        }

        Spacer(modifier.height(18.dp))

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = sidePad),
        ) {
            AuraSectionLabel(text = stringResource(R.string.about_playlist).uppercase(Locale.ROOT))
            Spacer(Modifier.height(6.dp))
            AuraExpandableText(
                text = stringResource(R.string.aura_local_playlist_about, playlist.playlist.name),
                collapsedMaxLines = 3,
            )
        }
    }

    BoxWithConstraints(modifier = modifier.fillMaxWidth()) {
        if (maxWidth >= AURA_WIDE_HERO_MIN_WIDTH) {
            AuraWideTop(
                thumbnailUrl = playlist.thumbnails.firstOrNull(),
                seed = contextId,
                lean = rememberLeanMode(),
                modifier = Modifier.padding(bottom = 8.dp),
                coverModifier = Modifier.auraSharedHeaderElement(AuraSharedHeroKind.Playlist, playlist.playlist.browseId ?: playlist.playlist.id),
                coverContent = { cover(AURA_WIDE_TOP_COVER) },
                info = { info(true) },
                listArt = ownArt,
            )
        } else {
            // The album page's phone design (owner 2026-10-18: «las portadas de las listas en la parte de arriba cuando el
            // celular no está desplegado no me gusta, las quiero como se muestran las de los álbumes»): the cover is the
            // full-bleed hero that dissolves into the page, the title and the buttons centred right under it.
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 8.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                // Row 1002 (owner 2026-12-06: «Cuando entre dentro de las playlist quiero que siempre mantenga el mismo diseño
                // con marcos»): a list that wears the frame shows it whole, name, mark and ✎, as a centred card.
                // Row 1044 (owner 2026-12-09): in the new design, the Spotify list page's big cover header. Row 1049 (owner 2026-12-09,
                // beta8: «se ve horrible… siempre se vea en pantalla completa pero sin el marco»): never the frame there — the list's
                // plain cover (or the mosaic of its songs' covers), with its ✎ on top.
                val newDesignHero = auraBitChordChrome()
                if (generated != null && !newDesignHero) {
                    AuraFramedHeaderCard(
                        statusBarInset = playlist.songCount > 0 || playlist.playlist.remoteSongCount != 0,
                        content = cover,
                    )
                } else AuraAlbumHero(
                    // BitChord single sleeve on the phone hero too (not mosaic when ≥2 thumbs).
                    thumbnailUrl = coverEditor.displayThumbnail
                        ?: playlist.thumbnails.firstOrNull(),
                    albumId = null,
                    canvasPrimaryUrl = null,
                    canvasFallbackUrl = null,
                    canvasEnabled = false,
                    isPlaying = false,
                    listState = listState,
                    seed = contextId,
                    mosaic = null,
                    listArt = ownArt,
                    overlay = if (editable) {
                        {
                            OverlayEditButton(
                                visible = true,
                                alignment = Alignment.BottomEnd,
                                onClick = coverEditor.onEditCoverClick,
                            )
                        }
                    } else null,
                )

                info(false)
            }
        }
    }
    }

    if (showDownloadSheet) {
        val downloadItems = remember(songs) { songs.map { it.song.toAuraDownloadItem() } }
        AuraDownloadSheet(
            songs = downloadItems,
            title = playlist.playlist.name,
            offlineState = downloadState,
            onDismiss = { showDownloadSheet = false },
        )
    }
}

/**
 * The classic [LocalPlaylistMenu] with the classic lambdas. It lives in its own composable because
 * "Sincronizar" needs [LocalSyncUtils] and the cookie gate, i.e. a composition scope, and the sheet is
 * opened from a lambda.
 */
@Composable
private fun AuraLocalPlaylistMenuHost(
    playlist: Playlist,
    songs: List<PlaylistSong>,
    downloadState: Int,
    snackbarHostState: SnackbarHostState,
    onAiModify: (() -> Unit)?,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
    onShowRemoveDownloadDialog: () -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val playerConnection = LocalPlayerConnection.current ?: return
    val syncUtils = LocalSyncUtils.current
    val scope = rememberCoroutineScope()
    // Same cookie gate the rest of the app uses to know if the user is signed into YouTube Music.
    val (innerTubeCookie) = rememberPreference(InnerTubeCookieKey, "")
    val isLoggedIn = remember(innerTubeCookie) { "SAPISID" in parseCookieString(innerTubeCookie) }

    LocalPlaylistMenu(
        playlist = playlist,
        songs = songs,
        context = context,
        downloadState = downloadState,
        onAiModify = onAiModify,
        onEdit = onEdit,
        onSync = {
            val browseId = playlist.playlist.browseId
            when {
                browseId == null -> {}
                !isLoggedIn -> Toast.makeText(
                    context,
                    context.getString(R.string.sync_login_required),
                    Toast.LENGTH_SHORT,
                ).show()

                else -> {
                    Toast.makeText(
                        context,
                        context.getString(R.string.playlist_syncing),
                        Toast.LENGTH_SHORT,
                    ).show()
                    // The guarded single-playlist sync (an empty or truncated remote page never wipes
                    // the local copy), reporting the real result.
                    scope.launch(Dispatchers.IO) {
                        val ok = syncUtils.syncPlaylistNow(browseId, playlist.id)
                        withContext(Dispatchers.Main) {
                            snackbarHostState.showSnackbar(
                                context.getString(
                                    if (ok) R.string.playlist_synced else R.string.playlist_sync_failed,
                                ),
                            )
                        }
                    }
                }
            }
        },
        onDelete = onDelete,
        onDownload = {
            when (downloadState) {
                Download.STATE_COMPLETED, Download.STATE_DOWNLOADING -> onShowRemoveDownloadDialog()

                else -> songs.forEach { song ->
                    val downloadRequest = DownloadRequest
                        .Builder(song.song.id, song.song.id.toUri())
                        .setCustomCacheKey(song.song.id)
                        .setData(song.song.song.title.toByteArray())
                        .build()
                    DownloadService.sendAddDownload(
                        context,
                        ExoDownloadService::class.java,
                        downloadRequest,
                        false,
                    )
                }
            }
        },
        onQueue = {
            playerConnection.addToQueue(items = songs.map { it.song.toMediaItem() })
        },
        onDismiss = onDismiss,
    )
}

// ── Muebles ───────────────────────────────────────────────────────────────────────────────────────

/** "Añadir música" — the classic footer's primary action, in the new language. */
@Composable
private fun AuraAddMusicButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    AuraHeaderButton(
        icon = AuraIcons.Plus,
        label = stringResource(R.string.add_music),
        onClick = onClick,
        accent = true,
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = AuraSpacing.Gutter, vertical = 10.dp),
    )
}

/** «Mejorar»: one suggestion inside the enhanced view — marked as such; «+» adds it to the playlist, «✕» hides it here. */
@Composable
private fun AuraEnhanceSuggestionRow(
    song: iad1tya.echo.music.db.entities.Song,
    showDivider: Boolean,
    isActive: Boolean,
    isPlaying: Boolean,
    isTvOrCar: Boolean,
    onPlay: () -> Unit,
    onAdd: () -> Unit,
    onHide: () -> Unit,
    /** Row 2080: the list's song this one is related to; null = not known, and nothing is said. */
    reasonTitle: String?,
    previewing: Boolean,
    previewLoading: Boolean,
    /** Row 2080: the artwork plays a preview without touching the queue, as in «Canciones sugeridas». */
    onPreview: () -> Unit,
    modifier: Modifier = Modifier,
) {
    AuraAppleListRowFrame(
        showDivider = showDivider,
        dividerInset = auraAppleDividerInset(song.song.isVideo, null),
        modifier = modifier.background(AuraPalette.Teal.copy(alpha = 0.08f)),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
            Box {
            AuraSongRow(
                title = song.song.title,
                subtitle = song.artists.joinToString { it.name },
                thumbnailUrl = song.song.thumbnailUrl,
                seed = song.id,
                isActive = isActive || previewing,
                isPlaying = if (previewing) !previewLoading else isPlaying,
                explicit = song.song.explicit,
                artworkSize = auraAppleArtworkWidth(song.song.isVideo),
                artworkRatio = auraAppleArtworkRatio(song.song.isVideo),
                artworkShape = AuraShapes.Artwork,
                typeChip = stringResource(R.string.playlist_enhance_suggested),
                showQualityBadge = false,
                appleLayout = true,
                onClick = onPlay,
                modifier = Modifier.fillMaxWidth().tvFocusable(isTvOrCar, AuraShapes.Highlight, scaleFocused = 1f),
            )
            // Not on TV: an extra stop for the remote on every row.
            if (!isTvOrCar) {
                Box(
                    Modifier
                        .align(Alignment.CenterStart)
                        .size(width = auraAppleArtworkWidth(song.song.isVideo), height = 50.dp)
                        .clip(AuraShapes.Artwork)
                        .clickable(onClickLabel = stringResource(R.string.suggestion_preview), onClick = onPreview),
                )
            }
            }
            if (reasonTitle != null) {
                Text(
                    text = stringResource(R.string.suggestion_reason, reasonTitle),
                    style = AuraType.QualityBadge,
                    color = AuraPalette.Teal,
                    maxLines = 1,
                    overflow = AuraDefaultOverflow,
                    modifier = Modifier.padding(start = auraAppleDividerInset(song.song.isVideo, null), bottom = 6.dp),
                )
            }
            }
            AuraIconButton(
                icon = AuraIcons.Plus,
                contentDescription = stringResource(R.string.add_to_playlist),
                onClick = onAdd,
                tint = AuraPalette.Teal,
            )
            AuraDrawableIconButton(
                painterId = R.drawable.close,
                contentDescription = stringResource(R.string.playlist_enhance_hide),
                onClick = onHide,
                size = 18.dp,
                tint = AuraPalette.OnGroundMuted,
            )
        }
    }
}

/** [AuraIconButton] for a glyph that only exists as a drawable (the padlock). */
@Composable
internal fun AuraDrawableIconButton(
    painterId: Int,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    size: Dp = 20.dp,
    tint: Color = AuraPalette.OnGround,
) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .sizeIn(minWidth = AuraSpacing.MinTouchTarget, minHeight = AuraSpacing.MinTouchTarget)
            .clip(CircleShape)
            .auraClickableInternal(onClick = onClick, contentDescription = contentDescription)
            .auraButtonName(contentDescription),
    ) {
        Icon(
            painter = painterResource(painterId),
            contentDescription = null,
            tint = tint,
            modifier = Modifier.size(size),
        )
    }
}
