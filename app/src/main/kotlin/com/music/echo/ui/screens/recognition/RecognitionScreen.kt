

package iad1tya.echo.music.ui.screens.recognition

import iad1tya.echo.music.utils.searchRouteArg
import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.widget.Toast
import androidx.annotation.DrawableRes
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.BorderStroke
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.navigation.NavController
import coil3.compose.AsyncImage
import com.music.innertube.YouTube
import com.music.innertube.models.Artist
import com.music.innertube.models.SongItem
import com.music.innertube.models.WatchEndpoint
import com.music.innertube.models.YTItem
import iad1tya.echo.music.LocalDatabase
import iad1tya.echo.music.LocalPlayerConnection
import iad1tya.echo.music.LocalSyncUtils
import iad1tya.echo.music.R
import iad1tya.echo.music.models.resolveAlbumForSong
import iad1tya.echo.music.models.toMediaMetadata
import iad1tya.echo.music.recognition.RecognitionResolveLadder
import iad1tya.echo.music.recognition.RecognitionResolveSlot
import iad1tya.echo.music.recognition.RecognitionSongMatcher
import iad1tya.echo.music.ui.component.IconButton
import iad1tya.echo.music.ui.component.ListDialog
import iad1tya.echo.music.ui.newui.AuraPalette
import iad1tya.echo.music.ui.newui.AuraPanelSkin
import iad1tya.echo.music.ui.newui.AuraShapes
import iad1tya.echo.music.ui.newui.AuraType
import iad1tya.echo.music.ui.newui.rememberAuraPanelSkin
import iad1tya.echo.music.ui.newui.AuraWidthClass
import iad1tya.echo.music.ui.newui.auraWindowInfo
import iad1tya.echo.music.ui.newui.rememberAuraNewHomeScale
import iad1tya.echo.music.playback.queues.YouTubeQueue
import iad1tya.echo.music.ui.menu.AddToPlaylistDialog
import iad1tya.echo.music.ui.newui.AuraGlassDivider
import iad1tya.echo.music.ui.newui.AuraGlassRow
import iad1tya.echo.music.ui.newui.AuraGlassRowMinHeight
import iad1tya.echo.music.ui.newui.AuraGlassSlab
import iad1tya.echo.music.ui.newui.auraGlassSegment
import iad1tya.echo.music.ui.newui.auraMenuRowLabel
import iad1tya.echo.music.ui.newui.navigateOnce
import iad1tya.echo.music.ui.utils.auraTvRing
import iad1tya.echo.music.viewmodels.AlbumEditions
import com.music.shazamkit.models.RecognitionResult
import com.music.shazamkit.models.RecognitionStatus
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import timber.log.Timber
import iad1tya.echo.music.utils.ActionId
import iad1tya.echo.music.utils.ActionLog

/** One request to show the recognition window. [nonce] makes a repeated request (a second tap, a notification) distinct. */
data class RecognitionWindowRequest(val autoStart: Boolean, val nonce: Int)

/**
 * THE RECOGNITION WINDOW'S SWITCH (owner 2026-10-20: *«quiero que el reconocedor de música tipo shazam sea también como
 * ventana flotante»*). Recognition used to be a full-screen route; it is now a floating window composed ONCE at the
 * activity level ([RecognitionWindowHost], next to the other floating windows), so it opens over whatever is showing —
 * including the expanded player — instead of replacing it. Every door (the toolbar mic, the header button, the rail
 * long-press, the notification / tile / widget intents) calls [open]; none of them navigates any more.
 *
 * Process-level on purpose: the entry points live in `MainActivity` (a lambda inside `setContent` and the intent handler),
 * the legacy route in `NavigationBuilder`, and all of them must reach the same window.
 */
object RecognitionWindowState {
    var request by mutableStateOf<RecognitionWindowRequest?>(null)
        private set
    private var counter = 0

    /** Show the window; with [autoStart] it starts listening at once (asking for the microphone first if needed). */
    fun open(autoStart: Boolean) {
        request = RecognitionWindowRequest(autoStart = autoStart, nonce = ++counter)
    }

    fun close() {
        request = null
    }
}

private const val RECOGNITION_ROUTE = "recognition?autoStart={autoStart}"

/**
 * The OLD full-screen route, kept as a thin redirect so nothing that still names it (a saved back stack, a deep link)
 * breaks: it opens the window and takes itself off the back stack. It draws nothing.
 */
@Composable
fun RecognitionScreen(
    navController: NavController,
    autoStart: Boolean = false
) {
    LaunchedEffect(Unit) {
        RecognitionWindowState.open(autoStart)
        if (navController.currentDestination?.route == RECOGNITION_ROUTE) {
            navController.popBackStack()
        }
    }
}

/**
 * Composed once by `MainActivity`. Reads the switch HERE, so opening / closing recomposes only this host and not the whole
 * activity content.
 */
