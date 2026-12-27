/*
 * ArchiveTune (2026)
 * © Chartreux Westia — github.com/koiverse
 * GPL-3.0 License | Contributors: see git history
 * Do not remove or alter this notice. - Per GPL-3.0 Section 4 & Section 5
 */

package iad1tya.echo.music.ui.screens.library

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.DocumentsContract
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.material3.LocalContentColor
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import iad1tya.echo.music.ui.utils.auraTvRing
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularWavyProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LargeTopAppBar
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SearchBar
import androidx.compose.material3.SearchBarDefaults
import androidx.compose.material3.SheetState
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.navigation.NavController
import iad1tya.echo.music.LocalPlayerAwareWindowInsets
import iad1tya.echo.music.ui.component.AuraAlertDialog
import iad1tya.echo.music.ui.newui.AuraDivider
import iad1tya.echo.music.ui.utils.rememberIsTvShell
import iad1tya.echo.music.ui.utils.tvFocusRestorer
import iad1tya.echo.music.LocalPlayerConnection
import iad1tya.echo.music.R
import iad1tya.echo.music.constants.CONTENT_TYPE_HEADER
import iad1tya.echo.music.constants.CONTENT_TYPE_SONG
import iad1tya.echo.music.constants.ListThumbnailSize
import iad1tya.echo.music.constants.LocalSongsIncludedFoldersKey
import iad1tya.echo.music.constants.LocalSongsIncludedTreeUrisKey
import iad1tya.echo.music.constants.LocalSongsMinDurationSecondsKey
import iad1tya.echo.music.constants.LocalArtistNameExceptionsKey
import iad1tya.echo.music.constants.LocalArtistSeparatorsKey
import iad1tya.echo.music.localmedia.LocalArtistSplitRules
import iad1tya.echo.music.constants.LocalSongsSortDescendingKey
import iad1tya.echo.music.constants.LocalSongsSortTypeKey
import iad1tya.echo.music.constants.ShowDownloadedPlaylistKey
import iad1tya.echo.music.constants.ThumbnailCornerRadius
import iad1tya.echo.music.db.entities.Song
import iad1tya.echo.music.extensions.toMediaItem
import iad1tya.echo.music.extensions.togglePlayPause
import iad1tya.echo.music.localmedia.LocalSongScanConfig
import iad1tya.echo.music.localmedia.SupportedLocalAudio
import iad1tya.echo.music.playback.queues.ListQueue
import iad1tya.echo.music.ui.component.ItemThumbnail
import iad1tya.echo.music.ui.component.ListItem
import iad1tya.echo.music.ui.component.LocalMenuState
import iad1tya.echo.music.ui.component.SongListItem
import iad1tya.echo.music.ui.component.SortHeader
import iad1tya.echo.music.ui.menu.SongMenu
import iad1tya.echo.music.ui.newui.AuraAppleCoverDividerInset
import iad1tya.echo.music.ui.newui.AuraAppleListRowFrame
import iad1tya.echo.music.ui.newui.AuraCover
import iad1tya.echo.music.ui.newui.AuraIconButton
import iad1tya.echo.music.ui.newui.AuraIcons
import iad1tya.echo.music.ui.newui.AuraPalette
import iad1tya.echo.music.ui.newui.AuraRow
import iad1tya.echo.music.ui.newui.AuraSectionLabel
import iad1tya.echo.music.ui.newui.AuraShapes
import iad1tya.echo.music.ui.newui.AuraSongRow
import iad1tya.echo.music.ui.newui.AuraSpacing
import iad1tya.echo.music.ui.newui.LocalAuraFloatingChrome
import iad1tya.echo.music.ui.newui.auraAppleDurationLabel
import iad1tya.echo.music.ui.newui.auraFloatingContainerColor
import iad1tya.echo.music.ui.newui.auraFloatingScrimColor
import iad1tya.echo.music.ui.newui.rememberAuraPanelSkin
import iad1tya.echo.music.utils.rememberPreference
import iad1tya.echo.music.viewmodels.LocalSongsScanState
import iad1tya.echo.music.viewmodels.LocalSongsViewModel
import java.text.Collator
import java.time.LocalDateTime
import java.util.Locale
import kotlin.math.roundToInt
import iad1tya.echo.music.utils.ActionId
import iad1tya.echo.music.utils.ActionLog

@OptIn(
    ExperimentalFoundationApi::class,
    ExperimentalMaterial3Api::class,
    ExperimentalMaterial3ExpressiveApi::class,
)
/**
 * @param isEmbedded this screen is drawn INSIDE another screen's body rather than as its own
 *   destination. It only zeroes the window insets it would otherwise consume twice and lets the host
 *   push it below its own header. **Both** library hosts pass `true`, so it must never be used to
 *   change what is drawn.
 * @param hideChrome drop this screen's own chrome — the large app bar, its title, its back arrow and
 *   its opaque container — because the host already draws a header of its own and a second one
 *   underneath it reads as a screen inside a screen. Default `false`, so every existing caller
 *   (`NavigationBuilder.kt:125` as a destination, `LibraryScreen.kt:150` as the classic library's
 *   Local tab) keeps today's chrome exactly as it is. Search and the scan sheet are NOT dropped with
 *   the bar: they are the only way to filter and to rescan the device, so they move to a bare action
 *   row in the same place.
 * @param openScanSheet open with the scan sheet already shown (the scan of the empty TV page, row 958).
 */
