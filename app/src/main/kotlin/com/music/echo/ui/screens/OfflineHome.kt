package iad1tya.echo.music.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.navigation.NavController
import iad1tya.echo.music.LocalDatabase
import iad1tya.echo.music.LocalDownloadUtil
import iad1tya.echo.music.LocalPlayerAwareWindowInsets
import iad1tya.echo.music.LocalPlayerConnection
import iad1tya.echo.music.R
import iad1tya.echo.music.constants.OfflineModeKey
import iad1tya.echo.music.db.OfflineCollection
import iad1tya.echo.music.db.entities.Song
import iad1tya.echo.music.extensions.toMediaItem
import iad1tya.echo.music.extensions.tryOrNull
import iad1tya.echo.music.ui.newui.AURA_QUICK_TILE_GAP
import iad1tya.echo.music.ui.newui.AURA_QUICK_TILE_HEIGHT
import iad1tya.echo.music.ui.newui.AuraAppleCoverDividerInset
import iad1tya.echo.music.ui.newui.AuraAppleListRowFrame
import iad1tya.echo.music.ui.newui.AuraCover
import iad1tya.echo.music.ui.newui.AuraCoverCard
import iad1tya.echo.music.ui.newui.AuraDefaultOverflow
import iad1tya.echo.music.ui.newui.AuraGlassRowMinHeight
import iad1tya.echo.music.ui.newui.AuraIconGlyph
import iad1tya.echo.music.ui.newui.AuraIcons
import iad1tya.echo.music.ui.newui.AuraPalette
import iad1tya.echo.music.ui.newui.AuraScreenHeader
import iad1tya.echo.music.ui.newui.AuraSearchInputBar
import iad1tya.echo.music.ui.newui.AuraSectionHeader
import iad1tya.echo.music.ui.newui.AuraShapes
import iad1tya.echo.music.ui.newui.AuraSongRow
import iad1tya.echo.music.ui.newui.AuraStableCoverImage
import iad1tya.echo.music.ui.newui.AuraSpacing
import iad1tya.echo.music.ui.newui.AuraType
import iad1tya.echo.music.ui.newui.AuraWidthClass
import iad1tya.echo.music.ui.newui.auraGlassSegment
import iad1tya.echo.music.ui.newui.auraQuickTileHeight
import iad1tya.echo.music.ui.newui.auraPortadaSectionTitle
import iad1tya.echo.music.ui.newui.OfflineHideKeyboardOnScroll
import iad1tya.echo.music.ui.newui.OfflineSearchFilter
import iad1tya.echo.music.ui.newui.OfflineSearchIndex
import iad1tya.echo.music.ui.newui.OfflineSearchUi
import iad1tya.echo.music.ui.newui.ScrollStateBusReporter
import iad1tya.echo.music.ui.newui.auraAppleDurationLabel
import iad1tya.echo.music.ui.newui.auraClickableInternal
import iad1tya.echo.music.ui.newui.auraQuickAccessColumns
import iad1tya.echo.music.ui.newui.auraScreenBackground
import iad1tya.echo.music.ui.newui.auraWindowInfo
import iad1tya.echo.music.ui.newui.offlineArtistItems
import iad1tya.echo.music.ui.newui.offlineCollectionSubtitle
import iad1tya.echo.music.ui.newui.offlineSearchItems
import iad1tya.echo.music.ui.newui.rememberAuraBloom
import iad1tya.echo.music.ui.newui.rememberAuraNewHomeScale
import iad1tya.echo.music.ui.newui.rememberAuraVoiceSearch
import iad1tya.echo.music.ui.newui.rememberOfflineLibrary
import iad1tya.echo.music.ui.newui.rememberOfflineSearchResult
import iad1tya.echo.music.ui.newui.rememberOfflineSearchUi
import iad1tya.echo.music.ui.utils.COVER_LIST_BUCKET
import iad1tya.echo.music.ui.utils.formatFileSize
import iad1tya.echo.music.ui.utils.rememberIsTvOrCar
import iad1tya.echo.music.ui.utils.tvFocusable
import iad1tya.echo.music.utils.rememberPreference
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale
import iad1tya.echo.music.utils.ActionId
import iad1tya.echo.music.utils.ActionLog