@Composable
fun RecognitionWindowHost(navController: NavController, onNavigated: () -> Unit) {
    val request = RecognitionWindowState.request ?: return
    RecognitionWindow(navController = navController, request = request, onNavigated = onNavigated)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun RecognitionWindow(
    navController: NavController,
    request: RecognitionWindowRequest,
    onNavigated: () -> Unit,
) {
    val context = LocalContext.current
    val database = LocalDatabase.current
    val playerConnection = LocalPlayerConnection.current
    val syncUtils = LocalSyncUtils.current
    val coroutineScope = rememberCoroutineScope()

    // Closing = removing the request. The ONE teardown lives in the DisposableEffect below, so every way the window can go
    // away (scrim, back, the sheet handle, the X, "Cerrar", the history button, a fallback navigation) stops the mic.
    val onDismiss: () -> Unit = { RecognitionWindowState.close() }

    // Only reset when no session is live — otherwise opening the window mid-recognition
    // (e.g. started from the Quick Settings tile) would clobber the Listening/Processing state.
    // A retained terminal Success/NoMatch (headless tile/notification flow finished while the app
    // was closed) must be shown, not clobbered: only clear Ready or a stale Error.
    LaunchedEffect(Unit) {
        if (!iad1tya.echo.music.recognition.MusicRecognitionService.isInProgress()) {
            when (iad1tya.echo.music.recognition.MusicRecognitionService.recognitionStatus.value) {
                is RecognitionStatus.Success, is RecognitionStatus.NoMatch -> Unit
                else -> iad1tya.echo.music.recognition.MusicRecognitionService.reset()
            }
        }
    }


    // CLOSING THE WINDOW STOPS THE MICROPHONE (owner brief 2026-10-20). A window, unlike the old screen, is something the
    // user dismisses on purpose: leaving it open while the mic keeps recording behind an invisible UI would be wrong.
    //  - Ready / Listening / Processing → MusicRecognitionService.cancel(context): aborts the capture job AND stops the
    //    microphone foreground service (and its ongoing notification). Ready is included on purpose: a mic tap whose
    //    service has started but has not reached `recognize()` yet still reads Ready, and must not start recording later.
    //  - Success / NoMatch / Error → reset() only: the service already finished and left its result notification; stopping
    //    it again could remove that notification before the history write finished.
    // It is skipped when the ACTIVITY is going away (finishing / config change): that is not "the user closed the window",
    // and backgrounding the app mid-listen keeps working through the foreground service exactly as before.
    DisposableEffect(Unit) {
        onDispose {
            val activity = context as? android.app.Activity
            if (activity != null && (activity.isFinishing || activity.isChangingConfigurations)) {
                return@onDispose
            }
            when (iad1tya.echo.music.recognition.MusicRecognitionService.recognitionStatus.value) {
                is RecognitionStatus.Success,
                is RecognitionStatus.NoMatch,
                is RecognitionStatus.Error ->
                    iad1tya.echo.music.recognition.MusicRecognitionService.reset()
                else -> iad1tya.echo.music.recognition.MusicRecognitionService.cancel(context)
            }
        }
    }


    val recognitionStatus by iad1tya.echo.music.recognition.MusicRecognitionService.recognitionStatus.collectAsState()

    var hasPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO)
                == PackageManager.PERMISSION_GRANTED
        )
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { isGranted ->
        hasPermission = isGranted
        // The window may have been closed while the system dialog was up: do not start the mic for a window that is gone.
        if (isGranted && RecognitionWindowState.request != null) {
            ContextCompat.startForegroundService(
                context,
                Intent(context, iad1tya.echo.music.recognition.RecognitionForegroundService::class.java)
            )
        }
    }

    fun startRecognition() {
        if (hasPermission) {
            // Route through the microphone foreground service so the ~10s listen keeps capturing audio
            // even if the user backgrounds the app or locks the screen (Android 12+ mutes AudioRecord
            // for cached apps). The window keeps rendering states from the shared status flow.
            ContextCompat.startForegroundService(
                context,
                Intent(context, iad1tya.echo.music.recognition.RecognitionForegroundService::class.java)
            )
        } else {
            permissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
        }
    }

    fun cancelRecognition() {
        // Actually cancel the mic session (not just the UI state): otherwise a zombie ~10s recording
        // keeps the microphone busy and silently swallows the next attempts. Passing the context also
        // stops the microphone foreground service (and its ongoing notification).
        iad1tya.echo.music.recognition.MusicRecognitionService.cancel(context)
    }

    // Auto-start when opened from the toolbar mic / Quick Settings tile / widget / a RECOGNITION deep link with
    // autoStart: begin listening immediately instead of requiring a second tap. If the permission is
    // missing, request it exactly like the manual tap path does. Keyed by the request's nonce so a second
    // request (a notification tapped while the window is already open) is honoured too; a session already
    // live is not restarted (the service ignores a start while its job is active).
    LaunchedEffect(request.nonce) {
        if (request.autoStart) {
            startRecognition()
        }
    }

    // Resolve-once: the first time a Success result renders, match it to a YouTube Music SongItem
    // (lazily, off the main thread) so Like / Add-to-playlist can persist the REAL song — the same
    // one the Play button would pick (same search + best-match logic as SuggestionsViewModel).
    // Keyed by trackId: a new recognition re-resolves, re-rendering the same result reuses the cache.
    var resolvedSong by remember { mutableStateOf<SongItem?>(null) }
    var resolveFailed by remember { mutableStateOf(false) }
    var resolvedTrackId by remember { mutableStateOf<String?>(null) }
    // One ladder per recognition, shared by the pre-resolve and the Play tap (review 2026-12-13).
    val resolveSlot = remember { RecognitionResolveSlot<SongItem?>() }

    val successResult = (recognitionStatus as? RecognitionStatus.Success)?.result
    LaunchedEffect(successResult?.trackId) {
        val result = successResult ?: return@LaunchedEffect
        // Reuse the cache only for a COMPLETED resolve of this trackId. The id is latched after the
        // search finishes (success or failure), never before: latching up-front meant a cancelled
        // resolve (key change mid-search, e.g. Try Again) permanently blocked re-resolving the same
        // track — Like/Add stuck on an infinite spinner.
        if (resolvedTrackId == result.trackId && (resolvedSong != null || resolveFailed)) {
            return@LaunchedEffect
        }
        resolvedSong = null
        resolveFailed = false
        val resolved = resolveSlot.resolve(result.trackId, coroutineScope) { resolveRecognizedSong(result) }
        val match = resolved.getOrNull()
        if (match != null) {
            resolvedSong = match
            resolvedTrackId = result.trackId
        } else {
            // A search that could not be made is not «not found»: it says so, and the id is not latched, so
            // Play resolves again instead of keeping a failure that was only the network.
            resolveFailed = true
            if (resolved.isSuccess) resolvedTrackId = result.trackId
            Toast.makeText(
                context,
                if (resolved.isSuccess) R.string.recognition_resolve_failed else R.string.error_no_internet,
                Toast.LENGTH_SHORT,
            ).show()
        }
    }

    // Play EXACTLY the song shown on screen. Resolution is strict (normalized title AND artist must
    // agree — see bestSongMatch), so this either plays the recognized track or plays NOTHING; it never
    // falls back to a blind first search result (that was the "plays an unrelated song" bug). The tap
    // does NOT depend on the maybe-null pre-resolved value: if the one-shot resolve hasn't finished (or
    // resolved a PREVIOUS recognition), it resolves the shown title+artist now, in the coroutine — joining
    // the pre-resolve if it is still running, and reusing a «not found» already answered for this recognition.
    fun playRecognizedSong(result: RecognitionResult) {
        val connection = playerConnection
        if (connection == null) {
            // No live player connection: fall back to the old search navigation. The search screen would open BEHIND
            // the floating window, so the window goes first.
            val searchQuery = "${result.title} ${result.artist}"
            RecognitionWindowState.close()
            navController.navigate("search/${searchRouteArg(searchQuery)}")
            return
        }
        coroutineScope.launch {
            // Reuse the pre-resolved song ONLY if it actually matches the shown title+artist: a resolve
            // for a previous recognition could still be latched for a sub-frame after a new result
            // renders. Otherwise resolve NOW, so a fast tap can't fall into a blind path.
            val cached = resolvedSong
            val resolved = if (
                cached != null &&
                recognizedMatch(cached, result) != RecognitionSongMatcher.TitleMatch.NONE
            ) {
                Result.success(cached)
            } else {
                resolveSlot.resolve(result.trackId, coroutineScope) { resolveRecognizedSong(result) }
            }
            val song = resolved.getOrNull()
            if (song == null) {
                // No confident YouTube Music match: tell the user and play NOTHING. Playing an
                // unrelated top result would again be "shown != played" — the exact bug being fixed.
                // A search that could not be made says so instead (the next tap searches again).
                Timber.i("Recognition Play: no confident match; playing nothing")
                Toast.makeText(
                    context,
                    if (resolved.isSuccess) R.string.recognition_resolve_failed else R.string.error_no_internet,
                    Toast.LENGTH_SHORT,
                ).show()
                return@launch
            }
            if (cached == null && (recognitionStatus as? RecognitionStatus.Success)?.result?.trackId == result.trackId) {
                // Found on the tap after a failed pre-resolve: Like and Add-to-playlist use it too.
                resolvedSong = song
                resolvedTrackId = result.trackId
            }
            // shown == played: log the resolved video id right before play (rule 4: no titles or artists).
            Timber.i("Recognition Play: resolved -> videoId=%s", song.id)
            withContext(Dispatchers.Main) {
                // THE preloadItem IS THE FIX — this was the actual "plays a completely unrelated song"
                // bug, and why hardening the MATCHING twice (beta7, beta8) never cured it: the call shape
                // was never touched. This was the ONLY single-song play path in the app without a
                // preloadItem (search, charts, the song menu, deep links and Listen Together all pass
                // one). Without it, MusicService can't pin anything up front and instead plays
                // `initialStatus.items[safeIndex]` — a list fetched from the NETWORK (the radio) that is
                // never checked against the requested videoId. Worse, filterExplicit/filterVideoSongs
                // shrink that list but KEEP the index, and the video filter is ORed with Data Saver, so
                // with Data Saver on the seed gets dropped while the index still says 0 and the radio's
                // NEXT track plays instead — exactly "suena otra que no tiene nada que ver".
                // With the preloadItem, MusicService pins this exact song synchronously before any
                // network call and adds the radio around it, so shown == played by construction. The
                // radio continuation is preserved (a ListQueue would kill it and end in silence).
                connection.playQueue(
                    YouTubeQueue(WatchEndpoint(videoId = song.id), song.toMediaMetadata()),
                )
            }
        }
    }

    // Row 2315 (owner 2026-12-27): «Ver artista» / «Ver álbum» of the result. They open the pages of the SAME matched song
    // Play uses; without a match, or without its artist's or album's page, the search opens instead.
    var opening by remember { mutableStateOf<Int?>(null) }
    var artistChoice by remember { mutableStateOf<List<Artist>>(emptyList()) }

    fun leaveTo(route: String) {
        // The page would open BEHIND the floating window (and behind the open player): both step aside.
        RecognitionWindowState.close()
        navController.navigateOnce(route)
        onNavigated()
    }

    fun openArtist(artist: Artist) {
        leaveTo(artist.id?.let { "artist/$it" } ?: "search/${searchRouteArg(artist.name)}")
    }

    fun openFromResult(result: RecognitionResult, option: Int, open: suspend (SongItem?) -> (() -> Unit)) {
        if (opening != null) return
        opening = option
        coroutineScope.launch {
            try {
                val resolved = resolvedSong
                    ?.takeIf { recognizedMatch(it, result) != RecognitionSongMatcher.TitleMatch.NONE }
                    ?.let { Result.success(it) }
                    ?: resolveSlot.resolve(result.trackId, coroutineScope) { resolveRecognizedSong(result) }
                val go = if (resolved.isSuccess) open(resolved.getOrNull()) else null
                // «Volver a escuchar» was tapped meanwhile: the answer is for a result no longer on screen.
                if ((recognitionStatus as? RecognitionStatus.Success)?.result?.trackId != result.trackId) return@launch
                if (resolvedSong == null) {
                    // As Play: found on the tap after a failed pre-resolve, Like and Add-to-playlist use it too.
                    resolved.getOrNull()?.let { resolvedSong = it; resolvedTrackId = result.trackId }
                }
                if (go != null) go() else Toast.makeText(context, R.string.error_no_internet, Toast.LENGTH_SHORT).show()
            } finally {
                opening = null
            }
        }
    }

    fun viewArtist(result: RecognitionResult) = openFromResult(result, R.string.view_artist) { song ->
        val artists = song?.artists.orEmpty().filter { it.name.isNotBlank() }.distinctBy { it.id to it.name }
        when (artists.size) {
            0 -> ({ leaveTo("search/${searchRouteArg(result.artist.ifBlank { result.title })}") })
            1 -> ({ openArtist(artists.first()) })
            else -> ({ artistChoice = artists })
        }
    }

    fun viewAlbum(result: RecognitionResult) = openFromResult(result, R.string.view_album) { song ->
        val albumId = song?.let { it.album?.id ?: resolveAlbumForSong(it.id)?.id }
        if (albumId != null) {
            ({ leaveTo("album/" + AlbumEditions.openId(albumId)) })
        } else {
            ({ leaveTo("search/${searchRouteArg("${result.album ?: result.title} ${result.artist}")}") })
        }
    }

    // Live liked state of the resolved song (DB flow), so the heart reflects/persists toggles.
    val librarySongFlow = remember(resolvedSong?.id) {
        resolvedSong?.id?.let { database.song(it) } ?: flowOf(null)
    }
    val librarySong by librarySongFlow.collectAsState(initial = null)
    val isLiked = librarySong?.song?.liked == true

    fun toggleLikeResolved() {
        val songItem = resolvedSong ?: return
        // UPSERT rule: insert-if-missing + read-back + toggle + upsert inside ONE query task
        // (mirrors MusicService.toggleLike semantics WITHOUT touching the playing song). insert() is
        // IGNORE-on-conflict, so an already-saved song keeps its state before the toggle.
        database.query {
            insert(songItem.toMediaMetadata())
            getSongByIdBlocking(songItem.id)?.song?.let { entity ->
                val toggled = entity.toggleLike()
                upsert(toggled)
                syncUtils.likeSong(toggled)
            }
        }
    }

    var showChoosePlaylistDialog by rememberSaveable { mutableStateOf(false) }

    // History is saved by RecognitionForegroundService's success branch (single writer — the in-app
    // flow also runs through that service). Saving here too would duplicate every entry, and a
    // retained headless Success re-rendered on screen entry would duplicate it again.

    // ONE flag read for the whole window. The recognition PIPELINE above is untouched — this is the
    // chrome only: ground, glyph colours, type, radii.
    val skin = rememberAuraPanelSkin()

    // Owner 2026-12-12 chose «A · Como el iPhone» (row 1115): on a phone with the new design, the big gradient circle, its
    // rings while listening and the large cover. A wide card, the TV, the car and a light ground keep the window as before.
    val window = auraWindowInfo()
    val iosPhone = skin.darkGround && rememberAuraNewHomeScale() != null &&
        window.widthClass == AuraWidthClass.Compact && !window.isCompactHeight

    // Mirrors YouTubeSongMenu's AddToPlaylistDialog wiring. Remote sync is NOT done here: the dialog
    // itself pushes the returned ids to the synced playlist's browseId (AddToPlaylistDialog) — adding
    // here too sent the song TWICE to the remote playlist.
    val playlistDialog: @Composable () -> Unit = {
        AddToPlaylistDialog(
            isVisible = showChoosePlaylistDialog,
            onGetSong = { _ ->
                val songItem = resolvedSong
                if (songItem == null) {
                    emptyList()
                } else {
                    database.withTransaction {
                        insert(songItem.toMediaMetadata())
                    }
                    listOf(songItem.id)
                }
            },
            onDismiss = { showChoosePlaylistDialog = false }
        )
    }

    val artistDialog: @Composable () -> Unit = {
        if (artistChoice.isNotEmpty()) {
            ListDialog(onDismiss = { artistChoice = emptyList() }) {
                itemsIndexed(artistChoice) { index, artist ->
                    Box(
                        contentAlignment = Alignment.CenterStart,
                        modifier = Modifier
                            .then(
                                if (skin.darkGround) {
                                    Modifier
                                        .padding(horizontal = 20.dp)
                                        .fillMaxWidth()
                                        .auraGlassSegment(first = index == 0, last = index == artistChoice.lastIndex)
                                } else {
                                    Modifier.fillMaxWidth()
                                },
                            )
                            .heightIn(min = AuraGlassRowMinHeight)
                            .auraTvRing(AuraShapes.Highlight)
                            .clickable { ActionLog.tap(ActionId.REC_ARTIST_PICK); openArtist(artist) }
                            .padding(horizontal = 16.dp, vertical = 8.dp),
                    ) {
                        Text(text = artist.name, style = auraMenuRowLabel(), color = skin.ink)
                    }
                }
            }
        }
    }

    val windowBody: @Composable () -> Unit = {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                // A short window (folded phone in landscape, a result card on a small screen) scrolls instead of clipping.
                .verticalScroll(rememberScrollState())
                .padding(start = 20.dp, end = 20.dp, bottom = 20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            RecognitionWindowHeader(
                skin = skin,
                ios = iosPhone,
                onHistory = {
                    // The history is still a full screen: the window goes first (its teardown also stops a live listen).
                    RecognitionWindowState.close()
                    navController.navigate("recognition_history")
                },
                onClose = onDismiss,
            )
            Spacer(modifier = Modifier.height(8.dp))
            AnimatedContent(
                targetState = recognitionStatus,
                transitionSpec = {
                    (fadeIn() + scaleIn()).togetherWith(fadeOut() + scaleOut())
                },
                label = "recognition_content"
            ) { status ->
                when (status) {
                    is RecognitionStatus.Ready -> {
                        ReadyState(skin = skin, ios = iosPhone, onStartRecognition = ::startRecognition)
                    }
                    is RecognitionStatus.Listening -> {
                        ListeningState(
                            skin = skin,
                            ios = iosPhone,
                            onCancel = ::cancelRecognition
                        )
                    }
                    is RecognitionStatus.Processing -> {
                        ProcessingState(skin = skin)
                    }
                    is RecognitionStatus.Success -> {
                        SuccessState(
                            result = status.result,
                            skin = skin,
                            ios = iosPhone,
                            onPlayOnApp = { result -> playRecognizedSong(result) },
                            isResolving = resolvedSong == null && !resolveFailed,
                            isResolved = resolvedSong != null,
                            isLiked = isLiked,
                            onToggleLike = ::toggleLikeResolved,
                            onAddToPlaylist = { showChoosePlaylistDialog = true },
                            opening = opening,
                            onViewArtist = ::viewArtist,
                            onViewAlbum = ::viewAlbum,
                            onTryAgain = {
                                startRecognition()
                            },
                            // "Cerrar" closes the window now (it used to go back to the Ready state of the screen).
                            onClose = onDismiss
                        )
                    }
                    is RecognitionStatus.NoMatch -> {
                        NoMatchState(
                            message = status.message,
                            skin = skin,
                            onTryAgain = {
                                startRecognition()
                            }
                        )
                    }
                    is RecognitionStatus.Error -> {
                        ErrorState(
                            message = status.message,
                            skin = skin,
                            onTryAgain = {
                                startRecognition()
                            }
                        )
                    }
                }
            }
        }
    }

    // THE UNIFIED FLOATING STYLE — a bottom sheet with the drag handle on a phone, a centred card on a wide window — the same
    // host and the same routing as the download sheet, "Pedir música", the settings menu and AddMusicSheet: it is the same
    // weight (a few states, a handful of actions, content that measures itself), and an in-window dialog is what carries the
    // real glass (the cover-tinted translucent plate, the blur, the wide card recipe, the handle's drag-to-close).
    // Premium skin + a live overlay host → AuraInWindowDialog; otherwise the classic Material sheet window.
    val inWindowGlass = skin.darkGround &&
        iad1tya.echo.music.ui.newui.LocalOverlayHazeState.current != null &&
        iad1tya.echo.music.ui.newui.auraOverlayHostAvailable()
    if (inWindowGlass) {
        iad1tya.echo.music.ui.newui.AuraInWindowDialog(
            visible = true,
            onDismiss = onDismiss,
            center = false,
            fullHeight = false,
        ) { windowBody() }
        // A sibling, not a child: it floats above this window through the same portal.
        playlistDialog()
        artistDialog()
    } else {
        iad1tya.echo.music.ui.component.AuraModalBottomSheet(
            onDismissRequest = onDismiss,
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        ) {
            windowBody()
            // Inside the sheet WINDOW, so the dialog it opens stays above it.
            playlistDialog()
            artistDialog()
        }
    }
}