@Composable
fun LocalSongScreen(
    navController: NavController,
    onBack: () -> Unit = { navController.navigateUp() },
    isEmbedded: Boolean = false,
    hideChrome: Boolean = false,
    openScanSheet: Boolean = false,
    viewModel: LocalSongsViewModel = hiltViewModel(),
) {
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val menuState = LocalMenuState.current
    val playerConnection = LocalPlayerConnection.current ?: return
    val isPlaying by playerConnection.isPlaying.collectAsState()
    val mediaMetadata by playerConnection.mediaMetadata.collectAsState()
    val songs by viewModel.songs.collectAsState()
    val albumPositions by viewModel.albumPositions.collectAsState()
    val scanState by viewModel.scanState.collectAsState()
    val (showDownloaded) = rememberPreference(ShowDownloadedPlaylistKey, true)
    val listState = rememberLazyListState()
    val scanSheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var showScanSheet by rememberSaveable { mutableStateOf(openScanSheet) }
    var isSearchActive by rememberSaveable { mutableStateOf(false) }
    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
    var query by rememberSaveable { mutableStateOf("") }
    val (sortDescending, onSortDescendingChange) = rememberPreference(LocalSongsSortDescendingKey, true)
    val (sortTypeName, onSortTypeNameChange) = rememberPreference(LocalSongsSortTypeKey, LocalSongSortType.MODIFIED.name)
    val (minimumDurationSeconds, onMinimumDurationSecondsChange) = rememberPreference(
        LocalSongsMinDurationSecondsKey,
        0,
    )
    val (includedFolders, onIncludedFoldersChange) = rememberPreference(
        LocalSongsIncludedFoldersKey,
        emptySet<String>(),
    )
    // Row 881: the picked folders' SAF trees, walked by the scan for the audio MediaStore does not index.
    val (includedTreeUris, onIncludedTreeUrisChange) = rememberPreference(
        LocalSongsIncludedTreeUrisKey,
        emptySet<String>(),
    )
    // Row 880: the artist separators chosen in Ajustes ▸ Contenido ▸ Música local.
    val (artistSeparatorKeys) = rememberPreference(LocalArtistSeparatorsKey, LocalArtistSplitRules.DefaultSeparatorKeys)
    val (artistNameExceptions) = rememberPreference(LocalArtistNameExceptionsKey, emptySet<String>())
    val sortType = remember(sortTypeName) { LocalSongSortType.valueOf(sortTypeName) }
    val scanConfig = remember(minimumDurationSeconds, includedFolders, includedTreeUris, artistSeparatorKeys, artistNameExceptions) {
        LocalSongScanConfig(
            minimumDurationSeconds = minimumDurationSeconds,
            includedFolders = includedFolders,
            includedTreeUris = includedTreeUris,
            artistSplit = LocalArtistSplitRules.fromPreferences(artistSeparatorKeys, artistNameExceptions),
        )
    }

    val storagePermission = remember {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            Manifest.permission.READ_MEDIA_AUDIO
        } else {
            Manifest.permission.READ_EXTERNAL_STORAGE
        }
    }

    var hasStoragePermission by remember(storagePermission) {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, storagePermission) == PackageManager.PERMISSION_GRANTED,
        )
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { granted ->
        hasStoragePermission = granted
        // The user tapped "Escanear", the system asked for the permission and they granted it: the
        // scan they asked for now RUNS instead of waiting for a second tap on the same button.
        // `scanDevice` guards on `isScanning`, so a double fire is a no-op.
        if (granted) viewModel.scanDevice(scanConfig)
    }

    val includedFolderPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree(),
    ) { uri ->
        val normalizedFolder = uri?.toScanFolderEntry() ?: return@rememberLauncherForActivityResult
        // Row 881: keep the right to read the picked folder, so later scans can walk it (also from the automatic scan).
        runCatching {
            // Row 2321: and to write, where the folder's owner gives it, to correct its songs' details.
            runCatching {
                context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
            }.getOrElse { context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION) }
        }.onSuccess { onIncludedTreeUrisChange(includedTreeUris + uri.toString()) }
        onIncludedFoldersChange(
            LocalSongScanConfig.deduplicateFolderEntries(includedFolders + normalizedFolder),
        )
    }

    val collator = remember {
        Collator.getInstance(Locale.getDefault()).apply {
            strength = Collator.PRIMARY
        }
    }
    val bottomContentPadding = LocalPlayerAwareWindowInsets.current.asPaddingValues().calculateBottomPadding() + 20.dp

    val visibleSongs by remember(songs, query, sortType, sortDescending, collator, albumPositions) {
        derivedStateOf { localVisibleSongs(songs, query, sortType, sortDescending, collator, albumPositions) }
    }

    val queueItems = remember(visibleSongs) { visibleSongs.map { it.toMediaItem() } }

    if (showScanSheet) {
        LocalSongScanSheet(
            hasStoragePermission = hasStoragePermission,
            scanState = scanState,
            minimumDurationSeconds = minimumDurationSeconds,
            onMinimumDurationSecondsChange = onMinimumDurationSecondsChange,
            includedFolders = includedFolders,
            onIncludedFoldersChange = { folders ->
                onIncludedFoldersChange(folders)
                // Row 881: a folder taken off the list is not walked any more either.
                val kept = folders.mapTo(HashSet()) { LocalSongScanConfig.normalizeFolderEntry(it).lowercase(Locale.ROOT) }
                onIncludedTreeUrisChange(
                    includedTreeUris.filterTo(HashSet()) { tree -> Uri.parse(tree).toScanFolderEntry()?.lowercase(Locale.ROOT) in kept },
                )
            },
            onAddIncludedFolder = { includedFolderPickerLauncher.launch(null) },
            sheetState = scanSheetState,
            onDismiss = { showScanSheet = false },
            onPrimaryAction = {
                if (hasStoragePermission) {
                    viewModel.scanDevice(scanConfig)
                } else {
                    permissionLauncher.launch(storagePermission)
                }
            },
            onRemoveMissing = { viewModel.scanDevice(scanConfig, removeMissing = true) },
            onFullRescan = { viewModel.scanDevice(scanConfig, fullRescan = true) },
        )
    }

    val topPadding = if (isEmbedded) {
        LocalPlayerAwareWindowInsets.current.asPaddingValues().calculateTopPadding()
    } else {
        0.dp
    }

    Scaffold(
        modifier = Modifier
            .fillMaxSize()
            .padding(top = topPadding)
            // With the chrome hidden there is no collapsing bar for the behaviour to drive, so the
            // connection is not installed at all rather than left listening to scroll it cannot use.
            // `hideChrome == false` reduces this to `.nestedScroll(scrollBehavior.nestedScrollConnection)`.
            .then(
                if (hideChrome) Modifier
                else Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
            ),
        // hideChrome == false reduces this to `MaterialTheme.colorScheme.surface`, i.e. today's value.
        containerColor = if (hideChrome) Color.Transparent else MaterialTheme.colorScheme.surface,
        topBar = {
            AnimatedContent(
                targetState = isSearchActive,
                transitionSpec = {
                    fadeIn(spring(stiffness = Spring.StiffnessMediumLow)) togetherWith
                        fadeOut(spring(stiffness = Spring.StiffnessMediumLow))
                },
                label = "localSongTopBar",
            ) { searching ->
                if (searching) {
                    SearchBar(
                        inputField = {
                            SearchBarDefaults.InputField(
                                query = query,
                                onQueryChange = { query = it },
                                onSearch = { isSearchActive = false },
                                expanded = false,
                                onExpandedChange = {},
                                placeholder = {
                                    Text(text = stringResource(R.string.search_library))
                                },
                                leadingIcon = {
                                    IconButton(
                                        onClick = {
                                            ActionLog.tap(ActionId.LOCAL_SEARCH_BACK)
                                            query = ""
                                            isSearchActive = false
                                        },
                                    ) {
                                        Icon(
                                            painter = painterResource(R.drawable.arrow_back),
                                            contentDescription = stringResource(R.string.back_button_desc),
                                        )
                                    }
                                },
                                trailingIcon = if (query.isNotEmpty()) {
                                    {
                                        IconButton(onClick = { ActionLog.tap(ActionId.LOCAL_SEARCH_CLEAR); query = "" }) {
                                            Icon(
                                                painter = painterResource(R.drawable.close),
                                                contentDescription = stringResource(R.string.close),
                                            )
                                        }
                                    }
                                } else {
                                    null
                                },
                            )
                        },
                        expanded = false,
                        onExpandedChange = {},
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp)
                            .padding(top = 8.dp, bottom = 4.dp),
                        windowInsets = if (isEmbedded) WindowInsets(0.dp) else SearchBarDefaults.windowInsets,
                    ) {}
                } else if (hideChrome) {
                    // The host already draws a title, a back affordance and a background. What it does
                    // NOT have is a way into this screen's two actions, and dropping them with the bar
                    // would make the device scan unreachable — so they stay, as a bare row on no
                    // background. No title, no back arrow, no container: nothing that reads as a second
                    // screen. `scrollBehavior` is deliberately not attached here — there is no
                    // collapsing bar left for it to drive.
                    Row(
                        horizontalArrangement = Arrangement.End,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 4.dp),
                    ) {
                        IconButton(onClick = { ActionLog.tap(ActionId.LOCAL_SEARCH); isSearchActive = true }) {
                            Icon(
                                painter = painterResource(R.drawable.search),
                                contentDescription = stringResource(R.string.search),
                            )
                        }
                        IconButton(onClick = { ActionLog.tap(ActionId.LOCAL_FOLDERS_EMBEDDED); navController.navigate("local_folders") }) {
                            Icon(
                                painter = painterResource(R.drawable.folder),
                                contentDescription = stringResource(R.string.local_folders),
                            )
                        }
                        IconButton(onClick = { ActionLog.tap(ActionId.LOCAL_SCAN_SETTINGS); showScanSheet = true }) {
                            Icon(
                                painter = painterResource(R.drawable.settings),
                                contentDescription = stringResource(R.string.settings),
                            )
                        }
                    }
                } else {
                    LargeTopAppBar(
                        title = {
                            Text(
                                text = stringResource(R.string.local_history),
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        },
                        navigationIcon = {
                            IconButton(onClick = { ActionLog.tap(ActionId.LOCAL_BACK); onBack() }) {
                                Icon(
                                    painter = painterResource(R.drawable.arrow_back),
                                    contentDescription = null,
                                )
                            }
                        },
                        actions = {
                            IconButton(onClick = { ActionLog.tap(ActionId.LOCAL_SEARCH_EMBEDDED); isSearchActive = true }) {
                                Icon(
                                    painter = painterResource(R.drawable.search),
                                    contentDescription = stringResource(R.string.search),
                                )
                            }
                            IconButton(onClick = { ActionLog.tap(ActionId.LOCAL_FOLDERS); navController.navigate("local_folders") }) {
                                Icon(
                                    painter = painterResource(R.drawable.folder),
                                    contentDescription = stringResource(R.string.local_folders),
                                )
                            }
                            IconButton(onClick = { ActionLog.tap(ActionId.LOCAL_SCAN_SETTINGS_EMBEDDED); showScanSheet = true }) {
                                Icon(
                                    painter = painterResource(R.drawable.settings),
                                    contentDescription = stringResource(R.string.settings),
                                )
                            }
                        },
                        // The Aura bar (the ground, then the raised ground once scrolled), as Registros and Acerca de.
                        colors = TopAppBarDefaults.largeTopAppBarColors(
                            containerColor = AuraPalette.Ground.copy(alpha = 0.88f),
                            scrolledContainerColor = AuraPalette.GroundRaised.copy(alpha = 0.96f),
                            titleContentColor = AuraPalette.OnGround,
                            navigationIconContentColor = AuraPalette.OnGround,
                            actionIconContentColor = AuraPalette.OnGroundMuted,
                        ),
                        scrollBehavior = scrollBehavior,
                        windowInsets = if (isEmbedded) WindowInsets(0.dp) else TopAppBarDefaults.windowInsets,
                    )
                }
            }
        },
    ) { paddingValues ->
        LazyColumn(
            state = listState,
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues)
                .tvFocusRestorer(),
            verticalArrangement = Arrangement.spacedBy(14.dp),
            contentPadding = PaddingValues(
                top = 12.dp,
                bottom = bottomContentPadding,
            ),
        ) {
            item(
                key = "controls",
                contentType = CONTENT_TYPE_HEADER,
            ) {
                LocalSongControlsCard(
                    sortType = sortType,
                    sortDescending = sortDescending,
                    visibleSongCount = visibleSongs.size,
                    onSortTypeChange = { onSortTypeNameChange(it.name) },
                    onSortDescendingChange = onSortDescendingChange,
                )
            }

            if (showDownloaded || songs.isNotEmpty()) {
                item(
                    key = "local_library_tiles",
                    contentType = CONTENT_TYPE_HEADER,
                ) {
                    FlowRow(
                        maxItemsInEachRow = 2,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp),
                    ) {
                        if (showDownloaded) {
                            LocalLibraryShortcutTile(
                                title = stringResource(R.string.offline),
                                iconRes = R.drawable.offline,
                                auraStyle = hideChrome,
                                onClick = { ActionLog.tap(ActionId.LOCAL_DOWNLOADED); navController.navigate("auto_playlist/downloaded") },
                                modifier = Modifier.weight(1f),
                            )
                        }
                        // Rows 2323 and 2324: nothing to look for or to fill a list with until there are songs.
                        if (songs.isNotEmpty()) {
                            LocalLibraryShortcutTile(
                                title = stringResource(R.string.own_auto_title),
                                iconRes = R.drawable.auto_awesome,
                                auraStyle = hideChrome,
                                onClick = { ActionLog.tap(ActionId.OWN_AUTO_PAGE); navController.navigate(autoListsRoute("local")) },
                                modifier = Modifier.weight(1f),
                            )
                            if (!rememberIsTvShell()) {
                                LocalLibraryShortcutTile(
                                    title = stringResource(R.string.own_twice_button),
                                    iconRes = R.drawable.content_copy,
                                    auraStyle = hideChrome,
                                    onClick = { ActionLog.tap(ActionId.OWN_TWICE_OPEN); navController.navigate("songs_twice") },
                                    modifier = Modifier.weight(1f),
                                )
                            }
                        }
                    }
                }
            }

            if (visibleSongs.isEmpty()) {
                item(
                    key = "empty",
                    contentType = CONTENT_TYPE_HEADER,
                ) {
                    LocalSongEmptyState(
                        query = query,
                        onScanClick = { showScanSheet = true },
                    )
                }
            } else {
                item(
                    key = "divider",
                    contentType = CONTENT_TYPE_HEADER,
                ) {
                    AuraDivider(modifier = Modifier.padding(horizontal = 16.dp))
                }

                itemsIndexed(
                    items = visibleSongs,
                    key = { _, item -> item.id },
                    contentType = { _, _ -> CONTENT_TYPE_SONG },
                ) { index, song ->
                    AuraAppleListRowFrame(
                        showDivider = index < visibleSongs.lastIndex,
                        dividerInset = AuraAppleCoverDividerInset,
                        modifier = Modifier.animateItem(),
                    ) {
                        AuraSongRow(
                            title = song.song.title,
                            subtitle = song.artists.joinToString { it.name },
                            thumbnailUrl = song.song.thumbnailUrl,
                            seed = song.id,
                            isActive = song.id == mediaMetadata?.id,
                            isPlaying = isPlaying,
                            liked = song.song.liked,
                            explicit = song.song.explicit,
                            inLibrary = song.song.inLibrary != null,
                            durationLabel = auraAppleDurationLabel(song.song.duration.takeIf { it > 0 }),
                            swipeMediaItem = song.toMediaItem(),
                            onClick = {
                                ActionLog.tap(ActionId.LOCAL_SONG)
                                if (song.id == mediaMetadata?.id) {
                                    playerConnection.player.togglePlayPause()
                                } else {
                                    playerConnection.playQueue(
                                        ListQueue(
                                            title = if (query.isBlank()) {
                                                context.getString(R.string.local_history)
                                            } else {
                                                context.getString(R.string.queue_searched_songs)
                                            },
                                            items = queueItems,
                                            startIndex = index,
                                            contextId = "local:music",
                                        ),
                                    )
                                }
                            },
                            onLongClick = {
                                ActionLog.tap(ActionId.LOCAL_SONG_MENU)
                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                menuState.show {
                                    SongMenu(
                                        originalSong = song,
                                        navController = navController,
                                        onDismiss = menuState::dismiss,
                                    )
                                }
                            },
                            onMenuClick = {
                                menuState.show {
                                    SongMenu(
                                        originalSong = song,
                                        navController = navController,
                                        onDismiss = menuState::dismiss,
                                    )
                                }
                            },
                        )
                    }
                }
            }
        }
    }
}