/**
 * Offline body: shown instead of network feeds when [OfflineModeKey] is ON. Disable toggle lives ON
 * THIS SCREEN (owner request) — not only in Settings.
 *
 * OWNER DIRECTIVE 2026-09-14 ("el modo sin conexión puede reproducir lo que está en caché, lo
 * descargado y lo exportado a video y a MP3"): it lists EVERYTHING offline playback can serve —
 * downloads, songs whose listen-cache copy is COMPLETE, exported MP3s and exported videos. The
 * player already plays all four with no network (MusicService's download / exported-URI / full
 * listen-cache branches); before, this screen only listed downloads, so the rest was unreachable.
 * The set itself is [rememberOfflineLibrary]: ONE definition shared with the search below.
 *
 * OWNER 2026-10-20 ("el modo sin conexión también lo veo básico y me gustaría que tenga su propio buscador, pero que
 * solo busque de las que están disponibles"): a header that says how much is available, the offline search (a field that
 * filters ONLY that set, in place, grouped as Canciones / Álbumes / Listas / Artistas), quick tiles (Reproducir todo,
 * Aleatorio, Mis descargas, Almacenamiento), the cover shelves and what was played recently, in the colours of the cover
 * that is playing, and two columns of rows once the pane is wide (unfolded).
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun DownloadedOnlyView(
    navController: NavController,
    modifier: Modifier = Modifier,
    /**
     * 🔴 true cuando aquí nos ha traído la FALTA DE RED y no el interruptor del dueño (punto 4,
     * 2026-09-17). Solo cambia el cartel de arriba, porque el cuerpo — lo descargado, lo cacheado
     * completo y lo exportado — es el mismo en los dos casos.
     *
     * Y el cartel tiene que cambiar: el del manual ofrece "Desactivar", que con el automático sería
     * un placebo — apagaría un interruptor que ya está apagado y la app seguiría sin conexión porque
     * sigue sin haber red. En automático el cartel explica lo que pasa y promete lo que hace
     * (volver solo), que es lo único cierto.
     */
    automatic: Boolean = false,
    /** Row 1151 (review): the offline Inicio keeps the account pill, the only phone door to Ajustes and Historial. */
    accountPill: Boolean = false,
    /** Row 2262: false on the TV, whose Inicio draws its own ground and backdrop behind this view. */
    ownGround: Boolean = true,
) {
    val database = LocalDatabase.current
    val playerConnection = LocalPlayerConnection.current ?: return
    var offlineMode by rememberPreference(OfflineModeKey, false)
    val scope = rememberCoroutineScope()
    val focusManager = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current

    val everything = rememberOfflineLibrary()
    // Owner 2026-12-26: what is marked «No recomendar» is only found by the search ([index]).
    val notRecommended by iad1tya.echo.music.dislike.NotRecommended.live.collectAsState()
    val library = remember(everything, notRecommended) { everything.without(notRecommended) }
    val ui = rememberOfflineSearchUi(playerConnection, navController, onDismiss = {})
    val index = rememberOfflineSearchIndex(everything)
    val availableById = remember(library) { library.allSongs.associateBy { it.id } }

    // Owner 2026-10-18: «en el modo sin conexión quiero que muestre SIEMPRE las listas y álbumes descargados». Both shelves
    // come first, and the empty state only appears when there is truly nothing to play or open.
    val nothingOffline = library.isEmpty && library.albums.isEmpty() && library.playlists.isEmpty()

    // ── Search (state of this screen; never stored, never sent anywhere) ─────────────────────────────────────────────
    var query by rememberSaveable(stateSaver = TextFieldValue.Saver) { mutableStateOf(TextFieldValue()) }
    var fieldActive by rememberSaveable { mutableStateOf(false) }
    var filter by rememberSaveable { mutableStateOf(OfflineSearchFilter.ALL) }
    var artistId by rememberSaveable { mutableStateOf<String?>(null) }
    val focusRequester = remember { FocusRequester() }
    val searching = query.text.isNotBlank()
    val result by rememberOfflineSearchResult(index, query.text)
    val openArtist = remember(index, artistId) { artistId?.let { id -> index.artists.firstOrNull { it.id == id } } }
    val openArtistSongs = remember(index, openArtist) { openArtist?.let { index.songsOf(it.id) }.orEmpty() }
    BackHandler(enabled = openArtist != null || searching) {
        if (openArtist != null) {
            artistId = null
        } else {
            query = TextFieldValue("")
            fieldActive = false
            focusManager.clearFocus()
            keyboard?.hide()
        }
    }
    val voice = rememberAuraVoiceSearch(
        onPartial = { spoken -> query = TextFieldValue(spoken, TextRange(spoken.length)) },
        onResult = { spoken ->
            query = TextFieldValue(spoken, TextRange(spoken.length))
            fieldActive = true
        },
    )

    // ── Recently played that plays with no network ──────────────────────────────────────────────────────────────────
    val recentSongs by remember(database) { database.recentlyPlayedSongs(RECENT_SCAN) }.collectAsState(initial = emptyList())
    val recentOffline = remember(recentSongs, availableById) {
        recentSongs.mapNotNull { availableById[it.id] }.take(RECENT_SHOWN)
    }

    // Owner 2026-12-21 («lo del corazón me refiero a favoritos, no funciona cuando no hay conexión»): offline, Inicio and
    // Biblioteca are this screen, which had no door to the liked songs. These are the liked ones that play with no network.
    val likedOffline = remember(library) { library.allSongs.filter { it.song.liked } }

    // The portada's cover: the song playing when it plays offline, else the latest one played, else the first available.
    val portadaSong = remember(ui.playingId, recentOffline, library) {
        ui.playingId?.let { availableById[it] } ?: recentOffline.firstOrNull() ?: library.allSongs.firstOrNull()
    }

    // ── Storage used by the downloads: one measurement per change of the list, never a loop ─────────────────────────
    val downloadUtil = LocalDownloadUtil.current
    var storageBytes by remember { mutableLongStateOf(-1L) }
    LaunchedEffect(library.downloaded.size) {
        storageBytes = if (library.downloaded.isEmpty()) {
            -1L
        } else {
            withContext(Dispatchers.IO) { tryOrNull { downloadUtil.downloadCache.cacheSpace } ?: -1L }
        }
    }

    val likedTitle = stringResource(R.string.liked)
    val downloadsTitle = stringResource(R.string.downloaded_songs)
    val cachedTitle = stringResource(R.string.cached_playlist)
    val exportedTitle = stringResource(R.string.action_exported)
    val exportedVideosTitle = stringResource(R.string.exported_videos_playlist)
    val offlineQueueTitle = stringResource(R.string.offline_home_title)
    val recentTitle = stringResource(R.string.offline_recent_title)
    val albumsTitle = stringResource(R.string.offline_downloaded_albums)
    val playlistsTitle = stringResource(R.string.offline_downloaded_playlists)

    // Owner 2026-12-12 («C · Dial»): on a phone with the new design, everything in glass groups headed by small capitals, as
    // Radio. TV, car, wide windows and the previous design keep the tiles and shelves below.
    val window = auraWindowInfo()
    val dialPhone = rememberAuraNewHomeScale() != null && window.widthClass == AuraWidthClass.Compact && !window.isCompactHeight

    val bloom = rememberAuraBloom(ui.playingId)
    val listState = rememberLazyListState()
    ScrollStateBusReporter { listState.isScrollInProgress }
    OfflineHideKeyboardOnScroll(listState)

    BoxWithConstraints(modifier = modifier.fillMaxSize().then(if (ownGround) Modifier.auraScreenBackground(bloom, intensity = 1f) else Modifier)) {
        // Wide (unfolded): two columns of song rows and bigger cover cards. The phone keeps the single column it had.
        val twoColumns = maxWidth >= OFFLINE_TWO_COLUMNS_MIN_WIDTH
        val columns = if (twoColumns) 2 else 1
        val cardWidth = if (twoColumns) OFFLINE_WIDE_CARD_WIDTH else OFFLINE_CARD_WIDTH
        val paneInner = maxWidth - AuraSpacing.Gutter * 2
        val dial = dialPhone && !twoColumns

        val likedRows = remember(likedOffline, columns) { likedOffline.chunked(columns) }
        val downloadedRows = remember(library.downloaded, columns) { library.downloaded.chunked(columns) }
        val cachedRows = remember(library.cached, columns) { library.cached.chunked(columns) }
        val exportedRows = remember(library.exported, columns) { library.exported.chunked(columns) }
        val exportedVideoRows = remember(library.exportedVideos, columns) { library.exportedVideos.chunked(columns) }

        val showAccountPill = accountPill && rememberAuraNewHomeScale() != null && iad1tya.echo.music.ui.newui.auraHasTopActions()
        LazyColumn(
            state = listState,
            contentPadding = LocalPlayerAwareWindowInsets.current.asPaddingValues(),
            modifier = Modifier.fillMaxSize(),
        ) {
            if (showAccountPill) {
                item(key = "offline_account", contentType = "offline_account") {
                    androidx.compose.foundation.layout.Row(
                        modifier = Modifier.padding(start = 12.dp, top = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) { iad1tya.echo.music.ui.newui.AuraBitChordTopActions() }
                }
            }
            item(key = "offline_header", contentType = "offline_header") {
                AuraScreenHeader(
                    title = stringResource(R.string.offline_home_title),
                    label = if (library.isEmpty) {
                        null
                    } else {
                        pluralStringResource(
                            R.plurals.offline_songs_available,
                            library.allSongs.size,
                            library.allSongs.size,
                        ).uppercase(Locale.ROOT)
                    },
                )
            }

            // Owner 2026-12-21: «el modo sin conexión quiero que tenga portada y diga Sigue disfrutando de tu música sin conexión».
            if (!nothingOffline && !searching && openArtist == null) {
                item(key = "offline_portada", contentType = "offline_portada") {
                    OfflinePortada(song = portadaSong)
                }
            }

            // The offline search: filters ONLY what is available offline. Nothing to search when nothing is available.
            if (!nothingOffline || !(everything.isEmpty && everything.albums.isEmpty() && everything.playlists.isEmpty())) {
                item(key = "offline_search", contentType = "offline_search") {
                    AuraSearchInputBar(
                        value = query,
                        onValueChange = { query = it },
                        placeholder = stringResource(R.string.offline_search_placeholder),
                        active = fieldActive || searching,
                        onLeadingClick = {
                            if (fieldActive || searching) {
                                query = TextFieldValue("")
                                fieldActive = false
                                focusManager.clearFocus()
                                keyboard?.hide()
                            } else {
                                fieldActive = true
                                runCatching { focusRequester.requestFocus() }
                            }
                        },
                        onSubmit = {
                            focusManager.clearFocus()
                            keyboard?.hide()
                        },
                        onClear = { query = TextFieldValue("") },
                        onVoice = voice.launch,
                        voiceActive = voice.active,
                        focusRequester = focusRequester,
                        onFieldTap = { fieldActive = true },
                        offlineMode = true,
                        sourceIsLocal = true,
                    )
                }
            }

            when {
                openArtist != null -> offlineArtistItems(ui, openArtist, openArtistSongs) { artistId = null }

                searching -> offlineSearchItems(
                    ui = ui,
                    result = result,
                    filter = filter,
                    onFilter = { filter = it },
                    onOpenArtist = { artistId = it.id },
                )

                else -> {
                    item(key = "offline_banner", contentType = "offline_banner") {
                        if (dial) {
                            OfflineDialStatusGroup(
                                automatic = automatic,
                                showDisable = !nothingOffline,
                                onDisable = { offlineMode = false },
                            )
                        } else {
                            OfflineStatusCard(
                                automatic = automatic,
                                // In the empty state the same action is the big button below.
                                showDisable = !nothingOffline,
                                onDisable = { offlineMode = false },
                            )
                        }
                    }

                    if (nothingOffline) {
                        item(key = "offline_empty", contentType = "offline_empty") {
                            OfflineEmptyState(automatic = automatic, onDisable = { offlineMode = false })
                        }
                        return@LazyColumn
                    }

                    // Quick tiles: the things you do first when you have no data.
                    item(key = "offline_tiles", contentType = "offline_tiles") {
                        val tiles = buildList {
                            if (library.allSongs.isNotEmpty()) {
                                add(
                                    OfflineTile(
                                        icon = AuraIcons.Play,
                                        title = stringResource(R.string.play_all),
                                        subtitle = pluralStringResource(
                                            R.plurals.n_song, library.allSongs.size, library.allSongs.size,
                                        ),
                                        onClick = { ActionLog.tap(ActionId.OFFHOME_PLAY_ALL); ui.playSongs(offlineQueueTitle, library.allSongs, 0, false) },
                                    ),
                                )
                                add(
                                    OfflineTile(
                                        icon = AuraIcons.Shuffle,
                                        title = stringResource(R.string.shuffle),
                                        subtitle = stringResource(R.string.offline_tile_shuffle_hint),
                                        onClick = { ActionLog.tap(ActionId.OFFHOME_SHUFFLE); ui.playSongs(offlineQueueTitle, library.allSongs, 0, true) },
                                    ),
                                )
                            }
                            if (likedOffline.isNotEmpty()) {
                                add(
                                    OfflineTile(
                                        icon = AuraIcons.HeartFilled,
                                        title = likedTitle,
                                        subtitle = pluralStringResource(
                                            R.plurals.n_song, likedOffline.size, likedOffline.size,
                                        ),
                                        onClick = { ActionLog.tap(ActionId.OFFHOME_LIKED); ui.playSongs(likedTitle, likedOffline, 0, false) },
                                    ),
                                )
                            }
                            if (library.downloaded.isNotEmpty()) {
                                add(
                                    OfflineTile(
                                        icon = AuraIcons.Downloaded,
                                        title = stringResource(R.string.offline_tile_downloads),
                                        subtitle = pluralStringResource(
                                            R.plurals.n_song, library.downloaded.size, library.downloaded.size,
                                        ),
                                        onClick = { ActionLog.tap(ActionId.OFFHOME_DOWNLOADS); navController.navigate("auto_playlist/downloaded") },
                                        opensScreen = true,
                                    ),
                                )
                                add(
                                    OfflineTile(
                                        icon = AuraIcons.Download,
                                        title = stringResource(R.string.storage),
                                        // Until the first measurement lands nothing is printed: a "0 B" that later
                                        // jumps would be a number the screen never knew.
                                        subtitle = storageBytes.takeIf { it >= 0L }?.let { formatFileSize(it) },
                                        onClick = { ActionLog.tap(ActionId.OFFHOME_STORAGE); navController.navigate("settings/storage") },
                                        opensScreen = true,
                                    ),
                                )
                            }
                        }
                        if (dial) {
                            OfflineDialListenGroup(tiles = tiles)
                        } else {
                            OfflineTiles(tiles = tiles, paneInner = paneInner, modifier = Modifier.padding(top = 4.dp))
                        }
                    }

                    val openAlbum: (OfflineCollection) -> Unit = { ActionLog.tap(ActionId.OFFHOME_ALBUM); navController.navigate("album/${it.id}") }
                    val playAlbum: (OfflineCollection) -> Unit = { collection ->
                        scope.launch {
                            val songs = withContext(Dispatchers.Default) { index.songsOfAlbum(collection.id) }
                            ui.playSongs(collection.title, songs, 0, false)
                        }
                    }
                    val openPlaylist: (OfflineCollection) -> Unit = { ActionLog.tap(ActionId.OFFHOME_PLAYLIST); navController.navigate("local_playlist/${it.id}") }
                    val playPlaylist: (OfflineCollection) -> Unit = { collection ->
                        scope.launch {
                            // Only the songs of the list that play with no network, in the list's order.
                            val songs = withContext(Dispatchers.IO) {
                                database.playlistSongs(collection.id).first()
                                    .mapNotNull { availableById[it.song.id] }
                            }
                            ui.playSongs(collection.title, songs, 0, false)
                        }
                    }
                    // «C · Dial»: one glass group of rows per kind, each row its own lazy item (a long list is not composed whole).
                    fun dialCollections(groupKey: String, title: String, collections: List<OfflineCollection>, onClick: (OfflineCollection) -> Unit, onPlay: (OfflineCollection) -> Unit) {
                        item(key = groupKey, contentType = "offline_group_label") {
                            OfflineDialGroupLabel(text = title, count = collections.size)
                        }
                        itemsIndexed(collections, key = { _, c -> "${groupKey}_${c.id}" }, contentType = { _, _ -> "offline_collection_row" }) { i, collection ->
                            OfflineDialCollectionRow(
                                collection = collection,
                                first = i == 0,
                                last = i == collections.lastIndex,
                                onClick = { onClick(collection) },
                                onPlay = { onPlay(collection) },
                            )
                        }
                    }
                    if (library.albums.isNotEmpty()) {
                        if (dial) {
                            dialCollections("offline_albums", albumsTitle, library.albums, openAlbum, playAlbum)
                        } else {
                            item(key = "offline_albums", contentType = "offline_collections") {
                                OfflineCollectionRow(
                                    title = albumsTitle,
                                    collections = library.albums,
                                    cardWidth = cardWidth,
                                    onClick = openAlbum,
                                    onPlay = playAlbum,
                                )
                            }
                        }
                    }
                    if (library.playlists.isNotEmpty()) {
                        if (dial) {
                            dialCollections("offline_playlists", playlistsTitle, library.playlists, openPlaylist, playPlaylist)
                        } else {
                            item(key = "offline_playlists", contentType = "offline_collections") {
                                OfflineCollectionRow(
                                    title = playlistsTitle,
                                    collections = library.playlists,
                                    cardWidth = cardWidth,
                                    onClick = openPlaylist,
                                    onPlay = playPlaylist,
                                )
                            }
                        }
                    }

                    if (recentOffline.isNotEmpty()) {
                        item(key = "offline_recent", contentType = "offline_recent") {
                            OfflineRecentRow(
                                title = recentTitle,
                                songs = recentOffline,
                                cardWidth = if (dial) OFFLINE_DIAL_RECENT_WIDTH else cardWidth,
                                ui = ui,
                                dial = dial,
                            )
                        }
                    }

                    // One section per offline source; a tap plays that section as the queue.
                    fun section(sectionKey: String, title: String, songs: List<Song>, rows: List<List<Song>>) {
                        if (songs.isEmpty()) return
                        item(key = "header_$sectionKey", contentType = "offline_section_header") {
                            if (dial) {
                                OfflineDialGroupLabel(text = title, count = songs.size, onPlayAll = { ui.playSongs(title, songs, 0, false) })
                            } else {
                                AuraSectionHeader(
                                    title = title,
                                    onPlayAll = { ui.playSongs(title, songs, 0, false) },
                                )
                            }
                        }
                        itemsIndexed(
                            items = rows,
                            key = { _, row -> "${sectionKey}_${row.first().id}" },
                            contentType = { _, _ -> "offline_song_row" },
                        ) { rowIndex, row ->
                            Row(modifier = Modifier.fillMaxWidth().animateItem()) {
                                row.forEachIndexed { column, song ->
                                    val songIndex = rowIndex * columns + column
                                    Box(modifier = Modifier.weight(1f)) {
                                        OfflineSongCell(
                                            song = song,
                                            songIndex = songIndex,
                                            songs = songs,
                                            title = title,
                                            ui = ui,
                                            dial = dial,
                                        )
                                    }
                                }
                                repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
                            }
                        }
                    }

                    section("liked", likedTitle, likedOffline, likedRows)
                    section("downloaded", downloadsTitle, library.downloaded, downloadedRows)
                    section("cached", cachedTitle, library.cached, cachedRows)
                    section("exported", exportedTitle, library.exported, exportedRows)
                    section("exported_videos", exportedVideosTitle, library.exportedVideos, exportedVideoRows)
                }
            }
        }
    }
}

@Composable
private fun rememberOfflineSearchIndex(library: iad1tya.echo.music.ui.newui.OfflineLibrary): OfflineSearchIndex =
    remember(library) { OfflineSearchIndex(library.allSongs, library.albums, library.playlists) }

/** The Apple-style renglón of a song of the offline sections (same design as Local and the library lists). */
@Composable
private fun OfflineSongCell(
    song: Song,
    songIndex: Int,
    songs: List<Song>,
    title: String,
    ui: OfflineSearchUi,
    dial: Boolean = false,
) {
    val row: @Composable () -> Unit = {
        AuraSongRow(
            title = song.song.title,
            subtitle = song.artists.joinToString { it.name },
            thumbnailUrl = song.song.thumbnailUrl,
            seed = song.id,
            isActive = song.id == ui.playingId,
            isPlaying = ui.isPlaying,
            liked = song.song.liked,
            explicit = song.song.explicit,
            inLibrary = song.song.inLibrary != null,
            format = song.format,
            durationLabel = auraAppleDurationLabel(song.song.duration.takeIf { it > 0 }),
            swipeMediaItem = song.toMediaItem(),
            onClick = {
                ActionLog.tap(ActionId.OFFHOME_SONG)
                if (song.id == ui.playingId) {
                    ui.togglePlayPause()
                } else {
                    ui.playSongs(title, songs, songIndex, false)
                }
            },
            onLongClick = { ActionLog.tap(ActionId.OFFHOME_SONG_MENU); ui.longPressSongMenu(song) },
            onMenuClick = { ui.showSongMenu(song) },
        )
    }
    if (dial) {
        // «C · Dial»: the same row inside its section's glass group, a hairline under the text as in the list frame.
        Box(
            contentAlignment = Alignment.CenterStart,
            modifier = Modifier
                .padding(horizontal = AuraSpacing.Gutter)
                .fillMaxWidth()
                .auraGlassSegment(
                    first = songIndex == 0,
                    last = songIndex == songs.lastIndex,
                    dividerInset = OFFLINE_DIAL_ROW_PAD + AuraAppleCoverDividerInset,
                )
                .heightIn(min = AuraGlassRowMinHeight)
                .padding(horizontal = OFFLINE_DIAL_ROW_PAD, vertical = 4.dp),
        ) {
            row()
        }
        return
    }
    // Apple-style renglones (owner request): the offline body is a PURE song list, with the
    // same row design as Local and the library lists, inside BOTH shells.
    AuraAppleListRowFrame(
        showDivider = songIndex < songs.lastIndex,
        dividerInset = AuraAppleCoverDividerInset,
    ) {
        row()
    }
}

private val OFFLINE_TWO_COLUMNS_MIN_WIDTH = 600.dp
private val OFFLINE_CARD_WIDTH = 140.dp
private val OFFLINE_WIDE_CARD_WIDTH = 168.dp
private const val RECENT_SCAN = 60
private const val RECENT_SHOWN = 15
private val OFFLINE_DIAL_RECENT_WIDTH = 84.dp
private val OFFLINE_DIAL_ROW_PAD = 12.dp

// ── Portada ───────────────────────────────────────────────────────────────────────────────────────────────────────────

/** The cover of an offline song across the pane, fading into the ground under the line «Sigue disfrutando de tu música sin conexión». */
@Composable
private fun OfflinePortada(song: Song?) {
    Box(
        contentAlignment = Alignment.BottomStart,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = AuraSpacing.Gutter, vertical = 6.dp)
            .height(OFFLINE_PORTADA_HEIGHT)
            .clip(AuraShapes.Card)
            .background(AuraPalette.PlayButtonGradient),
    ) {
        val coverUrl = song?.song?.thumbnailUrl
        if (!coverUrl.isNullOrBlank()) {
            AuraStableCoverImage(
                url = coverUrl,
                contentScale = ContentScale.Crop,
                // The list-size file: the one a download pre-caches, so the cover shows with no network.
                decodeTo = COVER_LIST_BUCKET,
                seed = song?.id,
                modifier = Modifier.matchParentSize(),
            )
        }
        Box(
            modifier = Modifier
                .matchParentSize()
                .background(Brush.verticalGradient(listOf(Color.Transparent, AuraPalette.Ground.copy(alpha = 0.85f)))),
        )
        Text(
            text = stringResource(R.string.offline_portada_title),
            style = auraPortadaSectionTitle(),
            color = AuraPalette.OnGround,
            modifier = Modifier.padding(16.dp),
        )
    }
}