@Composable
private fun RecognitionWindowHeader(
    skin: AuraPanelSkin,
    ios: Boolean,
    onHistory: () -> Unit,
    onClose: () -> Unit,
) {
    val ink = skin.ink
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = stringResource(R.string.recognize_music),
            style = AuraType.RowTitle,
            fontWeight = if (ios) FontWeight.Bold else null,
            color = ink,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
                .weight(1f)
                .padding(start = 4.dp),
        )
        IconButton(onClick = { ActionLog.tap(ActionId.REC_HISTORY); onHistory() }) {
            RecognitionHeaderIcon(
                icon = R.drawable.history,
                contentDescription = stringResource(R.string.recognition_history),
                tint = ink,
                circle = ios,
            )
        }
        IconButton(onClick = { ActionLog.tap(ActionId.REC_CLOSE); onClose() }) {
            RecognitionHeaderIcon(
                icon = R.drawable.close,
                contentDescription = stringResource(R.string.close),
                tint = ink,
                circle = ios,
            )
        }
    }
}

/** «A · Como el iPhone» draws each header glyph on a small grey circle; the 48 dp touch target is the IconButton around it. */
@Composable
private fun RecognitionHeaderIcon(
    @DrawableRes icon: Int,
    contentDescription: String,
    tint: Color,
    circle: Boolean,
) {
    if (!circle) {
        Icon(painter = painterResource(icon), contentDescription = contentDescription, tint = tint)
        return
    }
    Box(
        modifier = Modifier
            .size(32.dp)
            .clip(CircleShape)
            .background(Color.White.copy(alpha = 0.14f)),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            painter = painterResource(icon),
            contentDescription = contentDescription,
            tint = tint,
            modifier = Modifier.size(18.dp),
        )
    }
}