/** The songs «Local» lists, in its order: the playable formats, the search, then the chosen sort (row 879). The TV page reads the same. */
internal fun localVisibleSongs(
    songs: List<Song>,
    query: String,
    sortType: LocalSongSortType,
    sortDescending: Boolean,
    collator: Collator,
    albumPositions: Map<String, Int>,
): List<Song> {
    val normalizedQuery = query.trim()
    val supportedSongs = songs.filter { song ->
        SupportedLocalAudio.isSupportedMimeType(song.format?.mimeType)
    }
    val filteredSongs = if (normalizedQuery.isBlank()) {
        supportedSongs
    } else {
        supportedSongs.filter { song ->
            song.song.title.contains(normalizedQuery, ignoreCase = true) ||
                song.song.albumName.orEmpty().contains(normalizedQuery, ignoreCase = true) ||
                song.artists.any { artist -> artist.name.contains(normalizedQuery, ignoreCase = true) }
        }
    }

    val sortedSongs = when (sortType) {
        LocalSongSortType.MODIFIED -> filteredSongs.sortedBy { song ->
            song.song.dateModified ?: LocalDateTime.MIN
        }

        LocalSongSortType.NAME -> filteredSongs.sortedWith(compareBy(collator) { song -> song.song.title })
        LocalSongSortType.ARTIST -> filteredSongs.sortedWith(
            compareBy(collator) { song ->
                song.artists.joinToString(separator = "") { artist -> artist.name }
            },
        )

        // Row 879: albums by name (descending flips the albums only), and inside each album its own
        // order — disc, then track — written by the scan; title only for songs the scan did not place.
        LocalSongSortType.ALBUM -> {
            val byAlbum = compareBy<Song, String>(collator) { song -> song.song.albumName.orEmpty() }
                .thenBy { song -> song.song.albumId.orEmpty() }
            filteredSongs.sortedWith(
                (if (sortDescending) byAlbum.reversed() else byAlbum)
                    .thenBy { song -> albumPositions[song.song.id] ?: Int.MAX_VALUE }
                    .thenBy(collator) { song -> song.song.title },
            )
        }

        LocalSongSortType.DURATION -> filteredSongs.sortedBy { song -> song.song.duration }

        LocalSongSortType.PLAY_TIME -> filteredSongs.sortedBy { song -> song.song.totalPlayTime }
    }

    return if (sortDescending && sortType != LocalSongSortType.ALBUM) sortedSongs.asReversed() else sortedSongs
}