private val OFFLINE_PORTADA_HEIGHT = 200.dp

// ── Status ────────────────────────────────────────────────────────────────────────────────────────────────────────────

/**
 * Why you are looking at this and what the app promises: the old banner, in the app's own material (SurfaceFill plate, hairline,
 * the play button's gradient for the glyph) instead of a Material `secondaryContainer`. "Volver online" exists only for the
 * manual switch — with the automatic mode it would be a placebo (see [DownloadedOnlyView]).
 */
@Composable
private fun OfflineStatusCard(
    automatic: Boolean,
    showDisable: Boolean,
    onDisable: () -> Unit,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = AuraSpacing.Gutter, vertical = 6.dp)
            .clip(AuraShapes.Card)
            .background(AuraPalette.CardFill)
            .border(1.dp, AuraPalette.SurfaceLine, AuraShapes.Card)
            .padding(horizontal = 12.dp, vertical = 10.dp),
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(40.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(AuraPalette.PlayButtonGradient),
        ) {
            AuraIconGlyph(
                icon = AuraIcons.CloudOff,
                contentDescription = null,
                size = 22.dp,
                tint = AuraPalette.OnAccent,
            )
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = stringResource(if (automatic) R.string.offline_auto_title else R.string.offline_mode),
                style = AuraType.RowTitle,
                color = AuraPalette.OnGround,
                maxLines = 1,
                overflow = AuraDefaultOverflow,
            )
            Text(
                text = stringResource(if (automatic) R.string.offline_auto_hint else R.string.offline_banner_hint),
                style = AuraType.RowSubtitle,
                color = AuraPalette.OnGroundMuted,
                maxLines = 3,
                overflow = AuraDefaultOverflow,
            )
        }
        if (!automatic && showDisable) {
            TextButton(onClick = { ActionLog.tap(ActionId.OFFHOME_GO_ONLINE); onDisable() }) {
                Text(
                    text = stringResource(R.string.offline_disable),
                    style = AuraType.RowSubtitle,
                    color = AuraPalette.Teal,
                )
            }
        }
        // The player's offline session with a network present: it can be wrong (it guards against a stall, not a fact),
        // so the user can end it. With no network at all there is nothing to retry.
        val playbackOffline by iad1tya.echo.music.playback.PlaybackOfflineSession.active.collectAsState()
        val online by iad1tya.echo.music.utils.NetworkState.online.collectAsState()
        if (automatic && playbackOffline && online) {
            TextButton(
                onClick = {
                    ActionLog.tap(ActionId.OFFHOME_RETRY_ONLINE)
                    if (iad1tya.echo.music.utils.NetworkState.retryInternet()) {
                        iad1tya.echo.music.playback.PlaybackOfflineSession.requestRetryOnline()
                    }
                },
            ) {
                Text(
                    text = stringResource(R.string.offline_retry_online),
                    style = AuraType.RowSubtitle,
                    color = AuraPalette.Teal,
                )
            }
        } else if (automatic && online) {
            // The screens' own «no internet» ([iad1tya.echo.music.utils.NetworkState.lackedInternetEpoch]) can be wrong too.
            TextButton(onClick = { ActionLog.tap(ActionId.OFFHOME_RETRY_ONLINE); iad1tya.echo.music.utils.NetworkState.retryInternet() }) {
                Text(
                    text = stringResource(R.string.offline_retry_online),
                    style = AuraType.RowSubtitle,
                    color = AuraPalette.Teal,
                )
            }
        }
    }
}