/**
 * The screen's single primary action, so it is the ONE full-colour element here — which is exactly
 * the budget `AuraPalette.PlayButtonGradient` is meant for. Nothing else on this screen takes a
 * saturated fill.
 */
@Composable
private fun micHalo(skin: AuraPanelSkin): Brush =
    if (skin.darkGround) {
        Brush.radialGradient(
            colors = listOf(
                AuraPalette.Teal.copy(alpha = 0.30f),
                AuraPalette.Blue.copy(alpha = 0.12f),
                Color.Transparent
            )
        )
    } else {
        Brush.radialGradient(
            colors = listOf(
                MaterialTheme.colorScheme.primary.copy(alpha = 0.3f),
                MaterialTheme.colorScheme.primary.copy(alpha = 0.1f),
                Color.Transparent
            )
        )
    }

/** On a light ground this IS `Modifier.background(MaterialTheme.colorScheme.primary)`. */
@Composable
private fun Modifier.micFill(skin: AuraPanelSkin): Modifier =
    if (skin.darkGround) background(AuraPalette.PlayButtonGradient)
    else background(MaterialTheme.colorScheme.primary)

@Composable
private fun micInk(skin: AuraPanelSkin): Color =
    if (skin.darkGround) AuraPalette.OnAccent else MaterialTheme.colorScheme.onPrimary