@Composable
private fun LocalLibraryShortcutTile(
    title: String,
    iconRes: Int,
    auraStyle: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val container = if (auraStyle) {
        AuraPalette.SurfaceFill
    } else {
        MaterialTheme.colorScheme.surfaceContainerHighest
    }
    val content = if (auraStyle) AuraPalette.OnGround else MaterialTheme.colorScheme.onSurface
    Surface(
        onClick = onClick,
        shape = if (auraStyle) AuraShapes.Card else RoundedCornerShape(12.dp),
        color = container,
        modifier = modifier.heightIn(min = 52.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
        ) {
            Icon(
                painter = painterResource(iconRes),
                contentDescription = null,
                tint = content,
                modifier = Modifier.size(20.dp),
            )
            Text(
                text = title,
                style = MaterialTheme.typography.labelLarge,
                color = content,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun LocalSongControlsCard(
    sortType: LocalSongSortType,
    sortDescending: Boolean,
    visibleSongCount: Int,
    onSortTypeChange: (LocalSongSortType) -> Unit,
    onSortDescendingChange: (Boolean) -> Unit,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 28.dp, vertical = 8.dp),
    ) {
        SortHeader(
            sortType = sortType,
            sortDescending = sortDescending,
            onSortTypeChange = onSortTypeChange,
            onSortDescendingChange = onSortDescendingChange,
            sortTypeText = { selectedSort ->
                when (selectedSort) {
                    LocalSongSortType.MODIFIED -> R.string.sort_by_last_updated
                    LocalSongSortType.NAME -> R.string.sort_by_name
                    LocalSongSortType.ARTIST -> R.string.sort_by_artist
                    LocalSongSortType.ALBUM -> R.string.sort_by_album
                    LocalSongSortType.DURATION -> R.string.sort_by_length
                    LocalSongSortType.PLAY_TIME -> R.string.sort_by_play_time
                }
            },
        )

        Spacer(modifier = Modifier.weight(1f))

        Text(
            text = pluralStringResource(R.plurals.n_song, visibleSongCount, visibleSongCount),
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.secondary,
        )
    }
}

@Composable
private fun LocalSongEmptyState(
    query: String,
    onScanClick: (() -> Unit)? = null,
) {
    // The Aura card (AuraPanel's fill and hairline), not Material's surface container.
    Surface(
        shape = AuraShapes.Card,
        color = AuraPalette.SurfaceFill,
        border = BorderStroke(1.dp, AuraPalette.SurfaceLine),
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp),
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.padding(horizontal = 20.dp, vertical = 24.dp),
        ) {
            Icon(
                painter = painterResource(if (query.isBlank()) R.drawable.music_note else R.drawable.search),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(28.dp),
            )
            Text(
                text = if (query.isBlank()) {
                    stringResource(R.string.local_songs_empty_title)
                } else {
                    stringResource(R.string.local_songs_no_matches_title)
                },
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
            )
            Text(
                text = if (query.isBlank()) {
                    stringResource(R.string.local_songs_empty_desc)
                } else {
                    stringResource(R.string.local_songs_no_matches_desc)
                },
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (query.isBlank() && onScanClick != null) {
                Button(onClick = onScanClick) {
                    Text(stringResource(R.string.local_songs_empty_scan_action))
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class, ExperimentalLayoutApi::class)
@Composable
private fun LocalSongScanSheet(
    hasStoragePermission: Boolean,
    scanState: LocalSongsScanState,
    minimumDurationSeconds: Int,
    onMinimumDurationSecondsChange: (Int) -> Unit,
    includedFolders: Set<String>,
    onIncludedFoldersChange: (Set<String>) -> Unit,
    onAddIncludedFolder: () -> Unit,
    sheetState: SheetState,
    onDismiss: () -> Unit,
    onPrimaryAction: () -> Unit,
    onRemoveMissing: () -> Unit,
    onFullRescan: () -> Unit,
) {
    val lastSummary = scanState.lastSummary
    val hasError = scanState.errorMessage != null
    val hasSummary = lastSummary != null
    val sanitizedIncludedFolders = remember(includedFolders) {
        LocalSongScanConfig.deduplicateFolderEntries(includedFolders)
            .toList()
            .sortedWith(String.CASE_INSENSITIVE_ORDER)
    }
    val durationLabel = if (minimumDurationSeconds <= 0) {
        stringResource(R.string.dark_theme_off)
    } else {
        pluralStringResource(R.plurals.seconds, minimumDurationSeconds, minimumDurationSeconds)
    }

    val heroIcon = when {
        scanState.isScanning -> R.drawable.sync
        hasError -> R.drawable.error
        !hasStoragePermission -> R.drawable.security
        hasSummary -> R.drawable.done
        else -> R.drawable.library_music
    }

    val skin = rememberAuraPanelSkin()
    val premium = skin.darkGround

    // Owner 2026-12-02 («Escaneo de música local»): the status colours are Aura's on the Aura sheet — teal, violet (the
    // tertiary of the trio) and the status red, each in the NowPlaying tag recipe; Material's containers on a light sheet.
    val heroTint = when {
        premium && hasError -> AuraPalette.StatusRed
        premium && !scanState.isScanning && !hasStoragePermission -> AuraPalette.Violet
        premium -> AuraPalette.Teal
        hasError -> MaterialTheme.colorScheme.error
        scanState.isScanning -> MaterialTheme.colorScheme.primary
        !hasStoragePermission -> MaterialTheme.colorScheme.tertiary
        else -> MaterialTheme.colorScheme.primary
    }

    val heroContainerColor = when {
        premium -> heroTint.copy(alpha = 0.10f)
        hasError -> MaterialTheme.colorScheme.errorContainer
        scanState.isScanning -> MaterialTheme.colorScheme.primaryContainer
        !hasStoragePermission -> MaterialTheme.colorScheme.tertiaryContainer
        else -> MaterialTheme.colorScheme.primaryContainer
    }

    val statusText = when {
        scanState.isScanning -> stringResource(R.string.scanning_device)
        hasError -> stringResource(R.string.local_songs_scan_failed)
        !hasStoragePermission -> stringResource(R.string.local_songs_permission_body)
        // Row 855: the found count is the audio Local lists; videos and the files left out are said apart.
        hasSummary -> listOfNotNull(
            stringResource(
                R.string.local_songs_scan_summary,
                lastSummary!!.scannedSongs,
                lastSummary.removedSongs,
            ),
            lastSummary.scannedVideos.takeIf { it > 0 }
                ?.let { pluralStringResource(R.plurals.local_songs_scan_videos, it, it) },
            lastSummary.skippedUnsupported.takeIf { it > 0 }
                ?.let { pluralStringResource(R.plurals.local_songs_scan_skipped_unsupported, it, it) },
            lastSummary.skippedShort.takeIf { it > 0 }
                ?.let { pluralStringResource(R.plurals.local_songs_scan_skipped_short, it, it) },
        ).joinToString(" · ")
        else -> stringResource(R.string.local_songs_ready_desc)
    }

    val primaryButtonText = if (hasStoragePermission) {
        stringResource(R.string.scan_device)
    } else {
        stringResource(R.string.allow)
    }

    val contentAlpha by animateFloatAsState(
        targetValue = if (scanState.isScanning) 0.6f else 1f,
        animationSpec = spring(stiffness = Spring.StiffnessLow),
        label = "contentAlpha",
    )

    iad1tya.echo.music.ui.component.AuraModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = if (premium) auraFloatingContainerColor()
        else MaterialTheme.colorScheme.surfaceContainerLow,
        shape = if (premium) AuraShapes.Sheet else RoundedCornerShape(topStart = 36.dp, topEnd = 36.dp),
        scrimColor = if (premium) auraFloatingScrimColor() else Color.Black.copy(alpha = 0.32f),
        tonalElevation = 0.dp,
    ) {
        CompositionLocalProvider(LocalAuraFloatingChrome provides premium) {
        iad1tya.echo.music.ui.newui.AuraFrostWindowIfPremium()
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp)
                .padding(bottom = 28.dp),
        ) {
            Surface(
                shape = RoundedCornerShape(32.dp),
                color = heroContainerColor,
                border = if (premium) BorderStroke(1.dp, heroTint.copy(alpha = 0.25f)) else null,
                modifier = Modifier.size(80.dp),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    AnimatedContent(
                        targetState = heroIcon,
                        transitionSpec = {
                            (fadeIn(spring(stiffness = Spring.StiffnessLow)) togetherWith
                                fadeOut(spring(stiffness = Spring.StiffnessMedium)))
                        },
                        label = "heroIcon",
                    ) { icon ->
                        Icon(
                            painter = painterResource(icon),
                            contentDescription = null,
                            tint = heroTint,
                            modifier = Modifier.size(36.dp),
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(20.dp))

            Text(
                text = stringResource(R.string.local_songs_scan_title),
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center,
            )

            Spacer(modifier = Modifier.height(6.dp))

            Text(
                text = stringResource(R.string.local_songs_scan_subtitle),
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )

            Spacer(modifier = Modifier.height(24.dp))

            AnimatedVisibility(
                visible = scanState.isScanning,
                enter = expandVertically(spring(stiffness = Spring.StiffnessLow)) + fadeIn(),
                exit = shrinkVertically(spring(stiffness = Spring.StiffnessLow)) + fadeOut(),
            ) {
                Surface(
                    shape = if (premium) AuraShapes.Card else RoundedCornerShape(24.dp),
                    color = if (premium) AuraPalette.NowPlayingFill else MaterialTheme.colorScheme.primaryContainer,
                    border = if (premium) BorderStroke(1.dp, AuraPalette.NowPlayingLine) else null,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 16.dp),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center,
                        modifier = Modifier.padding(horizontal = 20.dp, vertical = 16.dp),
                    ) {
                        CircularWavyProgressIndicator(
                            modifier = Modifier.size(24.dp),
                            color = if (premium) AuraPalette.Teal else MaterialTheme.colorScheme.primary,
                        )
                        Spacer(modifier = Modifier.width(14.dp))
                        Text(
                            text = stringResource(R.string.scanning_device),
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = if (premium) AuraPalette.Teal else MaterialTheme.colorScheme.onPrimaryContainer,
                        )
                    }
                }
            }

            Surface(
                shape = AuraShapes.Card,
                color = AuraPalette.SurfaceFill,
                border = BorderStroke(1.dp, AuraPalette.SurfaceLine),
                modifier = Modifier
                    .fillMaxWidth()
                    .alpha(contentAlpha),
            ) {
                Column(modifier = Modifier.padding(vertical = 6.dp)) {
                    ScanSheetInfoRow(
                        iconRes = R.drawable.storage,
                        title = stringResource(R.string.permission_storage_title),
                        description = stringResource(R.string.permission_storage_desc),
                        trailing = {
                            val permissionInk = when {
                                !premium && hasStoragePermission -> MaterialTheme.colorScheme.onPrimaryContainer
                                !premium -> MaterialTheme.colorScheme.onErrorContainer
                                hasStoragePermission -> AuraPalette.Teal
                                else -> AuraPalette.StatusRed
                            }
                            Surface(
                                shape = if (premium) AuraShapes.Pill else RoundedCornerShape(16.dp),
                                color = when {
                                    !premium && hasStoragePermission -> MaterialTheme.colorScheme.primaryContainer
                                    !premium -> MaterialTheme.colorScheme.errorContainer
                                    hasStoragePermission -> AuraPalette.NowPlayingFill
                                    else -> AuraPalette.StatusRedFill
                                },
                                border = when {
                                    !premium -> null
                                    hasStoragePermission -> BorderStroke(1.dp, AuraPalette.NowPlayingLine)
                                    else -> BorderStroke(1.dp, AuraPalette.StatusRedLine)
                                },
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                                ) {
                                    Icon(
                                        painter = painterResource(
                                            if (hasStoragePermission) R.drawable.done else R.drawable.close,
                                        ),
                                        contentDescription = null,
                                        tint = permissionInk,
                                        modifier = Modifier.size(14.dp),
                                    )
                                    Text(
                                        text = if (hasStoragePermission) {
                                            stringResource(R.string.permission_status_allowed)
                                        } else {
                                            stringResource(R.string.not_allowed)
                                        },
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.SemiBold,
                                        color = permissionInk,
                                    )
                                }
                            }
                        },
                    )

                    AuraDivider(modifier = Modifier.padding(horizontal = 20.dp))

                    ScanSheetInfoRow(
                        iconRes = R.drawable.info,
                        title = stringResource(R.string.local_songs_latest_scan),
                        description = statusText,
                        trailing = null,
                    )
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            Surface(
                shape = AuraShapes.Card,
                color = AuraPalette.SurfaceFill,
                border = BorderStroke(1.dp, AuraPalette.SurfaceLine),
                modifier = Modifier
                    .fillMaxWidth()
                    .alpha(contentAlpha),
            ) {
                Column(
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 20.dp),
                ) {
                    Text(
                        text = stringResource(R.string.local_songs_scan_filters_title),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        text = stringResource(R.string.local_songs_scan_filters_note),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )

                    LocalSongScanSettingCard(
                        iconRes = R.drawable.timer,
                        title = stringResource(R.string.local_songs_scan_duration_title),
                        description = stringResource(R.string.local_songs_scan_duration_desc),
                    ) {
                        Text(
                            text = durationLabel,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.secondary,
                        )
                        Slider(
                            value = minimumDurationSeconds.toFloat(),
                            onValueChange = { onMinimumDurationSecondsChange(it.roundToInt()) },
                            valueRange = 0f..180f,
                            steps = 11,
                            enabled = !scanState.isScanning,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }

                    LocalSongScanSettingCard(
                        iconRes = R.drawable.snippet_folder,
                        title = stringResource(R.string.local_songs_scan_folders_title),
                        description = stringResource(R.string.local_songs_scan_folders_desc),
                        actionLabel = stringResource(R.string.local_songs_scan_folders_add),
                        onActionClick = {
                            if (!scanState.isScanning) {
                                onAddIncludedFolder()
                            }
                        },
                    ) {
                        if (sanitizedIncludedFolders.isEmpty()) {
                            Text(
                                text = stringResource(R.string.local_songs_scan_folders_empty),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        } else {
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                sanitizedIncludedFolders.forEach { folderPath ->
                                    LocalSongFolderChip(
                                        folderPath = folderPath,
                                        enabled = !scanState.isScanning,
                                        onRemove = {
                                            onIncludedFoldersChange(
                                                includedFolders.filterNot {
                                                    LocalSongScanConfig.normalizeFolderEntry(it)
                                                        .equals(folderPath, ignoreCase = true)
                                                }.toSet(),
                                            )
                                        },
                                    )
                                }
                            }
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(20.dp))

            // Owner 2026-12-02 («Escaneo de música local»): on the Aura sheet the primary action is the Aura accent pill (the
            // play gradient, dark ink — AuraHeaderButton's recipe), the plate while it scans. Same tap, log, enabled state and
            // content; the light sheet keeps Material's button.
            val primaryButtonContent: @Composable () -> Unit = {
                AnimatedContent(
                    targetState = scanState.isScanning,
                    transitionSpec = {
                        (fadeIn(spring(stiffness = Spring.StiffnessLow)) togetherWith
                            fadeOut(spring(stiffness = Spring.StiffnessMedium)))
                    },
                    label = "buttonContent",
                ) { isScanning ->
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        if (isScanning) {
                            CircularWavyProgressIndicator(
                                modifier = Modifier.size(20.dp),
                                color = if (premium) AuraPalette.OnGroundDisabled else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f),
                            )
                        } else {
                            Icon(
                                painter = painterResource(
                                    if (hasStoragePermission) R.drawable.sync else R.drawable.security,
                                ),
                                contentDescription = null,
                                modifier = Modifier.size(20.dp),
                            )
                        }
                        Spacer(modifier = Modifier.width(12.dp))
                        Text(
                            text = if (isScanning) {
                                stringResource(R.string.scanning_device)
                            } else {
                                primaryButtonText
                            },
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                }
            }
            if (premium) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .fillMaxWidth()
                        .auraTvRing(AuraShapes.Pill)
                        .clip(AuraShapes.Pill)
                        .then(
                            if (scanState.isScanning) {
                                Modifier
                                    .background(AuraPalette.SurfaceFill)
                                    .border(1.dp, AuraPalette.SurfaceLine, AuraShapes.Pill)
                            } else {
                                Modifier.background(AuraPalette.PlayButtonGradient)
                            },
                        )
                        .clickable(
                            enabled = !scanState.isScanning,
                            role = Role.Button,
                            onClick = { ActionLog.tap(ActionId.LOCAL_SCAN); onPrimaryAction() },
                        )
                        .padding(horizontal = 24.dp, vertical = 16.dp),
                ) {
                    CompositionLocalProvider(
                        LocalContentColor provides if (scanState.isScanning) AuraPalette.OnGroundDisabled else AuraPalette.OnAccent,
                    ) {
                        primaryButtonContent()
                    }
                }
            } else {
                Button(
                    onClick = { ActionLog.tap(ActionId.LOCAL_SCAN); onPrimaryAction() },
                    enabled = !scanState.isScanning,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (hasStoragePermission) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.tertiary
                        },
                        contentColor = if (hasStoragePermission) {
                            MaterialTheme.colorScheme.onPrimary
                        } else {
                            MaterialTheme.colorScheme.onTertiary
                        },
                        disabledContainerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                        disabledContentColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f),
                    ),
                    shape = RoundedCornerShape(28.dp),
                    contentPadding = PaddingValues(horizontal = 24.dp, vertical = 16.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    primaryButtonContent()
                }
            }

            // Row 881: the scan above reopens only the files that changed; this one reads every file again.
            if (hasStoragePermission) {
                TextButton(
                    onClick = { ActionLog.tap(ActionId.LOCAL_SCAN_FULL); onFullRescan() },
                    enabled = !scanState.isScanning,
                    modifier = Modifier.padding(top = 4.dp),
                ) {
                    Text(text = stringResource(R.string.local_songs_full_rescan), textAlign = TextAlign.Center)
                }
                Text(
                    text = stringResource(R.string.local_songs_full_rescan_desc),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )
            }

            AnimatedVisibility(
                visible = hasError,
                enter = expandVertically(spring(stiffness = Spring.StiffnessLow)) + fadeIn(),
                exit = shrinkVertically(spring(stiffness = Spring.StiffnessLow)) + fadeOut(),
            ) {
                Surface(
                    shape = if (premium) AuraShapes.Card else RoundedCornerShape(20.dp),
                    color = if (premium) AuraPalette.StatusRedFill else MaterialTheme.colorScheme.errorContainer,
                    border = if (premium) BorderStroke(1.dp, AuraPalette.StatusRedLine) else null,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 12.dp),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        modifier = Modifier.padding(horizontal = 18.dp, vertical = 14.dp),
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.error),
                            contentDescription = null,
                            tint = if (premium) AuraPalette.StatusRed else MaterialTheme.colorScheme.onErrorContainer,
                            modifier = Modifier.size(20.dp),
                        )
                        Text(
                            text = scanState.errorMessage.orEmpty(),
                            style = MaterialTheme.typography.bodyMedium,
                            color = if (premium) AuraPalette.StatusRed else MaterialTheme.colorScheme.onErrorContainer,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }

            // Row 694: songs the scan no longer sees are kept unless the user says otherwise, here, explicitly.
            var confirmRemoveMissing by remember { mutableStateOf(false) }
            if (scanState.missingSongs > 0 && !scanState.isScanning) {
                if (!hasError) {
                    Text(
                        text = stringResource(R.string.local_songs_missing_kept, scanState.missingSongs),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.padding(top = 12.dp),
                    )
                }
                TextButton(
                    onClick = { ActionLog.tap(ActionId.LOCAL_REMOVE_MISSING); confirmRemoveMissing = true },
                    modifier = Modifier.padding(top = 4.dp),
                ) {
                    Text(
                        text = stringResource(R.string.local_songs_remove_missing_action),
                        textAlign = TextAlign.Center,
                    )
                }
            }
            if (confirmRemoveMissing) {
                AuraAlertDialog(
                    onDismissRequest = { confirmRemoveMissing = false },
                    text = { Text(stringResource(R.string.local_songs_remove_missing_confirm, scanState.missingSongs)) },
                    confirmButton = {
                        TextButton(
                            onClick = {
                                ActionLog.tap(ActionId.LOCAL_REMOVE_MISSING_CONFIRM)
                                confirmRemoveMissing = false
                                onRemoveMissing()
                            },
                        ) {
                            Text(stringResource(R.string.local_songs_remove_missing_confirm_button))
                        }
                    },
                    dismissButton = {
                        TextButton(onClick = { ActionLog.tap(ActionId.LOCAL_REMOVE_MISSING_CANCEL); confirmRemoveMissing = false }) {
                            Text(stringResource(R.string.cancel))
                        }
                    },
                )
            }
        }
        }
    }
}

@Composable
private fun LocalSongScanSettingCard(
    iconRes: Int,
    title: String,
    description: String,
    actionLabel: String? = null,
    onActionClick: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    Surface(
        shape = AuraShapes.Card,
        color = AuraPalette.SurfaceFill,
        border = BorderStroke(1.dp, AuraPalette.SurfaceLine),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(14.dp),
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 16.dp),
        ) {
            Row(
                verticalAlignment = Alignment.Top,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Surface(
                    shape = AuraShapes.Highlight,
                    color = AuraPalette.SurfaceFill,
                    modifier = Modifier.size(44.dp),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            painter = painterResource(iconRes),
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(22.dp),
                        )
                    }
                }

                Column(
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                    modifier = Modifier.weight(1f),
                ) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        text = description,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )

                    if (actionLabel != null && onActionClick != null) {
                        Surface(
                            shape = RoundedCornerShape(18.dp),
                            color = MaterialTheme.colorScheme.secondaryContainer,
                            modifier = Modifier.padding(top = 8.dp),
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .padding(horizontal = 12.dp, vertical = 8.dp)
                                    .combinedClickable(onClick = onActionClick),
                            ) {
                                Icon(
                                    painter = painterResource(R.drawable.add),
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSecondaryContainer,
                                    modifier = Modifier.size(16.dp),
                                )
                                Text(
                                    text = actionLabel,
                                    style = MaterialTheme.typography.labelLarge,
                                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                                )
                            }
                        }
                    }
                }
            }

            content()
        }
    }
}