/**
 * Nothing downloaded, cached or exported. Calm, and with the one thing that helps: how to get music here, and — only when the
 * user chose offline mode themselves — the button that leaves it. With the automatic mode there is nothing to press (it comes
 * back by itself), so it says that instead of showing a button that would do nothing.
 */
@Composable
private fun OfflineEmptyState(
    automatic: Boolean,
    onDisable: () -> Unit,
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp),
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = AuraSpacing.Gutter + 8.dp, vertical = 36.dp),
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(72.dp)
                .clip(RoundedCornerShape(22.dp))
                .background(AuraPalette.PlayButtonGradient),
        ) {
            AuraIconGlyph(
                icon = AuraIcons.Downloaded,
                contentDescription = null,
                size = 34.dp,
                tint = AuraPalette.OnAccent,
            )
        }
        Spacer(Modifier.height(4.dp))
        Text(
            text = stringResource(R.string.offline_empty_title),
            style = AuraType.RowTitle,
            color = AuraPalette.OnGround,
            textAlign = TextAlign.Center,
        )
        Text(
            text = stringResource(R.string.offline_empty_all),
            style = AuraType.RowSubtitle,
            color = AuraPalette.OnGroundMuted,
            textAlign = TextAlign.Center,
        )
        Text(
            text = stringResource(R.string.offline_empty_how),
            style = AuraType.RowSubtitle,
            color = AuraPalette.OnGroundFaint,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(6.dp))
        if (automatic) {
            Text(
                text = stringResource(R.string.offline_empty_auto),
                style = AuraType.RowSubtitle,
                color = AuraPalette.Teal,
                textAlign = TextAlign.Center,
            )
        } else {
            val cta = stringResource(R.string.offline_empty_cta)
            Text(
                text = cta,
                style = AuraType.RowTitle,
                color = AuraPalette.OnAccent,
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .clip(AuraShapes.Pill)
                    .background(AuraPalette.PlayButtonGradient)
                    .auraClickableInternal(onClick = { ActionLog.tap(ActionId.OFFHOME_GO_ONLINE_BANNER); onDisable() }, contentDescription = cta)
                    .padding(horizontal = 22.dp, vertical = 12.dp),
            )
        }
    }
}