@Composable
private fun ReadyState(
    skin: AuraPanelSkin,
    ios: Boolean,
    onStartRecognition: () -> Unit
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(if (ios) 4.dp else 24.dp)
    ) {
        Box(
            modifier = Modifier
                .size(if (ios) RecognitionIosHalo else 168.dp)
                .clip(CircleShape)
                .background(micHalo(skin))
                .clickable { ActionLog.tap(ActionId.REC_START); onStartRecognition() },
            contentAlignment = Alignment.Center
        ) {
            Box(
                modifier = Modifier
                    .size(if (ios) RecognitionIosMic else 132.dp)
                    .clip(CircleShape)
                    .micFill(skin),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    painter = painterResource(R.drawable.mic),
                    contentDescription = null,
                    modifier = Modifier.size(if (ios) 64.dp else 56.dp),
                    tint = micInk(skin)
                )
            }
        }

        Text(
            text = stringResource(R.string.tap_to_recognize),
            style = if (ios) AuraType.PlayerTitle else AuraType.PlayerArtist,
            fontWeight = if (ios) FontWeight.Bold else null,
            color = skin.ink,
            textAlign = TextAlign.Center,
        )
    }
}

/** «A · Como el iPhone»: the glow around the mic and the gradient circle itself (the mock's 250 / 170). */
private val RecognitionIosHalo = 250.dp
private val RecognitionIosMic = 170.dp