@Composable
private fun LocalSongFolderChip(
    folderPath: String,
    enabled: Boolean,
    onRemove: () -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.65f),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.padding(start = 12.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
        ) {
            Icon(
                painter = painterResource(R.drawable.snippet_folder),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSecondaryContainer,
                modifier = Modifier.size(16.dp),
            )
            Text(
                text = folderPath,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSecondaryContainer,
            )
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.surface.copy(alpha = 0.55f),
                modifier = Modifier.alpha(if (enabled) 1f else 0.5f),
            ) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(24.dp)
                        .combinedClickable(enabled = enabled, onClick = { ActionLog.tap(ActionId.LOCAL_FOLDER_REMOVE); onRemove() }),
                ) {
                    Icon(
                        painter = painterResource(R.drawable.close),
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSecondaryContainer,
                        modifier = Modifier.size(14.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun ScanSheetInfoRow(
    iconRes: Int,
    title: String,
    description: String,
    trailing: (@Composable () -> Unit)?,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 16.dp),
    ) {
        Surface(
            shape = AuraShapes.Highlight,
            color = AuraPalette.SurfaceFill,
            modifier = Modifier.size(44.dp),
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    painter = painterResource(iconRes),
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(22.dp),
                )
            }
        }
        Column(
            verticalArrangement = Arrangement.spacedBy(2.dp),
            modifier = Modifier.weight(1f),
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
            )
            Text(
                text = description,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (trailing != null) {
            trailing()
        }
    }
}

private fun Uri.toScanFolderEntry(): String? {
    if (!DocumentsContract.isTreeUri(this)) return null
    val treeDocumentId = runCatching { DocumentsContract.getTreeDocumentId(this) }
        .getOrNull()
        .orEmpty()
    val relativeFolder = treeDocumentId.substringAfter(':', missingDelimiterValue = treeDocumentId)
    return LocalSongScanConfig.normalizeFolderEntry(relativeFolder).takeIf(String::isNotEmpty)
}

internal enum class LocalSongSortType {
    MODIFIED,
    NAME,
    ARTIST,
    ALBUM,
    DURATION,
    // No stored play-COUNT field exists on SongEntity (only totalPlayTime, cumulative ms listened) —
    // a real "times played" counter would need a new DB column/migration. This ranks by listened
    // time as the closest available proxy, same field iad1tya.echo.music.constants.SongSortType.PLAY_TIME
    // already uses for every other library list in the app.
    PLAY_TIME,
}