// ── Quick tiles ───────────────────────────────────────────────────────────────────────────────────────────────────────

private class OfflineTile(
    val icon: ImageVector,
    val title: String,
    val subtitle: String?,
    val onClick: () -> Unit,
    /** «C · Dial»: it opens another screen (a chevron at its end); the others play here (a white square). */
    val opensScreen: Boolean = false,
)

/** The tiles of Inicio's quick access, for offline: 2 per row (4 once the pane is really wide). */
@Composable
private fun OfflineTiles(tiles: List<OfflineTile>, paneInner: Dp, modifier: Modifier = Modifier) {
    val isTvOrCar = rememberIsTvOrCar()
    val columns = auraQuickAccessColumns(paneInner)
    Column(
        verticalArrangement = Arrangement.spacedBy(AURA_QUICK_TILE_GAP),
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = AuraSpacing.Gutter),
    ) {
        tiles.chunked(columns).forEach { rowTiles ->
            Row(
                horizontalArrangement = Arrangement.spacedBy(AURA_QUICK_TILE_GAP),
                modifier = Modifier.fillMaxWidth(),
            ) {
                rowTiles.forEach { tile ->
                    OfflineTileCard(tile = tile, isTvOrCar = isTvOrCar, modifier = Modifier.weight(1f))
                }
                repeat(columns - rowTiles.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

/** One tile, drawn like the Inicio ones: SurfaceFill plate, hairline, a full-height square with the play button's gradient. */
@Composable
private fun OfflineTileCard(tile: OfflineTile, isTvOrCar: Boolean, modifier: Modifier = Modifier) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
            // Row 877: the Inicio tiles' own height, so with large font the count of downloads is not clipped either.
            .height(auraQuickTileHeight())
            // TV/car: the ring sits ABOVE the clip and the clickable so it draws outside them. No-op on touch.
            .tvFocusable(isTvOrCar, AuraShapes.Card, scaleFocused = 1f)
            .clip(AuraShapes.Card)
            .background(AuraPalette.CardFill)
            .border(1.dp, AuraPalette.SurfaceLine, AuraShapes.Card)
            .auraClickableInternal(onClick = tile.onClick, contentDescription = tile.title),
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .width(AURA_QUICK_TILE_HEIGHT)
                .fillMaxHeight()
                .background(AuraPalette.PlayButtonGradient),
        ) {
            AuraIconGlyph(
                icon = tile.icon,
                contentDescription = null,
                size = 24.dp,
                tint = AuraPalette.OnAccent,
            )
        }
        Column(
            verticalArrangement = Arrangement.Center,
            modifier = Modifier
                .weight(1f)
                .padding(horizontal = 12.dp),
        ) {
            Text(
                text = tile.title,
                style = AuraType.MiniTitle,
                color = AuraPalette.OnGround,
                maxLines = 2,
                overflow = AuraDefaultOverflow,
            )
            if (tile.subtitle != null) {
                Text(
                    text = tile.subtitle,
                    style = AuraType.MiniArtist,
                    color = AuraPalette.OnGroundMuted,
                    maxLines = 1,
                    overflow = AuraDefaultOverflow,
                )
            }
        }
    }
}

// ── Shelves ───────────────────────────────────────────────────────────────────────────────────────────────────────────

/**
 * A shelf of downloaded albums or playlists. A collection that is only partly downloaded says so ("3 de 12"): offline,
 * promising twelve songs when three will play is worse than saying three. The ▶ on the cover plays what plays, without opening it.
 */
@Composable
private fun OfflineCollectionRow(
    title: String,
    collections: List<OfflineCollection>,
    cardWidth: Dp,
    onClick: (OfflineCollection) -> Unit,
    onPlay: (OfflineCollection) -> Unit,
) {
    Column {
        AuraSectionHeader(title = title)
        LazyRow(
            contentPadding = PaddingValues(horizontal = AuraSpacing.Gutter),
            horizontalArrangement = Arrangement.spacedBy(AuraSpacing.ShelfItemGap),
        ) {
            items(collections, key = { it.id }) { collection ->
                AuraCoverCard(
                    title = collection.title,
                    fullTitle = true,
                    subtitle = offlineCollectionSubtitle(collection),
                    thumbnailUrl = collection.thumbnailUrl,
                    seed = collection.id,
                    width = cardWidth,
                    onClick = { onClick(collection) },
                    onPlay = { onPlay(collection) },
                )
            }
        }
    }
}

/** What was played recently AND plays with no network: tap = that list as the queue, from the tapped song. */
@Composable
private fun OfflineRecentRow(
    title: String,
    songs: List<Song>,
    cardWidth: Dp,
    ui: OfflineSearchUi,
    dial: Boolean = false,
) {
    Column {
        if (dial) {
            OfflineDialGroupLabel(text = title, onPlayAll = { ui.playSongs(title, songs, 0, false) })
        } else {
            AuraSectionHeader(title = title, onPlayAll = { ui.playSongs(title, songs, 0, false) })
        }
        LazyRow(
            contentPadding = PaddingValues(horizontal = AuraSpacing.Gutter),
            horizontalArrangement = Arrangement.spacedBy(AuraSpacing.ShelfItemGap),
        ) {
            itemsIndexed(songs, key = { _, song -> song.id }) { index, song ->
                AuraCoverCard(
                    title = song.song.title,
                    subtitle = song.artists.joinToString { it.name }.takeIf { it.isNotBlank() },
                    thumbnailUrl = song.song.thumbnailUrl,
                    seed = song.id,
                    width = cardWidth,
                    isActive = song.id == ui.playingId,
                    isPlaying = ui.isPlaying,
                    onClick = {
                        ActionLog.tap(ActionId.OFFHOME_SHELF_SONG)
                        if (song.id == ui.playingId) ui.togglePlayPause() else ui.playSongs(title, songs, index, false)
                    },
                    onLongClick = { ActionLog.tap(ActionId.OFFHOME_SHELF_SONG_MENU); ui.longPressSongMenu(song) },
                )
            }
        }
    }
}

// ── «C · Dial» (owner 2026-12-12; the new design on a phone) ──────────────────────────────────────────────────────────

/** A group's heading, as Radio's: small capitals in grey, with the group's count and its ▶ at the end when it has them. */
@Composable
private fun OfflineDialGroupLabel(text: String, count: Int? = null, onPlayAll: (() -> Unit)? = null) {
    val style = AuraType.RowSubtitle.copy(fontSize = 13.sp, lineHeight = 16.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.4.sp)
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = AuraSpacing.Gutter + 6.dp, end = AuraSpacing.Gutter, top = 10.dp, bottom = 3.dp)
            .heightIn(min = 40.dp),
    ) {
        Text(
            text = text.uppercase(Locale.ROOT),
            style = style,
            color = AuraPalette.OnGroundMuted,
            maxLines = 1,
            overflow = AuraDefaultOverflow,
            modifier = Modifier.weight(1f),
        )
        if (count != null) {
            Text(text = count.toString(), style = style, color = AuraPalette.OnGroundMuted, maxLines = 1, overflow = AuraDefaultOverflow)
        }
        if (onPlayAll != null) {
            OfflineDialPlayButton(disc = 26.dp, touch = 40.dp, contentDescription = stringResource(R.string.play_all), onClick = onPlayAll)
        }
    }
}