@Composable
private fun ListeningState(
    skin: AuraPanelSkin,
    ios: Boolean,
    onCancel: () -> Unit
) {
    val infiniteTransition = rememberInfiniteTransition(label = "pulse")
    val scale by infiniteTransition.animateFloat(
        initialValue = 1f,
        targetValue = 1.2f,
        animationSpec = infiniteRepeatable(
            animation = tween(1000, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "scale"
    )
    
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(if (ios) 12.dp else 24.dp)
    ) {
        if (ios) {
            // «A · Como el iPhone»: the same circle with two concentric rings. The pulse is read only inside graphicsLayer (the
            // layer phase), so it redraws the two rings and never recomposes; it lives only while this state is shown.
            Box(
                modifier = Modifier.size(RecognitionIosHalo),
                contentAlignment = Alignment.Center
            ) {
                Box(
                    modifier = Modifier
                        .matchParentSize()
                        .clip(CircleShape)
                        .background(micHalo(skin))
                )
                Box(
                    modifier = Modifier
                        .size(RecognitionIosHalo - 4.dp)
                        .graphicsLayer { alpha = 1f - 3f * (scale - 1f) }
                        .border(2.dp, AuraPalette.Teal.copy(alpha = 0.25f), CircleShape)
                )
                Box(
                    modifier = Modifier
                        .size(RecognitionIosHalo - 40.dp)
                        .graphicsLayer {
                            scaleX = 1f + 0.2f * (scale - 1f)
                            scaleY = scaleX
                        }
                        .border(2.dp, AuraPalette.Teal.copy(alpha = 0.5f), CircleShape)
                )
                Box(
                    modifier = Modifier
                        .size(RecognitionIosMic)
                        .clip(CircleShape)
                        .micFill(skin)
                        .clickable { ActionLog.tap(ActionId.REC_STOP); onCancel() },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        painter = painterResource(R.drawable.mic),
                        contentDescription = null,
                        modifier = Modifier.size(64.dp),
                        tint = micInk(skin)
                    )
                }
            }
        } else
        Box(
            modifier = Modifier.size(220.dp),
            contentAlignment = Alignment.Center
        ) {
            
            Box(
                modifier = Modifier
                    .size(170.dp)
                    .scale(scale)
                    .clip(CircleShape)
                    .background(
                        if (skin.darkGround) AuraPalette.Teal.copy(alpha = 0.14f)
                        else MaterialTheme.colorScheme.primary.copy(alpha = 0.2f)
                    )
            )


            Box(
                modifier = Modifier
                    .size(150.dp)
                    .scale(scale * 0.9f)
                    .clip(CircleShape)
                    .background(
                        if (skin.darkGround) AuraPalette.Teal.copy(alpha = 0.22f)
                        else MaterialTheme.colorScheme.primary.copy(alpha = 0.3f)
                    )
            )


            Box(
                modifier = Modifier
                    .size(132.dp)
                    .clip(CircleShape)
                    .micFill(skin)
                    .clickable { ActionLog.tap(ActionId.REC_STOP); onCancel() },
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    painter = painterResource(R.drawable.mic),
                    contentDescription = null,
                    modifier = Modifier.size(56.dp),
                    tint = micInk(skin)
                )
            }
        }

        Text(
            text = stringResource(R.string.listening),
            // "ESCUCHANDO" is a live status, which the render sets as a tracked technical label.
            style = if (ios) AuraType.PlayerTitle else AuraType.SectionLabel,
            fontWeight = if (ios) FontWeight.Bold else null,
            color = if (ios) skin.ink else skin.accent
        )

        iad1tya.echo.music.ui.component.AuraOutlinedButton(
            onClick = { ActionLog.tap(ActionId.REC_CANCEL); onCancel() },
            modifier = if (ios) Modifier.widthIn(min = 150.dp) else Modifier,
            shape = AuraShapes.Pill,
        ) {
            Text(stringResource(R.string.cancel))
        }
    }
}

@Composable
private fun ProcessingState(skin: AuraPanelSkin) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(24.dp)
    ) {
        val infiniteTransition = rememberInfiniteTransition(label = "rotate")
        val rotation by infiniteTransition.animateFloat(
            initialValue = 0f,
            targetValue = 360f,
            animationSpec = infiniteRepeatable(
                animation = tween(2000, easing = LinearEasing)
            ),
            label = "rotation"
        )
        
        val sweepAccent = if (skin.darkGround) AuraPalette.Teal else MaterialTheme.colorScheme.primary
        Box(
            modifier = Modifier.size(128.dp),
            contentAlignment = Alignment.Center
        ) {
            Box(
                modifier = Modifier
                    .size(128.dp)
                    .clip(CircleShape)
                    .border(
                        width = 4.dp,
                        brush = Brush.sweepGradient(
                            colors = listOf(
                                sweepAccent,
                                sweepAccent.copy(alpha = 0.5f),
                                Color.Transparent,
                                sweepAccent.copy(alpha = 0.5f),
                                sweepAccent
                            )
                        ),
                        shape = CircleShape
                    )
            )

            Icon(
                painter = painterResource(R.drawable.music_note),
                contentDescription = null,
                modifier = Modifier.size(48.dp),
                tint = sweepAccent
            )
        }

        Text(
            text = stringResource(R.string.processing),
            style = AuraType.SectionLabel,
            color = skin.inkMuted
        )
    }
}

// Title + artist agreement for a candidate, compared through RecognitionSongMatcher (accents, punctuation and
// decorations folded on BOTH sides, the displayed text untouched). Never true without the artist check.
private fun recognizedMatch(song: SongItem, result: RecognitionResult): RecognitionSongMatcher.TitleMatch =
    if (RecognitionSongMatcher.artistsAgree(song.artists.map { it.name }, result.artist)) {
        RecognitionSongMatcher.titleMatch(song.title, result.title, song.artists.map { it.name } + result.artist)
    } else {
        RecognitionSongMatcher.TitleMatch.NONE
    }

// The single search + best-match used everywhere in this screen (one-shot pre-resolve AND the Play
// tap), so Play, Like and Add-to-playlist all target the SAME YouTube Music song. A ladder
// (owner 2026-12-13: «que sí o sí la busque y la reproduzca»; RecognitionResolveLadder): songs, then
// videos (also playable), then the title without its decorations, then the unfiltered search the
// search screen shows — at most four requests, a failed one skipped, an exact hit ends it.
// success(null) = searched and nothing agreed; failure = no search could be made (offline), which
// must not read as «not found».
private suspend fun resolveRecognizedSong(result: RecognitionResult): Result<SongItem?> =
    withContext(Dispatchers.IO) {
        val query = "${result.title} ${result.artist}"
        val songs = ArrayList<SongItem>()
        fun Result<List<YTItem>>.asSongs(): Result<List<SongItem>> =
            map { items -> items.filterIsInstance<SongItem>().filterNot { it.unavailable } }
                .onSuccess { songs += it }
                .onFailure { e ->
                    Timber.w("Recognition: song search failed (%s)", e.javaClass.simpleName)
                }
        val steps = listOf<suspend () -> Result<List<SongItem>>>(
            { YouTube.search(query, YouTube.SearchFilter.FILTER_SONG).map { it.items }.asSongs() },
            { YouTube.search(query, YouTube.SearchFilter.FILTER_VIDEO).map { it.items }.asSongs() },
            {
                YouTube.search(RecognitionSongMatcher.cleanTitleForSearch(result.title), YouTube.SearchFilter.FILTER_SONG)
                    .map { it.items }.asSongs()
            },
            { YouTube.searchSummary(query).map { page -> page.summaries.flatMap { it.items } }.asSongs() },
        )
        val resolved = RecognitionResolveLadder.resolve(steps) { found -> bestSongMatch(found, result) }
        if (resolved.isSuccess && resolved.getOrNull() == null) {
            Timber.w("Recognition: no confident YouTube Music match (searched %d songs)", songs.size)
        }
        resolved
    }

private fun bestSongMatch(songs: List<SongItem>, result: RecognitionResult): RecognitionResolveLadder.Pick<SongItem>? {
    // Resolve the recognized song (the EXACT title + artist shown on screen) to a real YouTube Music
    // song. BOTH the title AND the artist must agree — there is deliberately NO title-only / first-
    // result fallback. The old title-only fallbacks resolved to a same-title (or merely substring-
    // title) song by a DIFFERENT artist whenever the recognized artist's version wasn't among the
    // search results, so Play played a COMPLETELY UNRELATED track ("nada que ver", shown != played).
    // We also do NOT blindly trust result.youtubeVideoId (Shazam's music-VIDEO id, parsed with an
    // 11-char uri heuristic that can false-positive): it is honored ONLY as a disambiguator when that
    // exact id is present among the results AND its title + artist already agree.
    // The loose level is word-for-word equality without decorations, not containment: "ella baila
    // sola" CONTAINS "sola", and a recognition of "Sola" must not resolve to "Ella Baila Sola".
    // Shazam's confirmed id and an EXACT title end the ladder; a LOOSE one is kept while later steps look for exact.
    result.youtubeVideoId?.let { id ->
        songs.firstOrNull { s -> s.id == id && recognizedMatch(s, result) != RecognitionSongMatcher.TitleMatch.NONE }
    }?.let { return RecognitionResolveLadder.Pick(it, exact = true) }
    songs.firstOrNull { s -> recognizedMatch(s, result) == RecognitionSongMatcher.TitleMatch.EXACT }
        ?.let { return RecognitionResolveLadder.Pick(it, exact = true) }
    return songs.firstOrNull { s -> recognizedMatch(s, result) == RecognitionSongMatcher.TitleMatch.LOOSE }
        ?.let { RecognitionResolveLadder.Pick(it, exact = false) }
}

@Composable
private fun SuccessState(
    result: RecognitionResult,
    skin: AuraPanelSkin,
    ios: Boolean,
    onPlayOnApp: (RecognitionResult) -> Unit,
    isResolving: Boolean,
    isResolved: Boolean,
    isLiked: Boolean,
    onToggleLike: () -> Unit,
    onAddToPlaylist: () -> Unit,
    opening: Int?,
    onViewArtist: (RecognitionResult) -> Unit,
    onViewAlbum: (RecognitionResult) -> Unit,
    onTryAgain: () -> Unit,
    onClose: () -> Unit
) {
    val resultBody: @Composable () -> Unit = {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(if (ios) 4.dp else 16.dp),
        ) {
            val artworkShape = AuraShapes.PlayerArtwork
            Box(
                modifier = Modifier
                    // «A · Como el iPhone»: the large cover, then the title in bold and the artist in the accent.
                    .size(if (ios) 176.dp else 148.dp)
                    .aspectRatio(1f)
                    .clip(artworkShape)
                    .then(
                        Modifier.border(1.dp, AuraPalette.SurfaceLine, artworkShape),
                    ),
            ) {
                AsyncImage(
                    model = result.coverArtHqUrl ?: result.coverArtUrl,
                    contentDescription = null,
                    modifier = Modifier.fillMaxSize(),
                    contentScale = ContentScale.Crop,
                )
            }

            Spacer(modifier = Modifier.height(8.dp))

            Text(
                text = result.title,
                style = AuraType.PlayerTitle,
                fontWeight = if (ios) FontWeight.Bold else FontWeight.SemiBold,
                color = skin.ink,
                textAlign = TextAlign.Center,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )

            Text(
                text = result.artist,
                style = AuraType.PlayerArtist,
                color = if (ios) skin.accent else skin.inkMuted,
                textAlign = TextAlign.Center,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )

            result.album?.let { album ->
                Text(
                    text = album,
                    style = AuraType.CalloutSubtitle,
                    color = skin.inkFaint,
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            Spacer(modifier = Modifier.height(16.dp))

            // Row 502: on the premium skin the actions are the glass slab of the ⋯ menus (owner 2026-10-21), one row each; the
            // Material buttons below stay for a light ground. Same five actions, same enabled rules.
            if (skin.darkGround) {
                AuraGlassSlab {
                    AuraGlassRow(
                        title = stringResource(R.string.play_on_app),
                        onClick = { ActionLog.tap(ActionId.REC_PLAY); onPlayOnApp(result) },
                        icon = R.drawable.play,
                        iconTint = AuraPalette.Teal,
                    )
                    AuraGlassDivider(inset = 56.dp)
                    AuraGlassRow(
                        title = stringResource(R.string.action_like),
                        onClick = { ActionLog.tap(ActionId.REC_LIKE); onToggleLike() },
                        enabled = isResolved,
                        icon = if (isLiked) R.drawable.favorite else R.drawable.favorite_border,
                        iconTint = if (isLiked) MaterialTheme.colorScheme.error else if (ios) AuraPalette.Teal else AuraPalette.OnGround,
                        trailing = if (isResolving) {
                            { CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp) }
                        } else null,
                    )
                    AuraGlassDivider(inset = 56.dp)
                    AuraGlassRow(
                        title = stringResource(R.string.add_to_playlist),
                        onClick = { ActionLog.tap(ActionId.REC_ADD_TO_PLAYLIST); onAddToPlaylist() },
                        enabled = isResolved,
                        icon = R.drawable.playlist_add,
                        iconTint = if (ios) AuraPalette.Teal else AuraPalette.OnGround,
                        trailing = if (ios && isResolving) {
                            { CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp) }
                        } else null,
                    )
                    AuraGlassDivider(inset = 56.dp)
                    AuraGlassRow(
                        title = stringResource(R.string.view_artist),
                        onClick = { ActionLog.tap(ActionId.REC_VIEW_ARTIST); onViewArtist(result) },
                        icon = R.drawable.artist,
                        iconTint = if (ios) AuraPalette.Teal else AuraPalette.OnGround,
                        trailing = if (opening == R.string.view_artist) {
                            { CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp) }
                        } else null,
                    )
                    AuraGlassDivider(inset = 56.dp)
                    AuraGlassRow(
                        title = stringResource(R.string.view_album),
                        onClick = { ActionLog.tap(ActionId.REC_VIEW_ALBUM); onViewAlbum(result) },
                        icon = R.drawable.album,
                        iconTint = if (ios) AuraPalette.Teal else AuraPalette.OnGround,
                        trailing = if (opening == R.string.view_album) {
                            { CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp) }
                        } else null,
                    )
                    AuraGlassDivider(inset = 56.dp)
                    AuraGlassRow(
                        title = stringResource(R.string.re_listen),
                        onClick = { ActionLog.tap(ActionId.REC_AGAIN); onTryAgain() },
                        icon = R.drawable.mic,
                        iconTint = if (ios) AuraPalette.Teal else AuraPalette.OnGround,
                    )
                    AuraGlassDivider(inset = 56.dp)
                    AuraGlassRow(
                        title = stringResource(R.string.close),
                        onClick = { ActionLog.tap(ActionId.REC_RESULT_CLOSE); onClose() },
                        icon = R.drawable.close,
                        iconTint = if (ios) AuraPalette.Teal else AuraPalette.OnGround,
                    )
                }
            } else Column(
                verticalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Button(
                    onClick = { ActionLog.tap(ActionId.REC_PLAY_WIDE); onPlayOnApp(result) },
                    modifier = Modifier.fillMaxWidth(),
                    shape = AuraShapes.Pill,
                ) {
                    Icon(
                        painter = painterResource(R.drawable.play),
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(stringResource(R.string.play_on_app))
                }

                Row(
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    FilledTonalButton(
                        onClick = { ActionLog.tap(ActionId.REC_LIKE_WIDE); onToggleLike() },
                        enabled = isResolved,
                        modifier = Modifier.weight(1f),
                        shape = AuraShapes.Pill,
                    ) {
                        if (isResolving) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(18.dp),
                                strokeWidth = 2.dp,
                            )
                        } else {
                            Icon(
                                painter = painterResource(
                                    if (isLiked) R.drawable.favorite else R.drawable.favorite_border,
                                ),
                                contentDescription = stringResource(R.string.action_like),
                                modifier = Modifier.size(18.dp),
                                tint = if (isLiked) MaterialTheme.colorScheme.error else LocalContentColor.current,
                            )
                        }
                    }

                    FilledTonalButton(
                        onClick = { ActionLog.tap(ActionId.REC_ADD_TO_PLAYLIST_WIDE); onAddToPlaylist() },
                        enabled = isResolved,
                        modifier = Modifier.weight(1f),
                        shape = AuraShapes.Pill,
                    ) {
                        if (isResolving) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(18.dp),
                                strokeWidth = 2.dp,
                            )
                        } else {
                            Icon(
                                painter = painterResource(R.drawable.playlist_add),
                                contentDescription = stringResource(R.string.add_to_playlist),
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    }
                }

                FilledTonalButton(
                    onClick = { ActionLog.tap(ActionId.REC_VIEW_ARTIST_WIDE); onViewArtist(result) },
                    modifier = Modifier.fillMaxWidth(),
                    shape = AuraShapes.Pill,
                ) {
                    if (opening == R.string.view_artist) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            strokeWidth = 2.dp,
                        )
                    } else {
                        Icon(
                            painter = painterResource(R.drawable.artist),
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(stringResource(R.string.view_artist))
                }

                FilledTonalButton(
                    onClick = { ActionLog.tap(ActionId.REC_VIEW_ALBUM_WIDE); onViewAlbum(result) },
                    modifier = Modifier.fillMaxWidth(),
                    shape = AuraShapes.Pill,
                ) {
                    if (opening == R.string.view_album) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            strokeWidth = 2.dp,
                        )
                    } else {
                        Icon(
                            painter = painterResource(R.drawable.album),
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(stringResource(R.string.view_album))
                }

                FilledTonalButton(
                    onClick = { ActionLog.tap(ActionId.REC_AGAIN_WIDE); onTryAgain() },
                    modifier = Modifier.fillMaxWidth(),
                    shape = AuraShapes.Pill,
                ) {
                    Icon(
                        painter = painterResource(R.drawable.mic),
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(stringResource(R.string.re_listen))
                }

                iad1tya.echo.music.ui.component.AuraOutlinedButton(
                    onClick = { ActionLog.tap(ActionId.REC_RESULT_CLOSE_WIDE); onClose() },
                    modifier = Modifier.fillMaxWidth(),
                    shape = AuraShapes.Pill,
                ) {
                    Icon(
                        painter = painterResource(R.drawable.close),
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(stringResource(R.string.close))
                }
            }
        }
    }

    // No inner card: the floating window IS the card (a frosted panel inside the glass would be glass-on-glass).
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier.padding(horizontal = 8.dp),
    ) {
        resultBody()
    }
}