/** The mock's round glass ▶: a [disc] inside a [touch] target. */
@Composable
private fun OfflineDialPlayButton(disc: Dp, touch: Dp, contentDescription: String, onClick: () -> Unit) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(touch)
            .clip(CircleShape)
            .auraClickableInternal(onClick = onClick, contentDescription = contentDescription),
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(disc)
                .clip(CircleShape)
                .background(Color.White.copy(alpha = 0.16f))
                .border(1.dp, Color.White.copy(alpha = 0.2f), CircleShape),
        ) {
            AuraIconGlyph(
                icon = AuraIcons.Play,
                contentDescription = contentDescription,
                size = disc * 0.5f,
                tint = AuraPalette.OnGround,
            )
        }
    }
}

private class OfflineStatusAction(val label: String, val onClick: () -> Unit)

/**
 * «ESTADO»: the status of [OfflineStatusCard] as a glass group — the notice, and under it its one action as a row («Volver online»
 * for the manual switch, «Reintentar en línea» with the automatic mode and a network), in the same cases as the card.
 */
@Composable
private fun OfflineDialStatusGroup(
    automatic: Boolean,
    showDisable: Boolean,
    onDisable: () -> Unit,
) {
    val playbackOffline by iad1tya.echo.music.playback.PlaybackOfflineSession.active.collectAsState()
    val online by iad1tya.echo.music.utils.NetworkState.online.collectAsState()
    val goOnline = stringResource(R.string.offline_disable)
    val retry = stringResource(R.string.offline_retry_online)
    val action = when {
        !automatic && showDisable -> OfflineStatusAction(goOnline) { ActionLog.tap(ActionId.OFFHOME_GO_ONLINE); onDisable() }
        automatic && playbackOffline && online -> OfflineStatusAction(retry) {
            ActionLog.tap(ActionId.OFFHOME_RETRY_ONLINE)
            if (iad1tya.echo.music.utils.NetworkState.retryInternet()) {
                iad1tya.echo.music.playback.PlaybackOfflineSession.requestRetryOnline()
            }
        }
        automatic && online -> OfflineStatusAction(retry) {
            ActionLog.tap(ActionId.OFFHOME_RETRY_ONLINE)
            iad1tya.echo.music.utils.NetworkState.retryInternet()
        }
        else -> null
    }
    Column(Modifier.fillMaxWidth()) {
        OfflineDialGroupLabel(stringResource(R.string.offline_group_status))
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .padding(horizontal = AuraSpacing.Gutter)
                .fillMaxWidth()
                .auraGlassSegment(first = true, last = action == null, dividerInset = OFFLINE_DIAL_ROW_PAD)
                .heightIn(min = AuraGlassRowMinHeight)
                .padding(horizontal = OFFLINE_DIAL_ROW_PAD, vertical = 10.dp),
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(44.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(AuraPalette.PlayButtonGradient),
            ) {
                AuraIconGlyph(icon = AuraIcons.CloudOff, contentDescription = null, size = 22.dp, tint = AuraPalette.OnAccent)
            }
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = stringResource(if (automatic) R.string.offline_auto_title else R.string.offline_mode),
                    style = AuraType.RowTitle,
                    color = AuraPalette.OnGround,
                    maxLines = 1,
                    overflow = AuraDefaultOverflow,
                )
                Text(
                    text = stringResource(if (automatic) R.string.offline_auto_hint else R.string.offline_banner_hint),
                    style = AuraType.RowSubtitle,
                    color = AuraPalette.OnGroundMuted,
                    maxLines = 3,
                    overflow = AuraDefaultOverflow,
                )
            }
        }
        if (action != null) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .padding(horizontal = AuraSpacing.Gutter)
                    .fillMaxWidth()
                    .auraGlassSegment(first = false, last = true)
                    .auraClickableInternal(onClick = action.onClick, contentDescription = action.label)
                    .heightIn(min = AuraGlassRowMinHeight)
                    .padding(start = OFFLINE_DIAL_ROW_PAD, end = 10.dp, top = 7.dp, bottom = 7.dp),
            ) {
                OfflineDialIconSquare(icon = AuraIcons.Cloud, fill = Color.White.copy(alpha = 0.14f), tint = AuraPalette.Teal)
                Spacer(Modifier.width(12.dp))
                Text(
                    text = action.label,
                    style = AuraType.RowTitle.copy(fontWeight = FontWeight.Bold),
                    color = AuraPalette.Teal,
                    maxLines = 1,
                    overflow = AuraDefaultOverflow,
                    modifier = Modifier.weight(1f),
                )
                AuraIconGlyph(icon = AuraIcons.ChevronRight, contentDescription = null, size = 18.dp, tint = AuraPalette.OnGroundMuted)
            }
        }
    }
}