@Composable
private fun NoMatchState(
    message: String,
    skin: AuraPanelSkin,
    onTryAgain: () -> Unit
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(24.dp)
    ) {
        // The error disc keeps the theme's `errorContainer` on BOTH paths: its colour is the message.
        Box(
            modifier = Modifier
                .size(88.dp)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.errorContainer),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                painter = painterResource(R.drawable.close),
                contentDescription = null,
                modifier = Modifier.size(48.dp),
                tint = MaterialTheme.colorScheme.onErrorContainer
            )
        }

        Text(
            text = stringResource(R.string.no_match_found),
            style = AuraType.PlayerTitle,
            fontWeight = FontWeight.SemiBold,
            color = skin.ink
        )

        Text(
            text = message,
            style = AuraType.RowSubtitle,
            color = skin.inkMuted,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(horizontal = 32.dp)
        )

        Button(
            onClick = { ActionLog.tap(ActionId.REC_TRY_AGAIN); onTryAgain() },
            shape = AuraShapes.Pill,
        ) {
            Icon(
                painter = painterResource(R.drawable.refresh),
                contentDescription = null,
                modifier = Modifier.size(18.dp)
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(stringResource(R.string.try_again))
        }
    }
}

@Composable
private fun ErrorState(
    message: String,
    skin: AuraPanelSkin,
    onTryAgain: () -> Unit
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(24.dp)
    ) {
        Box(
            modifier = Modifier
                .size(88.dp)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.errorContainer),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                painter = painterResource(R.drawable.error),
                contentDescription = null,
                modifier = Modifier.size(48.dp),
                tint = MaterialTheme.colorScheme.onErrorContainer
            )
        }

        Text(
            text = stringResource(R.string.recognition_error),
            style = AuraType.PlayerTitle,
            fontWeight = FontWeight.SemiBold,
            color = skin.ink
        )

        Text(
            text = message,
            style = AuraType.RowSubtitle,
            color = skin.inkMuted,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(horizontal = 32.dp)
        )

        Button(
            onClick = { ActionLog.tap(ActionId.REC_TRY_AGAIN_ERROR); onTryAgain() },
            shape = AuraShapes.Pill,
        ) {
            Icon(
                painter = painterResource(R.drawable.refresh),
                contentDescription = null,
                modifier = Modifier.size(18.dp)
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(stringResource(R.string.try_again))
        }
    }
}