/** A row's 32 dp icon square. */
@Composable
private fun OfflineDialIconSquare(icon: ImageVector, fill: Color, tint: Color) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(32.dp)
            .clip(RoundedCornerShape(9.dp))
            .background(fill),
    ) {
        AuraIconGlyph(icon = icon, contentDescription = null, size = 18.dp, tint = tint)
    }
}

/**
 * «ESCUCHAR»: the four quick tiles as one glass group, each with its figure at the end (Reproducir todo / Aleatorio play here
 * on a white square; Mis descargas / Almacenamiento open their screen, with a chevron). The same tiles, taps and conditions.
 */
@Composable
private fun OfflineDialListenGroup(tiles: List<OfflineTile>) {
    if (tiles.isEmpty()) return
    Column(Modifier.fillMaxWidth()) {
        OfflineDialGroupLabel(stringResource(R.string.offline_group_listen))
        tiles.forEachIndexed { i, tile ->
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .padding(horizontal = AuraSpacing.Gutter)
                    .fillMaxWidth()
                    .auraGlassSegment(first = i == 0, last = i == tiles.lastIndex, dividerInset = OFFLINE_DIAL_ROW_PAD + 44.dp)
                    .auraClickableInternal(onClick = tile.onClick, contentDescription = tile.title)
                    .heightIn(min = AuraGlassRowMinHeight)
                    .padding(start = OFFLINE_DIAL_ROW_PAD, end = 10.dp, top = 7.dp, bottom = 7.dp),
            ) {
                OfflineDialIconSquare(
                    icon = tile.icon,
                    fill = if (tile.opensScreen) Color.White.copy(alpha = 0.14f) else Color.White,
                    tint = if (tile.opensScreen) AuraPalette.OnGround else Color.Black,
                )
                Spacer(Modifier.width(12.dp))
                Text(
                    text = tile.title,
                    style = AuraType.RowTitle,
                    color = AuraPalette.OnGround,
                    maxLines = 2,
                    overflow = AuraDefaultOverflow,
                    modifier = Modifier.weight(1f),
                )
                if (tile.subtitle != null) {
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = tile.subtitle,
                        style = AuraType.RowSubtitle,
                        color = AuraPalette.OnGroundMuted,
                        maxLines = 1,
                        overflow = AuraDefaultOverflow,
                        // Fresh review: the title wins the row — with a large font a 168 dp figure split «Aleatorio» mid-word.
                        modifier = Modifier.widthIn(max = 110.dp),
                    )
                }
                if (tile.opensScreen) {
                    Spacer(Modifier.width(4.dp))
                    AuraIconGlyph(icon = AuraIcons.ChevronRight, contentDescription = null, size = 18.dp, tint = AuraPalette.OnGroundMuted)
                }
            }
        }
    }
}

/**
 * A downloaded album or list as a row of its glass group: cover, the whole name, «N canciones» or «3 de 12 descargadas» with a
 * thin bar of how much is downloaded, and the ▶ that plays what plays without opening it ([OfflineCollectionRow]'s card, as a row).
 */
@Composable
private fun OfflineDialCollectionRow(
    collection: OfflineCollection,
    first: Boolean,
    last: Boolean,
    onClick: () -> Unit,
    onPlay: () -> Unit,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .padding(horizontal = AuraSpacing.Gutter)
            .fillMaxWidth()
            .auraGlassSegment(first = first, last = last, dividerInset = OFFLINE_DIAL_ROW_PAD + 58.dp)
            .auraClickableInternal(onClick = onClick, contentDescription = collection.title)
            .heightIn(min = AuraGlassRowMinHeight)
            .padding(start = OFFLINE_DIAL_ROW_PAD, end = 2.dp, top = 7.dp, bottom = 7.dp),
    ) {
        AuraCover(
            thumbnailUrl = collection.thumbnailUrl,
            size = 46.dp,
            seed = collection.id,
            shape = RoundedCornerShape(7.dp),
        )
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                text = collection.title,
                style = AuraType.RowTitle,
                color = AuraPalette.OnGround,
            )
            Text(
                text = offlineCollectionSubtitle(collection),
                style = AuraType.RowSubtitle,
                color = AuraPalette.OnGroundMuted,
                maxLines = 1,
                overflow = AuraDefaultOverflow,
            )
            if (collection.total > 0 && collection.downloaded < collection.total) {
                Box(
                    modifier = Modifier
                        .padding(top = 5.dp)
                        .fillMaxWidth()
                        .height(3.dp)
                        .clip(RoundedCornerShape(2.dp))
                        .background(Color.White.copy(alpha = 0.16f)),
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(collection.downloaded.toFloat() / collection.total)
                            .fillMaxHeight()
                            .background(AuraPalette.Teal),
                    )
                }
            }
        }
        OfflineDialPlayButton(disc = 32.dp, touch = 44.dp, contentDescription = stringResource(R.string.play), onClick = onPlay)
    }
}
